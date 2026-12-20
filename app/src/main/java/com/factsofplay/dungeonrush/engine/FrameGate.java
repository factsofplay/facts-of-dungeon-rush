package com.factsofplay.dungeonrush.engine;

import java.util.Arrays;

/**
 * Decides, before any model runs, whether a captured frame has to be read at all (issue #8, the phone heating up: of
 * 1600 frames in 20 minutes of Auto loot 1535 were read whole, and most of them showed the battle screen, where there
 * is nothing to read). Each look compares a thinned copy of the frame (every STEP_X-th pixel of every STEP_Y-th row)
 * tile by tile with the frame the kept lines were read from and with the look before:
 *
 * - tiles that move all the time (the fight, glows, the XP bar) are learned as restless and left out; the others are
 *   the calm ones;
 * - most calm tiles changed (a popup dims the whole screen, another screen replaces it): read the whole frame, once it
 *   stands (at most MAX_WAIT_MS later);
 * - the calm tiles are those of the last screen nobody needed (HOME, normally the battle after a popup closes): its
 *   lines are taken back, nothing is read;
 * - the same for the last screen the handlers let stand again (BACK: an opponent's profile after one of the item
 *   popups on it closed, issue #23), with the tiles that moved while it was on screen left out;
 * - some calm tiles changed: only they are read again (the Tracker gets the restless ones as ignored()). On a Pick One
 *   only a change inside its cards counts, and only the cards are read again; once its verdict is made, a change in
 *   the cards' item icons alone does not count (an animated icon, issue #26);
 * - the idle screen's watched rectangle (the forge level) reads something else and stands: its tiles are read at once,
 *   whatever moves next to it;
 * - nothing of that: the frame is skipped, except that the whole frame is read every DEEP_*_MS whatever the tiles say;
 * - auto-pick on (autoPick()): what would be read is not when the frame is close to the kept battle screen, a held
 *   frame (settled()) included.
 *
 * What the app's own overlay covers (OverlayCover) never counts as a change: the advice drawn over a Pick One, or left
 * over the battle for a moment after it closed, asks for no read.
 *
 * A skipped frame stands for "the same lines again": see repeat().
 * Not thread safe: one thread looks and reports the reads.
 */
public final class FrameGate {
    /** What to do with the frame just looked at. */
    public enum Act {
        /** The kept lines still stand for it. */
        SKIP,
        /** Something is to be read, but not yet: keep the frame, it is the one to read if no other comes (settled). */
        WAIT,
        /** Read it (ignored() to the Tracker), then report with done(). */
        READ,
        /** The idle screen kept with remembered() is back: take its lines (and the Tracker's state) again. */
        HOME,
        /** The screen kept with seenKept() is back: take its lines (and the Tracker's state kept for it) again. */
        BACK
    }

    /** What the last read frame showed. */
    public enum Need {
        /** No handler knows it (the battle screen, the shop...). */
        IDLE,
        /** A handler read it. */
        SCREEN,
        /** A handler knows it but is not done (a line unread, a name still missing): read at the old pace for a while. */
        EVERY
    }

    /** What the handlers get for a frame that was not read. */
    public enum Repeat { NONE, AGAIN, STILL }

    static final int TILE = Tracker.TILE, STEP_X = 2, STEP_Y = 4;
    /** A pixel's channel differing by more than this has changed (as FrameDiff). */
    static final int TOL = FrameDiff.TOL;
    /**
     * Share of the calm tiles that makes a change another screen. On screenshots of the maintainer's phone a popup or another screen
     * changes 80 to 98% of the battle screen's tiles, two battle frames differ in 20 to 26%.
     */
    static final double MASS = 0.35;
    /** Share of the calm tiles moving since the look before that says the change is still going on. */
    static final double MOVING = 0.05;
    /** An idle screen with a smaller share of changed tiles than this can wait (a counter, a level). */
    static final double FEW = 0.08;
    /** The idle screen is back when at most this share of its calm tiles differs, with at least CALM_MIN calm ones. */
    static final double HOME_SHARE = 0.02, CALM_MIN = 0.25;
    static final long MAX_WAIT_MS = 300;
    /** The pace of reading while something keeps changing (the pace of every frame before this class). */
    static final long GAP_MS = 650;
    /** Between two reads of such small changes on an idle screen. */
    static final long IDLE_SMALL_MS = 5000;
    /** The whole frame is read at least this often, on an idle screen and on one a handler knows. */
    static final long DEEP_IDLE_MS = 15000, DEEP_SCREEN_MS = 5000;
    /** Frames in a row read for EVERY before the screen counts as any other. */
    static final int EVERY_MAX = 8;
    /** Reads without a handler before a screen counts as idle (one can miss a popup). */
    static final int IDLE_READS = 2;
    /** How often the lines of a read frame are handed out again (handlers count two equal frames or two misses). */
    static final int AGAIN = 2;
    /** The screen has stood this long since it was read: the handlers may take it as still. */
    static final long STILL_MS = 400;

