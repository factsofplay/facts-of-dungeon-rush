package com.factsofplay.dungeonrush.engine;

import java.util.Locale;

/**
 * A cloak the user is looking at on the Cloaks screen (not equipped) against the equipped one, by simulated PvP
 * (RefSet, like Pick One): now, at the equipped cloak's level, and the level it has to be upgraded to before it
 * wins. Cloak main stats (equal Damage% and Health%) grow by 2% of their Lvl 1 value per level (Uncommon 10.0% at
 * Lvl 1, 15.8% at Lvl 30; Rare 15.0% / 22.5% at Lvl 26; OpponentModel.CAPE_BASE), the sub stat does not change
 * (Orange Cloak's +34.57% Double Hit at Lvl 26 and Lvl 30). 2026-11-20: "every time I have to ask you".
 */
public final class CapeAdvice {
    private CapeAdvice() {}


    /** Highest level searched for the break-even. */
    public static final int MAX_LEVEL = 200;

    // ---- cloak XP per level and per burned cloak ----
    /** Highest cloak level. */
    static final int CAPE_MAX_LEVEL = 100;
    /** Per cloak rarity (Common .. Mythic): burn base XP, level-up base, scaler, exponent, base 2, scaler 2. */
    static final double[][] XP = {
            {4, 5.233, 0.0694, 2.2031, 26.482, 0.3843},
            {9, 11.876, 0.1990, 2.1277, 62.031, 0.9031},
            {22, 28.419, 0.4383, 2.1510, 145.922, 2.1282},
            {52, 67.046, 1.0200, 2.1542, 342.141, 5.0156},
            {122, 157.161, 2.3907, 2.1558, 804.223, 11.7823},
            {287, 369.927, 5.5960, 2.1570, 1889.190, 27.7082}};

    /** The cloak's rarity (0 Common .. 5 Mythic); -1 not known. */
    static int capeRarity(Item c) {
        int t = ItemMath.tier(c.rarity);
        return t >= 0 && t < XP.length ? t : -1;
    }

    /** XP from Lvl level to the next: up to Lvl 29 a power curve, then linear; rounded half to even. */
    static int levelXp(int rarity, int level) {
        double[] c = XP[rarity];
        double h = (level - 1) * 0.5;
        double x = level > 29 ? c[4] + c[5] * h : c[1] + c[2] * Math.pow(h, c[3]);
        return (int) Math.rint(x);
    }

    /** XP a cloak gives when it is burned to upgrade another: burn base XP + the XP of its levels. */
    static int salvageXp(int rarity, int level) {
        double x = XP[rarity][0];
        for (int i = 1; i < level; i++) x += levelXp(rarity, i);
        return (int) Math.rint(x);
    }

    /** The level a cloak reaches with that much XP added (its own partial XP is not on screen: 0). */
    static int levelAfter(int rarity, int level, int xp) {
        while (level < CAPE_MAX_LEVEL) {
            int need = levelXp(rarity, level);
            if (xp < need) break;
            xp -= need;
            level++;
        }
        return level;
    }

    public static final class Result {
        public String candName, curName;
        public int candLevel, curLevel;
        /** Simulated win chance with the equipped cloak, with the looked-at one as it is, and at the equipped one's level. */
        public double winCur, winCand, winCandSameLevel = Double.NaN;
        /** Lowest level at which the looked-at cloak wins (by Evaluator.SIM_TIE); its own level when it wins now; -1 never. */
        public int winsFrom = -1;
        public double mainAtWinsFrom;
        /**
         * What the switch really is (2026-11-28, the user: the old cloak is burned to upgrade the new one): the new one
         * with the old one burned into it, against the old one with the new one burned into it. -1 = rarity unknown.
         */
        public int candAfter = -1, curAfter = -1;
        public double winSwitch = Double.NaN, winKeep = Double.NaN;
        /** Switch: the new one is better after the burn (or as good and rarer). */
        public boolean switchTo;
        public boolean tie;
        /** No line of the looked-at cloak beats the equipped one's after the burn (dominated): stay, no outlook. */
        public boolean dominated;
        /** The looked-at cloak is the rarer one (the log's "this one is rarer"). */
        public boolean candRarer;
        /** Why the burn was not counted (empty when it was): the panel says what was missing. */
        /** Why the burn could not be worked out (null when it was). */
        public T.Msg noBurn;
        /** The switch over the items still to come (CapeOutlook); null until worked out. Decides once it is there. */
        public CapeOutlook.Result outlook;
        /** extras() ran: the level it needs and both at one level are known (the log line waits for them). */
        public boolean extrasDone;
    }

