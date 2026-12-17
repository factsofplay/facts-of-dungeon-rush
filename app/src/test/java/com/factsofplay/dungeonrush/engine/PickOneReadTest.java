package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;

import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

/**
 * FrameGate and Tracker together on a Pick One (issue #15): the fight goes on around the cards and a glow moves on one
 * of them. The second frame, read because a card changed, is read in parts: the cards' own changed tiles, not the
 * fight around them.
 */
public class PickOneReadTest {
    static final int W = 640, H = 1280;
    static final int[][] CARDS = {{64, 512, 320, 1152}, {320, 512, 576, 1152}};
    static final int[][] LINES = {{100, 900, 280, 930}, {380, 900, 540, 930}};

    /**
     * The fight as dark noise (no text for the fake detector) on every other tile above and below the cards: too few
     * tiles for another screen, but over half the frame with the Tracker's margins. A glow inside the left card; red
     * lines on both.
     */
    static int[] frame(long t) {
        Random r = new Random(t);
        int[] p = new int[W * H];
        Arrays.fill(p, 0xff000000);
        int tile = FrameGate.TILE;
        for (int j = 0; j < H / tile; j++)
            for (int i = 0; i < W / tile; i++) {
                if ((i + j) % 2 != 0 || j > 6 && j < 18) continue;
                for (int y = j * tile; y < (j + 1) * tile; y++)
                    for (int x = i * tile; x < (i + 1) * tile; x++) {
                        int c = r.nextInt(100);
                        p[y * W + x] = 0xff000000 | c << 16 | c << 8 | c;
                    }
            }
        fill(p, new int[]{128, 576, 192, 640}, 0xff000000 | r.nextInt(100) << 8);
        for (int[] l : LINES) fill(p, l, TrackerTest.RED);
        return p;
    }

    static void fill(int[] p, int[] r, int c) {
        for (int y = r[1]; y < r[3]; y++) Arrays.fill(p, y * W + r[0], y * W + r[2], c);
    }

    @Test
    public void theSecondFrameIsReadInParts() throws Exception {
        FrameGate g = new FrameGate();
        Tracker tr = new Tracker();
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        long t = 1000;
        int[] px = frame(t);
        assertEquals(Act.READ, look(g, px, t, false));
        PaddleOcr.Result r = tr.read(px, W, H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read),
                TrackerTest.CHARS, null, null, g.ignored());
        assertEquals("whole", r.mode);
        assertEquals(2, r.lines.size());
        g.done(Need.SCREEN, CARDS, null);

        t += 330;
        px = frame(t);
        assertEquals(Act.READ, look(g, px, t, true));
        assertEquals("card changed", g.reason());
        r = tr.read(px, W, H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS,
                null, null, g.ignored());
        assertEquals(r.why, "parts", r.mode);
        assertEquals(2, r.lines.size());
        assertEquals(2, read[0]);                    // the lines were not read again
    }

    static Act look(FrameGate g, int[] px, long t, boolean eager) {
        g.size(W, H);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        return g.look(t, eager, false);
    }
}
