package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The best slots for the runes the user has on (2026-12-06, the user: "I always pressed Quick Equip; show me the best rune
 * layout on that screen").
 *
 * The game's Quick Equip takes every rune off, ranks the slots by their item's
 * rarity (+1 for the wing, +4 for the cloak, at most 10) and hands out the runes highest first.
 * It does not look at what a rune multiplies there: a rune raises its slot's flat Damage / Health by tier^2 % (Build),
 * and on the cloak its main Damage% / Health%. So the maintainer's Uncommon cloak (1 + 4 = 5) came after six
 * Immortal items (7) and stayed empty, while +7 there is worth about 6 points (2026-12-06, report 0115, 40 opponent
 * sets: +6.1 for a +7 on the cloak, the weapon's +7 moved there).
 *
 * Search: every distinct way to put these runes in the eight slots (at most 8! = 40320, the maintainer's 6 runes: 5040), ranked by
 * damage x health, then the TOP best of those and the current layout by the chance against RefSet opponents, the same opponents
 * and random numbers for each. (2026-12-06, the maintainer's build: of the best 40 by damage x health, measured on 10 opponent sets
 * with 3000 fights, the first was the best too; 24 measured and a re-measure on 4 more sets took 3.2 s on a desktop,
 * "3 seconds for a bit of maths is a lot": the ranking is 0.2 s, 4 layouts x 3 sets of fights 0.4 s.)
 */
public final class RuneAdvice {
    private RuneAdvice() {}

    /** Layouts measured by fights after the damage x health ranking. */
    static final int TOP = 3;
    /** Below this many points the current layout is called the best (the measurement's noise is about 0.3). */
    public static final double MIN_GAIN = 0.5;

    public static final class Result {
        public Map<Slot, Integer> now, best;
        /** Chance with the current layout and the best one (0..1); the gain in points. */
        public double winNow, winBest, gain;
        /** The gain's 95% low end and the opponent sets it took (confirm), for the log; 0 when not confirmed. */
        public double gainLo;
        public int confirmSets;
        public int layouts;
        /** Runes owned but not on, as read. */
        public List<Integer> owned = java.util.Collections.emptyList();

        /** Only the runes not on are put on, the gain may be below the noise (it cannot be a loss). */
        public boolean fillOnly;
        /** Merge All on the runes not on, against the best without it, in points; NaN when there is nothing to merge. */
        public double mergeAll = Double.NaN;
        public List<Integer> mergedPool;

        /**
         * The best layout reachable with Merge and Dismantle (both lossless: 3 of a tier make 1 of the next, 1 makes
         * 3 of the one below), when it beats the best without them by MIN_GAIN: then best is that layout and steps
         * say how to get the runes for it. Null otherwise.
         */
        public String steps;
        /** The runes as Lvl 1 runes (3^(tier-1) each), and how many more it takes to raise the lowest slot by one. */
        public long units, toNext;
        /** The best reachable layout by damage x health when it was measured and did not beat the best by MIN_GAIN. */
        public List<Integer> reachable;
        public double reachGain = Double.NaN;

        /** A step of an earlier plan is done and the rest is still to do (the plan stays while the runes are the same). */
        public boolean planned;

        public boolean change() {
            return !same(best, now) && (fillOnly || planned || gain >= MIN_GAIN);
        }

        /** This plan from the current layout: gainLeft points still to get. */
        public Result toward(Map<Slot, Integer> nowLayout, double gainLeft) {
            Result r = new Result();
            r.now = new EnumMap<>(Slot.class);
            for (Slot s : Slot.values()) r.now.put(s, nowLayout.getOrDefault(s, 0));
            r.best = best;
            r.gain = gainLeft;
            r.winBest = winBest;
            r.winNow = winBest - gainLeft / 100;
            r.layouts = layouts;
            r.owned = owned;
            r.planned = true;
            r.mergeAll = mergeAll;
            r.mergedPool = mergedPool;
            r.steps = steps;
            r.units = units;
            r.toNext = toNext;
            return r;
        }

        public String describe() {
            StringBuilder b = new StringBuilder(String.format(Locale.US, "Runes: %d layouts, measured the best %d by fights · now %s %.1f%%",
                    layouts, Math.min(TOP, layouts), short_(now), winNow * 100));
            if (!owned.isEmpty()) b.append(" · not on: ").append(owned);
            if (change()) b.append(String.format(Locale.US, " · best %s %.1f%% (%+.1f pts)%s", short_(best), winBest * 100, gain, fillOnly ? " (only putting on the runes not on)" : ""));
            else b.append(" · already the best (within ").append(MIN_GAIN).append(" pts)");
            if (confirmSets > 0) b.append(String.format(Locale.US, " · the best by 3 sets checked on %d sets: %+.2f (95%% low end %+.2f)", confirmSets, gain, gainLo));
            if (!Double.isNaN(mergeAll)) b.append(String.format(Locale.US, " · Merge All -> %s: %+.1f pts", mergedPool, mergeAll));
            if (steps != null) b.append(" · with Merge / Dismantle: ").append(steps);
            else if (reachable != null) b.append(String.format(Locale.US, " · best with Merge / Dismantle %s: %+.1f pts", reachable, reachGain));
            b.append(String.format(Locale.US, " · %d Lvl 1 runes in all, %d more raise the lowest slot by one", units, toNext));
            return b.toString();
        }

        static String short_(Map<Slot, Integer> m) {
            StringBuilder b = new StringBuilder();
            for (Slot s : Slot.values()) b.append(b.length() == 0 ? "" : " ").append(s.name().charAt(0)).append(s.name().substring(1, 3).toLowerCase(Locale.US)).append('+').append(m.getOrDefault(s, 0));
            return b.toString();
        }
    }

    public interface Progress {
        boolean step(int done, int total);
    }

    public static Result best(Build build, Map<Slot, Integer> runes, int sets, Progress progress) {
        return best(build, runes, java.util.Collections.emptyList(), sets, progress);
    }

    /**
     * runes: the ones on, by slot; owned: the ones owned but not on. The eight highest of all of them are laid out
     * (a higher rune is worth more than a lower one on every slot), the rest stay off.
     */
    public static Result best(Build build, Map<Slot, Integer> runes, List<Integer> owned, int sets, Progress progress) {
        Slot[] S = Slot.values();
        int[] cur = new int[S.length];
        for (int i = 0; i < S.length; i++) cur[i] = runes.getOrDefault(S[i], 0);
        List<Integer> own = owned == null ? new ArrayList<>() : new ArrayList<>(owned);
        RefSet[] ref = new RefSet[Math.max(1, sets)];
        for (int v = 0; v < ref.length; v++) ref[v] = RefSet.of(build, v);
        int[] layouts = {0};
        int[] bestNow = search(build, S, cur, own, layouts);
        int[] fill = fill(build, S, cur, own);
        // Merge All: only runes not on, tier 1 up to 10, every 3 of a tier become one of the next
        List<Integer> merged = mergeAll(own);
        int[] bestMerged = merged.equals(sorted(own)) ? null : search(build, S, cur, merged, new int[1]);
        List<int[]> cand = new ArrayList<>();
        cand.add(cur);
        cand.add(bestNow);
        cand.add(fill);
        for (int[] c : top(build, S, cur, own)) cand.add(c);
        if (bestMerged != null) cand.add(bestMerged);
        // Merge and Dismantle together reach any runes worth no more than all of the owned ones (as Lvl 1 runes)
        List<Integer> all = new ArrayList<>();
        for (int v : cur) if (v > 0) all.add(v);
        all.addAll(own);
        long units = units(all);
        List<Integer> reach = reachable(build, S, bestNow, units);
        int[] bestReach = reach == null || reach.equals(sorted(eight(all))) ? null : search(build, S, new int[S.length], reach, new int[1]);
        int ri = -1;
        if (bestReach != null) {
            ri = cand.size();
            cand.add(bestReach);
        }
        double[] win = new double[cand.size()];
        double[][] per = new double[cand.size()][ref.length];
        outer:
        for (int k = 0; k < cand.size(); k++) {
            if (progress != null && !progress.step(k, cand.size())) return null;
            for (int j = 0; j < k; j++) if (Arrays.equals(cand.get(k), cand.get(j))) { win[k] = win[j]; per[k] = per[j]; continue outer; }
            PvpSim.Fighter f = PvpSim.of(with(build, S, cand.get(k)));
            for (int v = 0; v < ref.length; v++) {
                per[k][v] = ref[v].win(f, RefSet.RUNS);
                win[k] += per[k][v] / ref.length;
            }
        }
        int last = bestMerged != null ? (ri >= 0 ? ri - 1 : cand.size() - 1) : (ri >= 0 ? ri : cand.size());
        int bi = 0;
        for (int k = 1; k < last; k++) if (win[k] > win[bi]) bi = k;
        Result r = new Result();
        r.layouts = layouts[0];
        r.owned = new ArrayList<>(own);
        r.now = map(S, cur);
        r.best = map(S, cand.get(bi));
        r.winNow = win[0];
        r.winBest = win[bi];
        r.gain = (win[bi] - win[0]) * 100;
        if (bi != 0 && !Arrays.equals(cand.get(bi), cur) && r.gain >= MIN_GAIN) {
            double[] c = confirm(build, S, cur, cand.get(bi), per[0], per[bi]);
            r.confirmSets = (int) c[3];
            r.gainLo = c[1];
            r.gain = c[0];
            r.winBest = r.winNow + c[0] / 100;
            if (!(c[1] > 0 && c[0] >= MIN_GAIN)) r.gain = Math.min(r.gain, MIN_GAIN - 1e-9);
        }
        if (!r.change()) {
            // a rune not on, and a slot empty or with a lower one: putting it on can only help (the gain may be
            // below the noise: then the smallest change, the current layout with it added; 2026-12-06, report 1250:
            // "already the best" with a +3 not on and the weapon empty)
            if (!Arrays.equals(fill, cur)) {
                r.best = map(S, fill);
                r.winBest = win[2];
                r.gain = Math.max(0, (win[2] - win[0]) * 100);
                r.fillOnly = true;
            } else {
                r.best = r.now;
                r.winBest = r.winNow;
            }
        }
        // the layout the next ones are measured against: the best one if it holds, else the current one
        int[] base = r.change() ? toArray(S, r.best) : cur;
        double[] basePer = Arrays.equals(base, cur) ? per[0] : null;
        if (bestMerged != null) {
            r.mergeAll = (win[last] - Math.max(r.winBest, win[0])) * 100;
            r.mergedPool = merged;
            if (Math.abs(r.mergeAll) >= MIN_GAIN) {
                double[] c = confirm(build, S, base, bestMerged, basePer, per[last]);
                // shown only when its 95% range is clear of zero (a cross or a tick both say something for sure)
                r.mergeAll = c[1] > 0 || c[2] < 0 ? c[0] : 0;
            }
        }
        r.units = units;
        r.toNext = toNext(all, units);
        if (ri >= 0) {
            double g = (win[ri] - Math.max(r.winBest, win[0])) * 100;
            if (g >= MIN_GAIN) {
                double[] c = confirm(build, S, base, bestReach, basePer, per[ri]);
                g = c[1] > 0 && c[0] >= MIN_GAIN ? c[0] : Math.min(c[0], MIN_GAIN - 1e-9);
            }
            String st = g >= MIN_GAIN ? steps(all, reach) : null;
            if (st != null) {
                r.gain = (r.change() ? r.gain : 0) + g;
                r.best = map(S, bestReach);
                r.winBest = r.winNow + r.gain / 100;
                r.fillOnly = false;
                r.steps = st;
            } else {
                r.reachable = reach;
                r.reachGain = g;
            }
        }
        if (progress != null) progress.step(cand.size(), cand.size());
        return r;
    }

    /** Opponent sets a change is checked on at most (confirm). */
    static final int CONFIRM_SETS = 10;

    /**
     * Layout b against a, set by set (the same opponents and random numbers for both): more sets until the 95% range
     * says it for sure, either way (2026-12-07, report 2329: with 3 sets the necklace's +6 and the ring's went back and
     * forth by "+0.5", one after the other; 20 sets x 1000 fights: -0.12, a tie, 0.47 points from set to set).
     * aPer / bPer: the chances on the first sets, already measured (aPer may be null). Returns mean, low, high (points)
     * and the sets used.
     */
    static double[] confirm(Build build, Slot[] S, int[] a, int[] b, double[] aPer, double[] bPer) {
        PvpSim.Fighter fa = PvpSim.of(with(build, S, a)), fb = PvpSim.of(with(build, S, b));
        List<Double> d = new ArrayList<>();
        for (int v = 0; v < bPer.length; v++) {
            double wa = aPer != null ? aPer[v] : RefSet.of(build, v).win(fa, RefSet.RUNS);
            d.add((bPer[v] - wa) * 100);
        }
        double[] out = stats(d);
        for (int v = d.size(); v < CONFIRM_SETS; v++) {
            boolean sure = out[1] > 0 && out[0] >= MIN_GAIN || out[2] < MIN_GAIN || out[2] < 0;
            if (d.size() >= 3 && sure) break;
            RefSet set = RefSet.of(build, v);
            d.add((set.win(fb, RefSet.RUNS) - set.win(fa, RefSet.RUNS)) * 100);
            out = stats(d);
        }
        return out;
    }

    static double[] stats(List<Double> d) {
        int n = d.size();
        double m = 0;
        for (double x : d) m += x / n;
        double v = 0;
        for (double x : d) v += (x - m) * (x - m);
        double half = n > 1 ? CapeOutlook.t95(n) * Math.sqrt(v / (n - 1) / n) : Double.POSITIVE_INFINITY;
        return new double[]{m, m - half, m + half, n};
    }

    static int[] toArray(Slot[] S, Map<Slot, Integer> m) {
        int[] p = new int[S.length];
        for (int i = 0; i < S.length; i++) p[i] = m.getOrDefault(S[i], 0);
        return p;
    }

    public static boolean same(Map<Slot, Integer> a, Map<Slot, Integer> b) {
        for (Slot s : Slot.values()) if (!a.getOrDefault(s, 0).equals(b.getOrDefault(s, 0))) return false;
        return true;
    }

    /** All the runes, on and not on, highest first: a plan holds while this stays the same. */
    public static String pool(Map<Slot, Integer> on, List<Integer> owned) {
        List<Integer> a = new ArrayList<>();
        for (int v : on.values()) if (v > 0) a.add(v);
        if (owned != null) a.addAll(owned);
        return sorted(a).toString();
    }

    /** The chance of a layout against the first sets RefSet draws of build, as best() measures it. */
    public static double win(Build build, Map<Slot, Integer> layout, int sets) {
        Slot[] S = Slot.values();
        int[] p = new int[S.length];
        for (int i = 0; i < S.length; i++) p[i] = layout.getOrDefault(S[i], 0);
        PvpSim.Fighter f = PvpSim.of(with(build, S, p));
        double w = 0;
        for (int v = 0; v < Math.max(1, sets); v++) w += RefSet.of(build, v).win(f, RefSet.RUNS) / Math.max(1, sets);
        return w;
    }

    static List<Integer> sorted(List<Integer> a) {
        List<Integer> o = new ArrayList<>(a);
        o.sort(java.util.Collections.reverseOrder());
        return o;
    }

    /** What Merge All leaves of the runes not on (tiers 1..10, 3 -> 1 of the next, upwards). */
    public static List<Integer> mergeAll(List<Integer> owned) {
        int[] n = new int[13];
        for (int v : owned) if (v >= 0 && v < n.length) n[v]++;
        for (int t = 1; t <= 10; t++) {
            int q = n[t] / 3;
            n[t] -= 3 * q;
            n[t + 1] += q;
        }
        List<Integer> out = new ArrayList<>();
        for (int t = n.length - 1; t >= 1; t--) for (int i = 0; i < n[t]; i++) out.add(t);
        return out;
    }

    /** A rune as Lvl 1 runes: Merge makes 1 of 3, Dismantle 3 of 1. */
    static long unit(int tier) {
        long u = 1;
        for (int i = 1; i < tier; i++) u *= 3;
        return tier <= 0 ? 0 : u;
    }

    static long units(List<Integer> runes) {
        long u = 0;
        for (int v : runes) u += unit(v);
        return u;
    }

    /** The eight highest, highest first. */
    static List<Integer> eight(List<Integer> runes) {
        List<Integer> s = sorted(runes);
        return new ArrayList<>(s.subList(0, Math.min(8, s.size())));
    }

    /** Lvl 1 runes more it takes to raise the lowest of the eight best reachable by one (the next step up). */
    static long toNext(List<Integer> runes, long units) {
        List<Integer> best = maxEight(units);
        int lo = Integer.MAX_VALUE, li = -1;
        for (int i = 0; i < best.size(); i++) if (best.get(i) < lo) { lo = best.get(i); li = i; }
        if (li < 0 || lo >= 10) return 0;
        long need = 0;
        for (int i = 0; i < best.size(); i++) need += unit(i == li ? lo + 1 : best.get(i));
        return Math.max(0, need - units);
    }

    /** The most even eight tiers worth no more than units (each slot as high as the others allow). */
    static List<Integer> maxEight(long units) {
        int[] t = new int[8];
        boolean up = true;
        while (up) {
            up = false;
            for (int i = 0; i < 8; i++) {
                if (t[i] >= 10) continue;
                long u = 0;
                for (int j = 0; j < 8; j++) u += unit(j == i ? t[j] + 1 : t[j]);
                if (u <= units) {
                    t[i]++;
                    up = true;
                }
            }
        }
        List<Integer> o = new ArrayList<>();
        for (int v : t) o.add(v);
        return sorted(o);
    }

    /**
     * The best eight runes worth no more than units, by damage x health: every set of eight tiers that cannot take a
     * higher rune anywhere, the tiers handed out in the order of the slots in the user's best layout, the best of them.
     */
    static List<Integer> reachable(Build build, Slot[] S, int[] order, long units) {
        int hi = 1;
        while (hi < 10 && unit(hi + 1) <= units) hi++;
        int lo = Math.max(0, hi - 4);
        Integer[] slots = new Integer[S.length];
        for (int i = 0; i < slots.length; i++) slots[i] = i;
        Arrays.sort(slots, (x, y) -> Integer.compare(order[y], order[x]));
        List<int[]> sets = new ArrayList<>();
        multisets(new int[S.length], 0, hi, lo, units, sets);
        List<Integer> best = null;
        double bv = -1;
        for (int[] m : sets) {
            int[] p = new int[S.length];
            for (int k = 0; k < m.length; k++) p[slots[k]] = m[k];
            double v = proxy(with(build, S, p));
            if (v > bv) {
                bv = v;
                best = new ArrayList<>();
                for (int x : m) if (x > 0) best.add(x);
            }
        }
        return best;
    }

    /** Highest first; only sets that cannot take a higher rune anywhere (the others are worse for sure). */
    private static void multisets(int[] a, int k, int max, int lo, long units, List<int[]> out) {
        if (k == a.length) {
            long u = 0;
            for (int v : a) u += unit(v);
            if (u > units) return;
            for (int i = 0; i < a.length; i++) {
                if (a[i] >= 10) continue;
                if (u - unit(a[i]) + unit(a[i] + 1) <= units) return;
            }
            out.add(a.clone());
            return;
        }
        long used = 0;
        for (int i = 0; i < k; i++) used += unit(a[i]);
        for (int t = max; t >= lo; t--) {
            if (used + unit(t) > units) continue;
            a[k] = t;
            multisets(a, k + 1, t, lo, units, out);
        }
        a[k] = 0;
    }

    /**
     * What to merge and dismantle to turn the owned runes into target: the highest tier first, short ones made from
     * a spare higher rune dismantled down, then from spare lower ones merged up. Text like "Dismantle +7 ×1, Merge
     * +5 ×3" (runes merged, in threes); null when the counts do not work out.
     */
    static String steps(List<Integer> have, List<Integer> target) {
        long[] c = new long[12];
        for (int v : have) c[v]++;
        long[] need = new long[12];
        for (int v : target) need[v]++;
        long[] merges = new long[12], dismantles = new long[12];
        for (int t = 10; t >= 1; t--) {
            while (c[t] < need[t]) {
                int u = -1;
                for (int w = t + 1; w <= 10; w++) if (c[w] > need[w]) { u = w; break; }
                if (u > 0) {
                    c[u]--;
                    c[u - 1] += 3;
                    dismantles[u]++;
                    continue;
                }
                if (!make(c, merges, need, t)) return null;
            }
        }
        for (int t = 1; t <= 10; t++) if (c[t] < need[t]) return null;
        StringBuilder b = new StringBuilder();
        for (int t = 10; t >= 2; t--) if (dismantles[t] > 0) b.append(b.length() > 0 ? ", " : "").append("Dismantle +").append(t).append(" ×").append(dismantles[t]);
        for (int t = 1; t <= 10; t++) if (merges[t] > 0) b.append(b.length() > 0 ? ", " : "").append("Merge +").append(t).append(" ×").append(merges[t] * 3);
        return b.toString();
    }

    /** One more rune of tier t from three spare of t-1 (made the same way when short); false when there is not enough. */
    private static boolean make(long[] c, long[] merges, long[] need, int t) {
        if (t <= 1) return false;
        while (c[t - 1] - need[t - 1] < 3) {
            if (!make(c, merges, need, t - 1)) return false;
        }
        c[t - 1] -= 3;
        c[t]++;
        merges[t - 1]++;
        return true;
    }

    /** The eight highest of what is on and what is not, laid out the best way by damage x health. */
    static int[] search(Build build, Slot[] S, int[] cur, List<Integer> owned, int[] layouts) {
        List<int[]> t = top(build, S, cur, owned);
        layouts[0] = lastCount;
        return t.isEmpty() ? cur.clone() : t.get(0);
    }

    private static int lastCount;

    /** The TOP best layouts of the eight highest runes by damage x health. */
    static List<int[]> top(Build build, Slot[] S, int[] cur, List<Integer> owned) {
        List<Integer> pool = new ArrayList<>();
        for (int v : cur) pool.add(v);
        pool.addAll(owned);
        pool.sort(java.util.Collections.reverseOrder());
        int[] use = new int[S.length];
        for (int i = 0; i < S.length; i++) use[i] = i < pool.size() ? pool.get(i) : 0;
        List<int[]> all = new ArrayList<>();
        perm(use, 0, all, new HashSet<>());
        lastCount = all.size();
        double[] proxy = new double[all.size()];
        for (int k = 0; k < all.size(); k++) proxy[k] = proxy(with(build, S, all.get(k)));
        Integer[] order = new Integer[all.size()];
        for (int k = 0; k < order.length; k++) order[k] = k;
        Arrays.sort(order, (x, y) -> Double.compare(proxy[y], proxy[x]));
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < order.length && out.size() < TOP; k++) out.add(all.get(order[k]));
        return out;
    }

    static double proxy(Build b) {
        Build.Stats s = b.stats();
        return s.dps * s.hp;
    }

    /**
     * The current layout with the runes not on put on: the highest first, each on the empty or lower slot where it adds the
     * most (by damage x health); a rune it takes off goes back to the ones still to place.
     */
    static int[] fill(Build build, Slot[] S, int[] cur, List<Integer> owned) {
        int[] p = cur.clone();
        List<Integer> left = sorted(owned);
        for (int guard = 0; !left.isEmpty() && guard < 64; guard++) {
            int r = left.remove(0);
            int bi = -1;
            double bv = proxy(with(build, S, p));
            for (int i = 0; i < S.length; i++) {
                if (p[i] >= r) continue;
                int old = p[i];
                p[i] = r;
                double v = proxy(with(build, S, p));
                p[i] = old;
                if (v > bv) { bv = v; bi = i; }
            }
            if (bi < 0) continue;
            if (p[bi] > 0) { left.add(p[bi]); left = sorted(left); }
            p[bi] = r;
        }
        return p;
    }

    static Build with(Build build, Slot[] S, int[] p) {
        Build b = build.copy();
        for (int i = 0; i < S.length; i++) b.runes.put(S[i], p[i]);
        return b;
    }

    static Map<Slot, Integer> map(Slot[] S, int[] p) {
        Map<Slot, Integer> m = new EnumMap<>(Slot.class);
        for (int i = 0; i < S.length; i++) m.put(S[i], p[i]);
        return m;
    }

    /** Every distinct order of a (a multiset), into out. */
    static void perm(int[] a, int k, List<int[]> out, Set<String> seen) {
        if (k == a.length) {
            if (seen.add(Arrays.toString(a))) out.add(a.clone());
            return;
        }
        Set<Integer> used = new HashSet<>();
        for (int i = k; i < a.length; i++) {
            if (!used.add(a[i])) continue;
            int t = a[k]; a[k] = a[i]; a[i] = t;
            perm(a, k + 1, out, seen);
            t = a[k]; a[k] = a[i]; a[i] = t;
        }
    }
}
