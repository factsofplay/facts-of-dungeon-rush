package com.factsofplay.dungeonrush.engine;

import java.util.Locale;
import java.util.Random;

/**
 * The cloak switch looked at over the items still to come (2026-12-04, the user: "the cloak advice has to know that
 * Double Hit on the cloak keeps the looted items free, and show me the difference after that"). A cloak stays on for
 * months, and what it carries changes which looted items win their slot from then on: with Double Hit on the cloak
 * the helmet and ring can give theirs up, without it they hold on to it (the maintainer's Knight vs Green, 300 kept items, 40 runs:
 * ring swaps 1.00 vs 0.70, Double Hit on the forge items 42 vs 61).
 *
 * Both cloaks start from the user's build and take the same stream of kept items (DropModel, the user's Auto Loot settings), an
 * item going on when its slot gains more than MARGIN in damage x health. The chance is measured now and after KEPT
 * items, against RefSet opponents scaled to the power the builds have grown to, so the fights stay as close as they
 * are now. Every run is one stream: its difference (switch - keep) is averaged over the measuring points, and the
 * runs give the mean and its 95% range.
 *
 * 2026-12-04, report 1448, 20 opponent sets x 200 runs (fixed opponents): +3.7 now (+3.3..+4.0), +2.6 after 60,
 * +2.3 after 300 (+1.8..+2.9); Green ahead in 157 of 200 runs.
 */
public final class CapeOutlook {
    private CapeOutlook() {}

    /** Kept items at which the chance is measured (about 200 chests per kept Immortal for the maintainer's account in 2026-12). */
    public static final int[] KEPT = {0, 60, 150, 300};
    /** An item goes on when damage x health grows by more than this (Strategy's auto pick, by its proxy). */
    static final double MARGIN = 0.015;
    /**
     * Fights per opponent: the two builds meet the same opponents with the same random numbers, so most of the fights'
     * noise cancels in the difference and the spread between runs (the item streams) is what is left. 2026-12-07,
     * report 2235/2242, 17 cloaks: 100 instead of 300 (RefSet.RUNS) moved the differences by 0.01 - 0.26 points, the
     * 95% ranges about 10% wider, no verdict changed; a third of the time.
     */
    static int FIGHTS = 100;

    public static final class Result {
        public int runs;
        /** Mean chance at each KEPT point, switch and keep. */
        public double[] sw = new double[KEPT.length], keep = new double[KEPT.length];
        /** Mean of the runs' differences (switch - keep), averaged over KEPT; its 95% range. In chance (0..1). */
        public double diff, lo, hi;
        /** Runs in which the switch came out ahead. */
        public int ahead;
        /** Swaps per run, keep / switch, for the log. */
        public double swapsKeep, swapsSw;
        /** Runs whose equipped side came from an earlier cloak (KeepSide), for the log. */
        public int keepReused;
        /** Threads the fights ran on, for the log. */
        public int threads;

        public boolean clear() {
            return lo > 0 || hi < 0;
        }

        public String describe() {
            StringBuilder b = new StringBuilder(String.format(Locale.US, "outlook over %d runs:", runs));
            for (int i = 0; i < KEPT.length; i++)
                b.append(String.format(Locale.US, " %d kept %.1f%% vs %.1f%%;", KEPT[i], sw[i] * 100, keep[i] * 100));
            b.append(String.format(Locale.US, " difference %+.2f (95%% %+.2f..%+.2f), switch ahead in %d/%d runs, items swapped %.1f (switch) / %.1f (keep)",
                    diff * 100, lo * 100, hi * 100, ahead, runs, swapsSw, swapsKeep));
            b.append(String.format(Locale.US, ", %d threads", threads));
            if (keepReused > 0) b.append(String.format(Locale.US, ", equipped side reused for %d/%d runs", keepReused, runs));
            return b.toString();
        }
    }

    public interface Progress {
        /** Returns false to stop. */
        boolean step(int done, int total);
    }

    static double score(Build b) {
        Build.Stats s = b.stats();
        return s.dps * s.hp;
    }