    /**
     * Idle screens: a change adds HEAT_UP, a look without one takes 1. From HEAT_ON on the tile is restless: one change
     * is enough for about 5 s (nobody waits for a counter; what changed for good is read when the tile has cooled).
     * Whether another screen came is asked of all tiles below HEAT_HOT (three changes lately), so a popup that comes in
     * step by step does not hide behind its own movement.
     */
    static final int HEAT_UP = 40, HEAT_ON = 16, HEAT_HOT = 100, HEAT_MAX = 240;
    /** Other screens, where a value may change by hand: restless only while 4 of the last 8 looks changed. */
    static final int BUSY_WINDOW = 0xFF, BUSY_MIN = 4;
    /**
     * Auto-pick (issue #26): a frame at most this share of the kept battle screen's calm tiles off is taken for it
     * without a read. In the issue's 1.1.10 journals no screen a handler knows, measured against the battle screen,
     * came closer than 10-35% (5 item popups over the equipment slots; 169 others more than 35%), while 52 of the 137
     * battle screens read whole after a popup were at most 10% off (journal "Frame gate" lines).
     */
    static final double AUTO_SHARE = 0.10;
    /** Auto-pick: the battle screen is still read whole this often, to find a popup that was taken for it. */
    static final long AUTO_CHECK_MS = 60_000;
    /** The reason of that read (reason()). */
    public static final String AUTO_CHECK = "auto-pick check";

    private int w, h, cols, rows, tx, ty;
    private int[] cur, prev, ref;
    private int[] heat, hist;
    private boolean[] moved, changed, restless;
    /** Cells (OverlayCover) the app's overlay covers: on the frame to come, on prev and on ref; null: none. */
    private boolean[] cover, prevCover, refCover;

    private Need need = Need.IDLE;
    private int[][] focus;
    /**
     * Issue #26 (1.1.10 log): the animated background of an Immortal item's icon changed the cards about once on every
     * Pick One after its verdict, and each time the cards were read again (about 13 reads in 72 s, some of them whole).
     * The icon tiles of the cards in focus (CardChange.pictures), null: none known; once the verdict for that Pick One
     * is made (verdict()), a change in them alone asks for no read.
     */
    private boolean[] pictures;
    private boolean verdict, picturesLeft;
    private long picturesLeftAt;
    private int idleReads, everyReads;
    /** Since when many calm tiles differ (0: they do not), and whether they are enough for another screen. */
    private long changeSince;
    private boolean mass;
    /** The idle screen's heat when that began. */
    private int[] heatBefore;
    private long readAt, deepAt;
    private boolean moving, quick, standing;
    /** The rectangle {x0, y0, x1, y1} of an idle screen whose change does not wait; null: none. When it was last read. */
    private int[] watch;
    private long watchReadAt;
    private int againLeft;

    /** The read handed out by look(): its kind and the tiles left out of it. */
    private boolean reading, readMass;
    private boolean[] readIgnored;
    /**
     * The tiles whose picture in ref stays as it was after that read: the restless ones. On a Pick One the Tracker
     * leaves out more (all beyond the cards), but what changed there and stood is taken into ref as before, so that it
     * does not add up to "another screen".
     */
    private boolean[] readKeeps;

    // the idle screen to come back to
    private int[] homeRef, homeHeat;
    private boolean[] homeCover;
    private int[] homeWatch;
    private long homeDeepAt;
    private boolean atHome;
    /**
     * Tiles left out of the match with the idle screen: they differed from it while the read that followed showed an
     * idle screen all the same, at most HOME_SHARE_LEARN off (issue #15, 1.1.6 log: the stage in the battle screen's
     * title changes every few seconds, and after most Pick Ones the battle screen was read whole for it). What changed
     * there is still read, in parts, once the idle screen is back. Forgotten when another idle screen comes.
     */
    private boolean[] homeLoose;
    /**
     * The last screen the handlers let stand again (done() with remember), besides the idle one: issue #23, 1.1.8 log,
     * an opponent's profile with its 8 item popups opened one after the other: 34 of 38 whole reads in 72 s were
     * "another screen", about one of them the profile again after each popup. One is enough: the item popups open from the
     * profile and close back to it, another opponent's profile comes after the list, which forgets it (forgetSeen()). Its picture and lines are those
     * of its last read, its heat goes on while it is on screen: what moved there is left out of the match and taken
     * as restless when it is back.
     */
    private int[] seenRef, seenHeat;
    private boolean[] seenCover;
    private int[][] seenFocus;
    /** It is the screen on (since its read or BACK); the last done() kept it. */
    private boolean onSeen, seenKept;
    /** How long it had been on screen since its last whole read when it was left: the safety read counts on from there. */
    private long seenFor;
    /** This look's comparison with it, as homeOff. */
    private int seenOff = NOT_TRIED;

    /** The tiles off for the read handed out, when few enough to learn from (homeLoose); null: none. */
    private int[] readLearn;
    static final int HOME_SHARE_LEARN = 10;

    /** Starts over: the next frame is read whole (the first frame, a failed read, the game in front again). */
    public void reset() {
        ref = null;
        homeRef = homeHeat = null;
        seenRef = seenHeat = null;
        seenCover = null;
        seenFocus = null;
        onSeen = seenKept = false;
        refCover = homeCover = null;
        watch = homeWatch = null;
        watchReadAt = -IDLE_SMALL_MS;
        atHome = reading = moving = standing = mass = false;
        if (homeLoose != null) Arrays.fill(homeLoose, false);
        need = Need.IDLE;
        focus = null;
        pictures = null;
        verdict = false;
        idleReads = everyReads = againLeft = 0;
        changeSince = diffSince = 0;
        taken.clear();
        away.clear();
        readAuto = screenNearHome = false;
    }

    /**
     * The verdict for the Pick One on screen was made (true), or a Pick One not judged yet came (false): see pictures.
     */
    public void verdict(boolean made) {
        verdict = made;
    }

    /**
     * The least time between two reads of small changes (ThermalBrake: the phone hot), 0: the usual pace (GAP_MS). Not
     * held back: a changed screen, the first frame, an eager look, and a Pick One's cards before its verdict.
     */
    public void brake(long gapMs) {
        brakeGapMs = gapMs;
    }

