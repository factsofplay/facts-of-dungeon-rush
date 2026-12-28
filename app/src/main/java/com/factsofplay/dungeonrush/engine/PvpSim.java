package com.factsofplay.dungeonrush.engine;

import java.util.Random;

/**
 * PvP duel simulator, following the game's rules (2026-11-12):
 *
 *  - Attack cycle: interval T = 1 / (1 * (1 + AttackSpeed%)); every weapon has
 *    base attack speed 1.0. Hits per attack: Triple if Random(0,100) <= Triple%, else Double if <= DoubleHit%,
 *    else 1 (Triple is rolled first). One hit fires at T/2; n hits fire at T*k/(2n), k = 1..n. Next attack at T.
 *  - Ranged weapons shoot a projectile (range 3.5, projectile speed: 20 Common, 10 Uncommon/Rare,
 *    15 Epic/Legendary, 8 from Mythic on, 7 for every staff; see projectileSpeed),
 *    melee hits land at once (range 1.5). Both walk at 2/s; a melee fighter against a ranged one has to walk
 *    the last 3.5 - 1.5 = 2 units under fire.
 *  - A hit: blocked with Random(0,100) <= Block% of the target (no damage at all); otherwise
 *    MegaCrit (x2 x crit multiplier) or Crit (x crit multiplier), crit multiplier = 1 + (1.05 + CritDamage% - 1)
 *    * (1 - CritDamageTaken%); then / (1 + Defence% vs melee or ranged); then Lifesteal heals damage * LS%
 *    (not above max), the target's Thorns reflect damage * Thorns%.
 *  - Health regen: MaxHP * Regen% * 0.5 per second.
 *  - Knockback: a hit that is not blocked pushes
 *    the target at 1.5/s for 0.15 s (linear drag 2, walking is a force controller with gain 10, walk speed ~2.1/s).
 *    Walking target: it loses ~0.78 units = KB_WALK s. Target in its attack (no walking force): it coasts
 *    1.5 / drag = 0.75 units away; its swing still lands, but after it the gap has to be closed again:
 *    if it is out of the target's own range it loses KB_ENGAGED s; if it is out of the pusher's range too,
 *    the pusher loses the same. At most one such delay per attack cycle.
 *  - Walking in (the game's rules + the PvP video of 2026-11-21 against opponent A): t = 0 is when both fighters start walking (the
 *    pets count from here too, Pets.PET_START). They walk toward each other; an attack starts when the distance of the
 *    two fighters' positions is at most the weapon's attack distance (1.5 melee,
 *    3.5 ranged), so the ranged one stops first and the melee one walks the rest.
 *    Walking (fighter mass 1, linear drag 2): force =
 *    10 x (MoveSpeed x direction - velocity) + direction x a random 1 .. 10, so the speed settles at
 *    (10 x MoveSpeed + 5.5) / 12. MoveSpeed = base move speed 2.0 x the Movement Speed mastery
 *    (1.00 + 0.05 a level; an opponent's comes with his PvP snapshot,
 *    and is not on his profile) x (1 + Movement Speed%). Video: me 2.38 units/s (mastery x1.20: 2.46),
 *    opponent A 2.27 (x1.09). OPP_MASTERY: an opponent's mastery is not on his profile; since 2026-11-26 the max (x2.0)
 *    is assumed, the worst case (an opponent: 48% at x1.1, two losses; 23% at x2.0), (the note with the slower ones was dropped in v153: the owner asked for the max, no note).
 *    The moment the target is in reach the mover stops dead: the reach is checked every frame
 *    and on success the velocity is set to zero, so walking speed does not carry anyone closer.
 *    Start: 2 grid rows in from either end, SPAWN_GAP = 7 cells apart; the video
 *    agrees (I stopped 0.78 s after the walk start: 3.5 + 0.78 x 4.65 = 7.1).
 *    A javelin hits when it touches the target's collider (fighter radius 0.43, projectile 0.25:
 *    CONTACT 0.68 short of the centre), the target walking into it.
 *    Not explained by the rules yet: opponent A's scythe landed 0.13 s earlier than a 2.0 walk at 2.27/s and a quarter
 *    cycle give (1.67 s, the model without it 1.80 s), as if he had MELEE_SHORTFALL = 0.3 less to walk. Kept as a
 *    measured correction; with it the model gives my first javelin at 1.06 s (video 1.05 s) and his scythe at 1.67 s
 *    (video 1.67 s), 4 javelins of the 6 needed before it (video 4).
 *    (Before v120: the fight started at range with a 1.0 s walk at 2/s, which gave me all 6.)
 *  - Slowing pets (Snow Fang, Frost Claw, Glacier Fist; Pets.Def.slows): a hit halves the target's attack speed and
 *    walking speed for 2 s (slow factor 0.5): an attack started inside it takes twice as long, a
 *    walk still under way takes up to 1 s longer.
 *  - Pets: the equipped pets' abilities of a fighter (Fighter.pets, see Pets for the rules): damage straight to
 *    health (no block / defence / crit), heals, Celestial Mind's immortality, Vital Root's block. My own pets: the
 *    ones whose popup showed "Unequip" (Build.equippedPets).
 */
public final class PvpSim {
    private PvpSim() {}