    /** n more kept items into b (changed in place through the returned build), with the same rng stream. */
    static Build churn(Build b, DropModel.Settings s, int n, Random r, int[] swaps) {
        for (int i = 0; i < n; i++) {
            Strategy.PoolItem p = null;
            for (int g = 0; p == null && g < 1000; g++) p = DropModel.sample(b, s, r, true);
            if (p == null) continue;
            // a weapon of the build's kind only, as Pick One takes them (Strategy.usable). Until 2026-12-07 this compared the
            // kind with the focus setting, which is "auto" for the maintainer: no weapon ever went on in a stream.
            if (p.slot == Slot.WEAPON && !Strategy.usable(p, b.weaponType())) continue;
            Build c = b.copy();
            c.items.put(p.slot, p.item);
            if (score(c) > score(b) * (1 + MARGIN)) {
                b = c;
                swaps[0]++;
            }
        }
        return b;
    }

    static double power(Build b) {
        PvpSim.Fighter f = PvpSim.of(b);
        return f.hit * f.maxHp;
    }

    /** Threads: the runs are independent (2026-12-04: 92% of the time was the fights, 5% the item streams). */
    static int threads() {
        return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    }

    /** Runs before the result may stop early, and the batch it is checked after. */
    static final int MIN_RUNS = 4;

    /** At least one run against every opponent set before it may stop (see DetailScreen.OUTLOOK_SETS). */
    static int minRuns(int sets) {
        return Math.max(MIN_RUNS, sets);
    }

    /**
     * Student's t for a 95% range from n runs (n - 1 degrees of freedom): with few runs the spread itself is a guess,
     * so the range is wider than 1.96 sd (2026-12-06: the outlook may stop after 4 runs instead of 12 when the result
     * is clear, the maintainer's phone took about 5 s for 12).
     */
    static double t95(int n) {
        int df = n - 1;
        double[] t = {Double.POSITIVE_INFINITY, 12.706, 4.303, 3.182, 2.776, 2.571, 2.447, 2.365, 2.306, 2.262, 2.228,
                2.201, 2.179, 2.160, 2.145, 2.131, 2.120, 2.110, 2.101, 2.093, 2.086};
        if (df < 0) return Double.POSITIVE_INFINITY;
        if (df < t.length) return t[df];
        return df < 30 ? 2.06 : df < 60 ? 2.02 : 1.98;
    }

