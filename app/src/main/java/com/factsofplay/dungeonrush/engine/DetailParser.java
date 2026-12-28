package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the detail screen of an EQUIPPED item, recognised by its "Unequip" button:
 *
 *   Wings screen                      Cloak popup (Cloaks screen)
 *   [Mythic] Onyx                     Leather Cloak
 *   (icon)  Health 41.70K             [Common]   +7.9% Damage
 *   Lvl 26  Damage 12.51K             (icon)     +7.9% Health
 *           +5.12% Lifesteal ...      Lvl 30     +8.51% Damage
 *   Reroll  Upgrade                   Unequip    Upgrade
 *
 * Wings (mining) and cloaks (crown summons) never show up in Pick One, so this is how their
 * upgrades and rerolls reach the app. Flat values on these screens INCLUDE the rune bonus
 * (same numbers as the profile popup); the caller divides it out.
 */
public final class DetailParser {
    private DetailParser() {}

    public static class Detail {
        public Slot slot;
        public Item item;
        /** false: another cloak of the Cloaks screen, opened with its "Equip" button (2026-11-20). */
        public boolean equipped = true;
        /** Screen y of the card's name and of the buttons' bottom edge. */
        public int top, buttonsBottom;

        /**
         * What the 2-frame rule compares: slot, stats, rarity and level. An Upgrade changes the level with the stats,
         * and the level label can turn a frame later than the stats (issue #11).
         */
        public String sig() {
            return slot + "|" + item.rarity + "|" + item.level + "|" + item.describe();
        }
    }

    /**
     * Puts an equipped item's reading into the build for its slot. False when the build already holds it: same stats,
     * and the same rarity and level wherever the reading has them (issue #11, 2026-12-17: the wing upgraded to Lvl 79
     * was stored as Lvl 78, and every later "Lvl 79" reading with the same stats was taken for no change).
     */
    public static boolean apply(Build b, Detail d) {
        Item cur = b.items.get(d.slot);
        if (cur != null && same(cur, d.item) || lost(b, d) != null) return false;
        b.items.put(d.slot, d.item);
        return true;
    }

    /** The stored wing's lines this reading of the same wing lacks; null when it lacks none. A cloak's lines are counted. */
    public static String lost(Build b, Detail d) {
        Item cur = b.items.get(d.slot);
        return d.slot == Slot.WINGS && cur != null && StoredItem.incompleteWing(cur, d.item) ? StoredItem.lost(cur, d.item) : null;
    }

    static boolean same(Item stored, Item read) {
        if (!stored.describe().equals(read.describe())) return false;
        if (read.level > 0 && read.level != stored.level) return false;
        String r = read.rarity == null ? "" : read.rarity.trim();
        return r.isEmpty() || r.equalsIgnoreCase(stored.rarity == null ? "" : stored.rarity.trim());
    }

    private static final String[] RARITIES = {"common", "uncommon", "rare", "epic", "legendary", "mythic", "artifact", "ancient", "immortal", "divine", "ultimate"};
    private static final Pattern LEVEL = Pattern.compile("^[l1i|]{1,2}[a-z|!]{0,3}[^a-z0-9]{0,2}(\\d{1,4})$");

    /**
     * The frame's pixels around the popup when the screen has them (DetailScreen sets them for one parse): a stat
     * column ML Kit could not read is read with the game's font instead (CardReader, 2026-11-28).
     */
    public static volatile BadgeSampler.Pixels pixels;

    /** Why the last detail-looking screen was rejected (for the app log). */
    public static String lastFailure = "";

