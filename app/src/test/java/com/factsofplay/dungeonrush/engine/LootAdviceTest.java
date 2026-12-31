package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import org.junit.Test;

/** Issue #41: the recommended Auto Loot filter and the notice for the ticked one, from known gains. */
public class LootAdviceTest {
    private static final int LEGENDARY = 4, MYTHIC = 5, ARTIFACT = 6, ANCIENT = 7, IMMORTAL = 8, DIVINE = 9;

    private static double[] none() {
        double[] g = new double[ItemMath.TIERS.length];
        Arrays.fill(g, Double.NaN);
        return g;
    }

    /** Shares in percent and gains in points from `lowest` up. */
    private static LootAdvice advice(int lowest, double[] percent, double[] points, Integer... ticked) {
        double[] g = none(), sh = new double[g.length];
        for (int i = 0; i < percent.length; i++) {
            sh[lowest + i] = percent[i] / 100;
            g[lowest + i] = points[i] / 100;
        }
        return new LootAdvice(new LootAdvice.Basis("", 97, g, new LootPace(0.36, 2.1, 0, true), ""), sh, set(ticked));
    }

    private static Set<Integer> set(Integer... t) {
        return new TreeSet<>(Arrays.asList(t));
    }

    /** The maintainer's build at forge 97 (large-sample gains). */
    private static LootAdvice forge97(Integer... ticked) {
        return advice(ANCIENT, new double[]{67.5, 32, 0.5}, new double[]{0.0035, 0.0212, 0.0289}, ticked);
    }

    @Test
    public void gainPerHourIsTheFormulaOfTheIssue() {
        LootAdvice a = forge97();
        assertEquals(3600 * (0.32 * 0.000212 + 0.005 * 0.000289) / (0.36 + 2.1 * 0.325), a.perHour(set(IMMORTAL, DIVINE)), 1e-12);
        assertEquals(3600 / 0.36, a.boxes(set()), 1e-9);
    }

    @Test
    public void theRecommendedFilterTicked() {
        LootAdvice a = forge97(IMMORTAL, DIVINE);
        assertEquals(set(IMMORTAL, DIVINE), a.recommended);
        assertEquals("Your filter is right for now: Immortal + Divine.", a.notice().en());
        assertEquals("Filtren iyi, böyle kalsın: Immortal + Divine.", a.notice().in(T.TR));
    }

    @Test
    public void aRarityWorthAdding() {
        assertEquals("Tick Immortal: it brings most of your upgrades.", forge97(DIVINE).notice().en());
        assertEquals("Immortal seçeneğini işaretle: yükseltmelerinin çoğunu o getirir.", forge97(DIVINE).notice().in(T.TR));
        assertEquals("Tick Immortal + Divine: they bring most of your upgrades.", forge97().notice().en());
        // a rarity that hardly drops: the recommended filter has it, and the notice does not promise much
        assertEquals("Tick Divine: you progress a little faster.", forge97(IMMORTAL).notice().en());
        // 40% of the upgrades: not most of them
        assertEquals("Tick Immortal: you progress about 1.4x faster.",
                advice(IMMORTAL, new double[]{4, 1}, new double[]{0.05, 0.3}, DIVINE).notice().en());
    }

    @Test
    public void aRarityWorthRemoving() {
        assertEquals("Untick Ancient: you progress about 1.8x faster and boxes open faster.", forge97(ANCIENT, IMMORTAL, DIVINE).notice().en());
        assertEquals("Ancient işaretini kaldır: yaklaşık 1.8 kat hızlı ilerlersin, kutular da daha hızlı açılır.",
                forge97(ANCIENT, IMMORTAL, DIVINE).notice().in(T.TR));
    }

    @Test
    public void ofTwoCloseSetsTheNarrowerWins() {
        // Immortal alone brings 87% of the best gain and opens the boxes 3 times as fast
        LootAdvice a = advice(ANCIENT, new double[]{40, 1}, new double[]{0.1, 1.5}, ANCIENT, IMMORTAL);
        assertEquals(set(IMMORTAL), a.recommended);
        assertTrue(a.perHour(set(IMMORTAL)) < a.perHour(set(ANCIENT, IMMORTAL)));
        assertTrue(a.perHour(set(IMMORTAL)) > 0.8 * a.perHour(set(ANCIENT, IMMORTAL)));
        assertEquals("Untick Ancient: boxes open 3x faster, you lose almost nothing.", a.notice().en());
        assertEquals("Ancient işaretini kaldır: kutular 3 kat hızlı açılır, neredeyse hiçbir şey kaybetmezsin.", a.notice().in(T.TR));
        // just over the limit: the wider one is clearly better
        LootAdvice b = advice(ANCIENT, new double[]{40, 1}, new double[]{0.13, 1.5}, IMMORTAL);
        assertEquals(set(ANCIENT, IMMORTAL), b.recommended);
    }

