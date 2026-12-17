package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** The PP-OCR steps that do not need a model (the models themselves were checked on the 55 desktop screenshots). */
public class PaddleOcrTest {

    @Test
    public void detectionInputIsSizedAsRapidocr() {
        // the maintainer's screen, the longer side limited to 960: 2772 -> 960, 1272 -> 440 -> 448 (multiples of 32)
        assertArrayEquals(new int[]{448, 960}, PaddleOcr.detSize(1272, 2772, "max", 960));
        // "min" 736: a big screen keeps its size, rounded to multiples of 32
        assertArrayEquals(new int[]{1280, 2784}, PaddleOcr.detSize(1272, 2772, "min", 736));
        // a small image grows until its shorter side is 736
        assertArrayEquals(new int[]{736, 1472}, PaddleOcr.detSize(368, 736, "min", 736));
    }

    @Test
    public void oneTextBlockGivesOneGrownBox() {
        // a 100 x 50 probability map, text at x 20..59, y 10..19; the frame is twice as big
        int pw = 100, ph = 50;
        float[] pred = new float[pw * ph];
        for (int y = 10; y < 20; y++) for (int x = 20; x < 60; x++) pred[y * pw + x] = 0.9f;
        List<float[]> boxes = PaddleOcr.boxes(pred, pw, ph, 200, 100);
        assertEquals(1, boxes.size());
        // after the 2x2 dilation the block is x 20..60, y 10..20 (40 x 10); unclip 400 * 1.6 / 100 = 6.4 on each side
        assertArrayEquals(new float[]{27, 7, 133, 7, 133, 53, 27, 53}, boxes.get(0), 0.01f);
    }

    @Test
    public void weakAndTinyBlocksAreDropped() {
        int pw = 100, ph = 50;
        float[] pred = new float[pw * ph];
        for (int y = 10; y < 20; y++) for (int x = 20; x < 60; x++) pred[y * pw + x] = 0.35f;   // score under 0.5
        for (int y = 30; y < 31; y++) for (int x = 20; x < 60; x++) pred[y * pw + x] = 0.9f;    // 1 pixel high
        assertTrue(PaddleOcr.boxes(pred, pw, ph, 100, 50).isEmpty());
    }

    @Test
    public void boxesAreSortedTopToBottomThenLeftToRight() {
        int pw = 200, ph = 60;
        float[] pred = new float[pw * ph];
        // two blocks on one line (the right one 3 px higher) and one below
        for (int y = 13; y < 23; y++) for (int x = 120; x < 170; x++) pred[y * pw + x] = 0.9f;
        for (int y = 16; y < 26; y++) for (int x = 20; x < 70; x++) pred[y * pw + x] = 0.9f;
        for (int y = 40; y < 50; y++) for (int x = 20; x < 70; x++) pred[y * pw + x] = 0.9f;
        List<float[]> b = PaddleOcr.boxes(pred, pw, ph, pw, ph);
        assertEquals(3, b.size());
        assertTrue(b.get(0)[0] < b.get(1)[0]);
        assertTrue(b.get(2)[1] > b.get(1)[1]);
    }

    @Test
    public void rotatedRectangleIsFoundExactly() {
        // the corners of a 40 x 10 rectangle turned by 30 degrees
        double a = Math.toRadians(30), c = Math.cos(a), s = Math.sin(a);
        List<double[]> pts = new java.util.ArrayList<>();
        for (double[] p : new double[][]{{-20, -5}, {20, -5}, {20, 5}, {-20, 5}, {0, 0}, {10, 2}})
            pts.add(new double[]{100 + p[0] * c - p[1] * s, 50 + p[0] * s + p[1] * c});
        PaddleOcr.Rect r = PaddleOcr.minAreaRect(pts);
        assertEquals(400, r.w * r.h, 1e-6);
        assertEquals(10, Math.min(r.w, r.h), 1e-6);
        assertEquals(100, r.cx, 1e-6);
        assertEquals(50, r.cy, 1e-6);
    }

