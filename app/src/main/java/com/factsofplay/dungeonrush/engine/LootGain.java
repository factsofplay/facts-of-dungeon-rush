package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * What one Pick One of a rarity brings: the win chance gained on average (RefSet), 0 for an item that is not better
 * than the equipped one (LootAdvice compares the Auto Loot filters with it).
 *
 * Few items are upgrades (fewer than 1 in 100 for Immortal at forge 97), so the average needs thousands of sampled items, and
 * fighting each of them takes a desktop minutes. The DPS x EHP score cannot tell which are worth a fight: on one real
 * build 29% of Divine's gain came from items the score puts 15 to 20% below the equipped one. So the fights are used to
 * learn what each stat is worth to this build, and the learned win chance then rates every sampled item:
 *  - ROUND items picked at random fight the set, then in ROUNDS - 1 more rounds ROUND items each that the fit so far
 *    calls close to an upgrade;
 *  - a ridge regression fits the log odds of their win chance on what they change in the fighter (Drops.features);
 *  - the fitted chance rates ITEMS items of each rarity; an item's gain counts with the fit's own error (MODEL_ERROR).
 *
 * The random numbers are fixed, so the same build, drops and opponents give the same numbers every time. One thread:
 * the caller's. Kept apart from RefSet's cache, whose locks a Pick One verdict may be waiting for.
 */
final class LootGain {
    private LootGain() {}

    /**
     * Items rated for each rarity. A build with few upgrades left needs this many: with 8,000 a handful of them decided
     * the average, and up to 7 of 60 draws gave another filter (issue #46).
     */
    static final int ITEMS = 40_000;
    /** The first of them, kept in memory: the items to fight are picked from these. */
    static final int POOL = 8000;
    /** Goes up when the gains are worked out in another way: an advice kept by an older version is then worked out again. */
    static final int METHOD = 2;
    /** Items fought in each round, all rarities together, and fights of each against every opponent. */
    static final int ROUNDS = 4, ROUND = 90, RUNS = 16;
    /**
     * The build fought with only its hit changed, and with only its health changed, at CURVE strengths a factor
     * e^CURVE_STEP apart from e^CURVE_FROM on: one more or one fewer hit to a win makes a step no smooth fit has (on
     * one modelled build 4% more hit brought 10 points, and the fit saw less than a fifth of Artifact's gain).
     */
    static final int CURVE = 25, CURVE_RUNS = 24;
    static final double CURVE_FROM = -0.44, CURVE_STEP = 0.04;
    /** Fights of the build itself against every opponent: every gain is measured from it, so an error in it is in all of them. */
    static final int BASE_RUNS = 1200;
    /** How far the fitted win chance is off beside the fights' own luck (0.5 to 1.2 points on real builds). */
    static final double MODEL_ERROR = 0.01;
    /** Items this much worse than the build weigh little in the fit: only the ones near an upgrade matter. */
    static final double FAR = 0.15, FAR_WEIGHT = 0.15;
    private static final double RIDGE = 0.02;

    /**
     * The gain of a Pick One by tier (win chance, 0.001 = 0.1 points), for the given tiers; the others are NaN.
     *
     * @param s    the drop model's level cap and exceptional share; its forge level and filters are not used
     * @param stop asked between the fights: true gives up
     * @return null when stopped
     */
    static double[] perPickOne(Build b, DropModel.Settings s, java.util.Collection<Integer> tiers, RefSet set, BooleanSupplier stop) {
        return perPickOne(b, s, tiers, set, stop, 0);
    }