    public static final double MAX_TIME = 60;
    /** Knockback delays (see above): a walking target, and a target pushed 0.75 out of range after its swing. */
    public static final double KB_WALK = 0.37, KB_ENGAGED = 0.3, KB_PUSH = 0.75;
    /** Walking in (see the class comment): start distance, the measured melee correction, an opponent's mastery. */
    static final double SPAWN_GAP = 7.0, MELEE_SHORTFALL = 0.3;
    public static final double OPP_MASTERY = 2.0;
    /** Where a projectile hits: fighter collider radius 0.43 + projectile collider radius 0.25. */
    static final double CONTACT = 0.68;
    static final double RANGE_RANGED = 3.5, RANGE_MELEE = 1.5;

    /** Walking speed in units/s for a Movement Speed mastery multiplier and Movement Speed (0.05 = 5%). */
    public static double walkSpeed(double mastery, double movePct) {
        return (10 * 2.0 * mastery * (1 + movePct) + 5.5) / 12;
    }
    /** Glacier Fist: the slow's length and how much slower attacks / walking get inside it. */
    static final double SLOW_TIME = 2.0, SLOW_FACTOR = 2.0;

    public static final class Fighter {
        public String name = "";
        public double hit, maxHp;
        /** Percent values as the game shows them (12.5 = 12.5%). */
        public double attackSpeed, crit, critDamage, mega, doubleHit, triple, block, lifesteal, regen, thorns,
                meleeDef, rangedDef, critTaken, knockback;
        public boolean ranged = true;
        public double projectileSpeed = 8;
        /** Walking speed, units/s (walkSpeed). */
        public double moveSpeed = walkSpeed(OPP_MASTERY, 0);
        /** Equipped pets whose abilities fight along (see Pets); empty = none known. */
        public java.util.List<Pets.Equipped> pets = new java.util.ArrayList<>();

        double interval() { return 1.0 / (1 + attackSpeed / 100); }

        public Fighter copy() {
            Fighter f = new Fighter();
            f.name = name; f.hit = hit; f.maxHp = maxHp; f.attackSpeed = attackSpeed; f.crit = crit; f.critDamage = critDamage;
            f.mega = mega; f.doubleHit = doubleHit; f.triple = triple; f.block = block; f.lifesteal = lifesteal; f.regen = regen;
            f.thorns = thorns; f.meleeDef = meleeDef; f.rangedDef = rangedDef; f.critTaken = critTaken; f.knockback = knockback;
            f.ranged = ranged; f.projectileSpeed = projectileSpeed; f.moveSpeed = moveSpeed;
            f.pets = new java.util.ArrayList<>(pets);
            return f;
        }

        double critMult(Fighter target) {
            double cd = 1 + Build.BASE_CRIT_MULT + critDamage / 100;
            return (cd - 1) * (1 - Math.min(Math.abs(target.critTaken), 100) / 100) + 1;
        }

        public String summary() {
            return String.format(java.util.Locale.US, "hit %s · health %s · AS %.0f%% · DH %.0f%% · crit %.1f%% x%.2f · LS %.1f%% · block %.1f%%%s",
                    k(hit), k(maxHp), attackSpeed, doubleHit, crit, 1 + Build.BASE_CRIT_MULT + critDamage / 100, lifesteal, block,
                    ranged ? " · ranged" : " · melee");
        }
    }

    public static final class Result {
        public double win;          // 0..1 (a fight that hits MAX_TIME counts as half)
        public double avgTime;
        /** Plain hits needed (no crit, no block) for me and for the opponent. */
        public int myHits, theirHits;
        /** Hits the opponent actually lands on me per fight, on average (a melee one walking in may land none). */
        public double theirLanded;
        public int runs;
        /**
         * simulateUncertain: the lowest and highest win chance within 1.5 sigma of the hit / HP split (equal to win
         * for a plain simulation).
         */
        public double lo, hi;
        /**
         * simulateUncertain with past results: the chance with the splits weighted by them (-1 when not used), how
         * many were used, and whether they disagreed with every split. win stays the estimate without them.
         */
        public double winWithResults = -1;
        public int resultsUsed;
        public boolean resultsContradict;
    }

    /**
     * What one thread's fights reuse, so a fight allocates nothing (before 1.1.16: a PriorityQueue, an object per
     * event and a dozen small arrays per fight): the random numbers (reseeded with setSeed, the same stream as a new
     * Random of that seed), a binary heap of events ordered by (t, seq) as the PriorityQueue was, and the per-fight
     * arrays. The order (t, seq) is total, so any correct heap polls the same sequence.
     */
    static final class Scratch {
        final Random rnd = new Random(0);
        // events by slot; heap holds slot numbers, free the slots given back
        double[] evT = new double[64], evAmount = new double[64];
        int[] evKind = new int[64], evWho = new int[64], evPet = new int[64];
        long[] evSeq = new long[64];
        int[] heap = new int[64], free = new int[64];
        int size, freeN, slots;
        // the event just polled
        double t, amount;
        int kind, who, pet;
        long seq;
        // per fight, index 0 me, 1 the opponent
        final double[] hp = new double[2], lastRegen = new double[2], start = new double[2], slowUntil = new double[2],
                nextAt = new double[2], immortalUntil = new double[2], blockUntil = new double[2], blockBonus = new double[2],
                cloneHp = new double[2], cloneUntil = new double[2];
        final int[] landed = new int[2];
        final long[] nextSeq = new long[2];
        final boolean[] delayed = new boolean[2];
        // the fight's outcome: 1 win / 0 loss / 0.5 timeout, duration, hits the opponent landed
        double outWin, outTime, outLanded;

        void clear() {
            size = 0;
            freeN = 0;
            slots = 0;
        }

        boolean less(int x, int y) {
            int c = Double.compare(evT[x], evT[y]);
            return c != 0 ? c < 0 : evSeq[x] < evSeq[y];
        }

