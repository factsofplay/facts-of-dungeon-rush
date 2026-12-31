package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

/** Forge levels above 100 (issue #53: "Lvl 101" was stored as 1). */
public class ForgeLevelAboveHundredTest {
    /** The XP bar with the level's label right of it, as one box or as several. */
    private static List<PickParser.Box> bar(String... label) {
        List<PickParser.Box> o = new ArrayList<>();
        o.add(new PickParser.Box("14/1.84M(+14)", 504, 1591, 773, 1621));
        int x = 1146;
        for (String w : label) {
            o.add(new PickParser.Box(w, x, 1608, x + 14 * w.length(), 1636));
            x += 14 * w.length() + 5;
        }
        return o;
    }

    private static int[] levels(String... label) {
        ForgeLevelParser.Reading r = ForgeLevelParser.read(bar(label), 1272);
        return r == null ? new int[0] : r.levels;
    }

    private static ForgeLevelParser.Reading read(String... label) {
        return ForgeLevelParser.read(bar(label), 1272);
    }

    /** The frame of 2026-12-30 18:17:33 and the Auto Loot popup twelve seconds later. */
    @Test
    public void recordedScreens() {
        for (boolean words : new boolean[]{false, true}) {
            assertEquals(101, ForgeLevelParser.parse(words ? Fixtures.words("82d9dcbb") : Fixtures.boxes("82d9dcbb"), 1272));
            // the popup's shares are the row built in for 101
            AutoLootParser.Result loot = AutoLootParser.parse(words ? Fixtures.words("55ee5826") : Fixtures.boxes("55ee5826"), null);
            double[] row = new double[DropModel.odds(101).length];
            for (int t = 0; t < row.length; t++) row[t] = Math.max(0, loot.shares[t]);
            assertArrayEquals(DropModel.odds(101), row, 1e-9);
        }
        ForgeLevelParser.Reading r = ForgeLevelParser.read(Fixtures.boxes("82d9dcbb"), 1272);
        assertArrayEquals(new int[]{101}, r.levels);
        assertEquals("Lvl 101", r.raw);
    }

    @Test
    public void everySplit() {
        for (String[] label : new String[][]{{"Lvl", "101"}, {"Lvl101"}, {"Lv", "l101"}, {"LvI101"}, {"Lv1101"}, {"Lv1", "01"}, {"Lv101"}})
            assertArrayEquals(String.join(" + ", label), new int[]{101}, levels(label));
        assertArrayEquals(new int[]{100}, levels("Lvl", "100"));
        assertArrayEquals(new int[]{158}, levels("Lvl", "158"));
        // the l read as a 1, or lost
        assertArrayEquals(new int[]{58, 158}, levels("Lv158"));
        assertArrayEquals(new int[]{58, 158}, levels("Lv1", "58"));
        assertArrayEquals(new int[]{10, 110}, levels("Lv110"));
        assertArrayEquals(new int[]{58}, levels("LvI58"));
        assertArrayEquals(new int[]{1}, levels("Lvl", "1"));
        assertArrayEquals(new int[]{10}, levels("Lv10"));
        assertArrayEquals(new int[0], levels("Lvl", "0"));
        // something else far right on the row does not lengthen the level
        List<PickParser.Box> far = bar("Lvl10");
        far.add(new PickParser.Box("1", 1400, 1608, 1414, 1636));
        assertEquals(10, ForgeLevelParser.parse(far, 1500));
    }

    @Test
    public void dropChancesPopup() {
        List<PickParser.Box> popup = new ArrayList<>(bar("Lvl", "101"));
        popup.add(new PickParser.Box("Level", 514, 648, 666, 691));
        popup.add(new PickParser.Box("101", 684, 648, 756, 691));
        popup.add(new PickParser.Box("Drop", 501, 863, 591, 895));
        popup.add(new PickParser.Box("Chances", 614, 863, 773, 895));
        ForgeLevelParser.Reading r = ForgeLevelParser.read(popup, 1272);
        assertArrayEquals(new int[]{101}, r.levels);
        assertTrue(r.popup);
        assertEquals("Level 101", r.raw);
    }

    private long now = 1_000_000;

    /** What the app would store after each reading, one a second. */
    private int after(ForgeLevelJudge j, int stored, String... label) {
        ForgeLevelJudge.Verdict v = j.take(read(label), stored, now += 1000);
        assertTrue("a stored level is a reading of it", v.level == 0 || v.confirmed);
        return v.level > 0 ? v.level : stored;
    }

    private static ForgeLevelParser.Reading popup(int level, boolean oneTitle) {
        return new ForgeLevelParser.Reading("Level " + level, true, oneTitle, level);
    }

