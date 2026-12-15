package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** The Pick One / cloak opponents (RefSet): rule opponents alone with no profile, half real once 10 are close fights. */
public class RefSetTest {

    static double sum(RefSet s) {
        double t = 0;
        for (double w : s.weights) t += w;
        return t;
    }

    @Test
    public void ruleOpponentsWithoutProfiles() {
        RefSet.stored = java.util.Collections::emptyList;
        RefSet s = RefSet.of(OwnCheckTest.build(true));
        assertTrue(s.describe(), s.ruleCount > 0 && s.realCount == 0);
        assertEquals(1, sum(s), 1e-9);
        // close fights only: every opponent is between 5% and 95% for the build
        PvpSim.Fighter me = PvpSim.of(OwnCheckTest.build(true));
        int bad = 0;
        for (PvpSim.Fighter o : s.opps) {
            double w = PvpSim.simulate(me, o, 300, 1).win;
            if (w < 0.01 || w > 0.99) bad++;
        }
        assertTrue(bad + " decided fights in " + s.opps.size(), bad <= s.opps.size() / 10);
    }

    @Test
    public void realHalfOnceTenProfilesAreClose() {
        Build b = OwnCheckTest.build(true);
        PvpSim.Fighter me = PvpSim.of(b);
        // twelve "profiles": my own fighter at powers around mine, stats a little apart
        List<PvpSim.Fighter> st = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            PvpSim.Fighter f = RefSet.scaled(me, me.hit * me.maxHp * (0.9 + 0.03 * i));
            f.name = "p" + i;
            f.attackSpeed += i - 6;
            f.block += 0.2 * i;
            st.add(f);
        }
        RefSet.stored = () -> st;
        try {
            RefSet s = RefSet.of(b);
            assertTrue(s.describe(), s.storedClose >= RefSet.MIN_REAL && s.realCount > 0 && s.ruleCount > 0);
            assertEquals(1, sum(s), 1e-9);
            double real = 0;
            for (int i = s.ruleCount; i < s.opps.size(); i++) real += s.weights.get(i);
            assertEquals(0.5, real, 1e-9);
        } finally {
            RefSet.stored = java.util.Collections::emptyList;
        }
    }

    /** Rule opponents take the exceptional stats of the stored profiles, as often as those have them (2026-12-04). */
    @Test
    public void ruleOpponentsGetExceptionalStatsFromProfiles() {
        PvpSim.Fighter me = PvpSim.of(OwnCheckTest.build(true));
        List<PvpSim.Fighter> rules = new ArrayList<>();
        for (int i = 0; i < 400; i++) rules.add(me.copy());
        List<PvpSim.Fighter> st = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            PvpSim.Fighter f = me.copy();
            if (i < 3) f.critTaken = 40;      // a quarter carry Crit Damage Taken, one of them Triple too
            if (i == 0) f.triple = 20;
            st.add(f);
        }
        double share = RefSet.exceptionals(rules, st, new java.util.Random(1));
        assertEquals(0.25, share, 0.06);
        int both = 0, tripleAlone = 0;
        for (PvpSim.Fighter f : rules) {
            if (f.triple > 0 && f.critTaken > 0) both++;
            if (f.triple > 0 && f.critTaken == 0) tripleAlone++;
        }
        assertTrue("stats of one profile go together", both > 0 && tripleAlone == 0);
        // fewer than MIN_REAL profiles: none, as before
        List<PvpSim.Fighter> fresh = new ArrayList<>();
        for (int i = 0; i < 5; i++) fresh.add(me.copy());
        assertEquals(0, RefSet.exceptionals(fresh, st.subList(0, 5), new java.util.Random(1)), 0);
        assertEquals(0, fresh.get(0).critTaken, 0);
    }
}
