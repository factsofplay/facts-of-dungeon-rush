package com.factsofplay.dungeonrush;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.factsofplay.dungeonrush.engine.Evaluator;
import com.factsofplay.dungeonrush.engine.OverlayCover;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.ui.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * Transparent, non-touchable layer over the game, drawn in the game's own style:
 * a dark outlined panel with the verdict above the cards, and a big star on the
 * recommended "Choose" button. Coordinates arrive in screen pixels.
 */
public class OverlayView extends View {
    private static final int KEEP_BLUE = Color.rgb(91, 184, 255);

    private Evaluator.Result result;
    private PickParser.Pick pick;
    private String message;
    private boolean autoPending;
    private final int[] loc = new int[2];

    private final Paint panelFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipValue = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    public OverlayView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        panelFill.setColor(Color.argb(246, 43, 43, 46));
        panelLine.setColor(Theme.OUTLINE);
        title.setTypeface(Theme.heavy(c));
        title.setTextSize(21 * d);
        caption.setTypeface(Theme.semi(c));
        caption.setTextSize(12 * d);
        caption.setColor(Theme.TEXT_DIM);
        chipFill.setColor(Theme.TILE);
        chipLabel.setTypeface(Theme.semi(c));
        chipLabel.setTextSize(11.5f * d);
        chipLabel.setColor(Color.rgb(215, 215, 220));
        chipValue.setTypeface(Theme.heavy(c));
        chipValue.setTextSize(15 * d);
        noticeText.setTypeface(Theme.semi(c));
        noticeText.setColor(Color.WHITE);
        noticeText.setTextSize(13 * d);
        noticeFill.setColor(Color.argb(238, 30, 30, 33));
    }

    public void setAutoPending(boolean on) {
        autoPending = on;
        invalidate();
    }

    public void show(PickParser.Pick p, Evaluator.Result r, String msg) {
        autoPending = false;
        pick = p;
        result = r;
        message = msg;
        note("Pick One", r != null ? "verdict" : PickScreen.READING.equals(msg) ? "reading" : "no advice", null);
        invalidate();
    }

    // ---- what the overlay shows, for the log (issue #20) ----
    private final com.factsofplay.dungeonrush.engine.OverlayLog shownLog = new com.factsofplay.dungeonrush.engine.OverlayLog();
    /** Where its lines go (CaptureService: the journal); null: nowhere. */
    java.util.function.Consumer<String> logSink;

    private void note(String part, String what, String why) {
        String line = shownLog.set(part, what, why, android.os.SystemClock.uptimeMillis());
        java.util.function.Consumer<String> sink = logSink;
        if (line != null && sink != null) sink.accept(line);
    }

    /** The opponent list's tags in one word ("5 tags: 1 %, 4 ?"), or null. */
    private static String tagsOf(Pvp p) {
        if (p == null) return null;
        int values = 0, unknown = 0;
        for (Tag t : p.tags) if (t.small == null) values++; else unknown++;
        String tags = com.factsofplay.dungeonrush.engine.OverlayLog.tags(values, unknown);
        return tags == null || p.note == null ? tags : tags + ", with a message under the list";
    }

    private static String panelOf(Pvp p) {
        if (p == null) return null;
        if (!Double.isNaN(p.win)) return "win panel";
        return p.bottom > p.top && p.title != null ? "text panel" : null;
    }

    /** PvP drawing: a panel (profile popup) and/or small chips next to rows (opponent list). Screen pixels. */
    public static final class Pvp {
        public String title, line1, line2, line3;
        public int titleColor = Color.WHITE;
        public float top, bottom;          // panel area; bottom <= top = no panel
        public final java.util.List<Tag> tags = new java.util.ArrayList<>();
        /** The opponent list: what to do when no row is worth a ticket now, in this area (screen pixels), or null. */
        public String note;
        public int[] noteArea;
        public int noteColor = Color.WHITE;
        /**
         * An opponent's profile (2026-11-28, the user: "too much text, nothing stands out"): the win chance big, how
         * many of his items / pets were read as badges, at most one warning; the items and pets not read yet are
         * marked on the game's own tiles. NaN = not a profile panel.
         */
        public double win = Double.NaN;
        public int itemsRead, itemsTotal = 8, petsRead, petsTotal;
        /** His results against me ("1G 2M"), or null. */
        public String record;
        public String warn;
        /** Marks on his tiles and pets: {x, y, radius, read (1/0)} in screen pixels. */
        public final java.util.List<float[]> marks = new java.util.ArrayList<>();
        /** The Cloaks screen: what switching changes (win points; NaN = not a cloak pill), the verdict, a tie. */
        public double capeDiff = Double.NaN;
        public boolean capeSwitch, capeTie;
        /** The outlook's 95% range is clear of zero: a tie still shows its sign (CapeAdvice.badge). */
        public boolean capeClear;
    }

    public static final class Tag {
        public final String big, small;
        public final int color;
        public final float right, cy;     // right edge and vertical centre
        public final boolean star;

        public Tag(String big, String small, int color, float right, float cy, boolean star) {
            this.big = big; this.small = small; this.color = color; this.right = right; this.cy = cy; this.star = star;
        }
    }

    private Pvp pvp;

    public void showPvp(Pvp p) {
        pvp = p;
        note("PvP list", tagsOf(p), "the profile's panel replaced them");
        note("PvP profile", panelOf(p), "the list's tags replaced it");
        invalidate();
    }

    private boolean popupOpen;

    /** One of his item / pet popups is open: the marks on his tiles would sit on top of it. */
    public void setPopupOpen(boolean on) {
        if (popupOpen == on) return;
        popupOpen = on;
        invalidate();
    }

    public void clearPvp() {
        clearPvp(null);
    }

    /** @param why why the PvP tags or panel go, for the log */
    public void clearPvp(String why) {
        if (pvp == null) return;
        pvp = null;
        note("PvP list", null, why);
        note("PvP profile", null, why);
        invalidate();
    }

    public void clear() {
        clear(null);
    }

    /** @param why why the Pick One verdict goes, for the log */
    public void clear(String why) {
        if (pick == null && result == null && message == null) return;
        pick = null;
        result = null;
        message = null;
        note("Pick One", null, why);
        invalidate();
    }

    // ---- notices (instead of Toasts) ----
    // Android 12+ drops an app's Toasts beyond 3 in 20 s / 5 in 42 s / 6 in 68 s (NotificationManagerService
    // TOAST_RATE_LIMITS): opening pets one after another lost some "Pet güncellendi" messages. The overlay has no limit.

    static final long NOTICE_MS = 2600;
    static final int NOTICE_QUEUE = 3;
    private final java.util.ArrayDeque<String> notices = new java.util.ArrayDeque<>();
    private String notice;
    private final Paint noticeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noticeFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** A short message at the bottom of the screen for ~2.6 s; later ones wait their turn (at most 3 waiting). */
    public void notice(String m) {
        if (m == null || m.isEmpty()) return;
        while (notices.size() >= NOTICE_QUEUE) notices.pollFirst();   // the newest matter most
        notices.add(m);
        if (notice == null) nextNotice();
    }

    /**
     * A status line ("Pet updated: ...") that replaces whatever is on screen at once, and drops the ones waiting
     * (2026-12-07, the user: "I'm on the 5th pet while it still shows the 1st one's message": a pet read every ~2 s,
     * each line queued for 4-5 s, 900 ms + 55 ms per letter).
     *
     * @param read a sentence to read, not a line to glance at: it stays as long as a notice of its length
     */
    public void status(String m, boolean read) {
        if (m == null || m.isEmpty()) return;
        notices.clear();
        notices.add(m);
        nextNotice(read ? -1 : NOTICE_MS);
    }

    private void nextNotice() {
        nextNotice(-1);
    }

    /** Bumped for every notice shown: a timer of an earlier one does not end a later one. */
    private int noticeGen;

    private void nextNotice(long ms) {
        notice = notices.poll();
        invalidate();
        int gen = ++noticeGen;
        // a longer one (a first-time tip) stays longer, up to 8 s
        if (notice != null) postDelayed(() -> { if (gen == noticeGen) nextNotice(); },
                ms > 0 ? ms : Math.max(NOTICE_MS, Math.min(8000, 900 + 55L * notice.length())));
    }

    private void drawNotice(Canvas c) {
        if (notice == null) return;
        float maxW = getWidth() - 56 * d;
        java.util.List<String> lines = wrap(notice, noticeText, maxW);
        while (lines.size() > 5) lines.remove(lines.size() - 1);
        float lh = 17 * d, wMax = 0;
        for (String l : lines) wMax = Math.max(wMax, noticeText.measureText(l));
        float bw = wMax + 28 * d, bh = lines.size() * lh + 16 * d;
        float bottom = getHeight() - 118 * d, left = (getWidth() - bw) / 2;
        RectF box = new RectF(left, bottom - bh, left + bw, bottom);
        roundBox(c, box, 12 * d, 2.2f * d, noticeFill);
        float y = box.top + 8 * d + 13 * d;
        for (String l : lines) {
            c.drawText(l, (getWidth() - noticeText.measureText(l)) / 2, y, noticeText);
            y += lh;
        }
    }

    /**
     * A mark on a popup's picture (PvP item / pet popups): a green tick when the popup was read, a red cross when it
     * is open but could not be read.
     */
    private float[] tick;
    private boolean tickOk = true;
    private long tickUntil;
    private final Paint tickFill = new Paint(Paint.ANTI_ALIAS_FLAG), tickMark = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The tick stays while the popup is open (clearTick); this long at most, if the close is never seen. */
    static final long TICK_MS = 15000;

    public void tick(float[] corner) {
        tick(corner, true);
    }

    public void tick(float[] corner, boolean ok) {
        if (corner == null) return;
        tick = corner;
        tickOk = ok;
        tickUntil = android.os.SystemClock.uptimeMillis() + TICK_MS;
        invalidate();
        postDelayed(this::invalidate, TICK_MS + 20);
    }

    public void clearTick() {
        if (tick == null) return;
        tick = null;
        invalidate();
    }

    private void drawTick(Canvas c) {
        if (tick == null) return;
        if (android.os.SystemClock.uptimeMillis() > tickUntil) { tick = null; return; }
        getLocationOnScreen(loc);
        float x = tick[0] - loc[0], y = tick[1] - loc[1], r = Math.max(12 * d, tick[2] * 0.2f);
        tickFill.setColor(tickOk ? Color.rgb(46, 170, 70) : Color.rgb(214, 48, 49));
        c.drawCircle(x, y, r + 2.5f * d, panelLine);
        c.drawCircle(x, y, r, tickFill);
        tickMark.setColor(Color.WHITE);
        tickMark.setStyle(Paint.Style.STROKE);
        tickMark.setStrokeWidth(r * 0.28f);
        tickMark.setStrokeCap(Paint.Cap.ROUND);
        tickMark.setStrokeJoin(Paint.Join.ROUND);
        android.graphics.Path path = new android.graphics.Path();
        if (tickOk) {
            path.moveTo(x - r * 0.45f, y + r * 0.02f);
            path.lineTo(x - r * 0.1f, y + r * 0.38f);
            path.lineTo(x + r * 0.5f, y - r * 0.35f);
        } else {
            float k = r * 0.38f;
            path.moveTo(x - k, y - k);
            path.lineTo(x + k, y + k);
            path.moveTo(x + k, y - k);
            path.lineTo(x - k, y + k);
        }
        c.drawPath(path, tickMark);
    }

    @Override
    protected void onDraw(Canvas c) {
        drawAll(c);
        cover.drawn(coveredCells(), android.os.SystemClock.uptimeMillis());
    }

    private void drawAll(Canvas c) {
        drawMain(c);
        drawNotice(c);
        drawTick(c);
    }

    /** What this view covers on the screen, for the frames captured with it (FrameGate). */
    final OverlayCover cover = new OverlayCover();
    private android.graphics.Bitmap small;
    private int[] smallPx;

    /** The same drawing once more, a pixel for each cell: whatever is drawn here is covered, with a cell around it. */
    private boolean[] coveredCells() {
        getLocationOnScreen(loc);
        android.graphics.Point screen = new android.graphics.Point();
        getDisplay().getRealSize(screen);
        int cw = OverlayCover.cells(screen.x), ch = OverlayCover.cells(screen.y);
        if (small == null || small.getWidth() != cw || small.getHeight() != ch) {
            small = android.graphics.Bitmap.createBitmap(cw, ch, android.graphics.Bitmap.Config.ARGB_8888);
            smallPx = new int[cw * ch];
        }
        small.eraseColor(0);
        Canvas c = new Canvas(small);
        c.scale(1f / OverlayCover.CELL, 1f / OverlayCover.CELL);
        c.translate(loc[0], loc[1]);
        drawAll(c);
        small.getPixels(smallPx, 0, cw, 0, 0, cw, ch);
        return OverlayCover.around(smallPx, cw, ch);
    }

    private void drawMain(Canvas c) {
        if (pvp != null) drawPvp(c);
        if (cape != null) drawPvp(c, cape);
        if (mastery != null) drawPvp(c, mastery);
        if (runes != null) drawPvp(c, runes);
        if (pick == null) return;
        getLocationOnScreen(loc); // overlay may start below the status bar
        float ox = -loc[0], oy = -loc[1];
        float w = getWidth();

        boolean hasResult = result != null;
        boolean second = !hasResult || result.planShort != null || autoPending;
        float ph = (second ? 64 : 46) * d;
        float bottom = pick.leftHeader.t + oy - 10 * d;
        RectF panel = new RectF(14 * d, bottom - ph, w - 14 * d, bottom);
        roundBox(c, panel, 16 * d, 3 * d, panelFill);

        float padX = panel.left + 14 * d;
        float y = panel.top + (second ? 30 : 31) * d;
        if (!hasResult) {
            boolean reading = PickScreen.READING.equals(message);
            title.setColor(reading ? Theme.TEXT_DIM : Theme.YELLOW);
            Theme.outlinedText(c, com.factsofplay.dungeonrush.engine.T.t(reading ? "pick.reading" : "pick.none"), padX, y, title, 3.5f * d);
            c.drawText(message == null ? "" : com.factsofplay.dungeonrush.engine.T.t(message), padX, y + 21 * d, caption);
            return;
        }

        // verdict + score, coloured like the game's green / blue buttons
        String head, score;
        int col;
        switch (result.pick) {
            case RIGHT:
                head = com.factsofplay.dungeonrush.engine.T.t("pick.take");
                score = result.note != null ? com.factsofplay.dungeonrush.engine.T.t("pick.focus") : result.scoreShown(true);
                col = Theme.UP;
                break;
            case LEFT:
                head = com.factsofplay.dungeonrush.engine.T.t("pick.keep");
                score = result.note != null ? com.factsofplay.dungeonrush.engine.T.t("pick.focus") : result.scoreShown(false);
                col = KEEP_BLUE;
                break;
            default:
                head = com.factsofplay.dungeonrush.engine.T.t("pick.tie");
                score = com.factsofplay.dungeonrush.engine.T.t("pick.current");
                col = Color.WHITE;
        }
        title.setColor(col);
        Theme.outlinedText(c, head, padX, y, title, 3.5f * d);
        float sw = title.measureText(score);
        Theme.outlinedText(c, score, panel.right - 14 * d - sw, y, title, 3.5f * d);
        // the DPS / CAN / İYİLEŞME chips and "Sağdakini alırsan" are gone (2026-11-28): the verdict and its points say it
        if (result.planShort != null) {
            Paint pl = new Paint(caption);
            pl.setColor(Theme.YELLOW);
            String t = result.planShort.loc();
            float max = panel.width() - 28 * d;
            while (t.length() > 8 && pl.measureText(t) > max) t = t.substring(0, t.length() - 2);
            if (!t.equals(result.planShort.loc())) t = t + "…";
            c.drawText(t, padX, y + 20 * d, pl);
        } else if (autoPending) {
            Paint auto = new Paint(caption);
            auto.setTypeface(Theme.heavy(getContext()));
            auto.setColor(Theme.YELLOW);
            c.drawText(com.factsofplay.dungeonrush.engine.T.t("pick.autoing"), padX, y + 20 * d, auto);
        }

        // star on the recommended Choose button
        {   // tie: keep the equipped one (left)
            PickParser.Box b = result.pick == Evaluator.Pick.RIGHT ? pick.rightChoose : pick.leftChoose;
            if (b != null) {
                // OCR gives the word "Choose"; the button itself is wider and taller than the word.
                float btnRight = b.r + 0.30f * (b.r - b.l) + ox;
                float btnTop = b.t - 0.75f * (b.b - b.t) + oy;
                Theme.star(c, btnRight - 4 * d, btnTop - 2 * d, 24 * d, -14, Theme.STAR, 3.5f * d);
            }
        }
    }

    // ---- the Cloaks screen: a cloak that is not equipped against the equipped one (CapeAdvice) ----
    private Pvp cape;

    public void showCape(Pvp p) {
        cape = p;
        note("Cloak advice", "pill", null);
        invalidate();
    }

    public void clearCape() {
        if (cape == null) return;
        cape = null;
        note("Cloak advice", null, null);
        invalidate();
    }

    // ---- the Enchantment screen: where the runes should go (RuneAdvice) ----
    private Pvp runes;

    public void showRunes(Pvp p) {
        runes = p;
        note("Rune advice", p == null ? null : p.tags.size() + " tags", null);
        invalidate();
    }

    public void clearRunes() {
        if (runes == null) return;
        runes = null;
        note("Rune advice", null, null);
        invalidate();
    }

    // ---- the Mastery tab: a star on the one worth upgrading next (MasteryScreen) ----
    private Pvp mastery;

    public void showMastery(Pvp p) {
        mastery = p;
        note("Mastery star", p.tags.isEmpty() ? null : "star", "no suggestion on this frame");
        invalidate();
    }

    public void clearMastery() {
        if (mastery == null) return;
        mastery = null;
        note("Mastery star", null, null);
        invalidate();
    }

    private void drawPvp(Canvas c) {
        drawPvp(c, pvp);
    }

    private void drawPvp(Canvas c, Pvp p) {
        getLocationOnScreen(loc);
        float ox = -loc[0], oy = -loc[1];
        float w = getWidth();
        if (!Double.isNaN(p.capeDiff)) {
            drawCapePill(c, p, oy, w);
        } else if (!Double.isNaN(p.win)) {
            drawProfile(c, p, ox, oy, w);
        } else if (p.bottom > p.top && p.title != null) {
            // the lines are wrapped (not cut with "…"); the text shrinks until it fits between name and power
            float avail = p.bottom - p.top, padIn = 14 * d;
            float width = w - 28 * d - 2 * padIn;
            String[] texts = {p.line1, p.line2, p.line3};
            Paint line = new Paint(caption);
            line.setColor(Color.rgb(225, 225, 230));
            Paint dim = new Paint(caption);
            List<String>[] wrapped = null;
            float scale = 1f, h = 0;
            for (int attempt = 0; attempt < 5; attempt++) {
                line.setTextSize(12 * d * scale);
                dim.setTextSize(12 * d * scale);
                wrapped = new List[3];
                int rows = 0;
                for (int i = 0; i < 3; i++) {
                    wrapped[i] = texts[i] == null ? new ArrayList<>() : wrap(texts[i], i == 0 ? line : dim, width);
                    rows += wrapped[i].size();
                }
                h = 28 * d + rows * 16.5f * d * scale + 12 * d;
                if (h <= avail) break;
                scale -= 0.08f;
            }
            h = Math.min(h, avail);
            float top = p.top + oy + (avail - h) / 2;
            RectF panel = new RectF(14 * d, top, w - 14 * d, top + h);
            roundBox(c, panel, 16 * d, 3 * d, panelFill);
            float padX = panel.left + padIn, y = panel.top + 28 * d;
            title.setColor(p.titleColor);
            Theme.outlinedText(c, p.title, padX, y, title, 3.5f * d);
            for (int i = 0; i < 3; i++)
                for (String row : wrapped[i]) {
                    y += 16.5f * d * scale;
                    if (y > panel.bottom - 4 * d) break;
                    c.drawText(row, padX, y, i == 0 ? line : dim);
                }
        }
        for (Tag t : p.tags) {
            // the list: the chance alone, big; a star on the best pick (2026-11-28: the "≈ +0.8 kupa" line went)
            Paint big = new Paint(chipValue);
            big.setTextSize((t.small == null ? 22 : 17) * d);
            big.setColor(t.color);
            float bw = Math.max(big.measureText(t.big), t.small == null ? 0 : chipLabel.measureText(t.small));
            float half = (t.small == null ? 17 : 21) * d;
            RectF chip = new RectF(t.right + ox - bw - 20 * d, t.cy + oy - half, t.right + ox, t.cy + oy + half);
            roundBox(c, chip, 10 * d, 2.4f * d, panelFill);
            if (t.small == null) Theme.outlinedText(c, t.big, chip.left + 10 * d, chip.centerY() + 7.5f * d, big, 3f * d);
            else Theme.outlinedText(c, t.big, chip.left + 9 * d, chip.top + 19 * d, big, 2.6f * d);
            if (t.small != null) c.drawText(t.small, chip.left + 9 * d, chip.top + 35 * d, chipLabel);
            // on the chip's top-right corner: left of the chip it covered long names
            if (t.star) Theme.star(c, chip.right - 2 * d, chip.top + 1 * d, 11 * d, -14, Theme.STAR, 2.2f * d);
        }
        if (p.note != null && p.noteArea != null) drawNote(c, p, ox, oy);
    }

    /** The message under the opponent list: centred, wrapped, the text made smaller until it fits its area. */
    private void drawNote(Canvas c, Pvp p, float ox, float oy) {
        float left = p.noteArea[0] + ox, top = p.noteArea[1] + oy, right = p.noteArea[2] + ox, most = p.noteArea[3] - p.noteArea[1];
        float pad = 8 * d;
        Paint line = new Paint(caption);
        line.setColor(p.noteColor);
        line.setTextAlign(Paint.Align.CENTER);
        List<String> rows = null;
        float step = 0, h = 0;
        for (float size = 14; size >= 9; size--) {
            line.setTextSize(size * d);
            step = size * 1.3f * d;
            rows = wrap(p.note, line, right - left - 2 * pad);
            h = rows.size() * step + 2 * pad;
            if (h <= most) break;
        }
        RectF box = new RectF(left, top, right, top + Math.min(h, most));
        // nearly opaque: the league screen's rows behind the popup would be read through it
        roundBox(c, box, 10 * d, 2.4f * d, noticeFill);
        float y = box.top + pad + step * 0.78f;
        for (String row : rows) {
            if (y > box.bottom) break;
            c.drawText(row, box.centerX(), y, line);
            y += step;
        }
    }

    private static final int BADGE_OK = Color.rgb(92, 200, 92), BADGE_MISSING = Color.rgb(255, 196, 46);

    /**
     * The cloak verdict as one pill: a round icon (green arrow = switch, blue dot = stay), the verdict, and a badge with
     * what switching changes: green better, red worse, yellow "≈ 0" for a tie.
     */
    private void drawCapePill(Canvas c, Pvp p, float oy, float w) {
        float top = p.top + oy;
        RectF pill = new RectF(14 * d, top, w - 14 * d, top + 50 * d);
        roundBox(c, pill, 25 * d, 3 * d, panelFill);
        float cy = pill.centerY(), ix = pill.left + 30 * d;
        c.drawCircle(ix, cy, 17 * d, panelLine);
        Paint f = new Paint(chipFill);
        f.setColor(p.capeSwitch ? Theme.UP : KEEP_BLUE);
        c.drawCircle(ix, cy, 15 * d, f);
        if (p.capeSwitch) {
            float r = 9.5f * d;
            float[][] pts = {{1f, 0}, {0.05f, -0.8f}, {0.05f, -0.32f}, {-1f, -0.32f}, {-1f, 0.32f}, {0.05f, 0.32f}, {0.05f, 0.8f}};
            for (int pass = 0; pass < 2; pass++) {
                float k = pass == 0 ? r : r * 0.68f;
                android.graphics.Path a = new android.graphics.Path();
                for (int i = 0; i < pts.length; i++) {
                    if (i == 0) a.moveTo(ix + pts[i][0] * k, cy + pts[i][1] * k);
                    else a.lineTo(ix + pts[i][0] * k, cy + pts[i][1] * k);
                }
                a.close();
                Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
                ap.setColor(pass == 0 ? Theme.OUTLINE : Color.WHITE);
                c.drawPath(a, ap);
            }
        } else {
            c.drawCircle(ix, cy, 5.2f * d, panelLine);
        }
        Paint t = new Paint(title);
        t.setTextSize(20 * d);
        t.setColor(p.titleColor);
        Theme.outlinedText(c, p.title, ix + 26 * d, cy + 7.5f * d, t, 3.5f * d);

        String v = com.factsofplay.dungeonrush.engine.CapeAdvice.badge(p.capeTie, p.capeClear, p.capeDiff);
        Paint bv = new Paint(chipValue);
        bv.setTextSize(18 * d);
        bv.setColor(Theme.OUTLINE);
        float bw = bv.measureText(v) + 22 * d;
        RectF badge = new RectF(pill.right - 9 * d - bw, cy - 16 * d, pill.right - 9 * d, cy + 16 * d);
        Paint bf = new Paint(chipFill);
        bf.setColor(p.capeTie ? Theme.YELLOW : p.capeDiff > 0 ? Theme.UP : Theme.DOWN);
        roundBox(c, badge, 16 * d, 2.4f * d, bf);
        c.drawText(v, badge.left + 11 * d, cy + 7 * d, bv);
    }

    /** The opponent's profile: big chance, read badges, one warning; marks on his unread tiles. */
    private void drawProfile(Canvas c, Pvp p, float ox, float oy, float w) {
        boolean warn = p.warn != null && !p.warn.isEmpty();
        float h = (warn ? 86 : 64) * d;
        float avail = p.bottom - p.top;
        float top = p.top + oy + Math.max(0, (avail - h) / 2);
        RectF panel = new RectF(14 * d, top, w - 14 * d, top + h);
        roundBox(c, panel, 16 * d, 3 * d, panelFill);
        float padX = panel.left + 16 * d;

        Paint lab = new Paint(chipLabel);
        lab.setColor(Theme.TEXT_DIM);
        c.drawText(com.factsofplay.dungeonrush.engine.T.t("pvp.win"), padX, panel.top + 19 * d, lab);
        Paint big = new Paint(title);
        big.setTextSize(36 * d);
        big.setColor(p.titleColor);
        String pct = com.factsofplay.dungeonrush.engine.T.pct(p.win);
        Theme.outlinedText(c, pct, padX, panel.top + 55 * d, big, 4.5f * d);

        // badges, right-aligned on the chance's line
        java.util.List<String[]> badges = new java.util.ArrayList<>();
        badges.add(new String[]{com.factsofplay.dungeonrush.engine.T.t("pvp.items"), p.itemsRead + "/" + p.itemsTotal, p.itemsRead >= p.itemsTotal ? "ok" : "no"});
        badges.add(new String[]{com.factsofplay.dungeonrush.engine.T.t("pvp.pets"), p.petsTotal > 0 ? p.petsRead + "/" + p.petsTotal : "?", p.petsTotal > 0 && p.petsRead >= p.petsTotal ? "ok" : "no"});
        if (p.record != null) badges.add(new String[]{com.factsofplay.dungeonrush.engine.T.t("pvp.you"), p.record, "info"});
        Paint bl = new Paint(chipLabel);
        bl.setTextSize(10.5f * d);
        Paint bv = new Paint(chipValue);
        bv.setTextSize(17 * d);
        float x = panel.right - 14 * d, bh = 40 * d, by = panel.top + 12 * d;
        for (int i = badges.size() - 1; i >= 0; i--) {
            String[] b = badges.get(i);
            float bw = Math.max(bl.measureText(b[0]), bv.measureText(b[1])) + 20 * d;
            RectF r = new RectF(x - bw, by, x, by + bh);
            int fill = "ok".equals(b[2]) ? BADGE_OK : "no".equals(b[2]) ? BADGE_MISSING : Theme.TILE;
            Paint f = new Paint(chipFill);
            f.setColor(fill);
            roundBox(c, r, 10 * d, 2.4f * d, f);
            int ink = "info".equals(b[2]) ? Color.WHITE : Theme.OUTLINE;
            bl.setColor(ink);
            bv.setColor(ink);
            c.drawText(b[0], r.centerX() - bl.measureText(b[0]) / 2, r.top + 14 * d, bl);
            c.drawText(b[1], r.centerX() - bv.measureText(b[1]) / 2, r.top + 33 * d, bv);
            x = r.left - 6 * d;
        }
        if (warn) {
            Paint wp = new Paint(caption);
            wp.setTypeface(Theme.heavy(getContext()));
            wp.setTextSize(12.5f * d);
            wp.setColor(Theme.YELLOW);
            c.drawText(fit(p.warn, wp, panel.width() - 32 * d), padX, panel.bottom - 12 * d, wp);
        }

        // marks on his tiles and pets: yellow "?" = open its popup, green tick = read
        if (popupOpen) return;
        Paint mf = new Paint(chipFill), mt = new Paint(chipValue);
        for (float[] m : p.marks) {
            float mx = m[0] + ox, my = m[1] + oy, r = m[2];
            boolean ok = m[3] > 0;
            mf.setColor(ok ? BADGE_OK : BADGE_MISSING);
            c.drawCircle(mx, my, r + 2.2f * d, panelLine);
            c.drawCircle(mx, my, r, mf);
            if (ok) {
                Paint tk = new Paint(Paint.ANTI_ALIAS_FLAG);
                tk.setStyle(Paint.Style.STROKE);
                tk.setStrokeWidth(r * 0.3f);
                tk.setStrokeCap(Paint.Cap.ROUND);
                tk.setStrokeJoin(Paint.Join.ROUND);
                tk.setColor(Theme.OUTLINE);
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(mx - r * 0.45f, my + r * 0.02f);
                path.lineTo(mx - r * 0.1f, my + r * 0.38f);
                path.lineTo(mx + r * 0.5f, my - r * 0.35f);
                c.drawPath(path, tk);
            } else {
                mt.setTextSize(r * 1.45f);
                mt.setColor(Theme.OUTLINE);
                c.drawText("?", mx - mt.measureText("?") / 2, my + r * 0.5f, mt);
            }
        }
    }

    /**
     * Wraps a text to rows that fit the width: at spaces, and inside a word too long for a row (Japanese and Korean
     * texts may have no spaces at all).
     */
    static List<String> wrap(String t, Paint p, float max) {
        List<String> rows = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : t.split(" ")) {
            String next = cur.length() == 0 ? word : cur + " " + word;
            if (p.measureText(next) <= max) {
                cur.setLength(0);
                cur.append(next);
                continue;
            }
            if (cur.length() > 0) rows.add(cur.toString());
            cur.setLength(0);
            // the word alone: cut it where the row is full
            String w = word;
            while (w.length() > 1 && p.measureText(w) > max) {
                int n = p.breakText(w, true, max, null);
                n = Math.max(1, Math.min(n, w.length() - 1));
                rows.add(w.substring(0, n));
                w = w.substring(n);
            }
            cur.append(w);
        }
        if (cur.length() > 0) rows.add(cur.toString());
        return rows;
    }

    private static String fit(String t, Paint p, float max) {
        if (p.measureText(t) <= max) return t;
        String s = t;
        while (s.length() > 2 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private void roundBox(Canvas c, RectF r, float radius, float border, Paint fill) {
        c.drawRoundRect(r, radius, radius, panelLine);
        RectF in = new RectF(r.left + border, r.top + border, r.right - border, r.bottom - border);
        c.drawRoundRect(in, radius - border, radius - border, fill);
    }
}
