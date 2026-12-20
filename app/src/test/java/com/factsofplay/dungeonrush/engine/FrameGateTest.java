package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;
import com.factsofplay.dungeonrush.engine.FrameGate.Repeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** Which frames are read (issue #8): drawn screens with a fight that never stands still, looked at every 200 ms. */
public class FrameGateTest {
    static final int W = 640, H = 1280, T = FrameGate.TILE;

    /** The battle screen's background, a checkerboard, drawn once: every frame starts from a copy of it. */
    private static final int[] BOARD = new int[W * H];
    static {
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) BOARD[y * W + x] = (x / 20 + y / 20) % 2 == 0 ? 0x404040 : 0x909090;
    }

    /** The battle screen: a fight in the middle, a level label and a counter under it. */
    static int[] battle(long t, int counter) {
        int[] p = BOARD.clone();
        fight(p, t, 1);
        fill(p, 64, 1088, 100, 1110, 0x200000 + counter * 0x4000);
        return p;
    }

    /** Tiles 2..7 x 3..9: another picture at every look. */
    static void fight(int[] p, long t, int dim) {
        Random r = new Random(t);
        for (int y = 3 * T; y < 10 * T; y += 8) for (int x = 2 * T; x < 8 * T; x += 8) {
            int c = r.nextInt(256) / dim;
            fill(p, x, y, x + 8, y + 8, c << 16 | c << 8 | c);
        }
    }

    static void fill(int[] p, int x0, int y0, int x1, int y1, int c) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) p[y * W + x] = c;
    }

    static final int[][] CARDS = {{64, 512, 320, 1152}, {320, 512, 576, 1152}};

    /** The battle dimmed, the fight going on, two cards over its lower part. */
    static int[] popup(long t, double open, int value) {
        int[] p = battle(0, 0);
        fight(p, t, 1);
        for (int i = 0; i < p.length; i++) {
            int c = (int) ((p[i] & 255) * (1 - open / 2));
            p[i] = c << 16 | c << 8 | c;
        }
        for (int[] r : CARDS) {
            int c = (int) (0x30 * open);
            fill(p, r[0], r[1], r[2], r[3], c << 16 | c << 8 | 0x80);
        }
        fill(p, 200, 800, 206, 808, 0x100000 * value);   // a digit on the left card
        return p;
    }

    final FrameGate g = new FrameGate();
    long t = 1000;
    /** The frames looked at show a Pick One of a learned layout (FrameGate.pickOnes): read at once with auto-pick on. */
    boolean pickShown;

    {
        g.pickOnes(() -> pickShown);
    }

    Act look(int[] px, boolean eager, boolean every) {
        g.size(W, H);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        return g.look(t, eager, every);
    }

    Act look(int[] px) {
        return look(px, false, false);
    }

    /** The battle until it counts as idle and the fight's tiles are learned; returns the reads it took. */
    int settleOnBattle(long ms) {
        int reads = 0;
        for (long end = t + ms; t < end; t += 200)
            if (look(battle(t, 0)) == Act.READ) { g.done(Need.IDLE, null, null); reads++; }
        return reads;
    }

    /** A popup opens over the battle and is read: it has to stand for one look first. */
    void open(int[][] focus) {
        pickShown = focus != null;
        assertEquals(Act.WAIT, look(popup(t, 1, 0)));
        t += 80;
        assertEquals(Act.READ, look(popup(t, 1, 0)));
        pickShown = false;
        assertNull(g.ignored());
        assertFalse(g.done(Need.SCREEN, focus, null));
    }

    @Test
    public void theFightAloneIsSkipped() {
        int reads = settleOnBattle(6000);
        assertTrue("reads while learning " + reads, reads <= 5);
        int skipped = 0, looks = 0;
        reads = 0;
        for (long end = t + 60_000; t < end; t += 200, looks++) {
            Act a = look(battle(t, 0));
            if (a == Act.SKIP) skipped++;
            if (a == Act.READ) { reads++; assertNull(g.ignored()); g.done(Need.IDLE, null, null); }
        }
        // only the safety reads: one in DEEP_IDLE_MS
        assertEquals(4, reads);
        assertEquals(looks - 4, skipped);
    }

    @Test
    public void aPopupIsReadOnItsSecondFrame() {
        settleOnBattle(6000);
        open(null);
    }

    @Test
    public void anOpeningPopupIsReadOnceItStands() {
        settleOnBattle(6000);
        assertEquals(Act.WAIT, look(popup(t, 0.5, 0)));
        assertTrue(g.moving());
        assertEquals(Repeat.NONE, g.repeat(t));      // the battle's lines do not stand for it
        t += 80;
        assertEquals(Act.WAIT, look(popup(t, 1, 0)));
        t += 80;
        assertEquals(Act.READ, look(popup(t, 1, 0)));
    }

    /** The first step of a fade changes only some tiles: not read as a small change, and not learned as movement. */
    @Test
    public void aPopupsFirstStepIsNotReadByItself() {
        settleOnBattle(6000);
        for (int open = 0; open < 3; open++) {
            int[] first = battle(t, 0);
            fill(first, 0, 15 * T, W, 20 * T, 0x101010);       // 50 of the 158 calm tiles
            assertEquals(Act.WAIT, look(first));
            assertTrue(g.moving());
            t += 80;
            assertEquals(Act.WAIT, look(popup(t, 1, 0)));
            t += 80;
            assertEquals(Act.READ, look(popup(t, 1, 0)));
            g.done(Need.SCREEN, CARDS, null);
            t += 2000;
            assertEquals(Act.HOME, look(battle(t, 0)));
            t += 800;
        }
    }

    /** Few frames come (a slow phone): each one that waits is read as the last one, and the fight is learned all the same. */
    @Test
    public void theFightIsLearnedFromFramesThatWaited() {
        int reads = 0;
        for (int i = 0; i < 60; i++) {
            Act a = look(battle(t, 0));
            t += 200;
            if (a == Act.WAIT) g.settled(t);
            if (a == Act.WAIT || a == Act.READ) { g.done(Need.IDLE, null, null); reads++; t += 1000; }
        }
        assertTrue("reads " + reads, reads <= 8);
    }

    @Test
    public void aPopupThatNeverStandsIsReadAnyway() {
        settleOnBattle(6000);
        long from = t;
        Act a;
        int i = 0;
        do {
            a = look(popup(t, i++ % 2 == 0 ? 0.6 : 1, 0));
            t += 80;
        } while (a == Act.WAIT);
        assertEquals(Act.READ, a);
        assertTrue(t - 80 - from <= FrameGate.MAX_WAIT_MS + 80);
    }

    /** Pick One: the second frame confirms the first without another read, whatever the fight around it does. */
    @Test
    public void theSecondFrameOfAPickOneNeedsNoRead() {
        settleOnBattle(6000);
        open(CARDS);
        t += 330;
        assertEquals(Act.SKIP, look(popup(t, 1, 0), true, false));
        assertEquals(Repeat.AGAIN, g.repeat(t));
    }

    @Test
    public void anotherValueOnTheCardIsReadAtOnce() {
        settleOnBattle(6000);
        open(CARDS);
        t += 330;
        assertEquals(Act.READ, look(popup(t, 1, 5), true, false));
        g.done(Need.SCREEN, CARDS, null);
        t += 200;                                    // not wanted at once: at the usual pace
        assertEquals(Act.WAIT, look(popup(t, 1, 9)));
        assertEquals(Repeat.NONE, g.repeat(t));
        t += 500;
        assertEquals(Act.READ, look(popup(t, 1, 9)));
    }

    /**
     * Issue #15: a change on a card reads the cards alone, also while the fight around them is not known as restless
     * yet; what stood outside them is taken as seen all the same.
     */
    @Test
    public void aCardChangeReadsOnlyTheCards() {
        settleOnBattle(6000);
        open(CARDS);
        t += 330;
        assertEquals(Act.READ, look(popup(t, 1, 5), true, false));
        assertEquals("card changed", g.reason());
        boolean[] left = g.ignored();
        assertNotNull(left);
        assertTrue(left[5 * 10 + 4]);                // the fight above the cards
        assertTrue(left[0]);                         // a corner far from them
        assertFalse(left[12 * 10 + 3]);              // the value on the left card
        assertFalse(left[12 * 10 + 6]);              // the right card
        g.done(Need.SCREEN, CARDS, null);
    }

    /** What changed beside the cards and stood is taken as seen with each card read: it does not add up to another screen. */
    @Test
    public void changesBesideTheCardsDoNotAddUp() {
        settleOnBattle(6000);
        open(CARDS);
        t += 330;
        int[] p = popup(t, 1, 5);
        fill(p, 0, 0, W, 2 * T, 0xFFFFFF);           // 20 tiles above the cards (and 30 of the fight: 25% in all)
        assertEquals(Act.READ, look(p, true, false));
        assertEquals("card changed", g.reason());
        g.done(Need.SCREEN, CARDS, null);
        t += 700;
        p = popup(t, 1, 7);
        fill(p, 0, 0, W, 2 * T, 0xFFFFFF);
        fill(p, 0, 3 * T, T, 18 * T, 0xFFFFFF);      // 15 tiles on each side: 30% with the fight, 40% with the 20 above
        fill(p, 9 * T, 3 * T, W, 18 * T, 0xFFFFFF);
        assertEquals(Act.READ, look(p));
        assertEquals("card changed", g.reason());
        g.done(Need.SCREEN, CARDS, null);
        for (int i = 0; i < 5; i++) {
            t += 200;
            p = popup(t, 1, 7);
            fill(p, 0, 0, W, 2 * T, 0xFFFFFF);
            fill(p, 0, 3 * T, T, 18 * T, 0xFFFFFF);
            fill(p, 9 * T, 3 * T, W, 18 * T, 0xFFFFFF);
            assertEquals("look " + i, Act.SKIP, look(p));
        }
    }

    /** The icon tiles of both cards (CardChange.pictures): 2..3 and 6..7 across, 9..10 down. */
    static boolean[] pictures() {
        boolean[] p = new boolean[(W / T) * (H / T)];
        for (int j = 9; j <= 10; j++) for (int i : new int[]{2, 3, 6, 7}) p[j * (W / T) + i] = true;
        return p;
    }

    /** The cards with an icon whose background animates (an Immortal item): another colour in each phase. */
    static int[] animated(long t, int value, int phase) {
        int[] p = popup(t, 1, value);
        int c = 0x400000 + phase * 0x2010;
        fill(p, 2 * T, 9 * T, 4 * T, 11 * T, c);
        fill(p, 6 * T, 9 * T, 8 * T, 11 * T, c ^ 0x30);
        return p;
    }

    /** A Pick One opens over the battle and is read whole, its icon tiles known. */
    void openPick() {
        pickShown = true;
        assertEquals(Act.WAIT, look(animated(t, 0, 0)));
        t += 80;
        assertEquals(Act.READ, look(animated(t, 0, 0)));
        pickShown = false;
        assertNull(g.ignored());
        assertFalse(g.done(Need.SCREEN, CARDS, null, false, pictures()));
    }

    /**
     * Issue #26 (1.1.10 log): after the verdict the animated icons changed the cards about once on every Pick One, and
     * each time the cards were read again. Now a change in the icons alone is skipped, and the log counts it at the
     * pace of the reads it stands for.
     */
    @Test
    public void afterTheVerdictTheIconsAloneAskForNoRead() {
        settleOnBattle(6000);
        openPick();
        g.verdict(true);
        int left = 0;
        for (int i = 1; i <= 8; i++) {
            t += 200;
            assertEquals("look " + i, Act.SKIP, look(animated(t, 0, i)));
            if (g.picturesLeftUnread()) left++;
        }
        // 1600 ms: one at 800 ms, the next 650 ms later
        assertEquals(2, left);
        assertEquals(Repeat.AGAIN, g.repeat(t));
    }

    /** A text row that changes after the verdict is read as before, with the icons. */
    @Test
    public void afterTheVerdictATextRowIsStillRead() {
        settleOnBattle(6000);
        openPick();
        g.verdict(true);
        t += 700;
        assertEquals(Act.READ, look(animated(t, 5, 1)));
        assertEquals("card changed", g.reason());
        assertFalse(g.picturesLeftUnread());
    }

    /** A change beyond the icons on a card (not a text row) is read too. */
    @Test
    public void afterTheVerdictAChangeBesideTheIconsIsRead() {
        settleOnBattle(6000);
        openPick();
        g.verdict(true);
        t += 700;
        int[] p = animated(t, 0, 1);
        fill(p, T, 14 * T, 2 * T, 15 * T, 0xFFFFFF);   // tile (1, 14) of the left card
        assertEquals(Act.READ, look(p));
        assertEquals("card changed", g.reason());
    }

    /**
     * Issue #32: before the verdict too, a frame whose cards changed in their icons alone is no read: the first
     * reading is handed on again (AGAIN), and the handlers take it as the confirming second frame. 1.1.14 read the
     * cards again for it, 91 ms after the first sighting, on nearly every Pick One.
     */
    @Test
    public void beforeTheVerdictTheIconsAloneConfirmTheFirstReading() {
        settleOnBattle(6000);
        g.autoPick(true);
        openPick();
        t += 90;
        assertEquals(Act.SKIP, look(animated(t, 0, 1), true, false));
        assertEquals(Repeat.AGAIN, g.repeat(t));
        assertTrue(g.picturesLeftUnread());
        // a text row that changed is still read at once
        t += 90;
        assertEquals(Act.READ, look(animated(t, 5, 2), true, false));
        assertEquals("card changed", g.reason());
    }

    /**
     * With auto-pick off, a Pick One not judged yet is read again for its icons alone: that second reading is what the
     * handlers confirm the first with (PickScreen), as in 1.1.14.
     */
    @Test
    public void autoPickOffReadsAPickOneAgainBeforeItsVerdict() {
        settleOnBattle(6000);
        openPick();
        t += 90;
        assertEquals(Act.READ, look(animated(t, 0, 1), true, false));
        assertEquals("card changed", g.reason());
        assertFalse(g.picturesLeftUnread());
    }

    /** A Pick One read without its icons known: the icons are read again. */
    @Test
    public void aNewPickOneOrUnknownIconsReadTheIconsAgain() {
        settleOnBattle(6000);
        g.autoPick(true);
        openPick();
        g.verdict(true);
        t += 700;
        assertEquals(Act.SKIP, look(animated(t, 0, 1)));
        g.verdict(false);
        t += 200;
        assertEquals(Act.SKIP, look(animated(t, 0, 2)));   // not judged yet: the icons alone ask for no read either
        t += 700;
        assertEquals(Act.READ, look(animated(t, 3, 2)));
        g.done(Need.SCREEN, CARDS, null);            // icons not known
        g.verdict(true);
        t += 700;
        assertEquals(Act.READ, look(animated(t, 0, 3)));
        // a read without cards ends the verdict: the cards that come next are another Pick One's
        g.done(Need.SCREEN, null, null, false, pictures());
        t += 700;
        assertEquals(Act.READ, look(animated(t, 7, 4)));
        assertEquals("small change", g.reason());
        g.done(Need.SCREEN, CARDS, null, false, pictures());
        t += 700;
        assertEquals(Act.SKIP, look(animated(t, 7, 5)));   // its icons known: their change alone is no read (issue #32)
        assertTrue(g.picturesLeftUnread());
    }

    /** Issues #4 and #6: what was drawn for a screen goes after two frames without it, also when those are not read. */
    @Test
    public void theBattleScreenIsKnownAgainAndClearsWhatThePopupLeft() {
        settleOnBattle(6000);
        ListPresence tags = new ListPresence();
        open(null);
        tags.listFrame();
        t += 2000;
        assertEquals(Act.HOME, look(battle(t, 0)));
        assertEquals(Repeat.AGAIN, g.repeat(t));
        assertFalse(tags.otherFrame(false));
        t += 200;
        assertEquals(Act.SKIP, look(battle(t, 0)));
        assertEquals(Repeat.AGAIN, g.repeat(t));
        assertTrue(tags.otherFrame(false));
        t += 200;
        assertEquals(Act.SKIP, look(battle(t, 0)));
        assertEquals(Repeat.STILL, g.repeat(t));     // twice is enough; the handlers' still check goes on
    }

    /** The same when the screen behind the popup is not known: it is read twice, as before. */
    @Test
    public void anUnknownScreenIsReadTwice() {
        assertEquals(Act.READ, look(popup(t, 1, 0)));
        g.done(Need.SCREEN, null, null);
        t += 700;
        assertEquals(Act.WAIT, look(battle(t, 0)));
        while (look(battle(t, 0)) == Act.WAIT) t += 80;   // the fight counts as movement here: MAX_WAIT_MS at most
        assertFalse(g.done(Need.IDLE, null, null));
        t += 200;
        assertEquals(Act.WAIT, look(battle(t, 0)));
        assertEquals(Repeat.NONE, g.repeat(t));      // one read can miss a popup: no second miss from it
        t += 500;
        assertEquals(Act.READ, look(battle(t, 0)));
        assertTrue(g.done(Need.IDLE, null, null));
    }

    @Test
    public void whatChangedBehindThePopupIsReadSoonWithoutTheFight() {
        settleOnBattle(6000);
        open(null);
        t += 2000;
        assertEquals(Act.HOME, look(battle(t, 1)));  // the counter went on
        t += 200;
        assertEquals(Act.WAIT, look(battle(t, 1)));
        assertEquals(Repeat.AGAIN, g.repeat(t));     // the second miss does not wait for it
        t += 500;
        assertEquals(Act.READ, look(battle(t, 1)));
        assertNotNull(g.ignored());
        assertTrue(g.ignored()[5 * 10 + 4]);         // the fight
        assertFalse(g.ignored()[17 * 10 + 1]);       // the counter
        assertTrue(g.done(Need.IDLE, null, null));
        t += 200;
        assertEquals(Act.SKIP, look(battle(t, 1)));
    }

    @Test
    public void aCounterOnTheBattleScreenCanWait() {
        settleOnBattle(6000);
        long from = t;
        Act a;
        while ((a = look(battle(t, 1))) != Act.READ || g.ignored() == null) {
            if (a == Act.READ) g.done(Need.IDLE, null, null);
            t += 200;
            assertTrue(t - from <= 2 * FrameGate.IDLE_SMALL_MS);
            if (g.repeat(t) == Repeat.NONE) assertEquals(Act.READ, a);   // its lines still stand
        }
        assertFalse(g.ignored()[17 * 10 + 1]);
    }

    /** No image comes while the screen is still: the frame that had to wait is read then. */
    @Test
    public void aHeldFrameIsReadWhenTheScreenStands() {
        settleOnBattle(6000);
        assertEquals(Act.WAIT, look(popup(t, 0.5, 0)));
        t += 200;
        g.settled(t);
        assertNull(g.ignored());
        g.done(Need.SCREEN, null, null);
        t += 200;
        assertFalse(look(popup(0, 0.5, 0)) == Act.HOME);
    }

    /** A moving picture on a popup (a profile's preview) is left out after a few looks; a value next to it is not. */
    @Test
    public void aMovingPreviewIsLearnedAndValuesAreStillRead() {
        settleOnBattle(6000);
        open(null);
        int late = 0;
        for (int i = 0; i < 20; i++) {
            t += 200;
            if (look(popup(t, 1, 0)) == Act.READ) { g.done(Need.SCREEN, null, null); if (i >= 8) late++; }
        }
        assertEquals(0, late);
        t += 200;
        assertEquals(Act.READ, look(popup(t, 1, 7)));
        assertTrue(g.ignored()[5 * 10 + 4]);
        assertFalse(g.ignored()[12 * 10 + 3]);
    }

    /** A switch flipped a few times does not count as a moving picture. */
    @Test
    public void aValueChangedByHandStaysWatched() {
        look(popup(0, 1, 0));
        g.done(Need.SCREEN, null, null);
        t += 600;
        for (int i = 1; i <= 6; i++) {
            t += 200;
            assertEquals("change " + i, Act.READ, look(popup(0, 1, i % 2 * 9)));
            g.done(Need.SCREEN, null, null);
            for (int k = 0; k < 4; k++) {
                t += 200;
                Act a = look(popup(0, 1, i % 2 * 9));
                if (a == Act.READ && g.ignored() == null) g.done(Need.SCREEN, null, null);   // the safety read
                else assertEquals(Act.SKIP, a);
            }
        }
    }

    @Test
    public void aKnownScreenIsReadWholeNowAndThen() {
        look(popup(0, 1, 0));
        g.done(Need.SCREEN, null, null);
        long from = t;
        do t += 200; while (look(popup(0, 1, 0)) == Act.SKIP);
        assertEquals(FrameGate.DEEP_SCREEN_MS, t - from);
        assertNull(g.ignored());
    }

    /** The thermal brake: reads of small changes at least its gap apart. */
    @Test
    public void theBrakeSpacesReadsOfSmallChanges() {
        g.brake(1300);
        look(popup(0, 1, 0));
        g.done(Need.EVERY, null, null);
        List<Long> reads = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            t += 200;
            if (look(popup(0, 1, 0)) == Act.READ) { reads.add(t); g.done(Need.EVERY, null, null); }
        }
        assertEquals(1400, reads.get(1) - reads.get(0));
        g.brake(0);
        long last = reads.get(reads.size() - 1);
        t = last;
        look(popup(0, 1, 0));
        g.done(Need.EVERY, null, null);
        reads.clear();
        for (int i = 0; i < 10; i++) {
            t += 200;
            if (look(popup(0, 1, 0)) == Act.READ) { reads.add(t); g.done(Need.EVERY, null, null); }
        }
        assertEquals("off: the usual pace", 800, reads.get(1) - reads.get(0));
    }

    /** Braking, a popup is read as soon as it stands, and a Pick One's cards before the verdict at the usual pace. */
    @Test
    public void theBrakeDoesNotHoldBackAPickOneBeforeItsVerdict() {
        settleOnBattle(6000);
        g.brake(1300);
        open(CARDS);
        t += 330;
        assertEquals("the confirming frame", Act.READ, look(popup(t, 1, 5), true, false));
        g.done(Need.SCREEN, CARDS, null);
        t += 200;
        assertEquals(Act.WAIT, look(popup(t, 1, 9)));
        t += 500;
        assertEquals("700 ms later, as without the brake", Act.READ, look(popup(t, 1, 9)));
    }

    /** After the verdict a change on the cards waits for the brake's gap. */
    @Test
    public void afterTheVerdictTheBrakeSpacesCardReads() {
        settleOnBattle(6000);
        g.brake(1300);
        openPick();
        g.verdict(true);
        t += 700;
        assertEquals(Act.WAIT, look(animated(t, 5, 1)));
        t += 400;
        assertEquals(Act.WAIT, look(animated(t, 5, 1)));
        t += 200;
        assertEquals(Act.READ, look(animated(t, 5, 1)));
        assertEquals("card changed", g.reason());
    }

    @Test
    public void anUnfinishedReadingKeepsTheOldPaceForAWhile() {
        look(popup(0, 1, 0));
        g.done(Need.EVERY, null, null);
        List<Long> reads = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            t += 200;
            if (look(popup(0, 1, 0)) == Act.READ) { reads.add(t); g.done(Need.EVERY, null, null); }
        }
        assertEquals(800, reads.get(1) - reads.get(0));
        assertTrue("" + reads.size(), reads.size() >= FrameGate.EVERY_MAX && reads.size() <= FrameGate.EVERY_MAX + 1);
    }

    /** After the opponent list a fight may start: a screen like the known one is read all the same. */
    @Test
    public void anExpectedFightIsNotTakenForTheKnownScreen() {
        settleOnBattle(6000);
        open(null);
        t += 1000;
        Act a = look(battle(t, 0), false, true);
        assertEquals(Act.WAIT, a);                   // not HOME
        while ((a = look(battle(t, 0), false, true)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
    }

    /** The advice over the cards: a panel over their upper edge, a star on a button. */
    static int[] advice(int[] px) {
        fill(px, 72, 480, 568, 560, 0x2B2B2E);
        fill(px, 280, 1060, 330, 1110, 0xFFD040);
        return px;
    }

    /** The cells of advice(). */
    static boolean[] adviceCells() {
        int cols = OverlayCover.cells(W), rows = OverlayCover.cells(H);
        int[] argb = new int[cols * rows];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++)
            if (x >= 72 && x < 568 && y >= 480 && y < 560 || x >= 280 && x < 330 && y >= 1060 && y < 1110)
                argb[OverlayCover.cell(x, y, W)] = 0xFF000000;
        return OverlayCover.around(argb, cols, rows);
    }

    @Test
    public void theAppsOwnAdviceIsNotReadAgain() {
        settleOnBattle(6000);
        open(CARDS);
        OverlayCover drawn = new OverlayCover();
        t += 700;
        drawn.drawn(adviceCells(), t);
        for (int i = 0; i < 10; i++) {
            t += 200;
            g.cover(drawn.at(t));
            assertEquals("look " + i, Act.SKIP, look(advice(popup(t, 1, 0))));
        }
        // a value beside it still counts
        t += 200;
        g.cover(drawn.at(t));
        assertEquals(Act.READ, look(advice(popup(t, 1, 5))));
    }

    @Test
    public void theBattleScreenIsKnownWithTheAdviceStillOnIt() {
        settleOnBattle(6000);
        open(CARDS);
        OverlayCover drawn = new OverlayCover();
        drawn.drawn(adviceCells(), t);
        t += 1000;
        g.cover(drawn.at(t));
        assertEquals(Act.HOME, look(advice(battle(t, 0))));
        t += 200;
        drawn.drawn(null, t);                        // gone, but this frame was taken before
        g.cover(drawn.at(t));
        assertEquals(Act.SKIP, look(advice(battle(t, 0))));
        t += 400;
        g.cover(drawn.at(t));
        assertEquals(Act.SKIP, look(battle(t, 0)));
    }

    /** The level label, in a tile with a bar that never stands still. */
    static final int[] LEVEL = {80, 1096, 110, 1112};

    /** The battle with a level label in it. */
    static int[] levelled(long t, int level) {
        int[] p = battle(t, 0);
        fill(p, 64, 1088, 128, 1152, 0x505050);
        fill(p, 66, 1130, 66 + (int) (t / 200 % 50), 1150, 0xFFA000);   // the bar
        fill(p, LEVEL[0], LEVEL[1], LEVEL[2], LEVEL[3], level * 0x303030);
        return p;
    }

    void settleOnLevel() {
        for (long end = t + 8000; t < end; t += 200)
            if (look(levelled(t, 1)) == Act.READ) g.done(Need.IDLE, null, LEVEL);
    }

    @Test
    public void aNewForgeLevelIsReadAtOnce() {
        settleOnLevel();
        long from = t;
        Act a;
        while ((a = look(levelled(t, 3))) != Act.READ) t += 200;
        assertTrue("after " + (t - from) + " ms", t - from <= 200);
        assertNotNull(g.ignored());
        assertFalse(g.ignored()[17 * 10 + 1]);       // the label's tile, though the bar moves in it
        assertTrue(g.ignored()[5 * 10 + 4]);         // not the fight
        g.done(Need.IDLE, null, LEVEL);
        for (int i = 0; i < 20; i++) {
            t += 200;
            assertEquals("look " + i, Act.SKIP, look(levelled(t, 3)));
        }
    }

    @Test
    public void whatFliesOverTheLevelIsNotReadAgainAndAgain() {
        settleOnLevel();
        int reads = 0;
        for (int i = 0; i < 100; i++, t += 200)      // 20 s: another picture on the label every second
            if (look(levelled(t, 1 + i / 5 % 4)) == Act.READ) { g.done(Need.IDLE, null, i % 2 == 0 ? LEVEL : null); reads++; }
        assertTrue("reads " + reads, reads <= 6);
    }

    @Test
    public void theLevelIsWatchedAgainAfterAPopup() {
        settleOnLevel();
        open(CARDS);
        t += 2000;
        assertEquals(Act.HOME, look(levelled(t, 1)));
        t += 3000;
        look(levelled(t, 3));
        t += 200;
        Act a = look(levelled(t, 3));
        assertEquals(Act.READ, a);
        assertFalse(g.ignored()[17 * 10 + 1]);
    }

    /** The log says why a frame was read and, for another screen, how far it was from the battle screen (issue #13). */
    @Test
    public void readsSayWhy() {
        assertEquals(Act.READ, look(battle(t, 0)));
        assertEquals("first", g.reason());
        g.done(Need.IDLE, null, null);
        settleOnBattle(6000);
        assertEquals(Act.WAIT, look(popup(t, 1, 0)));
        t += 80;
        assertEquals(Act.READ, look(popup(t, 1, 0)));
        assertEquals("another screen", g.reason());   // from the battle screen itself: nothing to compare
        g.done(Need.SCREEN, CARDS, null);
        t += 6000;
        assertEquals(Act.READ, look(popup(t, 1, 0)));
        assertEquals("safety", g.reason());
        g.done(Need.SCREEN, CARDS, null);
        // the popup goes and half the screen is not the battle's: compared with it, and how far off is said
        int[] other = battle(t, 0);
        fill(other, 0, 0, W, H / 2, 0x123456);
        t += 200;
        Act a;
        while ((a = look(other)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertEquals("another screen; home off >35%", g.reason());
    }

    /** Issue #15: where a screen like the battle screen was not it, for the log. */
    @Test
    public void saysWhereTheBattleScreenWasOff() {
        settleOnBattle(6000);
        open(CARDS);
        assertNull(g.homeOffTiles());
        assertEquals(10, g.tilesAcross());
        int[] back = battle(t, 0);
        fill(back, 0, 0, 4 * T, T, 0xFFFFFF);        // 4 of about 160 calm tiles
        t += 1000;
        Act a;
        while ((a = look(back)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertEquals("another screen; home off 2-10%", g.reason());
        assertEquals("[0, 1, 2, 3]", java.util.Arrays.toString(g.homeOffTiles()));
    }

    /** The battle with its title ("Overkill Stage 86") in tiles 2..7 of row 1: each stage draws it in its own way. */
    static int[] titled(long t, int stage) {
        int[] p = battle(t, 0);
        fill(p, 2 * T, T, 8 * T, 2 * T, 0x101010 + stage * 0x303030);
        return p;
    }

    void settleOnStage(int stage, long ms) {
        for (long end = t + ms; t < end; t += 200)
            if (look(titled(t, stage)) == Act.READ) g.done(Need.IDLE, null, null);
    }

    /** A Pick One over the battle, chosen, then the battle at another stage: the first look at it that is not WAIT. */
    Act pickOneThenStage(int stage) {
        open(CARDS);
        t += 1000;
        Act a;
        while ((a = look(titled(t, stage))) == Act.WAIT) t += 80;
        return a;
    }

    /**
     * Issue #15 (1.1.6 log): the stage in the battle screen's title changes every few seconds, so after most Pick Ones
     * the battle screen was not known again and was read whole. Tiles that kept it from being known while the read
     * showed it all the same are left out of that match from then on; the new title is still read, in parts.
     */
    @Test
    public void aTitleThatChangedBehindAPickOneDoesNotHideTheBattleScreenAgain() {
        settleOnStage(1, 6000);
        assertEquals(Act.READ, pickOneThenStage(2));
        assertEquals("another screen; home off 2-10%", g.reason());   // 6 of about 160 calm tiles
        g.done(Need.IDLE, null, null);
        settleOnStage(2, 6000);
        assertEquals(Act.HOME, pickOneThenStage(3));
        Act a;
        do {
            t += 200;
            a = look(titled(t, 3));
        } while (a != Act.READ && t < 100_000);
        assertEquals("small change", g.reason());
        assertNotNull(g.ignored());
        assertFalse(g.ignored()[10 + 4]);            // the title
        assertTrue(g.ignored()[5 * 10 + 4]);         // the fight
    }

    /** What was learned of one idle screen does not loosen the match with another one. */
    @Test
    public void anotherIdleScreenForgetsTheLooseTiles() {
        settleOnStage(1, 6000);
        assertEquals(Act.READ, pickOneThenStage(2));
        g.done(Need.IDLE, null, null);
        settleOnStage(2, 6000);
        int[] other = titled(t, 2);
        fill(other, 0, 10 * T, W, H, 0x123456);      // half the screen: another screen no handler knows
        Act a;
        while ((a = look(other)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertEquals("another screen", g.reason());  // from the battle screen itself: nothing to compare
        g.done(Need.IDLE, null, null);
        settleOnStage(2, 6000);
        assertEquals(Act.READ, pickOneThenStage(3));
        assertEquals("another screen; home off 2-10%", g.reason());
    }

    /** The battle at a stage with a bar across rows 16-17 that the battle at stage 1 did not have: 26 of about 160 calm tiles. */
    static int[] barred(long t, int stage) {
        int[] p = titled(t, stage);
        fill(p, 0, 16 * T, W, 18 * T, 0xFFFFFF);
        return p;
    }

    /** A screen further off (10-35%) teaches nothing: one such read could loosen a third of the match. */
    @Test
    public void aScreenFurtherOffTeachesNothing() {
        settleOnStage(1, 6000);
        open(CARDS);
        t += 1000;
        Act a;
        while ((a = look(barred(t, 2))) == Act.WAIT) t += 80;
        assertEquals("another screen; home off 10-35%", g.reason());
        g.done(Need.IDLE, null, null);
        for (long end = t + 6000; t < end; t += 200)
            if (look(barred(t, 2)) == Act.READ) g.done(Need.IDLE, null, null);
        open(CARDS);
        t += 1000;
        while ((a = look(barred(t, 3))) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertEquals("another screen; home off 2-10%", g.reason());
    }

    // ---- auto-pick (issue #26): the battle screen is not read ----

    /** The battle with its level label and its title at a stage (titled). */
    static int[] levelledAt(long t, int level, int stage) {
        int[] p = levelled(t, level);
        fill(p, 2 * T, T, 8 * T, 2 * T, 0x101010 + stage * 0x303030);
        return p;
    }

    void settleOnLevelAt(int stage) {
        for (long end = t + 8000; t < end; t += 200)
            if (look(levelledAt(t, 1, stage)) == Act.READ) g.done(Need.IDLE, null, LEVEL);
        g.autoPick(true);
    }

    /** A new forge level, a counter, the safety read: none is read; the battle screen is read once a minute. */
    @Test
    public void autoPickLeavesTheBattleScreenUnread() {
        settleOnLevelAt(1);
        long from = t;
        Act a;
        while ((a = look(levelledAt(t, 3, 1))) != Act.READ && g.autoPickSkipped() == null && t - from < 5000) t += 200;
        assertEquals(Act.SKIP, a);
        assertOff("level", 0, 0, g.autoPickSkipped());
        assertEquals("level", g.autoPickWhy());
        assertEquals(0.0, g.autoPickOff(), 0);
        int reads = 0;
        for (long end = t + 70_000; t < end; t += 500) {
            a = look(levelledAt(t, 3 + (int) (t / 7000 % 2), 1));
            if (a == Act.READ) {
                reads++;
                assertEquals(FrameGate.AUTO_CHECK, g.reason());
                assertNull(g.ignored());
                g.done(Need.IDLE, null, LEVEL);
            }
        }
        assertEquals(1, reads);
        g.autoPick(false);
        t += 200;
        from = t;
        // off: as before, the new level is read (by a safety read, when one is due first)
        while ((a = look(levelledAt(t, 5, 1))) != Act.READ) {
            assertNull(g.autoPickSkipped());
            assertTrue(t - from < 6000);
            t += 200;
        }
        assertTrue(g.reason(), g.reason().equals("level") || g.reason().equals("safety"));
    }

    /** After a Pick One the battle screen at another stage (2-10% off) is back without a read; a popup is still read. */
    @Test
    public void autoPickTakesTheBattleScreenBackUnread() {
        settleOnLevelAt(1);
        open(CARDS);
        assertReadOff("another screen", 90, 100, g.reason());
        t += 1000;
        Act a;
        while ((a = look(levelledAt(t, 1, 2))) == Act.WAIT) t += 80;
        assertEquals(Act.HOME, a);
        assertOff("another screen", 2.1, 10, g.autoPickSkipped());
        for (int i = 0; i < 30; i++) {
            t += 200;
            a = look(levelledAt(t, 1, 2));
            assertTrue("look " + i + ": " + a, a == Act.SKIP || a == Act.WAIT);
        }
        t += 200;
        assertEquals(Act.WAIT, look(popup(t, 1, 0)));
        t += 80;
        assertEquals(Act.READ, look(popup(t, 1, 0)));
        assertNull(g.autoPickSkipped());
    }

    /** Small changes that add up to more than AUTO_SHARE of the battle screen are read, whole. */
    @Test
    public void autoPickReadsChangesThatAddUp() {
        settleOnLevelAt(1);
        int[] one = levelledAt(t, 1, 1);
        fill(one, 0, 12 * T, W, 13 * T, 0xFFFFFF);  // 10 of about 157 calm tiles
        long from = t;
        Act a;
        while ((a = look(one)) != Act.READ && g.autoPickSkipped() == null && t - from < 10_000) t += 200;
        assertEquals(Act.SKIP, a);
        assertOff("small change", 2.1, 10, g.autoPickSkipped());
        int[] two = one.clone();
        fill(two, 0, 13 * T, W, 14 * T, 0xFFFFFF);  // 10 more
        t += 200;
        from = t;
        while ((a = look(two)) != Act.READ && t - from < 10_000) {
            assertNull(g.autoPickSkipped());
            t += 200;
        }
        assertReadOff("small change", 10.1, 35, g.reason());
        assertNull(g.ignored());
        assertEquals(1, g.autoPickTaken());
        assertTrue(g.autoPickTakenAt() > 0);
        g.done(Need.IDLE, null, LEVEL);
    }

    /** A screen without a forge level is no battle screen: auto-pick changes nothing there. */
    @Test
    public void autoPickLeavesOtherIdleScreensAsTheyWere() {
        settleOnBattle(6000);
        g.autoPick(true);
        open(null);
        t += 2000;
        assertEquals(Act.HOME, look(battle(t, 1)));
        assertNull(g.autoPickSkipped());
        t += 700;
        Act a;
        while ((a = look(battle(t, 1))) != Act.READ) t += 200;
        assertNotNull(g.ignored());
        assertEquals(-1, g.autoPickTakenAt());
    }

    /** An expected fight is not taken for the battle screen either. */
    @Test
    public void autoPickReadsAnExpectedFight() {
        settleOnLevelAt(1);
        open(CARDS);
        t += 1000;
        Act a;
        while ((a = look(levelledAt(t, 1, 2), false, true)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertEquals("another screen", g.reason().substring(0, 14));
    }

    /** "why; off 3.8% (6 of 157 calm tiles)" with the % between lo and hi and the same as the tiles give. */
    static void assertOff(String why, double lo, double hi, String text) {
        assertNotNull(why + ": not taken for the battle screen", text);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(why)
                + "; off (\\d+\\.\\d)% \\((\\d+) of (\\d+) calm tiles\\)").matcher(text);
        assertTrue(text, m.matches());
        checkOff(text, m, lo, hi);
    }

    /** A read's reason "why[; ...]; auto-pick: battle screen off 25.5% (40 of 157 calm tiles)", the % between lo and hi. */
    static double assertReadOff(String why, double lo, double hi, String reason) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(why)
                + "(; [^;]*)?; auto-pick: battle screen off (\\d+\\.\\d)% \\((\\d+) of (\\d+) calm tiles\\)").matcher(reason);
        assertTrue(reason, m.matches());
        return checkOff(reason, m, lo, hi);
    }

    private static double checkOff(String text, java.util.regex.Matcher m, double lo, double hi) {
        int g = m.groupCount();
        double pct = Double.parseDouble(m.group(g - 2));
        int off = Integer.parseInt(m.group(g - 1)), calm = Integer.parseInt(m.group(g));
        assertEquals(text, 100.0 * off / calm, pct, 0.05);
        assertTrue(text, pct >= lo && pct <= hi);
        return pct;
    }

    /** The battle with a box of opaque tiles over it (cols x0..x1-1, rows y0..y1-1). */
    static int[] boxed(long t, int x0, int y0, int x1, int y1) {
        int[] p = levelledAt(t, 1, 1);
        fill(p, x0 * T, y0 * T, x1 * T, y1 * T, 0x202060);
        return p;
    }

    /**
     * A popup that comes in one step and stands, over 13 to 32% of the battle screen's calm tiles (the item popups of
     * the issue's journals: 10-35% off): read at once, auto-pick on or off, with how far it was in the reason.
     */
    @Test
    public void autoPickReadsAStandingSmallPopup() {
        int[][] boxes = {{0, 11, 10, 13}, {0, 11, 10, 14}, {0, 11, 10, 15}, {0, 11, 10, 16}, {1, 10, 9, 15}, {3, 11, 7, 15}};
        for (boolean auto : new boolean[]{true, false})
            for (int[] b : boxes) {
                FrameGateTest u = new FrameGateTest();
                u.settleOnLevelAt(1);
                u.g.autoPick(auto);
                String box = "auto-pick " + auto + ", box " + java.util.Arrays.toString(b);
                long from = u.t;
                Act a;
                while ((a = u.look(boxed(u.t, b[0], b[1], b[2], b[3]))) != Act.READ) {
                    assertNull(box, u.g.autoPickSkipped());
                    assertTrue(box + " unread", u.t - from < 1000);
                    u.t += 200;
                }
                String why = u.g.reason();
                assertTrue(box + ": " + why, why.startsWith("small popup") || why.startsWith("another screen"));
                if (auto) assertReadOff(why.startsWith("small popup") ? "small popup" : "another screen", 10.1, 100, why);
                else assertFalse(why, why.contains("auto-pick"));
            }
    }

    /** A held frame (no frame after a WAIT) close to the battle screen is not read with auto-pick on; off: as before. */
    @Test
    public void autoPickTakesAHeldFrameForTheBattleScreen() {
        for (boolean auto : new boolean[]{true, false}) {
            FrameGateTest u = new FrameGateTest();
            u.settleOnLevelAt(1);
            u.g.autoPick(auto);
            int[] one = boxed(u.t, 0, 12, 10, 13);
            fill(one, 0, 13 * T, 4 * T, 14 * T, 0x202060);   // 14 of about 157 calm tiles: a small popup's first step
            assertEquals(Act.WAIT, u.look(one));
            u.t += 300;
            u.g.settled(u.t);
            if (auto) {
                assertOff("small popup, held", 2.1, 10, u.g.autoPickSkipped());
                for (int i = 0; i < 10; i++) {
                    u.t += 200;
                    assertEquals(Act.SKIP, u.look(one));
                }
            } else {
                assertNull(u.g.autoPickSkipped());
                assertEquals("small popup, held", u.g.reason());
            }
        }
    }

    /** Auto-pick: after a popup the battle screen read once with its forge level is the battle screen; off: twice. */
    @Test
    public void autoPickTakesTheBattleScreenAfterOneRead() {
        for (boolean auto : new boolean[]{true, false}) {
            FrameGateTest u = new FrameGateTest();
            u.settleOnLevelAt(1);
            u.g.autoPick(auto);
            u.open(CARDS);
            u.t += 1000;
            int[] back = boxed(u.t, 0, 12, 10, 14);   // more than AUTO_SHARE off the battle screen read before
            Act a;
            while ((a = u.look(back)) == Act.WAIT) u.t += 80;
            assertEquals(Act.READ, a);
            assertTrue(u.g.reason(), u.g.reason().startsWith("another screen"));
            assertEquals(auto, u.g.done(Need.IDLE, null, LEVEL));
            int reads = 0;
            for (int i = 0; i < 20; i++) {
                u.t += 200;
                if (u.look(back) == Act.READ) {
                    reads++;
                    assertEquals("new idle screen", u.g.reason());
                    assertTrue(u.g.done(Need.IDLE, null, LEVEL));
                }
            }
            assertEquals(auto ? 0 : 1, reads);
        }
    }

    /** A screen with no forge level found, close to the battle screen read before: back to it through "new idle screen". */
    @Test
    public void autoPickTakesANewIdleScreenForTheBattleScreen() {
        settleOnLevelAt(1);
        open(CARDS);
        t += 1000;
        int[] back = boxed(t, 0, 12, 10, 14);
        Act a;
        while ((a = look(back)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertFalse(g.done(Need.IDLE, null, null));   // the label hidden
        long from = t;
        while ((a = look(levelledAt(t, 1, 2))) != Act.HOME) {
            assertTrue(a.toString(), a == Act.SKIP || a == Act.WAIT);
            assertTrue(t - from < 3000);
            t += 200;
        }
        assertOff("new idle screen", 2.1, 10, g.autoPickSkipped());
    }

    /**
     * Tiles that moved a while ago and stand now (the fight's edge after a wave) change most of the calm ones at once:
     * still close to the battle screen, whose calm tiles leave them out, and not read with auto-pick on.
     */
    @Test
    public void autoPickTakesAMassChangeOfWarmTilesForTheBattleScreen() {
        java.util.function.LongFunction<int[]> moving = at -> {
            int[] p = levelledAt(at, 1, 1);
            Random r = new Random(at);
            int row = 11 + (int) (at / 200 % 6);   // one row of six at each look
            for (int x = 0; x < W; x += 16) fill(p, x, row * T, x + 16, row * T + T, r.nextInt(0xFFFFFF));
            return p;
        };
        for (long end = t + 8000; t < end; t += 200)
            if (look(moving.apply(t)) == Act.READ) g.done(Need.IDLE, null, LEVEL);
        g.autoPick(true);
        int[] stands = levelledAt(t, 1, 1);
        fill(stands, 0, 11 * T, W, 17 * T, 0x123456);   // 60 tiles, about 38% of the tiles calm for a change
        long from = t;
        Act a;
        while ((a = look(stands)) != Act.READ && g.autoPickSkipped() == null) {
            assertTrue(t - from < 40_000);
            t += 200;
        }
        assertEquals(Act.SKIP, a);
        assertOff("another screen", 0, 2, g.autoPickSkipped());
    }

    /**
     * A popup close to the battle screen (2-10% off) is taken for it until the auto-pick check finds it: from then on the
     * gate is on that screen, and a change on it is read, not taken for the battle screen again.
     */
    @Test
    public void autoPickCheckThatFindsAScreenLeavesTheBattleScreen() {
        settleOnLevelAt(1);
        while (look(levelledAt(t, 1, 1)) != Act.READ) t += 500;
        assertEquals(FrameGate.AUTO_CHECK, g.reason());
        g.done(Need.IDLE, null, LEVEL);
        t += 500;
        int[] box = boxed(t, 0, 12, 8, 13);   // 8 tiles, about 5% off
        int taken = 0;
        while (look(box) != Act.READ) {
            if (g.autoPickSkipped() != null) taken++;
            t += 500;
        }
        assertEquals(FrameGate.AUTO_CHECK, g.reason());
        assertEquals(1, taken);
        assertFalse(g.done(Need.SCREEN, null, null));
        int[] changed = box.clone();
        fill(changed, 2 * T, 12 * T, 3 * T, 13 * T, 0xE0E0E0);   // a value on it changes
        long from = t;
        Act a;
        while ((a = look(changed)) != Act.READ) {
            assertNull(g.autoPickSkipped());
            assertTrue(a.toString(), a == Act.SKIP || a == Act.WAIT);
            assertTrue(t - from < 2000);
            t += 200;
        }
        assertEquals("small change", g.reason());
    }

    /** Auto-pick switched off after a change was taken for the battle screen: the change is read as before. */
    @Test
    public void autoPickOffReadsWhatItLeftUnread() {
        settleOnLevelAt(1);
        while (look(levelledAt(t, 1, 1)) != Act.READ) t += 500;
        assertEquals(FrameGate.AUTO_CHECK, g.reason());
        g.done(Need.IDLE, null, LEVEL);
        t += 200;
        long from = t;
        while (look(levelledAt(t, 3, 1)) != Act.SKIP || g.autoPickSkipped() == null) {
            assertTrue(t - from < 6000);
            t += 200;
        }
        g.autoPick(false);
        from = t;
        Act a;
        while ((a = look(levelledAt(t, 3, 1))) != Act.READ) {
            assertTrue(t - from < 6000);
            t += 200;
        }
        assertTrue(g.reason(), g.reason().equals("level") || g.reason().equals("small change"));
    }

    // ---- issue #32: the battle screen by its signature, waiting for a moving screen, the app's tap ----

    /** The battle with its label, rows 2-9 the room (80 of the 200 tiles) in its own colour, the fight over it. */
    static int[] roomed(long t, int room) {
        int[] p = levelledAt(t, 1, 1);
        fill(p, 0, 2 * T, W, 10 * T, 0x182838 + room * 0x283818);
        fight(p, t, 1);
        return p;
    }

    /** A Pick One over the battle, chosen, then this frame: the first look at it that is not WAIT. */
    Act pickAndBack(int[] back) {
        open(CARDS);
        t += 1000;
        Act a;
        while ((a = look(back)) == Act.WAIT) t += 80;
        return a;
    }

    /**
     * Auto-pick on, the battle screen read in two more rooms: the room tiles, off on both reads (SIGN_LEAVE), are out
     * of its signature. The battle is in room 2 then.
     */
    void learnTwoRooms() {
        settleOnLevelAt(1);
        for (int room = 1; room <= 2; room++) {
            assertEquals(Act.READ, pickAndBack(roomed(t, room)));
            assertTrue(g.reason(), g.reason().startsWith("another screen"));
            assertTrue(g.done(Need.IDLE, null, LEVEL));
            assertTrue(g.signatureTiles() > 0);
            inRoom(room, 6000);
        }
    }

    /** The battle in a room for a while: its fight is learned as restless again. */
    void inRoom(int room, long ms) {
        for (long end = t + ms; t < end; t += 200)
            if (look(roomed(t, room)) == Act.READ) g.done(Need.IDLE, null, LEVEL);
    }

    /**
     * Issue #32 (1.1.14 log): after a Pick One the battle screen came back in another room, 10.7-62.0% off the kept one,
     * and was read whole 180 times in 20 minutes. With the room tiles out of the signature it is taken unread.
     */
    @Test
    public void autoPickKnowsTheBattleScreenInAnotherRoom() {
        learnTwoRooms();
        int sign = g.signatureTiles();
        assertTrue("signature tiles " + sign, sign >= FrameGate.SIGN_MIN * 200 && sign <= 160);
        assertEquals(Act.HOME, pickAndBack(roomed(t, 3)));
        String skipped = g.autoPickSkipped();
        assertNotNull(skipped);
        assertTrue(skipped, skipped.startsWith("another screen (signature); off ") && skipped.endsWith(" signature tiles)"));
        assertTrue(g.autoPickOff() <= 100 * FrameGate.AUTO_SHARE);
        // the fight goes on in that room: nothing is read until the auto-pick check
        for (int i = 0; i < 50; i++) {
            t += 200;
            Act a = look(roomed(t, 3));
            assertTrue("look " + i + ": " + a + " " + g.reason(), a == Act.SKIP || a == Act.WAIT);
        }
        // a popup dims the signature tiles: read (once it stands, or AUTO_WAIT_MS later: the fight moves behind it)
        t += 200;
        Act a;
        long from = t;
        while ((a = look(popup(t, 1, 0))) == Act.WAIT) {
            assertNull(g.autoPickSkipped());
            t += 80;
        }
        assertEquals(Act.READ, a);
        assertTrue(t - from <= FrameGate.AUTO_WAIT_MS + 80);
        assertNull(g.autoPickSkipped());
    }

    /** Auto-pick off: the battle screen in another room is read as before. */
    @Test
    public void autoPickOffReadsTheBattleScreenInAnotherRoom() {
        learnTwoRooms();
        g.autoPick(false);
        assertEquals(Act.READ, pickAndBack(roomed(t, 3)));
        assertFalse(g.reason(), g.reason().contains("signature"));
    }

    /**
     * A dimmed popup that still shows the level label is read as the battle screen: it teaches the signature nothing
     * (most of it is off); three such reads in a row start the signature again.
     */
    @Test
    public void aDimmedFrameWithTheLevelTeachesTheSignatureNothing() {
        learnTwoRooms();
        int sign = g.signatureTiles();
        for (int i = 1; i <= FrameGate.SIGN_RESTART; i++) {
            inRoom(1, 2000);
            Act a;
            // dimmed each time in another way: the one before (kept as the battle screen) is not taken for this one
            while ((a = look(dimmed(roomed(t, 1), 0.1 + 0.25 * i))) == Act.WAIT) t += 80;   // up to AUTO_WAIT_MS
            assertEquals(Act.READ, a);
            g.done(Need.IDLE, null, LEVEL);
            if (i < FrameGate.SIGN_RESTART) assertEquals(sign, g.signatureTiles());
        }
        assertEquals("started again from the last one", 0, g.signatureTiles());
        // so the battle screen in another room is read again
        inRoom(1, 6000);
        assertEquals(Act.READ, pickAndBack(roomed(t, 4)));
    }

    /** The frame with every channel times f. */
    static int[] dimmed(int[] p, double f) {
        int[] o = new int[p.length];
        for (int i = 0; i < p.length; i++) {
            int c = p[i];
            o[i] = (int) ((c >> 16 & 255) * f) << 16 | (int) ((c >> 8 & 255) * f) << 8 | (int) ((c & 255) * f);
        }
        return o;
    }

    /** Idle reads without the level label teach no signature; another screen size forgets it. */
    @Test
    public void onlyTheBattleScreenWithItsLevelMakesASignature() {
        settleOnBattle(6000);
        assertEquals(0, g.signatureTiles());
        FrameGateTest u = new FrameGateTest();
        u.learnTwoRooms();
        u.g.size(W, H + 64);
        assertEquals(0, u.g.signatureTiles());
    }

    /** A popup whose frames keep changing, auto-pick on: it waits up to AUTO_WAIT_MS for a standing frame. */
    @Test
    public void autoPickWaitsLongerForAMovingScreen() {
        for (boolean pickOne : new boolean[]{false, true}) {
            FrameGateTest u = new FrameGateTest();
            u.settleOnLevelAt(1);
            u.g.pickOnes(() -> pickOne);
            long from = u.t;
            Act a;
            int i = 0, held = 0;
            while ((a = u.look(popup(u.t, i++ % 2 == 0 ? 0.6 : 1, 0))) == Act.WAIT) {
                if ("a moving screen".equals(u.g.heldBack())) held++;
                u.t += 80;
            }
            assertEquals(Act.READ, a);
            long waited = u.t - from;
            if (pickOne) {
                assertTrue("waited " + waited, waited <= FrameGate.MAX_WAIT_MS + 80);
                assertEquals(0, held);
            } else {
                assertTrue("waited " + waited, waited > FrameGate.MAX_WAIT_MS + 80 && waited <= FrameGate.AUTO_WAIT_MS + 80);
                assertTrue(held > 0);
            }
        }
    }

    /**
     * Issue #32: after the app's own tap the pressed button and the closing cards changed the Pick One, and 1.1.14 read
     * them 185 ms later. Not now, for TAP_QUIET_MS; a screen that comes and stands (the rarity confirmation) is read.
     */
    @Test
    public void afterTheAppsTapThePickOneIsNotRead() {
        settleOnLevelAt(1);
        openPick();
        g.verdict(true);
        g.tapped(t);
        long tap = t;
        t += 200;
        assertEquals(Act.SKIP, look(animated(t, 5, 0)));
        assertEquals("after the app's tap", g.heldBack());
        assertEquals(Repeat.NONE, g.repeat(t));
        // a dialog over it: read once it stands
        int[] dialog = animated(t, 5, 0);
        fill(dialog, 0, 0, W, 12 * T, 0x303050);
        t += 80;
        Act a;
        while ((a = look(dialog)) != Act.READ) {
            assertTrue(a.toString(), a == Act.WAIT);
            t += 80;
        }
        assertTrue(t - tap < FrameGate.TAP_QUIET_MS);
        g.done(Need.SCREEN, null, null);
        // the dialog's own change while the quiet time lasts: not read; after it, read
        t += 80;
        int[] pressed = dialog.clone();
        fill(pressed, 2 * T, 14 * T, 4 * T, 15 * T, 0xFFFFFF);
        assertEquals(Act.SKIP, look(pressed));
        t = tap + FrameGate.TAP_QUIET_MS;
        while ((a = look(pressed)) != Act.READ) {
            assertEquals(Act.WAIT, a);              // the usual pace after the dialog's read
            assertTrue(t - tap < FrameGate.TAP_QUIET_MS + FrameGate.GAP_MS);
            t += 80;
        }
        // auto-pick off: no quiet time
        FrameGateTest u = new FrameGateTest();
        u.settleOnLevelAt(1);
        u.g.autoPick(false);
        u.openPick();
        u.g.verdict(true);
        u.g.tapped(u.t);
        u.t += 700;
        assertEquals(Act.READ, u.look(animated(u.t, 5, 0)));
    }

    @Test
    public void afterAResetTheNextFrameIsReadWhole() {
        settleOnBattle(6000);
        g.reset();
        assertEquals(Act.READ, look(battle(t, 0)));
        assertNull(g.ignored());
        assertFalse(g.done(Need.IDLE, null, null));
        assertFalse(g.done(Need.IDLE, null, null));        // reported once
        assertTrue(g.toString(), g.toString().startsWith("IDLE"));
    }
}