    private long brakeGapMs;

    /**
     * Auto-pick is on (issue #26: the game runs unattended for hours, battle screen, Pick One, battle screen): the
     * battle screen is not read. A frame close to the kept battle screen (AUTO_SHARE) is taken for it: no read for its
     * small changes, its forge level or its safety read, and none when it is back after a popup. A popup over it
     * (further off) is read as before, with how far off it was in reason(); the battle screen itself only every
     * AUTO_CHECK_MS, and whole. An idle screen read with its forge level is the battle screen after one read, not
     * IDLE_READS. Screens other than the battle screen (one whose forge level was seen) are not concerned. Switched
     * off on the battle screen: the next looks compare with its last read picture again; then as before.
     */
    public void autoPick(boolean on) {
        // switched off on the battle screen: what the frames taken for it left unread is compared again, as before
        if (autoPick && !on && atHome && homeRef != null && ref != homeRef) {
            ref = homeRef;
            refCover = homeCover;
        }
        autoPick = on;
    }

    private boolean autoPick;
    /** This look took the frame for the battle screen for auto-pick: the read it stands for; null: it did not. */
    private String autoWhy;
    /** How far that frame was off the battle screen, in % of its calm tiles, and the same as text (offText). */
    private double autoOff;
    private String autoOffText;
    /** This look (or settled()) compared the frame with the battle screen for auto-pick: how far off (offText); null: not. */
    private String autoMeasured;

    /**
     * Frames taken for the battle screen without a read: how many, when the change that led to the first of them
     * began, the farthest off (%).
     */
    static final class Taken {
        int n;
        long at;
        double max;

        void add(long since, double off) {
            if (n++ == 0) at = since;
            max = Math.max(max, off);
        }

        void clear() {
            n = 0;
            max = 0;
        }

        void copy(Taken o) {
            n = o.n;
            at = o.at;
            max = o.max;
        }
    }

    /**
     * Since the last read: every frame taken, and the run of them, up to now, that were more than HOME_SHARE off (the
     * battle screen at another stage, or a popup in the AUTO_SHARE band); both as they were at the last read.
     */
    private final Taken taken = new Taken(), away = new Taken(), takenRead = new Taken(), awayRead = new Taken();
    /** The read handed out was made on the battle screen in auto-pick mode for a reason that expects the battle screen. */
    private boolean readAuto;
    /**
     * The screen on, one the handlers read, is itself within AUTO_SHARE of the battle screen (an auto-pick check found
     * it where the battle screen was taken): its changes are read, not taken for the battle screen again.
     */
    private boolean screenNearHome;

    /**
     * The last look took the frame for the battle screen without a read because auto-pick is on: the read it stands
     * for, with how far the frame was off the battle screen ("small change; off 3.8% (6 of 157 calm tiles)"); null
     * otherwise. Valid until the next look.
     */
    public String autoPickSkipped() {
        return autoWhy == null ? null : autoWhy + "; off " + autoOffText;
    }

    /** The read autoPickSkipped() stands for, without the distance; null: none. */
    public String autoPickWhy() {
        return autoWhy;
    }

    /** How far that frame was off the battle screen, in % of its calm tiles. */
    public double autoPickOff() {
        return autoOff;
    }

    /** Frames taken for the battle screen unread (autoPickSkipped) between the last two reads. */
    public int autoPickTaken() {
        return takenRead.n;
    }

    /** When the first of them came; -1: none. */
    public long autoPickTakenAt() {
        return takenRead.n == 0 ? -1 : takenRead.at;
    }

    /**
     * For the read handed out, before done(): when it was made on the battle screen in auto-pick mode for a reason that
     * expects the battle screen (not "another screen" or "small popup": the auto-pick check, a late small change, a
     * held frame) and found a screen the app reads, the log line about the popup that was taken for the battle screen;
     * null otherwise.
     *
     * @param pickOne the frame showed a Pick One
     */
    public String autoPickMiss(Need shown, boolean pickOne) {
        if (!readAuto || shown == Need.IDLE) return null;
        StringBuilder sb = new StringBuilder("Auto-pick: a read for \"").append(readWhy).append("\" expected the battle screen and found ")
                .append(pickOne ? "a Pick One" : "a screen the app reads (" + shown.name().toLowerCase(java.util.Locale.US) + ")").append("; ");
        if (takenRead.n == 0) return sb.append("no frame was taken for the battle screen since the read before").toString();
        sb.append(takenRead.n).append(takenRead.n == 1 ? " frame was" : " frames were").append(" taken for it without a read, from a change ")
                .append(seconds(readAt - takenRead.at)).append(" before on");
        if (awayRead.n == 0) return sb.append(", none of them more than 2% off it").toString();
        return sb.append(", the last ").append(awayRead.n).append(awayRead.n == 1 ? " of them" : " in a row").append(" more than 2% off it")
                .append(" (up to ").append(String.format(java.util.Locale.US, "%.1f%%", awayRead.max)).append("), from a change that began ")
                .append(seconds(readAt - awayRead.at)).append(" before").toString();
    }

    private static String seconds(long ms) {
        return String.format(java.util.Locale.US, "%.1f s", ms / 1000.0);
    }

    /** The battle screen is on, auto-pick is on: what is read there is read whole (its kept lines are of one frame). */
    private boolean autoOnBattle() {
        return autoPick && need == Need.IDLE && atHome && homeWatch != null;
    }