    /** With other items for another seed (how far the numbers hang on the draw: tests). */
    static double[] perPickOne(Build b, DropModel.Settings s, java.util.Collection<Integer> tiers, RefSet set, BooleanSupplier stop, long seed) {
        double[] out = new double[ItemMath.TIERS.length];
        Arrays.fill(out, Double.NaN);
        if (tiers.isEmpty()) return out;
        Drops drops = new Drops(b, s, seed);
        double base = set.win(drops.me, BASE_RUNS, 77), odds = logit(base);
        for (int i = 0; i < CURVE; i++) {
            if (stop.getAsBoolean()) return null;
            double by = Math.exp(CURVE_FROM + i * CURVE_STEP);
            PvpSim.Fighter hit = drops.me.copy(), hp = drops.me.copy();
            hit.hit *= by;
            hp.maxHp *= by;
            drops.byHit[i] = logit(set.win(hit, CURVE_RUNS, 5 + i)) - odds;
            drops.byHp[i] = logit(set.win(hp, CURVE_RUNS, 105 + i)) - odds;
        }
        List<double[][]> pools = new ArrayList<>();
        List<Integer> order = new ArrayList<>(tiers);
        Collections.sort(order);
        for (int t : order) {
            double[][] x = new double[POOL][];
            for (int i = 0; i < POOL; i++) {
                if (i % 256 == 0 && stop.getAsBoolean()) return null;
                x[i] = drops.features(t, i);
            }
            pools.add(x);
        }
        Fit fit = new Fit();
        double[] w = null;
        for (int round = 0; round < ROUNDS; round++) {
            for (int k = 0; k < order.size(); k++) {
                double[][] x = pools.get(k);
                for (int i : w == null ? first(x, ROUND / order.size()) : close(x, w, odds, base, ROUND / order.size(), round)) {
                    if (stop.getAsBoolean()) return null;
                    double win = set.win(drops.fighter(order.get(k), i), RUNS, 991 + 31L * fit.size());
                    double p = Math.min(0.98, Math.max(0.02, win));
                    fit.add(x[i], logit(win) - odds, p * (1 - p) * (win > base - FAR ? 1 : FAR_WEIGHT));
                }
            }
            w = fit.solve(RIDGE);
        }
        for (int k = 0; k < order.size(); k++) {
            double sum = 0;
            for (int i = 0; i < ITEMS; i++) {
                if (i % 256 == 0 && stop.getAsBoolean()) return null;
                double[] x = i < POOL ? pools.get(k)[i] : drops.features(order.get(k), i);
                if (x != null) sum += gain(chance(w, x, odds) - base);
            }
            out[order.get(k)] = sum / ITEMS;
        }
        return out;
    }

    /** The items of one rarity by their number: the same number is the same item. */
    private static final class Drops {
        final Build b;
        final PvpSim.Fighter me;
        final String kind;
        final DropModel.Settings s = new DropModel.Settings();
        final Random rng = new Random(0);
        final long seed;
        /** What the hit alone and the health alone do to the log odds, at the strengths of the curve. */
        final double[] byHit = new double[CURVE], byHp = new double[CURVE];

        Drops(Build build, DropModel.Settings from, long seed) {
            this.seed = seed;
            b = build.copy();
            // the weapon by its name in the game: its projectile's speed is looked up for every item, and a name with a
            // tag ("[EXP] ...") takes a search through all names each time (about 5 times as slow)
            Item w = b.items.get(Slot.WEAPON);
            ItemNames.Entry known = w == null ? null : ItemNames.find(w.name);
            if (known != null) {
                w = w.copy();
                w.weaponType = w.weaponKind();
                w.name = known.name;
                b.items.put(Slot.WEAPON, w);
            }
            me = PvpSim.of(b);
            kind = b.weaponType();
            s.maxLevel = from.maxLevel;
            s.exceptional = from.exceptional;
        }

        /** Item i of the rarity; null for a weapon of the other kind (never taken). */
        private Strategy.PoolItem item(int tier, int i) {
            // far apart seeds: the first numbers of a Random with a near seed are near too
            rng.setSeed((i + 1) * 0x9E3779B97F4A7C15L ^ tier * 0xC2B2AE3D27D4EB4FL ^ seed * 0x165667B19E3779F9L);
            Strategy.PoolItem p = DropModel.sampleOf(b, s, rng, tier);
            return Strategy.usable(p, kind) ? p : null;
        }

        /** The build with item i of the rarity on. */
        PvpSim.Fighter fighter(int tier, int i) {
            return PvpSim.of(Strategy.with(b, item(tier, i)));
        }

        /**
         * What item i of the rarity changes in the fighter, each stat over about the most one item brings of it; the
         * first is the constant. The four stats that move a fight most are also there squared and by the hit, and each
         * slot has a constant: what taking the equipped item off costs. Null for an item that is never taken.
         */
        double[] features(int tier, int i) {
            Strategy.PoolItem p = item(tier, i);
            if (p == null) return null;
            PvpSim.Fighter f = PvpSim.of(Strategy.with(b, p));
            double cooldown = 0, petDamage = 0;
            if (!f.pets.isEmpty()) {
                cooldown = f.pets.get(0).cdMult - me.pets.get(0).cdMult;
                petDamage = f.pets.get(0).dmgMult - me.pets.get(0).dmgMult;
            }
            double moreHit = Math.log(f.hit / me.hit), moreHp = Math.log(f.maxHp / me.maxHp), hit = 3 * moreHit, hp = 3 * moreHp,
                    speed = (f.attackSpeed - me.attackSpeed) / 30, twice = (f.doubleHit - me.doubleHit) / 30;
            double[] x = {1, at(byHit, moreHit), at(byHp, moreHp), hit, hp, speed, twice,
                    hit * hit, hp * hp, speed * speed, twice * twice, hit * hp, hit * speed, hit * twice,
                    (f.triple - me.triple) / 25, (f.crit - me.crit) / 10, (f.critDamage - me.critDamage) / 80, (f.mega - me.mega) / 8,
                    (f.block - me.block) / 4, (f.lifesteal - me.lifesteal) / 15, (f.regen - me.regen) / 5,
                    (f.thorns - me.thorns) / 12, (f.meleeDef - me.meleeDef) / 60, (f.rangedDef - me.rangedDef) / 60,
                    (f.critTaken - me.critTaken) / 40, (f.knockback - me.knockback) / 12, (f.moveSpeed - me.moveSpeed) * 2,
                    cooldown * 10, petDamage * 3, 0, 0, 0, 0, 0, 0};
            x[x.length - 1 - Arrays.asList(DropModel.FORGE_SLOTS).indexOf(p.slot)] = 0.5;
            return x;
        }
    }

