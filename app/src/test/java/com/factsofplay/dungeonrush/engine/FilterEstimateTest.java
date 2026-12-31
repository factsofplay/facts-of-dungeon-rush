package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

/** The filter's estimate counts equal pairs once (issue #53): the same answer as looking at every find for every filter. */
public class FilterEstimateTest {

    /** The likelihood written out, one find after the other (as until 1.2.1). */
    static double likelihood(Set<String> filter, List<String[]> pairs) {
        int n = DropModel.SUB_KEYS.length, k = filter.size();
        double all = n * (n - 1) / 2.0, hit = all - (n - k) * (n - k - 1) / 2.0, ll = 0;
        for (String[] p : pairs) ll += Math.log(0.99 * (filter.contains(p[0]) || filter.contains(p[1]) ? 1 / hit : 0) + 0.01 / all);
        return ll;
    }

    static Set<String> everyFilter(List<String[]> pairs) {
        double best = Double.NEGATIVE_INFINITY;
        Set<String> out = new HashSet<>();
        for (int mask = 1; mask < 1 << DropModel.SUB_KEYS.length; mask++) {
            Set<String> f = new HashSet<>();
            for (int i = 0; i < DropModel.SUB_KEYS.length; i++) if ((mask & 1 << i) != 0) f.add(DropModel.SUB_KEYS[i]);
            double ll = likelihood(f, pairs);
            if (ll > best + 1e-9) { best = ll; out = f; }
        }
        return out.size() == DropModel.SUB_KEYS.length ? new HashSet<>() : out;
    }

    @Test
    public void sameAsEveryFindForEveryFilter() {
        Random rng = new Random(53);
        for (int round = 0; round < 25; round++) {
            Set<String> filter = new HashSet<>();
            for (int i = rng.nextInt(6); i > 0; i--) filter.add(DropModel.SUB_KEYS[rng.nextInt(DropModel.SUB_KEYS.length)]);
            List<String[]> pairs = new ArrayList<>();
            while (pairs.size() < 30 + 8 * round) {
                String a = DropModel.SUB_KEYS[rng.nextInt(DropModel.SUB_KEYS.length)], b = DropModel.SUB_KEYS[rng.nextInt(DropModel.SUB_KEYS.length)];
                if (a.equals(b)) continue;
                if (rng.nextInt(40) == 0) b = Item.TRIPLE;   // a stat the filter does not list
                if (filter.isEmpty() || filter.contains(a) || filter.contains(b) || rng.nextInt(50) == 0) pairs.add(new String[]{a, b});
            }
            Set<String> got = DropModel.estimateFilter(pairs), want = everyFilter(pairs);
            assertEquals("round " + round + " " + got + " / " + want, want.isEmpty() ? 0 : likelihood(want, pairs), got.isEmpty() ? 0 : likelihood(got, pairs), 1e-6);
        }
    }
}