    /**
     * Read, unless auto-pick is on and the frame is close enough to the kept battle screen: then nothing is read. On
     * the battle screen the frame becomes the picture the next looks compare with (the change is not asked for again),
     * the battle screen's own picture stays that of its last read, so that changes that add up are read; from another
     * screen the battle screen is back (HOME).
     */
    private Act readOr(long now, int[] seen, boolean[] ignored, boolean mass, String why, boolean every) {
        if (!autoPick || every || homeWatch == null || need != Need.IDLE && screenNearHome || !nearHome(seen))
            return read(now, autoOnBattle() ? null : ignored, mass, why);
        autoWhy = why;
        autoOff = 100.0 * offCount / offCalm;
        autoOffText = autoMeasured;
        autoMeasured = null;
        long since = diffSince == 0 ? now : diffSince;
        taken.add(since, autoOff);
        if (offCount <= HOME_SHARE * offCalm) away.clear();
        else away.add(since, autoOff);
        diffSince = 0;
        if (need == Need.IDLE && atHome) {
            readAt = now;
            changeSince = 0;
            // the battle screen's own picture (homeRef) stays that of its last read
            if (ref == homeRef || ref == seenRef || ref.length != seen.length) ref = seen.clone();
            else System.arraycopy(seen, 0, ref, 0, seen.length);
            refCover = cover;
            standing = true;
            return Act.SKIP;
        }
        goHome(now);
        return Act.HOME;
    }

    /** The frame is at most AUTO_SHARE of the kept battle screen's calm tiles off; how far is kept in autoMeasured. */
    private boolean nearHome(int[] seen) {
        if (homeRef == null) return false;
        // a tile that changed and stood is counted once it is no longer restless: what is left unread adds up. While a
        // change is going on, its calm tiles are those from before it: what moved on the way here was the popup
        int[] calmHeat = atHome && changeSince != 0 && heatBefore != null ? heatBefore : homeHeat;
        int off = off(calmHeat, HEAT_ON, homeRef, homeLoose, homeCover, seen, null, 1);
        autoMeasured = off == HOME_TOO_RESTLESS ? "unknown (too few calm tiles)" : offText(offCount, offCalm);
        return off >= 0 && offCount <= AUTO_SHARE * offCalm;
    }

    /** "3.8% (6 of 157 calm tiles)". */
    static String offText(int off, int calm) {
        return String.format(java.util.Locale.US, "%.1f%% (%d of %d calm tiles)", 100.0 * off / calm, off, calm);
    }

    /**
     * The last look left a change in the cards' icons alone unread after the verdict: one at most in GAP_MS, the pace of
     * the reads it stands for (the log). Valid until the next look.
     */
    public boolean picturesLeftUnread() {
        return picturesLeft;
    }

    /** A frame of this size is coming: give its rows 0, STEP_Y, 2 STEP_Y... to row(), then look(). */
    public void size(int w, int h) {
        if (this.w == w && this.h == h && cur != null) return;
        this.w = w;
        this.h = h;
        cols = (w + STEP_X - 1) / STEP_X;
        rows = (h + STEP_Y - 1) / STEP_Y;
        tx = (w + TILE - 1) / TILE;
        ty = (h + TILE - 1) / TILE;
        cur = new int[cols * rows];
        prev = null;
        cover = prevCover = null;
        heat = new int[tx * ty];
        hist = new int[tx * ty];
        moved = new boolean[tx * ty];
        changed = new boolean[tx * ty];
        restless = new boolean[tx * ty];
        homeLoose = new boolean[tx * ty];
        reset();
    }

    /** Row y (a multiple of STEP_Y) of the frame, w pixels from src[off]; any order of the colour channels. */
    public void row(int y, int[] src, int off) {
        int o = y / STEP_Y * cols;
        for (int x = 0; x < w; x += STEP_X) cur[o++] = src[off + x];
    }

    /** What the app's overlay covers on this frame (OverlayCover.at); null: nothing. Before look(). */
    public void cover(boolean[] cells) {
        cover = cells;
    }

    public static int rowStep() {
        return STEP_Y;
    }

    /**
     * The pixel nearest (x, y) on the thinned copy of the frame last looked at (the one a READ is about to read), as
     * row() got it; 0 outside the frame or before the first look.
     */
    public int thinned(int x, int y) {
        if (prev == null || x < 0 || y < 0 || x >= w || y >= h) return 0;
        return prev[y / STEP_Y * cols + x / STEP_X];
    }