    @Test
    public void ctcDropsBlanksAndRepeatsAndEndsWithASpace() {
        String[] chars = {"a", "b"};   // classes: 0 blank, 1 a, 2 b, 3 space
        int[] best = {1, 1, 0, 1, 2, 3};
        float[] p = new float[best.length * 4];
        for (int t = 0; t < best.length; t++) {
            Arrays.fill(p, t * 4, t * 4 + 4, 0.05f);
            p[t * 4 + best[t]] = 0.8f;
        }
        PaddleOcr.Line l = PaddleOcr.decode(p, 0, best.length, 4, chars, new float[8]);
        assertEquals("aab ", l.text);
        assertEquals(4, l.chars);
        assertEquals(0.8f, l.score, 1e-6);
        // rapidocr's score adds one zero to the mean: one sure character never reaches 0.5
        assertEquals(0.8f * 4 / 5, l.rapid(), 1e-6);
    }

    @Test
    public void dictionaryKeepsSpacesAndDropsOnlyTheLastBreak() {
        assertArrayEquals(new String[]{"a", " ", "b"}, PaddleOcr.dict("a\n \nb\n"));
        assertArrayEquals(new String[]{"a", "b"}, PaddleOcr.dict("a\r\nb"));
    }

    @Test
    public void straightCropCopiesThePixels() {
        int w = 10, h = 6;
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xff000000 | (i * 4);
        PaddleOcr.Crop c = PaddleOcr.crop(px, w, h, new float[]{2, 1, 8, 1, 8, 4, 2, 4});
        assertEquals(6, c.w);
        assertEquals(3, c.h);
        for (int y = 0; y < 3; y++)
            for (int x = 0; x < 6; x++) assertEquals(px[(y + 1) * w + x + 2] & 0xffffff, c.rgb[y * 6 + x]);
    }

