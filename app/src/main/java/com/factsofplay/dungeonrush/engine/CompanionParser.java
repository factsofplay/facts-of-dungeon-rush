package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a companion (pet) popup on the Companions screen:
 *
 *            Snow Fang
 *            Uncommon
 *   (icon)   [ability text]
 *   Lvl 30   Damage 75 Health 225
 *   Equip    Upgrade
 *
 * The game adds the Damage / Health of EVERY owned companion to the character (equipped or not),
 * so the app keeps one entry per pet name and sums them.
 */
public final class CompanionParser {
    private CompanionParser() {}

    public static class Pet {
        public String name;
        public double damage, health;
        /** The popup's button: "Unequip" = this pet is equipped, "Equip" = it is not (Common.Unequip / Common.Equip). */
        public boolean equipped;
    }

    private static final String[] RARITIES = {"common", "uncommon", "rare", "epic", "legendary", "mythic", "artifact", "ancient", "immortal", "divine", "ultimate"};
    private static final Pattern STATS = Pattern.compile("damage(\\d+(?:\\.\\d+)?)([km]?)health(\\d+(?:\\.\\d+)?)([km]?)");

    /**
     * Companions screen with a pet popup open, whether or not its values were read: the popup's
     * "Damage N Health N" row is there. (The screen itself has "Equip Best" / "Upgrade All" buttons too.)
     */
    public static boolean looksLikePetPopup(List<PickParser.Box> boxes) {
        boolean title = false, damage = false, health = false;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.equals("wings")) return false;   // a wing with a "Companion Cooldown" sub stat
            if (n.equals("report") || n.equals("addfriend") || n.equals("friend") || n.equals("sent") || n.equals("battle"))
                return false;   // a player's profile
            if (n.contains("companion")) title = true;
            if (n.startsWith("damage")) damage = true;
            if (n.startsWith("health")) health = true;
        }
        return title && damage && health;
    }

    public static Pet parse(List<PickParser.Box> boxes) {
        // The Upgrade button is grey when the pet cannot be upgraded and ML Kit then reads "Upgrado"
        // (Storm Eye, Life Horn on 2026-11-12): it is not needed, Equip / Unequip + the title are enough.
        boolean equip = false, title = false, unequip = false;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.equals("equip") || n.equals("unequip")) equip = true;
            if (n.equals("unequip")) unequip = true;
            if (n.equals("companions")) title = true;
        }
        if (!equip || !title) return null;

        // "Damage 75 Health 225" (ML Kit: separate words on one row)
        PickParser.Box dmgBox = null;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.startsWith("damage") && !n.contains("%")) {
                String row = rowText(boxes, b);
                if (STATS.matcher(row).find()) { dmgBox = b; break; }
            }
        }
        if (dmgBox == null) return null;
        Matcher m = STATS.matcher(rowText(boxes, dmgBox));
        if (!m.find()) return null;
        Pet p = new Pet();
        p.equipped = unequip;
        p.damage = Double.parseDouble(m.group(1)) * unit(m.group(2));
        p.health = Double.parseDouble(m.group(3)) * unit(m.group(4));

        // rarity word, then the name on the row above it
        PickParser.Box rarity = null;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            if (b.b > dmgBox.t) continue;
            if (Vocab.rarity(n) != null && n.length() <= 11 && (rarity == null || b.t > rarity.t)) rarity = b;
        }
        if (rarity == null) return null;
        PickParser.Box nameRow = null;
        for (PickParser.Box b : boxes) {
            if (b.b > rarity.t + rarity.h() / 3) continue;
            if (rarity.t - b.b > rarity.h() * 3) continue;
            String n = PickParser.normalize(b.text);
            if (!n.matches(".*[a-z]{3,}.*") || n.matches(".*\\d.*")) continue;
            if (nameRow == null || b.b > nameRow.b) nameRow = b;
        }
        if (nameRow == null) return null;
        // only the words around the centred title: the popup's close "X" sits on the same row and is read
        // as "X" in some frames only, which made the reading differ from frame to frame
        StringBuilder nm = new StringBuilder();
        int span = Math.max(rarity.r - rarity.l, rarity.h() * 3) * 3;
        for (PickParser.Box b : row(boxes, nameRow)) {
            if (Math.abs(b.cx() - rarity.cx()) > span) continue;
            if (!PickParser.normalize(b.text).matches(".*[a-z]{2,}.*")) continue;
            nm.append(nm.length() > 0 ? " " : "").append(b.text.trim());
        }
        String name = nm.toString().replaceAll("\\s+", " ").trim();
        if (!name.toLowerCase(Locale.US).matches(".*[a-z]{3,}.*")) return null;
        Pets.Def known = Vocab.pet(name);   // the game's pet names (Vocab)
        if (known != null) name = known.name;
        p.name = name;
        double[] fixed = repair(name, p.damage, p.health);
        p.damage = fixed[0];
        p.health = fixed[1];
        return p;
    }

    /**
     * A pet's own Damage and Health come from one level (base + scaler x L, same for
     * Health), so each value tells the level. A value no level can give (2026-11-15: Storm Eye "600 / 2"; its Health
     * starts at 900) is recomputed from the other one. The popup shows whole numbers (Flame Wing 114.75 as "114"),
     * hence the tolerance of one. {damage, health}.
     */
    public static double[] repair(String name, double damage, double health) {
        Pets.Def d = Pets.byName(name);
        if (d == null || d.ownAtkScale <= 0 || d.ownHpScale <= 0) return new double[]{damage, health};
        long lvD = Math.round((damage - d.ownAtkBase) / d.ownAtkScale), lvH = Math.round((health - d.ownHpBase) / d.ownHpScale);
        boolean okD = lvD >= 0 && Math.abs(d.ownAtk(lvD) - damage) <= Math.max(1.0, 0.006 * damage);
        boolean okH = lvH >= 0 && Math.abs(d.ownHp(lvH) - health) <= Math.max(1.0, 0.006 * health);
        if (okD && !okH) return new double[]{damage, d.ownHp(lvD)};
        if (okH && !okD) return new double[]{d.ownAtk(lvH), health};
        return new double[]{damage, health};
    }

    /** A pet's popup opened from another player's profile: which pet and its level. */
    public static final class OtherPet {
        public Pets.Def def;
        public int level;
    }

    /**
     * The popup of a pet tapped on another player's profile ("Storm Eye / Rare / Fires a lightning arc ... / Lvl 1 /
     * Damage 315 Health 945", 2026-11-12). No Equip button and no "Companions" title there. The level comes
     * from its own Damage and Health (base + scaler x level, see repair), which OCR reads better than the small "Lvl N".
     * Null when no pet name and value row are on screen.
     */
    public static OtherPet parseOtherPet(List<PickParser.Box> boxes) {
        Pets.Def def = null;
        PickParser.Box nameBox = null;
        for (PickParser.Box b : boxes) {
            String row = PickParser.normalize(rowRaw(boxes, b)).replaceAll("[^a-z]", "");
            String one = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            for (Pets.Def d : Pets.DEFS) {
                String n = d.name.toLowerCase(Locale.US).replaceAll("[^a-z]", "");
                if (one.equals(n) || row.equals(n)) { def = d; nameBox = b; }
            }
            if (def != null) break;
        }
        if (def == null) {
            // a misread letter: the game's pet names (Vocab), on the word alone or on its row
            for (PickParser.Box b : boxes) {
                Pets.Def d = Vocab.pet(b.text);
                if (d == null) d = Vocab.pet(rowRaw(boxes, b));
                if (d != null) { def = d; nameBox = b; break; }
            }
        }
        if (def == null) return null;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (b.t <= nameBox.b || !n.startsWith("damage") || n.contains("%")) continue;
            Matcher m = STATS.matcher(rowText(boxes, b));
            if (!m.find()) continue;
            double dmg = Double.parseDouble(m.group(1)) * unit(m.group(2)), hp = Double.parseDouble(m.group(3)) * unit(m.group(4));
            double[] fx = repair(def.name, dmg, hp);
            long lv = Math.round((fx[0] - def.ownAtkBase) / def.ownAtkScale);
            if (lv < 0 || Math.abs(def.ownAtk(lv) - fx[0]) > Math.max(1.0, 0.006 * fx[0])) return null;
            OtherPet o = new OtherPet();
            o.def = def;
            o.level = (int) lv;
            return o;
        }
        return null;
    }

    private static List<PickParser.Box> row(List<PickParser.Box> boxes, PickParser.Box ref) {
        List<PickParser.Box> r = new ArrayList<>();
        for (PickParser.Box b : boxes) if (Math.abs(b.cy() - ref.cy()) <= ref.h() / 2) r.add(b);
        r.sort((x, y) -> Integer.compare(x.l, y.l));
        return r;
    }

    private static String rowText(List<PickParser.Box> boxes, PickParser.Box ref) {
        StringBuilder sb = new StringBuilder();
        for (PickParser.Box b : row(boxes, ref)) if (b.l >= ref.l) sb.append(b.text);
        return PickParser.normalize(sb.toString());
    }

    private static String rowRaw(List<PickParser.Box> boxes, PickParser.Box ref) {
        StringBuilder sb = new StringBuilder();
        for (PickParser.Box b : row(boxes, ref)) sb.append(sb.length() > 0 ? " " : "").append(b.text.trim());
        return sb.toString();
    }

    private static double unit(String u) {
        return "k".equals(u) ? 1e3 : "m".equals(u) ? 1e6 : 1;
    }
}