    /**
     * @param eager a second frame is wanted now (a Pick One read once): no waiting for the pace or for a standing screen
     * @param every a screen is expected that must not be taken for the idle one (a fight just started from the list)
     */
    public Act look(long now, boolean eager, boolean every) {
        boolean first = prev == null;
        if (!first) {
            compare(prev, cur, prevCover, cover, moved);
            for (int i = 0; i < moved.length; i++) hist[i] = hist[i] << 1 | (moved[i] ? 1 : 0);
        }
        int[] seen = cur;
        cur = first ? new int[seen.length] : prev;
        prev = seen;
        prevCover = cover;
        standing = moving = picturesLeft = false;
        autoWhy = autoMeasured = null;
        lastEvery = every;
        homeOff = seenOff = NOT_TRIED;
        if (ref == null) return read(now, null, true, "first");

        compare(ref, seen, refCover, cover, changed);
        boolean idle = need == Need.IDLE;
        int calm = 0, calmChanged = 0, calmMoved = 0;
        for (int i = 0; i < changed.length; i++) {
            if (idle ? heat[i] >= HEAT_HOT : busy(i)) continue;
            calm++;
            if (changed[i]) calmChanged++;
            if (moved[i]) calmMoved++;
        }
        // since when the frames differ from the picture compared with (the change a frame taken for the battle screen came from)
        if (calmChanged == 0) diffSince = 0;
        else if (diffSince == 0) diffSince = now;
        if (calmChanged > 0 && !atHome && !every && isHome(seen, true)) {
            goHome(now);
            return Act.HOME;
        }
        if (calmChanged > 0 && !onSeen && !every && isSeen(seen)) {
            goBack(now);
            return Act.BACK;
        }
        mass = calmChanged > 0 && calmChanged >= MASS * calm;
        // less than another screen so far, but maybe the first step of a popup's fade: it changes only the bright tiles
        boolean few = idle && !mass && calmChanged > 0 && calmChanged >= FEW * calm;
        boolean wait = false;
        if (mass || few) {
            if (changeSince == 0) {
                changeSince = now;
                heatBefore = atHome || onSeen ? heat.clone() : null;
            }
            moving = calmMoved > MOVING * calm;
            wait = moving && !eager && now - changeSince < MAX_WAIT_MS;
        } else changeSince = 0;
        if (mass) {
            // what moved on the way here was the popup, not the idle screen
            if (atHome && heatBefore != null) homeHeat = heatBefore;
            if (onSeen && heatBefore != null) seenHeat = heatBefore;
            return wait ? waitFor("another screen") : readOr(now, seen, null, true, "another screen", every);
        }
        boolean some = false;
        for (int i = 0; i < changed.length; i++) {
            heat[i] = moved[i] ? Math.min(HEAT_MAX, heat[i] + HEAT_UP) : Math.max(0, heat[i] - 1);
            restless[i] = idle ? heat[i] >= HEAT_ON : busy(i);
            if (changed[i] && !restless[i]) some = true;
        }
        if (wait) return waitFor("small popup");
        boolean due = eager || now - readAt >= Math.max(GAP_MS, brakeGapMs);
        if (every || need == Need.EVERY || (idle && idleReads < IDLE_READS) || calm < 0.1 * changed.length) {
            String why = every ? "fight expected" : need == Need.EVERY ? "unfinished" : idle && idleReads < IDLE_READS
                    ? "new idle screen" : "few calm tiles";
            return due ? readOr(now, seen, null, false, why, every) : waitFor(why);
        }
        if (few) return due ? readOr(now, seen, null, false, "small popup", every) : waitFor("small popup");
        // once in IDLE_SMALL_MS: something flying over it must not be read again and again
        if (idle && watch != null && due && now - watchReadAt >= IDLE_SMALL_MS && differsIn(watch, ref, seen, refCover)
                && !first && !differsIn(watch, cur, seen, null)) {
            watchReadAt = now;
            boolean[] left = restless.clone();
            for (int j = watch[1] / TILE; j <= Math.min(ty - 1, (watch[3] - 1) / TILE); j++)
                for (int i = watch[0] / TILE; i <= Math.min(tx - 1, (watch[2] - 1) / TILE); i++) left[j * tx + i] = false;
            return readOr(now, seen, left, false, "level", every);
        }
        boolean[] still = verdict && focus != null ? pictures : null;
        if (focus != null ? changedIn(focus, still) : some) {
            if (idle && !quick) due = now - readAt >= IDLE_SMALL_MS;
            // a Pick One not judged yet: its cards are read at the usual pace, braking or not
            if (focus != null && !verdict) due = eager || now - readAt >= GAP_MS;
            // until then the lines stand for what an idle screen's handlers look at
            standing = idle;
            String why = focus != null ? "card changed" : "small change";
            if (!due) return waitFor(why);
            Act a = readOr(now, seen, restless.clone(), false, why, every);
            // only the cards matter here. The fight around them is not restless yet after the popup's own read, and
            // with it the Tracker read the whole frame (issue #15: 463 of 1120 whole reads in 24 min of Auto loot)
            if (a == Act.READ && focus != null) readIgnored = beyond(focus, readIgnored);
            return a;
        }
        boolean check = autoOnBattle();
        if (now - deepAt >= (check ? AUTO_CHECK_MS : idle ? DEEP_IDLE_MS : DEEP_SCREEN_MS) && now - readAt >= brakeGapMs)
            return read(now, null, false, check ? AUTO_CHECK : "safety");
        if (still != null && changedIn(focus, null) && (eager || now - Math.max(readAt, picturesLeftAt) >= GAP_MS)) {
            picturesLeft = true;
            picturesLeftAt = now;
        }
        standing = true;
        return Act.SKIP;
    }

    /**
     * No frame came after one kept with WAIT: the screen stands, that frame is read now (READ), or with auto-pick on
     * taken for the battle screen as a look would take it (SKIP, HOME: see readOr).
     */
    public Act settled(long now) {
        autoWhy = autoMeasured = null;
        return readOr(now, prev, null, mass, waitWhy + ", held", lastEvery);
    }

    /** The last look's every (look()). */
    private boolean lastEvery;
    /** Since when the looks found calm tiles that differ from ref; 0: the last one found none. */
    private long diffSince;

    private Act waitFor(String why) {
        waitWhy = why + homeTag(why);
        return Act.WAIT;
    }