    /**
     * The verdict from the outlook (2026-12-04): switch when its 95% range is above zero by more than a tie, stay when
     * below; otherwise a tie, decided by tieSwitch (Double Hit on the cloak, then rarity). The badge shows its mean
     * difference.
     */
    public static void decide(Result r, CapeOutlook.Result o, Item cand, Item cur) {
        r.outlook = o;
        r.tie = !o.clear() || Math.abs(o.diff) < Evaluator.SIM_TIE;
        r.switchTo = r.tie ? tieSwitch(cand, cur, o) : o.diff > 0;
    }

    /** What the badge shows: the outlook's difference once it is there, the burn now before. In points. */
    public static double shownDiff(Result r) {
        return (r.outlook != null ? r.outlook.diff : r.winSwitch - r.winKeep) * 100;
    }

    /**
     * The badge: the difference in points with its sign; "≈ 0" for a tie the outlook cannot tell from zero; "≈ −0.4"
     * for a tie it can (2026-12-06: the maintainer's Green Cloak, the same as the equipped Orange but Double Hit 28.00% instead of
     * 30.01%, came out -0.39 with a 95% range of -0.56..-0.22 and showed "≈ 0": "it's the very same cloak with 2% less
     * Double Hit, 0 is nonsense").
     */
    public static String badge(boolean tie, boolean clear, double diff) {
        String n = String.format(java.util.Locale.US, "%+.1f", diff).replace("-", "−");
        if (!tie) return n;
        return clear && Math.abs(diff) >= 0.05 ? "≈ " + n : "≈ 0";
    }

    /** The looked-at cloak is the rarer one (the tie rule). */
    public static boolean rarer(Item cand, Item cur) {
        return cur != null && capeRarity(cand) > capeRarity(cur);
    }

    /** Double Hit points that make one cloak "the one with Double Hit" in a tie, whatever else the outlook saw. */
    static final double DH_TIE = 1.0;

    /**
     * The tie rule (2026-12-06, the user, after a Knight Cloak with Attack Speed came out +0.9 against the maintainer's Orange Cloak
     * with Double Hit 30%, and the rarer Knight was advised: "at a 'your call' level I'd expect it to advise the one
     * with Double Hit on the cloak"). The user's plan: Double Hit on the wings and the cloak, which are rarely changed, so the
     * looted items do not have to hold it. In a tie the cloak with more Double Hit; equal Double Hit: the rarer one
     * (more main stat per level from here on); same rarity: keep the one on.
     *
     * 2026-12-07 (report 2242, a Green Cloak with Double Hit 30.11% against the maintainer's Orange with 30.01%, the same main stat
     * after the burn, outlook -0.07 (-0.26..+0.13): "Stay", the user: "it should say switch, its Double Hit is
     * higher"): any more Double Hit decides a tie, unless it is under DH_TIE and the outlook clearly says otherwise
     * (then a lower main stat, not the fights' noise, is behind it).
     */
    public static boolean tieSwitch(Item cand, Item cur) {
        return tieSwitch(cand, cur, null);
    }

    public static boolean tieSwitch(Item cand, Item cur, CapeOutlook.Result o) {
        if (cur == null) return true;
        double d = Math.round((cand.get(Item.DOUBLE_HIT) - cur.get(Item.DOUBLE_HIT)) * 100) / 100.0;
        if (Math.abs(d) >= DH_TIE) return d > 0;
        if (o != null && o.clear() && Math.abs(o.diff) * 100 >= 0.05) return o.diff > 0;
        if (d != 0) return d > 0;
        return rarer(cand, cur);
    }