        void add(double t, int kind, int who, long seq, int pet, double amount) {
            int s;
            if (freeN > 0) s = free[--freeN];
            else {
                if (slots == evT.length) grow();
                s = slots++;
            }
            evT[s] = t; evKind[s] = kind; evWho[s] = who; evSeq[s] = seq; evPet[s] = pet; evAmount[s] = amount;
            int i = size++;
            while (i > 0) {
                int p = (i - 1) >>> 1;
                if (!less(s, heap[p])) break;
                heap[i] = heap[p];
                i = p;
            }
            heap[i] = s;
        }

        /** Takes the first event into t, kind, who, seq, pet, amount; its slot is free again. */
        void poll() {
            int s = heap[0];
            t = evT[s]; kind = evKind[s]; who = evWho[s]; seq = evSeq[s]; pet = evPet[s]; amount = evAmount[s];
            free[freeN++] = s;
            int last = heap[--size];
            int i = 0, half = size >>> 1;
            while (i < half) {
                int c = 2 * i + 1, r = c + 1;
                if (r < size && less(heap[r], heap[c])) c = r;
                if (!less(heap[c], last)) break;
                heap[i] = heap[c];
                i = c;
            }
            if (size > 0) heap[i] = last;
        }

        private void grow() {
            int n = evT.length * 2;
            evT = java.util.Arrays.copyOf(evT, n);
            evAmount = java.util.Arrays.copyOf(evAmount, n);
            evKind = java.util.Arrays.copyOf(evKind, n);
            evWho = java.util.Arrays.copyOf(evWho, n);
            evPet = java.util.Arrays.copyOf(evPet, n);
            evSeq = java.util.Arrays.copyOf(evSeq, n);
            heap = java.util.Arrays.copyOf(heap, n);
            free = java.util.Arrays.copyOf(free, n);
        }

        void end(double win, double time) {
            outWin = win;
            outTime = time;
            outLanded = landed[1];
        }
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    static boolean roll(Random r, double pct) {
        return pct > 0 && r.nextFloat() * 100 <= pct;
    }

    public static Result simulate(Fighter me, Fighter op, int runs, long seed) {
        Scratch s = SCRATCH.get();
        Random rnd = s.rnd;
        rnd.setSeed(seed);
        Result res = new Result();
        res.runs = runs;
        res.myHits = (int) Math.ceil(op.maxHp / Math.max(1, me.hit / (1 + (me.ranged ? op.rangedDef : op.meleeDef) / 100)));
        res.theirHits = (int) Math.ceil(me.maxHp / Math.max(1, op.hit / (1 + (op.ranged ? me.rangedDef : me.meleeDef) / 100)));
        double wins = 0, time = 0, landed = 0;
        for (int i = 0; i < runs; i++) {
            fight(me, op, rnd, s);
            wins += s.outWin;
            time += s.outTime;
            landed += s.outLanded;
        }
        res.win = wins / runs;
        res.avgTime = time / runs;
        res.theirLanded = landed / runs;
        return res;
    }

    /**
     * The opponent's power (= hit x HP) is shown exactly, but how it splits into hit and HP is an estimate (his
     * companions add to both, the profile does not say how much). A fight can turn on that split: an opponent (2026-11-14)
     * hit for 203K against my 219K HP; 8% harder and he needs one hit instead of two (77% -> 0%). So the fight is
     * simulated over hit x e^z, HP x e^-z with z ~ N(0, sigma) (9 points, -2..2 sigma) and the chances averaged.
     */
    public static Result simulateUncertain(Fighter me, Fighter op, double sigma, int runs, long seed) {
        return simulateUncertain(me, op, sigma, runs, seed, 0, 0);
    }

    /**
     * As above, plus the chance with the split weighted by my past results against him (2026-11-22, an opponent:
     * 75%, between 3% if his hit is 10% over the estimate and one swing kills me, and 99% if it is not; 4 fights, 4
     * wins). Nothing watches the fight: only won / lost is known. Each split's chance already holds the luck of a
     * fight (double hits, blocks, crits); the results only move weight between the splits, his unknown real hit and
     * HP (Bayes, each result's chance clipped to 2..98% for a misread or misattributed one). With a few fights that is
     * a weak hint and leans on the assumed spread of the split, so it goes to winWithResults and win stays the
     * estimate. When no split explains the results (the best gives them under 5%), they are not used and
     * resultsContradict is set: a result logged for the wrong opponent, or a model error.
     */
    /** The least spread of his hit / HP split the results are weighed over (see simulateUncertain). */
    static final double RESULT_SIGMA = 0.08;

