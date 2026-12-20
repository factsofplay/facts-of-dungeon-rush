package com.factsofplay.dungeonrush.engine;

import java.util.Locale;

/**
 * Exact flat stats of normal items, as the game computes them:
 *
 *   value = round( base[slot] * 10^(tier/2) * (1 + 0.015 * level) )
 *
 * base: melee weapon 9, ranged weapon 7, gloves 6, ring 6, helmet 45,
 * shield/quiver 30, necklace 20. tier: Common 0 ... Artifact 6.
 * The screen rounds to 0.01K, so the OCR value is replaced by the exact one, but only when the two
 * agree (a mismatch means OCR misread the rarity or level, and then the screen value is kept).
 */
public final class ItemMath {
    private ItemMath() {}

    // Rarity order of the game: the tier index is the position. Above Artifact not seen on screen
    // yet; refine() only applies a value that matches the screen, so a wrong guess there changes nothing.
    static final String[] TIERS = {"common", "uncommon", "rare", "epic", "legendary", "mythic", "artifact", "ancient", "immortal", "divine", "ultimate"};

    public static int tier(String rarity) {
        if (rarity == null) return -1;
        String r = rarity.toLowerCase(Locale.US).replaceAll("[^a-z]", "");
        for (int i = 0; i < TIERS.length; i++) if (r.equals(TIERS[i])) return i;
        return -1;
    }

    /** NaN when this slot / item is not covered. */
    public static double exact(Slot slot, Item it) {
        return exactAt(slot, it, it.level);
    }

    static double base(Slot slot, Item it) {
        switch (slot) {
            case WEAPON:
                String k = it.weaponKind();
                if (k == null) return Double.NaN;
                return "ranged".equals(k) ? 7 : 9;
            case GLOVES: case RING: return 6;
            case HELMET: return 45;
            case OFFHAND: return 30;
            case NECKLACE: return 20;
            default: return Double.NaN;
        }
    }

    static double exactAt(Slot slot, Item it, int level) {
        int t = tier(it.rarity);
        double base = base(slot, it);
        if (t < 0 || level <= 0 || Double.isNaN(base)) return Double.NaN;
        return Math.rint(base * Math.pow(Math.sqrt(10), t) * (1 + 0.015 * level));
    }

    /**
     * Replaces the rounded screen value with the exact one when they agree. Returns true if changed.
     * The level is checked too: OCR reads "Lvl 98" as 198 ("l" taken for a 1) or loses it, so the level
     * that fits the shown value is tried: as read, without the extra leading 1, and solved from the value.
     */
    public static boolean refine(Slot slot, Item it) {
        int t = tier(it.rarity);
        double base = base(slot, it);
        if (t < 0 || Double.isNaN(base)) return false;
        boolean dmgSlot = slot == Slot.WEAPON || slot == Slot.GLOVES || slot == Slot.RING;
        double shown = dmgSlot ? it.flatDamage : it.flatHealth;
        if (shown <= 0) return false;
        int solved = (int) Math.round((shown / (base * Math.pow(Math.sqrt(10), t)) - 1) / 0.015);
        int[] tries = {it.level, it.level > 100 ? it.level - 100 : -1, solved};
        for (int lv : tries) {
            if (lv < 1 || lv > MAX_LEVEL) continue;
            double ex = exactAt(slot, it, lv);
            if (Double.isNaN(ex) || !close(shown, ex)) continue;
            boolean changed = shown != ex || it.level != lv;
            it.level = lv;
            if (dmgSlot) it.flatDamage = ex; else it.flatHealth = ex;
            return changed;
        }
        return false;
    }

    private static final Slot[] DAMAGE_SLOTS = {Slot.WEAPON, Slot.GLOVES, Slot.RING};
    private static final Slot[] HEALTH_SLOTS = {Slot.HELMET, Slot.OFFHAND, Slot.NECKLACE};

    /**
     * Whether an item's level agrees with its main stat: for the slot its name tells (Slot.guess), else for any slot
     * with that main stat (a Pick One read by its cards has no build to ask). A level badge read wrong ("Lvl 3" as 35)
     * or not at all fails it; a level one off may still pass where the screen's 3 digits cover two levels. True when it
     * cannot be checked: no rarity of the table, or no main stat.
     */
    public static boolean levelFits(Item it) {
        if (tier(it.rarity) < 0 || shown(it) <= 0) return true;
        Slot named = named(it);
        return it.level >= 1 && it.level <= MAX_LEVEL
                && fitsAt(it, it.level, named != null ? new Slot[]{named} : it.flatDamage > 0 ? DAMAGE_SLOTS : HEALTH_SLOTS);
    }

    /**
     * A level that does not agree with the main stat (levelFits) is set to the one level that does and whose digits are
     * among those read: a part of the item's picture next to the badge read as a digit after the level ("Lvl 3" as 35,
     * 5 as 55, 6 as 65 on one bow in the reports up to issue #30), or the level not read at all (every level then).
     * Only for a slot its name tells; with no such level, or two, the level stays as read.
     */
    public static void settleLevel(Item it) {
        if (levelFits(it)) return;
        Slot named = named(it);
        if (named == null) return;
        String read = it.level > 0 ? String.valueOf(it.level) : "";
        int found = 0;
        for (int lv = 1; lv <= MAX_LEVEL; lv++) {
            if (!read.isEmpty() && !read.contains(String.valueOf(lv)) || !fitsAt(it, lv, named)) continue;
            if (found > 0) return;
            found = lv;
        }
        if (found > 0) it.level = found;
    }

    private static double shown(Item it) {
        return it.flatDamage > 0 ? it.flatDamage : it.flatHealth;
    }

    /** The slot the item's name tells, when it has the item's main stat and a base here; else null. */
    private static Slot named(Item it) {
        Slot s = Slot.guess(it);
        if (s == null || Double.isNaN(base(s, it))) return null;
        for (Slot k : it.flatDamage > 0 ? DAMAGE_SLOTS : HEALTH_SLOTS) if (k == s) return s;
        return null;
    }

    private static boolean fitsAt(Item it, int level, Slot... slots) {
        for (Slot s : slots) {
            double ex = exactAt(s, it, level);
            if (!Double.isNaN(ex) && close(shown(it), ex)) return true;
        }
        return false;
    }

    /** The screen shows 3 significant digits: 1.79K, 47.7K, 7.68K -> at most 0.5% off. */
    private static boolean close(double shown, double exact) {
        return Math.abs(shown - exact) <= Math.max(0.006 * exact, 6);
    }

    /** Highest item level seen is 104; leave room for later content. */
    static final int MAX_LEVEL = 150;
}