    /**
     * Worse for sure (2026-12-07, the user: "my focus is ranged and a cloak of my rarity with Melee is calculated at
     * length when it is certain to be worse than mine; so is one with my sub stat and a lower value. There is no point
     * in calculating at length what is certainly worse"): the looked-at cloak after the burn (its useless lines
     * already dropped, effective()) is no rarer than the equipped one after the burn, and none of its lines is larger:
     * every line it has, the equipped one has too, with the same sign and at least as much (every stat of the game
     * helps the more there is of it; Companion Cooldown and Crit Damage Taken count by their size). Then the
     * switch cannot come out ahead and the outlook is not run.
     */
    public static boolean dominated(Item sw, Item kp) {
        if (sw == null || kp == null) return false;
        int rs = capeRarity(sw), rk = capeRarity(kp);
        if (rs < 0 || rk < 0 || rs > rk) return false;
        if (sw.flatDamage > kp.flatDamage || sw.flatHealth > kp.flatHealth) return false;
        for (java.util.Map.Entry<String, Double> e : sw.pct.entrySet()) {
            double a = e.getValue(), b = kp.get(e.getKey());
            if (a == 0) continue;
            if (Math.signum(a) != Math.signum(b) || Math.abs(a) > Math.abs(b) + 1e-9) return false;
        }
        return true;
    }

    /** The equipped cloak after a Lvl 1 cloak of its own rarity is burned into it (CapeOutlook.prewarm); null unknown. */
    public static Item likelyKeep(Item cur) {
        if (cur == null || cur.level <= 0 || main(cur) <= 0) return null;
        int ru = capeRarity(cur);
        if (ru < 0) return null;
        return atLevel(cur, levelAfter(ru, cur.level, salvageXp(ru, 1)));
    }

    /** The verdict for a dominated cloak: stay; the badge shows the burn now (compareCore). */
    public static void stayDominated(Result r) {
        r.dominated = true;
        r.switchTo = false;
        r.tie = Math.abs(r.winSwitch - r.winKeep) < Evaluator.SIM_TIE;
    }

    /** The cloak's main stat (equal Damage% / Health%), the smaller of the two (a sub stat of one kind adds to it). */
    static double main(Item c) {
        double d = c.get(Item.DAMAGE), h = c.get(Item.HEALTH);
        return d > 0 && h > 0 ? Math.min(d, h) : 0;
    }

    static double growth(int level) {
        return 1 + 0.02 * (Math.max(1, level) - 1);
    }

    /** The same cloak upgraded (or not) to another level: main stat scaled, sub stat kept. */
    public static Item atLevel(Item c, int level) {
        Item x = Item.of(c.name, c.flatDamage, c.flatHealth);
        x.rarity = c.rarity;
        x.level = level;
        x.raw = c.raw;
        for (java.util.Map.Entry<String, Double> e : c.pct.entrySet()) x.pct.put(e.getKey(), e.getValue());
        double m = main(c);
        if (m > 0 && c.level > 0) {
            double m2 = Math.round(m * growth(level) / growth(c.level) * 10) / 10.0;
            x.pct.put(Item.DAMAGE, c.get(Item.DAMAGE) - m + m2);
            x.pct.put(Item.HEALTH, c.get(Item.HEALTH) - m + m2);
        }
        return x;
    }

    /** Everything: the pill's numbers and the log's (the level it needs, both at one level, more draws when close). */
    public static Result compare(Build build, Item candidate) {
        Result r = compare(build, candidate, true);
        extras(build, candidate, r);
        return r;
    }

    /**
     * Only what the pill needs (2026-12-06, the user: "the cloak calculation takes long too"; the maintainer's phone: about 4 s for
     * the comparison and 5 s for the outlook): the chance now for both, and after the burn for both, 4 fights against
     * the opponent set. The level it needs to pass (a bisection, up to 8 more), both at one level and the extra draws
     * of a close call are for the log and the panel without a burn: extras(), after the pill, or at once when there is
     * no burn to compare.
     */
    public static Result compareCore(Build build, Item candidate) {
        return compare(build, candidate, false);
    }

    /** The log's numbers for a core result (see compareCore). */
    public static void extras(Build build, Item candidate, Result r) {
        Item cur = build.items.get(Slot.CLOAK);
        RefSet ref = RefSet.of(build);
        if (cur != null && cur.level > 0 && candidate.level > 0 && cur.level != candidate.level)
            r.winCandSameLevel = win(build, atLevel(candidate, cur.level), ref);
        if (r.winCand - r.winCur >= Evaluator.SIM_TIE) {
            r.winsFrom = candidate.level;
        } else if (candidate.level > 0 && main(candidate) > 0) {
            // the chance grows with the level: the lowest level that wins, by bisection
            int lo = candidate.level, hi = MAX_LEVEL;
            if (win(build, atLevel(candidate, hi), ref) - r.winCur >= Evaluator.SIM_TIE) {
                while (hi - lo > 1) {
                    int mid = (lo + hi) / 2;
                    if (win(build, atLevel(candidate, mid), ref) - r.winCur >= Evaluator.SIM_TIE) hi = mid;
                    else lo = mid;
                }
                r.winsFrom = hi;
            }
        }
        if (r.winsFrom > 0) r.mainAtWinsFrom = main(atLevel(candidate, r.winsFrom));
        r.extrasDone = true;
    }

