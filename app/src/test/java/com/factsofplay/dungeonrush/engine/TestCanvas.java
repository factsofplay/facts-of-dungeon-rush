package com.factsofplay.dungeonrush.engine;

/**
 * A synthetic screen for the pixel readers: a buffer of 0xRRGGBB filled with one colour, with rectangles, discs and
 * rings painted on it. The readers get it through BadgeSampler.region, as they get a copied frame on the phone.
 */
final class TestCanvas {
    final int w, h;
    final int[] px;

    TestCanvas(int w, int h, int background) {
        this.w = w;
        this.h = h;
        px = new int[w * h];
        java.util.Arrays.fill(px, background);
    }

    static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }

    static int rgb(int[] c) {
        return rgb(c[0], c[1], c[2]);
    }

    /** Fills the rectangle x0..x1, y0..y1 (inclusive, clipped to the screen). */
    TestCanvas rect(int x0, int y0, int x1, int y1, int colour) {
        for (int y = Math.max(0, y0); y <= Math.min(h - 1, y1); y++)
            for (int x = Math.max(0, x0); x <= Math.min(w - 1, x1); x++) px[y * w + x] = colour;
        return this;
    }

    /** Fills the square of half side `half` around (cx, cy). */
    TestCanvas square(int cx, int cy, int half, int colour) {
        return rect(cx - half, cy - half, cx + half, cy + half, colour);
    }

    /** Fills the ring between radius r0 and r1 around (cx, cy); r0 = 0 gives a disc. */
    TestCanvas ring(int cx, int cy, double r0, double r1, int colour) {
        int R = (int) Math.ceil(r1);
        for (int y = cy - R; y <= cy + R; y++)
            for (int x = cx - R; x <= cx + R; x++) {
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                double d = Math.hypot(x - cx, y - cy);
                if (d >= r0 && d <= r1) px[y * w + x] = colour;
            }
        return this;
    }

    BadgeSampler.Pixels pixels() {
        return BadgeSampler.region(px, 0, 0, w, h, w, h);
    }
}
