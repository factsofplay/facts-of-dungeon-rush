package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An item popup over my OWN profile (issue #1, 2026-12-15): the user opens their own profile and taps an item; the popup is the
 * one an opponent's items show (OtherItemParser), and the item goes into the stored gear for its slot, as a Pick One
 * "Equipped" card would put it. Until then only Pick One kept the gear, so the profile check found 33 differences.
 *
 *   Immortal
 *   +7 Void Javelin [Range]
 *   (icon)  Damage 110.56K
 *           +9.04% Critical Chance
 *   Lvl 4   +25.63% Attack Speed
 *           +83.48% Critical Damage
 *
 * The "+7" is the slot's rune. As on an opponent's popups, the flat Damage / Health of the six forge items includes
 * it, the wing's and the cloak's main % do not; the stored gear holds values without the rune (Item), so the forge
 * items' flat value is divided by the rune's bonus. The profile's own stat list goes on under the popup; the popup's
 * lines end at the first wide gap.
 */
public final class OwnItemParser {
    private OwnItemParser() {}

    /** What the popup shows. */
    public static final class OwnItem {
        public Slot slot;
        /** Name, rarity, level, sub stats; the flat values as shown (forge items with their rune). */
        public Item shown;
        /** The rune before the name ("+7"), -1 when not read. */
        public int rune = -1;

        /** The item as the stored gear holds it (no rune in the flat values), with this rune or the stored one's. */
        public Item stored(int storedRune) {
            Item it = shown.copy();
            int r = rune >= 0 ? rune : storedRune;
            if (slot != Slot.WINGS && slot != Slot.CLOAK && r > 0) {
                it.flatDamage /= Build.runeMult(r);
                it.flatHealth /= Build.runeMult(r);
            }
            return it;
        }

        /** For the two-frame rule and the log. */
        public String describe() {
            return slot + " " + (rune >= 0 ? "+" + rune + " " : "") + shown.rarity + " Lvl " + shown.level + " " + shown.describe();
        }
    }

    /** Why the last item popup over my profile was not read (for the app log), "" otherwise. */
    public static String lastFailure = "";
    /** The slot of the popup lastFailure is about, and its item as far as it was read; null when not known. */
    public static Slot failedSlot;
    public static Item failedItem;

    static final Pattern RUNE = Pattern.compile("^\\+\\s*(\\d{1,2})(?!\\d)");
    static final Pattern STAT_START = Pattern.compile("^([+-]?\\d+(\\.\\d+)?%|(damage|health)\\d).*");
    /**
     * A row's value ("+33.6%"), not the bare number of the level badge beside the third row: "Lvl 104" ends so near to
     * that row that its 104 was taken for the row's value and the row was dropped (issue #48).
     */
    static final Pattern VALUE = Pattern.compile("^(?:[+-]\\d|\\d[\\d.]*[.%]).*");
    /** "Lvl", "LvI", "LLv1", "1vl": the label, its number a separate word. */
    static final Pattern LEVEL_LABEL = Pattern.compile("^[cl1i|]{0,2}v[l1i|.]?$");
    /** "Lvl4", "Lv.12": label and number in one word. */
    static final Pattern LEVEL_JOINED = Pattern.compile("^[l1i|]{1,2}v[l1i|.][^a-z0-9]{0,2}(\\d{1,3})$");

    /**
     * Null when no item popup of my own profile is on screen, or it was not read (lastFailure says why; empty for a
     * pet popup or anything not an item).
     */
    public static OwnItem parse(List<PickParser.Box> boxes, int screenW, int screenH) {
        lastFailure = "";
        failedSlot = null;
        failedItem = null;
        if (!OtherItemParser.popupShown(boxes)) return null;
        // my own profile, not another player's: the profile check's own test (Report and Battle, no Add Friend, the
        // popup's name is the top bar's)
        if (ProfileParser.parseOwn(boxes, screenW, screenH) == null) return null;
        OtherItemParser.OtherItem o = OtherItemParser.parse(boxes);
        if (o == null) { lastFailure = OtherItemParser.lastFailure; return null; }
        return read(boxes, o);
    }

    /** The popup of item o, whoever's it is; null when it was not read completely (lastFailure). */
    static OwnItem read(List<PickParser.Box> boxes, OtherItemParser.OtherItem o) {
        PickParser.Box nb = o.nameBox;
        failedSlot = o.slot;
        failedItem = Item.of(Vocab.itemName(o.name), o.damage, o.health);

        String rarity = rarity(boxes, nb);
        if (rarity == null) { lastFailure = o.name + ": no rarity"; return null; }

        List<PickParser.Box> lines = statLines(boxes, nb);
        if (lines.isEmpty()) { lastFailure = o.name + ": no stat lines"; return null; }
        List<Integer> rows = joinWrapped(boxes, lines);
        if (rowLost(rows)) { lastFailure = o.name + ": a row between two stat rows was not read"; return null; }
        String name = (PickParser.exceptionalTag(OtherItemParser.rowText(boxes, nb, false)) ? "[EXP] " : "") + Vocab.itemName(o.name);
        List<PickParser.Box> col = new ArrayList<>();
        col.add(new PickParser.Box(rarity, 0, nb.t - 200, 10, nb.t - 160));
        col.add(new PickParser.Box(name, 0, nb.t - 120, 10, nb.t - 80));
        col.addAll(lines);
        Item it = PickParser.parseColumn(col);
        if (it == null) { lastFailure = o.name + ": stats not read: " + PickParser.lastColumnFailure; return null; }
        failedItem = it;
        if (o.slot == Slot.CLOAK) {
            // the main stat as two equal lines, 1 sub stat up to Rare, 2 from Epic (as on the Cloaks screen)
            int n = it.raw.length() - it.raw.replace("%", "").length();
            int need = 2 + (ItemMath.tier(rarity) >= 3 ? 2 : 1);
            if (n == need - 1 && DetailParser.mainLost(it)) n++;
            if (n < need) it.lacks(n + " of " + need + " lines");
        } else {
            // a main value the font read from the pixels where OCR did not (OtherItemParser)
            if (it.flatDamage <= 0 && o.damage > 0) it.flatDamage = o.damage;
            if (it.flatHealth <= 0 && o.health > 0) it.flatHealth = o.health;
        }
        if (it.unreadable > 0) { lastFailure = o.name + ": unreadable stat line (" + it.lack + "): " + it.raw; return null; }
        PickParser.Box last = lines.get(lines.size() - 1);
        int lastRow = rows.get(rows.size() - 1);
        BadgeSampler.Pixels px = OtherItemParser.pixels;
        if (px != null && lines.size() > 1 && CardRows.textUnder(px, last.l, last.l + 8 * last.h(), lastRow, pitch(rows), 2 * last.h())) {
            lastFailure = o.name + ": text under the last read stat row: " + it.raw;
            return null;
        }
        boolean dmgSlot = o.slot == Slot.WEAPON || o.slot == Slot.GLOVES || o.slot == Slot.RING;
        boolean hpSlot = o.slot == Slot.HELMET || o.slot == Slot.OFFHAND || o.slot == Slot.NECKLACE;
        if (dmgSlot && it.flatDamage <= 0 || hpSlot && it.flatHealth <= 0 || o.slot == Slot.WINGS && (it.flatDamage <= 0 || it.flatHealth <= 0)) {
            lastFailure = o.name + ": Damage/Health line not read: " + it.raw;
            return null;
        }
        it.name = name;
        it.rarity = rarity;
        if (o.slot == Slot.WEAPON) it.weaponType = o.weaponKind != null ? o.weaponKind : it.weaponKind();
        it.level = level(boxes, nb, lines);

        OwnItem out = new OwnItem();
        out.slot = o.slot;
        out.shown = it;
        out.rune = rune(boxes, nb);
        return out;
    }

    /**
     * Puts the item into the build for its slot (and the rune, when the popup showed it). False when the build already
     * holds it: same stats, rarity, level and rune.
     */
    public static boolean apply(Build b, OwnItem o) {
        Item it = o.stored(b.rune(o.slot));
        Item cur = b.items.get(o.slot);
        if (lost(b, o) != null) return false;
        boolean sameRune = o.rune < 0 || o.rune == b.rune(o.slot);
        if (sameRune && cur != null && StoredItem.same(cur, it)) return false;
        b.items.put(o.slot, it);
        if (o.rune >= 0) b.runes.put(o.slot, o.rune);
        return true;
    }

    /** The stored item's lines this reading of the same item lacks ("+73.77% Crit Damage"); null when it lacks none. */
    public static String lost(Build b, OwnItem o) {
        Item cur = b.items.get(o.slot), it = o.stored(b.rune(o.slot));
        if (cur == null) return null;
        boolean incomplete = o.slot == Slot.WINGS ? StoredItem.incompleteWing(cur, it) : StoredItem.incomplete(cur, it);
        return incomplete ? StoredItem.lost(cur, it) : null;
    }

    /** The smallest step between two of the popup's stat rows. */
    private static int pitch(List<Integer> rows) {
        int min = Integer.MAX_VALUE;
        for (int i = 1; i < rows.size(); i++) min = Math.min(min, rows.get(i) - rows.get(i - 1));
        return min;
    }

    /** The rows are evenly spaced: a step of more than one and a half is a row that was not read. */
    private static boolean rowLost(List<Integer> rows) {
        for (int i = 1; i < rows.size(); i++)
            if (rows.get(i) - rows.get(i - 1) > 1.5 * pitch(rows)) return true;
        return false;
    }

    /**
     * A long stat name goes on in the next row ("+24.08% Companion" / "Damage", an opponent's Vampire Cloak): the rest is
     * put to its line, where the two together are a stat's name. Letters that are not such a rest are the name of a row
     * whose value was not read. Returns the middle of every row.
     */
    private static List<Integer> joinWrapped(List<PickParser.Box> boxes, List<PickParser.Box> lines) {
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PickParser.Box l = lines.get(i);
            rows.add(l.cy());
            int until = i + 1 < lines.size() ? lines.get(i + 1).t : l.b + 2 * l.h();
            for (PickParser.Box b : boxes) {
                if (b.t < l.b - l.h() / 4 || b.cy() >= until || Math.abs(b.l - l.l) > l.h()) continue;
                String rest = OtherItemParser.rowText(boxes, b, true);
                if (!statName(l.text + rest)) continue;
                rows.add(b.cy());
                lines.set(i, new PickParser.Box(l.text + " " + rest, l.l, l.t, l.r, l.b));
                break;
            }
        }
        return rows;
    }

    /** "+24.08% Companion Damage": a value and a whole stat name. */
    private static boolean statName(String line) {
        String n = PickParser.normalize(line).replaceFirst("^[+-]?[\\d.]+%", "");
        for (String[] l : StatReader.LABELS) if (n.equals(PickParser.normalize(l[0]))) return true;
        return false;
    }

    /** The popup's rarity word nearest the name row (above it on items, under it on cloaks). */
    static String rarity(List<PickParser.Box> boxes, PickParser.Box nb) {
        String best = null;
        int bestD = Integer.MAX_VALUE;
        for (PickParser.Box b : boxes) {
            String n = b.text.trim().toLowerCase(Locale.ROOT);
            if (!OtherItemParser.RARITY_WORD.matcher(n).matches()) continue;
            int d = Math.abs(b.cy() - nb.cy());
            if (d > 4 * nb.h() || d >= bestD) continue;
            String r = Vocab.rarity(n);
            if (r == null) continue;
            best = r;
            bestD = d;
        }
        return best;
    }

    /** The "+7" in front of the name, -1 when there is none. */
    static int rune(List<PickParser.Box> boxes, PickParser.Box nb) {
        int from = nb.l - 3 * nb.h();
        PickParser.Box first = null;
        for (PickParser.Box b : OtherItemParser.row(boxes, nb))
            if (b.l >= from && (first == null || b.l < first.l)) first = b;
        if (first == null) return -1;
        // "[EXP] +7 Infernal Cape": a tag before the rune
        String t = OtherItemParser.rowText(boxes, first, true).replaceFirst("^[\\[(][A-Za-z]{2,5}[\\])|lI1]\\s*", "");
        Matcher m = RUNE.matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    /**
     * The popup's stat lines under the name, each row's words joined from where its value starts: they follow one
     * another closely, and the first wide gap ends them (the profile's stat list under the popup).
     */
    static List<PickParser.Box> statLines(List<PickParser.Box> boxes, PickParser.Box nb) {
        int h = nb.h();
        List<PickParser.Box> starts = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            if (b.t <= nb.t + h / 2 || b.t > nb.b + 12 * h) continue;
            if (!STAT_START.matcher(PickParser.normalize(OtherItemParser.rowText(boxes, b, true))).matches()) continue;
            boolean leftmost = true;   // "+33.6% Damage": the "Damage" of a row is no line of its own
            for (PickParser.Box s : boxes)
                if (s != b && s.l < b.l && Math.abs(s.cy() - b.cy()) <= b.h() / 2 && b.l - s.r <= 2 * h
                        && VALUE.matcher(PickParser.normalize(s.text)).matches()) leftmost = false;
            if (leftmost) starts.add(b);
        }
        starts.sort((x, y) -> Integer.compare(x.t, y.t));
        List<PickParser.Box> out = new ArrayList<>();
        int lastB = nb.b;
        for (PickParser.Box s : starts) {
            if (!out.isEmpty() && Math.abs(s.cy() - out.get(out.size() - 1).cy()) <= s.h() / 2) continue;   // same row
            if (s.t - lastB > 2 * h) break;
            String text = OtherItemParser.rowText(boxes, s, true);
            int r = s.r;
            for (PickParser.Box b : OtherItemParser.row(boxes, s)) if (b.l >= s.l && b.l - r <= 2 * s.h()) r = Math.max(r, b.r);
            out.add(new PickParser.Box(text, s.l, s.t, r, s.b));
            lastB = s.b;
        }
        return out;
    }

    /** The level label under the picture, left of the stat lines ("Lvl 4", "LLv1" "4"); 0 when not read. */
    static int level(List<PickParser.Box> boxes, PickParser.Box nb, List<PickParser.Box> lines) {
        int colLeft = Integer.MAX_VALUE, bottom = nb.b;
        for (PickParser.Box l : lines) { colLeft = Math.min(colLeft, l.l); bottom = Math.max(bottom, l.b); }
        for (PickParser.Box b : boxes) {
            if (b.r > colLeft || b.t <= nb.b - nb.h() / 2 || b.t > bottom + nb.h()) continue;
            String n = PickParser.normalize(b.text);
            Matcher j = LEVEL_JOINED.matcher(n);
            if (j.matches()) return Integer.parseInt(j.group(1));
            if (!LEVEL_LABEL.matcher(n).matches()) continue;
            for (PickParser.Box d : boxes)
                if (d != b && d.l >= b.l && d.l - b.r <= b.h() && Math.abs(d.cy() - b.cy()) <= b.h() / 2 && d.text.trim().matches("\\d{1,3}"))
                    return Integer.parseInt(d.text.trim());
        }
        return 0;
    }
}
