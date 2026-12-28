package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** A Pick One read by its cards alone (issue #26), on a drawn frame: no model runs (the detection finds nothing). */
public class PickOneCardsTest {
    static final int W = 400, H = 800;

    /** A line of the frame: text, score, box. */
    static PaddleOcr.Line line(String text, float score, int l, int t, int r, int b) {
        return new PaddleOcr.Line(text, score, text.length(), new float[]{l, t, r, t, r, b, l, b});
    }

    /**
     * Headers, two cards, two Choose buttons, the rows as far apart as the game draws them (CardRows); the level badges last (13 left, 14 right), each level the one the card's
     * main stat gives (ItemMath.levelFits).
     */
    static List<PaddleOcr.Line> lines(String rightStat, float rightScore) {
        List<PaddleOcr.Line> o = new ArrayList<>();
        o.add(line("Equipped", 0.99f, 60, 100, 140, 120));
        o.add(line("Found", 0.99f, 260, 100, 330, 120));
        o.add(line("Rare", 0.99f, 70, 140, 120, 160));
        o.add(line("Epic", 0.99f, 270, 140, 320, 160));
        o.add(line("Iron Helm", 0.99f, 50, 180, 150, 200));
        o.add(line("Gold Helm", 0.99f, 250, 180, 350, 200));
        o.add(line("Health 1.00K", 0.99f, 40, 230, 160, 250));
        o.add(line("Health 2.00K", 0.99f, 240, 230, 360, 250));
        o.add(line("+5.00% Attack Speed", 0.99f, 30, 260, 170, 280));
        o.add(line(rightStat, rightScore, 230, 260, 370, 280));
        o.add(line("X 1.00T", 0.99f, 60, 300, 140, 320));
        o.add(line("Choose", 0.99f, 60, 345, 140, 370));
        o.add(line("Choose", 0.99f, 260, 345, 340, 370));
        o.add(line("Lvl 81", 0.95f, 70, 162, 130, 176));
        o.add(line("Lvl 27", 0.95f, 270, 162, 330, 176));
        return o;
    }

    static List<PaddleOcr.Line> lines() {
        return lines("+6.00% Block Chance", 0.99f);
    }

    /** Noise, so that every place has pixels of its own. */
    static int[] frame(long seed) {
        Random r = new Random(seed);
        int[] p = new int[W * H];
        for (int i = 0; i < p.length; i++) p[i] = 0xFF000000 | r.nextInt(0x1000000);
        return p;
    }

    static PickOneRead.Thin thin(int[] px, int w, boolean[] cover) {
        return new PickOneRead.Thin() {
            @Override
            public int argb(int x, int y) {
                return px[y * w + x];
            }

            @Override
            public boolean covered(int x, int y) {
                return cover != null && cover[OverlayCover.cell(x, y, w)];
            }
        };
    }

    /** A detection model that finds nothing; counts its runs. */
    static final class NoText implements PaddleOcr.Runner {
        int runs;

        @Override
        public float[] run(float[] data, long[] shape, long[] outShape) {
            runs++;
            outShape[0] = 1;
            outShape[1] = 1;
            outShape[2] = shape[2];
            outShape[3] = shape[3];
            return new float[(int) (shape[2] * shape[3])];
        }
    }

    static PickOneRead.Outcome read(PickOneRead pr, int[] px, NoText det, boolean[] cover) throws Exception {
        PickOneRead.Layout l = pr.match(thin(px, W, null), W, H);
        assertNotNull(l);
        return pr.read(l, px, W, H, PaddleOcr.LIVE, det, null, new String[0], null, new String[0], cover);
    }

    @Test
    public void theLayoutIsLearnedFromAWholeReadAndFoundOnTheThinnedFrame() {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(1);
        assertFalse(pr.known());
        pr.learn(lines(), px, W, H, false, null);
        assertFalse("not from a card read's lines", pr.known());
        pr.learn(lines(), px, W, H, true, null);
        assertTrue(pr.known());
        assertNotNull(pr.match(thin(px, W, null), W, H));
        assertNull("another screen size", pr.match(thin(px, W, null), W, H + 4));
        // the "Found" header's pixels changed: no Pick One of this layout
        int[] other = px.clone();
        for (int y = 100; y < 120; y++) for (int x = 260; x < 330; x++) other[y * W + x] ^= 0x808080;
        assertNull(pr.match(thin(other, W, null), W, H));
        // the left Choose under the app's star (the overlay): the three other marks are enough
        int[] starred = px.clone();
        for (int y = 350; y < 380; y++) for (int x = 60; x < 140; x++) starred[y * W + x] ^= 0x808080;
        boolean[] cover = new boolean[OverlayCover.cells(W) * OverlayCover.cells(H)];
        for (int y = 340; y < 390; y++) for (int x = 50; x < 150; x++) cover[OverlayCover.cell(x, y, W)] = true;
        assertNull(pr.match(thin(starred, W, null), W, H));
        assertNotNull(pr.match(thin(starred, W, cover), W, H));
        pr.forget();
        assertFalse(pr.known());
    }

    /**
     * The layout learned while the app's star covered the left Choose button: those pixels are the star's, not the
     * game's. They are not compared, so the Pick One without the star (or the star elsewhere) is still found.
     */
    @Test
    public void marksUnderTheOverlayWhenLearnedAreNotCompared() {
        int[] px = frame(11);
        int[] starred = px.clone();
        for (int y = 350; y < 380; y++) for (int x = 60; x < 140; x++) starred[y * W + x] ^= 0x808080;
        boolean[] cover = new boolean[OverlayCover.cells(W) * OverlayCover.cells(H)];
        for (int y = 340; y < 390; y++) for (int x = 50; x < 150; x++) cover[OverlayCover.cell(x, y, W)] = true;
        PickOneRead pr = new PickOneRead();
        pr.learn(lines(), starred, W, H, true, cover);
        assertNotNull("the same frame, the star still there", pr.match(thin(starred, W, cover), W, H));
        assertNotNull("the star gone: the game's button where the star was", pr.match(thin(px, W, null), W, H));
        // the star now over the right Choose: the left one unknown, so only the two headers are left to compare,
        // fewer than MARKS_MIN: not taken for a Pick One of this layout
        int[] other = px.clone();
        for (int y = 350; y < 380; y++) for (int x = 260; x < 340; x++) other[y * W + x] ^= 0x808080;
        boolean[] right = new boolean[cover.length];
        for (int y = 340; y < 390; y++) for (int x = 250; x < 350; x++) right[OverlayCover.cell(x, y, W)] = true;
        assertNull(pr.match(thin(other, W, right), W, H));
        // both buttons under the overlay when learned: two marks are too few to know the layout by
        boolean[] both = cover.clone();
        for (int i = 0; i < both.length; i++) both[i] |= right[i];
        PickOneRead none = new PickOneRead();
        none.learn(lines(), px, W, H, true, both);
        assertFalse(none.known());
    }

    @Test
    public void oneLayoutIsKeptPerCardHeight() {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(2);
        pr.learn(lines(), px, W, H, true, null);
        // the same Pick One drawn 40 pixels lower (cards with more lines are centred lower)
        int[] lower = new int[W * H];
        System.arraycopy(px, 0, lower, 40 * W, (H - 40) * W);
        List<PaddleOcr.Line> moved = new ArrayList<>();
        for (PaddleOcr.Line l : lines()) moved.add(line(l.text, l.score, l.left(), l.top() + 40, l.right(), l.bottom() + 40));
        assertNull(pr.match(thin(lower, W, null), W, H));
        pr.learn(moved, lower, W, H, true, null);
        assertNotNull(pr.match(thin(lower, W, null), W, H));
        assertNotNull("the first height is still known", pr.match(thin(px, W, null), W, H));
        // learned again at the same place: still two
        pr.learn(lines(), px, W, H, true, null);
        assertNotNull(pr.match(thin(lower, W, null), W, H));
    }

    /** The same Pick One with another right card (another found item, the left card where it was). */
    static List<PaddleOcr.Line> otherRight() {
        return lines("+7.50% Crit Chance", 0.99f);
    }

    /** Left card known: read on one Pick One, then on another (another right card). */
    static void knowTheLeft(PickOneRead pr, int[] px) {
        pr.learn(lines(), px, W, H, true, null);
        pr.learn(otherRight(), px, W, H, true, null);
    }

    @Test
    public void theLeftCardIsTakenOnceTwoPickOnesReadItAlike() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(3);
        pr.learn(lines(), px, W, H, true, null);
        NoText det = new NoText();
        PickOneRead.Outcome o = read(pr, px, det, null);
        assertFalse(o.leftKnown);
        assertEquals("both cards searched", 2, det.runs);
        assertEquals("the right card found nothing", "not parsed", o.fallback);
        // a second frame of the same Pick One: the same crop, one reading error would agree with itself
        pr.learn(lines(), px, W, H, true, null);
        pr.learn(lines(), px, W, H, true, null);
        assertFalse("two frames of one Pick One", read(pr, px, new NoText(), null).leftKnown);
        // another Pick One (another right card) read the left card the same
        pr.learn(otherRight(), px, W, H, true, null);
        det = new NoText();
        o = read(pr, px, det, null);
        assertTrue(o.leftKnown);
        assertEquals("the right card alone", 1, det.runs);
        assertEquals("cards", o.result.mode);
        String kept = o.text();
        assertTrue(kept, kept.contains("Iron Helm") && kept.contains("Lvl 81") && kept.contains("+5.00% Attack Speed") && kept.contains("Choose"));
        assertFalse("the power row follows the player, not the item", kept.contains("1.00T"));
        assertEquals(o.boxes.size(), o.kept.size());
    }

    /**
     * Issue #32 (1.1.14 log): the left card was found again on 29 of the 30 Pick Ones with a Divine item equipped and
     * on 6 of the 229 with an Immortal one, whose picture animates under its level badge. The badge's pixels are not
     * compared now; its words are kept, and every other line must still match.
     */
    @Test
    public void theLeftCardIsFoundWhileThePictureUnderItsBadgeAnimates() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(5);
        knowTheLeft(pr, px);
        int[] animated = px.clone();
        for (int y = 162; y < 176; y++) for (int x = 70; x < 130; x++) animated[y * W + x] ^= 0xC0C0C0;   // the "Lvl 81" badge
        PickOneRead.Outcome o = read(pr, animated, new NoText(), null);
        assertTrue(o.leftKnown);
        assertTrue(o.text(), o.text().contains("Lvl 81"));
        assertNull(o.leftMiss);
    }

    /** Issue #32: a left card read although one with its text is kept: the log says which kept line was not found. */
    @Test
    public void aKeptLeftCardNotFoundSaysWhichLine() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(6);
        knowTheLeft(pr, px);
        int[] changed = px.clone();
        for (int y = 262; y < 278; y++) for (int x = 60; x < 64; x++) changed[y * W + x] ^= 0xC0C0C0;   // in "+5.00% Attack Speed"
        List<PickParser.Box> words = OcrWords.boxes(lines());
        assertEquals("sub stat line", pr.missed(words, changed, W, H, null));
        int[] name = px.clone();
        for (int y = 182; y < 198; y++) for (int x = 60; x < 64; x++) name[y * W + x] ^= 0xC0C0C0;      // in "Iron Helm"
        assertEquals("name line", pr.missed(words, name, W, H, null));
        assertEquals("every line matches at the read's place", pr.missed(words, px, W, H, null));
        boolean[] cover = new boolean[OverlayCover.cells(W) * OverlayCover.cells(H)];
        cover[OverlayCover.cell(100, 230, W)] = true;
        assertEquals("a line under the overlay or off the frame", pr.missed(words, px, W, H, cover));
        assertNull("another left card", pr.missed(OcrWords.boxes(otherLeft()), px, W, H, null));
        assertEquals("main stat", PickOneRead.kind("Health 1.00K"));
        assertEquals("level badge", PickOneRead.kind("Lvl 81"));
        assertEquals("rarity", PickOneRead.kind("Rare"));
        assertEquals("other", PickOneRead.kind("X 1.00T"));
        // the read's outcome carries it to the "Text reader" line
        PickOneRead.Tally tally = new PickOneRead.Tally();
        PickOneRead.Outcome o = read(pr, changed, new NoText(), null);
        o.leftMiss = "sub stat line";
        tally.read(o);
        assertTrue(tally.part(0), tally.part(0).contains("left card kept but not found again 1 (sub stat line 1)"));
    }

    static List<PaddleOcr.Line> otherLeft() {
        List<PaddleOcr.Line> o = lines();
        o.set(4, line("Steel Helm", 0.99f, 50, 180, 150, 200));
        return o;
    }

    @Test
    public void theLeftCardIsFoundHigherOrLowerAndNotWhenItChanged() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(4);
        knowTheLeft(pr, px);
        // the left card's text 12 pixels lower, the rest (headers, buttons) where it was
        int[] lower = px.clone();
        for (int y = 135; y < 330; y++) System.arraycopy(px, y * W, lower, (y + 12) * W, 200);
        PickOneRead.Outcome o = read(pr, lower, new NoText(), null);
        assertTrue(o.leftKnown);
        int before = -1, after = -1;
        for (PickParser.Box b : read(pr, px, new NoText(), null).kept) if (b.text.equals("Iron Helm")) before = b.t;
        for (PickParser.Box b : o.kept) if (b.text.equals("Iron Helm")) after = b.t;
        assertEquals(before + 12, after);
        // one stroke of a value differs: read again
        int[] changed = px.clone();
        for (int y = 262; y < 278; y++) for (int x = 60; x < 64; x++) changed[y * W + x] ^= 0xC0C0C0;
        assertFalse(read(pr, changed, new NoText(), null).leftKnown);
        // under the app's overlay: not known
        boolean[] cover = new boolean[OverlayCover.cells(W) * OverlayCover.cells(H)];
        cover[OverlayCover.cell(100, 230, W)] = true;
        assertFalse(read(pr, px, new NoText(), cover).leftKnown);
        assertTrue(read(pr, px, new NoText(), null).leftKnown);
        pr.forgetLefts();
        assertFalse(read(pr, px, new NoText(), null).leftKnown);
    }

    @Test
    public void unsureLeftCardsAreNotKept() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(5);
        List<PaddleOcr.Line> bad = lines();
        bad.set(8, line("+5.00%", 0.99f, 30, 260, 170, 280));   // a sub stat line without its name
        pr.learn(lines(), px, W, H, true, null);
        pr.learn(bad, px, W, H, true, null);
        pr.learn(bad, px, W, H, true, null);
        assertFalse(read(pr, px, new NoText(), null).leftKnown);
        // no Choose buttons: nothing learned at all
        PickOneRead fresh = new PickOneRead();
        List<PaddleOcr.Line> noButtons = lines();
        noButtons.remove(12);
        noButtons.remove(11);
        fresh.learn(noButtons, px, W, H, true, null);
        assertFalse(fresh.known());
        assertEquals("no layout", fresh.read(null, px, W, H, PaddleOcr.LIVE, new NoText(), null, new String[0], null, new String[0], null).fallback);
    }

    @Test
    public void aCardReadingStandsOnlyWhenSure() {
        assertNull(PickOneRead.unsure(OcrWords.boxes(lines()), lines()));
        List<PaddleOcr.Line> low = lines("+6.00% Block Chance", 0.85f);
        assertEquals("low score", PickOneRead.unsure(OcrWords.boxes(low), low));
        // a level badge read as unsure as a whole read reads it: no reason to read the whole frame
        List<PaddleOcr.Line> badge = lines();
        badge.set(14, line("Lvl 27", 0.8f, 270, 162, 330, 176));
        assertNull(PickOneRead.unsure(OcrWords.boxes(badge), badge));
        List<PaddleOcr.Line> lost = lines("+6.00%", 0.99f);
        assertEquals("unreadable line", PickOneRead.unsure(OcrWords.boxes(lost), lost));
        List<PaddleOcr.Line> none = lines();
        none.remove(1);
        assertEquals("not parsed", PickOneRead.unsure(OcrWords.boxes(none), none));
        List<PaddleOcr.Line> level = lines();
        level.set(13, line("Lvl 1108", 0.95f, 70, 162, 130, 176));
        assertEquals("level out of range", PickOneRead.unsure(OcrWords.boxes(level), level));
        // a level its main stat does not give, and no level of its digits does (issue #30): a whole read may read it
        List<PaddleOcr.Line> misfit = lines();
        misfit.set(14, line("Lvl 35", 0.95f, 270, 162, 330, 176));
        assertEquals("right card level does not fit the main stat", PickOneRead.unsure(OcrWords.boxes(misfit), misfit));
        // a badge not read where the main stat allows two levels (Health 1.00K is level 81 or 82 of the left card)
        List<PaddleOcr.Line> unread = lines();
        unread.remove(13);
        assertEquals("left card level does not fit the main stat", PickOneRead.unsure(OcrWords.boxes(unread), unread));
        // where it allows one (Health 2.00K is level 27 of the right card), that level
        List<PaddleOcr.Line> settled = lines();
        settled.remove(14);
        assertNull(PickOneRead.unsure(OcrWords.boxes(settled), settled));
        assertEquals(27, PickParser.parse(OcrWords.boxes(settled)).right.level);
    }

    @Test
    public void twoReadingsAreComparedFieldByField() {
        List<PickParser.Box> a = OcrWords.boxes(lines());
        assertEquals("", PickOneRead.compare(a, OcrWords.boxes(lines())));
        String d = PickOneRead.compare(a, OcrWords.boxes(lines("+6.50% Block Chance", 0.99f)));
        assertTrue(d, d.startsWith("right card sub stats {block=6.0} / {block=6.5}"));
        List<PaddleOcr.Line> other = lines();
        other.set(4, line("Qwfp Zxcv", 0.99f, 50, 180, 150, 200));
        other.set(2, line("Epic", 0.99f, 70, 140, 120, 160));
        other.set(6, line("Damage 1.00K", 0.99f, 40, 230, 160, 250));
        other.set(11, line("Choose", 0.99f, 60, 450, 140, 480));
        other.set(13, line("Lvl 12", 0.95f, 70, 162, 130, 176));
        d = PickOneRead.compare(a, OcrWords.boxes(other));
        assertTrue(d, d.contains("left card name 'Iron Helm' / 'Qwfp Zxcv'") && d.contains("left card rarity Rare / Epic")
                && d.contains("left card damage 0 / 1000") && d.contains("left card health 1000 / 0")
                && d.contains("left card level 81 / 12") && d.contains("left Choose button at 100,358 / 100,465"));
        List<PaddleOcr.Line> lost = lines("+6.00%", 0.99f);
        assertTrue(PickOneRead.compare(a, OcrWords.boxes(lost)).contains("right card unreadable lines 0 / 1"));
        List<PaddleOcr.Line> none = lines();
        none.remove(1);
        assertEquals("card read not parsed", PickOneRead.compare(OcrWords.boxes(none), a));
        assertEquals("whole read not parsed", PickOneRead.compare(a, OcrWords.boxes(none)));
        assertEquals("", PickOneRead.compare(OcrWords.boxes(none), OcrWords.boxes(none)));
    }

    @Test
    public void powerRowsAndStatLines() {
        assertTrue(PickOneRead.power("X 2.19T"));
        assertTrue(PickOneRead.power("-1.49T"));
        assertTrue(PickOneRead.power("+223.16B"));
        assertFalse(PickOneRead.power("Damage 1.00K"));
        assertTrue(PickOneRead.stat("Damage 1.00K"));
        assertTrue(PickOneRead.stat("+5.00% Attack Speed"));
        assertFalse(PickOneRead.stat("Lvl 12"));
        assertFalse(PickOneRead.stat("Iron Ring"));
        assertFalse(PickOneRead.stat("X 2.19T"));
    }

    @Test
    public void aCardsPartIsCutOnTheDetectionInputsSteps() {
        // 1272 x 2772 to 736 x 1600: the right card of the maintainer's phone
        int[] p = PickOneRead.part(new int[]{640, 925, 1250, 1880}, 1272, 2772, 736, 1600);
        assertEquals(0, p[0] % 32);
        assertEquals(0, p[1] % 32);
        assertTrue(p[0] <= 640 * 736 / 1272 - PickOneRead.MARGIN && p[2] == 736);
        assertTrue(p[1] <= 925 * 1600 / 2772 - PickOneRead.MARGIN && p[3] >= 1880 * 1600 / 2772 + PickOneRead.MARGIN);
    }

    @Test
    public void theTallyCountsPickOnesReadsFallbacksAndAudits() {
        PickOneRead.Tally t = new PickOneRead.Tally();
        assertEquals("", t.part(1000));
        PaddleOcr.Result res = new PaddleOcr.Result();
        PickOneRead.Outcome stood = new PickOneRead.Outcome(res, new ArrayList<>(), new ArrayList<>(), null, false);
        PickOneRead.Outcome fell = new PickOneRead.Outcome(res, new ArrayList<>(), new ArrayList<>(), "low score", false);
        assertTrue("the first Pick One of a run", t.auditDue(true));
        assertTrue("asking spends nothing", t.auditDue(true));
        assertFalse(t.auditDue(false));
        // its card read fell back to a whole read: the audit is still due for the next one
        t.spent(true, fell);
        assertTrue(t.auditDue(true));
        t.spent(true, stood);
        // one Pick One in ten is audited: one in fifty found a sporadic misread five times later (1.1.16)
        assertEquals(10, PickOneRead.AUDIT_EVERY);
        for (int i = 2; i <= PickOneRead.AUDIT_EVERY; i++) {
            assertFalse("Pick One " + i, t.auditDue(true));
            t.spent(true, stood);
            t.spent(false, stood);
        }
        assertTrue(t.auditDue(true));
        t.pick();
        t.pick();
        t.read(new PickOneRead.Outcome(res, new ArrayList<>(), new ArrayList<>(), null, true));
        t.read(new PickOneRead.Outcome(res, new ArrayList<>(), new ArrayList<>(), null, false));
        t.read(new PickOneRead.Outcome(res, new ArrayList<>(), new ArrayList<>(), "low score", false));
        t.audit("");
        t.audit("right name");
        assertEquals("; Pick Ones 2, the window's app CPU (all its work, not only these) per Pick One 1.50 s; Pick One frames read by their cards 2 (left card known 1, read 1),"
                + " read whole after a card read 1 (low score 1); audits 2 (differences 1)", t.part(3000));
        t.clear();
        assertEquals("", t.part(3000));
    }

    /**
     * Any difference an audit finds turns the card read off for the rest of the run (layouts and left cards forgotten);
     * while every Pick One is audited, it forgets only the left cards.
     */
    @Test
    public void aLevelDifferenceAloneKeepsTheCardReadOn() {
        // the whole read misreads the right card's badge (issue #30: "Lvl 3" read as 0 or 35): the card read's levels
        // fit their main stats, so it is not the one that erred and it stays on
        PickOneRead pr = new PickOneRead();
        List<PaddleOcr.Line> whole = lines();
        whole.set(14, line("Lvl 35", 0.95f, 270, 162, 330, 176));
        String d = pr.audit(OcrWords.boxes(lines()), OcrWords.boxes(whole));
        assertTrue(d, d.startsWith("right card level"));
        assertEquals("", PickOneRead.counted(OcrWords.boxes(lines()), OcrWords.boxes(whole)));
        assertNull(pr.off());
        // a whole read that does not parse is not the card read's error either
        assertEquals("", PickOneRead.counted(OcrWords.boxes(lines()), OcrWords.boxes(new ArrayList<>())));
        // any other field still counts
        assertTrue(PickOneRead.counted(OcrWords.boxes(lines()), OcrWords.boxes(lines("+6.50% Block Chance", 0.99f))).startsWith("right card"));
    }

    @Test
    public void anAuditDifferenceTurnsTheCardReadOff() throws Exception {
        PickOneRead pr = new PickOneRead();
        int[] px = frame(12);
        knowTheLeft(pr, px);
        assertTrue(read(pr, px, new NoText(), null).leftKnown);
        assertEquals("agreeing: nothing changes", "", pr.audit(OcrWords.boxes(lines()), OcrWords.boxes(lines())));
        assertNull(pr.off());
        assertNotNull(pr.match(thin(px, W, null), W, H));
        // a difference in the right card alone (no word "left" in it) is enough
        String d = pr.audit(OcrWords.boxes(lines()), OcrWords.boxes(lines("+6.50% Block Chance", 0.99f)));
        assertTrue(d, d.startsWith("right card"));
        if (PickOneRead.AUDIT_EVERY == 1) {
            // every Pick One is read both ways and the handlers get the whole read: only the kept left cards go, the
            // card read and its comparisons go on
            assertNull(pr.off());
            assertNotNull(pr.match(thin(px, W, null), W, H));
            assertFalse(read(pr, px, new NoText(), null).leftKnown);
            return;
        }
        assertEquals(d, pr.off());
        assertFalse(pr.known());
        assertNull(pr.match(thin(px, W, null), W, H));
        // nothing is learned again in this run
        pr.learn(lines(), px, W, H, true, null);
        pr.learn(otherRight(), px, W, H, true, null);
        assertFalse(pr.known());
        assertNull(pr.match(thin(px, W, null), W, H));
        assertEquals("no layout", pr.read(null, px, W, H, PaddleOcr.LIVE, new NoText(), null, new String[0], null, new String[0], null).fallback);
    }

    /** What the journal's pick record says of how a frame was read. */
    @Test
    public void theReadClassSaysHowAFrameWasRead() {
        PaddleOcr.Result r = new PaddleOcr.Result();
        r.mode = "whole";
        assertEquals("whole", PickOneRead.readClass(null, false, r));
        r.mode = "same";
        assertEquals("unchanged", PickOneRead.readClass(null, false, r));
        PickOneRead.Outcome both = new PickOneRead.Outcome(r, new ArrayList<>(), new ArrayList<>(), null, false);
        PickOneRead.Outcome known = new PickOneRead.Outcome(r, new ArrayList<>(), new ArrayList<>(), null, true);
        PickOneRead.Outcome fell = new PickOneRead.Outcome(r, new ArrayList<>(), new ArrayList<>(), "low score", true);
        assertEquals("cards", PickOneRead.readClass(both, false, r));
        assertEquals("left known", PickOneRead.readClass(known, false, r));
        assertEquals("audit", PickOneRead.readClass(known, true, r));
        assertEquals("fallback:low score", PickOneRead.readClass(fell, true, r));
    }
}