    @Test
    public void straightCropCopyMatchesTheBicubicWarp() {
        int w = 40, h = 30;
        int[] px = new int[w * h];
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < px.length; i++) px[i] = 0xff000000 | rnd.nextInt(0x1000000);
        // inside, and running off the right / bottom edge (edges replicated)
        for (float[] q : new float[][]{{5, 4, 25, 4, 25, 14, 5, 14}, {30, 20, 45, 20, 45, 34, 30, 34}}) {
            int cw = (int) (q[2] - q[0]), ch = (int) (q[7] - q[1]);
            PaddleOcr.Crop fast = PaddleOcr.crop(px, w, h, q), slow = PaddleOcr.warp(px, w, h, q, cw, ch);
            assertEquals(slow.w, fast.w);
            assertEquals(slow.h, fast.h);
            assertArrayEquals(slow.rgb, fast.rgb);
        }
    }

    private static List<PickParser.Box> screen(String... texts) {
        List<PickParser.Box> l = new java.util.ArrayList<>();
        int y = 100;
        for (String t : texts) { l.add(new PickParser.Box(t, 100, y, 600, y + 40)); y += 60; }
        return l;
    }

    @Test
    public void stageFightsAreSkippedButPopupsOverThemAreNot() {
        Ui.screen(1272, 2772);
        // as ML Kit read them on the maintainer's phone (v211): "OverkilI", "Overkil"
        assertTrue(PaddleOcr.stageFightOnly(screen("mloqr", "19.76T", "OverkilI", "Stage", "67", "AUTO ON")));
        assertTrue(PaddleOcr.stageFightOnly(screen("mloqr", "Overkil Stage 64", "You lost the battle!")));
        // Pick One, Auto Loot and a profile open over the fight: kept
        assertTrue(!PaddleOcr.stageFightOnly(screen("Equipped", "Immortal", "The other item will be sold", "Overkil Stage 64")));
        assertTrue(!PaddleOcr.stageFightOnly(screen("Artifact", "Tap rarities to keep.", "OverkilI Stage 64", "Auto Loot")));
        assertTrue(!PaddleOcr.stageFightOnly(screen("Block", "Report", "OverkilI Stage 66")));
        // no fight
        assertTrue(!PaddleOcr.stageFightOnly(screen("Choose an Opponent", "Challenge tickets are replenished in 1h 16m!")));
    }

    @Test
    public void liveSetting() {
        PaddleOcr.Config c = PaddleOcr.LIVE;
        assertEquals("t1600_reread98_c8_ram_pin_b1_t2_p2x1_ns", c.id);
        assertEquals("v6t_det", c.det);
        assertEquals("v6t_rec_am", c.rec);
        assertEquals("v6s_rec_am", c.rec2);
        assertEquals(0.98, c.reread, 1e-9);
        assertEquals("max", c.limitType);
        assertEquals(1600, c.side);
        assertEquals(8, c.chroma);
        assertEquals(2, c.threads);
        assertEquals(1, c.batch);
        assertEquals(2, c.workers);
        assertEquals(1, c.recThreads);
        assertEquals(1, c.detSplit);
        assertTrue(c.pinned && !c.spin && !c.xnnDet && !c.xnnRec && !c.warm && !c.tracked && !c.profile);
        assertEquals("v6s_rec", PaddleOcr.dictOf("v6s_rec_am"));
        assertEquals("v6t_rec", PaddleOcr.dictOf("v6t_rec"));
        // every model of the setting, and their dictionaries, are in the app's assets
        java.io.File assets = new java.io.File(System.getProperty("user.dir").replaceAll("/src/test.*", "") + "/src/main/assets/ocr");
        if (assets.isDirectory()) {
            for (String m : new String[]{c.det, c.rec, c.rec2})
                assertTrue("asset " + m, new java.io.File(assets, m + ".ort").exists() || new java.io.File(assets, m + ".onnx").exists());
            for (String m : new String[]{c.rec, c.rec2}) assertTrue(new java.io.File(assets, PaddleOcr.dictOf(m) + ".txt").exists());
        }
    }

    /** A detection map with two text blocks, and readers answering one letter at a fixed probability. */
    private static PaddleOcr.Runner blocks() {
        return (data, shape, out) -> {
            int h = (int) shape[2], w = (int) shape[3];
            out[0] = 1; out[1] = 1; out[2] = h; out[3] = w;
            float[] p = new float[h * w];
            for (int y = 8; y < 24; y++) for (int x = 10; x < 60; x++) p[y * w + x] = 1;
            for (int y = 40; y < 56; y++) for (int x = 10; x < 120; x++) p[y * w + x] = 1;
            return p;
        };
    }

    private static PaddleOcr.Runner letter(int cls, float prob) {
        return (data, shape, out) -> {
            int n = (int) shape[0], steps = 4, classes = 4;   // blank, "a", "b", space
            out[0] = n; out[1] = steps; out[2] = classes;
            float[] p = new float[n * steps * classes];
            for (int i = 0; i < n; i++) {
                int o = i * steps * classes;
                p[o + cls] = prob;
                p[o + 0] = (1 - prob) / 2;
                for (int t = 1; t < steps; t++) p[o + t * classes] = 1;   // blank after the first step
            }
            return p;
        };
    }

    @Test
    public void unsureLinesAreReadAgainBySecondReader() throws Exception {
        int w = 128, h = 64;
        int[] argb = new int[w * h];
        Arrays.fill(argb, 0xffffffff);
        String[] chars = {"a", "b"};
        PaddleOcr.Config mix = new PaddleOcr.Config("t", "d", "r", "max", 128, 0, "r2", 0.98, false, false);
        // the first reader is unsure (0.6): both lines are read again, the second reader's "b" stays
        PaddleOcr.Result r = PaddleOcr.read(argb, w, h, mix, blocks(), letter(1, 0.6f), chars, letter(2, 0.99f), chars);
        assertEquals(2, r.boxes);
        assertEquals(2, r.reread);
        for (PaddleOcr.Line l : r.lines) assertEquals("b", l.text);
        // the first reader is sure (0.99): nothing is read again
        r = PaddleOcr.read(argb, w, h, mix, blocks(), letter(1, 0.99f), chars, letter(2, 0.99f), chars);
        assertEquals(0, r.reread);
        for (PaddleOcr.Line l : r.lines) assertEquals("a", l.text);
        // without a second reader the setting reads as before
        r = PaddleOcr.read(argb, w, h, new PaddleOcr.Config("t", "d", "r", "max", 128), blocks(), letter(1, 0.6f), chars);
        assertEquals(0, r.reread);
        for (PaddleOcr.Line l : r.lines) assertEquals("a", l.text);
    }

    @Test
    public void unchangedLinesAreTakenFromTheFrameBefore() throws Exception {
        int w = 128, h = 64;
        int[] argb = new int[w * h];
        for (int i = 0; i < argb.length; i++) argb[i] = 0xff000000 | (i * 2654435761L % 0xffffff == 0 ? 0 : (int) (i * 2654435761L % 0xffffff));
        String[] chars = {"a", "b"};
        PaddleOcr.Config cfg = new PaddleOcr.Config("t", "d", "r", "max", 128, 0, "r2", 0.98, false, false);
        PaddleOcr.RecCache cache = new PaddleOcr.RecCache();
        int[] read = new int[2];
        // first frame: both lines read (and both read again: the first reader is unsure)
        PaddleOcr.Result r = PaddleOcr.read(argb, w, h, cfg, blocks(), counted(letter(1, 0.6f), read, 0), chars,
                counted(letter(2, 0.99f), read, 1), chars, cache);
        assertEquals(0, r.cached);
        assertEquals(2, read[0]);
        assertEquals(2, read[1]);
        // the same frame again: nothing read, the lines (with the second reader's text) come from the cache
        r = PaddleOcr.read(argb.clone(), w, h, cfg, blocks(), counted(letter(1, 0.6f), read, 0), chars,
                counted(letter(2, 0.99f), read, 1), chars, cache);
        assertEquals(2, r.cached);
        assertEquals(2, read[0]);
        assertEquals(2, read[1]);
        for (PaddleOcr.Line l : r.lines) assertEquals("b", l.text);
        // a small brightness change behind the text (within the tolerance) still counts as the same line
        int[] shimmer = argb.clone();
        for (int i = 0; i < shimmer.length; i++) {
            int p = shimmer[i], c = Math.min(255, (p & 255) + 10);
            shimmer[i] = (p & 0xffffff00) | c;
        }
        r = PaddleOcr.read(shimmer, w, h, cfg, blocks(), counted(letter(1, 0.6f), read, 0), chars,
                counted(letter(2, 0.99f), read, 1), chars, cache);
        assertEquals(2, r.cached);
        // one changed character in the lower line: that line is read again, the upper one is not
        int[] changed = shimmer.clone();
        for (int y = 44; y < 52; y++) for (int x = 60; x < 66; x++) changed[y * w + x] = 0xffffffff;
        r = PaddleOcr.read(changed, w, h, cfg, blocks(), counted(letter(1, 0.99f), read, 0), chars,
                counted(letter(2, 0.99f), read, 1), chars, cache);
        assertEquals(1, r.cached);
        assertEquals(3, read[0]);
        assertEquals(2, read[1]);   // sure now: not read again
        assertEquals("b", r.lines.get(0).text);
        assertEquals("a", r.lines.get(1).text);
    }

    /** The runner, counting the lines it reads into n[k]. */
    private static PaddleOcr.Runner counted(PaddleOcr.Runner run, int[] n, int k) {
        return (data, shape, out) -> {
            n[k] += (int) shape[0];
            return run.run(data, shape, out);
        };
    }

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

    @Test
    public void bestPerStepDecodesAsTheFullOutput() {
        java.util.Random rnd = new java.util.Random(5);
        String[] chars = {"a", "b", "c", "d"};
        int steps = 30, classes = chars.length + 2;
        for (int run = 0; run < 50; run++) {
            float[] p = new float[steps * classes], best = new float[steps * 2];
            for (int t = 0; t < steps; t++) {
                int top = rnd.nextInt(classes);
                for (int k = 0; k < classes; k++) p[t * classes + k] = k == top ? 0.5f + rnd.nextFloat() / 2 : rnd.nextFloat() / 4;
                if (rnd.nextInt(10) == 0) p[t * classes + (top + 1) % classes] = p[t * classes + top];   // a tie
                int bi = 0;
                for (int k = 1; k < classes; k++) if (p[t * classes + k] > p[t * classes + bi]) bi = k;
                best[2 * t] = bi;
                best[2 * t + 1] = p[t * classes + bi];
            }
            PaddleOcr.Line a = PaddleOcr.decode(p, 0, steps, classes, chars, null), b = PaddleOcr.decodeBest(best, 0, steps, chars, null);
            assertEquals(a.text, b.text);
            assertEquals(a.score, b.score, 0);
            assertEquals(a.chars, b.chars);
        }
    }

    @Test
    public void aPoolOfReadersReadsAsOneReader() throws Exception {
        int w = 128, h = 64;
        int[] argb = new int[w * h];
        Arrays.fill(argb, 0xffffffff);
        String[] chars = {"a", "b"};
        PaddleOcr.Config cfg = new PaddleOcr.Config("t", "d", "r", "max", 128, 0, "r2", 0.98, false, false);
        PaddleOcr.Result one = PaddleOcr.read(argb, w, h, cfg, blocks(), letter(1, 0.6f), chars, letter(2, 0.99f), chars);
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            for (int batch : new int[]{1, 2, 6}) {
                PaddleOcr.Pool p1 = new PaddleOcr.Pool(new PaddleOcr.Runner[]{letter(1, 0.6f), letter(1, 0.6f), letter(1, 0.6f)}, batch, ex);
                PaddleOcr.Pool p2 = new PaddleOcr.Pool(new PaddleOcr.Runner[]{letter(2, 0.99f), letter(2, 0.99f), letter(2, 0.99f)}, batch, ex);
                PaddleOcr.Result r = PaddleOcr.read(argb, w, h, cfg, blocks(), p1, chars, p2, chars);
                assertEquals(one.lines.size(), r.lines.size());
                for (int i = 0; i < r.lines.size(); i++) {
                    assertEquals(one.lines.get(i).text, r.lines.get(i).text);
                    assertEquals(one.lines.get(i).score, r.lines.get(i).score, 0);
                }
                assertEquals(one.reread, r.reread);
            }
        } finally {
            ex.shutdown();
        }
    }

    @Test
    public void chromaKeepsGreyAndFlatColours() {
        int w = 32, h = 16;
        int[] grey = new int[w * h], flat = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            int v = (i * 7) % 256;
            grey[i] = (v << 16) | (v << 8) | v;
            flat[i] = 0x3c8ad2;
        }
        int[] g = PaddleOcr.chroma(grey, w, h, 8), f = PaddleOcr.chroma(flat, w, h, 8);
        for (int i = 0; i < w * h; i++) {
            for (int sh = 0; sh <= 16; sh += 8) {
                assertTrue(Math.abs(((g[i] >> sh) & 255) - ((grey[i] >> sh) & 255)) <= 1);
                assertTrue(Math.abs(((f[i] >> sh) & 255) - ((flat[i] >> sh) & 255)) <= 1);
            }
        }
    }

    @Test
    public void chromaSoftensColourEdgesButKeepsBrightness() {
        // left half red, right half green: the colour blurs across the edge, the brightness (Y) stays
        int w = 32, h = 8;
        int[] rgb = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) rgb[y * w + x] = x < w / 2 ? 0xff0000 : 0x00ff00;
        int[] out = PaddleOcr.chroma(rgb, w, h, 8);
        int left = out[4 * w + w / 2 - 1], right = out[4 * w + w / 2];
        assertTrue(((left >> 8) & 255) > 0);      // green bled into the red side
        assertTrue(((right >> 16) & 255) > 0);    // red bled into the green side
        for (int i = 0; i < w * h; i++) {
            double y0 = lum(rgb[i]), y1 = lum(out[i]);
            assertTrue("brightness at " + i + ": " + y0 + " -> " + y1, Math.abs(y0 - y1) <= 30);
        }
        // far from the edge the colour is unchanged
        int far = out[4 * w];
        assertTrue(((far >> 16) & 255) >= 250 && ((far >> 8) & 255) <= 5 && (far & 255) <= 5);
    }

    @Test
    public void detectionInputWithoutChromaIsUnchanged() {
        int w = 50, h = 90;
        int[] argb = new int[w * h];
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < argb.length; i++) argb[i] = 0xff000000 | r.nextInt(1 << 24);
        assertArrayEquals(PaddleOcr.detInput(argb, w, h, 32, 64), PaddleOcr.detInput(argb, w, h, 32, 64, 0), 0f);
        assertArrayEquals(PaddleOcr.detInput(argb, w, h, 32, 64), PaddleOcr.detInput(argb, w, h, 32, 64, 1), 0f);
    }

    private static double lum(int p) {
        return 0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255);
    }

    @Test
    public void recognitionInputKeepsTheRatioAndPads() {
        int[] rgb = new int[20 * 10];
        Arrays.fill(rgb, 0xffffff);
        PaddleOcr.Crop c = new PaddleOcr.Crop(20, 10, rgb);
        int iw = 120;
        float[] out = new float[3 * 48 * iw];
        PaddleOcr.recInput(c, iw, out, 0);
        // 20 x 10 -> 96 x 48 white (1.0), the rest padding (0)
        assertEquals(1f, out[47 * iw + 95], 1e-6);
        assertEquals(0f, out[47 * iw + 96], 1e-6);
    }
}
