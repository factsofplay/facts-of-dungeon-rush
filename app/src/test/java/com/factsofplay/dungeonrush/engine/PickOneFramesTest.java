package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * PickOneRead on the maintainer's Pick One screenshots (private, skipped without them) with their lines as PP-OCR read them
 * on the desktop (ocr/pickone/*.tsv: quad, score, characters, text). 2ce9294f and 893e3f24 have cards of one height,
 * 6b653451 is 57 pixels lower and has 2ce9294f's equipped item, 6eb2298c another one.
 */
public class PickOneFramesTest {
    static List<PaddleOcr.Line> lines(String id) {
        List<PaddleOcr.Line> o = new ArrayList<>();
        for (String l : Fixtures.lines("ocr/pickone/" + id + ".tsv")) {
            String[] p = l.split("\t", 4);
            String[] q = p[0].split(",");
            float[] quad = new float[8];
            for (int i = 0; i < 8; i++) quad[i] = Float.parseFloat(q[i]);
            o.add(new PaddleOcr.Line(p[3], Float.parseFloat(p[1]), Integer.parseInt(p[2]), quad));
        }
        return o;
    }

    static int[] px(String id) throws Exception {
        BadgeSampler.Pixels p = TestImage.load("img/pick_font_" + id + ".png");
        int[] out = new int[p.width() * p.height()];
        for (int y = 0; y < p.height(); y++) for (int x = 0; x < p.width(); x++) out[y * p.width() + x] = 0xFF000000 | p.rgb(x, y);
        return out;
    }

    static final int W = 1272, H = 2772;

    static PickOneRead.Layout match(PickOneRead pr, int[] px) {
        return pr.match(PickOneCardsTest.thin(px, W, null), W, H);
    }

    static PickOneRead.Outcome read(PickOneRead pr, int[] px) throws Exception {
        PickOneRead.Layout l = match(pr, px);
        assertNotNull(l);
        return pr.read(l, px, W, H, PaddleOcr.LIVE, new PickOneCardsTest.NoText(), null, new String[0], null, new String[0], null);
    }

    @Test
    public void aLayoutIsFoundOnAnotherPickOneOfTheSameHeight() throws Exception {
        int[] a = px("2ce9294f"), b = px("893e3f24"), c = px("6b653451");
        PickOneRead pr = new PickOneRead();
        pr.learn(lines("2ce9294f"), a, W, H, true, null);
        assertNotNull(match(pr, b));
        assertNull("cards of another height", match(pr, c));
        pr.learn(lines("6b653451"), c, W, H, true, null);
        assertNotNull(match(pr, c));
        assertNotNull(match(pr, b));
    }

    @Test
    public void theEquippedItemIsKnownOnAPickOneWithCardsOfAnotherHeight() throws Exception {
        int[] a = px("2ce9294f"), c = px("6b653451"), d = px("893e3f24"), e = px("6eb2298c");
        PickOneRead pr = new PickOneRead();
        pr.learn(lines("6b653451"), c, W, H, true, null);
        pr.learn(lines("893e3f24"), d, W, H, true, null);
        pr.learn(lines("6eb2298c"), e, W, H, true, null);
        pr.forgetLefts();
        // two frames of one Pick One are not enough to keep its left card
        pr.learn(lines("2ce9294f"), a, W, H, true, null);
        pr.learn(lines("2ce9294f"), a, W, H, true, null);
        assertFalse(read(pr, c).leftKnown);
        // the same equipped item on another Pick One (6b653451): kept, from 2ce9294f's frame
        pr.learn(lines("6b653451"), c, W, H, true, null);
        pr.learn(lines("2ce9294f"), a, W, H, true, null);
        PickOneRead.Outcome o = read(pr, c);
        assertTrue(o.leftKnown);
        // the kept left card and the right card as the whole read read them: the same Pick One as the whole read
        List<PickParser.Box> boxes = new ArrayList<>(o.kept);
        PickParser.Pick whole = PickParser.parse(OcrWords.boxes(lines("6b653451")));
        for (PickParser.Box b : OcrWords.boxes(lines("6b653451"))) if (b.cx() > (whole.leftHeader.cx() + whole.rightHeader.cx()) / 2) boxes.add(b);
        assertEquals("", PickOneRead.compare(boxes, OcrWords.boxes(lines("6b653451"))));
        // other equipped items are read
        assertFalse(read(pr, d).leftKnown);
        assertFalse(read(pr, e).leftKnown);
    }
}
