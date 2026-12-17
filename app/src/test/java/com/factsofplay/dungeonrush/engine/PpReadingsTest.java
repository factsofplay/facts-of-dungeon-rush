package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** How PP-OCR misreads the game's numbers, from the maintainer's recorded frames (2026-12-11). */
public class PpReadingsTest {

    @Test
    public void powerWithItsQReadAsNine() {
        // an opponent's "3.19q" read "3.199": two decimals and a suffix is how the game writes a power
        assertEquals(3.19e15, ProfileParser.powerValue(new PickParser.Box("3.199", 571, 1046, 783, 1100)), 1e9);
        // a real number with two decimals and no suffix stays no power
        assertEquals(-1, ProfileParser.powerValue(new PickParser.Box("3.19", 571, 1046, 783, 1100)), 0);
        assertEquals(4.5168e14, ProfileParser.powerValue(new PickParser.Box("451.68T", 0, 0, 10, 10)), 1e9);
    }
}