    /** The owner, 2026-12-27: no rarity is given up for boxes that hardly open faster. */
    @Test
    public void aRarityThatHardlySlowsTheBoxesStaysIn() {
        // a looted build at forge 100: Immortal's gain came out over Divine's, and Divine costs 1.4% of the boxes' speed
        LootAdvice a = advice(ANCIENT, new double[]{43, 56, 1}, new double[]{0.0001, 0.0060, 0.0057}, IMMORTAL, DIVINE);
        assertEquals(set(IMMORTAL, DIVINE), a.recommended);
        assertEquals("Your filter is right for now: Immortal + Divine.", a.notice().en());
        // forge 16: no gap where Epic is
        assertEquals(set(2, 3, LEGENDARY), advice(1, new double[]{91.5, 8, 0.4, 0.1}, new double[]{0, 0.0623, 0.0543, 0.2899}).recommended);
        // forge 50: Ancient alone brings 88% of the best, but Artifact costs only 6% of the speed
        assertEquals("Your filter is right for now: Artifact + Ancient.",
                advice(LEGENDARY, new double[]{74.99, 24, 1, 0.01}, new double[]{0, 0.0036, 0.031, 15}, ARTIFACT, ANCIENT).notice().en());
    }

    @Test
    public void aRarityThatBringsNothingAndCostsNothingIsNotUnticked() {
        LootAdvice a = advice(ANCIENT, new double[]{99.5, 0.4, 0.1}, new double[]{0, 1, 0}, IMMORTAL, DIVINE);
        assertEquals(set(IMMORTAL), a.recommended);
        assertEquals("Your filter is right for now: Immortal + Divine.", a.notice().en());
    }

    @Test
    public void oneToTickAndOneToUntick() {
        assertEquals("Tick Immortal and untick Ancient: you progress about 5x faster.", forge97(ANCIENT, DIVINE).notice().en());
        assertEquals("Immortal seçeneğini işaretle, Ancient işaretini kaldır: yaklaşık 5 kat hızlı ilerlersin.", forge97(ANCIENT, DIVINE).notice().in(T.TR));
    }

    @Test
    public void anyNumberOfRarities() {
        assertEquals(set(LEGENDARY), advice(LEGENDARY, new double[]{100}, new double[]{0.2}, LEGENDARY).recommended);
        assertEquals(set(MYTHIC), advice(LEGENDARY, new double[]{88, 12}, new double[]{0.01, 1}).recommended);
        assertEquals(set(ARTIFACT, ANCIENT), advice(MYTHIC, new double[]{94.87, 5, 0.13}, new double[]{0.0175, 0.25, 1.5}).recommended);
        assertEquals(set(MYTHIC, ARTIFACT), advice(3, new double[]{43.75, 48, 8, 0.25}, new double[]{0, 0.04, 0.17, 0.84}).recommended);
        assertEquals(set(LEGENDARY, MYTHIC), advice(1, new double[]{27.59, 64, 6.25, 2, 0.16}, new double[]{0, 0.03, 0.05, 0.9, 2}).recommended);
    }

    /** Adding the rarities by gain reaches the best of all sets, and every notice says what the numbers say. */
    @Test
    public void theBestSetIsAmongTheOnesCompared() {
        Random r = new Random(41);
        for (int n = 0; n < 3000; n++) {
            int k = 1 + r.nextInt(5), low = 9 - k + 1;
            double[] p = new double[k], g = new double[k];
            double sum = 0;
            for (int i = 0; i < k; i++) sum += p[i] = Math.exp(6 * r.nextDouble());
            for (int i = 0; i < k; i++) { p[i] *= 100 / sum; g[i] = Math.exp(-8 * r.nextDouble()); }
            Integer[] all = new Integer[k];
            for (int i = 0; i < k; i++) all[i] = low + i;
            double best = 0;
            LootAdvice a = null;
            for (int m = 0; m < 1 << k; m++) {
                Set<Integer> s = new TreeSet<>();
                for (int i = 0; i < k; i++) if ((m >> i & 1) == 1) s.add(all[i]);
                a = advice(low, p, g, s.toArray(new Integer[0]));
                best = Math.max(best, a.perHour(s));
                String say = a.notice().en();
                double progress = a.perHour(a.recommended) / a.perHour(s), faster = a.boxes(a.recommended) / a.boxes(s);
                boolean more = s.containsAll(a.recommended) && progress < 1.1 && faster < 1.1;   // ticked besides, at no cost
                assertEquals(say, s.equals(a.recommended) || more, say.startsWith("Your filter is right"));
                if (a.recommended.size() < k && s.size() < a.recommended.size() && a.recommended.containsAll(s)) assertTrue(say, say.startsWith("Tick"));
                if (say.startsWith("Untick")) assertTrue(say, progress >= 1.1 || faster >= 1.1);
                if (say.contains("you progress")) assertTrue(say + progress, progress >= 1);
                if (say.contains("boxes open")) assertTrue(say + faster, faster >= 1);
                if (say.contains("almost nothing")) assertTrue(say + progress, progress >= 0.8 - 1e-9);
                assertFalse(say, say.contains("{") || say.contains("loot."));
            }
            assertTrue(a.perHour(a.recommended) >= 0.8 * best - 1e-12);
        }
    }

