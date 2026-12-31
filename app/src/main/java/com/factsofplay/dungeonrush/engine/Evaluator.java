package com.factsofplay.dungeonrush.engine;

import java.util.Locale;

/**
 * Compares the equipped item (left) with the found item (right) in the same slot.
 *
 * PvP is a race: I win when  myDPS / enemyEHP  >  enemyDPS / myEHP,  i.e. when  myDPS x myEHP  is larger.
 *   PvP score = DPS * EHP
 *   EHP       = (HP + heal/s * FIGHT) / (1 - block)
 * FIGHT = how many seconds of healing count. It was 1.0 (the exchange of blows in four PvP videos lasts 0.3 - 1 s),
 * but that valued Lifesteal far above what it wins: in PvpSim against 28 real opponents (their profile stats, scaled
 * to 1 - 6x my power, 2026-11-15) +10% Lifesteal won +0.8 points, +7.6% Health +2.2, +7.6% Damage +1.5, while the
 * score with 1.0 ranked Lifesteal (+10%) over Damage (+9%) and Health (+3%). Healing only comes with my own hits,
 * and the hits that decide a fight come in a burst before it adds up. With 0.1 the score's Lifesteal / Health
 * ratio (0.34) matches the simulation's (0.35).
 * (The previous model used a mirror opponent with our own DPS and divided by (incoming - heal); with
 * high Lifesteal that blows up - at 66% LS it valued +5% Lifesteal like +22% - and pushed the build to
 * Lifesteal over Ranged Damage.)
 *
 * Melee builds also pay an opening toll: a ranged opponent stops at range and shoots while we walk in.
 * Measured on PvP videos (2026-11-11): the first hit lands ~0.47 s after the opponent's, by then
 * 55% (normal arrow) to 100% (one opponent) of our HP was gone, and Lifesteal heals nothing before we hit.
 * So for melee:  HP_eff = HP - H0 * (1 - block),  H0 = HEAD_START * HP of the equipped build
 * (the same absolute amount for both candidates: extra HP and Block soak it, Lifesteal does not).
 */
public final class Evaluator {
    private Evaluator() {}

    /** Within +/-1.5% the difference is smaller than our measurement error. */
    public static final double TIE = 0.015;

    /** Seconds of an average PvP exchange (see above). */
    public static final double FIGHT = 0.1;

    /** Share of the current HP lost to a ranged opponent before a melee build lands its first hit. */
    public static final double HEAD_START = 0.5;

    public enum Pick { LEFT, RIGHT, TIE }

    public static class Result {
        public Slot slot;
        public Pick pick;
        public double score, dps, hp, heal;   // ratios right/left
        public Build.Stats left, right;
        /** Set when the decision comes from the build focus rather than the numbers. */
        public String note;
        /** Set when the two-step look-ahead overturned the greedy verdict (see Strategy). */
        public String plan;
        /** One overlay line for the plan (shown in the user's language). */
        public T.Msg planShort;
        /** Best build reachable with one more recent item: right / left. */
        public double reach = 1;
        /**
         * Win chances in simulated PvP fights (RefSet) with the equipped item and with the found one, as the choice was
         * made with them: over the draws around the equipped build, and for a swap that these advised over the draws
         * around the new build too (see compare). NaN when not simulated. When set they decide (score = their ratio),
         * the DPS x EHP score is kept in analyticScore.
         */
        public double winLeft = Double.NaN, winRight = Double.NaN, analyticScore = 1;
        /** Reference set draws averaged around the equipped build (1, or more), and as many around the new one when they were asked. */
        public int draws = 1;
        /** Where the verdict's time went (2026-12-07, the user: "log it"): the fights against the sets, the look-ahead. */
        public long fightsMs, aheadMs;
        /**
         * Of fightsMs, the time spent getting the reference sets (RefSet.of: made, or found ready from the prewarm),
         * summed over the draws, which run side by side.
         */
        public long setsMs;
        /** A close call's direction when its 95% range is clear of zero (+1 right, -1 left), else 0. */
        public int clearSign;
        /** The simulated look-ahead's value of keeping / taking (Strategy), NaN when it did not run. */
        public double simReachL = Double.NaN, simReachR = Double.NaN;
        public Pick analyticPick;
        /** Set when one of the two weapons is a staff and the other is not (see Build.Stats.shotFactor). */
        public String shotNote;
        /** Which opponents the simulation used (RefSet.describe), for the log. */
        public String refInfo;
        double h0;

