package com.factsofplay.dungeonrush.engine;

/** Sizes for a photo added to a bug report: its long edge at most {@link #MAX_EDGE} pixels, the shape kept. */
public final class PhotoScale {
    private PhotoScale() {}

    public static final int MAX_EDGE = 1920, JPEG_QUALITY = 85;

    /** The size to save it at: as it is when its long edge fits, else scaled down so the long edge is maxEdge. */
    public static int[] target(int w, int h, int maxEdge) {
        int edge = Math.max(w, h);
        if (w <= 0 || h <= 0 || edge <= maxEdge) return new int[]{w, h};
        double k = maxEdge / (double) edge;
        return new int[]{Math.max(1, (int) Math.round(w * k)), Math.max(1, (int) Math.round(h * k))};
    }

    /**
     * BitmapFactory's inSampleSize: the largest power of two that keeps the decoded long edge at least maxEdge, so
     * a 12 MP photo is not decoded at full size before the exact scaling.
     */
    public static int sampleSize(int w, int h, int maxEdge) {
        int edge = Math.max(w, h), s = 1;
        while (edge / (s * 2) >= maxEdge) s *= 2;
        return s;
    }
}
