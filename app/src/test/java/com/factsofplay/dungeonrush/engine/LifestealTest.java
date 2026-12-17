package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Lifesteal against Health (2026-11-15, the maintainer's build at 56% Lifesteal): in simulated fights against the opponent set
 * Health wins more. The DPS x EHP score used to say the opposite (FIGHT = 1 s of healing).
 */
public class LifestealTest {

    /**
     * Since 2026-11-28 close calls are averaged over 3 draws of the opponent set and differences under 1.5 points are
     * a tie: the Health hat is +0.8 points, so it is no longer a reason to swap, but it must not come out worse.
     */
    @Test
    public void healthHatBeatsLifestealHat() {
        Build b = OwnCheckTest.build(true);
        Item cur = b.items.get(Slot.HELMET);   // Wizard Hat: +15.48% Lifesteal, +12.24% Ranged
        Item hp = Item.of("Wizard Hat", 0, 36430).rarity("Mythic").add(Item.HEALTH, 11.67).add(Item.RANGED, 12.24);
        hp.level = 104;
        Evaluator.Result r = Evaluator.compare(b, Slot.HELMET, cur, hp);
        assertTrue(r.winLeft + " -> " + r.winRight, r.winRight > r.winLeft);
        assertTrue(r.refInfo, r.refInfo.contains("close call: average of"));
        assertTrue(r.pick.name(), r.pick != Evaluator.Pick.LEFT);
    }

    @Test
    public void simulationIsRepeatable() {
        Build b = OwnCheckTest.build(true);
        PvpSim.Fighter me = PvpSim.of(b);
        assertEquals(RefSet.of(b).win(me), RefSet.of(b).win(me), 0);
    }
}