    /**
     * Up to runs streams, the opponents drawn from sets RefSet draws (made for the user's build as it is). Stops early once the
     * 95% range is clear of zero by a tie (switch or stay), or inside a tie both ways. Null when stopped from outside.
     */
    public static Result run(Build build, Item sw, Item keep, DropModel.Settings s, int runs, int sets, Progress progress) {
        RefSet[] ref = new RefSet[Math.max(1, sets)];
        for (int v = 0; v < ref.length; v++) ref[v] = RefSet.of(build, v);
        double p0 = power(build);
        Build a0 = build.copy();
        a0.items.put(Slot.CLOAK, sw);
        KeepSide k = keepSide(build, keep, s, ref, p0);
        int reusedBefore = 0;
        while (k.complete(reusedBefore)) reusedBefore++;
        int nt = threads();
        java.util.concurrent.ExecutorService pool = pool(nt, "cape-outlook-run");
        double[][] wa = new double[runs][KEPT.length], wb = new double[runs][KEPT.length];
        int[] swS = new int[runs], swK = new int[runs];
        double[] nowA = new double[ref.length];
        Build[][] ab = new Build[runs][];
        double[][] sc = new double[runs][];
        int done = 0;
        Result r = new Result();
        r.threads = nt;
        try {
            while (done < runs) {
                if (progress != null && !progress.step(done, runs)) return null;
                int min = minRuns(ref.length);
                int batch = Math.min(runs - done, Math.max(nt, done < min ? min - done : nt));
                final int from = done;
                // the streams first (cheap), then every fight on its own (2026-12-07: a job per run left cores idle,
                // 10 runs on 4 threads took 3 rounds)
                java.util.List<Runnable> jobs = new java.util.ArrayList<>();
                for (int j = 0; j < batch; j++) {
                    final int i = from + j;
                    jobs.add(() -> {
                        sc[i] = k.scales(s, i, p0);
                        Build a = build.copy();
                        a.items.put(Slot.CLOAK, sw);
                        Random ra = new Random(1000L + i);
                        int[] ca = {0};
                        int at = 0;
                        ab[i] = new Build[KEPT.length];
                        for (int q = 0; q < KEPT.length; q++) {
                            a = churn(a, s, KEPT[q] - at, ra, ca);
                            at = KEPT[q];
                            ab[i][q] = a;
                        }
                        swS[i] = ca[0];
                    });
                }
                all(pool, jobs);
                jobs.clear();
                if (from == 0) {
                    // "now" is the same in every run of a set: once per set
                    for (int v = 0; v < ref.length; v++) {
                        final int vv = v;
                        jobs.add(() -> nowA[vv] = ref[vv].win(PvpSim.of(a0), FIGHTS, k.scale0));
                        jobs.add(() -> k.now(vv));
                    }
                }
                for (int j = 0; j < batch; j++) {
                    final int i = from + j;
                    for (int q = 0; q < KEPT.length; q++) {
                        if (KEPT[q] == 0) continue;
                        final int qq = q;
                        jobs.add(() -> wa[i][qq] = ref[i % ref.length].win(PvpSim.of(ab[i][qq]), FIGHTS, sc[i][qq]));
                        jobs.add(() -> wb[i][qq] = k.win(i, qq));
                    }
                }
                all(pool, jobs);
                for (int j = 0; j < batch; j++) {
                    final int i = from + j;
                    for (int q = 0; q < KEPT.length; q++) if (KEPT[q] == 0) {
                        wa[i][q] = nowA[i % ref.length];
                        wb[i][q] = k.now(i % ref.length);
                    }
                    Integer kc = k.swaps.get(i);
                    swK[i] = kc == null ? 0 : kc;
                    ab[i] = null;
                }
                done += batch;
                sum(r, wa, wb, swS, swK, done);
                if (done >= minRuns(ref.length) && done < runs && settled(r)) break;
            }
        } finally {
            if (pool != null) pool.shutdownNow();
        }
        r.keepReused = Math.min(reusedBefore, r.runs);
        if (progress != null) progress.step(runs, runs);
        return r;
    }