    /** A curve's value at a strength e^x, between its points along the line, beyond them the last one. */
    static double at(double[] curve, double x) {
        double u = Math.max(0, Math.min(curve.length - 1, (x - CURVE_FROM) / CURVE_STEP));
        int i = Math.min(curve.length - 2, (int) u);
        return curve[i] + (u - i) * (curve[i + 1] - curve[i]);
    }

    /** The first n items that can be worn. */
    private static List<Integer> first(double[][] x, int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < x.length && out.size() < n; i++) if (x[i] != null) out.add(i);
        return out;
    }

    /** About n items, the likelier an upgrade by the fit so far the likelier in; spread evenly over the pool, others each round. */
    private static List<Integer> close(double[][] x, double[] w, double odds, double base, int n, int round) {
        double[] q = new double[x.length];
        double total = 0, at = (0.5 + 0.38 * round) % 1;
        for (int i = 0; i < x.length; i++) if (x[i] != null) total += q[i] = need(chance(w, x[i], odds) - base, 0.03);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            at += q[i] * n / total;
            if (at >= 1) {
                out.add(i);
                at -= Math.floor(at);
            }
        }
        return out;
    }

    private static double chance(double[] w, double[] x, double odds) {
        double z = odds;
        for (int i = 0; i < w.length; i++) z += w[i] * x[i];
        return 1 / (1 + Math.exp(-z));
    }

    static double logit(double p) {
        double q = Math.min(0.995, Math.max(0.005, p));
        return Math.log(q / (1 - q));
    }

    /** The expected max(0, gain) of an item the fit rates d better, the fit being off by MODEL_ERROR. */
    static double gain(double d) {
        double z = d / MODEL_ERROR;
        // normal() is an approximation: far below an upgrade the sum can come out a hair under 0, which reads as "not known"
        return Math.max(0, d * normal(z) + MODEL_ERROR * density(z));
    }

    /** How much a fight against an item rated d tells: the root of the expected squared gain, the rating off by sd. */
    private static double need(double d, double sd) {
        double z = d / sd;
        return Math.sqrt(Math.max(0, (d * d + sd * sd) * normal(z) + d * sd * density(z))) + 1e-9;
    }

    private static double density(double z) {
        return Math.exp(-z * z / 2) / Math.sqrt(2 * Math.PI);
    }

    /** The normal distribution (Abramowitz and Stegun 26.2.17, off by less than 1e-7). */
    static double normal(double z) {
        double t = 1 / (1 + 0.2316419 * Math.abs(z));
        double tail = density(z) * t * (0.31938153 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))));
        return z > 0 ? 1 - tail : tail;
    }

    /** Weighted ridge regression by the normal equations. */
    static final class Fit {
        private double[][] a;
        private int n;

        int size() { return n; }

        void add(double[] x, double y, double weight) {
            int k = x.length;
            if (a == null) a = new double[k][k + 1];
            for (int i = 0; i < k; i++) {
                for (int j = 0; j < k; j++) a[i][j] += weight * x[i] * x[j];
                a[i][k] += weight * x[i] * y;
            }
            n++;
        }

        double[] solve(double ridge) {
            int k = a.length;
            double[][] m = new double[k][];
            for (int i = 0; i < k; i++) {
                m[i] = a[i].clone();
                m[i][i] += ridge;
            }
            // positive definite with the ridge: no pivoting needed
            for (int c = 0; c < k; c++)
                for (int r = 0; r < k; r++) {
                    if (r == c) continue;
                    double f = m[r][c] / m[c][c];
                    for (int j = c; j <= k; j++) m[r][j] -= f * m[c][j];
                }
            double[] w = new double[k];
            for (int i = 0; i < k; i++) w[i] = m[i][k] / m[i][i];
            return w;
        }
    }
}
