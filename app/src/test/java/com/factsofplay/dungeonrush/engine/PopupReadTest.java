package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.FrameGateTest.fill;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** A popup over a profile already read (issue #37): found by the dimming, read alone, the profile's lines kept around it. */
public class PopupReadTest {
    static final int W = FrameGateTest.W, H = FrameGateTest.H, T = FrameGate.TILE;
    /** The popup drawn by popup(): inside tiles 0..9 x 7..12. */
    static final int[] BOX = {20, 7 * T + 10, W - 20, 13 * T - 10};

    /** A bright panel with lines on it: a name, a stat line under the popup, one below it, the two buttons. */
    static int[] profile(int who) {
        int[] p = new int[W * H];
        Arrays.fill(p, 0x2E2C2D);
        fill(p, 0, 0, W, T, 0x101010);
        fill(p, 200, 100, 260 + 40 * who, 120, 0xF0F0F0);
        for (int y = 2 * T; y < 18 * T; y += T) fill(p, 100, y + 20, 500, y + 30, 0xC0C0C0);
        return p;
    }

    /** The profile dimmed below the top bar, a popup over it. */
    static int[] popup(int who, int item) {
        int[] p = profile(who);
        for (int i = T * W; i < p.length; i++) p[i] = dim(p[i]);
        fill(p, BOX[0], BOX[1], BOX[2], BOX[3], 0x2E2C2D);
        fill(p, 40, BOX[1] + 6, 60 + 30 * item, BOX[3] - 10, 0xFFD040);
        fill(p, W - 70, BOX[1] + 6, W - 30, BOX[3] - 10, 0xF05050);
        for (int y = 7 * T; y < 13 * T; y += T) fill(p, 200, y + 30, 400, y + 50, 0xFFFFFF);
        return p;
    }

    static int dim(int c) {
        return (int) ((c >> 16 & 255) * 0.507) << 16 | (int) ((c >> 8 & 255) * 0.507) << 8 | (int) ((c & 255) * 0.507);
    }

    static int[] thin(int[] px) {
        int cols = W / 2;
        int[] o = new int[cols * (H / 4)];
        for (int y = 0; y < H; y += 4) for (int x = 0; x < W; x += 2) o[y / 4 * cols + x / 2] = px[y * W + x];
        return o;
    }

    static PopupArea find(int[] kept, int[] now, boolean[] cover) {
        return PopupArea.find(thin(kept), thin(now), null, cover, W, H);
    }

    static PaddleOcr.Line line(String text, int l, int t, int r, int b) {
        return line(text, 0.99f, l, t, r, b);
    }

    static PaddleOcr.Line line(String text, float score, int l, int t, int r, int b) {
        return PickOneCardsTest.line(text, score, l, t, r, b);
    }

    static List<PaddleOcr.Line> profileLines() {
        return new ArrayList<>(Arrays.asList(line("Somebody", 200, 95, 300, 125), line("+5% Health", 100, 8 * T + 15, 500, 8 * T + 40),
                line("+7% Lifesteal", 100, 15 * T + 15, 500, 15 * T + 40), line("Report", 100, 17 * T + 15, 200, 17 * T + 40),
                line("Friend", 400, 17 * T + 15, 500, 17 * T + 40)));
    }

    static List<PaddleOcr.Line> item(String value, float score) {
        return new ArrayList<>(Arrays.asList(line("Divine", 200, 460, 300, 480), line("Celestial Helmet", 200, 500, 400, 520),
                line(value, score, 200, 540, 400, 560)));
    }

    @Test
    public void thePopupIsFoundByTheDimming() {
        PopupArea p = find(profile(1), popup(1, 1), null);
        assertNotNull(p);
        assertEquals("[0, 448, 640, 832]", Arrays.toString(p.area));
        assertEquals(0.3, p.share(W, H), 0.001);
        // the lines around it stand, the one under it does not
        List<String> left = new ArrayList<>();
        for (PaddleOcr.Line l : PopupRead.around(p, profileLines())) left.add(l.text);
        assertEquals("[Somebody, +7% Lifesteal, Report, Friend]", left.toString());
    }

    @Test
    public void whatIsNoPopupOverThatProfileIsNotTakenForOne() {
        assertNull("the profile itself", find(profile(1), profile(1), null));
        int[] dimmed = profile(1);
        for (int i = 0; i < dimmed.length; i++) dimmed[i] = dim(dimmed[i]);
        assertNull("dimmed, nothing over it", find(profile(1), dimmed, null));
        int[] small = profile(1);
        fill(small, 100, 700, 200, 760, 0xFFFFFF);
        assertNull("a small change", find(profile(1), small, null));
        int[] other = popup(1, 1);
        fill(other, 0, 3 * T, W, 18 * T, 0xFFFFFF);
        assertNull("another screen", find(profile(1), other, null));
    }

    /** Another player's name under the dimming: that line is not handed on as this frame's. */
    @Test
    public void aLineThatChangedIsNotKept() {
        PopupArea p = find(profile(1), popup(3, 1), null);
        assertNotNull(p);
        for (PaddleOcr.Line l : PopupRead.around(p, profileLines())) assertFalse(l.text, l.text.equals("Somebody"));
        // the same tiles under the app's overlay are not compared
        boolean[] cover = new boolean[OverlayCover.cells(W) * OverlayCover.cells(H)];
        for (int y = 90; y < 130; y++) for (int x = 190; x < 400; x++) cover[OverlayCover.cell(x, y, W)] = true;
        assertEquals("Somebody", PopupRead.around(find(profile(1), popup(3, 1), cover), profileLines()).get(0).text);
    }

    @Test
    public void theGateGivesThePopupsPlaceForAReadOverTheScreenSeenBefore() {
        FrameGate g = new FrameGate();
        long t = 1000;
        assertEquals(Act.READ, look(g, t, profile(1)));
        assertNull("nothing seen before", g.popupOverSeen());
        g.done(Need.SCREEN, null, null, true);
        t += 1000;
        Act a;
        while ((a = look(g, t, popup(1, 1))) == Act.WAIT) t += 200;
        assertEquals(Act.READ, a);
        assertEquals("[0, 448, 640, 832]", Arrays.toString(g.popupOverSeen().area));
        g.done(Need.SCREEN, null, null, false);
        assertNull("no read handed out", g.popupOverSeen());
        // the next popup straight over this one: a small change, the same profile under it
        t += 1000;
        while ((a = look(g, t, popup(1, 9))) == Act.WAIT) t += 200;
        assertEquals(Act.READ, a);
        assertNotNull(g.popupOverSeen());
        g.done(Need.SCREEN, null, null, false);
        // the opponent list came between: its profile is forgotten
        g.forgetSeen();
        t += 1000;
        while ((a = look(g, t, popup(1, 1))) == Act.WAIT) t += 200;
        assertEquals(Act.READ, a);
        assertNull(g.popupOverSeen());
    }

    static Act look(FrameGate g, long t, int[] px) {
        g.size(W, H);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        return g.look(t, false, false);
    }

    @Test
    public void onlyThePopupGoesThroughTheModels() throws Exception {
        PopupArea p = find(profile(1), popup(1, 1), null);
        long[] pixels = new long[1];
        PaddleOcr.Runner det = (d, s, o) -> {
            pixels[0] += s[2] * s[3];
            System.arraycopy(new long[]{1, 1, s[2], s[3]}, 0, o, 0, 4);
            return new float[(int) (s[2] * s[3])];
        };
        PopupRead r = new PopupRead();
        PopupRead.Outcome o = r.read(p, profileLines(), popup(1, 1), W, H, PaddleOcr.LIVE, det, null, new String[0], null, new String[0]);
        int[] whole = PaddleOcr.detSize(W, H, PaddleOcr.LIVE.limitType, PaddleOcr.LIVE.side);
        assertTrue(o.ran);
        assertTrue(pixels[0] + " of " + whole[0] * whole[1], pixels[0] < 0.5 * whole[0] * whole[1]);
        assertEquals("popup", o.result.mode);
        assertEquals("the blank reading does not stand", "no item or pet read", o.fallback);
        assertTrue("a reading that did not stand leaves the audit due", r.auditDue());
        // nothing kept, or the profile's buttons gone: no model runs
        pixels[0] = 0;
        assertEquals("no lines kept", r.read(p, null, popup(1, 1), W, H, PaddleOcr.LIVE, det, null, null, null, null).fallback);
        o = r.read(p, profileLines().subList(0, 3), popup(1, 1), W, H, PaddleOcr.LIVE, det, null, null, null, null);
        assertEquals("too little of the profile around it", o.fallback);
        assertFalse(o.ran);
        assertEquals(0, pixels[0]);
    }

    @Test
    public void aReadingStandsOnlyWithTheItemsValues() {
        List<PaddleOcr.Line> ok = item("Health 9.31M", 0.99f);
        assertNull(PopupRead.unsure(ok, ok));
        assertEquals("HELMET Celestial Helmet [0.0, 9310000.0, 0.0]", PopupRead.found(OcrWords.boxes(ok)));
        List<PaddleOcr.Line> low = item("Health 9.31M", 0.8f);
        assertEquals("low score", PopupRead.unsure(low, low));
        // a main value that lost its K or M is no more certain for it
        List<PaddleOcr.Line> cut = item("Health 9.31", 0.8f);
        assertEquals("low score", PopupRead.unsure(cut, cut));
        List<PaddleOcr.Line> none = item("9.31M", 0.99f);
        assertEquals("no item or pet read", PopupRead.unsure(none, none));
    }

    /** Only what the handlers take from a popup asks for a sure reading: the main values and a cloak's percent. */
    @Test
    public void theLinesTheHandlersTakeAValueFrom() {
        for (String t : new String[]{"Damage 49.48K", "Damage 49.48", "Health 9.31M", "+33.6% Damage", "33.6% Health", "9.31M", "49.48"})
            assertTrue(t, PopupRead.value(t));
        for (String t : new String[]{"+9.37% Critical Chance", "+5.33% Lifesteal", "Lvl 96", "96", "Celestial Helmet", "Immortal"})
            assertFalse(t, PopupRead.value(t));
    }

    @Test
    public void anAuditThatDiffersTurnsItOff() {
        PopupRead r = new PopupRead();
        assertEquals("", r.audit(item("Health 9.31M", 0.99f), item("Health 9.31M", 0.99f)));
        assertEquals("the whole read found nothing", "", r.audit(item("Health 9.31M", 0.99f), item("9.31M", 0.99f)));
        assertNull(r.off());
        String d = r.audit(item("Health 9.31M", 0.99f), item("Health 9.81M", 0.99f));
        assertTrue(d, d.contains("9310000.0, 0.0] / HELMET Celestial Helmet [0.0, 9810000.0"));
        assertEquals(d, r.off());
    }

    @Test
    public void aFailedReadTurnsItOff() {
        PopupRead r = new PopupRead();
        r.failed(new IllegalStateException("model"));
        assertEquals("error: java.lang.IllegalStateException: model", r.off());
    }

    @Test
    public void theLogSaysHowOftenItApplied() {
        ReaderStats s = new ReaderStats();
        assertFalse(s.line(72, 1000).contains("popups"));
        PaddleOcr.Result r = new PaddleOcr.Result();
        r.mode = "popup";
        s.read(r, 190, "another screen", false);
        s.popups.read(new PopupRead.Outcome(r, new ArrayList<>(), null, true), 190);
        s.popups.read(new PopupRead.Outcome(r, new ArrayList<>(), "low score", true), 210);
        s.popups.read(new PopupRead.Outcome(r, new ArrayList<>(), "no lines kept", false), 0);
        s.popups.audit("");
        s.popups.audit("x");
        String l = s.line(72, 1000);
        assertTrue(l, l.contains(", read whole 0, popups alone 1; lines"));
        assertTrue(l, l.contains("; popups over a profile read alone 1 (median 210 ms), read whole after all 2 (low score 1, no lines kept 1); popup audits 2 (differences 1)"));
        s.clear();
        assertFalse(s.line(72, 1000).contains("popups"));
    }
}
