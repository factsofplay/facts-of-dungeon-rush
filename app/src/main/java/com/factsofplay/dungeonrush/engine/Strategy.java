package com.factsofplay.dungeonrush.engine;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Look-ahead ("strateji") with the game's own drop model.
 *
 * The plain comparison is greedy: "is the build better right now?". That misses combinations, typically with a
 * capped stat: Double Hit is at 100%, a hat with Attack Speed + Double Hit looks bad now (its Double Hit is wasted),
 * but once it is equipped the ring's Double Hit becomes free to drop and a ring with Ranged + Lifesteal wins.
 *
 * What the next Pick Ones will bring comes from {@link DropModel} (slot, rarity, level and sub stats exactly as the
 * game rolls them, with this account's forge level and auto forge filter). For each option X (keep / take):
 *
 *   v_i(X)   = max( score(B+X), score(B+X+I_i) )        I_i = a sampled next item (in its own slot)
 *   E_t(X)   = expected best of t next items            (from the sorted v_i: sum v_(k) [(k/M)^t - ((k-1)/M)^t])
 *   value(X) = average of E_t(X) over t = 0 .. h        (t = 0 is "now": waiting costs what it costs)
 *
 * h counts Pick Ones but comes from drops (2026-11-30, the user): HORIZON_DROPS drops times the share that reaches
 * Pick One (DropModel.keptShare), so the same stretch of play whatever Auto Loot keeps. A drop that is sold counts
 * as "keep the current one". With a fixed 120 Pick Ones, switching Ancient off at forge 75 (kept 10.32% -> 0.32%)
 * would have stretched the look-ahead from ~1,200 drops to ~37,500.
 *
 * The greedy verdict is overturned only when the other option's value is clearly higher (TIE) and its loss
 * right now stays within MAX_LOSS (PvP while waiting).
 */
public final class Strategy {
    private Strategy() {}

    /** Pick Ones looked ahead when the kept share is not known (the old fixed horizon). */
    public static final int HORIZON = 120;
    /**
     * Drops looked ahead. Measured 2026-11-30 (HorizonBench: the maintainer's build, forge 75, 30,000 drops = ~8 h of looting,
     * the same drops for every horizon, the average DPS x EHP over the run against greedy): Ancient + Immortal kept:
     * 1,200 +0.95% ±0.54, 2,500 +0.68% ±0.50, 5,000 +0.97% ±0.63, 7,500 +0.76% ±0.65, 20,000 -1.5% ±1.5; Immortal
     * only: 1,200 +0.26% ±0.16, 2,500 +0.62% ±0.32, 5,000 +0.72% ±0.37, 10,000 +0.98% ±0.38, 20,000 +1.15% ±0.40.
     * 5,000 is near the best of both and never below greedy.
     */
    public static final int HORIZON_DROPS = 5000;

    /** Pick Ones looked ahead now: HORIZON_DROPS x the kept share (set by the caller), at least 1. */
    static volatile int horizon = HORIZON;

    /** The share of the drops that reach Pick One (DropModel.keptShare); <= 0: not known, the old 120. */
    public static void setKeptShare(double share) {
        horizon = share > 0 ? Math.max(1, Math.min(MAX_PICK_ONES, (int) Math.round(HORIZON_DROPS * share))) : HORIZON;
    }

    /**
     * At most this many Pick Ones, when nearly every drop is kept (a new player, no Auto Loot filter): in the same
     * measurement 1,032 Pick Ones (10,000 drops with Ancient kept) no longer helped and 2,064 did worse than greedy.
     */
    static final int MAX_PICK_ONES = 520;

    public static int horizon() { return horizon; }
    public static final double MAX_LOSS = 0.15;
    public static final int MIN_POOL = 500;

    public static final class PoolItem {
        public final Slot slot;
        public final Item item;

        public PoolItem(Slot slot, Item item) {
            this.slot = slot;
            this.item = item;
        }
    }

    static final class Outlook {
        double now, value;
        double[] each;   // per pool item: max(now, with item)
        List<PoolItem> pool;
    }

    static Outlook outlook(Build current, Slot slot, Item x, double h0, List<PoolItem> pool) {
        return outlook(current, slot, x, h0, pool, horizon);
    }

    static Outlook outlook(Build current, Slot slot, Item x, double h0, List<PoolItem> pool, int horizon) {
        Build b = current.copy();
        b.items.put(slot, x);
        Outlook o = new Outlook();
        o.pool = pool;
        o.now = Evaluator.score(b.stats(), h0);
        o.each = new double[pool.size()];
        String kind = b.weaponType();
        for (int i = 0; i < pool.size(); i++) {
            PoolItem p = pool.get(i);
            double v = o.now;
            if (usable(p, kind)) {
                Build c = b.copy();
                c.items.put(p.slot, p.item);
                v = Math.max(v, Evaluator.score(c.stats(), h0));
            }
            o.each[i] = v;
        }
        o.value = horizonValue(o.each, o.now, horizon);
        return o;
    }

    /** Wings / cloaks never drop in Pick One; weapons of the other kind are never taken (focus). */
    static boolean usable(PoolItem p, String weaponKind) {
        if (p.slot == Slot.WINGS || p.slot == Slot.CLOAK) return false;
        if (p.slot == Slot.WEAPON) {
            String k = p.item.weaponKind();
            return k != null && k.equals(weaponKind);
        }
        return true;
    }

    /** Average over t = 0..h of the expected maximum of t draws (each value already floored at "now"). */
    static double horizonValue(double[] each, double now, int h) {
        double[] v = each.clone();
        Arrays.sort(v);
        int m = v.length;
        if (m == 0 || h <= 0) return now;
        // sum over t = 1..h of E[max of t draws] = sum_k v_k * (S(k/m) - S((k-1)/m)), S(q) = q + q^2 + ... + q^h:
        // a geometric series, so the long horizons in drops cost no more than the short ones
        double sum = now, prev = 0;
        for (int k = 1; k <= m; k++) {
            double s = geo((double) k / m, h);
            sum += v[k - 1] * (s - prev);
            prev = s;
        }
        return sum / (h + 1);
    }

    /** q + q^2 + ... + q^h. */
    static double geo(double q, int h) {
        if (q >= 1) return h;
        if (q <= 0) return 0;
        return q * (1 - Math.pow(q, h)) / (1 - q);
    }

    /**
     * The look-ahead again with the simulation, for the next items that matter most (2026-11-29, the maintainer's Immortal Crimson
     * Gloves: Double Hit +26% over the cap, Attack Speed -25%. The DPS x EHP score saw +0.7% over 120 Pick Ones, the
     * simulation: a ring without Double Hit after it 34.3% against 28.5% now, the same ring with the Frost Gloves 27.7%;
     * a fight turns on hit counts, the score is smooth). By the score: the SIM_K items each path gains most from and the
     * SIM_K that favour each path most; those are simulated on both paths (fewer fights, SIM_RUNS), the rest stay at
     * "now"; the win chances then go through the same expected-best-of-t average. Only when the score left it close
     * (NEAR) and within the time budget. (For the maintainer's gloves with the real drop pool: rings with Attack Speed suit both
     * paths about alike, keeping stays ahead.)
     */
    static final int SIM_K = 5, SIM_RUNS = 100;
    static final double NEAR = 0.05, SIM_MAX_LOSS = 0.06;
    /** An even look-ahead goes to the rarer item only when it loses at most this much now. */
    static final double TIE_MAX_LOSS = 0.03;
    static final long SIM_BUDGET_MS = 3000;
    /** The budget in use; tests set it to see a simulation that runs out of time. */
    static volatile long simBudgetMs = SIM_BUDGET_MS;

    /** One worker per core but one (the capture keeps one), daemon threads. */
    static final java.util.concurrent.ExecutorService WORKERS = java.util.concurrent.Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() - 1), r -> {
                Thread t = new Thread(r, "strategy");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            });

    /** Win chances already simulated, by reference set and gear (the newest 4000). */
    private static final java.util.Map<String, Double> WIN_CACHE = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Double>(512, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Double> e) { return size() > 4000; }
            });

    static double cachedWin(RefSet ref, Build b) {
        StringBuilder k = new StringBuilder().append(System.identityHashCode(ref)).append('#').append(ref.describe());
        for (Slot sl : Slot.values()) {
            Item it = b.items.get(sl);
            k.append('|').append(it == null ? "-" : it.describe() + "@" + it.level);
        }
        String key = k.toString();
        Double w = WIN_CACHE.get(key);
        if (w != null) return w;
        w = ref.win(PvpSim.of(b), SIM_RUNS);
        WIN_CACHE.put(key, w);
        return w;
    }

    static final class SimOutlook {
        double now, value;
        int partner = -1;
        double share;
        long ms;
    }

    /**
     * Both paths with the simulation; null when out of time. Each path has the drop pool its own item makes
     * (poolL with the equipped one kept, poolR with the new one on: DropModel rolls a drop's level from the equipped
     * item of its slot); the same list for both is the old single pool. fresh: a set around the build with the new item
     * on, when winL and winR are the means of both sides (Evaluator.compare): the pool's items are fought there too, and
     * the mean counts; else null.
     */
    static SimOutlook[] simOutlooks(Build current, Slot slot, Item left, Item right, Outlook L, Outlook R,
                                    List<PoolItem> poolL, List<PoolItem> poolR, double winL, double winR, RefSet fresh) {
        long t0 = System.nanoTime();
        RefSet ref = RefSet.of(current);
        Build bl = current.copy(), br = current.copy();
        bl.items.put(slot, left);
        br.items.put(slot, right);
        String kind = br.weaponType();
        java.util.List<Integer> usedL = new java.util.ArrayList<>(), usedR = new java.util.ArrayList<>();
        java.util.List<java.util.concurrent.Callable<Double>> tasks = new java.util.ArrayList<>();
        java.util.List<Build> builds = new java.util.ArrayList<>();
        if (poolL == poolR) {
            // one pool: the items each path gains most from and the ones that favour one path over the other most
            // (by the score), each simulated on both paths
            java.util.Set<Integer> pick = new java.util.LinkedHashSet<>();
            int m = L.each.length;
            double[][] keys = new double[4][m];
            for (int i = 0; i < m; i++) {
                keys[0][i] = R.each[i] / R.now;
                keys[1][i] = L.each[i] / L.now;
                keys[2][i] = R.each[i] / L.now - L.each[i] / L.now;
                keys[3][i] = -keys[2][i];
            }
            for (double[] k : keys) {
                Integer[] idx = new Integer[m];
                for (int i = 0; i < m; i++) idx[i] = i;
                Arrays.sort(idx, (x, y) -> Double.compare(k[y], k[x]));
                int n = 0;
                for (int i : idx) {
                    if (n >= SIM_K) break;
                    if (L.each[i] <= L.now * (1 + 1e-9) && R.each[i] <= R.now * (1 + 1e-9)) continue;   // helps neither
                    if (pick.add(i)) n++;
                }
            }
            for (int i : pick) {
                if (!usable(poolL.get(i), kind)) continue;
                usedL.add(i);
                usedR.add(i);
            }
        } else {
            // a pool each: the 2 x SIM_K items its own path gains most from (by the score)
            usedL.addAll(top(L, poolL, kind, 2 * SIM_K));
            usedR.addAll(top(R, poolR, kind, 2 * SIM_K));
        }
        for (int i : usedL) builds.add(with(bl, poolL.get(i)));
        for (int i : usedR) builds.add(with(br, poolR.get(i)));
        for (Build c : builds) tasks.add(() -> fresh == null ? cachedWin(ref, c) : (cachedWin(ref, c) + cachedWin(fresh, c)) / 2);
        long left0 = simBudgetMs - (System.nanoTime() - t0) / 1_000_000;
        if (left0 <= 0) return null;
        java.util.List<java.util.concurrent.Future<Double>> done;
        try {
            done = WORKERS.invokeAll(tasks, left0, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        double[] eachL = new double[poolL.size()], eachR = new double[poolR.size()];
        Arrays.fill(eachL, winL);
        Arrays.fill(eachR, winR);
        for (int k = 0; k < done.size(); k++) {
            java.util.concurrent.Future<Double> f = done.get(k);
            if (f.isCancelled()) return null;   // out of time: the verdict of the fights stands (apply)
            double w;
            try {
                w = f.get();
            } catch (Exception e) {
                return null;
            }
            if (k < usedL.size()) eachL[usedL.get(k)] = Math.max(winL, w);
            else eachR[usedR.get(k - usedL.size())] = Math.max(winR, w);
        }
        SimOutlook a = new SimOutlook(), b = new SimOutlook();
        a.now = winL;
        b.now = winR;
        a.value = horizonValue(eachL, winL, horizon);
        b.value = horizonValue(eachR, winR, horizon);
        if (poolL == poolR) {
            double best = 0, bestL = 0;
            for (int i = 0; i < eachL.length; i++) {
                if (eachR[i] - eachL[i] > best) { best = eachR[i] - eachL[i]; b.partner = i; }
                if (eachL[i] - eachR[i] > bestL) { bestL = eachL[i] - eachR[i]; a.partner = i; }
                if (eachR[i] > eachL[i] + Evaluator.SIM_TIE) b.share++;
                if (eachL[i] > eachR[i] + Evaluator.SIM_TIE) a.share++;
            }
        } else {
            // an item that takes the path past both "now"s (pools differ: no item-by-item pairing)
            double both = Math.max(winL, winR);
            a.partner = best(eachL, both);
            b.partner = best(eachR, both);
            for (double x : eachL) if (x > both + Evaluator.SIM_TIE) a.share++;
            for (double x : eachR) if (x > both + Evaluator.SIM_TIE) b.share++;
        }
        a.share /= poolL.size();
        b.share /= poolR.size();
        a.ms = b.ms = (System.nanoTime() - t0) / 1_000_000;
        return new SimOutlook[]{a, b};
    }

    /** Indices of the n pool items that raise o's score most (none that leave it where it is). */
    static java.util.List<Integer> top(Outlook o, List<PoolItem> pool, String kind, int n) {
        Integer[] idx = new Integer[o.each.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        Arrays.sort(idx, (x, y) -> Double.compare(o.each[y], o.each[x]));
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int i : idx) {
            if (out.size() >= n || o.each[i] <= o.now * (1 + 1e-9)) break;
            if (usable(pool.get(i), kind)) out.add(i);
        }
        return out;
    }

    static Build with(Build b, PoolItem p) {
        Build c = b.copy();
        c.items.put(p.slot, p.item);
        return c;
    }

    /** The index of the highest value above floor, -1 when none is. */
    static int best(double[] each, double floor) {
        int bi = -1;
        double bv = floor + Evaluator.SIM_TIE;
        for (int i = 0; i < each.length; i++) if (each[i] > bv) { bv = each[i]; bi = i; }
        return bi;
    }

    /** May overturn the greedy verdict in r; sets r.plan when it does (one drop pool for both paths). */
    public static void apply(Evaluator.Result r, Build current, Slot slot, Item left, Item right, double h0, List<PoolItem> pool) {
        apply(r, current, slot, left, right, h0, pool, pool, false, null);
    }

    /**
     * May overturn the greedy verdict in r; sets r.plan when it does. poolL / poolR: the next Pick Ones with the
     * equipped item kept / with the new one on. simOnly: decide by the simulation only, never by the score's own
     * look-ahead (when the score and the simulation disagreed on the pair itself). fresh: see simOutlooks.
     */
    public static void apply(Evaluator.Result r, Build current, Slot slot, Item left, Item right, double h0,
                             List<PoolItem> poolL, List<PoolItem> poolR, boolean simOnly, RefSet fresh) {
        if (r.note != null || poolL == null || poolR == null || poolL.size() < MIN_POOL || poolR.size() < MIN_POOL) return;
        Outlook L = outlook(current, slot, left, h0, poolL);
        Outlook R = outlook(current, slot, right, h0, poolR);
        r.reach = R.value / L.value;
        boolean sim = !Double.isNaN(r.winLeft) && !Double.isNaN(r.winRight);
        if (sim) {
            // a loss the simulation puts over SIM_MAX_LOSS is never taken now for a later gain. The score must not decide
            // it either: it is smooth and can miss the loss (issue #38: [EXP] Dread Helm Lvl 77 against [EXP] Undying
            // Mask Lvl 96, -2.1% by the score, -7.6 points in fights; the score's look-ahead took the mask)
            if (Math.abs(r.winLeft - r.winRight) > SIM_MAX_LOSS) return;
            // the score's look-ahead left the other option close: decide it with the simulation
            boolean keep = r.pick != Evaluator.Pick.RIGHT;
            Outlook other = keep ? R : L, mine = keep ? L : R;
            if (other.value >= mine.value * (1 - NEAR)) {
                SimOutlook[] so = simOutlooks(current, slot, left, right, L, R, poolL, poolR, r.winLeft, r.winRight, fresh);
                if (so != null) {
                    SimOutlook sl = so[0], sr = so[1];
                    r.simReachL = sl.value;
                    r.simReachR = sr.value;
                    r.refInfo = (r.refInfo == null ? "" : r.refInfo + " · ") + String.format(Locale.US,
                            "strategy simulation: keep %.1f%%, take %.1f%% (%d ms)", sl.value * 100, sr.value * 100, sl.ms);
                    SimOutlook a = keep ? sr : sl, b = keep ? sl : sr;
                    List<PoolItem> aPool = keep ? poolR : poolL;
                    Item ai = keep ? right : left, bi = keep ? left : right;
                    int ta = ItemMath.tier(ai.rarity), tb = ItemMath.tier(bi.rarity);
                    if (a.value >= b.value + Evaluator.SIM_TIE && a.now >= b.now - SIM_MAX_LOSS) {
                        r.pick = keep ? Evaluator.Pick.RIGHT : Evaluator.Pick.LEFT;
                        r.plan = simPlan(a, b, aPool);
                        r.planShort = simShortPlan(a, b, aPool);
                    } else if (Math.abs(a.value - b.value) < Evaluator.SIM_TIE && a.now >= b.now - TIE_MAX_LOSS && tb >= 0 && ta > tb) {
                        // even over the next Pick Ones: the rarer one, as for an even "now" (Evaluator), if it costs
                        // little now (2026-11-29, the user: the Crimson Gloves, Immortal, 1 point behind over 120)
                        r.pick = keep ? Evaluator.Pick.RIGHT : Evaluator.Pick.LEFT;
                        r.plan = String.format(Locale.US, "strategy: even over the next %d Pick Ones (keep %.1f%%, take %.1f%%), "
                                + "now %+.1f pts; rarer: %s", horizon, (keep ? b : a).value * 100, (keep ? a : b).value * 100,
                                (a.now - b.now) * 100, ai.rarity);
                        r.planShort = T.m("plan.short.tie");
                    }
                } else r.refInfo = (r.refInfo == null ? "" : r.refInfo + " · ") + "strategy simulation: out of time";
                // also when the simulation ran out of time: the score deciding then would make the verdict hang on how
                // fast the phone is, and a warm one is slow (issue #38)
                return;
            }
        }
        if (simOnly) return;
        if (r.pick != Evaluator.Pick.RIGHT) {
            if (overturn(R, L)) {
                r.pick = Evaluator.Pick.RIGHT;
                r.plan = plan(R, L, poolR, slot, true);
                r.planShort = shortPlan(R, L, poolR);
            }
        } else if (overturn(L, R)) {
            r.pick = Evaluator.Pick.LEFT;
            r.plan = plan(L, R, poolL, slot, false);
            r.planShort = shortPlan(L, R, poolL);
        }
    }

    static boolean overturn(Outlook a, Outlook b) {
        if (a.value < b.value * (1 + Evaluator.TIE)) return false;
        return a.now >= b.now * (1 - MAX_LOSS);
    }

    /** Share of next Pick Ones that bring an item making a better than b by more than TIE. */
    static double partnerShare(Outlook a, Outlook b) {
        int n = 0;
        for (int i = 0; i < a.each.length; i++) if (a.each[i] > other(a, b, i) * (1 + Evaluator.TIE)) n++;
        return (double) n / a.each.length;
    }

    static int bestPartner(Outlook a, Outlook b) {
        int best = -1;
        double gap = 1;
        for (int i = 0; i < a.each.length; i++) {
            double g = a.each[i] / other(a, b, i);
            if (g > gap) { gap = g; best = i; }
        }
        return best;
    }

    /** b's value for a's pool item i: the same item when both use one pool, else b's best of now (pools differ). */
    static double other(Outlook a, Outlook b, int i) {
        return a.pool == b.pool ? b.each[i] : Math.max(b.now, a.now);
    }

    static String plan(Outlook a, Outlook b, List<PoolItem> pool, Slot slot, boolean take) {
        double p = partnerShare(a, b);
        int best = bestPartner(a, b);
        return String.format(Locale.US, "strategy: now %+.1f%%, later when %s comes; %.1f%% chance on each Pick One "
                        + "(every %s Pick Ones on average), outlook over %d Pick Ones %+.1f%%",
                (a.now / b.now - 1) * 100, best < 0 ? "a fitting item" : partnerText(pool.get(best)).en(), p * 100,
                p > 0 ? String.valueOf(Math.round(1 / p)) : "?", horizon, (a.value / b.value - 1) * 100);
    }

    static T.Msg shortPlan(Outlook a, Outlook b, List<PoolItem> pool) {
        double p = partnerShare(a, b);
        int best = bestPartner(a, b);
        return T.m("plan.short", T.sp(a.now / b.now - 1), best < 0 ? T.m("plan.anyitem") : partnerText(pool.get(best)),
                p > 0 ? String.valueOf(Math.round(1 / p)) : "?");
    }

    static String simPlan(SimOutlook a, SimOutlook b, List<PoolItem> pool) {
        return String.format(Locale.US, "strategy: now %+.1f pts, later when %s comes; %.1f%% chance on each Pick One "
                        + "(every %s Pick Ones on average), outlook over %d Pick Ones %+.1f pts",
                (a.now - b.now) * 100, a.partner < 0 ? "a fitting item" : partnerText(pool.get(a.partner)).en(), a.share * 100,
                a.share > 0 ? String.valueOf(Math.round(1 / a.share)) : "?", horizon, (a.value - b.value) * 100);
    }

    static T.Msg simShortPlan(SimOutlook a, SimOutlook b, List<PoolItem> pool) {
        return T.m("plan.short.pts", String.format(Locale.US, "%+.0f", (a.now - b.now) * 100).replace("-", "−"),
                a.partner < 0 ? T.m("plan.anyitem") : partnerText(pool.get(a.partner)),
                a.share > 0 ? String.valueOf(Math.round(1 / a.share)) : "?");
    }

    /** "Gloves (Crit Chance + Double Hit)": the slot in the user's language on screen, the stats as the game names them. */
    static T.Msg partnerText(PoolItem p) {
        StringBuilder sb = new StringBuilder();
        int k = 0;
        for (String key : p.item.pct.keySet()) {
            if (k++ > 0) sb.append(" + ");
            sb.append(Labels.tr(key));
        }
        return T.m("plan.partner", T.m("slot." + p.slot.name()), sb.toString());
    }
}