    public static Result simulateUncertain(Fighter me, Fighter op, double sigma, int runs, long seed, int wins, int losses) {
        Result center = simulate(me, op, sigma <= 0.001 ? runs : Math.max(100, runs / 4), seed);
        center.lo = center.hi = center.win;
        if (sigma <= 0.001) return center;
        Result[] rs = new Result[9];
        double[] prior = new double[9], post = new double[9];
        double bestLik = 0;
        for (int i = -4; i <= 4; i++) {
            double k = i / 2.0, w = Math.exp(-k * k / 2);
            Result r;
            if (i == 0) r = center;
            else {
                Fighter o = op.copy();
                o.hit = op.hit * Math.exp(k * sigma);
                o.maxHp = op.maxHp * Math.exp(-k * sigma);
                r = simulate(me, o, Math.max(60, (int) (runs / 4 * w)), seed + i);
            }
            rs[i + 4] = r;
            prior[i + 4] = w;
        }
        // the results weigh splits at least RESULT_SIGMA wide: with every item read the estimate's own spread is 3%,
        // and a fight on the edge of one hit more or less sits outside it (2026-11-29, opponent B: %39, 7% more hit and he
        // needs 2 hits instead of 3 -> %13; he lost 3 of 3 and the results could not move the %39)
        double sr = Math.max(sigma, RESULT_SIGMA);
        Result[] rr = rs;
        if (wins + losses > 0 && sr > sigma) {
            rr = new Result[9];
            for (int i = -4; i <= 4; i++) {
                double k = i / 2.0, w = Math.exp(-k * k / 2);
                Fighter o = op.copy();
                o.hit = op.hit * Math.exp(k * sr);
                o.maxHp = op.maxHp * Math.exp(-k * sr);
                rr[i + 4] = i == 0 ? center : simulate(me, o, Math.max(60, (int) (runs / 4 * w)), seed + 100 + i);
            }
        }
        for (int j = 0; j < 9; j++) {
            double p = Math.min(0.98, Math.max(0.02, rr[j].win));
            double lik = Math.pow(p, wins) * Math.pow(1 - p, losses);
            post[j] = prior[j] * lik;
            bestLik = Math.max(bestLik, lik);
        }
        boolean use = wins + losses > 0 && bestLik >= 0.05;
        double withResults = -1;
        if (use) {
            double ps = 0, pw = 0;
            for (int j = 0; j < 9; j++) { ps += post[j]; pw += post[j] * rr[j].win; }
            withResults = pw / ps;
        }
        double[] wt = prior;
        double wsum = 0, win = 0, time = 0, landed = 0, wmax = 0;
        for (int j = 0; j < 9; j++) {
            wsum += wt[j];
            win += wt[j] * rs[j].win;
            time += wt[j] * rs[j].avgTime;
            landed += wt[j] * rs[j].theirLanded;
            wmax = Math.max(wmax, wt[j]);
        }
        // the range: the splits within 1.5 sigma that still carry weight (a tenth of the heaviest)
        double lo = 1, hi = 0;
        for (int j = 0; j < 9; j++) {
            if (Math.abs((j - 4) / 2.0) > 1.5 || wt[j] < 0.1 * wmax) continue;
            lo = Math.min(lo, rs[j].win);
            hi = Math.max(hi, rs[j].win);
        }
        if (lo > hi) { lo = hi = center.win; }
        Result res = new Result();
        res.runs = runs;
        res.myHits = center.myHits;
        res.theirHits = center.theirHits;
        res.win = win / wsum;
        res.avgTime = time / wsum;
        res.theirLanded = landed / wsum;
        res.lo = lo;
        res.hi = hi;
        res.winWithResults = withResults;
        res.resultsUsed = use ? wins + losses : 0;
        res.resultsContradict = wins + losses > 0 && !use;
        return res;
    }

    /**
     * When the result hangs on the estimate (the chance changes a lot within the estimate's spread): how much harder
     * he would have to hit to need one hit less, or else the range. null when the result is steady.
     */
    public static String edgeNote(PvpSim.Fighter me, PvpSim.Fighter op, PvpSim.Result r) {
        // a narrow range still hides a cliff within the model's own error: 10% more hit and one hit less kills me
        // (2026-11-29, opponent B: every item read, range %36-%45, 7% more hit -> %13; 3 losses of 3)
        boolean narrow = r.hi - r.lo < 0.25;
        if (narrow) {
            // simulated, not from the hit count alone: block, heals and his pets move the edge (opponent B: by the count 3%
            // more hit kills in 2, simulated %40 at 5% and %13 at 10%)
            Fighter hard = op.copy();
            hard.hit = op.hit * (1 + CLIFF);
            double w = simulate(me, hard, 800, 7).win;
            if (r.win - w >= 0.15)
                return String.format(java.util.Locale.US, "on the edge: if his hit is %.0f%% stronger than estimated your chance is %.0f%% (the estimate itself can be off that much)",
                        CLIFF * 100, w * 100);
            Fighter soft = op.copy();
            soft.hit = op.hit * (1 - CLIFF);
            w = simulate(me, soft, 800, 7).win;
            if (w - r.win >= 0.15)
                return String.format(java.util.Locale.US, "on the edge: if his hit is %.0f%% weaker than estimated your chance is %.0f%% (the estimate itself can be off that much)",
                        CLIFF * 100, w * 100);
            return null;
        }
        int n = r.theirHits;
        double eff = op.hit / (1 + (op.ranged ? me.rangedDef : me.meleeDef) / 100);
        if (n >= 1 && eff > 0) {
            // the nearer of the two edges: one hit less if he hits harder, one hit more if he hits softer
            double more = n >= 2 ? me.maxHp / (n - 1) / eff - 1 : Double.MAX_VALUE;
            double less = 1 - me.maxHp / n / eff;
            // one hit or two hardly matters when nearly every swing of his lands two (opponent A 2026-11-21: DH 91%, the note
            // said "1 hit 1.46M vs your 1.42M HP", but the fight turned on his walk, not on that)
            boolean twoPerSwing = op.doubleHit >= 50 || op.triple >= 50;
            if (n == 1 && twoPerSwing) less = Double.MAX_VALUE;
            if (less > 0 && less < 0.3 && less <= more)
                return String.format(java.util.Locale.US, "on the edge: %s from him make %s, your health %s; if his hit is %.0f%% weaker he needs %s (chance %.0f%%-%.0f%%)",
                        hits(n), k(n * eff), k(me.maxHp), Math.max(1, Math.ceil(less * 100)), hits(n + 1), r.lo * 100, r.hi * 100);
            if (more > 0 && more < 0.3)
                return String.format(java.util.Locale.US, "on the edge: if his hit is %.0f%% stronger he takes you down in %s (chance %.0f%%-%.0f%%)",
                        Math.max(1, Math.ceil(more * 100)), hits(n - 1), r.lo * 100, r.hi * 100);
        }
        return String.format(java.util.Locale.US, "the result depends a lot on the estimate: chance %.0f%%-%.0f%%", r.lo * 100, r.hi * 100);
    }