    private Act read(long now, boolean[] ignored, boolean mass, String why) {
        readAuto = autoOnBattle() && !why.startsWith("another screen") && !why.startsWith("small popup");
        readWhy = why + homeTag(why) + (autoMeasured == null ? "" : "; auto-pick: battle screen off " + autoMeasured);
        autoMeasured = null;
        readOff = readWhy.contains("; home off") && homeOff <= 35 ? offTiles.stream().mapToInt(Integer::intValue).toArray() : null;
        readLearn = homeOff <= HOME_SHARE_LEARN ? readOff : null;
        reading = true;
        readMass = mass;
        readIgnored = readKeeps = ignored;
        readAt = now;
        changeSince = diffSince = 0;
        standing = false;
        takenRead.copy(taken);
        awayRead.copy(away);
        taken.clear();
        away.clear();
        return Act.READ;
    }

    /**
     * Why the last READ was asked for ("another screen", "safety", "card changed"...), and when the idle screen to come
     * back to was compared and was not it, how much of it differed ("; home off 10-35%"): for the log (issue #13).
     */
    public String reason() {
        return readWhy;
    }

    private String readWhy = "", waitWhy = "";
    private static final int NOT_TRIED = -3, NO_HOME = -2, HOME_TOO_RESTLESS = -1;
    /** This look's comparison with the idle screen: NOT_TRIED, NO_HOME, HOME_TOO_RESTLESS or the % of calm tiles off. */
    private int homeOff = NOT_TRIED;
    /** The calm tiles that differed from the idle screen on that look (all of them up to 35% off). */
    private final java.util.List<Integer> offTiles = new java.util.ArrayList<>();
    private int[] readOff;

    /**
     * For a read whose reason says "home off 2-10%" or "10-35%": the tiles (Tracker.TILE, row by row) where it was not
     * the idle screen; null for any other read. For the log: what keeps the battle screen from being known (issue #15).
     */
    public int[] homeOffTiles() {
        return readOff;
    }

    /** Per tile (row by row): differed from the reference picture on the last look. Valid until the next look. */
    public boolean[] changedTiles() {
        return changed;
    }

    /** Tiles in a row of the frame looked at. */
    public int tilesAcross() {
        return tx;
    }

    /**
     * Only where a screen came that might have been the battle screen again: "; home off >35%", and when the screen
     * seen before (BACK) was compared too, ", screen seen before off 2-10%".
     */
    private String homeTag(String why) {
        if (!(why.equals("another screen") || why.equals("new idle screen") || why.equals("small popup")
                || why.equals("few calm tiles"))) return "";
        String home = homeOff == NOT_TRIED ? "" : homeOff == NO_HOME ? "no home" : homeOff == HOME_TOO_RESTLESS ? "home too restless"
                : "home off " + share(homeOff);
        String seen = seenOff == NOT_TRIED ? "" : seenOff == HOME_TOO_RESTLESS ? "screen seen before too restless"
                : "screen seen before off " + share(seenOff);
        if (home.isEmpty() && seen.isEmpty()) return "";
        return "; " + home + (home.isEmpty() || seen.isEmpty() ? "" : ", ") + seen;
    }

    private static String share(int off) {
        return off <= 10 ? "2-10%" : off <= 35 ? "10-35%" : ">35%";
    }

    /** The tiles (Tracker.TILE, row by row) the read need not look at; null: none. */
    public boolean[] ignored() {
        return readIgnored;
    }

    /** The change is still going on: look again soon. */
    public boolean moving() {
        return moving;
    }

    /**
     * The frame of the last READ was read and handled.
     *
     * @param focus the rectangles {x0, y0, x1, y1} that alone matter on this screen (a Pick One's cards), or null
     * @param level the idle screen's rectangle {x0, y0, x1, y1} whose change is read at once, or null when not seen
     * @return true when the frame shows the idle screen to come back to: keep its lines (and the Tracker's state) for
     *         HOME, in place of the ones before
     */
    public boolean done(Need shown, int[][] focus, int[] level) {
        return done(shown, focus, level, false);
    }

    /**
     * @param remember the handlers make the same of the same lines again (an opponent's profile without a popup): a
     *                 screen they know (SCREEN) is then kept for BACK, see seenKept()
     */
    public boolean done(Need shown, int[][] focus, int[] level, boolean remember) {
        return done(shown, focus, level, remember, null);
    }

    /** @param pictures the icon tiles of the cards in focus (CardChange.pictures), row by row; null: none known */
    public boolean done(Need shown, int[][] focus, int[] level, boolean remember, boolean[] pictures) {
        seenKept = false;
        if (!reading || prev == null) return false;
        reading = false;
        boolean wasHome = atHome;
        long deepBefore = deepAt;
        if (shown == Need.IDLE) {
            if (readLearn != null) for (int i : readLearn) homeLoose[i] = true;
            else if (readMass && readOff == null) Arrays.fill(homeLoose, false);
        }
        if (readIgnored == null) {
            ref = prev.clone();
            refCover = prevCover;
            deepAt = readAt;
        } else {
            // the screen seen before keeps its own picture (it goes with the lines kept for it)
            if (ref == seenRef) ref = ref.clone();
            for (int j = 0; j < ty; j++)
                for (int i = 0; i < tx; i++) if (!readKeeps[j * tx + i]) copyTile(prev, ref, i, j);
            // the tiles not copied keep their old picture: what was covered on either is unknown
            refCover = OverlayCover.union(refCover, prevCover);
        }
        if (readMass) {
            heat = new int[heat.length];
            hist = new int[hist.length];
            idleReads = everyReads = 0;
        }
        everyReads = shown == Need.EVERY ? everyReads + 1 : 0;
        need = shown == Need.EVERY && everyReads > EVERY_MAX ? Need.SCREEN : shown;
        idleReads = need == Need.IDLE ? idleReads + 1 : 0;
        this.focus = need == Need.SCREEN ? focus : null;
        this.pictures = this.focus != null && pictures != null && pictures.length == changed.length ? pictures : null;
        if (this.focus == null) verdict = false;
        quick = false;
        againLeft = AGAIN;
        // auto-pick: an idle screen with the forge level label is the battle screen after one read (issue #26)
        if (need == Need.IDLE && autoPick && level != null) idleReads = Math.max(idleReads, IDLE_READS);
        atHome = need == Need.IDLE && idleReads >= IDLE_READS;
        // a number flying over the label can hide it from one read
        if (level != null || !(wasHome && atHome)) watch = level;
        if (atHome) {
            homeWatch = watch;
            homeRef = ref;
            homeHeat = heat;
            homeCover = refCover;
            homeDeepAt = deepAt;
        } else if (wasHome) {
            heat = heat.clone();
            // read in parts into the idle screen's own picture: that one is gone
            if (readIgnored != null) homeRef = homeHeat = null;
        }
        screenNearHome = need != Need.IDLE && autoPick && homeWatch != null && nearHome(prev);
        autoMeasured = null;
        seenKept = remember && shown == Need.SCREEN;
        if (seenKept) {
            seenRef = ref;
            seenCover = refCover;
            seenHeat = heat;
            seenFocus = this.focus;
            onSeen = true;
        } else if (shown != Need.SCREEN) {
            forgetSeen();
        } else if (onSeen) {
            onSeen = false;
            seenFor = Math.max(0, readAt - deepBefore);
            if (heat == seenHeat) heat = heat.clone();
        }
        return atHome;
    }

