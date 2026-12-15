package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class FrameDiffTest {
    private static void fill(int[] px, int seed) {
        for (int i = 0; i < px.length; i++) px[i] = (int) ((i * 2654435761L + seed) & 0xffffff);
    }

    @Test
    public void countsChangedTilesAndTextOnThem() {
        int w = 256, h = 128;   // 4 x 2 tiles
        FrameDiff d = new FrameDiff();
        int[] a = d.buffer(w, h);
        fill(a, 0);
        assertEquals(-1, d.offer(w, h, null), 1e-9);
        // the same picture: no tile changed
        fill(d.buffer(w, h), 0);
        assertEquals(0, d.offer(w, h, null), 1e-9);
        assertEquals(1, d.identical);
        // within the tolerance: still no tile changed
        int[] b = d.buffer(w, h);
        fill(b, 0);
        for (int i = 0; i < b.length; i++) b[i] = (b[i] & 0xffff00) | Math.max(0, (b[i] & 255) - FrameDiff.TOL);
        assertEquals(0, d.offer(w, h, null), 1e-9);
        assertEquals(2, d.identical);
        // one pixel in the second tile of the top row changes; a word sits in the last tile, away from it
        int[] c = d.buffer(w, h);
        System.arraycopy(b, 0, c, 0, b.length);
        c[10 * w + 70] ^= 0xff0000;
        PickParser.Box far = new PickParser.Box("x", 200, 70, 240, 90);
        assertEquals(1 / 8.0, d.offer(w, h, Collections.singletonList(far)), 1e-9);
        assertEquals(1, d.textUnchanged);
        // a word on the changed tile
        int[] e = d.buffer(w, h);
        System.arraycopy(c, 0, e, 0, c.length);
        e[10 * w + 70] ^= 0xff0000;
        PickParser.Box near = new PickParser.Box("y", 60, 5, 100, 20);
        assertEquals(1 / 8.0, d.offer(w, h, Arrays.asList(far, near)), 1e-9);
        assertEquals(1, d.textUnchanged);
        assertEquals(1, d.textShare[FrameDiff.bucket(50)]);
        assertEquals(4, d.compared);
    }

    @Test
    public void aNewSizeStartsOver() {
        FrameDiff d = new FrameDiff();
        fill(d.buffer(64, 64), 1);
        d.offer(64, 64, null);
        fill(d.buffer(128, 64), 1);
        assertEquals(-1, d.offer(128, 64, null), 1e-9);
        assertEquals(0, d.compared);
    }
}