        /** The verdict for the log (English). */
        public String headline() {
            if (plan != null) return (pick == Pick.RIGHT ? "TAKE RIGHT" : "KEEP CURRENT") + "  (" + plan + ")";
            if (note != null) return (pick == Pick.RIGHT ? "TAKE RIGHT" : "KEEP CURRENT") + "  (" + note + ")";
            if (pick == Pick.TIE) return "≈ Tie";
            return (pick == Pick.RIGHT ? "TAKE RIGHT" : "KEEP CURRENT") + "  (" + scoreText(pick == Pick.RIGHT) + ")";
        }

        /** The verdict's size for the log: win chance points from the simulation, else the score's percent. */
        public String scoreText(boolean forRight) {
            if (!Double.isNaN(winLeft))
                return String.format(Locale.US, "%+.1f pts", (forRight ? winRight - winLeft : winLeft - winRight) * 100);
            return String.format(Locale.US, "%+.1f%%", pct(forRight ? score : 1 / score));
        }

        /** The same on screen, in the user's language. */
        public String scoreShown(boolean forRight) {
            if (!Double.isNaN(winLeft))
                return T.t("pick.pts", String.format(Locale.US, "%+.1f", (forRight ? winRight - winLeft : winLeft - winRight) * 100).replace("-", "−"));
            return T.spct1(pct(forRight ? score : 1 / score) / 100);
        }

        public String details() {
            String shot = shotNote == null ? "" : " · " + shotNote;
            return String.format(Locale.US, "Right: DPS %+.1f%% · Health %+.1f%% · Healing %+.1f%%",
                    pct(dps), pct(hp), pct(heal)) + shot;
        }

        static double pct(double ratio) { return (ratio - 1) * 100; }
    }

    /** The two builds of a Pick One and what does not hang on the opponents. */
    private static final class Pair {
        final Slot slot;
        final Item left, right;
        final Build a, b;
        final Build.Stats sa, sb;
        final PvpSim.Fighter fa, fb;
        final double h0;
        /** With an explicit focus and one weapon of each kind: the side that fits it, else null. */
        final Pick focus;
        long setsNs;

        Pair(Build current, Slot slot, Item left, Item right) {
            this.slot = slot;
            this.left = left;
            this.right = right;
            a = current.copy();
            a.items.put(slot, left);
            b = current.copy();
            b.items.put(slot, right);
            sa = a.stats();
            sb = b.stats();
            fa = PvpSim.of(a);
            fb = PvpSim.of(b);
            h0 = "melee".equals(current.weaponType()) ? HEAD_START * sa.hp : 0;
            boolean kinds = slot == Slot.WEAPON && current.explicitFocus() && left.weaponKind() != null && right.weaponKind() != null
                    && !left.weaponKind().equals(right.weaponKind());
            focus = !kinds ? null : current.focus.equals(right.weaponKind()) ? Pick.RIGHT : Pick.LEFT;
        }
    }

    public static Result compare(Build current, Slot slot, Item left, Item right) {
        return compare(current, slot, left, right, null, null);
    }

