package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/**
 * My profile opened on the Dungeon screen with an event timer at the left edge (2026-11-22, 49a252dc: "1d 2h" at the
 * height of the power). ML Kit gives words, "1d" reads as a power of 1 D (1e33) and was taken as the profile's power:
 * the popup's geometry hung on the timer and the check never said anything.
 */
public class OwnTimerTest {
    @Test
    public void thePowerIsTheCentredOne() {
        for (java.util.List<PickParser.Box> bx : java.util.Arrays.asList(Fixtures.boxes("49a252dc"), Fixtures.words("49a252dc"))) {
            ProfileParser.Profile p = ProfileParser.parseOwn(bx, 1182, 2576);
            assertNotNull(p);
            assertEquals("mloqr", p.name);
            assertEquals(708.53e9, p.power, 1e7);
            assertTrue(p.stats.containsKey(Item.ATTACK_SPEED));
            assertEquals(162.38, p.stats.get(Item.ATTACK_SPEED), 1e-6);
        }
    }
}
