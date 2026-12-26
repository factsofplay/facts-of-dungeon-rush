package com.factsofplay.dungeonrush.engine;

import java.util.List;

/**
 * Where a popup is over a screen whose lines are kept (issue #37). The game dims what is under a popup to about half and
 * leaves it where it was, so on the frame gate's thinned copies every pixel beyond the popup lies between half of what
 * it was and what it was; the popup's own do not. No position is fixed in the code.
 */
public final class PopupArea {
    /** A pixel darker than this share of what it was (less TOL) is not the dimmed screen (measured: 0.507). */
    static final double DIM = 0.48;
    static final int TOL = 8;
    /** A pixel this much darker than it was shows the dimming; a tile with one, else as it was, is a dimmed one. */
    static final int DARKER = 24;
    /** Share of all tiles that must be dimmed: without a popup nothing is. */
    static final double DIMMED_MIN = 0.08;
    /** The popup's share of the screen's width at least, of its height at least and at most. */
    static final double WIDE_MIN = 0.6, HIGH_MIN = 0.08, HIGH_MAX = 0.5;
    /** Tiles that differ up to this many rows above or below the popup found so far belong to it. */
    static final int NEAR = 1;

    /** {x0, y0, x1, y1} in frame pixels, on tile edges. */
    public final int[] area;
    /** Per tile (Tracker.TILE, row by row): not the kept screen, dimmed or not (a preview that moves; the popup). */
    final boolean[] off;
    final int tx;

    private PopupArea(int[] area, boolean[] off, int tx) {
        this.area = area;
        this.off = off;
        this.tx = tx;
    }

    /** The popup's share of the screen. */
    public double share(int w, int h) {
        return (area[2] - area[0]) * (double) (area[3] - area[1]) / ((double) w * h);
    }

    /** The rectangle (frame pixels) lies beyond the popup and every tile it touches still shows the kept screen. */
    boolean stands(double x0, double y0, double x1, double y1) {
        if (x0 < area[2] && x1 > area[0] && y0 < area[3] && y1 > area[1]) return false;
        int t = Tracker.TILE, ty = off.length / tx;
        for (int j = Math.max(0, (int) y0 / t); j <= Math.min(ty - 1, (int) y1 / t); j++)
            for (int i = Math.max(0, (int) x0 / t); i <= Math.min(tx - 1, (int) x1 / t); i++) if (off[j * tx + i]) return false;
        return true;
    }

    /**
     * @param kept the kept screen's thinned picture (every FrameGate.STEP_X-th pixel of every STEP_Y-th row)
     * @param now the frame's
     * @param keptCover the cells the app's overlay covered on it (OverlayCover), or null; what either covers is not compared
     * @return null when the frame is not the kept screen dimmed with one popup over it
     */
    static PopupArea find(int[] kept, int[] now, boolean[] keptCover, boolean[] nowCover, int w, int h) {
        int t = Tracker.TILE, tx = (w + t - 1) / t, ty = (h + t - 1) / t;
        boolean[] cover = OverlayCover.union(keptCover, nowCover), off = new boolean[tx * ty];
        int cols = (w + FrameGate.STEP_X - 1) / FrameGate.STEP_X, dimmed = 0;
        for (int j = 0; j < ty; j++)
            for (int i = 0; i < tx; i++) {
                boolean dark = false;
                tile:
                for (int y = j * t; y < Math.min(h, (j + 1) * t); y += FrameGate.STEP_Y)
                    for (int x = i * t; x < Math.min(w, (i + 1) * t); x += FrameGate.STEP_X) {
                        int o = y / FrameGate.STEP_Y * cols + x / FrameGate.STEP_X, a = kept[o], b = now[o];
                        if (between(a, b) && !darker(a, b) || cover != null && cover[OverlayCover.cell(x, y, w)]) continue;
                        if (!between(a, b)) {
                            off[j * tx + i] = true;
                            break tile;
                        }
                        dark = true;
                    }
                if (dark && !off[j * tx + i]) dimmed++;
            }
        if (dimmed < DIMMED_MIN * off.length) return null;
        List<int[]> groups = Tracker.groups(off, tx, ty);
        int[] p = null;
        for (int[] g : groups) if (p == null || tiles(g) > tiles(p)) p = g.clone();
        if (p == null) return null;
        for (boolean grown = true; grown; ) {
            grown = false;
            for (int[] g : groups) {
                if (g[1] > p[3] + NEAR || g[3] < p[1] - NEAR) continue;
                int[] u = {Math.min(p[0], g[0]), Math.min(p[1], g[1]), Math.max(p[2], g[2]), Math.max(p[3], g[3])};
                if (tiles(u) == tiles(p)) continue;
                p = u;
                grown = true;
            }
        }
        int[] area = {p[0] * t, p[1] * t, Math.min(w, (p[2] + 1) * t), Math.min(h, (p[3] + 1) * t)};
        if (area[2] - area[0] < WIDE_MIN * w || area[3] - area[1] < HIGH_MIN * h || area[3] - area[1] > HIGH_MAX * h) return null;
        return new PopupArea(area, off, tx);
    }

    private static int tiles(int[] g) {
        return (g[2] - g[0] + 1) * (g[3] - g[1] + 1);
    }

    private static boolean between(int a, int b) {
        for (int s = 0; s <= 16; s += 8) {
            int p = a >> s & 255, q = b >> s & 255;
            if (q > p + TOL || q < DIM * p - TOL) return false;
        }
        return true;
    }

    private static boolean darker(int a, int b) {
        return (a & 255) - (b & 255) > DARKER || (a >> 8 & 255) - (b >> 8 & 255) > DARKER || (a >> 16 & 255) - (b >> 16 & 255) > DARKER;
    }
}
