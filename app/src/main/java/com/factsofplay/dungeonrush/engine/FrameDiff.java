package com.factsofplay.dungeonrush.engine;

import java.util.List;

/**
 * Test build: how much of the screen changes from one captured frame to the next, to judge what skipping work on
 * unchanged parts would save (PP-OCR's detection costs about 270 ms on every frame, cached lines or not).
 *
 * The frame is cut into TILE x TILE tiles; a tile has changed when one of its pixels differs from the frame before
 * by more than TOL in a channel (as RecCache's tolerance). Per frame it counts the changed tiles and the text boxes
 * (ML Kit's words) touching a changed tile: a frame whose text boxes all sit on unchanged tiles could keep its whole
 * reading, one with few changed tiles could run detection on those alone.
 */
public final class FrameDiff {
    public static final int TILE = 64;
    public static final int TOL = 16;
    /** Upper bounds (exclusive, in %) of the buckets the shares are counted in; the last takes the rest. */
    static final int[] BUCKETS = {1, 5, 25, 50, 101};

    private int[] prev, cur;
    private int pw, ph;
    public long frames, compared;
    /** Frames with no changed tile at all. */
    public long identical;
    /** Frames with changed tiles but no text box on any of them. */
    public long textUnchanged;
    public final long[] tileShare = new long[BUCKETS.length], textShare = new long[BUCKETS.length];

    /** A buffer for the next frame's pixels (w x h); hand it back filled to offer(). */
    public int[] buffer(int w, int h) {
        if (cur == null || cur.length != w * h) cur = new int[w * h];
        return cur;
    }

    /**
     * The frame in buffer(w, h) against the one before; boxes (may be null) in the frame's pixels. Returns the
     * changed tiles' share (0..1), or -1 for the first frame or a new size.
     */
    public double offer(int w, int h, List<PickParser.Box> boxes) {
        frames++;
        int[] px = cur;
        double share = -1;
        if (prev != null && pw == w && ph == h) {
            int tx = (w + TILE - 1) / TILE, ty = (h + TILE - 1) / TILE;
            boolean[] changed = changedTiles(prev, px, w, h);
            int n = 0;
            for (boolean b : changed) if (b) n++;
            compared++;
            share = n / (double) (tx * ty);
            int textN = 0, textAll = 0;
            if (boxes != null) {
                for (PickParser.Box b : boxes) {
                    textAll++;
                    if (touches(changed, tx, ty, b)) textN++;
                }
            }
            if (n == 0) identical++;
            else if (textN == 0) textUnchanged++;
            tileShare[bucket(100.0 * share)]++;
            textShare[bucket(textAll == 0 ? 0 : 100.0 * textN / textAll)]++;
        }
        // this frame becomes the one before; the old buffer is reused for the next
        int[] t = prev;
        prev = px;
        cur = t != null && t.length == w * h ? t : null;
        pw = w;
        ph = h;
        return share;
    }

    static boolean[] changedTiles(int[] a, int[] b, int w, int h) {
        return changedTiles(a, b, w, h, TILE);
    }

    /** Which TILE x TILE tiles (tile = tile's side) of b differ from a's (row by row). */
    static boolean[] changedTiles(int[] a, int[] b, int w, int h, int TILE) {
        int tx = (w + TILE - 1) / TILE, ty = (h + TILE - 1) / TILE;
        boolean[] changed = new boolean[tx * ty];
        java.util.stream.IntStream.range(0, ty).parallel().forEach(j -> {
            for (int i = 0; i < tx; i++) {
                int x0 = i * TILE, x1 = Math.min(w, x0 + TILE), y1 = Math.min(h, (j + 1) * TILE);
                tile:
                for (int y = j * TILE; y < y1; y++) {
                    int o = y * w;
                    for (int x = x0; x < x1; x++) {
                        int p = a[o + x], q = b[o + x];
                        if (p != q && (Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) > TOL
                                || Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)) > TOL || Math.abs((p & 255) - (q & 255)) > TOL)) {
                            changed[j * tx + i] = true;
                            break tile;
                        }
                    }
                }
            }
        });
        return changed;
    }

    private static boolean touches(boolean[] changed, int tx, int ty, PickParser.Box b) {
        int i0 = Math.max(0, b.l / TILE), i1 = Math.min(tx - 1, Math.max(b.l, b.r - 1) / TILE);
        int j0 = Math.max(0, b.t / TILE), j1 = Math.min(ty - 1, Math.max(b.t, b.b - 1) / TILE);
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) if (changed[j * tx + i]) return true;
        return false;
    }

    static int bucket(double pct) {
        for (int i = 0; i < BUCKETS.length; i++) if (pct < BUCKETS[i]) return i;
        return BUCKETS.length - 1;
    }

    /** One line for the log: the counts so far. */
    public String describe() {
        StringBuilder s = new StringBuilder();
        s.append(compared).append(" frame pairs: ").append(identical).append(" identical, ").append(textUnchanged)
                .append(" changed only away from text; changed tiles ").append(buckets(tileShare))
                .append("; text boxes on changed tiles ").append(buckets(textShare));
        return s.toString();
    }

    private static String buckets(long[] n) {
        StringBuilder s = new StringBuilder();
        int lo = 0;
        for (int i = 0; i < BUCKETS.length; i++) {
            if (s.length() > 0) s.append(", ");
            s.append(i == 0 ? "<" + BUCKETS[0] + "%" : i == BUCKETS.length - 1 ? ">=" + lo + "%" : lo + "-" + BUCKETS[i] + "%")
                    .append(' ').append(n[i]);
            lo = BUCKETS[i];
        }
        return s.toString();
    }
}
