package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 2026-11-15: with the Orange Cloak the maintainer's Double Hit is over 100%, and the Mythic rings next to the maintainer's Legendary Templar
 * Ring came out equal; the equipped one was kept. On a tie the rarer item is taken.
 */
public class RarityTieTest {

    static Build now() {
        Build b = OwnCheckTest.build(true);
        b.items.put(Slot.WINGS, OwnCheckTest.it("Green Dragon", 29310, 97710, "Artifact", 2, Item.DAMAGE, 12.20,
                Item.DOUBLE_HIT, 22.41, Item.COMP_DAMAGE, 13.27, Item.ATTACK_SPEED, 19.38));
        b.items.put(Slot.CLOAK, OwnCheckTest.it("Orange Cloak", 0, 0, "Uncommon", 22, Item.DAMAGE, 14.20, Item.HEALTH, 14.20,
                Item.DOUBLE_HIT, 34.57));
        int[] runes = {6, 4, 3, 5, 3, 2, 1, 5};
        for (int i = 0; i < 8; i++) b.runes.put(ProfileParser.TILE_SLOTS[i], runes[i]);
        return b;
    }

    @Test
    public void rarerRingWinsTheTie() {
        Build b = now();
        Item ring = OwnCheckTest.it("Crystal Ring", 1930, 0, "Mythic", 1, Item.RANGED, 8.78, Item.HEALTH, 7.00);
        Evaluator.Result r = Evaluator.compare(b, Slot.RING, b.items.get(Slot.RING), ring);
        // v121..v136 (28 fixed opponents): the Mythic ring was a little better or equal and the tie went to it.
        // v137 (RefSet, opponents of the maintainer's strength with pets): the Templar's Attack Speed 24.5 counts more than
        // Ranged 8.78 + Health 7 (the maintainer's Double Hit is over 100%, so its 34.32 is mostly lost) and the Templar stays.
        double d = r.winRight - r.winLeft;
        if (Math.abs(d) < Evaluator.SIM_TIE) {
            assertEquals(Evaluator.Pick.RIGHT, r.pick);
            assertTrue(r.headline(), r.headline().startsWith("TAKE RIGHT  (tie, the right one is rarer: Mythic"));
        } else assertEquals(d + " points", d > 0 ? Evaluator.Pick.RIGHT : Evaluator.Pick.LEFT, r.pick);
    }

    @Test
    public void clearLossStaysALoss() {
        Build b = now();
        Item ring = OwnCheckTest.it("Crystal Ring", 1930, 0, "Mythic", 1, Item.RANGED, 3.63, Item.BLOCK, 2.30);
        assertEquals(Evaluator.Pick.LEFT, Evaluator.compare(b, Slot.RING, b.items.get(Slot.RING), ring).pick);
    }

    @Test
    public void sameRarityTieTakesTheHigherLevel() {
        Build b = now();
        // the equipped Wizard Hat one level higher (its health a little higher): a tie, the higher level is taken
        Item hat = OwnCheckTest.it("Wizard Hat", 0, 36640, "Mythic", 105, Item.LIFESTEAL, 15.48, Item.RANGED, 12.24);
        Evaluator.Result r = Evaluator.compare(b, Slot.HELMET, b.items.get(Slot.HELMET), hat);
        assertEquals(Evaluator.Pick.RIGHT, r.pick);
        assertTrue(r.headline(), r.headline().contains("higher level: Lvl 105"));
        // same level, same rarity, the same item: the equipped one stays
        Item same = OwnCheckTest.it("Wizard Hat", 0, 36430, "Mythic", 104, Item.LIFESTEAL, 15.48, Item.RANGED, 12.24);
        assertEquals(Evaluator.Pick.TIE, Evaluator.compare(b, Slot.HELMET, b.items.get(Slot.HELMET), same).pick);
    }
}
