package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** Issue #41: the time of a drop and of a Pick One out of the Pick One history. */
public class LootPaceTest {
    /** Boxes open four at a time: a Pick One takes `pick`, four boxes 4 x `drop`. */
    private static List<Double> gaps(int n, double kept, double drop, double pick, Random r) {
        List<Double> out = new ArrayList<>();
        double gap = 0;
        while (out.size() < n) {
            gap += 4 * drop;
            for (int i = 0; i < 4; i++) {
                if (r.nextDouble() >= kept) continue;
                out.add(gap + pick * (1 + 0.05 * r.nextDouble()));
                gap = 0;
            }
        }
        return out.subList(0, n);
    }

    /** The history as Store keeps it, newest first; the oldest gap first in `gaps`. */
    private static String history(List<Double> gaps, double kept, boolean auto) {
        StringBuilder sb = new StringBuilder();
        long t = 1_798_000_000_000L;
        sb.append(entry(t, kept, auto));
        for (double g : gaps) sb.insert(0, entry(t += Math.round(g * 1000), kept, auto) + ",");
        return "[" + sb + "]";
    }

    private static String entry(long t, double kept, boolean auto) {
        return "{\"t\":" + t + (kept > 0 ? ",\"kept\":" + kept : "") + (auto ? ",\"chosen\":\"L\"" : "") + "}";
    }

    @Test
    public void measuredFromTheHistory() {
        for (double kept : new double[]{0.12, 0.325, 0.6}) {
            LootPace p = LootPace.of(history(gaps(249, kept, 0.5, 3, new Random(3)), kept, true));
            assertEquals("a drop at " + kept, 0.5, p.drop, 0.12);
            assertEquals("a Pick One at " + kept, 3, p.pick, 0.5);
            assertEquals(249, p.gaps);
            assertTrue(p.auto);
        }
    }

    @Test
    public void breaksDoNotCount() {
        List<Double> g = gaps(120, 0.325, 0.36, 2, new Random(5));
        double clean = LootPace.measure(g, 0.325, true).drop;
        g.add(600.0);
        g.add(48_000.0);
        assertEquals(clean, LootPace.measure(g, 0.325, true).drop, 1e-9);
    }

    @Test
    public void tooShortAHistoryGivesTheBuiltInTimes() {
        LootPace p = LootPace.of(history(gaps(39, 0.325, 0.5, 3, new Random(3)), 0.325, true));
        assertEquals(LootPace.DROP, p.drop, 0);
        assertEquals(LootPace.PICK, p.pick, 0);
        assertEquals("0.36 s a drop, 2.10 s a Pick One (built in, too few Pick Ones to measure)", p.describe());
        assertEquals(0, LootPace.of("[]").gaps);
        assertEquals(0, LootPace.of("[torn").gaps);
        // written before the share was kept with the entries
        assertEquals(0, LootPace.of(history(gaps(200, 0.325, 0.5, 3, new Random(3)), 0, true)).gaps);
    }

    @Test
    public void tappedByHandThePickOneTakesTheRest() {
        List<Double> g = new ArrayList<>();
        Random r = new Random(8);
        for (double x : gaps(200, 0.325, 0.36, 2, r)) g.add(x + 6 * r.nextDouble());
        LootPace p = LootPace.of(history(g, 0.325, false));
        assertFalse(p.auto);
        assertEquals(LootPace.DROP, p.drop, 0);
        assertEquals(5, p.pick, 0.6);
        assertTrue(p.describe(), p.describe().endsWith("(200 gaps of the history, tapped by hand)"));
    }

    @Test
    public void aFilterChangedSinceKeepsTheOlderGapsApart() {
        String old = history(gaps(100, 0.2, 0.5, 3, new Random(3)), 0.2, true), now = history(gaps(10, 0.325, 0.5, 3, new Random(4)), 0.325, true);
        LootPace p = LootPace.of(now.substring(0, now.length() - 1) + "," + old.substring(1));
        assertEquals("the ten new gaps are too few, the ones before count", 100, p.gaps);
        assertEquals(0.5, p.drop, 0.15);
    }

    @Test
    public void whenHardlyAnythingIsKeptThePickOneTimeDoesNotShow() {
        LootPace p = LootPace.measure(gaps(100, 0.0032, 0.36, 3, new Random(3)), 0.0032, true);
        assertEquals(LootPace.PICK, p.pick, 0);
        assertEquals(0.36, p.drop, 0.12);
    }

    @Test
    public void theShareAnEntryKeeps() {
        DropModel.Settings s = new DropModel.Settings();
        s.keptShare = 0.3249999;
        assertEquals("the popup was never read", 0, LootPace.kept(s), 0);
        assertEquals(0, LootPace.kept(null), 0);
        s.keepKnown = s.forgeKnown = true;
        assertEquals(0.325, LootPace.kept(s), 0);
        s.keep.add(Item.CRIT_DAMAGE);
        assertEquals("an estimate: two digits", 0.32, LootPace.kept(s), 0);
    }

    @Test
    public void timesThatMakeNoSenseAreNotUsed() {
        List<Double> same = new ArrayList<>();
        for (int i = 0; i < 100; i++) same.add(2.0);
        assertNull("no time left for a drop", LootPace.measure(same, 0.3, true));
        assertNull(LootPace.measure(new ArrayList<>(), 0.3, true));
    }
}
