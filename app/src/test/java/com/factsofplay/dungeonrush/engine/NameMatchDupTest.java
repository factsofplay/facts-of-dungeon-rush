package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

/** 2026-11-25: one player stored three times (like "rivero", "river0", "river", all 114.79B), each with part of his gear. */
public class NameMatchDupTest {

    @Test
    public void oneEntryPerPlayer() {
        Map<String, double[]> m = new HashMap<>();
        m.put("rivero", new double[]{114.79e9, 300});
        m.put("river0", new double[]{114.79e9, 200});
        m.put("river", new double[]{114.79e9, 100});
        m.put("riverx", new double[]{220e9, 50});      // another player: other power
        m.put("bear71", new double[]{4.32e15, 10});
        Set<String> drop = NameMatch.duplicates(m);
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("river0", "river")), drop);
    }

    @Test
    public void resolvesToTheStoredName() {
        Map<String, Double> m = new HashMap<>();
        m.put("rivero", 114.79e9);
        m.put("dart", 4.68e12);
        assertEquals("rivero", NameMatch.resolve("river0", 114.79e9, m));
        assertEquals("rivero", NameMatch.resolve("river", 114.79e9, m));
        assertEquals("river0", NameMatch.resolve("river0", 120e9, m));   // other power: not him
        assertEquals("dart", NameMatch.resolve("dart", 4.68e12, m));
    }

    /** Report 2026-11-25 13:15: one name read with 0 / O swapped frame by frame, and one cut short (4/8) next to the whole (8/8). */
    @Test
    public void foldedAndCutShortNames() {
        org.junit.Assert.assertTrue(NameMatch.same("kite0100", "kite01O0"));
        org.junit.Assert.assertTrue(NameMatch.same("Hunter23", "Hunter23abc"));
        org.junit.Assert.assertTrue(NameMatch.same("RiverO", "River"));
        org.junit.Assert.assertTrue(!NameMatch.same("Dart", "Darts2"));        // too short to call a cut
        org.junit.Assert.assertTrue(!NameMatch.same("Nadine", "Nathanbridge"));
        Map<String, double[]> m = new HashMap<>();
        m.put("hunter23", new double[]{8.14e12, 200});       // the newer one is the cut reading
        m.put("hunter23abc", new double[]{8.14e12, 100});
        assertEquals(java.util.Collections.singleton("hunter23"), NameMatch.duplicates(m));
        Map<String, Double> p = new HashMap<>();
        p.put("hunter23abc", 8.14e12);
        p.put("kite0100", 7.85e12);
        assertEquals("hunter23abc", NameMatch.resolve("hunter23", 8.14e12, p));
        assertEquals("kite0100", NameMatch.resolve("kite01o0", 7.85e12, p));
    }
}