    /** true when the screen has the equipped-item detail markers, whether or not it parses. */
    /**
     * The "New Cloak Obtained!" popup after a cloak Summon (2026-12-09, a sweep of 41 reports: 11 of these frames,
     * each logged as "Pet popup not read"; the cloak was compared only once it was opened on the Cloaks screen):
     * rarity, name and stats centred over a Claim button, no level (a summoned cloak is Lvl 1). Read as a cloak not
     * equipped, so the comparison pill comes under Claim. Null when it is not that popup (lastFailure empty).
     */
    static Detail obtained(List<PickParser.Box> boxes) {
        PickParser.Box title = null, claim = null;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.startsWith("obtained")) title = b;
            else if (n.equals("claim")) claim = b;
        }
        if (title == null || claim == null || claim.t <= title.b) return null;
        boolean cloak = false;
        for (PickParser.Box b : boxes)
            if (Math.abs(b.cy() - title.cy()) < title.h() && PickParser.normalize(b.text).startsWith("cloak")) cloak = true;
        if (!cloak) return null;
        PickParser.Box rar = null;
        String rarity = null;
        for (PickParser.Box b : boxes) {
            if (b.t <= title.b || b.b >= claim.t) continue;
            String r = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            for (String x : RARITIES) if (r.equals(x) && (rar == null || b.t < rar.t)) { rar = b; rarity = x; }
        }
        if (rar == null) { lastFailure = "New Cloak Obtained: no rarity"; return null; }
        // the name: the line right under the rarity
        PickParser.Box first = null;
        for (PickParser.Box b : boxes)
            if (b.t > rar.b && b.t < rar.b + 3 * rar.h() && (first == null || b.t < first.t)) first = b;
        if (first == null) { lastFailure = "New Cloak Obtained: no name"; return null; }
        StringBuilder name = new StringBuilder();
        int nameB = 0;
        for (PickParser.Box b : sortedByX(boxes))
            if (Math.abs(b.cy() - first.cy()) < first.h() / 2) {
                name.append(name.length() > 0 ? " " : "").append(b.text.trim());
                nameB = Math.max(nameB, b.b);
            }
        String cleanName = name.toString().trim();
        ItemNames.Entry ne = ItemNames.find(cleanName);
        if (ne != null && ne.slot != Slot.CLOAK) return null;
        List<PickParser.Box> col = new ArrayList<>();
        col.add(new PickParser.Box(rarity, 0, rar.t - 200, 10, rar.t - 160));
        col.add(new PickParser.Box(cleanName, 0, rar.t - 120, 10, rar.t - 80));
        for (PickParser.Box b : boxes) {
            if (b.t <= nameB || b.b >= claim.t) continue;
            // the % not read at all on this popup's big lines: "+10.0" "Health" (every line of a cloak is a %)
            if (b.text.trim().matches("^\\+\\d{1,3}\\.\\d{1,2}$")) b = new PickParser.Box(b.text.trim() + "%", b.l, b.t, b.r, b.b);
            col.add(b);
        }
        Item it = PickParser.parseColumn(col);
        if (it == null) { lastFailure = "New Cloak Obtained: stats not read: " + PickParser.lastColumnFailure; return null; }
        int lines = it.raw == null ? 0 : it.raw.length() - it.raw.replace("%", "").length();
        int need = 2 + (ItemMath.tier(rarity) >= 3 ? 2 : 1);
        if (lines == need - 1 && mainLost(it)) lines++;
        if (lines < need || it.unreadable > 0) { lastFailure = "New Cloak Obtained: unreadable stat line: " + it.raw; return null; }
        it.name = Vocab.itemName(cleanName);
        it.level = 1;
        Detail d = new Detail();
        d.item = it;
        d.slot = Slot.CLOAK;
        d.equipped = false;
        d.top = rar.t;
        d.buttonsBottom = claim.b;
        return d;
    }

    private static final java.util.regex.Pattern FIRST_TWO =
            java.util.regex.Pattern.compile("^\\+(\\d+(?:\\.\\d+)?)%([a-z]+)(?:\\+(\\d+(?:\\.\\d+)?)%([a-z]+))?");

    /**
     * A cloak whose first line read is one main line without its twin: "+10.0% Health" first (the Damage line above it
     * lost), or "+10.0% Damage" followed by anything but "+10.0% Health". The lost one is put in, same value.
     */
    static boolean mainLost(Item it) {
        java.util.regex.Matcher m = FIRST_TWO.matcher(it.raw);
        if (!m.find()) return false;
        double v = Double.parseDouble(m.group(1));
        String first = m.group(2), second = m.group(4);
        boolean twin = second != null && Double.parseDouble(m.group(3)) == v
                && (first.equals("damage") && second.equals("health") || first.equals("health") && second.equals("damage"));
        if (twin) return false;
        if (first.equals("health")) it.pct.merge(Item.DAMAGE, v, Double::sum);
        else if (first.equals("damage")) it.pct.merge(Item.HEALTH, v, Double::sum);
        else return false;
        return true;
    }

    public static boolean looksLikeDetail(List<PickParser.Box> boxes) {
        boolean unequip = false, cloaks = false, summon = false;
        int equipped = 0;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.contains("unequip") || n.equals("equip")) unequip = true;
            else if (n.equals("equipped") || n.contains("quipped")) equipped++;
            else if (n.equals("cloaks")) cloaks = true;
            // the Companions screen: "Equip Best" under a grid of pets, three of them "Equipped" (2026-11-30: logged as
            // an equipment screen that could not be read, with a failure screenshot, each time it was opened).
            // The Cloaks screen has a "Summon" button too (2026-12-07, report 2235): its title tells them apart.
            else if (n.equals("summon")) summon = true;
        }
        if (summon && !cloaks) return false;
        return unequip && (equipped == 1 || cloaks);
    }

    public static Detail parse(List<PickParser.Box> boxes) {
        lastFailure = "";
        lastFontFix = "";
        Detail ob = obtained(boxes);
        if (ob != null || !lastFailure.isEmpty()) return ob;
        PickParser.Box unequip = null, equip = null, rarityBox = null;
        boolean equippedLabel = false, cloaks = false;
        String rarity = null;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.contains("unequip")) unequip = b;
            else if (n.equals("equip")) equip = b;
            else if (n.equals("equipped") || n.contains("quipped")) equippedLabel = true;
            else if (n.equals("cloaks")) cloaks = true;
            else {
                // "[Common]", "(Common]", "Common]" ... or a bare "Common" if OCR dropped the brackets
                boolean bracket = n.startsWith("[") || n.endsWith("]") || b.text.trim().startsWith("(");
                String r = n.replaceAll("[^a-z]", "");
                boolean found = false;
                for (String k : RARITIES) {
                    if (bracket ? r.startsWith(k) : r.equals(k)) {
                        if (rarityBox == null || bracket) { rarity = cap(k); rarityBox = b; }
                        found = true;
                        break;
                    }
                }
                // a misread letter ("[lmmortal]"): the closed list of rarities (Vocab)
                String v = found || r.length() < 3 || r.length() > 11 ? null : Vocab.rarity(r);
                if (v != null && (rarityBox == null || bracket)) { rarity = v; rarityBox = b; }
            }
        }
        // a cloak that is not equipped: its popup says "Equip", the equipped one's tile below still says "Equipped" -
        // or, with the list scrolled past the equipped one, the Cloaks screen's title says where we are (2026-12-07,
        // report 2139: eleven cloaks, scrolled down, none of their popups read)
        // The equipped cloak's own popup (report 2235: Orange Lvl 55, "Unequip", the list scrolled so no tile says "Equipped"):
        // on the Cloaks screen either button is enough.
        if ((unequip == null && equip == null) || !(equippedLabel || cloaks)) return null;
        if (rarityBox == null) { lastFailure = "no rarity label"; return null; }

        // Bottom of the card: the first action button below the rarity label; right edge: the buttons' right side
        int bottom = Integer.MAX_VALUE, right = 0;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if ((n.contains("reroll") || n.startsWith("upgr") || n.contains("unequip") || n.equals("equip")) && b.t > rarityBox.b) {
                bottom = Math.min(bottom, b.t);
                right = Math.max(right, b.r);
            }
        }
        if (bottom == Integer.MAX_VALUE) { lastFailure = "no buttons"; return null; }
        int rightLimit = right + (right - rarityBox.l) / 10;

        java.util.Set<PickParser.Box> used = new java.util.HashSet<>();
        used.add(rarityBox);

        // Name: after "]" on the rarity row (Wings), otherwise the title just above it (cloak popup).
        // ML Kit gives one box per WORD, so every word of the name row is taken (and kept out of the stats).
        PickParser.Box nameBox = null;
        StringBuilder name = new StringBuilder(rarityBox.text.replaceAll("^.*\\]", "").trim());
        for (PickParser.Box b : sortedByX(boxes)) {
            if (b != rarityBox && Math.abs(b.cy() - rarityBox.cy()) <= rarityBox.h() / 2 && b.l > rarityBox.l
                    && b.r <= rightLimit && !PickParser.normalize(b.text).matches("^[+-]?\\d+(\\.\\d+)?%.*")) {
                if (name.length() > 0) name.append(' ');
                name.append(b.text.trim());
                used.add(b);
                if (nameBox == null || b.t < nameBox.t) nameBox = b;
            }
        }
        if (name.length() == 0) {
            for (PickParser.Box b : boxes) {
                if (b.b > rarityBox.cy() || rarityBox.t - b.b > rarityBox.h() * 3) continue;
                String n = PickParser.normalize(b.text);
                if (!n.matches(".*[a-z]{3,}.*") || n.matches(".*\\d.*") || isUiWord(n)) continue;
                if (nameBox == null || b.b > nameBox.b) nameBox = b;
            }
            if (nameBox != null) {
                final PickParser.Box nb = nameBox;
                for (PickParser.Box b : sortedByX(boxes)) {
                    if (Math.abs(b.cy() - nb.cy()) > nb.h() / 2 || isUiWord(PickParser.normalize(b.text))) continue;
                    if (name.length() > 0) name.append(' ');
                    name.append(b.text.trim());
                    used.add(b);
                    if (b.t < nameBox.t) nameBox = b;
                }
            }
        }
        String cleanName = name.toString().replaceAll("^[\\]\\|1lI!:;. ]+", "").trim();
        if (!cleanName.toLowerCase(Locale.US).matches(".*[a-z]{3,}.*")) { lastFailure = "name not read"; return null; }
        int top = Math.min(rarityBox.t, nameBox == null ? rarityBox.t : nameBox.t);

        // Level label under the icon ("Lvl 31", split by ML Kit into "Lv" "I" "31") marks the icon column
        int lvlNum = 0;
        List<PickParser.Box> lvlGroup = null;
        for (List<PickParser.Box> g : wordGroups(boxes, top, bottom)) {
            StringBuilder sb = new StringBuilder();
            for (PickParser.Box b : g) sb.append(sb.length() > 0 ? " " : "").append(b.text.trim());
            int n = level(sb.toString());
            // The icon's label is inside the card; a background label cut off at the screen edge ("Lvl 48") is not.
            if (n <= 0 || g.get(g.size() - 1).r > rightLimit) continue;
            if (lvlGroup == null || g.get(0).l < lvlGroup.get(0).l) { lvlNum = n; lvlGroup = g; }
        }
        int statLeft = rarityBox.l;
        if (lvlGroup != null) {
            used.addAll(lvlGroup);
            int l = Integer.MAX_VALUE, r = 0;
            for (PickParser.Box b : lvlGroup) { l = Math.min(l, b.l); r = Math.max(r, b.r); }
            statLeft = (l + r) / 2;
        }

        List<PickParser.Box> col = new ArrayList<>();
        col.add(new PickParser.Box(rarity, 0, top - 200, 10, top - 160));
        col.add(new PickParser.Box(cleanName, 0, top - 120, 10, top - 80));
        for (PickParser.Box b : boxes) {
            if (used.contains(b)) continue;
            if (b.cy() <= top || b.cy() >= bottom || b.l < statLeft || b.l > rightLimit) continue;
            col.add(b);
        }
        Item it = PickParser.parseColumn(col);
        // a cloak shows its main stat as two lines (Damage %, Health %) and 1 sub stat up to Rare, 2 from Epic
        // fewer lines = one was lost (saved before without it)
        ItemNames.Entry ne = ItemNames.find(cleanName);
        if (it != null && ne != null && ne.slot == Slot.CLOAK && it.raw != null) {
            int lines = it.raw.length() - it.raw.replace("%", "").length();
            int need = 2 + (ItemMath.tier(rarity) >= 3 ? 2 : 1);
            // one of the two main lines lost (they are always equal): the other one gives it. 2026-12-09, a sweep of
            // 41 reports: 138 cloak popups failed this way ("+10.0%health+29.57%attackspeed", the Damage line
            // not read) and waited for the font reading or the next frame.
            if (lines == need - 1 && mainLost(it)) lines++;
            if (lines < need) it.unreadable++;
        }
        BadgeSampler.Pixels px = pixels;
        if ((it == null || it.unreadable > 0) && px != null) {
            // the stat lines start where the lines ML Kit did read start (the icon to their left would join the rows)
            int sx = Integer.MAX_VALUE;
            for (PickParser.Box b : col) if (b.l > 20 && b.cy() > top && PickParser.normalize(b.text).matches(".*(%|damage|health).*")) sx = Math.min(sx, b.l);
            int x0 = sx == Integer.MAX_VALUE ? statLeft : sx - 12;
            int y0 = nameBox == null ? top : Math.max(top, nameBox.b + 2);
            Item f = fromFont(px, x0, rightLimit, Math.max(y0, rarityBox.b + 2), bottom, rarity, cleanName);
            if (f != null) it = f;
        } else if (it != null && px != null) {
            // ML Kit read it: the font reads it too and, when its reading is complete, it is what the popup says
            // (2026-12-09: a tie between cloaks can come down to 30.11% against 30.01% Double Hit; one digit ML Kit
            // gets wrong would turn the advice). As on Pick One (PickFont).
            int sx = Integer.MAX_VALUE;
            for (PickParser.Box b : col) if (b.l > 20 && b.cy() > top && PickParser.normalize(b.text).matches(".*(%|damage|health).*")) sx = Math.min(sx, b.l);
            int x0 = sx == Integer.MAX_VALUE ? statLeft : sx - 12;
            int y0 = nameBox == null ? top : Math.max(top, nameBox.b + 2);
            Item f = fromFont(px, x0, rightLimit, Math.max(y0, rarityBox.b + 2), bottom, rarity, cleanName);
            String ch = f == null ? null : agree(it, f);
            if (ch != null) {
                Evidence.note("DetailParser.font", ch);
                lastFontFix = ch;
                it.pct.clear();
                it.pct.putAll(f.pct);
                if (f.flatDamage > 0 || f.flatHealth > 0) { it.flatDamage = f.flatDamage; it.flatHealth = f.flatHealth; }
            }
        }
        if (it == null) {
            StringBuilder dump = new StringBuilder();
            for (PickParser.Box b : col) dump.append(" «").append(b.text).append("»@").append(b.l).append(',').append(b.t);
            lastFailure = "stats not read: " + PickParser.lastColumnFailure + " | left=" + statLeft
                    + " top=" + top + " bottom=" + bottom + " right=" + rightLimit + " |" + dump;
            return null;
        }
        if (it.unreadable > 0) { lastFailure = "unreadable stat line: " + it.raw; return null; }
        it.name = Vocab.itemName(cleanName);
        if (lvlNum > 0) it.level = lvlNum;

        Detail d = new Detail();
        d.item = it;
        d.slot = slotFromTitle(boxes, top);
        if (d.slot == null) d.slot = Slot.guess(it);
        if (d.slot == null) lastFailure = "slot not recognized";
        d.equipped = unequip != null;
        if (!d.equipped && d.slot != Slot.CLOAK) return null;   // only the Cloaks screen lists others next to the equipped one
        d.top = top;
        int bb = 0;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if ((n.startsWith("upgr") || n.contains("unequip") || n.equals("equip") || n.contains("reroll")) && b.t >= bottom) bb = Math.max(bb, b.b);
        }
        d.buttonsBottom = bb;
        return d.slot == null ? null : d;
    }

    private static List<PickParser.Box> sortedByX(List<PickParser.Box> boxes) {
        List<PickParser.Box> s = new ArrayList<>(boxes);
        s.sort((x, y) -> Integer.compare(x.l, y.l));
        return s;
    }

    /** Words on the same line with small gaps between them, inside the card's vertical range. */
    static List<List<PickParser.Box>> wordGroups(List<PickParser.Box> boxes, int top, int bottom) {
        List<List<PickParser.Box>> out = new ArrayList<>();
        java.util.Set<PickParser.Box> seen = new java.util.HashSet<>();
        for (PickParser.Box a : sortedByX(boxes)) {
            if (seen.contains(a) || a.cy() <= top || a.cy() >= bottom) continue;
            List<PickParser.Box> g = new ArrayList<>();
            g.add(a);
            seen.add(a);
            PickParser.Box last = a;
            for (PickParser.Box b : sortedByX(boxes)) {
                if (seen.contains(b) || b.l < last.l) continue;
                if (Math.abs(b.cy() - a.cy()) > a.h() / 2) continue;
                if (b.l - last.r > last.h() * 1.2) break;
                g.add(b);
                seen.add(b);
                last = b;
            }
            out.add(g);
        }
        return out;
    }

    /** "Lvl 26", "Lv1 30" (l read as 1), "LvI 5" -> the number after the label. */
    static int level(String raw) {
        String t = raw.toLowerCase(Locale.US).trim().replaceAll("(?<=[a-z|!])\\s+(?=[a-z|!])", "");
        Matcher sp = Pattern.compile("^l[a-z0-9|!]{0,2}\\s+(\\d{1,4})$").matcher(t);
        if (sp.find()) return Integer.parseInt(sp.group(1));
        Matcher m = LEVEL.matcher(PickParser.normalize(raw));
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    static boolean isUiWord(String n) {
        return n.equals("cloaks") || n.equals("wings") || n.equals("equipped") || n.contains("unequip") || n.equals("equip")
                || n.startsWith("upgr") || n.contains("reroll") || n.contains("summon") || n.equals("mining");
    }

    /** Screen titles above the card: "Wings", "Cloaks", ... */
    static Slot slotFromTitle(List<PickParser.Box> boxes, int cardTop) {
        for (PickParser.Box b : boxes) {
            if (b.t >= cardTop) continue;
            String n = PickParser.normalize(b.text);
            if (n.equals("wings") || n.equals("wing")) return Slot.WINGS;
            if (n.equals("cloaks") || n.equals("cloak") || n.equals("capes")) return Slot.CLOAK;
        }
        return null;
    }

    /** Of the last parse: what the font corrected in ML Kit's reading ("" none), for the log. */
    public static volatile String lastFontFix = "";

    /**
     * The font's reading against ML Kit's: null when they agree or the font's is not complete (fewer lines than
     * ML Kit's, or a main stat ML Kit has and the font not); else what differs.
     */
    static String agree(Item ml, Item f) {
        if (f.pct.size() < ml.pct.size()) return null;
        boolean mlMain = ml.flatDamage > 0 || ml.flatHealth > 0, fMain = f.flatDamage > 0 || f.flatHealth > 0;
        if (mlMain && !fMain) return null;
        StringBuilder d = new StringBuilder();
        for (java.util.Map.Entry<String, Double> e : f.pct.entrySet()) {
            Double v = ml.pct.get(e.getKey());
            if (v == null || Math.abs(v - e.getValue()) > 0.005) d.append(e.getKey()).append(' ').append(v).append("->").append(e.getValue()).append(' ');
        }
        for (String k : ml.pct.keySet()) if (!f.pct.containsKey(k)) d.append(k).append(" not in the font's reading ");
        if (mlMain && fMain && Math.abs((ml.flatDamage + ml.flatHealth) - (f.flatDamage + f.flatHealth)) > 0.005 * (f.flatDamage + f.flatHealth))
            d.append("main ").append(ml.flatDamage + ml.flatHealth).append("->").append(f.flatDamage + f.flatHealth);
        return d.length() == 0 ? null : d.toString().trim();
    }

    /** The stat column read with the game's font: an item, or null when a row was not read. */
    static Item fromFont(BadgeSampler.Pixels px, int x0, int x1, int top, int bottom, String rarity, String name) {
        CardReader.Card c;
        try {
            c = CardReader.read(px, x0 - 8, x1, top, bottom);
        } catch (RuntimeException e) {
            return null;
        }
        if (c.unread > 0 || (c.subs.isEmpty() && !c.hasMain())) return null;
        Item it = Item.of(name, Double.isNaN(c.damage) ? 0 : c.damage, Double.isNaN(c.health) ? 0 : c.health);
        it.rarity = rarity;
        it.pct.putAll(c.subs);
        it.raw = "font: " + c.lines;
        return it;
    }

    static String cap(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