    /**
     * The chance to show: the bad case, not the middle of the estimate (2026-11-29, the user after 3 losses of 3 to
     * opponent B at "%39": no "kıl payı" warnings, say the bad case directly). The low end of the plausible split (lo),
     * and where the range is narrow, his hit 10% over the estimate (the model's own error: opponent B %39 -> %12). My
     * past results against him do not move it (the user, same day: a chance that drops with each loss is absurd, a
     * fight does not get harder because the last one was lost); they are in the log and on the badge.
     */
    static String hits(int n) { return n == 1 ? "1 hit" : n + " hits"; }

    public static double cautious(Fighter me, Fighter op, Result r) {
        double bad = r.lo;
        if (r.hi - r.lo < 0.25) {
            Fighter hard = op.copy();
            hard.hit = op.hit * (1 + CLIFF);
            double w = simulate(me, hard, 800, 7).win;
            if (r.win - w >= 0.15) bad = Math.min(bad, w);
        }
        return bad;
    }

    /** How near the next hit count may be and still be called an edge with a narrow range (the model's error). */
    static final double CLIFF = 0.10;

    private static final java.util.regex.Pattern PLAIN_RANGED = java.util.regex.Pattern.compile(".*\\b(javelin|bow|viking spear|longbow)\\b.*");
    private static final java.util.regex.Pattern MAGIC_RANGED =
            java.util.regex.Pattern.compile(".*(arcane|sacred|druidic|ice|frost|undying|void|eternal|mystic|celestial).*");

    /** Projectile speed of a ranged weapon by its name; 8 when not known. */
    public static double projectileSpeed(String weapon) {
        if (weapon == null) return 8;
        Double known = SPEEDS.get(weapon);
        if (known != null) return known;
        double v = speedByName(weapon);
        if (SPEEDS.size() >= 100) SPEEDS.clear();   // misread names: never more than a few in one run
        SPEEDS.put(weapon, v);
        return v;
    }

    /** By the name as given: every build weighed asks twice, and the name search took longer than the rest of its stats. */
    private static final java.util.Map<String, Double> SPEEDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static double speedByName(String weapon) {
        // the game's name for an OCR'd one ("lee Javelin [Range]" is the Ice Javelin, not a plain Javelin)
        ItemNames.Entry known = ItemNames.find(weapon);
        String n = (known != null ? known.name : weapon).toLowerCase(java.util.Locale.US);
        if (n.contains("staff")) return 7;
        if (n.contains("sling") || n.contains("throwing stick") || n.contains("primitive bow")) return 20;
        if (n.contains("squire javelin") || n.contains("soldier bow") || n.contains("squire crossbow")
                || n.contains("knight javelin") || n.contains("knight crossbow")) return 15;
        if (PLAIN_RANGED.matcher(n).matches() && !MAGIC_RANGED.matcher(n).matches())
            return 10;   // Javelin, Bow, Viking Spear, Viking Bow, Longbow
        return 8;
    }

    /** When each side's first attack starts (see the class comment): {me, opponent}. */
    static double[] startTimes(Fighter me, Fighter op) {
        double[] out = new double[2];
        startTimes(me, op, out);
        return out;
    }

    /** The same into out[0] (me) and out[1] (the opponent). */
    static void startTimes(Fighter me, Fighter op, double[] out) {
        double v0 = Math.max(0.1, me.moveSpeed), v1 = Math.max(0.1, op.moveSpeed);
        double r0 = me.ranged ? RANGE_RANGED : RANGE_MELEE, r1 = op.ranged ? RANGE_RANGED : RANGE_MELEE;
        double far = Math.max(r0, r1), near = Math.min(r0, r1);
        double first = (SPAWN_GAP - far) / (v0 + v1);
        if (r0 == r1) {
            out[0] = first;
            out[1] = first;
            return;
        }
        // the one with the longer reach stops dead; the other walks the rest
        boolean meStops = r0 > r1;
        double walker = meStops ? v1 : v0;
        double second = first + Math.max(0, far - near - MELEE_SHORTFALL) / walker;
        out[0] = meStops ? first : second;
        out[1] = meStops ? second : first;
    }

