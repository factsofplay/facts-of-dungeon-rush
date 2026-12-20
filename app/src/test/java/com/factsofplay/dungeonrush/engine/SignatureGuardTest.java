package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.FrameGateTest.LEVEL;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.T;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.W;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fight;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fill;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.levelledAt;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.roomed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;

import org.junit.Test;

/**
 * Issue #32, review of 1.1.15: the battle screen's signature must not take a popup for the battle screen (a Pick One
 * over the room alone, a shrunk signature, a popup the auto-pick check found), nor wear down for one dimmed read.
 */
public class SignatureGuardTest {
    /** Two cards over the room's tiles alone (columns 0-1 and 8-9 of rows 4-8, beside the fight): no signature tile changes. */
    static final int[][] ROOM_CARDS = {{0, 4 * T, 2 * T, 9 * T}, {8 * T, 4 * T, 10 * T, 9 * T}};

    static int[] roomCards(long t, int room, int value) {
        int[] p = roomed(t, room);
        for (int[] r : ROOM_CARDS) fill(p, r[0], r[1], r[2], r[3], 0x304080);
        fill(p, 20, 6 * T, 40, 6 * T + 20, 0x100000 * value);   // a digit on the left card
        return p;
    }

    /**
     * Auto-pick on, the battle screen in rooms 1 and 2 after a Pick One each: the room tiles are out of the signature
     * (whether a room's return was read or already taken by the signature), the battle is in room 2.
     */
    static FrameGateTest learnRooms() {
        FrameGateTest u = new FrameGateTest();
        u.settleOnLevelAt(1);
        for (int room = 1; room <= 2; room++) {
            if (u.pickAndBack(roomed(u.t, room)) == Act.READ) u.g.done(Need.IDLE, null, LEVEL);
            u.inRoom(room, 6000);
        }
        assertTrue(u.g.signatureTiles() > 0);
        return u;
    }

    /** The first look at frame that is not WAIT, a frame each 80 ms. */
    static Act settle(FrameGateTest u, int[] frame) {
        Act a;
        while ((a = u.look(frame)) == Act.WAIT) u.t += 80;
        return a;
    }

    /**
     * Review probe: a Pick One of a learned layout over the room alone leaves every signature tile as it was. 1.1.15's
     * first build took it for the battle screen ("small popup (signature); off 0.0%"); it is read.
     */
    @Test
    public void aPickOneOverTheRoomAloneIsRead() {
        FrameGateTest u = learnRooms();
        u.t += 200;
        u.pickShown = true;
        Act a = settle(u, roomCards(u.t, 2, 0));
        assertEquals(a + " " + u.g.autoPickSkipped(), Act.READ, a);
        assertTrue(u.g.reason(), u.g.reason().startsWith("another screen") || u.g.reason().startsWith("small popup"));
        // the same in a room it had not seen: not the battle screen by its signature either
        FrameGateTest v = learnRooms();
        v.open(FrameGateTest.CARDS);
        v.g.verdict(true);
        v.t += 1000;
        v.pickShown = true;
        a = settle(v, roomCards(v.t, 3, 0));
        assertEquals(a + " " + v.g.autoPickSkipped(), Act.READ, a);
    }

    /**
     * Review probe: a popup of an unknown layout over the room alone is taken for the battle screen until the auto-pick
     * check reads it; then its next change is read, not taken for the battle screen again (1.1.15's first build: HOME).
     */
    @Test
    public void aPopupTheCheckFoundIsNotTakenForTheBattleScreenAgain() {
        FrameGateTest u = learnRooms();
        u.t += 200;
        Act a;
        long from = u.t;
        while ((a = u.look(roomCards(u.t, 2, 0))) != Act.READ) {
            assertTrue(a.toString(), a == Act.SKIP || a == Act.WAIT || a == Act.HOME);
            assertTrue(u.t - from <= FrameGate.AUTO_CHECK_MS + 1000);
            u.t += 200;
        }
        assertEquals(FrameGate.AUTO_CHECK, u.g.reason());
        assertNotNull(u.g.autoPickMiss(Need.SCREEN, false));
        u.g.done(Need.SCREEN, ROOM_CARDS, null);
        u.t += 700;
        a = settle(u, roomCards(u.t, 2, 5));
        assertEquals(a + " " + u.g.autoPickSkipped(), Act.READ, a);
        assertEquals("card changed", u.g.reason());
    }

    /**
     * The battle with its label and a room that grows: rows 2-9 in colour x, from stage 2 on rows 10-12, from 3 on rows
     * 13-14, from 4 on rows 15-16 too (each in its own colour), the fight over it.
     */
    static int[] grown(long t, int stage, int x) {
        int[] p = levelledAt(t, 1, 1);
        fill(p, 0, 2 * T, W, 10 * T, 0x182838 + x * 0x283818);
        if (stage >= 2) fill(p, 0, 10 * T, W, 13 * T, 0x603020);
        if (stage >= 3) fill(p, 0, 13 * T, W, 15 * T, 0x206030);
        if (stage >= 4) fill(p, 0, 15 * T, W, 17 * T, 0x302060);
        fight(p, t, 1);
        return p;
    }