    /** The verdict on the given draws, {left chance, right chance} each; null: no fights, the DPS x EHP score decides. */
    private static Result judge(Pair p, double[][] w) {
        Item left = p.left, right = p.right;
        Build.Stats sa = p.sa, sb = p.sb;
        double h0 = p.h0;
        Result r = new Result();
        r.h0 = h0;
        r.slot = p.slot;
        r.left = sa;
        r.right = sb;
        r.dps = ratio(sb.dps, sa.dps);
        r.hp = ratio(sb.hp, sa.hp);
        r.heal = ratio(sb.heal, sa.heal);
        r.score = ratio(score(sb, h0), score(sa, h0));
        if (sa.shotFactor != sb.shotFactor)
            r.shotNote = String.format(Locale.US, "%s is a staff (slow shots, -%.0f%%)", sb.shotFactor < sa.shotFactor ? "the right one" : "the equipped one",
                    (1 - Build.STAFF_FACTOR) * 100);
        if (r.score > 1 + TIE) r.pick = Pick.RIGHT;
        else if (r.score < 1 / (1 + TIE)) r.pick = Pick.LEFT;
        else r.pick = Pick.TIE;
        r.analyticScore = r.score;
        r.analyticPick = r.pick;
        // the verdict: simulated fights (RefSet), when they tell the two apart
        if (w != null) {
            int n = r.draws = w.length;
            double[] d = diffs(w);
            double wl = mean(w, 0), wr = mean(w, 1);
            if (n > 1) r.clearSign = clearSign(d, n);
            if (Math.max(wl, wr) > 0.02 && Math.min(wl, wr) < 0.98) {
                r.winLeft = wl;
                r.winRight = wr;
                r.score = (0.02 + wr) / (0.02 + wl);
                r.pick = wr - wl >= SIM_TIE ? Pick.RIGHT : wl - wr >= SIM_TIE ? Pick.LEFT : Pick.TIE;
                // under a tie but the same way on every draw, within the 95% range: the better one, however little
                // (a staff's slower shots; an item that is better in both damage and health)
                if (r.pick == Pick.TIE && r.clearSign != 0) {
                    r.pick = r.clearSign > 0 ? Pick.RIGHT : Pick.LEFT;
                    r.note = String.format(Locale.US, "less than a tie (%+.1f pts) but the same on every draw", (wr - wl) * 100);
                }
                // still even in fights: damage x health, when it tells them apart (a staff with the same numbers as a
                // bow; before rarity and level, 2026-12-07)
                else if (r.pick == Pick.TIE && r.analyticPick != Pick.TIE) {
                    r.pick = r.analyticPick;
                    r.note = String.format(Locale.US, "even in fights (%+.1f pts), better by damage x health", (wr - wl) * 100);
                }
            }
        }

        // With an explicit focus, a weapon of the focus type always wins over one of the other type:
        // otherwise all the gear built for the old type would keep the old weapon forever.
        if (p.focus != null) {
            r.pick = p.focus;
            r.note = "focus: " + p.a.focus;
        }
        // equal now: the rarer one. Its main stat is sqrt(10) times higher per tier at the same level and keeps
        // growing with its level (an Artifact necklace at Lvl 1 already has more Health than a Mythic one at
        // Lvl 100), and the game would ask to confirm selling the rarer one anyway.
        if (r.pick == Pick.TIE) {
            int tl = ItemMath.tier(left.rarity), tr = ItemMath.tier(right.rarity);
            if (tl >= 0 && tr > tl) {
                r.pick = Pick.RIGHT;
                r.note = "tie, the right one is rarer: " + right.rarity;
            } else if (tl >= 0 && tr == tl && left.level > 0 && right.level > left.level) {
                // same rarity: the higher level. The next drops of this rarity come at the equipped level + -2..+4,
                // so the slot climbs from there (2026-11-15: Verdant Helmet Lvl 3 next to the maintainer's Elven Helmet Lvl 1)
                r.pick = Pick.RIGHT;
                r.note = "tie, the right one has a higher level: Lvl " + right.level;
            }
        }
        return r;
    }

    private static double[] diffs(double[][] w) {
        double[] d = new double[w.length];
        for (int i = 0; i < d.length; i++) d[i] = w[i][1] - w[i][0];
        return d;
    }

    private static double mean(double[][] w, int side) {
        double s = 0;
        for (double[] x : w) s += x[side];
        return s / w.length;
    }

    /**
     * The first draw around the equipped build with more behind it, until the mean is clear of a tie or clearly inside
     * one: DRAWS at least, MAX_DRAWS at most (paired: both items meet the same opponents). The draws in parallel, a
     * batch at a time (2026-12-07, "Pick One takes too long": 8 draws one after another took 0.5-1.6 s on a desktop,
     * the sets' making most of it).
     */
    private static double[][] more(Pair p, double[][] first) {
        java.util.List<double[]> w = new java.util.ArrayList<>(java.util.Arrays.asList(first));
        int nt = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        while (w.size() < MAX_DRAWS) {
            int n = w.size(), batch = Math.min(MAX_DRAWS - n, Math.max(n < DRAWS ? DRAWS - n : 1, nt));
            w.addAll(java.util.Arrays.asList(draws(p, v -> RefSet.of(p.a, v), n, batch)));
            if (w.size() >= DRAWS && settled(diffs(w.toArray(new double[0][])), w.size())) break;
        }
        return w.toArray(new double[0][]);
    }

    /**
     * Win chance points within which the two items count as equal. Was 0.005 (the simulation's own wobble); but the
     * draw of the reference set moves a decision by about 1.5 points (sd), and by 0.9 averaged over DRAWS draws, so a
     * difference under 1.5 points is no difference: then the rarer item, then the higher level, then the equipped one.
     */
    public static final double SIM_TIE = 0.015;

    /**
     * Draws of the reference set for a close call at most (2026-12-07: the maintainer's Infernal Tome with Crit Chance 9.77%
     * against one with Crit Damage 93.95%, 2.6 points better over 20 draws, came out 1.4 over 3 on the maintainer's phone, a tie,
     * and the higher level one went on).
     */
    static final int MAX_DRAWS = 8;

    private static java.util.concurrent.ExecutorService pool;

