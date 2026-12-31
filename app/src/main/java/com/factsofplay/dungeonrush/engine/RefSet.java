package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The opponents a Pick One or cloak decision is simulated against (2026-11-24, replaces PvpScore's 28 fixed profiles
 * of 2026-11-12..14: their stat percentages were those of low-level players, they had no pets, and the gains they
 * gave were about a third of the gains against the maintainer's real opponents).
 *
 * Two halves, each weighted by how the fight goes for the build of the decision:
 *  - rule opponents, built from MY gear by the game's own rules: every item keeps its rarity, level, main stat and
 *    number of sub stats, the sub stats are rolled again (types uniform, values as DropModel.subValue); half fight
 *    melee, half ranged; pets of my pets' rarities and levels, kinds at random. So a new player's opponents have few
 *    small sub stats and a top player's have many large ones, with no profile collected. Checked on 2026-11-24
 *    against the maintainer's 39 real profiles: medians AS 25 / DH 27 / crit 8.2 / LS 17.5 / Block 4.6 against 29 / 27 / 7.2 /
 *    14.8 / 3.4.
 *  - real opponents, once at least MIN_REAL stored profiles are close fights: their stats mixed across profiles
 *    (Attack Speed of one, Double Hit of another, pets of a third...), so a few profiles give many opponents in the
 *    proportions real players have. It corrects what the rules miss (Lifesteal and Attack Speed counted about half).
 * Every opponent is tried at powers from 0.3x to 12x and kept where the fight is not decided: weights 65% for the
 * ones that beat me mostly (I win 5-30%), 25% even (30-70%), 10% weaker (70-95%). Fights I always win or always
 * lose change with no stat and only thin out the result. The goal is climbing: beating the stronger ones.
 * In the 12 half/half splits of the maintainer's profiles this set ranked the 123 Pick One items of that history closer to the
 * held-out real opponents than the 28 fixed profiles in 10 of 12.
 *
 * Both items of a decision are simulated against the same set with the same random numbers. The set is kept while
 * the build and the stored profiles stay the same.
 *
 * The choice of the powers by one build favours the other: what the build is good at is matched by stronger opponents.
 * So a Pick One's swap is weighed on sets around both builds (Evaluator.compare, issue #52).
 */
public final class RefSet {
    /** Win bands: weaker (70-95%), even (30-70%), stronger (5-30%). */
    static final double[] BAND_WEIGHT = {0.10, 0.25, 0.65};
    static final int RULE_BUILDS = 16, REAL_BUILDS = 16, PER_BAND = 8, MIN_REAL = 10;
    static final int CLASSIFY_RUNS = 60, RUNS = 300;
    static final double LADDER_FROM = 0.3, LADDER_TO = 12, LADDER_STEP = 1.25;

    /** The stored opponent profiles (set by the app; empty in tests and before any profile was opened). */
    public static volatile java.util.function.Supplier<List<PvpSim.Fighter>> stored = Collections::emptyList;

    final List<PvpSim.Fighter> opps = new ArrayList<>();
    final List<Double> weights = new ArrayList<>();
    public int ruleCount, realCount, storedClose;
    /** Share of the rule opponents given exceptional stats (see exceptionals). */
    public double exceptionalShare;

    private RefSet() {}

    /** A set of the given opponents and weights (tests). */
    static RefSet of(List<PvpSim.Fighter> opps, List<Double> weights) {
        RefSet s = new RefSet();
        s.opps.addAll(opps);
        s.weights.addAll(weights);
        return s;
    }

    /** Weighted win chance of this build against the set. */
    public double win(PvpSim.Fighter me) {
        return win(me, RUNS);
    }

    /** With fewer fights per opponent (Strategy's look-ahead screens many builds). */
    public double win(PvpSim.Fighter me, int runs) {
        PvpSim.Key k = PvpSim.key(me, runs);
        Double known;
        synchronized (memo) {
            known = memo.get(k);
        }
        if (known != null) {
            memoHits.incrementAndGet();
            return known;
        }
        double s = 0;
        for (int i = 0; i < opps.size(); i++) s += weights.get(i) * PvpSim.simulate(me, opps.get(i), runs, 7919L * i + 1).win;
        synchronized (memo) {
            memo.put(k, s);
        }
        return s;
    }

    /** With the fights of another seed, not kept in the memo (LootGain fights hundreds of items once each). */
    double win(PvpSim.Fighter me, int runs, long seed) {
        double s = 0;
        for (int i = 0; i < opps.size(); i++) s += weights.get(i) * PvpSim.simulate(me, opps.get(i), runs, 7919L * i + seed).win;
        return s;
    }

    /**
     * The win chances already worked out against this set, by the fighter's exact key and the fights per opponent
     * (PvpSim.Key), the newest WIN_MEMO. The set does not change once made and every opponent's fights are seeded by
     * its place in the set, so a fighter's chance comes out the same each time: the equipped build is simulated once
     * per set, not on every Pick One (Evaluator.compare asks for it each time, also on every extra draw).
     */
    static final int WIN_MEMO = 256;
    private final java.util.Map<PvpSim.Key, Double> memo = new java.util.LinkedHashMap<PvpSim.Key, Double>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<PvpSim.Key, Double> eldest) {
            return size() > WIN_MEMO;
        }
    };
    /** How often win() was answered from the memo (tests). */
    final java.util.concurrent.atomic.AtomicInteger memoHits = new java.util.concurrent.atomic.AtomicInteger();

    /** Against the same opponents grown (or shrunk) by scale in power, hit and health alike (CapeOutlook). */
    public double win(PvpSim.Fighter me, int runs, double scale) {
        if (Math.abs(scale - 1) < 1e-9) return win(me, runs);
        double s = 0, k = Math.sqrt(scale);
        for (int i = 0; i < opps.size(); i++) {
            PvpSim.Fighter o = opps.get(i).copy();
            o.hit *= k;
            o.maxHp *= k;
            s += weights.get(i) * PvpSim.simulate(me, o, runs, 7919L * i + 1).win;
        }
        return s;
    }

    public String describe() {
        return String.format(Locale.US, "%d opponents (%d by rule, %.0f%% of them with exceptional stats, %d from real profiles; %d stored profiles close)",
                opps.size(), ruleCount, exceptionalShare * 100, realCount, storedClose);
    }

    /** Sets kept: one per variant (0 = the one every decision uses, 1.. = the extra draws of close calls and swaps). */
    private static final java.util.Map<Integer, RefSet> cached = new java.util.concurrent.ConcurrentHashMap<>();
    /** One lock per draw: different draws are made at the same time (Evaluator.prewarm, close calls in parallel). */
    private static final java.util.Map<Integer, Object> locks = new java.util.concurrent.ConcurrentHashMap<>();

    /** The set for decisions made with this build equipped. */
    public static RefSet of(Build b) {
        return of(b, 0);
    }

    /**
     * Another draw of the same set: other rule opponents, other mixes of the profiles, other ladder picks. One set of
     * 48 moves a decision by +-1.5 points from draw to draw (2026-11-28: the maintainer's helmet, weapon, gloves and necklace
     * choices over 10 draws, standard deviation 1.3 - 2.1; up to 4.7 on recorded swaps), so close calls and swaps are
     * averaged over several draws.
     */
    public static RefSet of(Build b, int variant) {
        synchronized (locks.computeIfAbsent(variant, k -> new Object())) {
            return ofLocked(b, variant);
        }
    }

    private static RefSet ofLocked(Build b, int variant) {
        PvpSim.Fighter me = PvpSim.of(b);
        List<PvpSim.Fighter> st = storedNow();
        String key = keyOf(me, st);
        RefSet c = cached.get(variant);
        if (c != null && key.equals(c.madeFor)) return c;
        c = asides.get(variant);   // the swap was made: what its verdict made is there
        if (c == null || !key.equals(c.madeFor)) c = build(b, me, st, variant);
        c.madeFor = key;
        cached.put(variant, c);
        return c;
    }

    /** The draws around the build with a found item on (aside), apart from the equipped build's: its next Pick One needs those again. */
    static final java.util.Map<Integer, RefSet> asides = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The set of(b, variant) gives, for a build that is not worn (yet): kept beside the equipped build's sets, never in
     * their place. When the item goes on, of() takes it over.
     */
    static RefSet aside(Build b, int variant) {
        PvpSim.Fighter me = PvpSim.of(b);
        List<PvpSim.Fighter> st = storedNow();
        String key = keyOf(me, st);
        for (java.util.Map<Integer, RefSet> m : java.util.Arrays.asList(asides, cached)) {
            RefSet c = m.get(variant);
            if (c != null && key.equals(c.madeFor)) return c;
        }
        RefSet c = build(b, me, st, variant);
        c.madeFor = key;
        asides.put(variant, c);
        return c;
    }

    private static List<PvpSim.Fighter> storedNow() {
        try {
            List<PvpSim.Fighter> st = stored.get();
            return st == null ? Collections.emptyList() : st;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static String keyOf(PvpSim.Fighter me, List<PvpSim.Fighter> st) {
        StringBuilder key = new StringBuilder(whole(me)).append('#').append(st.size());
        for (PvpSim.Fighter f : st) key.append('|').append(whole(f).hashCode());
        return key.toString();
    }

    /**
     * PvpSim.sig with the exceptional stats it leaves out: without them an item that differs from the equipped one only
     * in Thorns or a Defence gets the equipped build's set, and both sides of a swap are the same one.
     */
    private static String whole(PvpSim.Fighter f) {
        return String.format(java.util.Locale.US, "%s|%.4f|%.4f|%.4f|%.4f|%.4f|%.4f|%.4f", PvpSim.sig(f), f.thorns, f.meleeDef, f.rangedDef,
                f.critTaken, f.knockback, f.projectileSpeed, f.moveSpeed);
    }

    /** The build and the profiles this set was made for (keyOf); set before the set goes into `cached`. */
    private String madeFor;

    /**
     * The set of(b) gives, for work in the background: taken when it is there, else made without the lock and not
     * kept, so a Pick One verdict never waits for it.
     */
    static RefSet apart(Build b) {
        PvpSim.Fighter me = PvpSim.of(b);
        List<PvpSim.Fighter> st = storedNow();
        RefSet c = cached.get(0);
        return c != null && keyOf(me, st).equals(c.madeFor) ? c : build(b, me, st, 0);
    }

    static double classify(PvpSim.Fighter me, PvpSim.Fighter o, int n) {
        return PvpSim.simulate(me, o, CLASSIFY_RUNS, 104729L * n + 3).win;
    }

    static int band(double w) {
        if (w > 0.95 || w < 0.05) return -1;
        return w > 0.7 ? 0 : w > 0.3 ? 1 : 2;
    }

    static PvpSim.Fighter scaled(PvpSim.Fighter o, double target) {
        PvpSim.Fighter f = o.copy();
        double k = Math.sqrt(target / Math.max(1, o.hit * o.maxHp));
        f.hit *= k;
        f.maxHp *= k;
        return f;
    }

    /** The opponent at every power of the ladder, sorted into the win bands. */
    static void ladder(PvpSim.Fighter me, PvpSim.Fighter o, List<List<PvpSim.Fighter>> bands, int[] n) {
        double base = me.hit * me.maxHp;
        for (double k = LADDER_FROM; k < LADDER_TO; k *= LADDER_STEP) {
            PvpSim.Fighter f = scaled(o, k * base);
            int bd = band(classify(me, f, n[0]++));
            if (bd >= 0) bands.get(bd).add(f);
        }
    }

    /** Up to PER_BAND of each band, weighted BAND_WEIGHT[band] / count; empty bands give their weight to the rest. */
    static void take(RefSet s, List<List<PvpSim.Fighter>> bands, double share, Random rng) {
        double total = 0;
        for (int b = 0; b < 3; b++) if (!bands.get(b).isEmpty()) total += BAND_WEIGHT[b];
        if (total <= 0) return;
        for (int b = 0; b < 3; b++) {
            List<PvpSim.Fighter> l = bands.get(b);
            if (l.isEmpty()) continue;
            Collections.shuffle(l, rng);
            int n = Math.min(PER_BAND, l.size());
            for (int i = 0; i < n; i++) {
                s.opps.add(l.get(i));
                s.weights.add(share * BAND_WEIGHT[b] / total / n);
            }
        }
    }

    static List<List<PvpSim.Fighter>> bands() {
        List<List<PvpSim.Fighter>> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) l.add(new ArrayList<>());
        return l;
    }

    static RefSet build(Build b, PvpSim.Fighter me, List<PvpSim.Fighter> stored) {
        return build(b, me, stored, 0);
    }

    static RefSet build(Build b, PvpSim.Fighter me, List<PvpSim.Fighter> stored, int variant) {
        RefSet s = new RefSet();
        Random rng = new Random(20261124L + 7777L * variant);
        int[] n = {1_000_000 * variant};
        // real profiles that are close fights now; their stats are mixed from the profiles near my strength
        List<PvpSim.Fighter> source = new ArrayList<>();
        for (PvpSim.Fighter o : stored) {
            double w = classify(me, o, n[0]++);
            if (w >= 0.02 && w <= 0.98) source.add(o);
            if (w >= 0.05 && w <= 0.95) s.storedClose++;
        }
        boolean real = s.storedClose >= MIN_REAL;

        List<List<PvpSim.Fighter>> rule = bands();
        List<PvpSim.Fighter> rules = ruleOpponents(b, me, RULE_BUILDS, rng);
        s.exceptionalShare = exceptionals(rules, stored, new Random(20261204L + 7777L * variant));
        for (PvpSim.Fighter o : rules) ladder(me, o, rule, n);
        take(s, rule, real ? 0.5 : 1, rng);
        s.ruleCount = s.opps.size();
        if (real) {
            List<List<PvpSim.Fighter>> mixed = bands();
            for (PvpSim.Fighter o : mixedOpponents(source, REAL_BUILDS, rng)) ladder(me, o, mixed, n);
            int before = s.opps.size();
            take(s, mixed, 0.5, rng);
            s.realCount = s.opps.size() - before;
            if (s.realCount == 0) for (int i = 0; i < s.weights.size(); i++) s.weights.set(i, s.weights.get(i) * 2);
        }
        if (s.opps.isEmpty()) {
            // nothing close at any power (an empty build): my own build at my power, so the result is not empty
            s.opps.add(me.copy());
            s.weights.add(1.0);
        }
        return s;
    }

    /** Opponents built from my gear by the game's rules (see the class comment). */
    static List<PvpSim.Fighter> ruleOpponents(Build b, PvpSim.Fighter me, int count, Random rng) {
        List<PvpSim.Fighter> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            boolean melee = i % 2 == 1;
            Build c = b.copy();
            for (Slot sl : Slot.values()) {
                Item mine = b.items.get(sl);
                if (mine != null) c.items.put(sl, reroll(mine, sl, melee, rng));
            }
            PvpSim.Fighter f = PvpSim.of(c);
            f.name = "rule" + i;
            f.ranged = !melee;
            List<Pets.Equipped> pets = new ArrayList<>();
            for (Pets.Equipped e : f.pets) {
                List<Pets.Def> same = new ArrayList<>();
                for (Pets.Def d : Pets.DEFS) if (d.rarity == e.def.rarity && !has(pets, d)) same.add(d);
                Pets.Def d = same.isEmpty() ? e.def : same.get(rng.nextInt(same.size()));
                pets.add(new Pets.Equipped(d, e.level, (e.dmgMult - 1) * 100, (1 - e.cdMult) * 100));
            }
            f.pets = pets;
            out.add(f);
        }
        return out;
    }

    static boolean has(List<Pets.Equipped> l, Pets.Def d) {
        for (Pets.Equipped e : l) if (e.def == d) return true;
        return false;
    }

    /** Exceptional stats of a fighter, in percent, as PvpSim.Fighter holds them. */
    static final String[] EXC = {"triple", "mega", "thorns", "critTaken", "meleeDef", "rangedDef", "knockback"};

    static double exc(PvpSim.Fighter f, int i) {
        switch (i) {
            case 0: return f.triple;
            case 1: return f.mega;
            case 2: return f.thorns;
            case 3: return Math.abs(f.critTaken);
            case 4: return f.meleeDef;
            case 5: return f.rangedDef;
            default: return f.knockback;
        }
    }

    static void exc(PvpSim.Fighter f, int i, double v) {
        switch (i) {
            case 0: f.triple = v; break;
            case 1: f.mega = v; break;
            case 2: f.thorns = v; break;
            case 3: f.critTaken = v; break;
            case 4: f.meleeDef = v; break;
            case 5: f.rangedDef = v; break;
            default: f.knockback = v;
        }
    }

    /**
     * Exceptional sub stats for the rule opponents (2026-12-04: they had none, while 18 of the maintainer's 59 profiles carry one:
     * Triple 8, Mega 7, Knockback 7, Thorns 6, Ranged Def 6, Crit Damage Taken 5, Melee Def 3). Each takes the
     * exceptional stats of one stored profile at random, all of them together (so a third get some, as on the maintainer's profiles,
     * and the ones that come together stay together). Fewer than MIN_REAL profiles: none, as before.
     * Returns the share of rule opponents that got at least one.
     */
    static double exceptionals(List<PvpSim.Fighter> rules, List<PvpSim.Fighter> stored, Random rng) {
        if (stored.size() < MIN_REAL || rules.isEmpty()) return 0;
        int got = 0;
        for (PvpSim.Fighter f : rules) {
            boolean any = false;
            PvpSim.Fighter src = stored.get(rng.nextInt(stored.size()));
            for (int i = 0; i < EXC.length; i++) {
                double v = exc(src, i);
                if (v > 0) {
                    exc(f, i, v);
                    any = true;
                }
            }
            if (any) got++;
        }
        return got / (double) rules.size();
    }

    /** My item with its sub stats rolled again: same rarity, level and main stat. */
    static Item reroll(Item mine, Slot sl, boolean melee, Random rng) {
        Item x = new Item();
        x.name = mine.name;
        x.rarity = mine.rarity;
        x.level = mine.level;
        x.flatDamage = mine.flatDamage;
        x.flatHealth = mine.flatHealth;
        if (sl == Slot.WEAPON) x.weaponType = melee ? "melee" : "ranged";
        int subs = mine.pct.size();
        if (sl == Slot.CLOAK) {
            // the cloak's main stat is Damage and Health at the same percent; Epic and up have two sub stats
            double m = CapeAdvice.main(mine);
            if (m > 0) {
                x.add(Item.DAMAGE, m);
                x.add(Item.HEALTH, m);
            }
            int t = ItemMath.tier(mine.rarity);
            subs = t >= 3 ? 2 : t >= 0 ? 1 : Math.max(0, mine.pct.size() - 2);
        }
        List<Integer> types = new ArrayList<>();
        for (int i = 0; i < DropModel.SUB_KEYS.length; i++) if (sl != Slot.WEAPON || (i != 9 && i != 10)) types.add(i);
        for (; subs > 0 && !types.isEmpty(); subs--) {
            int t = types.remove(rng.nextInt(types.size()));
            double v = DropModel.subValue(DropModel.SUB_MAX[t], rng);
            x.add(DropModel.SUB_KEYS[t], t == 11 ? -v : v);
        }
        return x;
    }

    /** Stored profiles with their stats mixed: each stat (and the pets) from a profile picked at random. */
    static List<PvpSim.Fighter> mixedOpponents(List<PvpSim.Fighter> src, int count, Random rng) {
        List<PvpSim.Fighter> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            PvpSim.Fighter f = src.get(rng.nextInt(src.size())).copy();
            f.name = "mixed" + i;
            f.attackSpeed = src.get(rng.nextInt(src.size())).attackSpeed;
            f.doubleHit = src.get(rng.nextInt(src.size())).doubleHit;
            PvpSim.Fighter c = src.get(rng.nextInt(src.size()));
            f.crit = c.crit;
            f.critDamage = c.critDamage;
            f.lifesteal = src.get(rng.nextInt(src.size())).lifesteal;
            f.block = src.get(rng.nextInt(src.size())).block;
            f.pets = new ArrayList<>(src.get(rng.nextInt(src.size())).pets);
            boolean ranged = i % 2 == 0;
            if (ranged != f.ranged) f.projectileSpeed = 8;
            f.ranged = ranged;
            out.add(f);
        }
        return out;
    }
}
