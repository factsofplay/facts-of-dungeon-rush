package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

/** What the app's own overlay covers on the captured frames (issue #8). */
public class OverlayCoverTest {
    private static final boolean[] A = {true, false, false}, B = {false, false, true};

    @Test
    public void cellsCoverTheWholeScreen() {
        assertEquals(159, OverlayCover.cells(1272));
        assertEquals(347, OverlayCover.cells(2772));
        assertEquals(159 * 347 - 1, OverlayCover.cell(1271, 2771, 1272));
        assertEquals(160, OverlayCover.cell(8, 8, 1272));
    }

    @Test
    public void aDrawnCellCoversTheOnesAroundIt() {
        int[] argb = new int[4 * 3];
        assertNull(OverlayCover.around(argb, 4, 3));
        argb[0] = 0x01000000;
        assertArrayEquals(new boolean[]{true, true, false, false, true, true, false, false, false, false, false, false},
                OverlayCover.around(argb, 4, 3));
    }

    @Test
    public void whatWasDrawnBeforeCountsForAMoment() {
        OverlayCover c = new OverlayCover();
        assertNull(c.at(0));
        c.drawn(A, 1000);
        assertSame(A, c.at(1000));
        c.drawn(B, 2000);
        assertArrayEquals(new boolean[]{true, false, true}, c.at(2000 + OverlayCover.LINGER_MS - 1));
        assertSame(B, c.at(2000 + OverlayCover.LINGER_MS));
        c.drawn(null, 2100);                         // within the moment: A was on frames not long ago
        assertArrayEquals(new boolean[]{true, false, true}, c.at(2200));
        assertNull(c.at(2100 + OverlayCover.LINGER_MS));
    }

    @Test
    public void anotherScreenSizeReplacesTheOld() {
        boolean[] turned = {true, true};
        assertSame(turned, OverlayCover.union(A, turned));
    }
}
