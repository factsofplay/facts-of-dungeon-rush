package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A Pick One read by what its handler needs, not by everything on screen (issue #26: in auto-pick a Pick One cost
 * about 5.7 core-seconds, nearly all of it whole reads of the 1272 x 2772 frame for the ten or so words of its
 * right card).
 *
 * - Layout: learned on the phone from a whole read that parsed as a Pick One: where the "Equipped" and "Found"
 *   headers and the two Choose buttons are, and how their pixels look. A later frame whose pixels there match (on the
 *   frame gate's thinned copy, before any model runs) is taken for a Pick One with the same layout. The game centres
 *   the cards, so their height (the number of stat lines) moves headers and buttons: one layout is kept per height
 *   (desktop, 2026-12-20: of 5 Pick Ones of one phone the two of equal height matched each other, the others did not).
 *   No pixel position is fixed in the code: another screen size learns its own.
 * - Cards: only the cards' text areas are read, detection on that part of the whole frame's detection input (the same
 *   scale and colour steps as a whole read, as the Tracker's parts) and the readers on the lines found there.
 * - Left card: the equipped item. Its lines and their pixels are kept once two different Pick Ones (another right
 *   card, or the cards at another height) read it alike: two frames of one popup show the same crop, and one reading
 *   error would agree with itself. When every kept line's pixels are found again at its place, its words are taken as
 *   they were and the left card is not read.
 * - Safety net (unsure()): a card reading that does not parse as a Pick One, has a line the parser could not read, a
 *   level out of range or not agreeing with its card's main stat (ItemMath.levelFits), or a stat line (a number with %
 *   or K / M / B) read with a score from OcrWords.MIN_SCORE up to under MIN_SCORE: the caller reads the frame as a
 *   whole, as before (Outcome.fallback). Lines under OcrWords.MIN_SCORE are dropped from both readings alike
 *   (OcrWords.boxes), so a whole read does no better there.
 * - Audit: the first frame of every AUDIT_EVERY-th Pick One whose cards were read (and of the first of a run) is
 *   read both ways; that frame's whole read goes to the handlers and the parsed fields of the two are compared for
 *   the log. Later frames of a Pick One are always read by their cards. Any difference turns the card read off for
 *   the rest of the run (audit()). With AUDIT_EVERY 1 a difference only forgets the kept left cards and the
 *   comparisons go on, so the log measures the card read's accuracy over a whole session.
 *
 * One thread reads (the OCR thread); matches() runs on the looking thread and only reads the layout, which is
 * replaced whole.
 */
public final class PickOneRead {
    /**
     * Every this many Pick Ones read by their cards one is read both ways (see Tally.auditDue). 1.1.13 read every
     * Pick One both ways (the owner, 2026-12-20); its first report (issue #30, 161 Pick Ones) differed only on the
     * found card's level. With the level settling 4 of those 5 readings agree and the fifth (a value two levels
     * share) falls back to the whole read, so from 1.1.14 one Pick One in ten is audited. One in fifty saved at most
     * about 5% of a Pick One's CPU time but found a sporadic misread about five times later; the advice comes first,
     * so it stays at ten (1.1.16).
     */
    public static final int AUDIT_EVERY = 10;
    /** A mark pixel the app's overlay covered when the layout was learned: not compared. ARGB with alpha 0. */
    static final int UNKNOWN = 0;
    /**
     * A card's stat line read with a lower score sends the frame to a whole read. Level badges are left out: a whole read
     * reads them no better (desktop, 6 Pick One frames, 2026-12-20: "Lvl 1" badges at 0.76 to 0.92 in the whole reads).
     */
    static final float MIN_SCORE = 0.9f;
    /** Layouts kept (one per card height). */
    static final int KEPT_LAYOUTS = 6;
    /** Thinned-copy steps, as FrameGate's. */
    static final int STEP_X = FrameGate.STEP_X, STEP_Y = FrameGate.STEP_Y;
    /** A pixel's channel differing by more than this has changed (as FrameDiff, FrameGate, RecCache). */
    static final int TOL = FrameDiff.TOL;
    /** At most this share of a mark's compared pixels may differ, and at least this share must be compared (not covered). */
    static final double MARK_OFF = 0.02, MARK_SEEN = 0.5;
    /** Marks (of the 4) that must be compared and match. */
    static final int MARKS_MIN = 3;
    /** Detection input pixels of context around a card's text area (cut on 32 pixel steps, as the Tracker's parts). */
    static final int MARGIN = 32;
    /** Left cards kept (one per slot is eight; a few more for items picked up and changed). */
    static final int KEPT_LEFT = 16;
    /** Kept left lines' pixels: every KEEP_STEP-th pixel of every KEEP_STEP-th row. */
    static final int KEEP_STEP = 2;

    /** The frame gate's thinned copy of the frame about to be read, as ARGB, and the cells the app's overlay covers. */
    public interface Thin {
        int argb(int x, int y);

        boolean covered(int x, int y);
    }

    /** A Pick One's layout on this screen. */
    public static final class Layout {
        final int w, h;
        /** Equipped, Found, left Choose, right Choose. */
        final List<PickParser.Box> fixed;
        /** Text areas {x0, y0, x1, y1}: left card, right card. */
        final int[][] cards;
        /** Per fixed box: its pixels on the thinned grid (row by row, STEP_X / STEP_Y), ARGB. */
        final int[][] marks;

        Layout(int w, int h, List<PickParser.Box> fixed, int[][] cards, int[][] marks) {
            this.w = w;
            this.h = h;
            this.fixed = fixed;
            this.cards = cards;
            this.marks = marks;
        }
    }

    /** Most recently learned or matched first; replaced whole, read by the looking thread. */
    private volatile List<Layout> layouts = new ArrayList<>();
    private final PaddleOcr.RecCache cache = new PaddleOcr.RecCache();
    private final LinkedList<Left> lefts = new LinkedList<>();
    /**
     * Left cards read once and not kept yet: their text and the Pick One they were read on (right card and height).
     * Newest first, at most KEPT_LEFT.
     */
    private final LinkedList<String[]> seenLefts = new LinkedList<>();
    /** Why the card read is off for the rest of the run (an audit differed); null: on. */
    private volatile String offWhy;

    /**
     * A left card's lines, their words and pixels. A line whose pixels are not compared (loose): the level badge, drawn
     * over the item's picture, whose background animates on Immortal items (issue #32, 1.1.14 log: of 259 Pick Ones the
     * left card was found again on 29 of the 30 with a Divine one and on 6 of the 229 with an Immortal one). Its words
     * stay: the card's other lines (the main stat among them) pin the level, which the parser settles from it.
     */
    static final class Left {
        final String text;
        final List<PickParser.Box> words;
        final int[][] rects;
        final int[][] px;
        final boolean[] loose;
        final String[] lines;

        Left(String text, List<PickParser.Box> words, int[][] rects, int[][] px, boolean[] loose, String[] lines) {
            this.text = text;
            this.words = words;
            this.rects = rects;
            this.px = px;
            this.loose = loose;
            this.lines = lines;
        }
    }

    /** What read() did. */
    public static final class Outcome {
        /** The lines the models read (the cards' areas). */
        public final PaddleOcr.Result result;
        /** The frame's words for the handlers: the fixed ones, the left card's and the right card's. */
        public final List<PickParser.Box> boxes;
        /** Why the frame must be read whole after all; null: the reading stands. */
        public final String fallback;
        public final boolean leftKnown;
        /** The words of boxes not read now: the layout's fixed ones and a known left card's. */
        public final List<PickParser.Box> kept;
        /**
         * A left card read although one with the same text was kept: which of its kept lines was not found again
         * ("main stat line"), for the log (missed()); null otherwise.
         */
        public String leftMiss;

        Outcome(PaddleOcr.Result result, List<PickParser.Box> kept, List<PickParser.Box> boxes, String fallback, boolean leftKnown) {
            this.result = result;
            this.kept = kept;
            this.boxes = boxes;
            this.fallback = fallback;
            this.leftKnown = leftKnown;
        }

        /** The words' text, one line under another (as OcrWords.text). */
        public String text() {
            StringBuilder sb = new StringBuilder();
            for (PickParser.Box b : boxes) sb.append(sb.length() > 0 ? "\n" : "").append(b.text);
            return sb.toString();
        }
    }

    public boolean known() {
        return !layouts.isEmpty();
    }

    /** The lines kept from the last card read are not used again (a bench reads one frame twice). */
    void clearCache() {
        cache.clear();
    }

    public void forget() {
        layouts = new ArrayList<>();
        lefts.clear();
        seenLefts.clear();
        cache.clear();
    }

    /** Why the card read is off for the rest of the run, or null while it is on. */
    public String off() {
        return offWhy;
    }

    /**
     * An audit's result (OCR thread): any difference between the cards read alone and the whole read forgets every
     * layout and left card and turns the card read off for the rest of the run, since a wrong read cannot be undone
     * in the game.
     *
     * @param cards the card reading's words (Outcome.boxes)
     * @param whole the whole read's words
     * @return the differences, "" when none (compare())
     */
    public String audit(List<PickParser.Box> cards, List<PickParser.Box> whole) {
        String diff = compare(cards, whole);
        String counted = counted(cards, whole);
        if (!counted.isEmpty()) {
            if (AUDIT_EVERY == 1) forgetLefts();   // the whole read went on to the handlers: keep measuring
            else {
                forget();
                offWhy = counted;
            }
        }
        return diff;
    }

    /**
     * The differences that turn the card read off: compare() without those that are not a card read's error. A level
     * difference is left out, since a card reading stands only with levels that fit their main stats (unsure()) and the
     * handlers work the level out again from the main stat (ItemMath.refine); so is a whole read that does not parse.
     */
    static String counted(List<PickParser.Box> a, List<PickParser.Box> b) {
        PickParser.Pick p = PickParser.parse(a), q = PickParser.parse(b);
        if (p != null && q == null) return "";
        if (p == null || q == null) return compare(a, b);
        List<String> d = new ArrayList<>();
        for (String x : compare(a, b).split("; "))
            if (!x.isEmpty() && !x.matches("(left|right) card level \\d+ / \\d+")) d.add(x);
        return String.join("; ", d);
    }

    /**
     * After a read the handlers had: a Pick One read whole teaches the layout; a Pick One whose left card was read
     * keeps that card's lines once two different Pick Ones read it alike.
     *
     * @param lines the frame's lines (a whole read, or the cards' lines of read())
     * @param px the frame, ARGB, w x h
     * @param cover cells the app's overlay covers (OverlayCover), or null
     */
    public void learn(List<PaddleOcr.Line> lines, int[] px, int w, int h, boolean whole, boolean[] cover) {
        learn(lines, null, px, w, h, whole, cover);
    }

    /**
     * @param extra words of the frame not among lines (a card read's fixed words), or null
     * @param whole lines are the whole frame's: the layout may be learned from them
     */
    public void learn(List<PaddleOcr.Line> lines, List<PickParser.Box> extra, int[] px, int w, int h, boolean whole, boolean[] cover) {
        if (offWhy != null) return;
        List<PickParser.Box> boxes = OcrWords.boxes(lines);
        if (extra != null) boxes.addAll(extra);
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null || p.leftChoose == null || p.rightChoose == null) return;
        int[][] cards = cards(p, w, h);
        if (whole && !p.suspect) {
            List<PickParser.Box> fixed = List.of(p.leftHeader, p.rightHeader, p.leftChoose, p.rightChoose);
            int[][] marks = new int[4][];
            int usable = 0;
            for (int i = 0; i < 4; i++) {
                marks[i] = marks(fixed.get(i), px, w, h, cover);
                if (seenShare(marks[i]) >= MARK_SEEN) usable++;
            }
            // a layout whose marks are mostly under the overlay could never be matched
            if (usable >= MARKS_MIN) {
                Layout n = new Layout(w, h, fixed, cards, marks);
                List<Layout> next = new ArrayList<>();
                next.add(n);
                for (Layout o : layouts) if (!sameGeometry(o, n) && next.size() < KEPT_LAYOUTS) next.add(o);
                layouts = next;
            }
        }
        if (p.suspect || p.left.unreadable > 0 || p.left.level > ItemMath.MAX_LEVEL) return;
        String text = p.left.describe() + "|" + p.left.rarity + "|" + p.left.level + "|" + p.left.weaponType;
        String where = p.right.describe() + "|" + p.right.rarity + "|" + p.right.level + "|" + p.right.weaponType + "|" + cards[0][1];
        if (!agreed(text, where)) return;
        List<PaddleOcr.Line> mine = new ArrayList<>();
        for (PaddleOcr.Line l : lines) if (inside(l, cards[0]) && !power(l.text) && l.score >= OcrWords.MIN_SCORE) mine.add(l);
        if (mine.isEmpty()) return;
        int[][] rects = new int[mine.size()][], kept = new int[mine.size()][];
        boolean[] loose = new boolean[mine.size()];
        String[] texts = new String[mine.size()];
        for (int i = 0; i < mine.size(); i++) {
            PaddleOcr.Line l = mine.get(i);
            texts[i] = l.text;
            loose[i] = PickParser.levelLabel(l.text);
            rects[i] = new int[]{Math.max(0, l.left()), Math.max(0, l.top()), Math.min(w, l.right() + 1), Math.min(h, l.bottom() + 1)};
            if (!loose[i] && covered(rects[i], cover, w)) return;
            kept[i] = patch(px, w, rects[i]);
        }
        for (Iterator<Left> it = lefts.iterator(); it.hasNext(); ) if (it.next().text.equals(text)) it.remove();
        lefts.addFirst(new Left(text, OcrWords.boxes(mine), rects, kept, loose, texts));
        while (lefts.size() > KEPT_LEFT) lefts.removeLast();
    }

    /**
     * The left card read as text on the Pick One where: true when another Pick One (another right card or height) read
     * it the same before. Frames of the one Pick One do not count.
     */
    private boolean agreed(String text, String where) {
        for (Iterator<String[]> it = seenLefts.iterator(); it.hasNext(); ) {
            String[] s = it.next();
            if (!s[0].equals(text)) continue;
            if (!s[1].equals(where)) return true;
            it.remove();
            break;
        }
        seenLefts.addFirst(new String[]{text, where});
        while (seenLefts.size() > KEPT_LEFT) seenLefts.removeLast();
        return false;
    }

    /** The kept left cards are dropped. */
    public void forgetLefts() {
        lefts.clear();
        seenLefts.clear();
    }

    /** Same screen, headers and buttons within a few pixels: the same layout (learned again). */
    private static boolean sameGeometry(Layout a, Layout b) {
        if (a.w != b.w || a.h != b.h) return false;
        for (int i = 0; i < a.fixed.size(); i++)
            if (Math.abs(a.fixed.get(i).cy() - b.fixed.get(i).cy()) > 4 || Math.abs(a.fixed.get(i).cx() - b.fixed.get(i).cx()) > 4) return false;
        return true;
    }

    /** The learned Pick One layout the thinned frame shows, or null (looking thread). */
    public Layout match(Thin thin, int w, int h) {
        if (offWhy != null) return null;
        for (Layout l : layouts) if (matches(l, thin, w, h)) return l;
        return null;
    }

    static boolean matches(Layout l, Thin thin, int w, int h) {
        if (l.w != w || l.h != h) return false;
        int compared = 0;
        for (int i = 0; i < l.fixed.size(); i++) {
            PickParser.Box b = l.fixed.get(i);
            int[] m = l.marks[i];
            int k = 0, seen = 0, off = 0;
            for (int y = up(b.t, STEP_Y); y < b.b; y += STEP_Y)
                for (int x = up(b.l, STEP_X); x < b.r; x += STEP_X, k++) {
                    // covered now, or when the layout was learned
                    if (m[k] == UNKNOWN || thin.covered(x, y)) continue;
                    seen++;
                    if (differs(thin.argb(x, y), m[k])) off++;
                }
            // mostly under the app's overlay (the star on the advised Choose): not compared
            if (k == 0 || seen < MARK_SEEN * k) continue;
            if (off > MARK_OFF * seen) return false;
            compared++;
        }
        return compared >= MARKS_MIN;
    }

    /**
     * The cards read alone (OCR thread). The caller reads the frame whole when the outcome has a fallback.
     *
     * @param cover cells the app's overlay covers (OverlayCover), or null
     */
    public Outcome read(Layout l, int[] argb, int w, int h, PaddleOcr.Config cfg, PaddleOcr.Runner det, PaddleOcr.Runner rec,
                        String[] chars, PaddleOcr.Runner rec2, String[] chars2, boolean[] cover) throws Exception {
        long t0 = System.nanoTime();
        PaddleOcr.Result r = new PaddleOcr.Result();
        r.mode = "cards";
        if (l == null || l.w != w || l.h != h) return new Outcome(r, new ArrayList<>(), new ArrayList<>(), "no layout", false);
        List<PickParser.Box> left = leftOf(argb, w, h, cover);
        int[] size = PaddleOcr.detSize(w, h, cfg.limitType, cfg.side);
        List<float[]> quads = new ArrayList<>();
        for (int c = left == null ? 0 : 1; c < 2; c++) {
            int[] a = l.cards[c], part = part(a, w, h, size[0], size[1]);
            for (float[] q : PaddleOcr.detect(argb, w, h, cfg, det, r, part[0], part[1], part[2] - part[0], part[3] - part[1]))
                if (centreIn(q, a)) quads.add(q);
        }
        r.boxes = quads.size();
        PaddleOcr.readLines(argb, w, h, quads, cfg, rec, chars, rec2, chars2, cache, r);
        cache.endFrame();
        List<PickParser.Box> kept = new ArrayList<>(l.fixed);
        if (left != null) kept.addAll(left);
        List<PickParser.Box> boxes = new ArrayList<>(kept);
        boxes.addAll(OcrWords.boxes(r.lines));
        r.totalMs = Math.round((System.nanoTime() - t0) / 1e6);
        r.why = left != null ? "left card known" : "both cards";
        Outcome o = new Outcome(r, kept, boxes, unsure(boxes, r.lines), left != null);
        if (left == null && !lefts.isEmpty()) o.leftMiss = missed(boxes, argb, w, h, cover);
        return o;
    }

    /** Why a card reading cannot stand, or null. */
    static String unsure(List<PickParser.Box> boxes, List<PaddleOcr.Line> lines) {
        for (PaddleOcr.Line x : lines)
            if (x.score >= OcrWords.MIN_SCORE && x.score < MIN_SCORE && stat(x.text)) return "low score";
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null) return "not parsed";
        if (p.suspect) return "unreadable line";
        if (p.left.level > ItemMath.MAX_LEVEL || p.right.level > ItemMath.MAX_LEVEL) return "level out of range";
        // a level the parser could not settle from the main stat (PickParser.parse): a whole read may read the badge
        if (!ItemMath.levelFits(p.left)) return "left card level does not fit the main stat";
        if (!ItemMath.levelFits(p.right)) return "right card level does not fit the main stat";
        return null;
    }

    /** A stat line: a number with a percent sign or a K / M / B (not a level badge, a name or a power row). */
    static boolean stat(String text) {
        String n = PickParser.normalize(text);
        return n.matches(".*\\d.*") && (n.contains("%") || n.matches(".*(damage|health).*\\d.*[kmb].*")) && !power(text);
    }

    /**
     * The words of a kept left card found on this frame, moved to where it is now, or null. The game centres the
     * cards, so the same card sits higher or lower with another right card (desktop: 58 pixels between two Pick Ones
     * of one phone): its lines are looked for up to SHIFT of the screen's height above and below their place.
     */
    List<PickParser.Box> leftOf(int[] argb, int w, int h, boolean[] cover) {
        int most = (int) (SHIFT * h);
        for (Iterator<Left> it = lefts.iterator(); it.hasNext(); ) {
            Left l = it.next();
            for (int d = 0; d <= 2 * most; d++) {
                int dy = d % 2 == 0 ? d / 2 : -(d + 1) / 2;
                if (!same(l, argb, w, h, cover, dy)) continue;
                it.remove();
                lefts.addFirst(l);
                List<PickParser.Box> words = new ArrayList<>();
                for (PickParser.Box b : l.words) words.add(new PickParser.Box(b.text, b.l, b.t + dy, b.r, b.b + dy));
                return words;
            }
        }
        return null;
    }

    /** Share of the screen's height a kept left card is looked for above and below its place. */
    static final double SHIFT = 0.1;

    private static boolean same(Left l, int[] argb, int w, int h, boolean[] cover, int dy) {
        for (int i = 0; i < l.rects.length; i++) if (!l.loose[i] && lineOff(l, i, argb, w, h, cover, dy, true) != 0) return false;
        return true;
    }

    /**
     * Kept line i of l at dy: 0 where it matches, else -1 (off the frame or under the overlay) or the count of its
     * pixels over HARD plus those over SOFT beyond SOFT_SHARE (at least 1).
     *
     * @param quick stop at the first pixel that decides
     */
    private static int lineOff(Left l, int i, int[] argb, int w, int h, boolean[] cover, int dy, boolean quick) {
        int[] r = l.rects[i], p = l.px[i];
        int[] at = {r[0], r[1] + dy, r[2], r[3] + dy};
        if (at[1] < 0 || at[3] > h || covered(at, cover, w)) return -1;
        int k = 0, soft = 0, hard = 0, most = (int) (SOFT_SHARE * p.length);
        for (int y = at[1]; y < at[3]; y += KEEP_STEP)
            for (int x = at[0]; x < at[2]; x += KEEP_STEP) {
                int diff = diff(argb[y * w + x], p[k++]);
                if (diff > HARD) hard++;
                else if (diff > SOFT) soft++;
                if (quick && (hard > 0 || soft > most)) return 1;
            }
        return hard + Math.max(0, soft - most);
    }

    /**
     * Issue #32: a left card was read whose text a kept one has: which kept line kept it from being found again, at
     * the shift where the read found its first line (and one pixel up and down). "level badge line", "rarity line",
     * "name line", "main stat line", "sub stat line", "other line", "a line under the overlay or off the frame", or
     * "not found again on the frame" when no read line gave the shift; null when no kept card has this text.
     */
    String missed(List<PickParser.Box> boxes, int[] argb, int w, int h, boolean[] cover) {
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null) return null;
        String text = p.left.describe() + "|" + p.left.rarity + "|" + p.left.level + "|" + p.left.weaponType;
        Left l = null;
        for (Left x : lefts) if (x.text.equals(text)) l = x;
        if (l == null) return null;
        Integer dy = null;
        // the read's first word that a kept word has, at its x: how far the card moved
        for (PickParser.Box k : l.words) {
            if (dy != null) break;
            if (PickParser.levelLabel(k.text)) continue;
            for (PickParser.Box b : boxes)
                if (b.text.equals(k.text) && Math.abs(b.l - k.l) <= 4 && b != k) {
                    dy = b.t - k.t;
                    break;
                }
        }
        if (dy == null) return "not found again on the frame";
        String worst = null;
        int most = 0;
        for (int i = 0; i < l.rects.length; i++) {
            if (l.loose[i]) continue;
            int best = Integer.MAX_VALUE;
            for (int d = dy - 1; d <= dy + 1; d++) {
                int off = lineOff(l, i, argb, w, h, cover, d, false);
                best = Math.min(best, off < 0 ? Integer.MAX_VALUE - 1 : off);
            }
            if (best > most) {
                most = best;
                worst = best == Integer.MAX_VALUE - 1 ? "a line under the overlay or off the frame" : kind(l.lines[i]) + " line";
            }
        }
        return worst == null ? "every line matches at the read's place" : worst;
    }

    /** What a card's line is, for the log. */
    static String kind(String text) {
        String n = PickParser.normalize(text);
        if (PickParser.levelLabel(text)) return "level badge";
        if (PickParser.isRarity(n)) return "rarity";
        if (n.matches("^(damage|health).*\\d.*")) return "main stat";
        if (PickParser.looksLikeStat(n)) return "sub stat";
        return n.matches(".*\\d.*") ? "other" : "name";
    }

    /**
     * A kept left line matches where no pixel differs by more than HARD in a channel and at most SOFT_SHARE of them by
     * more than SOFT. The same card one Pick One higher or lower is drawn a fraction of a pixel off: on the desktop
     * (2026-12-20, one equipped item on two Pick Ones 57 pixels apart) its text lines differed by more than 16 in 10 to
     * 25% of their pixels, by more than 48 in 0.2 to 0.5%, by more than 96 in none; one pixel further off, by more than
     * 96 in 0 to 352 pixels a line. Another digit changes a stroke from the text's colour to the card's (over 96).
     */
    static final int SOFT = 48, HARD = 96;
    static final double SOFT_SHARE = 0.01;

    private static int diff(int p, int q) {
        return Math.max(Math.abs((p >> 16 & 255) - (q >> 16 & 255)),
                Math.max(Math.abs((p >> 8 & 255) - (q >> 8 & 255)), Math.abs((p & 255) - (q & 255))));
    }

    /**
     * Fields where two readings of one Pick One differ (the cards' items, the Choose buttons' places), each with the
     * card reading's value first and the whole read's second; "" when none.
     */
    public static String compare(List<PickParser.Box> a, List<PickParser.Box> b) {
        PickParser.Pick p = PickParser.parse(a), q = PickParser.parse(b);
        if (p == null || q == null) return p == q ? "" : (p == null ? "card read not parsed" : "whole read not parsed");
        List<String> d = new ArrayList<>();
        item("left card", p.left, q.left, d);
        item("right card", p.right, q.right, d);
        if (far(p.leftChoose, q.leftChoose)) d.add("left Choose button at " + at(p.leftChoose) + " / " + at(q.leftChoose));
        if (far(p.rightChoose, q.rightChoose)) d.add("right Choose button at " + at(p.rightChoose) + " / " + at(q.rightChoose));
        if (p.suspect != q.suspect) d.add("unsure " + p.suspect + " / " + q.suspect);
        return String.join("; ", d);
    }

    private static void item(String side, Item a, Item b, List<String> d) {
        if (!a.name.equals(b.name)) d.add(side + " name '" + a.name + "' / '" + b.name + "'");
        if (!String.valueOf(a.rarity).equals(String.valueOf(b.rarity))) d.add(side + " rarity " + a.rarity + " / " + b.rarity);
        if (a.level != b.level) d.add(side + " level " + a.level + " / " + b.level);
        if (a.flatDamage != b.flatDamage) d.add(side + " damage " + num(a.flatDamage) + " / " + num(b.flatDamage));
        if (a.flatHealth != b.flatHealth) d.add(side + " health " + num(a.flatHealth) + " / " + num(b.flatHealth));
        if (!String.valueOf(a.weaponType).equals(String.valueOf(b.weaponType))) d.add(side + " weapon type " + a.weaponType + " / " + b.weaponType);
        Map<String, Double> x = new TreeMap<>(a.pct), y = new TreeMap<>(b.pct);
        if (!x.equals(y)) d.add(side + " sub stats " + x + " / " + y);
        if (a.unreadable != b.unreadable) d.add(side + " unreadable lines " + a.unreadable + " / " + b.unreadable);
    }

    private static String num(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static String at(PickParser.Box b) {
        return b == null ? "none" : b.cx() + "," + b.cy();
    }

    private static boolean far(PickParser.Box a, PickParser.Box b) {
        if (a == null || b == null) return a != b;
        return Math.abs(a.cx() - b.cx()) > a.h() || Math.abs(a.cy() - b.cy()) > a.h();
    }

    /** Text areas {x0, y0, x1, y1}: the left card's, the right card's (PickFont.cards, header to Choose button). */
    static int[][] cards(PickParser.Pick p, int w, int h) {
        int[][] c = PickFont.cards(p, w, h);
        return new int[][]{{c[0][0], c[0][2], c[0][1], c[0][3]}, {c[1][0], c[1][2], c[1][1], c[1][3]}};
    }

    /** A card's text area in detection input pixels, MARGIN wider and cut on 32 pixel steps: {x0, y0, x1, y1}. */
    static int[] part(int[] a, int w, int h, int dw, int dh) {
        return new int[]{
                Math.max(0, Math.floorDiv((int) Math.floor(a[0] * (double) dw / w) - MARGIN, 32) * 32),
                Math.max(0, Math.floorDiv((int) Math.floor(a[1] * (double) dh / h) - MARGIN, 32) * 32),
                Math.min(dw, -Math.floorDiv(-((int) Math.ceil(a[2] * (double) dw / w) + MARGIN), 32) * 32),
                Math.min(dh, -Math.floorDiv(-((int) Math.ceil(a[3] * (double) dh / h) + MARGIN), 32) * 32)};
    }

    private static boolean centreIn(float[] q, int[] a) {
        double[] b = Tracker.bounds(q);
        double cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2;
        return cx >= a[0] && cx < a[2] && cy >= a[1] && cy < a[3];
    }

    private static boolean inside(PaddleOcr.Line l, int[] a) {
        return centreIn(l.quad, a);
    }

    /** A power row ("31.53T", "X 30.04T", "-1.49T"): it follows the player's power, not the item. */
    static boolean power(String text) {
        String n = PickParser.normalize(text);
        return n.matches("^[x×*+-]?\\d+(\\.\\d+)?[kmbtqsond]$") || (n.matches(".*\\d.*[bmtq]$") && n.replaceAll("[^a-z]", "").length() <= 2);
    }

    /** A fixed box's pixels on the thinned grid; UNKNOWN where the overlay covered them or off the frame. */
    private static int[] marks(PickParser.Box b, int[] px, int w, int h, boolean[] cover) {
        List<Integer> out = new ArrayList<>();
        for (int y = up(b.t, STEP_Y); y < b.b; y += STEP_Y)
            for (int x = up(b.l, STEP_X); x < b.r; x += STEP_X) {
                boolean inside = x < w && y < h && x >= 0 && y >= 0;
                out.add(inside && !coveredAt(x, y, cover, w) ? px[y * w + x] | 0xFF000000 : UNKNOWN);
            }
        int[] m = new int[out.size()];
        for (int i = 0; i < m.length; i++) m[i] = out.get(i);
        return m;
    }

    /** Share of a mark's pixels known (not covered when learned). */
    private static double seenShare(int[] m) {
        if (m.length == 0) return 0;
        int n = 0;
        for (int v : m) if (v != UNKNOWN) n++;
        return n / (double) m.length;
    }

    private static boolean coveredAt(int x, int y, boolean[] cover, int w) {
        if (cover == null) return false;
        int c = OverlayCover.cell(x, y, w);
        return c >= 0 && c < cover.length && cover[c];
    }

    private static int[] patch(int[] px, int w, int[] r) {
        int n = ((r[2] - r[0] + KEEP_STEP - 1) / KEEP_STEP) * ((r[3] - r[1] + KEEP_STEP - 1) / KEEP_STEP), k = 0;
        int[] out = new int[n];
        for (int y = r[1]; y < r[3]; y += KEEP_STEP) for (int x = r[0]; x < r[2]; x += KEEP_STEP) out[k++] = px[y * w + x];
        return out;
    }

    private static boolean covered(int[] r, boolean[] cover, int w) {
        if (cover == null) return false;
        for (int y = r[1]; y < r[3]; y += 8)
            for (int x = r[0]; x < r[2]; x += 8) {
                int c = OverlayCover.cell(x, y, w);
                if (c >= 0 && c < cover.length && cover[c]) return true;
            }
        int c = OverlayCover.cell(r[2] - 1, r[3] - 1, w);
        return c >= 0 && c < cover.length && cover[c];
    }

    private static int up(int v, int step) {
        return Math.max(0, (v + step - 1) / step * step);
    }

    static boolean differs(int p, int q) {
        return Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > TOL || Math.abs((p >> 8 & 255) - (q >> 8 & 255)) > TOL
                || Math.abs((p & 255) - (q & 255)) > TOL;
    }

    /**
     * How a frame was read, for the journal's pick record: "cards" (both cards read alone), "left known" (the right card
     * read alone), "audit" (both ways, the whole read handed on), "fallback:<why>" (the card reading was not sure, the
     * frame was read whole), or without a card read the Tracker's mode ("whole", "parts", "unchanged").
     *
     * @param po the card read tried on the frame, or null
     * @param audited the frame was read both ways and the whole read handed on
     * @param r the reading handed to the handlers
     */
    public static String readClass(Outcome po, boolean audited, PaddleOcr.Result r) {
        if (po == null) return "same".equals(r.mode) ? "unchanged" : String.valueOf(r.mode);
        if (po.fallback != null) return "fallback:" + po.fallback;
        if (audited) return "audit";
        return po.leftKnown ? "left known" : "cards";
    }

    /**
     * What the log's "Text reader" line says of the Pick Ones (issue #26): how many came, how many were read by their
     * cards (left card known or read), how many went to a whole read and why, the audits and their differences.
     */
    public static final class Tally {
        private int picks, cards, leftKnown, audits, auditDiffs;
        /** Second readings of a Pick One from a read frame, and those that differed from the first. */
        private int seconds, secondsDiffered;
        /** Pick Ones of the run whose cards were read and stood (or were audited): the audit counter. */
        private int picksRun;
        private final Map<String, Integer> fallbacks = new TreeMap<>();
        /** Left cards read although kept, by the kept line that was not found again (Outcome.leftMiss). */
        private final Map<String, Integer> misses = new TreeMap<>();

        /** A Pick One came (first sighting). */
        public void pick() {
            picks++;
        }

        /**
         * The fresh Pick One about to be read by its cards is to be read both ways too: the first of the run, then every
         * AUDIT_EVERY-th. Asking spends nothing: see spent().
         */
        public boolean auditDue(boolean fresh) {
            return fresh && picksRun % AUDIT_EVERY == 0;
        }

        /**
         * A fresh Pick One's card read is over. One that fell back to a whole read does not count: its cards' reading was
         * not used, so the audit it was due stays due for the next one.
         */
        public void spent(boolean fresh, Outcome o) {
            if (fresh && o != null && o.fallback == null) picksRun++;
        }

        public void read(Outcome o) {
            if (o.leftMiss != null) misses.merge(o.leftMiss, 1, Integer::sum);
            if (o.fallback != null) fallbacks.merge(o.fallback, 1, Integer::sum);
            else {
                cards++;
                if (o.leftKnown) leftKnown++;
            }
        }

        /** A Pick One read for the first time was read again from a read frame (ScreenHost.pickSecondReading). */
        public void second(boolean differed) {
            seconds++;
            if (differed) secondsDiffered++;
        }

        public void audit(String diff) {
            audits++;
            if (!diff.isEmpty()) auditDiffs++;
        }

        public void clear() {
            picks = cards = leftKnown = audits = auditDiffs = seconds = secondsDiffered = 0;
            fallbacks.clear();
            misses.clear();
        }

        /**
         * "; Pick Ones 11, the window's app CPU (all its work, not only these) per Pick One 0.52 s; Pick One frames read
         * by their cards 18 (left card known 15, read 3), ..." or "".
         */
        public String part(long cpuMs) {
            int fell = 0;
            for (int v : fallbacks.values()) fell += v;
            if (picks == 0 && cards == 0 && fell == 0 && seconds == 0) return "";
            StringBuilder sb = new StringBuilder("; Pick Ones ").append(picks);
            if (picks > 0)
                sb.append(String.format(Locale.US, ", the window's app CPU (all its work, not only these) per Pick One %.2f s", cpuMs / 1000.0 / picks));
            sb.append("; Pick One frames read by their cards ").append(cards).append(" (left card known ").append(leftKnown)
                    .append(", read ").append(cards - leftKnown).append(')');
            if (fell > 0) {
                sb.append(", read whole after a card read ").append(fell).append(" (");
                boolean first = true;
                for (Map.Entry<String, Integer> e : fallbacks.entrySet()) {
                    sb.append(first ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
                    first = false;
                }
                sb.append(')');
            }
            if (!misses.isEmpty()) {
                int n = 0;
                for (int v : misses.values()) n += v;
                sb.append("; left card kept but not found again ").append(n).append(" (").append(ReaderStats.tally(misses)).append(')');
            }
            if (audits > 0) sb.append("; audits ").append(audits).append(" (differences ").append(auditDiffs).append(')');
            if (seconds > 0) sb.append("; first and second reading of a Pick One differed ").append(secondsDiffered).append(" of ").append(seconds);
            return sb.toString();
        }
    }
}
