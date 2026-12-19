package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** The log part that tells the "card changed" reads of a Pick One apart (issue #15). */
public class CardChangeTest {
    static final int W = 1272, H = 2772, T = FrameDiff.TILE, TX = (W + T - 1) / T, TY = (H + T - 1) / T;

    private static int[] areas() {
        List<PickParser.Box> b = Fixtures.boxes("07fc5150");
        return CardChange.areas(b, ScreenNeed.cards(b, W, H), W, H, T);
    }

    private static int at(int[] a, int x, int y) {
        return a[y / T * TX + x / T];
    }

    /** A tile at each of these points (frame pixels) changed. */
    private static boolean[] changed(int... xy) {
        boolean[] c = new boolean[TX * TY];
        for (int i = 0; i < xy.length; i += 2) c[xy[i + 1] / T * TX + xy[i] / T] = true;
        return c;
    }

    @Test
    public void tellsTheIconTheTextAndTheButtonOfEachCardApart() {
        int[] a = areas();
        assertEquals(TX * TY, a.length);
        assertEquals(CardChange.ICON, at(a, 300, 1060));                 // left icon, above its "Lvl" label
        assertEquals(CardChange.ICON, at(a, 300, 1120));                 // the label itself
        assertEquals(4 + CardChange.ICON, at(a, 870, 1060));             // right icon
        assertEquals(CardChange.TEXT, at(a, 300, 1350));                 // "Damage 4.80K"
        assertEquals(4 + CardChange.TEXT, at(a, 870, 1260));             // the right item's name
        assertEquals(CardChange.BUTTON, at(a, 300, 1700));                // the button's top
        assertEquals(4 + CardChange.BUTTON, at(a, 870, 1700));
        assertEquals(CardChange.OTHER, at(a, 100, 1630));                // left of the power line
        assertEquals(-1, at(a, 600, 1350));                              // between the cards
        assertEquals(-1, at(a, 300, 300));                               // the battle above
    }

    /** Issue #26, a 1.1.10 report: two Immortal rings, the OCR words of the cards (left top right bottom). */
    private static List<PickParser.Box> immortalRings() {
        String[] w = {
                "Equipped 238 829 430 868", "Found 873 828 1004 864", "Immortal 228 890 432 929", "Immortal 836 890 1040 929",
                "Lvl 267 1111 341 1144", "12 355 1111 394 1144", "Lvl 876 1110 941 1146", "14 964 1110 999 1146",
                "[EXP] 145 1251 281 1295", "Void 308 1253 397 1297", "Ring 425 1255 513 1298",
                "Scarlet 807 1254 960 1295", "Ring 973 1256 1064 1297",
                "Damage 129 1347 291 1382", "70.80K 306 1347 450 1382", "Damage 738 1347 899 1382", "72.60K 905 1347 1057 1382",
                "+25.22% 97 1413 278 1447", "Attack 300 1414 428 1448", "Speed 442 1415 569 1449",
                "+2.07% 716 1411 874 1447", "Health 897 1414 1019 1449", "Regen 1043 1415 1164 1450",
                "+14.12% 132 1471 295 1504", "Double 318 1471 463 1504", "Hit 478 1471 534 1504",
                "+6.38% 715 1471 868 1504", "Attack 890 1471 1024 1504", "Speed 1038 1472 1163 1505",
                "Chance 259 1528 410 1563", "+9.66% 785 1528 937 1561", "Health 969 1528 1094 1561",
                "+3.31% 170 1583 318 1619", "Damage 340 1587 497 1622",
                "+7.83% 153 1641 303 1680", "Mega 327 1641 426 1680", "Crit 450 1641 518 1680", "Chance 257 1699 402 1735",
                "Choose 238 1941 429 1990", "Choose 844 1941 1048 1990"};
        List<PickParser.Box> out = new java.util.ArrayList<>();
        for (String s : w) {
            String[] f = s.split(" ");
            out.add(new PickParser.Box(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4])));
        }
        return out;
    }

    /**
     * The tiles that changed after the verdict on that report's frame (its shot: the animated background of both icons)
     * are all icon tiles, the frame of the icon and its "Lvl" label included; the item's name below is not.
     */
    @Test
    public void theIconIsTheSquareAboveItsLevelLabel() {
        List<PickParser.Box> b = immortalRings();
        int[] a = CardChange.areas(b, ScreenNeed.cards(b, W, H), W, H, T);
        int[][] left = {{192, 1024}, {256, 1024}, {384, 1024}, {192, 1088}, {256, 1088}, {320, 1088}, {384, 1088},
                {192, 960}, {256, 960}, {320, 960}, {384, 960}};
        int[][] right = {{832, 1088}, {896, 1088}, {960, 1088}, {832, 960}, {896, 960}, {960, 960}, {1024, 960},
                {832, 1024}, {960, 1024}, {1024, 1024}};
        for (int[] p : left) assertEquals(p[0] + "," + p[1], CardChange.ICON, at(a, p[0], p[1]));
        for (int[] p : right) assertEquals(p[0] + "," + p[1], 4 + CardChange.ICON, at(a, p[0], p[1]));
        assertEquals(CardChange.ICON, at(a, 360, 1130));                 // the level's digits
        assertEquals(CardChange.TEXT, at(a, 320, 1270));                 // the name
        assertEquals(4 + CardChange.TEXT, at(a, 900, 1270));
        assertEquals(CardChange.OTHER, at(a, 100, 1024));                // the card beside the icon
        boolean[] p = CardChange.pictures(a);
        assertTrue(p[1024 / T * TX + 192 / T]);
        assertEquals(false, p[1270 / T * TX + 320 / T]);
        assertNull(CardChange.pictures(null));
    }

    /** A picture the text reader took for "88" is part of the icon; without a level label the rarity word places it. */
    @Test
    public void theIconWithoutItsLevelLabel() {
        List<PickParser.Box> b = Fixtures.boxes("07fc5150");
        int[] a = CardChange.areas(b, ScreenNeed.cards(b, W, H), W, H, T);
        assertEquals(CardChange.ICON, at(a, 300, 1060));                 // "88"
        assertEquals(CardChange.ICON, at(a, 300, 1160));                 // the icon's lower edge, under the label
        List<PickParser.Box> noLabel = new java.util.ArrayList<>();
        for (PickParser.Box x : b) if (!x.text.startsWith("LvI")) noLabel.add(x);
        a = CardChange.areas(noLabel, ScreenNeed.cards(noLabel, W, H), W, H, T);
        assertEquals(4 + CardChange.ICON, at(a, 870, 1000));
        assertEquals(4 + CardChange.ICON, at(a, 870, 1160));
        assertEquals(4 + CardChange.TEXT, at(a, 870, 1260));
    }

    @Test
    public void noAreasWithoutAPickOne() {
        List<PickParser.Box> b = Fixtures.boxes("07fc5150");
        assertNull(CardChange.areas(b.subList(0, 5), new int[][]{{0, 0, 10, 10}, {10, 0, 20, 10}}, W, H, T));
        assertNull(CardChange.areas(b, null, W, H, T));
    }

    /** The confirming read before the verdict, then one after the app's tap: grouped, with medians and parts. */
    @Test
    public void groupsTheReadsByVerdictAndTap() {
        CardChange c = new CardChange();
        assertEquals("", c.part());
        int[] a = areas();
        for (int k = 0; k < 3; k++) {
            long t0 = k * 10_000;
            c.seen(t0);
            c.read(t0 + 300 + k * 10, a, changed(300, 1060, 870, 1060));     // both icons
            c.verdict(t0 + 700);
            c.tapped(t0 + 1070);
            c.read(t0 + 1100, a, changed(300, 1700, 300, 1350));            // the left button and a text row
        }
        c.seen(40_000);
        c.verdict(40_600);
        c.read(40_900, a, changed(870, 1060));                              // right icon, no tap yet
        c.read(41_000, null, null);
        c.read(41_100, a, changed(600, 300));                               // nothing on the cards
        assertEquals("; card changed reads: before verdict 3 (seen 310 ms ago; left icon 3, right icon 3; icon only 3), "
                + "after verdict 6 (seen 1100, verdict 400 ms ago; 3 after the app's tap, 30 ms; 3 with no tap yet; "
                + "left text 3, left button 3, right icon 1; icon only 1; no card tile 1; cards unknown 1)", c.part());
        c.clear();
        assertEquals("", c.part());
    }

    /** Issue #26: the changes in the icons alone the gate left unread after the verdict are counted in the same part. */
    @Test
    public void countsTheIconChangesLeftUnread() {
        CardChange c = new CardChange();
        c.seen(0);
        c.verdict(500);
        c.leftUnread(900);
        c.leftUnread(1600);
        assertEquals("; card changed reads: after verdict 0 (icon alone, not read 2)", c.part());
        c.seen(10_000);
        c.read(10_300, areas(), changed(300, 1060));
        c.leftUnread(10_310);
        c.verdict(10_700);
        c.read(11_000, areas(), changed(300, 1350));
        assertEquals("; card changed reads: before verdict 1 (seen 300 ms ago; left icon 1; icon only 1; icon alone, not read 1), "
                + "after verdict 1 (seen 1000, verdict 300 ms ago; 1 with no tap yet; left text 1; icon alone, not read 2)", c.part());
        c.clear();
        assertEquals("", c.part());
    }

    @Test
    public void readerStatsCarriesIt() {
        ReaderStats s = new ReaderStats();
        s.cards.seen(0);
        s.cards.read(250, null, null);
        String line = s.line(72, 1000);
        assertTrue(line, line.contains("; card changed reads: before verdict 1 (seen 250 ms ago; cards unknown 1); looking thread:"));
        s.clear();
        assertEquals(false, s.line(72, 1000).contains("card changed reads"));
    }
}