    /** One fight with the thread's scratch: s.outWin 1 win / 0 loss / 0.5 timeout, s.outTime, s.outLanded. */
    static void fight(Fighter me, Fighter op, Random rnd, Scratch s) {
        double[] hp = s.hp, lastRegen = s.lastRegen, start = s.start, slowUntil = s.slowUntil, nextAt = s.nextAt,
                immortalUntil = s.immortalUntil, blockUntil = s.blockUntil, blockBonus = s.blockBonus,
                cloneHp = s.cloneHp, cloneUntil = s.cloneUntil;
        int[] landed = s.landed;
        long[] nextSeq = s.nextSeq;               // the attack-start event that is current (older ones were moved by knockback)
        boolean[] delayed = s.delayed;            // a knockback delay already applied in this attack cycle
        hp[0] = me.maxHp;
        hp[1] = op.maxHp;
        lastRegen[0] = lastRegen[1] = 0;
        landed[0] = landed[1] = 0;
        // walking: the melee side (against ranged) starts attacking after closing 2 units at 2/s
        startTimes(me, op, start);
        slowUntil[0] = slowUntil[1] = -1;
        delayed[0] = delayed[1] = false;
        s.clear();
        long seq = 0;
        // simultaneous starts: random order (the game updates them in some fixed order we do not know)
        int first = rnd.nextBoolean() ? 0 : 1;
        nextSeq[first] = seq;
        s.add(start[first], 0, first, seq++, 0, 0);
        nextSeq[1 - first] = seq;
        s.add(start[1 - first], 0, 1 - first, seq++, 0, 0);
        nextAt[0] = start[0];
        nextAt[1] = start[1];
        immortalUntil[0] = immortalUntil[1] = -1;
        blockUntil[0] = blockUntil[1] = -1;
        blockBonus[0] = blockBonus[1] = 0;
        cloneHp[0] = cloneHp[1] = 0;      // Halo Hare's clone of each side
        cloneUntil[0] = cloneUntil[1] = -1;
        // pets: the first ability when their starting cooldown is over (Pets.PET_START + initial delay)
        for (int w = 0; w < 2; w++) {
            Fighter fw = w == 0 ? me : op;
            for (int i = 0; i < fw.pets.size(); i++) {
                Pets.Equipped pe = fw.pets.get(i);
                if (pe.def.rough >= 2) continue;
                s.add(Pets.PET_START + pe.def.initialDelay, 3, w, seq++, i, 0);
            }
        }
        while (s.size > 0) {
            s.poll();
            double et = s.t;
            if (et > MAX_TIME) { s.end(0.5, MAX_TIME); return; }
            for (int k = 0; k < 2; k++) {       // regen up to now
                Fighter fk = k == 0 ? me : op;
                if (hp[k] > 0) hp[k] = Math.min(fk.maxHp, hp[k] + fk.maxHp * fk.regen / 100 * 0.5 * (et - lastRegen[k]));
                lastRegen[k] = et;
            }
            int a = s.who, d = 1 - a, kind = s.kind, ePet = s.pet;
            double eAmount = s.amount;
            Fighter A = a == 0 ? me : op, D = d == 0 ? me : op;
            if (kind == 3) {
                if (hp[a] <= 0 || hp[d] <= 0) continue;
                Pets.Equipped pe = A.pets.get(ePet);
                Pets.Def pd = pe.def;
                for (int k = 0; k < pd.hits; k++)
                    s.add(et + pd.delay + k * pd.interval, 4, a, seq++, ePet, pd.damage(pe.level) * pe.dmgMult);
                for (int k = 0; k < pd.healTicks; k++)   // heals get Companion Damage too
                    s.add(et + pd.delay + k * pd.healInterval, 5, a, seq++, 0, pd.heal(pe.level) * pe.dmgMult);
                if (pd.immortalBase > 0) immortalUntil[a] = Math.max(immortalUntil[a], et + pd.immortalBase + pd.immortalScale * pe.level);
                if (pd.blockBonus > 0) { blockBonus[a] = pd.blockBonus; blockUntil[a] = et + pd.blockDuration; }
                if (pd.cloneLife > 0) {
                    // Halo Hare: a copy of the owner joins after its walk and fights until its lifetime is over
                    double gone = et + pd.cloneWalk + pd.cloneLife;
                    s.add(et + pd.cloneWalk, 6, a, seq++, 0, gone);
                    cloneHp[a] = A.maxHp * pd.cloneHpPct(pe.level) / 100;
                    cloneUntil[a] = gone;
                }
                s.add(et + pd.effect + pd.cooldown * pe.cdMult, 3, a, seq++, ePet, 0);
                continue;
            }
            if (kind == 6) {
                if (hp[a] <= 0 || hp[d] <= 0 || et >= eAmount || cloneHp[a] <= 0) continue;
                double T = A.interval();
                int n = roll(rnd, A.triple) ? 3 : roll(rnd, A.doubleHit) ? 2 : 1;
                double fly = A.ranged ? 3.5 / Math.max(1, A.projectileSpeed) : 0;
                for (int k = 1; k <= n; k++) s.add(et + (n == 1 ? T / 2 : T * k / (2.0 * n)) + fly, 7, a, seq++, 0, 0);
                s.add(et + T, 6, a, seq++, 0, eAmount);
                continue;
            }
            if (kind == 7) {
                if (hp[a] <= 0 || hp[d] <= 0 || cloneHp[a] <= 0) continue;
                if (roll(rnd, D.block + (et < blockUntil[d] ? blockBonus[d] : 0))) continue;
                double dmg = A.hit;
                if (roll(rnd, A.mega)) dmg *= 2 * A.critMult(D);
                else if (roll(rnd, A.crit)) dmg *= A.critMult(D);
                dmg /= 1 + (A.ranged ? D.rangedDef : D.meleeDef) / 100;
                hp[d] -= dmg;
                if (hp[d] <= 0 && et < immortalUntil[d]) hp[d] = 1;
                if (hp[d] <= 0) { s.end(d == 1 ? 1 : 0, et); return; }
                continue;
            }
            if (kind == 5) {
                if (hp[a] > 0) hp[a] = Math.min(A.maxHp, hp[a] + eAmount);
                continue;
            }
            if (kind == 4) {
                if (hp[a] <= 0 || hp[d] <= 0) continue;
                if (et < cloneUntil[d] && cloneHp[d] > 0) {
                    // his clone is the enemy nearest to my pet's owner: single target abilities hit only the clone
                    cloneHp[d] -= eAmount;
                    if (!A.pets.get(ePet).def.hitsBoth()) continue;
                }
                hp[d] -= eAmount;   // pet damage: no block, defence or crit (Pets)
                if (A.pets.get(ePet).def.slows()) {
                    if (et < start[d] && et >= slowUntil[d]) {
                        // still walking in: the rest of the walk goes at half speed while the slow lasts
                        start[d] += Math.min(start[d] - et, SLOW_TIME / SLOW_FACTOR);
                        nextSeq[d] = seq;
                        nextAt[d] = start[d];
                        s.add(start[d], 0, d, seq++, 0, 0);
                    }
                    slowUntil[d] = Math.max(slowUntil[d], et + SLOW_TIME);
                }
                if (hp[d] <= 0 && et < immortalUntil[d]) hp[d] = 1;
                if (hp[d] <= 0) { s.end(d == 1 ? 1 : 0, et); return; }
                continue;
            }
            if (kind == 0) {
                if (hp[a] <= 0 || s.seq != nextSeq[a]) continue;
                double T = A.interval() * (et < slowUntil[a] ? SLOW_FACTOR : 1);
                int n = roll(rnd, A.triple) ? 3 : roll(rnd, A.doubleHit) ? 2 : 1;
                for (int k = 1; k <= n; k++) s.add(et + (n == 1 ? T / 2 : T * k / (2.0 * n)), 1, a, seq++, 0, 0);
                nextSeq[a] = seq;
                nextAt[a] = et + T;
                delayed[a] = false;
                s.add(et + T, 0, a, seq++, 0, 0);
            } else if (kind == 1) {
                if (hp[a] <= 0 || hp[d] <= 0) continue;
                double delay = 0;
                if (A.ranged) {
                    double dist = RANGE_RANGED, closing = 0;
                    if (!D.ranged && et < start[d]) {
                        dist = Math.min(RANGE_RANGED, RANGE_MELEE + D.moveSpeed * (start[d] - et));
                        closing = D.moveSpeed;   // he walks into it
                    } else if (!D.ranged) dist = RANGE_MELEE;
                    delay = Math.max(0, dist - CONTACT) / (Math.max(1, A.projectileSpeed) + closing);
                }
                s.add(et + delay, 2, a, seq++, 0, 0);
            } else {
                if (hp[d] <= 0) continue;
                if (roll(rnd, D.block + (et < blockUntil[d] ? blockBonus[d] : 0))) continue;
                landed[a]++;
                double dmg = A.hit;
                if (roll(rnd, A.mega)) dmg *= 2 * A.critMult(D);
                else if (roll(rnd, A.crit)) dmg *= A.critMult(D);
                dmg /= 1 + (A.ranged ? D.rangedDef : D.meleeDef) / 100;
                if (et < cloneUntil[d] && cloneHp[d] > 0) {
                    // his clone stands a grid cell in front of him, so it is the nearest target that every
                    // attack picks anew until it falls or its time is over
                    cloneHp[d] -= dmg;
                    if (D.thorns > 0 && hp[a] > 0) hp[a] -= dmg * D.thorns / 100;
                    if (hp[a] > 0 && A.lifesteal > 0) hp[a] = Math.min(A.maxHp, hp[a] + dmg * A.lifesteal / 100);
                    if (hp[a] <= 0 && et < immortalUntil[a]) hp[a] = 1;
                    if (hp[a] <= 0) { s.end(a == 1 ? 1 : 0, et); return; }
                    continue;
                }
                hp[d] -= dmg;
                if (D.thorns > 0 && hp[a] > 0) hp[a] -= dmg * D.thorns / 100;
                if (hp[d] > 0 && roll(rnd, A.knockback)) {
                    if (et < start[d]) {
                        // still walking in: pushed back while walking
                        start[d] += KB_WALK;
                        nextSeq[d] = seq;
                        nextAt[d] = start[d];
                        s.add(start[d], 0, d, seq++, 0, 0);
                    } else {
                        double gap = (A.ranged && D.ranged ? 3.5 : 1.5) + KB_PUSH;
                        double rangeD = D.ranged ? 3.5 : 1.5, rangeA = A.ranged ? 3.5 : 1.5;
                        for (int j = 0; j < 2; j++) {   // the pushed one first, then the pusher
                            int x = j == 0 ? d : a;
                            double range = x == d ? rangeD : rangeA;
                            if (gap <= range || delayed[x]) continue;
                            delayed[x] = true;
                            nextSeq[x] = seq;
                            nextAt[x] = nextAt[x] + KB_ENGAGED;
                            s.add(nextAt[x], 0, x, seq++, 0, 0);
                        }
                    }
                }
                if (hp[a] > 0 && A.lifesteal > 0) hp[a] = Math.min(A.maxHp, hp[a] + dmg * A.lifesteal / 100);
                if (hp[d] <= 0 && et < immortalUntil[d]) hp[d] = 1;
                if (hp[a] <= 0 && et < immortalUntil[a]) hp[a] = 1;
                if (hp[d] <= 0) { s.end(d == 1 ? 1 : 0, et); return; }
                if (hp[a] <= 0) { s.end(a == 1 ? 1 : 0, et); return; }
            }
        }
        s.end(0.5, MAX_TIME);
    }

