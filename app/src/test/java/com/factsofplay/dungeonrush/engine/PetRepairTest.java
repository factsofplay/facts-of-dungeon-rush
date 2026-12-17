package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The maintainer's pets (KARAKTER screen, 2026-11-15): Storm Eye was stored as "600 / 2"; the others are consistent. */
public class PetRepairTest {
    @Test
    public void inconsistentValueIsRecomputed() {
        Object[][] pets = {{"Blaze Tail", 945, 1260}, {"Frost Claw", 300, 3000}, {"Flame Wing", 119, 159}, {"Snow Fang", 81, 243},
                {"Life Horn", 41, 412}, {"Spark Mouse", 41, 55}, {"Ember Fist", 29, 87}, {"Magic Wool", 14, 140}};
        for (Object[] p : pets) {
            double[] r = CompanionParser.repair((String) p[0], (Integer) p[1], (Integer) p[2]);
            assertEquals((String) p[0], (Integer) p[1], r[0], 1e-9);
            assertEquals((String) p[0], (Integer) p[2], r[1], 1e-9);
        }
        double[] storm = CompanionParser.repair("Storm Eye", 600, 2);
        assertEquals(600, storm[0], 1e-9);
        assertEquals(1800, storm[1], 1e-9);   // 900 + 45 x 20
        // the other way round, and a rounded "1.80K" stays
        assertEquals(600, CompanionParser.repair("Storm Eye", 6, 1800)[0], 1e-9);
        assertEquals(1800, CompanionParser.repair("Storm Eye", 600, 1800)[1], 1e-9);
        // unknown pet: unchanged
        assertEquals(2, CompanionParser.repair("Nobody", 600, 2)[1], 1e-9);
    }
}
