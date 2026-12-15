package com.factsofplay.dungeonrush.engine;

/**
 * Which Pick One screenshots go into a shared report, in what order (2026-11-18: "why I did not move up a rarity is
 * worth a look, why I did not move down is not"):
 *   0  a screen that was not read cleanly
 *   1  a rarer item that was left (an Ancient found next to an Artifact and not taken)
 *   2  a close call (a tie, a tie broken by rarity / level, win chances within 3 points)
 *   3  the rest
 *  -1  never: a less rare item that was left, the usual case once the slot holds a higher rarity, and a weapon of
 *      the other kind left because of the chosen focus (a melee weapon while the focus is ranged)
 */
public final class ShotOrder {
    private ShotOrder() {}

    public static int rank(boolean readOk, boolean close, String equippedRarity, String foundRarity, boolean tookFound) {
        return rank(readOk, close, equippedRarity, foundRarity, tookFound, false);
    }

    /** offFocus: the found item is a weapon of the other kind than the explicit focus (Evaluator's "odak:" note). */
    public static int rank(boolean readOk, boolean close, String equippedRarity, String foundRarity, boolean tookFound,
                           boolean offFocus) {
        if (!readOk) return 0;
        if (offFocus && !tookFound) return -1;
        int te = ItemMath.tier(equippedRarity), tf = ItemMath.tier(foundRarity);
        boolean known = te >= 0 && tf >= 0;
        if (known && tf > te && !tookFound) return 1;
        if (known && tf < te && !tookFound) return -1;
        return close ? 2 : 3;
    }

    /** Short tag for the report line of a rarer item that was left. */
    public static String tag(boolean readOk, String equippedRarity, String foundRarity, boolean tookFound, boolean offFocus) {
        return rank(readOk, false, equippedRarity, foundRarity, tookFound, offFocus) == 1 ? " [RARER, NOT TAKEN]" : "";
    }
}
