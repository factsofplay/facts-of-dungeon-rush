package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class TrackerTest {
    static final int W = 600, H = 1200;
    static final PaddleOcr.Config CFG = new PaddleOcr.Config("t", "d", "r", "max", 1600, 8);
    static final String[] CHARS = {"a", "b"};

    /** Text where a pixel is bright red or green (black elsewhere). */
    static PaddleOcr.Runner det(int[] runs, long[] area) {
        return (data, shape, out) -> {
            int hh = (int) shape[2], ww = (int) shape[3], plane = hh * ww;
            out[0] = 1; out[1] = 1; out[2] = hh; out[3] = ww;
            float[] p = new float[plane];
            for (int i = 0; i < plane; i++) p[i] = Math.max(data[i], data[plane + i]) > 0 ? 0.9f : 0;
            runs[0]++;
            area[0] += plane;
            return p;
        };
    }

    /** "a" for a red line, "b" for a green one; counts the lines read. */
    static PaddleOcr.Runner rec(int[] read) {
        return (data, shape, out) -> {
            int n = (int) shape[0], hh = (int) shape[2], ww = (int) shape[3], plane = hh * ww, steps = 4, classes = 4;
            out[0] = n; out[1] = steps; out[2] = classes;
            float[] p = new float[n * steps * classes];
            for (int i = 0; i < n; i++) {
                double r = 0, g = 0;
                for (int k = 0; k < plane; k++) {
                    r += data[i * 3 * plane + k];
                    g += data[i * 3 * plane + plane + k];
                }
                int o = i * steps * classes;
                p[o + (r > g ? 1 : 2)] = 0.99f;
                for (int t = 1; t < steps; t++) p[o + t * classes] = 1;
            }
            read[0] += n;
            return p;
        };
    }

    static int[] frame(int[][] rects) {
        int[] px = new int[W * H];
        Arrays.fill(px, 0xff000000);
        for (int[] r : rects)
            for (int y = r[1]; y < r[3]; y++) for (int x = r[0]; x < r[2]; x++) px[y * W + x] = r[4];
        return px;
    }

    static List<String> texts(PaddleOcr.Result r) {
        List<String> t = new ArrayList<>();
        for (PaddleOcr.Line l : r.lines) t.add(l.text + "@" + l.left() / 10 + "," + l.top() / 10);
        return t;
    }

    static final int RED = 0xffff0000, GREEN = 0xff00ff00;

    @Test
    public void readsOnlyWhatChanged() throws Exception {
        int[][] a = {{50, 100, 250, 140, RED}, {300, 600, 500, 640, RED}, {60, 1000, 260, 1040, GREEN}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        PaddleOcr.Result r = t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("whole", r.mode);
        assertEquals(3, r.lines.size());
        assertEquals(3, read[0]);
        long wholeArea = area[0];

        // the same picture again: no model runs
        r = t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("same", r.mode);
        assertEquals(1, runs[0]);
        assertEquals(3, read[0]);
        assertEquals(3, r.lines.size());

        // the middle line turns green (and longer; a crop like one read before would come from the cache, wherever it
        // is): only it is detected again (on a part of the frame) and read
        int[][] b = {a[0], {300, 600, 520, 640, GREEN}, a[2]};
        area[0] = 0;
        r = t.read(frame(b), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("parts", r.mode);
        assertEquals(1, r.parts);
        assertTrue("part area " + area[0] + " of " + wholeArea, area[0] < wholeArea / 3);
        assertEquals(4, read[0]);
        PaddleOcr.Result full = PaddleOcr.read(frame(b), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS);
        assertEquals(texts(full), texts(r));
        assertEquals("b", r.lines.get(1).text);

        // a new line appears at the bottom, the top one goes
        int[][] c = {b[1], b[2], {100, 1120, 400, 1160, RED}};
        r = t.read(frame(c), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("parts", r.mode);
        full = PaddleOcr.read(frame(c), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS);
        assertEquals(texts(full), texts(r));
        assertEquals(5, read[0]);   // only the new line read
    }

    /** Tiles (TILE, row by row) from row y0 to y1 (frame pixels) left out of a read. */
    static boolean[] ignoredRows(int y0, int y1) {
        int tx = (W + TILE - 1) / TILE, ty = (H + TILE - 1) / TILE;
        boolean[] ig = new boolean[tx * ty];
        for (int j = y0 / TILE; j <= (y1 - 1) / TILE; j++) for (int i = 0; i < tx; i++) ig[j * tx + i] = true;
        return ig;
    }

    static final int TILE = Tracker.TILE;

    /**
     * A frame read without the Tracker (a Pick One by its cards): the lines it holds are of an older frame. The next
     * read leaves no tile out, so no line of that older frame is handed on as this screen's.
     */
    @Test
    public void afterAFrameReadWithoutItNoTileIsLeftOut() throws Exception {
        int[][] before = {{50, 100, 250, 140, RED}, {60, 1000, 260, 1040, GREEN}};
        int[][] now = {{50, 100, 250, 140, GREEN}, {300, 1000, 500, 1040, RED}};
        boolean[] lower = ignoredRows(960, 1088);
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        PaddleOcr.Result full = PaddleOcr.read(frame(now), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS);
        String stale = texts(PaddleOcr.read(frame(before), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS)).get(1);
        String fresh = texts(full).get(1);

        // as before: the tiles left out keep the older frame's line
        Tracker plain = new Tracker();
        plain.read(frame(before), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        PaddleOcr.Result r = plain.read(frame(now), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, lower);
        assertTrue(texts(r).toString(), texts(r).contains(stale) && !texts(r).contains(fresh));

        Tracker t = new Tracker();
        t.read(frame(before), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        t.behind();
        r = t.read(frame(now), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, lower);
        assertEquals(texts(full), texts(r));
        // once read, tiles are left out again
        r = t.read(frame(before), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, lower);
        assertTrue(texts(r).toString(), texts(r).contains(fresh) && !texts(r).contains(stale));
    }

    /** While behind, its state is not kept for coming back; back() to a state kept before brings lines and picture together. */
    @Test
    public void behindItKeepsNothingAndBackSetsItRight() throws Exception {
        int[][] home = {{50, 100, 250, 140, RED}};
        int[][] other = {{50, 100, 250, 140, GREEN}, {60, 1000, 260, 1040, GREEN}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        t.read(frame(home), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        t.keep(Tracker.HOME);
        t.behind();
        t.keep(Tracker.SEEN);
        t.back(Tracker.SEEN);   // nothing kept: still behind
        PaddleOcr.Result r = t.read(frame(other), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, ignoredRows(960, 1088));
        PaddleOcr.Result full = PaddleOcr.read(frame(other), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS);
        assertEquals(texts(full), texts(r));
        t.behind();
        t.back(Tracker.HOME);
        r = t.read(frame(home), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, ignoredRows(960, 1088));
        assertEquals("same", r.mode);
        assertEquals(texts(PaddleOcr.read(frame(home), W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS)), texts(r));
    }

    @Test
    public void aLineRunningOutOfItsPartGrowsThePart() throws Exception {
        // a long line whose left end changes colour: its part (around the changed tiles) cuts the line, grows to hold it
        int[][] a = {{20, 300, 580, 340, RED}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        int[] px = frame(a);
        for (int y = 300; y < 340; y++) for (int x = 20; x < 60; x++) px[y * W + x] = GREEN;
        PaddleOcr.Result r = t.read(px, W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        PaddleOcr.Result full = PaddleOcr.read(px, W, H, CFG, det(new int[1], new long[1]), rec(new int[1]), CHARS);
        assertEquals(texts(full), texts(r));
        assertTrue(r.mode + " " + r.why, r.mode.equals("whole") || r.grown > 0);
    }

    @Test
    public void bigChangesReadTheWholeFrame() throws Exception {
        int[][] a = {{50, 100, 250, 140, RED}};
        Tracker t = new Tracker();
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        int[] px = frame(a);
        for (int i = 0; i < px.length; i += 7) px[i] = 0xff808080;   // noise everywhere
        PaddleOcr.Result r = t.read(px, W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("whole", r.mode);
        assertTrue(r.why, r.why.startsWith("changed parts"));
    }

    @Test
    public void groupsAndMerges() {
        boolean[] ch = new boolean[5 * 4];
        ch[0] = ch[6] = true;        // diagonal neighbours: one group
        ch[4] = true;                // apart
        ch[18] = ch[19] = true;      // a pair
        List<int[]> g = Tracker.groups(ch, 5, 4);
        assertEquals(3, g.size());
        assertEquals("[0, 0, 1, 1]", Arrays.toString(g.get(0)));
        List<int[]> rs = new ArrayList<>(Arrays.asList(new int[]{0, 0, 10, 10}, new int[]{20, 20, 30, 30}, new int[]{5, 5, 25, 25}));
        Tracker.merge(rs);
        assertEquals(1, rs.size());
        assertEquals("[0, 0, 30, 30]", Arrays.toString(rs.get(0)));
    }

    @Test
    public void regionInputIsTheWholeInputAwayFromItsEdges() {
        int w = 1272, h = 2772;
        int[] argb = new int[w * h];
        java.util.Random rnd = new java.util.Random(3);
        for (int i = 0; i < argb.length; i++) argb[i] = 0xff000000 | (((i % w) / 9 * 7919 + (i / w) / 5 * 104729) & 0xffffff) ^ rnd.nextInt(16);
        int[] s = PaddleOcr.detSize(w, h, "max", 1600);
        int dw = s[0], dh = s[1], f = 8;
        float[] whole = PaddleOcr.detInputChroma(argb, w, h, dw, dh, f);
        int[][] parts = {{64, 96, 320, 256}, {0, 0, 192, 128}, {dw - 128, dh - 160, 128, 160}};
        for (int[] p : parts) {
            float[] part = PaddleOcr.detInputRegion(argb, w, h, dw, dh, f, p[0], p[1], p[2], p[3]);
            for (int c = 0; c < 3; c++)
                for (int y = 0; y < p[3]; y++)
                    for (int x = 0; x < p[2]; x++) {
                        int gx = p[0] + x, gy = p[1] + y;
                        boolean nearInnerEdge = (p[0] > 0 && x < f) || (p[1] > 0 && y < f) || (p[0] + p[2] < dw && x >= p[2] - f)
                                || (p[1] + p[3] < dh && y >= p[3] - f);
                        if (nearInnerEdge) continue;
                        float a = whole[c * dw * dh + gy * dw + gx], b = part[c * p[2] * p[3] + y * p[2] + x];
                        if (Float.floatToIntBits(a) != Float.floatToIntBits(b))
                            throw new AssertionError(Arrays.toString(p) + " channel " + c + " at " + x + "," + y + ": " + a + " != " + b);
                    }
        }
    }

    /** FrameGate's tiles to leave out: their lines stay as they were, the rest is read. */
    @Test
    public void ignoredTilesKeepTheirOldLines() throws Exception {
        int[][] a = {{50, 100, 250, 140, RED}, {60, 1000, 260, 1040, RED}};
        int[][] b = {{50, 100, 250, 140, GREEN}, {60, 1000, 260, 1040, GREEN}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        boolean[] ignored = new boolean[10 * 19];
        Arrays.fill(ignored, 0, 5 * 10, true);   // the top
        PaddleOcr.Result r = t.read(frame(b), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, ignored);
        assertEquals("parts", r.mode);
        assertEquals("a", r.lines.get(0).text);
        assertEquals("b", r.lines.get(1).text);
        // nothing else changed: no model runs
        int before = runs[0];
        r = t.read(frame(b), W, H, CFG, det(runs, area), rec(read), CHARS, null, null, ignored);
        assertEquals("same", r.mode);
        assertEquals(before, runs[0]);
        // without leaving them out the old line is found to be old
        r = t.read(frame(b), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("b", r.lines.get(0).text);
    }

    /** A screen kept and gone back to is not read again, and the next change on it is seen. */
    @Test
    public void backToAKeptScreen() throws Exception {
        int[][] a = {{50, 100, 250, 140, RED}, {60, 1000, 260, 1040, RED}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        t.back();                                // nothing kept yet
        t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        t.keep();
        int[] popup = frame(new int[][]{{0, 0, W, H, 0xff000080}, {100, 500, 300, 540, GREEN}});
        assertEquals("whole", t.read(popup, W, H, CFG, det(runs, area), rec(read), CHARS, null, null).mode);
        t.back();
        int before = runs[0];
        PaddleOcr.Result r = t.read(frame(a), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("same", r.mode);
        assertEquals(before, runs[0]);
        assertEquals(2, r.lines.size());
        int[][] b = {a[0], {60, 1000, 280, 1040, GREEN}};
        r = t.read(frame(b), W, H, CFG, det(runs, area), rec(read), CHARS, null, null);
        assertEquals("parts", r.mode);
        assertEquals("b", r.lines.get(1).text);
    }
}
