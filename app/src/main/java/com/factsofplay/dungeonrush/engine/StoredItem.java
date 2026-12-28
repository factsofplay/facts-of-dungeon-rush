package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A reading of an equipped item against the stored one of its slot. An item never loses a line in the game, so a reading
 * of the same item (name, rarity, level, main stat) with only a part of its lines is an incomplete one, not a new item
 * (issue #48: the ring's "+73.77% Critical Damage" was dropped from the stored gear that way).
 */
public final class StoredItem {
    private StoredItem() {}

    /** The screen's 3 digits and the rune's division: as ItemMath takes a shown value for the exact one. */
    private static final double MAIN_OFF = 0.006;
    /** Lines a reading may lack and still be known as the stored item. */
    private static final int LOST_MAX = 2;

    /** Same item with the same lines; the "[EXP]" tag, the lines' order and an unread level do not count. */
    public static boolean same(Item stored, Item read) {
        return sameName(stored, read) && sameLevel(stored, read) && sameMain(stored, read)
                && stored.pct.size() == read.pct.size() && linesIn(read, stored);
    }

    /** The read item is the stored one with some of its lines missing. */
    public static boolean incomplete(Item stored, Item read) {
        return sameName(stored, read) && sameLevel(stored, read) && sameMain(stored, read) && fewerLines(stored, read);
    }

    /** Wings: an upgrade raises level and main stats, so only the lines are compared; a wing's name fixes their number. */
    static boolean incompleteWing(Item stored, Item read) {
        return sameName(stored, read) && fewerLines(stored, read);
    }

    private static boolean fewerLines(Item stored, Item read) {
        int lost = stored.pct.size() - read.pct.size();
        return lost > 0 && lost <= LOST_MAX && !read.pct.isEmpty() && linesIn(read, stored);
    }

    /** The stored lines the reading lacks, for the log: "+73.77% Crit Damage". */
    public static String lost(Item stored, Item read) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : stored.pct.entrySet())
            if (!read.pct.containsKey(e.getKey())) out.add(String.format(Locale.US, "%+.2f%% %s", e.getValue(), Labels.tr(e.getKey())));
        return String.join(", ", out);
    }

    /**
     * The equipped card of a Pick One read incompletely: when it is a stored item, the stored one is put in its place, so
     * the verdict is made with all its lines. Returns the lines put back (for the log), null when nothing was changed.
     */
    public static String complete(Build b, PickParser.Pick p) {
        for (Item stored : b.items.values()) {
            // a stored item that is short of a line itself (stored by 1.2.0) proves nothing about the card
            if (!whole(stored) || !incomplete(stored, p.left)) continue;
            String lines = lost(stored, p.left);
            p.left.pct.clear();
            p.left.pct.putAll(stored.pct);
            p.left.unreadable = 0;
            p.left.lack = "";
            p.leftCompleted();
            return lines;
        }
        return null;
    }

    /** The two readings are of one item: name, rarity, level (where both have it) and main stat. */
    static boolean sameItem(Item a, Item b) {
        return sameName(a, b) && sameLevel(a, b) && sameMain(a, b);
    }

    /** The slots whose stored item is short of a line by its rarity's count. Not for wings, cloaks and unknown rarities: those have no fixed count here. */
    static List<Slot> shortOnes(Build b) {
        List<Slot> out = new ArrayList<>();
        for (Map.Entry<Slot, Item> e : b.items.entrySet())
            if (e.getKey() != Slot.WINGS && e.getKey() != Slot.CLOAK && !whole(e.getValue())) out.add(e.getKey());
        return out;
    }

    private static boolean whole(Item it) {
        int exceptional = 0;
        for (String k : it.pct.keySet()) if (Item.exceptional(k)) exceptional++;
        return PickParser.missing(it.rarity, it.pct.size() - exceptional, exceptional, PickParser.exceptionalTag(it.name)) == null;
    }

    private static boolean sameName(Item a, Item b) {
        return key(a.name).equals(key(b.name)) && !key(a.name).isEmpty() && key(a.rarity).equals(key(b.rarity));
    }

    private static String key(String s) {
        // the "[EXP]" with a bracket misread or lost ("EXP] Crimson Backpack") is no part of the name; no item's name starts so
        return s == null ? "" : IconLearner.bareName(s).toLowerCase(Locale.US).replace('×', 'x').replaceAll("[^a-z]", "").replaceFirst("^exp", "");
    }

    private static boolean sameLevel(Item a, Item b) {
        return a.level == b.level || a.level <= 0 || b.level <= 0;
    }

    private static boolean sameMain(Item a, Item b) {
        return near(a.flatDamage, b.flatDamage) && near(a.flatHealth, b.flatHealth);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= MAIN_OFF * Math.max(a, b);
    }

    private static boolean linesIn(Item part, Item whole) {
        for (Map.Entry<String, Double> e : part.pct.entrySet()) {
            Double v = whole.pct.get(e.getKey());
            if (v == null || Math.abs(v - e.getValue()) > 0.005) return false;
        }
        return true;
    }
}