    /** My side, from the stored build. */
    public static Fighter of(Build b) {
        Build.Stats s = b.stats();
        Fighter f = new Fighter();
        f.name = "me";
        f.hit = s.hit;
        f.maxHp = s.hp;
        f.attackSpeed = s.attackSpeed * 100;
        f.crit = s.critChance * 100;
        f.critDamage = s.critDamage * 100;
        f.doubleHit = s.doubleHit * 100;
        f.block = s.block * 100;
        f.lifesteal = s.lifesteal * 100;
        f.regen = s.regen * 100;
        f.triple = s.triple * 100;
        f.mega = s.mega * 100;
        f.thorns = s.thorns * 100;
        f.critTaken = s.critTaken * 100;
        f.meleeDef = s.meleeDef * 100;
        f.rangedDef = s.rangedDef * 100;
        f.knockback = s.knockback * 100;
        f.ranged = "ranged".equals(b.weaponType());
        Item w = b.items.get(Slot.WEAPON);
        if (w != null) f.projectileSpeed = projectileSpeed(w.name);
        f.pets = b.equippedPets();
        f.moveSpeed = walkSpeed(b.moveMastery, s.moveSpeed);
        return f;
    }

    /**
     * A fighter's every field, exactly (the bits of each number, the pets' kinds by identity), and the opponents'
     * assumed mastery: two fighters with equal keys fight the same fights. Unlike sig() nothing is rounded or left
     * out, so a key can stand for a simulated result (RefSet's memo of win chances).
     */
    public static final class Key {
        private final long[] bits;
        private final Pets.Def[] defs;
        private final String name;
        private final int hash;

