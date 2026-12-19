package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * PP-OCR's detection input built in two passes equals the step-by-step build. Apart from PaddleOcrTest because it is
 * one of the slowest cases: Gradle gives each test JVM whole classes in turn, and a class holding several slow cases
 * keeps one JVM busy while the others wait.
 */
public class OcrInputPassesTest {

    @Test
    public void detectionInputInTwoPassesIsTheSameAsStepByStep() {
        java.util.Random rnd = new java.util.Random(7);
        int[][] sizes = {{127, 277, 64, 128}, {300, 200, 160, 96}, {1272, 2772, 736, 1600}, {50, 90, 32, 64}};
        for (int[] sz : sizes) {
            int w = sz[0], h = sz[1], dw = sz[2], dh = sz[3];
            int[] argb = new int[w * h];
            // blocks of colour with noise, as a screen: sharp coloured edges for the colour averaging to work on
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int base = ((x / 13) * 977 + (y / 7) * 3571) * 2654435 & 0xffffff;
                    argb[y * w + x] = 0xff000000 | (base ^ (rnd.nextInt(32) * 0x010101));
                }
            for (int f : new int[]{2, 4, 8, 16, 64}) {
                float[] a = PaddleOcr.detInputSteps(argb, w, h, dw, dh, f), b = PaddleOcr.detInputChroma(argb, w, h, dw, dh, f);
                assertEquals(a.length, b.length);
                for (int i = 0; i < a.length; i++)
                    if (Float.floatToIntBits(a[i]) != Float.floatToIntBits(b[i]))
                        throw new AssertionError(w + "x" + h + " -> " + dw + "x" + dh + ", blocks " + f + ": value " + i + " " + a[i] + " != " + b[i]);
            }
        }
    }
}