    private static synchronized java.util.concurrent.ExecutorService pool() {
        if (pool == null) {
            int nt = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
            pool = java.util.concurrent.Executors.newFixedThreadPool(nt, r -> {
                Thread t = new Thread(r, "pick-draws");
                t.setDaemon(true);
                return t;
            });
        }
        return pool;
    }

    /** Draws from..from+count-1 of a set: {left chance, right chance} each, at the same time. */
    private static double[][] draws(Pair p, java.util.function.IntFunction<RefSet> set, int from, int count) {
        double[][] out = new double[count][];
        java.util.List<java.util.concurrent.Future<double[]>> fs = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            final int v = from + i;
            fs.add(pool().submit(() -> draw(p, set, v)));
        }
        for (int i = 0; i < count; i++) {
            double[] x;
            try {
                x = fs.get(i).get();
            } catch (Exception e) {
                x = draw(p, set, from + i);
            }
            out[i] = new double[]{x[0], x[1]};
            p.setsNs += (long) x[2];
        }
        return out;
    }

    /** {left chance, right chance, nanoseconds spent getting the set}. */
    private static double[] draw(Pair p, java.util.function.IntFunction<RefSet> set, int variant) {
        long t0 = System.nanoTime();
        RefSet s = set.apply(variant);
        long ns = System.nanoTime() - t0;
        return new double[]{s.win(p.fa), s.win(p.fb), ns};
    }

    /**
     * The reference sets of a build made ahead, in the background, so the next Pick One finds them ready (made after
     * a verdict, for the build that will be on: the chest's opening hides it).
     */
    public static void prewarm(Build b) {
        Build c = b.copy();
        for (int v = 0; v < MAX_DRAWS; v++) {
            final int vv = v;
            pool().submit(() -> {
                try {
                    RefSet.of(c, vv);
                } catch (RuntimeException ignored) {
                }
            });
        }
    }

    /** +1 / -1 when the 95% range of the mean difference is above / below zero, 0 when it crosses it. */
    static int clearSign(double[] d, int n) {
        if (n < 2) return 0;
        double m = 0;
        for (int i = 0; i < n; i++) m += d[i];
        m /= n;
        double v = 0;
        for (int i = 0; i < n; i++) v += (d[i] - m) * (d[i] - m);
        double half = CapeOutlook.t95(n) * Math.sqrt(v / (n - 1) / n);
        return m - half > 0 ? 1 : m + half < 0 ? -1 : 0;
    }

    /** The mean difference is clear of the tie zone, or the whole 95% range is inside it. */
    static boolean settled(double[] d, int n) {
        double m = 0;
        for (int i = 0; i < n; i++) m += d[i];
        m /= n;
        double v = 0;
        for (int i = 0; i < n; i++) v += (d[i] - m) * (d[i] - m);
        double half = CapeOutlook.t95(n) * Math.sqrt(v / (n - 1) / n);
        return Math.abs(m) - half >= SIM_TIE || Math.abs(m) + half < SIM_TIE;
    }
    /** Below this difference (one draw) the decision is averaged over DRAWS draws of the reference set; a gain always is. */
    static final double CLOSE = 0.04;
    static final int DRAWS = 3;

    /** compare() plus the look-ahead, one drop pool for both paths. */
    public static Result compare(Build current, Slot slot, Item left, Item right, java.util.List<Strategy.PoolItem> pool) {
        return compare(current, slot, left, right, pool, pool);
    }

    /**
     * The verdict with the look-ahead over the next Pick Ones (Strategy), each path with its own drop pool (poolL: the
     * equipped item kept, poolR: the new one on; null: no look-ahead).
     *
     * A swap is asked twice, a keep that the equipped side already says once (issue #52). A set's opponents are chosen where the fight is open for the build
     * the set is made for, so each opponent the equipped item is good against is made stronger until that is used up: a
     * set around the equipped build flatters the new item, one around the new build the equipped (105 of 106 recorded
     * swaps, 1.8 points on average, 12.6 at most; 13.5 and 27.5 on SwapBothSidesTest's necklaces without any stored
     * profile). So:
     *  - no swap on one draw: a gain of CLOSE or more is averaged over more draws as a close call is (a necklace that
     *    loses 3.5 points over 100 draws went on for a first draw of +4.8);
     *  - when the draws around the equipped build say take, as many are made around the build with the new item on, and
     *    the means of the two sides decide, by the same thresholds, ties and look-ahead.
     * Over whole chains of finds this left the win chance 2.5 (+-0.6) points higher after 15,400 Pick Ones from strong
     * gear and 4.3 (+-1.4) after 13,600 from weak gear than the draws around the equipped build alone. Asking both sides
     * to say take was no better on weak gear: it also refuses the even swaps a slot climbs by.
     */
    public static Result compare(Build current, Slot slot, Item left, Item right,
                                 java.util.List<Strategy.PoolItem> poolL, java.util.List<Strategy.PoolItem> poolR) {
        Pair p = new Pair(current, slot, left, right);
        long[] ns = new long[2];   // the fights, the look-ahead
        if (p.fa.hit * p.fa.maxHp <= 0) return verdict(p, null, null, poolL, poolR, ns);
        long t0 = System.nanoTime();
        RefSet set = RefSet.of(p.a);
        p.setsNs = System.nanoTime() - t0;
        double[][] old = {{set.win(p.fa), set.win(p.fb)}};
        double gain = old[0][1] - old[0][0];
        if (Math.abs(gain) < CLOSE || gain >= CLOSE && p.focus == null) old = more(p, old);
        ns[0] = System.nanoTime() - t0;
        Result r = verdict(p, old, null, poolL, poolR, ns);
        double[][] fresh = null;
        if (r.pick == Pick.RIGHT && p.focus == null) {
            if (old.length == 1) {   // the look-ahead alone would take it
                t0 = System.nanoTime();
                old = more(p, old);
                ns[0] += System.nanoTime() - t0;
                r = verdict(p, old, null, poolL, poolR, ns);
            }
            if (r.pick == Pick.RIGHT) {
                t0 = System.nanoTime();
                fresh = draws(p, v -> RefSet.aside(p.b, v), 0, old.length);
                double[][] both = new double[old.length][];
                for (int i = 0; i < both.length; i++) both[i] = new double[]{(old[i][0] + fresh[i][0]) / 2, (old[i][1] + fresh[i][1]) / 2};
                ns[0] += System.nanoTime() - t0;
                r = verdict(p, both, RefSet.aside(p.b, 0), poolL, poolR, ns);
            }
        }
        r.refInfo = set.describe() + (old.length == 1 ? "" : " · average of " + old.length + " draws" + (fresh == null ? "" : " on each side: "
                + side("around the equipped one", old) + ", " + side("around the new one", fresh))) + (r.refInfo == null ? "" : " · " + r.refInfo);
        r.fightsMs = ns[0] / 1_000_000;
        r.setsMs = p.setsNs / 1_000_000;
        r.aheadMs = ns[1] / 1_000_000;
        return r;
    }

    private static String side(String name, double[][] w) {
        double l = mean(w, 0) * 100, r = mean(w, 1) * 100;
        return String.format(Locale.US, "%s %.1f%% -> %.1f%% (%+.1f pts)", name, l, r, r - l);
    }

    /**
     * judge() and the look-ahead. Its first step is the DPS x EHP score: when that score and the simulation disagree on
     * the pair, only averaged draws are looked ahead, and only with the simulation (2026-12-12, the user's [EXP] Radiant
     * Shield, Divine Lvl 2, against an Infernal Tome Lvl 95: +1.9 pts now for the tome, the score for the shield, so no
     * look-ahead ran; over the next 251 Pick Ones the two came out even, 38.6% against 38.4%, and an even look-ahead
     * keeps the rarer item).
     */
    private static Result verdict(Pair p, double[][] w, RefSet fresh, java.util.List<Strategy.PoolItem> poolL,
                                  java.util.List<Strategy.PoolItem> poolR, long[] ns) {
        Result r = judge(p, w);
        long t0 = System.nanoTime();
        boolean agree = Double.isNaN(r.winLeft) || r.analyticPick == r.pick;
        if (agree || r.draws > 1) Strategy.apply(r, p.a, p.slot, p.left, p.right, p.h0, poolL, poolR, !agree, fresh);
        ns[1] += System.nanoTime() - t0;
        return r;
    }

    static double score(Build.Stats s, double h0) {
        // melee: the ranged opponent's opening volley; Move Speed shortens the walk, Defence softens it
        double hpEff = Math.max(s.hp - h0 * (1 - s.block) / (1 + s.moveSpeed) / (1 + s.rangedDef), 0.05 * s.hp);
        double ehp = (hpEff + s.heal * FIGHT) / Math.max(1 - s.block, 0.1) * s.defenceMult;
        return (s.dps * s.shotFactor + s.thornsDps) * Math.max(ehp, 1);
    }

    static double ratio(double x, double y) {
        if (y <= 0) return x > 0 ? 9.99 : 1;
        return x / y;
    }
}
