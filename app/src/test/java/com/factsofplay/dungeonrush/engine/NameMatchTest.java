package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.HashMap;
import java.util.Map;

public class NameMatchTest {
    @Test
    public void listNameReadDifferently() {
        Map<String, Double> s = new HashMap<>();
        s.put("roverta6", 6.09e12);
        s.put("tavro", 1.02e12);
        s.put("tigra69", 774.75e9);
        s.put("mirabel", 759.55e9);
        // 2026-11-20: the list read "rovertaó"
        assertEquals("roverta6", NameMatch.find("rovertaó", 6.09e12, s));
        // a different power is somebody else
        assertNull(NameMatch.find("rovertaó", 2.0e12, s));
        // short names: one character only
        assertEquals("tavro", NameMatch.find("tavr0", 1.02e12, s));
        // two letters really different (0/O is one letter, folded: "taxr0" is one off since v186)
        assertNull(NameMatch.find("taxq0", 1.02e12, s));
        // two candidates with the same power and a near name: no guess
        s.put("tigra68", 770e9);
        assertNull(NameMatch.find("tigra6", 772e9, s));
    }

    /** 2026-12-02: a 3-letter i / j name read three ways on one opening; stored under three keys, the list said "?". */
    @Test
    public void iAndJAreOneLetter() {
        assertTrue(NameMatch.same("jji", "iij"));
        assertTrue(NameMatch.same("ijj", "jij"));
        Map<String, Double> s = new HashMap<>();
        s.put("jji", 5.91e12);
        s.put("iij", 5.91e12);
        s.put("?", 5.91e12);
        Map<String, double[]> st = new HashMap<>();
        st.put("jji", new double[]{5.91e12, 1});
        st.put("iij", new double[]{5.91e12, 2});
        assertEquals(1, NameMatch.duplicates(st).size());
        s.remove(NameMatch.duplicates(st).iterator().next());
        String kept = s.containsKey("jji") ? "jji" : "iij";
        assertEquals(kept, NameMatch.find("ijj", 5.91e12, s));
        assertEquals(kept, NameMatch.find("jij", 5.91e12, s));
    }

    /** No name read ("?"): the one named player at exactly that power; never matched by its look. */
    @Test
    public void unreadNameGoesByPower() {
        Map<String, Double> s = new HashMap<>();
        s.put("jji", 5.91e12);
        s.put("old cat", 5.88e12);
        assertTrue(NameMatch.unread("?"));
        assertFalse(NameMatch.unread("jji"));
        assertFalse(NameMatch.same("?", "a"));
        assertEquals("jji", NameMatch.resolve("?", 5.91e12, s));
        assertEquals("?", NameMatch.resolve("?", 5.90e12, s));
        s.put("xyz", 5.91e12);   // two players at that power: no guess
        assertEquals("?", NameMatch.resolve("?", 5.91e12, s));
        // a named reading never resolves to the unread key
        Map<String, Double> u = new HashMap<>();
        u.put("?", 5.91e12);
        assertEquals("jji", NameMatch.resolve("jji", 5.91e12, u));
    }

    /** 2026-12-02 (v185): a 3-letter i / j name at 6.27T also read "ij" and "jj"; his pets went to "ij" and the list found two. */
    @Test
    public void shortNameWithALetterDropped() {
        assertTrue(NameMatch.same("ij", "jji"));
        assertTrue(NameMatch.same("jj", "jji"));
        assertTrue(NameMatch.same("ijj", "ij"));
        assertFalse(NameMatch.same("ab", "jji"));
        Map<String, double[]> st = new HashMap<>();
        st.put("jji", new double[]{6.27e12, 1});
        st.put("ij", new double[]{6.27e12, 2});
        assertEquals(java.util.Collections.singleton("ij"), NameMatch.duplicates(st));
        Map<String, Double> s = new HashMap<>();
        s.put("jji", 6.27e12);
        s.put("marcel", 45.02e12);
        assertEquals("jji", NameMatch.find("jj", 6.27e12, s));
        assertEquals("jji", NameMatch.find("ijj", 6.27e12, s));
        assertEquals("jji", NameMatch.resolve("ij", 6.27e12, s));
    }
}