    static Result compare(Build build, Item candidate, boolean closeDraws) {
        Item cur = build.items.get(Slot.CLOAK);
        Result r = new Result();
        r.candName = candidate.name;
        r.candLevel = candidate.level;
        r.curName = cur == null ? "" : cur.name;
        r.curLevel = cur == null ? 0 : cur.level;
        PvpSim.Fighter f0 = PvpSim.of(build);
        RefSet ref = RefSet.of(build);
        r.winCur = win(f0, ref);
        r.winCand = win(build, candidate, ref);

        int rc = capeRarity(candidate), ru = cur == null ? -1 : capeRarity(cur);
        if (cur != null && rc >= 0 && ru >= 0 && candidate.level > 0 && cur.level > 0 && main(candidate) > 0 && main(cur) > 0) {
            r.candAfter = levelAfter(rc, candidate.level, salvageXp(ru, cur.level));
            r.curAfter = levelAfter(ru, cur.level, salvageXp(rc, candidate.level));
            r.candRarer = rc > ru;
            Item sw = atLevel(candidate, r.candAfter), kp = atLevel(cur, r.curAfter);
            r.winSwitch = win(build, sw, ref);
            r.winKeep = win(build, kp, ref);
            if (closeDraws && Math.abs(r.winSwitch - r.winKeep) < Evaluator.CLOSE) {
                // a close call: averaged over more draws of the opponents, as Pick One does
                double s2 = r.winSwitch, k2 = r.winKeep;
                for (int v = 1; v < Evaluator.DRAWS; v++) {
                    RefSet more = RefSet.of(build, v);
                    s2 += win(build, sw, more);
                    k2 += win(build, kp, more);
                }
                r.winSwitch = s2 / Evaluator.DRAWS;
                r.winKeep = k2 / Evaluator.DRAWS;
            }
            double diff = r.winSwitch - r.winKeep;
            r.tie = Math.abs(diff) < Evaluator.SIM_TIE;
            // as good: the one with more Double Hit, then the rarer one (tieSwitch)
            r.switchTo = r.tie ? tieSwitch(candidate, cur) : diff > 0;
        } else {
            // 2026-11-29: "nadirlik okunamadı" was shown for a cloak whose rarity was read and a stat line was not
            r.noBurn = T.m(cur == null ? "cape.nb.cur"
                    : rc < 0 ? "cape.nb.rarity"
                    : ru < 0 ? "cape.nb.currarity"
                    : candidate.level <= 0 ? "cape.nb.level"
                    : cur.level <= 0 ? "cape.nb.curlevel"
                    : main(candidate) <= 0 ? "cape.nb.main"
                    : "cape.nb.curmain");
        }
        return r;
    }

    static double win(Build build, Item cape, RefSet ref) {
        Build b = build.copy();
        b.items.put(Slot.CLOAK, cape);
        return win(PvpSim.of(b), ref);
    }

    /** Chances already simulated, per opponent set (by identity) and fighter: the equipped cloak's are the same for every cloak looked at. */
    private static final java.util.Map<RefSet, java.util.Map<String, Double>> wins =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    static double win(PvpSim.Fighter f, RefSet ref) {
        java.util.Map<String, Double> m;
        synchronized (wins) {
            m = wins.get(ref);
            if (m == null) wins.put(ref, m = new java.util.concurrent.ConcurrentHashMap<>());
        }
        String k = exact(f);
        Double w = m.get(k);
        if (w == null) {
            w = ref.win(f);
            if (m.size() > 500) m.clear();
            m.put(k, w);
        }
        return w;
    }

    /** Every number of a fighter that the fights use (PvpSim.sig rounds some and leaves some out). */
    static String exact(PvpSim.Fighter f) {
        double[] v = {f.hit, f.maxHp, f.attackSpeed, f.crit, f.critDamage, f.mega, f.doubleHit, f.triple, f.block, f.lifesteal,
                f.regen, f.thorns, f.meleeDef, f.rangedDef, f.critTaken, f.knockback, f.projectileSpeed, f.moveSpeed};
        StringBuilder sb = new StringBuilder(PvpSim.sig(f));
        for (double x : v) sb.append('|').append(x);
        return sb.append('|').append(f.ranged).toString();
    }

