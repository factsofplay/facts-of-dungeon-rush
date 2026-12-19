package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.FrameGateTest.H;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.T;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.W;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.battle;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fight;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fill;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;
import com.factsofplay.dungeonrush.engine.FrameGate.Repeat;

import java.util.Arrays;

import org.junit.Test;

/**
 * Issue #23 (1.1.8 log, an opponent's profile and its 8 item popups opened one after the other): the profile is no
 * idle screen, so it was never the screen to come back to, and every popup that closed had it read whole again (34
 * of 38 whole reads in 72 s were "another screen"). The last screen the handlers let stand again (the profile
 * without a popup) is kept besides the idle one: when it is back, its lines are taken again and nothing is read.
 */
public class ScreenSeenBeforeTest {
    final FrameGate g = new FrameGate();
    long t = 1000;

    Act look(int[] px) {
        g.size(W, H);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        return g.look(t, false, false);
    }

    /**
     * An opponent's profile: a panel over the dimmed battle, the name in row 2, a preview that never stands still
     * (tiles 2..7 x 3..9) and 8 items, 2 x 2 tiles each, in rows 11..14.
     */
    static int[] profile(long t, int who) {
        int[] p = battle(t, 0);
        for (int i = 0; i < p.length; i++) p[i] = p[i] >> 1 & 0x7F7F7F;
        fill(p, 0, T, W, 19 * T, 0x203040);
        fill(p, 2 * T + 8, 2 * T + 16, 2 * T + 8 + 40 * who, 2 * T + 40, 0xE0E0E0);
        fight(p, t, 1);
        for (int i = 0; i < 8; i++) {
            int x = (1 + i % 4 * 2) * T, y = (11 + i / 4 * 2) * T;
            fill(p, x + 4, y + 4, x + 2 * T - 4, y + 2 * T - 4, 0x101010 * (1 + (who * 3 + i) % 15));
        }
        return p;
    }

    /** One of the items tapped: the profile dimmed, a panel with the item's name and values. */
    static int[] item(long t, int who, int item) {
        int[] p = profile(t, who);
        for (int i = 0; i < p.length; i++) p[i] = p[i] >> 1 & 0x7F7F7F;
        fill(p, T + 16, 6 * T, 9 * T - 16, 15 * T, 0x506070);
        fill(p, 2 * T, 7 * T, 2 * T + 20 + 30 * item, 7 * T + 24, 0xF0F0F0);
        return p;
    }

    /** The battle until it is the idle screen to come back to. */
    void settleOnBattle() {
        for (long end = t + 6000; t < end; t += 200)
            if (look(battle(t, 0)) == Act.READ) g.done(Need.IDLE, null, null);
    }

    /** Looks until the frame is read whole (the screen first has to stand, or MAX_WAIT_MS pass); its reason. */
    String readWhole(int[] px) {
        Act a;
        while ((a = look(px)) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
        assertNull(g.ignored());
        return g.reason();
    }

    /** Some time on the profile: the preview is learned as moving; reads in parts on the way, not the whole frame. */
    void stayOnProfile(int who, long ms) {
        for (long end = t + ms; t < end; ) {
            t += 200;
            if (look(profile(t, who)) == Act.READ) g.done(Need.SCREEN, null, null, true);
        }
    }

    /** The profile is read, then an item popup over it. */
    void openProfileThenItem(int who, int item) {
        readWhole(profile(t, who));
        assertFalse(g.done(Need.SCREEN, null, null, true));
        assertTrue(g.seenKept());
        stayOnProfile(who, 2000);
        t += 200;
        String why = readWhole(item(t, who, item));
        assertTrue(why, why.startsWith("another screen"));
        g.done(Need.SCREEN, null, null, false);
        assertFalse(g.seenKept());
        t += 1500;
    }

    @Test
    public void theProfileIsNotReadAgainWhenAPopupCloses() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        assertEquals(Act.BACK, look(profile(t, 1)));
        assertEquals(Repeat.AGAIN, g.repeat(t));     // the handlers get its lines, as from a second equal frame
        // the preview moved there before: it stays left out, nothing else is read
        for (int i = 0; i < 10; i++) {
            t += 200;
            assertEquals("look " + i, Act.SKIP, look(profile(t, 1)));
        }
    }