        Key(Fighter f, long extra) {
            name = f.name;
            int n = f.pets.size();
            bits = new long[21 + 3 * n];
            int i = 0;
            bits[i++] = Double.doubleToLongBits(f.hit);
            bits[i++] = Double.doubleToLongBits(f.maxHp);
            bits[i++] = Double.doubleToLongBits(f.attackSpeed);
            bits[i++] = Double.doubleToLongBits(f.crit);
            bits[i++] = Double.doubleToLongBits(f.critDamage);
            bits[i++] = Double.doubleToLongBits(f.mega);
            bits[i++] = Double.doubleToLongBits(f.doubleHit);
            bits[i++] = Double.doubleToLongBits(f.triple);
            bits[i++] = Double.doubleToLongBits(f.block);
            bits[i++] = Double.doubleToLongBits(f.lifesteal);
            bits[i++] = Double.doubleToLongBits(f.regen);
            bits[i++] = Double.doubleToLongBits(f.thorns);
            bits[i++] = Double.doubleToLongBits(f.meleeDef);
            bits[i++] = Double.doubleToLongBits(f.rangedDef);
            bits[i++] = Double.doubleToLongBits(f.critTaken);
            bits[i++] = Double.doubleToLongBits(f.knockback);
            bits[i++] = f.ranged ? 1 : 0;
            bits[i++] = Double.doubleToLongBits(f.projectileSpeed);
            bits[i++] = Double.doubleToLongBits(f.moveSpeed);
            bits[i++] = Double.doubleToLongBits(OPP_MASTERY);
            bits[i++] = extra;
            defs = new Pets.Def[n];
            for (int k = 0; k < n; k++) {
                Pets.Equipped pe = f.pets.get(k);
                defs[k] = pe.def;
                bits[i++] = Double.doubleToLongBits(pe.level);
                bits[i++] = Double.doubleToLongBits(pe.dmgMult);
                bits[i++] = Double.doubleToLongBits(pe.cdMult);
            }
            int h = java.util.Arrays.hashCode(bits);
            for (Pets.Def d : defs) h = 31 * h + System.identityHashCode(d);
            hash = 31 * h + name.hashCode();
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            if (hash != k.hash || !java.util.Arrays.equals(bits, k.bits) || !name.equals(k.name) || defs.length != k.defs.length) return false;
            for (int i = 0; i < defs.length; i++) if (defs[i] != k.defs[i]) return false;
            return true;
        }

        @Override
        public int hashCode() { return hash; }
    }

    /** The exact key of a fighter with a number that goes with it (RefSet: the fights per opponent). */
    public static Key key(Fighter f, long extra) {
        return new Key(f, extra);
    }

    /** Everything of my side that changes a fight (to tell whether a saved win chance is still mine). */
    public static String sig(Fighter f) {
        StringBuilder sb = new StringBuilder(String.format(java.util.Locale.US, "%.0f|%.0f|%.2f|%.2f|%.2f|%.2f|%.2f|%.2f|%.2f|%.2f|%.2f|%b",
                f.hit, f.maxHp, f.attackSpeed, f.doubleHit, f.crit, f.critDamage, f.mega, f.triple, f.lifesteal, f.block, f.regen, f.ranged));
        // the assumed walk of the opponents changes every chance: a cached one from another assumption is stale
        sb.append("|om").append(OPP_MASTERY);
        for (Pets.Equipped pe : f.pets) sb.append('|').append(pe.def.name).append(pe.level).append('/').append(pe.dmgMult).append('/').append(pe.cdMult);
        return sb.toString();
    }

    public static String k(double v) {
        // the game's suffixes (ProfileParser.SUFFIXES)
        String suf = ProfileParser.SUFFIXES;
        for (int i = suf.length() - 1; i >= 3; i--) {
            double m = Math.pow(1000, i + 1);
            if (v >= m) return String.format(java.util.Locale.US, "%.2f%c", v / m, suf.charAt(i));
        }
        if (v >= 1e9) return String.format(java.util.Locale.US, "%.2fB", v / 1e9);
        if (v >= 1e6) return String.format(java.util.Locale.US, "%.2fM", v / 1e6);
        return String.format(java.util.Locale.US, "%.1fK", v / 1000);
    }
}