    @Test
    public void levelByLevel() {
        ForgeLevelJudge j = new ForgeLevelJudge();
        int s = after(j, 0, "Lvl", "99");
        assertEquals(99, s);
        assertEquals(100, s = after(j, s, "Lvl", "100"));
        assertEquals(101, s = after(j, s, "Lvl101"));
        assertEquals(102, s = after(j, s, "Lv1102"));
        // several levels while the app was off, still one reading
        assertEquals(105, after(j, s, "LvI105"));
    }

    @Test
    public void theStoredOneHealsAtTheNextReading() {
        for (String[] label : new String[][]{{"Lvl", "101"}, {"Lv1101"}, {"Lv101"}})
            assertEquals(101, after(new ForgeLevelJudge(), 1, label));
        // the forge went up again since
        assertEquals(103, after(new ForgeLevelJudge(), 1, "Lvl", "103"));
        assertEquals(103, after(new ForgeLevelJudge(), 2, "Lvl", "103"));
    }

    /** "Lv158" is 58 or 158: only a small step from the stored level tells. */
    @Test
    public void twoMeaningsStoreOnlyASmallStep() {
        assertEquals(58, after(new ForgeLevelJudge(), 57, "Lv158"));
        assertEquals(158, after(new ForgeLevelJudge(), 157, "Lv158"));
        assertEquals(158, after(new ForgeLevelJudge(), 155, "Lv158"));
        assertEquals(154, after(new ForgeLevelJudge(), 154, "Lv158"));
        assertEquals(115, after(new ForgeLevelJudge(), 114, "Lv115"));
        assertEquals(15, after(new ForgeLevelJudge(), 14, "Lv115"));
        // nothing stored, and a level far from both: never, however often and however long it is read
        for (int stored : new int[]{0, 40, 100}) {
            ForgeLevelJudge j = new ForgeLevelJudge();
            ForgeLevelJudge.Verdict v = j.take(read("Lv1", "58"), stored, 0);
            assertEquals("Forge level not told: 58 or 158, " + (stored == 0 ? "none stored" : "stored " + stored) + " · read from \"Lv1 58\"", v.line);
            for (int i = 1; i < 6; i++) {
                v = j.take(read("Lv1", "58"), stored, i * 100_000L);
                assertEquals(0, v.level);
                assertFalse(v.confirmed);
                assertEquals("said once", "", v.line);
            }
            // the popup settles it for an account with nothing stored; a sure reading of the main screen too
            if (stored == 0) assertEquals(158, j.take(popup(158, false), stored, 600_000).level);
        }
        assertEquals(158, after(new ForgeLevelJudge(), 0, "Lvl", "158"));
    }

    /** Stored 15, read 15 or 115: the level stays, but that is no reading of 15. */
    @Test
    public void twoMeaningsDoNotConfirmTheStoredLevel() {
        ForgeLevelJudge j = new ForgeLevelJudge();
        ForgeLevelJudge.Verdict v = j.take(read("Lv115"), 15, 0);
        assertEquals(0, v.level);
        assertFalse(v.confirmed);
        assertEquals("Forge level not told: 15 or 115, stored 15 · read from \"Lv115\"", v.line);
        // a sure reading in between does not make it news again
        assertTrue(j.take(read("Lvl", "15"), 15, 1000).confirmed);
        assertEquals("", j.take(read("Lv115"), 15, 2000).line);
    }

    /** A second reading counts 30 s after the first, or on the other screen: the same still screen is misread twice. */
    @Test
    public void aLargeChangeWantsALaterReading() {
        ForgeLevelJudge j = new ForgeLevelJudge();
        // a new game account
        ForgeLevelJudge.Verdict v = j.take(read("Lvl", "1"), 101, 0);
        assertEquals(0, v.level);
        assertFalse(v.confirmed);
        assertEquals("Forge level 1 read against the stored 101: kept until a later reading agrees · read from \"Lvl 1\"", v.line);
        for (int ms : new int[]{200, 5000, 29_999}) {
            v = j.take(read("Lvl", "1"), 101, ms);
            assertEquals(ms + " ms later", 0, v.level);
            assertEquals("", v.line);
        }
        assertEquals("since the first one, not the last", 1, j.take(read("Lvl", "1"), 101, 30_000).level);

        // at once on the other screen, either way round
        j = new ForgeLevelJudge();
        assertEquals(0, j.take(read("Lvl", "1"), 101, 0).level);
        assertEquals(1, j.take(popup(1, false), 101, 200).level);
        assertEquals(0, j.take(popup(7, false), 101, 0).level);
        assertEquals(7, j.take(read("Lvl", "7"), 101, 200).level);

        // one stray reading between two good ones is forgotten, two different ones do not add up
        j = new ForgeLevelJudge();
        assertEquals(0, j.take(read("Lvl", "85"), 58, 0).level);
        assertTrue(j.take(read("Lvl", "58"), 58, 1000).confirmed);
        assertEquals(0, j.take(read("Lvl", "85"), 58, 40_000).level);
        assertEquals(0, j.take(read("Lvl", "95"), 58, 80_000).level);
        assertEquals(0, j.take(read("Lvl", "85"), 58, 120_000).level);
    }