    /** Every item popup is read when it opens, also one opened before: only the bare profile is kept. */
    @Test
    public void everyItemPopupIsStillRead() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        for (int item = 1; item <= 8; item++) {
            assertEquals(Act.BACK, look(profile(t, 1)));
            t += 1500;
            String why = readWhole(item(t, 1, item % 8 == 0 ? 0 : item));
            assertTrue(why, why.startsWith("another screen"));
            g.done(Need.SCREEN, null, null, false);
            t += 1500;
        }
    }

    /** Another opponent's profile is not taken for the one seen before. */
    @Test
    public void anotherProfileIsRead() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        String why = readWhole(profile(t, 2));
        assertTrue(why, why.startsWith("another screen"));
        assertTrue(why, why.contains("screen seen before off"));
    }

    /** A value on the profile that changed meanwhile is read at once, in parts. */
    @Test
    public void whatChangedOnTheProfileIsReadInParts() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        int[] p = profile(t, 1);
        fill(p, 8 * T + 8, 17 * T + 8, 8 * T + 40, 17 * T + 40, 0xFFFFFF);   // one tile of 200
        assertEquals(Act.BACK, look(p));
        Act a;
        do {
            t += 200;
            p = profile(t, 1);
            fill(p, 8 * T + 8, 17 * T + 8, 8 * T + 40, 17 * T + 40, 0xFFFFFF);
        } while ((a = look(p)) == Act.SKIP || a == Act.WAIT);
        assertEquals(Act.READ, a);
        assertEquals("small change", g.reason());
        assertFalse(g.ignored()[17 * 10 + 8]);
        assertTrue(g.ignored()[5 * 10 + 4]);         // the preview
    }

    /** The safety read counts only the time spent on the profile, not the time its popups were open. */
    @Test
    public void theSafetyReadCountsTheTimeOnTheProfile() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        t += 4000;                                   // the popup stayed open a long time
        assertEquals(Act.BACK, look(profile(t, 1)));
        long back = t;
        Act a;
        do {
            t += 200;
        } while ((a = look(profile(t, 1))) == Act.SKIP);
        assertEquals(Act.READ, a);
        assertEquals("safety", g.reason());
        // about 2.2 s were spent on it before the popup: the rest of DEEP_SCREEN_MS
        assertTrue("" + (t - back), t - back >= FrameGate.DEEP_SCREEN_MS - 2600 && t - back <= FrameGate.DEEP_SCREEN_MS - 2000);
    }

    /** An idle screen is the one to come back to as before; the profile is not kept as one. */
    @Test
    public void theBattleScreenIsStillKnown() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        assertEquals(Act.BACK, look(profile(t, 1)));
        t += 1000;
        assertEquals(Act.HOME, look(battle(t, 0)));
    }

    /** What the handlers do not let stand again (a popup, a screen still unread) is not kept. */
    @Test
    public void onlyAScreenTheHandlersLetStandIsKept() {
        settleOnBattle();
        readWhole(profile(t, 1));
        g.done(Need.EVERY, null, null, true);
        assertFalse(g.seenKept());
        for (long end = t + 2000; t < end; ) {      // a name still missing: read at the old pace
            t += 200;
            if (look(profile(t, 1)) == Act.READ) {
                g.done(Need.EVERY, null, null, true);
                assertFalse(g.seenKept());
            }
        }
        t += 200;
        readWhole(item(t, 1, 0));
        g.done(Need.SCREEN, null, null, false);
        t += 1500;
        assertNotEquals(Act.BACK, look(profile(t, 1)));
    }

    /** The profile with another name and power on it, the items as they are (two players in the same gear). */
    static int[] renamed(long t) {
        int[] p = profile(t, 1);
        fill(p, 3 * T + 8, 2 * T + 16, 3 * T + 40, 2 * T + 40, 0xE0E0E0);      // a longer name
        fill(p, 8 * T + 8, 3 * T + 16, 8 * T + 48, 3 * T + 40, 0xC0A000);      // another power
        return p;
    }

    /** The opponent list: rows over the dimmed battle. */
    static int[] list(long t) {
        int[] p = battle(t, 0);
        for (int i = 0; i < p.length; i++) p[i] = p[i] >> 1 & 0x7F7F7F;
        fill(p, 0, 4 * T, W, 16 * T, 0x402010);
        for (int r = 0; r < 5; r++) fill(p, T, (5 + 2 * r) * T, 8 * T, (5 + 2 * r) * T + 40, 0xA0A0A0);
        return p;
    }

    /**
     * Another opponent in the same gear, opened from the list: only the name and power tiles differ (under 2% of the
     * calm tiles), so the profile seen before would match and hand the previous opponent's lines to the panel.
     */
    @Test
    public void anotherOpponentInTheSameGearIsReadAfterTheList() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        assertEquals(Act.BACK, look(profile(t, 1)));
        t += 1000;
        readWhole(list(t));
        g.done(Need.EVERY, null, null, false);   // the list before its rows are read
        t += 1500;
        Act a;
        while ((a = look(renamed(t))) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
    }

    /** The same with the list's rows read (a screen a handler knows): the caller forgets the profile. */
    @Test
    public void aReadListForgetsTheProfile() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        assertEquals(Act.BACK, look(profile(t, 1)));
        t += 1000;
        readWhole(list(t));
        g.done(Need.SCREEN, null, null, false);
        g.forgetSeen();
        t += 1500;
        Act a;
        while ((a = look(renamed(t))) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
    }

    /** The battle screen in between forgets it too. */
    @Test
    public void theBattleScreenForgetsTheProfile() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        assertEquals(Act.BACK, look(profile(t, 1)));
        t += 1000;
        assertEquals(Act.HOME, look(battle(t, 0)));
        t += 1000;
        Act a;
        while ((a = look(renamed(t))) == Act.WAIT) t += 80;
        assertEquals(Act.READ, a);
    }

    /** After a reset nothing is kept. */
    @Test
    public void aResetForgetsTheProfile() {
        settleOnBattle();
        openProfileThenItem(1, 0);
        g.reset();
        assertEquals(Act.READ, look(profile(t, 1)));
        assertEquals("first", g.reason());
    }

    /** Tracker: the idle screen and the screen seen before are kept side by side, each with its own picture. */
    @Test
    public void theTrackerKeepsBothScreens() throws Exception {
        int[][] home = {{50, 100, 250, 140, TrackerTest.RED}};
        int[][] prof = {{50, 100, 250, 140, TrackerTest.RED}, {300, 600, 500, 640, TrackerTest.GREEN}};
        int[][] popup = {{0, 0, TrackerTest.W, TrackerTest.H, 0xff000080}, {100, 500, 300, 540, TrackerTest.GREEN}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker tr = new Tracker();
        tr.read(TrackerTest.frame(home), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        tr.keep(Tracker.HOME);
        tr.read(TrackerTest.frame(prof), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        tr.keep(Tracker.SEEN);
        tr.read(TrackerTest.frame(popup), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);

        tr.back(Tracker.SEEN);
        int before = runs[0];
        PaddleOcr.Result r = tr.read(TrackerTest.frame(prof), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        assertEquals("same", r.mode);
        assertEquals(before, runs[0]);
        assertEquals(Arrays.asList("a", "b"), OpponentListOpeningTest.words(r));

        tr.back(Tracker.HOME);
        r = tr.read(TrackerTest.frame(home), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        assertEquals("same", r.mode);
        assertEquals(Arrays.asList("a"), OpponentListOpeningTest.words(r));
    }
}
