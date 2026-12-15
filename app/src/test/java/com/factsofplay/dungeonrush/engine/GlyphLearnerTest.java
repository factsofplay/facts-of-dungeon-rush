package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The digit templates learned from sure lines (GlyphLearner, GlyphBank), on synthetic frames drawn with a plain 5 x 7
 * dot font defined here (no game data): white text with a dark outline on a dark background, as the game draws it.
 */
public class GlyphLearnerTest {

    /** 5 x 7 dot patterns; 'v' and '+' are drawn lower and smaller, like the game's x-height glyphs. */
    static final String[][] DOTS = {
            {"0", "01110", "10001", "10011", "10101", "11001", "10001", "01110"},
            {"1", "00100", "01100", "00100", "00100", "00100", "00100", "01110"},
            {"2", "01110", "10001", "00001", "00010", "00100", "01000", "11111"},
            {"3", "11110", "00001", "00001", "01110", "00001", "00001", "11110"},
            {"4", "00010", "00110", "01010", "10010", "11111", "00010", "00010"},
            {"5", "11111", "10000", "11110", "00001", "00001", "10001", "01110"},
            {"6", "00110", "01000", "10000", "11110", "10001", "10001", "01110"},
            {"7", "11111", "00001", "00010", "00100", "01000", "01000", "01000"},
            {"8", "01110", "10001", "10001", "01110", "10001", "10001", "01110"},
            {"9", "01110", "10001", "10001", "01111", "00001", "00010", "01100"},
            {"L", "10000", "10000", "10000", "10000", "10000", "10000", "11111"},
            {"l", "01100", "00100", "00100", "00100", "00100", "00100", "00100"},
            {"v", "00000", "00000", "10001", "10001", "10001", "01010", "00100"},
            {"+", "00000", "00100", "00100", "11111", "00100", "00100", "00000"},
    };
    static final int K = 3;   // pixels per dot: digits 21 px high

    /** A frame: dark background, white text drawn where asked. */
    static final class Frame implements BadgeSampler.Pixels {
        final int w, h;
        final int[] rgb;

        Frame(int w, int h) {
            this.w = w; this.h = h;
            rgb = new int[w * h];
            Arrays.fill(rgb, 0x2A2238);
        }

        @Override public int width() { return w; }
        @Override public int height() { return h; }
        @Override public int rgb(int x, int y) { return rgb[y * w + x]; }

        /** Draws text with its top left at (x, y); returns its box {l, t, r, b}. */
        int[] text(String s, int x, int y) {
            int x0 = x;
            for (char c : s.toCharArray()) {
                if (c == ' ') { x += 3 * K; continue; }
                String[] g = null;
                for (String[] d : DOTS) if (d[0].charAt(0) == c) g = d;
                for (int r = 0; r < 7; r++)
                    for (int col = 0; col < 5; col++)
                        if (g[1 + r].charAt(col) == '1')
                            for (int dy = 0; dy < K; dy++) for (int dx = 0; dx < K; dx++) rgb[(y + r * K + dy) * w + x + col * K + dx] = 0xFFFFFF;
                x += 6 * K;
            }
            return new int[]{x0, y, x - K, y + 7 * K};
        }
    }

    static GlyphLearner.Seen seen(String text, double score, int[] box) {
        return new GlyphLearner.Seen(text, score, box[0], box[1], box[2], box[3]);
    }

    /** Twelve level labels: every digit three times, "Lvl" twelve times, each at its own place. */
    static List<GlyphLearner.Seen> teachers(Frame f) {
        List<GlyphLearner.Seen> out = new ArrayList<>();
        String[] labels = {"Lvl 123", "Lvl 456", "Lvl 789", "Lvl 10"};
        for (int row = 0; row < 3; row++)
            for (int i = 0; i < labels.length; i++)
                out.add(seen(labels[i], 0.99, f.text(labels[i], 20 + 200 * i, 20 + 50 * row)));
        for (int i = 0; i < 3; i++) out.add(seen("+5", 0.99, f.text("+5", 20 + 100 * i, 200)));
        return out;
    }