    /** The popup's arrows page through other levels: one title alone may be such a page. */
    @Test
    public void onePopupTitleChangesNothingAtOnce() {
        List<PickParser.Box> both = Fixtures.boxes("1be5bfb4"), one = new ArrayList<>();
        assertFalse(ForgeLevelParser.read(both, 1182).oneTitle);
        boolean left = false;
        for (PickParser.Box b : both) if (left || !b.text.startsWith("Level")) one.add(b); else left = true;
        ForgeLevelParser.Reading r = ForgeLevelParser.read(one, 1182);
        assertTrue(r.oneTitle);
        assertEquals(59, r.levels[0]);
        ForgeLevelJudge j = new ForgeLevelJudge();
        assertTrue("it may confirm", j.take(r, 59, 0).confirmed);
        assertEquals("one step up, but one title", 0, j.take(r, 58, 0).level);
        assertEquals(0, j.take(r, 58, 29_000).level);
        assertEquals(59, j.take(r, 58, 31_000).level);
        assertEquals("nothing stored", 0, new ForgeLevelJudge().take(r, 0, 0).level);
        assertEquals("both titles: at once", 59, new ForgeLevelJudge().take(ForgeLevelParser.read(both, 1182), 58, 0).level);
    }

    /** The Auto Loot shares of a level above the table: this phone's own row completes a popup with a tile not read. */
    @Test
    public void sharesUseTheRowsOfThisPhone() {
        double[] shown = new double[ItemMath.TIERS.length];
        java.util.Arrays.fill(shown, -1);
        shown[7] = 37.5;
        shown[8] = 61;
        shown[9] = 1.5;
        Map<Integer, double[]> rows = DropModel.readRows(DropModel.learnRow("", 103, shown));
        shown[7] = -1;
        assertNull("the built-in row of 101 does not agree", LootAdvice.shares(shown, 103, Map.of()));
        assertEquals(0.375, LootAdvice.shares(shown, 103, rows)[7], 1e-9);
    }

    @Test
    public void oddsAboveTheTable() {
        assertArrayEquals(DropModel.RARITY_ODDS[99], DropModel.odds(100), 0);
        assertArrayEquals(new double[]{0, 0, 0, 0, 0, 0, 0, 42.91, 56, 1.09}, DropModel.odds(101), 0);
        assertArrayEquals(DropModel.odds(101), DropModel.odds(103), 0);
        double[] shown = new double[ItemMath.TIERS.length];
        java.util.Arrays.fill(shown, -1);
        shown[7] = 37.5;
        shown[8] = 61;
        // a tile not read: nothing is learnt
        assertNull(DropModel.learnRow("", 102, shown));
        shown[9] = 1.5;
        assertNull("the table has this level", DropModel.learnRow("", 100, shown));
        String saved = DropModel.learnRow("", 103, shown);
        assertNull("nothing new", DropModel.learnRow(saved, 103, shown));
        Map<Integer, double[]> rows = DropModel.readRows(saved);
        assertEquals(61, DropModel.odds(103, rows)[8], 0);
        assertEquals(61, DropModel.odds(110, rows)[8], 0);
        assertArrayEquals(DropModel.odds(101), DropModel.odds(102, rows), 0);
        shown[8] = 60;
        shown[9] = 2.5;
        assertEquals(2, DropModel.readRows(DropModel.learnRow(saved, 104, shown)).size());
    }

    @Test
    public void dropModelAndLookAheadAt101() {
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 101;
        s.forgeKnown = true;
        s.keepTiers = new HashSet<>(java.util.Arrays.asList(8, 9));
        s.keepKnown = true;
        Build b = Build.defaults();
        DropModel.useRead(s, DropModel.readRows(""));
        assertEquals(101, s.oddsLevel);
        s.keptShare = DropModel.keptShare(b, s);
        assertEquals(0.5709, s.keptShare, 1e-9);   // "Kept: 57.09% of drops"
        String text = DropModel.describe(s);
        assertTrue(text, text.contains("57.09% of drops reach Pick One, look-ahead 5000 drops = " + Math.min(Strategy.MAX_PICK_ONES, Math.round(Strategy.HORIZON_DROPS * 0.5709))));
        assertTrue(text, !text.contains("odds of level"));
        Set<Integer> tiers = new HashSet<>();
        Random rng = new Random(1);
        for (int i = 0; i < 4000; i++) tiers.add(DropModel.rollRarity(DropModel.row(s), rng));
        assertEquals(new HashSet<>(java.util.Arrays.asList(7, 8, 9)), tiers);
        assertEquals(200, DropModel.cachedPool(b, s, 200).size());
        s.forgeLevel = 104;
        DropModel.useRead(s, DropModel.readRows(""));
        assertTrue(DropModel.describe(s), DropModel.describe(s).contains("odds of level 101 used (not read for 104)"));
    }
}
