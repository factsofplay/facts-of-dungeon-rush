package com.factsofplay.dungeonrush.engine;

/**
 * Where the app's own overlay is on the screen, in cells of CELL x CELL pixels, row by row: the captured frames show the
 * overlay too, and it must not look like a change of the game (FrameGate). Written by the thread that draws, read by the
 * one that looks at the frames.
 */
public final class OverlayCover {
    public static final int CELL = 8;
    /** What was drawn before still counts for this long: frames captured before the new drawing may come after it. */
    static final long LINGER_MS = 300;

    private boolean[] now, before;
    private long beforeUntil;

    /** Cells in a row (or a column) of this many pixels. */
    public static int cells(int pixels) {
        return (pixels + CELL - 1) / CELL;
    }

    /** The cell of pixel (x, y) on a screen this wide. */
    public static int cell(int x, int y, int screenW) {
        return y / CELL * cells(screenW) + x / CELL;
    }

    /** The cells with anything drawn (ARGB, one pixel a cell) and the ones around them; null when nothing is drawn. */
    public static boolean[] around(int[] argb, int cols, int rows) {
        boolean[] out = null;
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            if (argb[y * cols + x] >>> 24 == 0) continue;
            if (out == null) out = new boolean[cols * rows];
            for (int j = Math.max(0, y - 1); j <= Math.min(rows - 1, y + 1); j++)
                for (int i = Math.max(0, x - 1); i <= Math.min(cols - 1, x + 1); i++) out[j * cols + i] = true;
        }
        return out;
    }

    /** The overlay was drawn anew and covers these cells; null: nothing. */
    public synchronized void drawn(boolean[] cells, long time) {
        before = union(time < beforeUntil ? before : null, now);
        beforeUntil = time + LINGER_MS;
        now = cells;
    }

    /** The cells that may be covered on a frame taken at this time; null: none. Not to be written to. */
    public synchronized boolean[] at(long time) {
        return time < beforeUntil ? union(before, now) : now;
    }

    /** Null counts as nothing covered; pictures of another size (the screen turned) do not mix: the second counts. */
    static boolean[] union(boolean[] a, boolean[] b) {
        if (a == null || a == b) return b;
        if (b == null) return a;
        if (a.length != b.length) return b;
        boolean[] out = b.clone();
        for (int i = 0; i < out.length; i++) out[i] |= a[i];
        return out;
    }
}