    /**
     * The last done() kept its frame as the screen seen before: keep its lines (and the Tracker's state) for BACK, in
     * place of the ones before.
     */
    public boolean seenKept() {
        return seenKept;
    }

    /**
     * The screen seen before may not come back as it was: another opponent's profile can differ from it in the name and
     * power tiles alone (two players in the same gear: a few of some 880 tiles, under HOME_SHARE), and BACK would hand
     * the earlier opponent's lines to the panel. Forgotten after a read the handlers did not take for that screen or a
     * popup over it (the opponent list), after a screen they do not know or one still unread (done()), and on HOME.
     */
    public void forgetSeen() {
        if (onSeen && heat == seenHeat) heat = heat.clone();
        seenRef = seenHeat = null;
        seenCover = null;
        seenFocus = null;
        onSeen = seenKept = false;
    }

    /**
     * For a frame that was looked at and not read, and for HOME. AGAIN: the handlers get the kept lines once more, as
     * from a second equal frame (confirmations on two frames, tags cleared after two misses). STILL: they had them
     * often enough and the screen has stood: as when no frame comes. NONE: the lines may not stand for this frame.
     */
    public Repeat repeat(long now) {
        if (!standing) return Repeat.NONE;
        if (againLeft > 0) {
            againLeft--;
            return Repeat.AGAIN;
        }
        return now - readAt >= STILL_MS ? Repeat.STILL : Repeat.NONE;
    }

    private boolean busy(int i) {
        return Integer.bitCount(hist[i] & BUSY_WINDOW) >= BUSY_MIN;
    }

    /** @param note keep how far off it was for reason() */
    private boolean isHome(int[] seen, boolean note) {
        if (homeRef == null) {
            if (note) homeOff = NO_HOME;
            return false;
        }
        if (note) offTiles.clear();
        int off = off(homeHeat, 1, homeRef, homeLoose, homeCover, seen, note ? offTiles : null, note ? LOG_SHARE : HOME_SHARE);
        if (note) homeOff = off;
        return off >= 0 && offCount <= HOME_SHARE * offCalm;
    }

    /** The same test against the screen seen before; how far off it was is kept for reason(). */
    private boolean isSeen(int[] seen) {
        if (seenRef == null) return false;
        seenOff = off(seenHeat, 1, seenRef, null, seenCover, seen, null, LOG_SHARE);
        return seenOff >= 0 && offCount <= HOME_SHARE * offCalm;
    }

    /** How far off() counts for the log ("home off 10-35%"). */
    private static final double LOG_SHARE = 0.35;

    /** The last off(): the calm tiles that differed (up to where it stopped counting) and the calm tiles. */
    private int offCount, offCalm;

    /**
     * How far the frame is from a kept screen: the % (rounded up) of its calm tiles (not moved for a while when it was
     * left, not loose) that differ, or HOME_TOO_RESTLESS when it has too few calm tiles.
     *
     * @param keptHeat  the heat that tells the calm tiles
     * @param calmBelow the heat a calm tile stays under (1: it did not move for a while)
     * @param out       the tiles off are added here; null: not kept
     * @param countTo   counting stops above this share of the calm tiles (at least HOME_SHARE; 1: all are counted)
     */
    private int off(int[] keptHeat, int calmBelow, int[] keptRef, boolean[] loose, boolean[] keptCover, int[] seen, java.util.List<Integer> out,
                    double countTo) {
        int calm = 0, off = 0, n = keptHeat.length;
        for (int i = 0; i < n; i++) if (keptHeat[i] < calmBelow && (loose == null || !loose[i])) calm++;
        if (calm < CALM_MIN * n) return HOME_TOO_RESTLESS;
        for (int i = 0; i < n; i++)
            if (keptHeat[i] < calmBelow && (loose == null || !loose[i]) && differs(keptRef, seen, keptCover, cover, i % tx, i / tx)) {
                off++;
                if (out != null) out.add(i);
                // the rest is counted only for the log; a popup ends it early
                if (off > Math.max(HOME_SHARE, countTo) * calm) break;
            }
        offCount = off;
        offCalm = calm;
        return (int) Math.ceil(100.0 * off / calm);
    }