    /**
     * A signature of fewer than SIGN_MIN of the tiles is not used: it could match a popup that leaves its few tiles as
     * they were. Here the room grows until 49 of the 200 tiles are left (0.245, which 1.1.15's first build still used,
     * its least share was 0.15): the signature starts again, and the battle screen in another room is read.
     */
    @Test
    public void aSignatureBelowItsLeastShareIsNotUsed() {
        FrameGateTest u = new FrameGateTest();
        u.settleOnLevelAt(1);
        for (int stage = 1; stage <= 6; stage++) {
            int s = Math.min(stage, 4), x = stage <= 4 ? 1 : stage;
            Act a = u.pickAndBack(grown(u.t, s, x));
            assertEquals("stage " + stage + " " + u.g.autoPickSkipped(), Act.READ, a);
            assertFalse(u.g.reason(), u.g.reason().contains("signature"));
            u.g.done(Need.IDLE, null, LEVEL);
            if (stage == 5) {
                assertEquals(0, u.g.signatureTiles());
                assertEquals(1, u.g.signatureRestarts());
            }
            for (long end = u.t + 6000; u.t < end; u.t += 200)
                if (u.look(grown(u.t, s, x)) == Act.READ) u.g.done(Need.IDLE, null, LEVEL);
        }
        assertEquals(0, u.g.signatureRejects());
    }

    /** The battle in room 2 with rows 10-14 (50 tiles of the signature's 120) dimmed: a popup that still shows the level. */
    static int[] partlyDimmed(long t) {
        int[] p = roomed(t, 2);
        for (int y = 10 * T; y < 15 * T; y++)
            for (int x = 0; x < W; x++) {
                int c = p[y * W + x];
                p[y * W + x] = (c >> 16 & 255) / 3 << 16 | (c >> 8 & 255) / 3 << 8 | (c & 255) / 3;
            }
        return p;
    }

    /**
     * Review probe: a read of a popup that dims less than half of the signature and still shows the level label is a
     * battle read; 1.1.15's first build left the dimmed tiles out of the signature for good. A tile leaves only when it
     * differs on SIGN_LEAVE battle reads in a row: the next battle read, without the popup, keeps it.
     */
    @Test
    public void oneDimmedReadDoesNotWearTheSignatureDown() {
        FrameGateTest u = learnRooms();
        int sign = u.g.signatureTiles();
        for (int k = 0; k < 2; k++) {
            u.t += 200;
            Act a = settle(u, partlyDimmed(u.t));
            assertEquals(Act.READ, a);
            u.g.done(Need.IDLE, null, LEVEL);
            assertEquals("dimmed read " + k, sign, u.g.signatureTiles());
            // the battle again, read by the auto-pick check
            long from = u.t;
            while ((a = u.look(roomed(u.t, 2))) != Act.READ || !FrameGate.AUTO_CHECK.equals(u.g.reason())) {
                if (a == Act.READ) u.g.done(Need.IDLE, null, LEVEL);
                assertTrue(u.t - from <= FrameGate.AUTO_CHECK_MS + 1000);
                u.t += 200;
            }
            u.g.done(Need.IDLE, null, LEVEL);
            assertEquals("battle read " + k, sign, u.g.signatureTiles());
        }
        assertEquals(Act.HOME, u.pickAndBack(roomed(u.t, 3)));
        assertEquals(0, u.g.signatureRestarts());
    }

    /**
     * The miss line's distance is that of the test that took the frame: by the signature, 0.0% off it is "none of them
     * more than 2% off" (1.1.15's first build: "more than 2% off it (up to 0.0%)", from the other test's counts).
     */
    @Test
    public void theMissLineGivesTheSignaturesDistance() {
        FrameGateTest u = learnRooms();
        assertEquals(Act.HOME, u.pickAndBack(roomed(u.t, 3)));
        String line = missAtTheCheck(u, 3, null);
        assertTrue(line, line.endsWith(", none of them more than 2% off it"));
        // 5 signature tiles off of 120: 4.2%, taken by the signature, more than 2%
        FrameGateTest v = learnRooms();
        int[] box = roomed(v.t, 3);
        fill(box, 0, 12 * T, 5 * T, 13 * T, 0x202060);
        assertEquals(Act.HOME, v.pickAndBack(box));
        line = missAtTheCheck(v, 3, new int[]{0, 12 * T, 5 * T, 13 * T});
        assertTrue(line, line.matches(".*, the last \\d+ (of them|in a row) more than 2% off it \\(by signature, up to 4\\.2%\\), from a change .*"));
    }

    /** The battle in room (with a box) until the auto-pick check, which finds a screen: its miss line. */
    private static String missAtTheCheck(FrameGateTest u, int room, int[] box) {
        long from = u.t;
        while (true) {
            u.t += 200;
            int[] p = roomed(u.t, room);
            if (box != null) fill(p, box[0], box[1], box[2], box[3], 0x202060);
            if (u.look(p) == Act.READ) break;
            assertTrue(u.t - from <= FrameGate.AUTO_CHECK_MS + 1000);
        }
        assertEquals(FrameGate.AUTO_CHECK, u.g.reason());
        String line = u.g.autoPickMiss(Need.SCREEN, false);
        assertNotNull(line);
        return line;
    }
}