    @Before
    @After
    public void emptyBank() {
        GlyphBank.use(new GlyphBank());
        GlyphLearner.forgetRecent();
    }

    @Test
    public void learnsFromSureLinesThenReadsBadgesAndLevels() {
        Frame f = new Frame(900, 700);
        GlyphBank bank = GlyphBank.current();
        assertEquals(15, GlyphLearner.learn(bank, teachers(f), f));
        assertTrue(bank.summary(), bank.ready(GlyphBank.CHARS));
        // a tile (pitch 200) with its "+7" badge near (cx, cy) and its "Lvl 24" below the centre
        int s = 200, cx = 300, cy = 450;
        f.text("+7", cx - 15, cy - 10);
        f.text("Lvl 24", cx - 60, cy + 40);
        assertEquals(Integer.valueOf(7), GlyphReader.readBadge(f, cx, cy, s));
        assertEquals(Integer.valueOf(24), GlyphReader.readLevel(f, cx, cy, s));
    }

    @Test
    public void nothingLearnedReadsNothing() {
        Frame f = new Frame(900, 700);
        f.text("+7", 285, 440);
        assertNull(GlyphReader.readBadge(f, 300, 450, 200));
        assertEquals("0/14 characters learned (0 samples from 0 frames); badge digits off, tile levels off; still to learn: 0 1 2 3 4 5 6 7 8 9 L v l +",
                GlyphBank.current().summary());
    }

    @Test
    public void unsureOrMismatchedLinesDoNotTeach() {
        Frame f = new Frame(900, 300);
        GlyphBank bank = GlyphBank.current();
        int[] box = f.text("+5", 20, 20);
        assertEquals("score under the limit", 0, GlyphLearner.learn(bank, Collections.singletonList(seen("+5", 0.6, box)), f));
        assertEquals("one glyph more read than drawn", 0, GlyphLearner.learn(bank, Collections.singletonList(seen("+15", 0.99, box)), f));
        int[] lv = f.text("Lvl 3", 200, 20);
        assertEquals("a level misread as a badge shape", 0, GlyphLearner.learn(bank, Collections.singletonList(seen("Lvl 38", 0.99, lv)), f));
        assertEquals(0, bank.counts()[2]);
    }

    @Test
    public void theSameLineTeachesOnce() {
        Frame f = new Frame(900, 300);
        GlyphBank bank = GlyphBank.current();
        List<GlyphLearner.Seen> one = Collections.singletonList(seen("+5", 0.99, f.text("+5", 20, 20)));
        assertEquals(1, GlyphLearner.learn(bank, one, f));
        assertEquals(0, GlyphLearner.learn(bank, one, f));
        assertEquals(2, bank.counts()[2]);   // "+" and "5"
        assertEquals(1, bank.counts()[3]);
    }

    @Test
    public void savedBankReadsTheSame() {
        Frame f = new Frame(900, 700);
        GlyphBank bank = GlyphBank.current();
        GlyphLearner.learn(bank, teachers(f), f);
        GlyphBank back = GlyphBank.load(bank.save());
        assertEquals(bank.summary(), back.summary());
        assertEquals(bank.templates().length, back.templates().length);
        for (int i = 0; i < bank.templates().length; i++) {
            GlyphReader.Tpl a = bank.templates()[i], b = back.templates()[i];
            assertEquals(a.c, b.c);
            assertTrue(Arrays.equals(a.bits, b.bits));
            assertEquals(a.relH, b.relH, 1e-3);
        }
        assertEquals(0, GlyphBank.load("not a bank").counts()[2]);
        assertEquals(0, GlyphBank.load(null).counts()[2]);
    }

    @Test
    public void summaryGivesCountsOnly() {
        Frame f = new Frame(900, 700);
        GlyphBank bank = GlyphBank.current();
        GlyphLearner.learn(bank, teachers(f), f);
        String s = bank.summary();
        assertEquals("14/14 characters learned (75 samples from 1 frames); badge digits on, tile levels on", s);
        assertFalse(s.matches(".*[01]{10,}.*"));
    }
}