    private void goHome(long now) {
        forgetSeen();
        ref = homeRef;
        refCover = homeCover;
        watch = homeWatch;
        heat = homeHeat;
        hist = new int[hist.length];
        deepAt = homeDeepAt;
        need = Need.IDLE;
        focus = null;
        pictures = null;
        verdict = false;
        idleReads = IDLE_READS;
        everyReads = 0;
        changeSince = diffSince = 0;
        readAt = now;
        againLeft = AGAIN;
        // what little differs (a title, the level) is read soon, not after IDLE_SMALL_MS
        quick = standing = atHome = true;
    }

    /** Back to the screen seen before: as goHome, its heat goes on, and what moved there is restless at once. */
    private void goBack(long now) {
        ref = seenRef;
        refCover = seenCover;
        heat = seenHeat;
        hist = new int[hist.length];
        for (int i = 0; i < hist.length; i++) if (heat[i] > 0) hist[i] = BUSY_WINDOW;
        watch = null;
        // the time its popups were open does not count for the safety read
        deepAt = now - seenFor;
        need = Need.SCREEN;
        focus = seenFocus;
        pictures = null;
        verdict = false;
        idleReads = everyReads = 0;
        changeSince = diffSince = 0;
        readAt = now;
        againLeft = AGAIN;
        quick = atHome = false;
        standing = onSeen = true;
    }

    /** The tiles left out of a read of these rectangles: the given ones and every tile not touching a rectangle. */
    private boolean[] beyond(int[][] rects, boolean[] left) {
        boolean[] out = new boolean[left.length];
        Arrays.fill(out, true);
        for (int[] r : rects)
            for (int j = Math.max(0, r[1] / TILE); j <= Math.min(ty - 1, (r[3] - 1) / TILE); j++)
                for (int i = Math.max(0, r[0] / TILE); i <= Math.min(tx - 1, (r[2] - 1) / TILE); i++)
                    out[j * tx + i] = left[j * tx + i];
        return out;
    }

    /** A tile wholly inside one of the rectangles changed, the tiles of left (null: none) left out. */
    private boolean changedIn(int[][] rects, boolean[] left) {
        for (int[] r : rects)
            for (int j = (r[1] + TILE - 1) / TILE; j < Math.min(ty, r[3] / TILE); j++)
                for (int i = (r[0] + TILE - 1) / TILE; i < Math.min(tx, r[2] / TILE); i++)
                    if (changed[j * tx + i] && (left == null || !left[j * tx + i])) return true;
        return false;
    }

    private void compare(int[] a, int[] b, boolean[] coverA, boolean[] coverB, boolean[] out) {
        for (int j = 0; j < ty; j++) for (int i = 0; i < tx; i++) out[j * tx + i] = differs(a, b, coverA, coverB, i, j);
    }

    /** Tile (i, j) differs where neither picture is covered by the overlay. */
    private boolean differs(int[] a, int[] b, boolean[] coverA, boolean[] coverB, int i, int j) {
        int x0 = i * TILE / STEP_X, x1 = Math.min(cols, x0 + TILE / STEP_X);
        for (int y = j * TILE / STEP_Y, y1 = Math.min(rows, y + TILE / STEP_Y); y < y1; y++) {
            for (int o = y * cols + x0, e = y * cols + x1; o < e; o++) {
                int p = a[o], q = b[o];
                if (p == q || !differs(p, q)) continue;
                int cell = OverlayCover.cell((o - y * cols) * STEP_X, y * STEP_Y, w);
                if (!covered(coverA, cell) && !covered(coverB, cell)) return true;
            }
        }
        return false;
    }

    /** A pixel of the rectangle differs where the overlay covers neither picture. */
    private boolean differsIn(int[] rect, int[] a, int[] b, boolean[] coverA) {
        for (int y = (rect[1] + STEP_Y - 1) / STEP_Y; y < Math.min(rows, (rect[3] + STEP_Y - 1) / STEP_Y); y++)
            for (int x = (rect[0] + STEP_X - 1) / STEP_X; x < Math.min(cols, (rect[2] + STEP_X - 1) / STEP_X); x++)
                if (differs(a[y * cols + x], b[y * cols + x])) {
                    int cell = OverlayCover.cell(x * STEP_X, y * STEP_Y, w);
                    if (!covered(coverA, cell) && !covered(cover, cell)) return true;
                }
        return false;
    }

    private static boolean differs(int p, int q) {
        return Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > TOL || Math.abs((p >> 8 & 255) - (q >> 8 & 255)) > TOL
                || Math.abs((p & 255) - (q & 255)) > TOL;
    }

    private static boolean covered(boolean[] cells, int cell) {
        return cells != null && cells[cell];
    }

    private void copyTile(int[] from, int[] to, int i, int j) {
        int x0 = i * TILE / STEP_X, n = Math.min(cols, x0 + TILE / STEP_X) - x0;
        for (int y = j * TILE / STEP_Y, y1 = Math.min(rows, y + TILE / STEP_Y); y < y1; y++)
            System.arraycopy(from, y * cols + x0, to, y * cols + x0, n);
    }

    @Override
    public String toString() {
        int r = 0;
        if (restless != null) for (boolean b : restless) if (b) r++;
        return need + (atHome ? " home" : "") + ", " + r + " restless tiles of " + (restless == null ? 0 : restless.length)
                + (focus == null ? "" : ", focus " + Arrays.deepToString(focus));
    }
}
