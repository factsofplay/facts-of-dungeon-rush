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
