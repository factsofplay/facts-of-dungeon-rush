package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** Where the runes should go (RuneAdvice, 2026-12-06). */
public class RuneAdviceTest {

    @Test
    public void everyDistinctLayoutOnce() {
        List<int[]> all = new ArrayList<>();
        RuneAdvice.perm(new int[]{7, 7, 6, 8, 6, 0, 5, 0}, 0, all, new HashSet<>());
        assertEquals(8 * 7 * 6 * 5 * 4 * 3 * 2 / (2 * 2 * 2), all.size());   // the maintainer's six runes: 5040
    }

    /** Merge All as the game does it: the maintainer's 2026-12-06 runes, all taken off, became 8, 8, 3, 3. */
    @Test
    public void mergeAllLikeTheGame() {
        assertEquals("[8, 8, 3, 3]", RuneAdvice.mergeAll(java.util.Arrays.asList(7, 7, 6, 8, 6, 3, 6, 3)).toString());
        assertEquals("[2]", RuneAdvice.mergeAll(java.util.Arrays.asList(1, 1, 1)).toString());
        assertEquals("[3, 1]", RuneAdvice.mergeAll(java.util.Arrays.asList(1, 1, 1, 1, 2, 2)).toString());
    }

    /** A rune not on and an empty slot: it goes on even when the gain is below the noise. */
    @Test
    public void aRuneNotOnIsAlwaysPutOn() {
        RefSet.stored = Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Map<Slot, Integer> now = new EnumMap<>(Slot.class);
        for (Slot s : Slot.values()) now.put(s, 0);
        now.put(Slot.WINGS, 8);
        now.put(Slot.CLOAK, 8);
        for (Slot s : Slot.values()) b.runes.put(s, now.get(s));
        RuneAdvice.Result r = RuneAdvice.best(b, now, java.util.Arrays.asList(1), 1, null);
        assertTrue(r.describe(), r.change());
        int on = 0;
        for (int v : r.best.values()) if (v > 0) on++;
        // two +8 dismantled into +7s on every slot beat them (2026-12-07): then the steps say how
        if (r.steps == null) assertEquals(3, on);
        else assertTrue(r.describe(), on >= 3 && r.steps.startsWith("Dismantle +8"));
    }

    /** The runes are only moved: the best layout has the same ones. */
    @Test
    public void bestUsesTheSameRunes() {
        RefSet.stored = Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Map<Slot, Integer> now = new EnumMap<>(Slot.class);
        for (Slot s : Slot.values()) now.put(s, 0);
        now.put(Slot.WEAPON, 3);
        now.put(Slot.RING, 2);
        RuneAdvice.Result r = RuneAdvice.best(b, now, 1, null);
        assertNotNull(r);
        List<Integer> a = new ArrayList<>(r.now.values()), c = new ArrayList<>(r.best.values());
        Collections.sort(a);
        Collections.sort(c);
        assertEquals(a, c);
        assertTrue(r.gain >= 0 || !r.change());
    }

    /** Merge / Dismantle: what the runes are worth as Lvl 1 runes, the most even eight, the steps (report 2329). */
    @Test
    public void mergeAndDismantleSteps() {
        java.util.List<Integer> his = java.util.Arrays.asList(7, 7, 7, 7, 7, 6, 7, 7, 6, 5, 5, 4, 3, 2, 2);
        assertEquals(5793, RuneAdvice.units(his));
        assertEquals(java.util.Arrays.asList(7, 7, 7, 7, 7, 7, 7, 6), RuneAdvice.maxEight(RuneAdvice.units(his)));
        assertEquals("eight +7 take 5832", 39, RuneAdvice.toNext(his, RuneAdvice.units(his)));
        java.util.List<Integer> have = java.util.Arrays.asList(7, 7, 7, 7, 7, 6, 7, 6, 6, 5, 5, 5);
        assertEquals("Merge +5 ×3, Merge +6 ×3", RuneAdvice.steps(have, java.util.Arrays.asList(7, 7, 7, 7, 7, 7, 7, 6)));
        assertEquals("Dismantle +8 ×1", RuneAdvice.steps(java.util.Arrays.asList(8, 7), java.util.Arrays.asList(7, 7, 7, 7)));
        assertEquals("Dismantle +4 ×1",
                RuneAdvice.steps(java.util.Arrays.asList(4, 2, 2), java.util.Arrays.asList(3, 3, 3)));
        assertNull(RuneAdvice.steps(java.util.Arrays.asList(5), java.util.Arrays.asList(6)));
    }
}