    @Test
    public void noUpgradeAtAll() {
        assertEquals("Can't check your filter yet: no drop beats your equipment in the simulated fights.",
                advice(IMMORTAL, new double[]{99, 1}, new double[]{0, 0}, DIVINE).notice().en());
    }

    @Test
    public void sharesOfTheForgeLevelOrOfThePopup() {
        double[] shown = new double[ItemMath.TIERS.length];
        Arrays.fill(shown, -1);
        shown[ANCIENT] = 67.5;
        shown[DIVINE] = 0.5;   // Immortal's tile not read: the forge level's row has it
        assertEquals(0.32, LootAdvice.shares(shown, 97, java.util.Map.of())[IMMORTAL], 1e-9);
        assertNull("the forge level rose and a tile is missing", LootAdvice.shares(shown, 96, java.util.Map.of()));
        shown[IMMORTAL] = 32;
        assertArrayEquals(new double[]{0.675, 0.32, 0.005}, Arrays.copyOfRange(LootAdvice.shares(shown, 96, java.util.Map.of()), ANCIENT, DIVINE + 1), 1e-9);
        assertEquals(set(ANCIENT, IMMORTAL, DIVINE), LootAdvice.tiers(LootAdvice.shares(shown, 97, java.util.Map.of())));
    }

    @Test
    public void theBasisIsKeptAndHoldsForItsBuildOnly() {
        LootAdvice.Basis b = new LootAdvice.Basis("gear", 97, forge97().basis.gain, new LootPace(0.35, 2, 212, true), "48 opponents");
        LootAdvice.Basis l = LootAdvice.Basis.load(b.save());
        assertArrayEquals(b.gain, l.gain, 0);
        assertEquals(b.pace.describe(), l.pace.describe());
        List<Integer> shown = Arrays.asList(ANCIENT, IMMORTAL, DIVINE);
        assertTrue(l.fits("gear", 97, shown));
        assertFalse(l.fits("gear", 98, shown));
        assertTrue(l.gainsFor("gear", shown));
        assertFalse(l.fits("other gear", 97, shown));
        assertFalse("a rarity not worked out", l.fits("gear", 97, Arrays.asList(ARTIFACT, IMMORTAL)));
        assertNull(LootAdvice.Basis.load(""));
        assertNull(LootAdvice.Basis.load("{\"build\":1}"));
        assertNull(LootAdvice.Basis.load("[torn"));
    }

    /** Issue #46: 1.2.0 kept its advice without a method, and it can be a wrong one. */
    @Test
    public void aBasisWorkedOutInAnOlderWayIsNotUsed() throws Exception {
        String now = new LootAdvice.Basis("gear", 97, forge97().basis.gain, LootPace.builtIn(), "").save();
        org.json.JSONObject older = new org.json.JSONObject(now), old = new org.json.JSONObject(now);
        older.remove("method");
        old.put("method", LootGain.METHOD - 1);
        assertTrue(LootAdvice.Basis.load(now) != null);
        assertNull(LootAdvice.Basis.load(older.toString()));
        assertNull(LootAdvice.Basis.load(old.toString()));
    }

    @Test
    public void theLogLineHasWhatTheAdviceIsMadeOf() {
        String s = forge97(IMMORTAL, DIVINE).describe();
        for (String part : new String[]{"ticked Immortal + Divine, recommended Immortal + Divine", "forge level 97", "Ancient 67.50% 0.0035 pts",
                "Immortal 32.00% 0.0212 pts", "Immortal + Divine 23.93 / 3453", "0.36 s a drop, 2.10 s a Pick One"})
            assertTrue(part + " in " + s, s.contains(part));
    }

    @Test
    public void builtInExampleGearIsNotTheUsers() {
        Build b = Build.defaults();
        assertEquals(Slot.WEAPON, LootAdvice.unread(b));
        for (Slot s : DropModel.FORGE_SLOTS) b.items.put(s, Item.of("Tyrant Helmet", 0, 100).rarity("Ancient"));
        assertNull(LootAdvice.unread(b));
        b.items.remove(Slot.RING);   // an empty slot is a slot nothing was found for yet
        assertNull(LootAdvice.unread(b));
    }

    @Test
    public void howManyTimes() {
        assertEquals("1.2", LootAdvice.times(1.21));
        assertEquals("2", LootAdvice.times(2.04));
        assertEquals("3", LootAdvice.times(2.96));
        assertEquals("100", LootAdvice.times(Double.POSITIVE_INFINITY));
    }
}