    /**
     * The cloak without the sub stats that change nothing for this build (2026-12-07, report 2235: the maintainer's Orange Cloaks
     * with Melee 24.02%, 32.63% and 35.62% on a ranged build all came out -6.00, each after its own 6 s): a line that
     * changes neither the fighter nor damage x health. The streams keep the build's weapon kind (Strategy.usable), so Melee
     * stays nothing on a ranged build. Cloaks that are the same after this share one result.
     */
    public static Item effective(Build build, Item cape) {
        Build b = build.copy();
        b.items.put(Slot.CLOAK, cape);
        String f0 = exact(PvpSim.of(b));
        Build.Stats s0 = b.stats();
        Item out = cape;
        for (String k : new java.util.ArrayList<>(cape.pct.keySet())) {
            if (k.equals(Item.DAMAGE) || k.equals(Item.HEALTH)) continue;
            if (Math.abs(b.sum(k)) >= 100) continue;   // at a cap a line can matter again once another item changes
            Item x = copyWithout(out, k);
            Build c = build.copy();
            c.items.put(Slot.CLOAK, x);
            Build.Stats s1 = c.stats();
            if (s1.dps == s0.dps && s1.hp == s0.hp && f0.equals(exact(PvpSim.of(c)))) out = x;
        }
        return out;
    }

    private static Item copyWithout(Item c, String key) {
        Item x = Item.of(c.name, c.flatDamage, c.flatHealth);
        x.rarity = c.rarity;
        x.level = c.level;
        x.raw = c.raw;
        for (java.util.Map.Entry<String, Double> e : c.pct.entrySet()) if (!e.getKey().equals(key)) x.pct.put(e.getKey(), e.getValue());
        return x;
    }

    /**
     * Panel lines: title, three lines for the log, then the overlay's lines (index 4 and 5). With the rarities known the
     * verdict is the burn (winSwitch / winKeep); the old "now" / "level it needs" lines stay in the log.
     */
    public static T.Msg[] lines(Result r) {
        boolean better = r.winsFrom == r.candLevel && r.winsFrom > 0;
        T.Msg l1 = T.m("cape.l1", r.candName, r.candLevel, T.p1(r.winCand), r.curName, r.curLevel, T.p1(r.winCur));
        T.Msg l2 = better ? T.m("cape.better")
                : r.winsFrom > 0 ? T.m("cape.needs", r.winsFrom, T.p1(r.mainAtWinsFrom / 100), r.curLevel)
                : T.m("cape.never", MAX_LEVEL);
        T.Msg l3 = Double.isNaN(r.winCandSameLevel) ? null
                : T.m("cape.same", r.curLevel, T.p1(r.winCandSameLevel), T.p1(r.winCur));
        if (Double.isNaN(r.winSwitch)) {
            T.Msg title = better ? T.m("cape.go", r.candName) : T.m("cape.nogo", r.curName);
            T.Msg shortLine = better ? T.m("cape.win", T.p1(r.winCur), T.p1(r.winCand))
                    : r.winsFrom > 0 ? T.m("cape.from", r.winsFrom, r.candLevel)
                    : T.m("cape.never", MAX_LEVEL);
            return new T.Msg[]{title, l1, l2, l3, shortLine, r.noBurn == null ? null : T.m("cape.noburn", r.noBurn)};
        }
        // no names: two cloaks of one name can have different sub stats (2026-11-28)
        T.Msg title = T.m(r.switchTo ? "cape.switch" : "cape.stay");
        T.Msg a = T.m("cape.burn.switch", r.candName, r.candAfter, T.p1(r.winSwitch));
        T.Msg b = T.m(!r.tie ? "cape.burn.keep" : r.switchTo && r.candRarer ? "cape.burn.keep.rarer" : "cape.burn.keep.even",
                r.curName, r.curAfter, T.p1(r.winKeep));
        return new T.Msg[]{title, T.m("join3", l1, a, b), l2, l3, a, b};
    }

    /** Better now: the advice says switch (green). */
    public static boolean go(Result r) {
        return Double.isNaN(r.winSwitch) ? r.winsFrom == r.candLevel && r.winsFrom > 0 : r.switchTo;
    }
}
