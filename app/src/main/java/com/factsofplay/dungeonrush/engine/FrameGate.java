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
 *   Issue #32: the battle screen is also known by its signature (the tiles that stayed the same between its reads,
 *   not the room), never while a Pick One of a learned layout is shown; a moving screen that is neither it nor a learned Pick One waits up to AUTO_WAIT_MS; after the
 *   app's own tap (tapped()) the Pick One's changes are not read for TAP_QUIET_MS. Before the verdict too, a change in
 *   the cards' icons alone asks for no read (with auto-pick off it is read: the handlers' second reading).
 * - issue #37: a scene that keeps scrolling and that no handler knew on SCROLL_READS reads in a row (a co-op dungeon)
 *   is not read on its way, at most SCROLL_READ_MS long, while what stands still around it stays the same (scrolling()).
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

    /**
     * Issue #32 (1.1.14 log, 20.12.2026, 20:44-21:04): the dungeon room in the middle of the battle screen is another
     * one after most Pick Ones, so the battle screen that comes back was 10.7-62.0% off the kept one and was read
     * whole (180 whole reads that found it, for 259 Pick Ones; the reads 79-93% off found a screen the app reads).
     * Its signature is what stays: every read that shows the battle screen (an idle screen with its forge level label)
     * is compared with the signature's picture, and a tile that differed on SIGN_LEAVE such reads in a row is left
     * out of it from then on (signLoose): one read of a popup that dims a part of the screen does not wear it down.
     * With auto-pick on, a frame whose signature tiles are at most AUTO_SHARE off is the battle screen, unless it shows
     * a Pick One of a learned layout (pickOnes). A popup dims the signature tiles (the lower part, slots, buttons and
     * tab bar), so it is still read.
     *
     * SIGN_MIN: the signature counts only while at least this share of all tiles is in it (the battle screen in
     * another room was at most 62% off: the room alone leaves more than 0.38 of the tiles; a smaller signature can
     * match a popup that leaves the room's frame as it was). SIGN_LEARN_MAX: a battle read whose signature tiles are
     * more than this share off teaches nothing (a dimmed popup that still shows the level label); SIGN_RESTART such
     * reads in a row start the signature again from the last one.
     */
    static final double SIGN_MIN = 0.30, SIGN_LEARN_MAX = 0.5;
    static final int SIGN_RESTART = 3, SIGN_LEAVE = 2;
    /**
     * The battle screen's signature picture (a tile is taken from a battle read where it did not differ), its overlay
     * cover; null: none yet.
     */
    private int[] signRef;
    private boolean[] signCover, signLoose;
    /** Per tile: battle reads in a row where it differed from signRef. */
    private int[] signMiss;
    /** Tiles in the signature, battle reads it learned from (0: not usable yet), rejected reads in a row. */
    private int signStable, signLearned, signRejects;
    /** For the log: restarts after the first start, rejected battle reads, both since the gate was made. */
    private int signRestarts, signRejected;
    /** signMatch()'s count of signature tiles off. */
    private int signOffCount;
    /** The last signature comparison, for the log: "3.1% (12 of 386 signature tiles)". */
    private String signText;
    /** The last look or settled() took the frame for the battle screen by its signature. */
    private boolean bySignature;

    /**
     * Issue #32: auto-pick on, a screen that changed and still moves, neither the battle screen nor a Pick One of a
     * learned layout (pickOnes), waits up to this long for a standing frame (MAX_WAIT_MS otherwise): the Pick One's
     * close, the chest, the room that slides in are not read on the way.
     */
    static final long AUTO_WAIT_MS = 1000;
    /** Whether the frame looked at (thinned()) shows a Pick One of a learned layout (PickOneRead.match). */
    public interface PickOnes {
        boolean shown();
    }

    private PickOnes pickOnes;

    public void pickOnes(PickOnes p) {
        pickOnes = p;
    }

    /**
     * Issue #32: after the app's own tap on a Choose button (tapped()), this long, the Pick One's changes (the pressed
     * button, the closing cards: 1.1.14 read them 185 ms after the tap, 11 times in one 72 s window) are not read, nor
     * its safety read. A screen that comes and stands (the rarity confirmation) is read as before.
     */
    static final long TAP_QUIET_MS = 1000;
    private long tapAt = NO_TAP;
    private static final long NO_TAP = Long.MIN_VALUE;
    /** What the last look left unread for issue #32's rules, for the log; null: none. */
    private String heldBack;

    /** The app tapped a Choose button itself (auto-pick). */
    public void tapped(long now) {
        if (recorder != null) recorder.simple(now, GateRecorder.TAPPED);
        tapAt = now;
    }

    /**
     * The last look left the frame unread for one of issue #32's rules: "after the app's tap" or "a moving screen";
     * null otherwise (see autoPickSkipped() for the battle screen taken by its signature). Valid until the next look.
     */
    public String heldBack() {
        return heldBack;
    }

    /**
     * Issue #37 (1.1.16 recording, 25.12.2026, 02:31-02:36): in a co-op dungeon the room scrolls with the player, so
     * nearly every look was "another screen" and the fight was read whole about once a second without finding a screen
     * the app reads. What stands still there (the top bar, the title, the buttons) is learned from the reads that found
     * nothing: the tiles that were the same on all of them (scrollFixed). After SCROLL_READS such reads in a row a
     * moving frame with at most SCROLL_OFF of the fixed tiles changed is the same scene and waits. Pieces of the floor
     * stay the same by chance for a read or two: in the recording 0 to 0.4 of the fixed tiles were off while the room
     * scrolled, 0.9 and more when a popup dimmed the screen or another one came. With fewer than SCROLL_FEW fixed tiles
     * the top bar is what is left, and at most SCROLL_OFF_FEW may change: another title alone is another screen.
     * A screen that stands is not moving: it is read as before. What none of that tells is read SCROLL_READ_MS after
     * the last whole read (DEEP_SCREEN_MS, the safety read's pace on the screens the app reads).
     *
     * SCROLL_TILES: at least this many fixed tiles must have a pixel brighter than SCROLL_BRIGHT, one that a popup's
     * dimming (to about half) takes more than TOL from; black borders tell nothing.
     */
    static final double SCROLL_OFF = 0.4, SCROLL_OFF_FEW = 0.1;
    static final int SCROLL_FEW = 40, SCROLL_READS = 2, SCROLL_TILES = 6, SCROLL_BRIGHT = 60;
    static final long SCROLL_READ_MS = DEEP_SCREEN_MS;
    /** The heldBack() of a look left unread for it. */
    public static final String SCROLLING = "a scrolling scene";
    /** Per tile: the same on every read of the scene so far, and bright enough to tell; null: no scene (else at least SCROLL_TILES). */
    private boolean[] scrollFixed;
    /** Reads in a row that found the scene moving and no screen the app reads. */
    private int scrollReads;

    /** A read is done, ref still the picture read before it: does the scene go on, and what stands still in it? */
    private void learnScrolling(Need shown, int[] level) {
        if (shown != Need.IDLE || level != null || lastEvery) {
            scrollFixed = null;
            scrollReads = 0;
            return;
        }
        // a read in parts says nothing of the tiles left out
        if (readIgnored != null || ref == null) return;
        boolean[] fixed = new boolean[tx * ty];
        int n = 0;
        for (int i = 0; i < fixed.length; i++)
            if ((scrollFixed == null || scrollFixed[i]) && bright(prev, i % tx, i / tx)
                    && !differs(ref, prev, refCover, prevCover, i % tx, i / tx)) {
                fixed[i] = true;
                n++;
            }
        if (n < SCROLL_TILES) {
            // another scene: this read is its first
            scrollFixed = null;
            scrollReads = 0;
            return;
        }
        scrollFixed = fixed;
        if (readMass && moving) scrollReads++;
    }

    /** Tile (i, j) has a pixel a popup's dimming would change. */
    private boolean bright(int[] pic, int i, int j) {
        int x0 = i * TILE / STEP_X, x1 = Math.min(cols, x0 + TILE / STEP_X);
        for (int y = j * TILE / STEP_Y, y1 = Math.min(rows, y + TILE / STEP_Y); y < y1; y++)
            for (int o = y * cols + x0, e = y * cols + x1; o < e; o++) {
                int p = pic[o];
                if ((p >> 16 & 255) > SCROLL_BRIGHT || (p >> 8 & 255) > SCROLL_BRIGHT || (p & 255) > SCROLL_BRIGHT) return true;
            }
        return false;
    }

    /** The frame, still moving, shows the scene of the last reads: what stood still in it is as it was. */
    private boolean scrolling(long now, int[] seen, boolean eager, boolean every) {
        if (!moving || eager || every || scrollReads < SCROLL_READS || scrollFixed == null || now - deepAt >= SCROLL_READ_MS) return false;
        int n = 0, off = 0;
        for (int i = 0; i < scrollFixed.length; i++)
            if (scrollFixed[i]) {
                n++;
                if (differs(ref, seen, refCover, cover, i % tx, i / tx)) off++;
            }
        return off <= (n < SCROLL_FEW ? SCROLL_OFF_FEW : SCROLL_OFF) * n;
    }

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
        if (recorder != null) recorder.simple(lastLook, GateRecorder.RESET);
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
        scrollFixed = null;
        scrollReads = 0;
        readAuto = screenNearHome = false;
        tapAt = NO_TAP;
        // the battle screen's signature stays: its layout does not change with a reset (size() forgets it)
    }

    private void forgetSignature() {
        signRef = null;
        signCover = null;
        signLoose = null;
        signMiss = null;
        signStable = signLearned = signRejects = 0;
    }

    /** The read frame (prev) starts the battle screen's signature: every tile in it. */
    private void startSignature() {
        if (signRef != null) signRestarts++;
        signRef = prev.clone();
        signCover = prevCover;
        signLoose = new boolean[tx * ty];
        signMiss = new int[tx * ty];
        signStable = signLoose.length;
        signLearned = signRejects = 0;
    }

    /**
     * A read showed the battle screen (its forge level label): a tile that differed from the signature's picture on
     * SIGN_LEAVE such reads in a row leaves the signature; a tile that did not differ takes this read's picture.
     */
    private void learnSignature() {
        int n = tx * ty;
        if (signRef == null || signRef.length != prev.length || signLoose.length != n) {
            startSignature();
            return;
        }
        boolean[] off = new boolean[n];
        int offCount = 0;
        for (int i = 0; i < n; i++)
            if (!signLoose[i] && differs(signRef, prev, signCover, prevCover, i % tx, i / tx)) {
                off[i] = true;
                offCount++;
            }
        if (offCount > SIGN_LEARN_MAX * signStable) {
            signRejected++;
            if (++signRejects >= SIGN_RESTART) startSignature();
            return;
        }
        signRejects = 0;
        for (int i = 0; i < n; i++) {
            if (signLoose[i]) continue;
            if (!off[i]) {
                signMiss[i] = 0;
                copyTile(prev, signRef, i % tx, i / tx);
            } else if (++signMiss[i] >= SIGN_LEAVE) {
                signLoose[i] = true;
                signStable--;
            }
        }
        // the tiles not copied keep their old picture: what was covered on either is unknown
        signCover = OverlayCover.union(signCover, prevCover);
        signLearned++;
        if (signStable < SIGN_MIN * n) startSignature();
    }

    /** The frame's signature tiles are at most AUTO_SHARE off the battle screen's; how far is kept in signText. */
    private boolean signMatch(int[] seen) {
        int n = tx * ty;
        if (signRef == null || signLearned == 0 || signRef.length != seen.length || signLoose.length != n || signStable < SIGN_MIN * n)
            return false;
        int off = 0, most = (int) (AUTO_SHARE * signStable);
        for (int i = 0; i < n && off <= most; i++)
            if (!signLoose[i] && differs(signRef, seen, signCover, cover, i % tx, i / tx)) off++;
        signOffCount = off;
        signOff = 100.0 * off / signStable;
        signText = String.format(java.util.Locale.US, "%s%.1f%% (%d of %d signature tiles)", off > most ? "over " : "", signOff, off, signStable);
        return off <= most;
    }

    /** For the log and tests: tiles in the battle screen's signature (0: none usable yet). */
    public int signatureTiles() {
        return signLearned == 0 ? 0 : signStable;
    }

    /** For the log: times the signature started again after its first start (too small, or SIGN_RESTART rejected reads). */
    public int signatureRestarts() {
        return signRestarts;
    }

    /** For the log: battle reads that taught the signature nothing (more than SIGN_LEARN_MAX of it off). */
    public int signatureRejects() {
        return signRejected;
    }

    /**
     * The verdict for the Pick One on screen was made (true), or a Pick One not judged yet came (false): see pictures.
     */
    public void verdict(boolean made) {
        if (recorder != null) recorder.verdict(lastLook, made);
        verdict = made;
    }

    /**
     * The least time between two reads of small changes (ThermalBrake: the phone hot), 0: the usual pace (GAP_MS). Not
     * held back: a changed screen, the first frame, an eager look, and a Pick One's cards before its verdict.
     */
    public void brake(long gapMs) {
        if (recorder != null) recorder.brake(lastLook, gapMs);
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
        /** One of them was taken by the signature (its share off is that of the signature tiles). */
        boolean bySignature;

        void add(long since, double off, boolean signature) {
            if (n++ == 0) at = since;
            max = Math.max(max, off);
            bySignature |= signature;
        }

        void clear() {
            n = 0;
            max = 0;
            bySignature = false;
        }

        void copy(Taken o) {
            n = o.n;
            at = o.at;
            max = o.max;
            bySignature = o.bySignature;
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
                .append(awayRead.bySignature ? " (by signature" : " (").append(awayRead.bySignature ? ", up to " : "up to ")
                .append(String.format(java.util.Locale.US, "%.1f%%", awayRead.max)).append("), from a change that began ")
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
        if (!autoPick || every || homeWatch == null || need != Need.IDLE && screenNearHome || !nearBattle(seen))
            return read(now, autoOnBattle() ? null : ignored, mass, why);
        autoWhy = bySignature ? why + " (signature)" : why;
        autoOff = bySignature ? signOff : 100.0 * offCount / offCalm;
        autoOffText = bySignature ? signText : autoMeasured;
        autoMeasured = null;
        long since = diffSince == 0 ? now : diffSince;
        taken.add(since, autoOff, bySignature);
        // how far off, by the test that took it
        boolean far = bySignature ? signOffCount > HOME_SHARE * signStable : offCount > HOME_SHARE * offCalm;
        if (!far) away.clear();
        else away.add(since, autoOff, bySignature);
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
        if (bySignature) {
            // the room is another one: the next looks compare with this frame, not with the battle screen read before
            ref = seen.clone();
            refCover = cover;
        }
        return Act.HOME;
    }

    /**
     * Issue #32: with auto-pick on, a screen that changed and still moves waits for a standing frame up to AUTO_WAIT_MS,
     * unless it is the battle screen (readOr takes it unread) or a Pick One of a learned layout (read now).
     */
    private boolean holdMoving(long now, int[] seen, boolean eager, boolean every) {
        if (!autoPick || homeWatch == null || every || eager || !moving || now - changeSince >= AUTO_WAIT_MS) return false;
        if (pickShown()) return false;
        boolean battle = nearBattle(seen);
        autoMeasured = null;
        return !battle;
    }

    /** signMatch()'s share off, in %. */
    private double signOff;

    /**
     * The frame is the battle screen for auto-pick: close to its last read picture (nearHome), or else by its
     * signature (signMatch, issue #32; bySignature says which). Never while it shows a Pick One of a learned layout:
     * the cards can leave the signature tiles as they were (a shrunk signature, a popup over the room alone).
     */
    private boolean nearBattle(int[] seen) {
        bySignature = false;
        boolean home = nearHome(seen);
        if (!home && !signMatch(seen)) return false;
        if (pickShown()) return false;
        bySignature = !home;
        return true;
    }

    /** The frame looked at shows a Pick One of a learned layout (pickOnes); recorded for the replay. */
    private boolean pickShown() {
        boolean shown = pickOnes != null && pickOnes.shown();
        if (recorder != null) recorder.pickShown(shown);
        return shown;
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
        stampAt = new int[tx * ty];
        for (int j = 0; j < ty; j++)
            for (int i = 0; i < tx; i++) {
                int x0 = i * TILE / STEP_X, y0 = j * TILE / STEP_Y;
                stampAt[j * tx + i] = Math.min(cols, x0 + TILE / STEP_X) - x0 >= STAMP && y0 < rows ? y0 * cols + x0 : -1;
            }
        forgetSignature();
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
        int v = prev[y / STEP_Y * cols + x / STEP_X];
        // a look's number in the alpha byte (stamp()): the screen's own alpha is opaque
        return tileLog != null && y / STEP_Y % (TILE / STEP_Y) == 0 && x / STEP_X % (TILE / STEP_X) < STAMP ? v | 0xFF000000 : v;
    }

    /**
     * @param eager a second frame is wanted now (a Pick One read once): no waiting for the pace or for a standing screen
     * @param every a screen is expected that must not be taken for the idle one (a fight just started from the list)
     */
    public Act look(long now, boolean eager, boolean every) {
        if (recorder != null) recorder.before(now, w, h, tx, ty, this);
        boolean first = prev == null;
        lookId++;
        if (tileLog != null) stamp(cur, lookId);
        Act a = lookAt(now, eager, every);
        if (recorder != null) {
            if (first) Arrays.fill(moved, false);
            recorder.look(now, lookId, w, h, tx, ty, cols, rows, eager, every, autoPick, first, moved, prev, prevCover, a.ordinal(), why(a));
        }
        return a;
    }

    /** The time of the last look: the time of the calls that do not carry one, in the recording. */
    private long lastLook;

    /** What records the gate's input (step 6 of issue #32); null: nothing. */
    private GateRecorder recorder;

    public void record(GateRecorder r) {
        recorder = r;
        tileLog = r;
    }

    /**
     * The outcome of the gate's tile tests, kept (GateRecorder) or handed back (GateReplay). Each look's picture
     * carries the look's number in the alpha bytes of every tile's first STAMP pixels (the tests compare the colour
     * channels alone), so the number travels with each tile into ref, the battle screen's picture and the signature.
     */
    interface TileLog {
        /**
         * Tile t of the pictures of looks a and b, with the overlay covering the cells of this key (coverKey(): 0
         * none): 1 differs, 0 the same, -1 not known (the pixels decide).
         */
        int known(int a, int b, int t, long cover);

        /** Tile t of the pictures of looks a and b was tested (t == tiles: the watched rectangle). */
        void compared(int a, int b, int t, long cover, boolean differs);
    }

    private TileLog tileLog;
    /** Looks so far: the number a look's picture carries. */
    private int lookId;
    static final int STAMP = 4;
    /** Per tile, row by row: where its first pixel is on the thinned picture; -1: fewer than STAMP pixels in its first row. */
    private int[] stampAt;

    /** Replay: the tile tests' recorded outcomes. */
    void replayWith(TileLog log) {
        tileLog = log;
    }

    /** Replay: a look the recording has no picture of (another app in front) still takes a number. */
    void skipLook() {
        lookId++;
    }

    /** Replay: a new gate in place of one that had made this many looks (the numbers go on). */
    void startAt(int looks) {
        lookId = looks;
    }

    /** The number of the last look. */
    int lookId() {
        return lookId;
    }

    private void stamp(int[] pic, int id) {
        for (int o : stampAt)
            if (o >= 0) for (int k = 0; k < STAMP; k++) pic[o + k] = pic[o + k] & 0xFFFFFF | (id >>> 8 * k & 255) << 24;
    }

    /** The look whose picture tile t of pic comes from; 0 or less: not known. */
    private int stampOf(int[] pic, int t) {
        int o = stampAt[t];
        if (o < 0) return -1;
        int id = 0;
        for (int k = 0; k < STAMP; k++) id |= (pic[o + k] >>> 24) << 8 * k;
        return id;
    }

    /**
     * The layout of saveState(): a replay loads only a state of its own layout (another one starts the replay cold).
     * Raise it with any change of the fields written. Layout 1 (1.1.16) is layout 2 without its
     * last two fields: it is loaded with them empty, so those recordings still show what this build does.
     */
    static final int STATE_LAYOUT = 2;

    /**
     * Everything the next looks depend on, for the recording (GateRecorder: before the first look of a chunk, and
     * after looks behind another app): a replay that starts here decides as this gate does. Changes nothing.
     */
    void saveState(GateState.Out o) {
        o.v(STATE_LAYOUT);
        o.v(lookId);
        o.z(lastLook);
        picture(o, prev);
        picture(o, ref);
        picture(o, homeRef);
        picture(o, seenRef);
        picture(o, signRef);
        o.ints(heat);
        o.ints(homeHeat);
        o.ints(seenHeat);
        o.ints(heatBefore);
        o.ints(hist);
        o.bools(prevCover);
        o.bools(refCover);
        o.bools(homeCover);
        o.bools(seenCover);
        o.bools(signCover);
        o.bools(homeLoose);
        o.bools(signLoose);
        o.ints(signMiss);
        o.v(signStable);
        o.v(signLearned);
        o.v(signRejects);
        o.v(signRestarts);
        o.v(signRejected);
        o.v(need.ordinal());
        o.rects(focus);
        o.rects(seenFocus);
        o.bools(pictures);
        o.flag(verdict);
        o.z(picturesLeftAt);
        o.v(idleReads);
        o.v(everyReads);
        o.z(changeSince);
        o.flag(mass);
        o.z(readAt);
        o.z(deepAt);
        o.flag(moving);
        o.flag(quick);
        o.flag(standing);
        o.values(watch);
        o.values(homeWatch);
        o.z(watchReadAt);
        o.v(againLeft);
        o.flag(reading);
        o.flag(readMass);
        o.bools(readIgnored);
        o.bools(readKeeps);
        o.z(homeDeepAt);
        o.flag(atHome);
        o.flag(onSeen);
        o.flag(seenKept);
        o.z(seenFor);
        o.values(readLearn);
        o.values(readOff);
        o.z(tapAt);
        o.z(brakeGapMs);
        o.flag(autoPick);
        for (Taken k : new Taken[]{taken, away, takenRead, awayRead}) {
            o.v(k.n);
            o.z(k.at);
            o.d(k.max);
            o.flag(k.bySignature);
        }
        o.flag(readAuto);
        o.flag(screenNearHome);
        o.flag(lastEvery);
        o.z(diffSince);
        o.s(readWhy);
        o.s(waitWhy);
        o.z(homeOff);
        o.v(offTiles.size());
        for (int x : offTiles) o.v(x);
        o.bools(scrollFixed);
        o.v(scrollReads);
    }

    /**
     * Replay: the state saveState() wrote, into a gate just sized for that frame (size()).
     *
     * @return false: not this layout's, or not read to its end (the gate is then of no use)
     */
    boolean loadState(GateState.In in) throws java.io.IOException {
        long layout = in.v();
        if (layout != STATE_LAYOUT && layout != 1) return false;
        lookId = (int) in.v();
        lastLook = in.z();
        prev = picture(in);
        ref = picture(in);
        homeRef = picture(in);
        seenRef = picture(in);
        signRef = picture(in);
        heat = in.ints();
        homeHeat = in.ints();
        seenHeat = in.ints();
        heatBefore = in.ints();
        hist = in.ints();
        prevCover = in.bools();
        refCover = in.bools();
        homeCover = in.bools();
        seenCover = in.bools();
        signCover = in.bools();
        homeLoose = in.bools();
        signLoose = in.bools();
        signMiss = in.ints();
        signStable = (int) in.v();
        signLearned = (int) in.v();
        signRejects = (int) in.v();
        signRestarts = (int) in.v();
        signRejected = (int) in.v();
        need = Need.values()[(int) in.v()];
        focus = in.rects();
        seenFocus = in.rects();
        pictures = in.bools();
        verdict = in.flag();
        picturesLeftAt = in.z();
        idleReads = (int) in.v();
        everyReads = (int) in.v();
        changeSince = in.z();
        mass = in.flag();
        readAt = in.z();
        deepAt = in.z();
        moving = in.flag();
        quick = in.flag();
        standing = in.flag();
        watch = in.values();
        homeWatch = in.values();
        watchReadAt = in.z();
        againLeft = (int) in.v();
        reading = in.flag();
        readMass = in.flag();
        readIgnored = in.bools();
        readKeeps = in.bools();
        homeDeepAt = in.z();
        atHome = in.flag();
        onSeen = in.flag();
        seenKept = in.flag();
        seenFor = in.z();
        readLearn = in.values();
        readOff = in.values();
        tapAt = in.z();
        brakeGapMs = in.z();
        autoPick = in.flag();
        for (Taken k : new Taken[]{taken, away, takenRead, awayRead}) {
            k.n = (int) in.v();
            k.at = in.z();
            k.max = in.d();
            k.bySignature = in.flag();
        }
        readAuto = in.flag();
        screenNearHome = in.flag();
        lastEvery = in.flag();
        diffSince = in.z();
        readWhy = in.s();
        waitWhy = in.s();
        homeOff = in.i();
        offTiles.clear();
        for (long k = in.v(); k > 0; k--) offTiles.add((int) in.v());
        scrollFixed = layout == 1 ? null : in.bools();
        scrollReads = layout == 1 ? 0 : (int) in.v();
        return heat != null && hist != null && heat.length == tx * ty && in.atEnd();
    }

    /** A picture into the state: the look each tile comes from, its colours (GateState). */
    private void picture(GateState.Out o, int[] pic) {
        if (!o.picture(pic)) return;
        for (int t = 0; t < tx * ty; t++) o.tile(pic, cols, rows, t % tx, t / tx, t, stampAt[t] < 0 ? -1 : stampOf(pic, t));
    }

    private int[] picture(GateState.In in) throws java.io.IOException {
        boolean[] done = new boolean[1];
        int[] pic = in.picture(cols * rows, done);
        if (pic == null || done[0]) return pic;
        for (int t = 0; t < tx * ty; t++) {
            int id = in.tile(pic, cols, rows, t % tx, t / tx, t);
            int o = stampAt[t];
            if (id > 0 && o >= 0) for (int k = 0; k < STAMP; k++) pic[o + k] = pic[o + k] & 0xFFFFFF | (id >>> 8 * k & 255) << 24;
        }
        return pic;
    }

    /** The reason of an act, for the recording. */
    private String why(Act a) {
        if (a == Act.READ) return readWhy;
        if (a == Act.WAIT) return heldBack != null ? waitWhy + "; held: " + heldBack : waitWhy;
        if (autoWhy != null) return autoPickSkipped();
        return heldBack == null ? "" : heldBack;
    }

    private Act lookAt(long now, boolean eager, boolean every) {
        boolean first = prev == null;
        lastLook = now;
        if (!first) {
            compare(prev, cur, prevCover, cover, moved);
            for (int i = 0; i < moved.length; i++) hist[i] = hist[i] << 1 | (moved[i] ? 1 : 0);
        }
        int[] seen = cur;
        cur = first ? new int[seen.length] : prev;
        prev = seen;
        prevCover = cover;
        standing = moving = picturesLeft = false;
        autoWhy = autoMeasured = heldBack = null;
        lastEvery = every;
        if (tapAt != NO_TAP && now - tapAt >= TAP_QUIET_MS) tapAt = NO_TAP;
        // after the app's own tap, on the Pick One it tapped (issue #32)
        boolean quiet = autoPick && tapAt != NO_TAP && need != Need.IDLE && !every;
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
            if (mass && !wait && scrolling(now, seen, eager, every)) {
                heldBack = SCROLLING;
                // no hurry: the next look at the usual pace (moving() asks for one soon)
                moving = false;
                return waitFor("another screen");
            }
        } else changeSince = 0;
        if (mass) {
            // what moved on the way here was the popup, not the idle screen
            if (atHome && heatBefore != null) homeHeat = heatBefore;
            if (onSeen && heatBefore != null) seenHeat = heatBefore;
            if (wait) return waitFor("another screen");
            if (holdMoving(now, seen, eager, every)) {
                heldBack = "a moving screen";
                return waitFor("another screen");
            }
            return readOr(now, seen, null, true, "another screen", every);
        }
        boolean some = false;
        for (int i = 0; i < changed.length; i++) {
            heat[i] = moved[i] ? Math.min(HEAT_MAX, heat[i] + HEAT_UP) : Math.max(0, heat[i] - 1);
            restless[i] = idle ? heat[i] >= HEAT_ON : busy(i);
            if (changed[i] && !restless[i]) some = true;
        }
        if (wait) return waitFor("small popup");
        boolean due = eager || now - readAt >= Math.max(GAP_MS, brakeGapMs);
        if (quiet && (need == Need.EVERY || calm < 0.1 * changed.length || (focus != null ? changedIn(focus, null) : some))) {
            heldBack = "after the app's tap";
            return Act.SKIP;
        }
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
        // the item icons' animation alone asks for no read, before the verdict too: the frame confirms the Pick One's
        // first reading by its pixels (issue #32: 1.1.14 read the cards again 91 ms after the first sighting, for the
        // icons alone, on 12 to 16 Pick Ones of every 72 s)
        // with auto-pick off a Pick One not judged yet is read again: its second reading is the handlers' check
        boolean[] still = focus != null && (verdict || autoPick) ? pictures : null;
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
        if (!quiet && now - deepAt >= (check ? AUTO_CHECK_MS : idle ? DEEP_IDLE_MS : DEEP_SCREEN_MS) && now - readAt >= brakeGapMs)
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
        autoWhy = autoMeasured = heldBack = null;
        Act a = readOr(now, prev, null, mass, waitWhy + ", held", lastEvery);
        if (recorder != null) recorder.settled(now, lookId, a.ordinal(), why(a));
        return a;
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

    /**
     * For the READ handed out, before done(): the frame shows the screen seen before (an opponent's profile) dimmed,
     * with a popup over it: where the popup is, for PopupRead (issue #37); null otherwise. Decides nothing here.
     */
    public PopupArea popupOverSeen() {
        if (!reading || seenRef == null || prev == null || seenRef.length != prev.length) return null;
        return PopupArea.find(seenRef, prev, seenCover, prevCover, w, h);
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
        boolean recorded = recorder != null && reading;
        long at = readAt;
        boolean home = handled(shown, focus, level, remember, pictures);
        // after the call: its tile tests (the signature's) go with it
        if (recorded) recorder.done(at, lookId, shown.ordinal(), focus, level, remember, pictures);
        return home;
    }

    private boolean handled(Need shown, int[][] focus, int[] level, boolean remember, boolean[] pictures) {
        seenKept = false;
        if (!reading || prev == null) return false;
        reading = false;
        boolean wasHome = atHome;
        long deepBefore = deepAt;
        if (shown == Need.IDLE && level != null) learnSignature();
        learnScrolling(shown, level);
        if (shown == Need.IDLE) tapAt = NO_TAP;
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
        // by either test that takes a frame for the battle screen (nearBattle)
        screenNearHome = need != Need.IDLE && autoPick && homeWatch != null && (nearHome(prev) || signMatch(prev));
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
        if (recorder != null) recorder.simple(lastLook, GateRecorder.FORGET);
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
        tapAt = NO_TAP;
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
        if (tileLog == null) return pixelsDiffer(a, b, coverA, coverB, i, j);
        int t = j * tx + i, sa = stampOf(a, t), sb = stampOf(b, t);
        if (sa <= 0 || sb <= 0) return pixelsDiffer(a, b, coverA, coverB, i, j);
        long ck = coverKey(coverA, coverB, t);
        int k = tileLog.known(sa, sb, t, ck);
        if (k >= 0) return k == 1;
        boolean d = pixelsDiffer(a, b, coverA, coverB, i, j);
        tileLog.compared(sa, sb, t, ck, d);
        return d;
    }

    private boolean pixelsDiffer(int[] a, int[] b, boolean[] coverA, boolean[] coverB, int i, int j) {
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
        if (tileLog == null) return pixelsDifferIn(rect, a, b, coverA);
        // known by the pictures of the rectangle's first tile
        int t = Math.min(ty - 1, Math.max(0, rect[1] / TILE)) * tx + Math.min(tx - 1, Math.max(0, rect[0] / TILE));
        int sa = stampOf(a, t), sb = stampOf(b, t), n = tx * ty;
        if (sa <= 0 || sb <= 0) return pixelsDifferIn(rect, a, b, coverA);
        long ck = cellsKey(coverA, cover, rect[0], rect[1], rect[2], rect[3]);
        int k = tileLog.known(sa, sb, n, ck);
        if (k >= 0) return k == 1;
        boolean d = pixelsDifferIn(rect, a, b, coverA);
        tileLog.compared(sa, sb, n, ck, d);
        return d;
    }

    /**
     * The cells the overlay covers in tile t on either picture, as a key for TileLog (0: none): the same two tiles
     * can be tested with other covers in one look (the idle screen's and the signature's), to another outcome.
     */
    private long coverKey(boolean[] a, boolean[] b, int t) {
        long ka = tileKeys(a)[t], kb = tileKeys(b)[t];
        if (ka == 0 || ka == kb) return kb;
        if (kb == 0) return ka;
        int i = t % tx, j = t / tx;
        return cellsKey(a, b, i * TILE, j * TILE, (i + 1) * TILE, (j + 1) * TILE);
    }

    /** The covered cells of the rectangle {x0, y0, x1, y1} (pixels) on either cover, hashed (FNV-1a); 0: none. */
    private long cellsKey(boolean[] a, boolean[] b, int x0, int y0, int x1, int y1) {
        if (a == null && b == null) return 0;
        int across = OverlayCover.cells(w);
        long key = 0xcbf29ce484222325L;
        boolean any = false;
        for (int cy = Math.max(0, y0) / OverlayCover.CELL; cy <= (Math.min(h, y1) - 1) / OverlayCover.CELL; cy++)
            for (int cx = Math.max(0, x0) / OverlayCover.CELL; cx <= (Math.min(w, x1) - 1) / OverlayCover.CELL; cx++) {
                int cell = cy * across + cx;
                if (!coveredAt(a, cell) && !coveredAt(b, cell)) continue;
                any = true;
                key = (key ^ cell) * 0x100000001b3L;
            }
        return any ? key : 0;
    }

    private static boolean coveredAt(boolean[] cells, int cell) {
        return cells != null && cell < cells.length && cells[cell];
    }

    /** Per cover (covers are not written to), each tile's cellsKey; the last few kept. */
    private final boolean[][] keyed = new boolean[4][];
    private final long[][] keys = new long[4][];
    private int keyNext;
    private long[] noKeys = new long[0];

    private long[] tileKeys(boolean[] c) {
        if (c == null) {
            if (noKeys.length != tx * ty) noKeys = new long[tx * ty];
            return noKeys;
        }
        for (int k = 0; k < keyed.length; k++) if (keyed[k] == c && keys[k].length == tx * ty) return keys[k];
        long[] out = new long[tx * ty];
        for (int t = 0; t < out.length; t++) {
            int i = t % tx, j = t / tx;
            out[t] = cellsKey(c, null, i * TILE, j * TILE, (i + 1) * TILE, (j + 1) * TILE);
        }
        keyed[keyNext] = c;
        keys[keyNext] = out;
        keyNext = (keyNext + 1) % keyed.length;
        return out;
    }

    private boolean pixelsDifferIn(int[] rect, int[] a, int[] b, boolean[] coverA) {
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