    /**
     * The equipped side worked out before any cloak is looked at (the Cloaks screen opened): the first cloak then only
     * runs its own side. On its own low-priority threads; an outlook that starts meanwhile waits for the runs in
     * progress instead of doing them again.
     */
    public static void prewarm(Build build, Item keep, DropModel.Settings s, int sets) {
        RefSet[] ref = new RefSet[Math.max(1, sets)];
        for (int v = 0; v < ref.length; v++) ref[v] = RefSet.of(build, v);
        double p0 = power(build);
        KeepSide k = keepSide(build, keep, s, ref, p0);
        java.util.concurrent.ExecutorService pool = pool(threads(), "cape-outlook-prewarm");
        try {
            int n = minRuns(ref.length);
            java.util.List<Runnable> jobs = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                final int ii = i;
                jobs.add(() -> k.scales(s, ii, p0));
            }
            all(pool, jobs);
            jobs.clear();
            for (int v = 0; v < ref.length; v++) {
                final int vv = v;
                jobs.add(() -> k.now(vv));
            }
            for (int i = 0; i < n; i++)
                for (int q = 0; q < KEPT.length; q++) {
                    if (KEPT[q] == 0) continue;
                    final int ii = i, qq = q;
                    jobs.add(() -> k.win(ii, qq));
                }
            all(pool, jobs);
        } finally {
            if (pool != null) pool.shutdownNow();
        }
    }

    private static java.util.concurrent.ExecutorService pool(int nt, String name) {
        return nt > 1 ? java.util.concurrent.Executors.newFixedThreadPool(nt, r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        }) : null;
    }

    private static void all(java.util.concurrent.ExecutorService pool, java.util.List<Runnable> jobs) {
        if (pool == null) {
            for (Runnable j : jobs) j.run();
            return;
        }
        java.util.List<java.util.concurrent.Future<?>> fs = new java.util.ArrayList<>();
        for (Runnable j : jobs) fs.add(pool.submit(j));
        for (java.util.concurrent.Future<?> f : fs) {
            try {
                f.get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    /**
     * The equipped cloak's side of the runs (2026-12-07, the user: "the cloak calculation takes far too long; waiting
     * for a calculation from scratch when only one sub stat of the same cloak changed feels odd"). It does not depend
     * on the cloak looked at, so it is worked out once per build, equipped cloak, Auto Loot settings and opponent
     * sets, and every other cloak only runs its own side: half the fights. The opponents grow with the equipped
     * side's power (the same opponents for both), not with the two sides' mean as before, so they can be kept too.
     */
    static final class KeepSide {
        final RefSet[] ref;
        final Build b0;
        final double scale0;
        /** Chance now, per opponent set (null until worked out). */
        final double[] now;
        /** Per run: the swaps. */
        final java.util.Map<Integer, Integer> swaps = new java.util.concurrent.ConcurrentHashMap<>();
        /** One lock per run and per set's "now": a prewarm and an outlook wait for each other instead of doing it twice. */
        final java.util.Map<String, Object> locks = new java.util.concurrent.ConcurrentHashMap<>();

        KeepSide(Build build, Item keep, RefSet[] ref, double p0) {
            this.ref = ref.clone();
            b0 = build.copy();
            b0.items.put(Slot.CLOAK, keep);
            scale0 = power(b0) / Math.max(1, p0);
            now = new double[ref.length];
            java.util.Arrays.fill(now, Double.NaN);
        }

        Object lock(String what) {
            return locks.computeIfAbsent(what, x -> new Object());
        }

        double now(int v) {
            synchronized (lock("now" + v)) {
                if (Double.isNaN(now[v])) now[v] = ref[v].win(PvpSim.of(b0), FIGHTS, scale0);
                return now[v];
            }
        }

        /** Per run: the equipped side's build at each KEPT point (after its kept items), the opponents' scale there. */
        final java.util.Map<Integer, Build[]> builds = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.Map<Integer, double[]> scales = new java.util.concurrent.ConcurrentHashMap<>();
        /** Per run and KEPT point: the chance (key i * 16 + j). */
        final java.util.Map<Integer, Double> wins = new java.util.concurrent.ConcurrentHashMap<>();

        /** Run i's stream (the cheap part): its builds and the opponents' scale at each KEPT point. */
        double[] scales(DropModel.Settings s, int i, double p0) {
            double[] sc = scales.get(i);
            if (sc != null) return sc;
            synchronized (lock("churn" + i)) {
                sc = scales.get(i);
                if (sc != null) return sc;
                Build[] bs = new Build[KEPT.length];
                sc = new double[KEPT.length];
                Build b = b0.copy();
                Random rb = new Random(1000L + i);
                int[] cb = {0};
                int at = 0;
                for (int j = 0; j < KEPT.length; j++) {
                    b = churn(b, s, KEPT[j] - at, rb, cb);
                    at = KEPT[j];
                    bs[j] = b;
                    // the opponents grow with the user: scaled to the power the user reaches with the cloak on
                    sc[j] = KEPT[j] == 0 ? scale0 : power(b) / Math.max(1, p0);
                }
                builds.put(i, bs);
                swaps.put(i, cb[0]);
                scales.put(i, sc);
                return sc;
            }
        }

        /** Run i's chance at KEPT point j (scales(i) first). */
        double win(int i, int j) {
            if (KEPT[j] == 0) return now(i % ref.length);
            Integer key = i * 16 + j;
            Double w = wins.get(key);
            if (w != null) return w;
            synchronized (lock("win" + key)) {
                w = wins.get(key);
                if (w != null) return w;
                w = ref[i % ref.length].win(PvpSim.of(builds.get(i)[j]), FIGHTS, scales.get(i)[j]);
                wins.put(key, w);
                return w;
            }
        }

        boolean complete(int i) {
            for (int j = 0; j < KEPT.length; j++) if (KEPT[j] != 0 && !wins.containsKey(i * 16 + j)) return false;
            return scales.containsKey(i);
        }
    }

    private static final java.util.Map<String, KeepSide> keeps = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: forget the equipped sides worked out. */
    static void clearKeepSides() {
        keeps.clear();
    }

    static KeepSide keepSide(Build build, Item keep, DropModel.Settings s, RefSet[] ref, double p0) {
        String key = key(build) + "#" + itemKey(keep) + "#" + key(s) + "#" + FIGHTS + "#" + ref.length;
        KeepSide k = keeps.get(key);
        if (k != null) {
            boolean same = true;
            for (int v = 0; v < ref.length; v++) same &= k.ref[v] == ref[v];
            if (same) return k;
        }
        if (keeps.size() >= 4) keeps.clear();
        k = new KeepSide(build, keep, ref, p0);
        keeps.put(key, k);
        return k;
    }

    static String itemKey(Item it) {
        return it == null ? "-" : it.describe() + "/" + it.level + "/" + it.rarity + "/" + it.flatDamage + "/" + it.flatHealth;
    }

    /** What the streams start from: the build without its cloak, the fighter it makes, its runes and focus. */
    static String key(Build b) {
        StringBuilder sb = new StringBuilder(PvpSim.sig(PvpSim.of(b)));
        for (java.util.Map.Entry<Slot, Item> e : b.items.entrySet())
            if (e.getKey() != Slot.CLOAK) sb.append('|').append(e.getKey()).append(':').append(itemKey(e.getValue()));
        sb.append('|').append(b.runes).append('|').append(b.focus).append('|').append(b.moveMastery).append('|').append(b.baseDamage);
        return sb.toString();
    }

    static String key(DropModel.Settings s) {
        return s == null ? "-" : s.forgeLevel + "/" + s.maxLevel + "/" + new java.util.TreeSet<>(s.keep) + "/"
                + (s.keepTiers == null ? "all" : new java.util.TreeSet<>(s.keepTiers)) + "/" + s.keptShare + "/" + s.exceptional
                + (s.odds == null ? "" : "/" + java.util.Arrays.toString(s.odds));
    }

    /** Clear either way: above or below zero by more than a tie, or the whole range inside a tie. */
    static boolean settled(Result r) {
        double tie = Evaluator.SIM_TIE;
        return r.lo > 0 && r.diff >= tie || r.hi < 0 && r.diff <= -tie || r.lo > -tie && r.hi < tie;
    }

    static void sum(Result r, double[][] wa, double[][] wb, int[] swS, int[] swK, int n) {
        r.runs = n;
        java.util.Arrays.fill(r.sw, 0);
        java.util.Arrays.fill(r.keep, 0);
        r.ahead = 0;
        double[] d = new double[n];
        double m = 0, ss = 0, sk = 0;
        for (int i = 0; i < n; i++) {
            double x = 0;
            for (int k = 0; k < KEPT.length; k++) {
                r.sw[k] += wa[i][k] / n;
                r.keep[k] += wb[i][k] / n;
                x += wa[i][k] - wb[i][k];
            }
            d[i] = x / KEPT.length;
            if (d[i] > 0) r.ahead++;
            m += d[i];
            ss += swS[i];
            sk += swK[i];
        }
        m /= n;
        double v = 0;
        for (double x : d) v += (x - m) * (x - m);
        double half = n > 1 ? t95(n) * Math.sqrt(v / (n - 1) / n) : Double.POSITIVE_INFINITY;
        r.diff = m;
        r.lo = m - half;
        r.hi = m + half;
        r.swapsSw = ss / n;
        r.swapsKeep = sk / n;
    }
}
