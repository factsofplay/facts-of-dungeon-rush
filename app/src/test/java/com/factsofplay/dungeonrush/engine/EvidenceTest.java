package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.Test;

/**
 * The report's pixel evidence (2026-11-29): a pixel reader given back its mask from the report reads the same as it
 * did from the screen, and what is kept is light.
 */
public class EvidenceTest {
    @After
    public void done() {
        Evidence.use(null);
    }

    static final Pattern MASK = Pattern.compile("\\{\"by\":\"([^\"]+)\",\"rule\":\"(\\w+)\",\"x\":(\\d+),\"y\":(\\d+),\"w\":(\\d+),\"h\":(\\d+),\"bits\":\"([^\"]+)\"\\}");

    /** The masks of a frame, given back as pixels (one per mask), with their by. */
    static List<Object[]> masks(Evidence.Frame f, int W, int H) {
        List<Object[]> out = new ArrayList<>();
        Matcher m = MASK.matcher(f.json());
        while (m.find())
            out.add(new Object[]{m.group(1), Evidence.pixels(W, H, m.group(2), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)),
                    Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)), m.group(7)), m.group(7).length()});
        return out;
    }

    /** A rune badge read with learned templates reads the same from its mask in the report. */
    @Test
    public void badgeDigitsReadTheSameFromTheReport() {
        try {
            GlyphLearnerTest.Frame px = new GlyphLearnerTest.Frame(900, 700);
            GlyphLearner.learn(GlyphBank.current(), GlyphLearnerTest.teachers(px), px);
            px.text("+7", 285, 440);
            Evidence.Frame f = Evidence.begin();
            Integer a = GlyphReader.readBadge(px, 300, 450, 200);
            Object[] m = masks(f, px.width(), px.height()).get(0);
            assertEquals("GlyphReader.badge", m[0]);
            Evidence.use(null);
            assertEquals(Integer.valueOf(7), a);
            assertEquals(a, GlyphReader.readBadge((BadgeSampler.Pixels) m[1], 300, 450, 200));
        } finally {
            GlyphBank.use(new GlyphBank());
            GlyphLearner.forgetRecent();
        }
    }

    @Test
    public void nothingIsKeptWithoutAFrame() throws Exception {
        Evidence.use(null);
        BadgeSampler.Pixels px = TestImage.load("img/opp_font_staff_fab4476e.png");
        CardReader.read(px, 386, 1123, 1343, 1711);   // no frame: no work, no error
        assertNull(Evidence.current());
    }

    @Test
    public void notesAndThumbsAreValidJson() {
        Evidence.Frame f = Evidence.begin();
        Evidence.note("X", "a \"quoted\" \\ value\n");
        BadgeSampler.Pixels px = new BadgeSampler.Pixels() {
            public int width() { return 200; }
            public int height() { return 200; }
            public int rgb(int x, int y) { return (x * 7) << 16 | (y * 3) << 8; }
        };
        Evidence.thumb("Y", px, 10, 10, 129, 129, 32);
        String js = f.json();
        assertTrue(js, js.contains("\"note\":\"a \\\"quoted\\\" \\\\ value \""));
        assertTrue(js, js.contains("\"w\":30,\"h\":30,\"step\":4"));   // 120 px into at most 32
        assertTrue(js, js.startsWith("[{") && js.endsWith("}]"));
    }
}
