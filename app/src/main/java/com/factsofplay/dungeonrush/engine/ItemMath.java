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
            // the screen shows 3 significant digits: 1.79K, 47.7K, 7.68K -> at most 0.5% off
            if (Double.isNaN(ex) || Math.abs(shown - ex) > Math.max(0.006 * ex, 6)) continue;
            boolean changed = shown != ex || it.level != lv;
            it.level = lv;
            if (dmgSlot) it.flatDamage = ex; else it.flatHealth = ex;
            return changed;
        }
        return false;
    }

    /** Highest item level seen is 104; leave room for later content. */
    static final int MAX_LEVEL = 150;
}
