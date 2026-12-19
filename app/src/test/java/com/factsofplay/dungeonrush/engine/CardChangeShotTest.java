package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/**
 * Issue #23: a "card changed" read after the verdict and before the app's tap keeps its frame now and then, with the
 * changed card tiles, so that the next report shows what moved there.
 */
public class CardChangeShotTest {
    static final int W = 256, T = 64, TX = 4, TY = 4;

    /** The left card's icon in tile (0, 1), its text in (0, 2); the right card's icon in (2, 1). */
    static int[] areas() {
        int[] a = new int[TX * TY];
        java.util.Arrays.fill(a, -1);
        a[TX + 0] = CardChange.ICON;
        a[2 * TX + 0] = CardChange.TEXT;
        a[TX + 2] = 4 + CardChange.ICON;
        return a;
    }

    static boolean[] changed(int... tiles) {
        boolean[] c = new boolean[TX * TY];
        for (int i : tiles) c[i] = true;
        return c;
    }

    /** The overlay covers the cell at (x, y). */
    static boolean[] cover(int x, int y) {
        boolean[] c = new boolean[OverlayCover.cells(W) * OverlayCover.cells(TY * T)];
        c[OverlayCover.cell(x, y, W)] = true;
        return c;
    }

    @Test
    public void keepsOneFrameAfterTheVerdictWithItsChangedTiles() {
        CardChange c = new CardChange();
        c.seen(1000);
        boolean[] ch = changed(TX, TX + 2, 2 * TX, 3);   // tile 3 is off the cards
        assertNull(c.shotWhy(1088, areas(), ch, null, T, W));                    // before the verdict
        c.verdict(1600);
        assertEquals("Pick One card changed after the verdict, no tap yet: verdict 300 ms ago, seen 900 ms ago; changed card tiles"
                + " (64 px, x,y; * the overlay covered part of it): left icon 0,64; left text 0,128*; right icon 128,64",
                c.shotWhy(1900, areas(), ch, cover(40, 150), T, W));
        c.shotKept(1900);
        c.seen(3000);
        c.verdict(3500);
        assertNull(c.shotWhy(3800, areas(), ch, null, T, W));                    // one in SHOT_GAP_MS
        c.seen(1900 + CardChange.SHOT_GAP_MS);
        c.verdict(2000 + CardChange.SHOT_GAP_MS);
        assertEquals(true, c.shotWhy(2300 + CardChange.SHOT_GAP_MS, areas(), ch, null, T, W) != null);
        c.tapped(2400 + CardChange.SHOT_GAP_MS);
        assertNull(c.shotWhy(2500 + CardChange.SHOT_GAP_MS, areas(), ch, null, T, W));   // after the app's tap
    }

    @Test
    public void nothingToKeepWithoutChangedCardTiles() {
        CardChange c = new CardChange();
        c.seen(1000);
        c.verdict(1500);
        assertNull(c.shotWhy(1800, areas(), changed(3), null, T, W));
        assertNull(c.shotWhy(1800, null, changed(3), null, T, W));
        assertNull(c.shotWhy(1800, areas(), new boolean[3], null, T, W));
    }
}
