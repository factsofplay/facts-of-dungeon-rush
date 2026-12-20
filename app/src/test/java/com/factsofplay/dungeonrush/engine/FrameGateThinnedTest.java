package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The thinned copy of the frame last looked at, for PickOneRead.match. */
public class FrameGateThinnedTest {
    @Test
    public void theLastLookedFramesPixelsNearestTheirPlace() {
        int w = 64, h = 64;
        FrameGate g = new FrameGate();
        assertEquals("before any look", 0, g.thinned(1, 1));
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = i;
        g.size(w, h);
        for (int y = 0; y < h; y += FrameGate.rowStep()) g.row(y, px, y * w);
        g.look(0, false, false);
        assertEquals(px[8 * w + 10], g.thinned(10, 8));
        assertEquals("nearest kept pixel", px[8 * w + 10], g.thinned(11, 9));
        assertEquals(0, g.thinned(-1, 3));
        assertEquals(0, g.thinned(3, h));
    }
}
