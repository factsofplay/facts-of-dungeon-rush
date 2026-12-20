package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.FrameGateTest.CARDS;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.LEVEL;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.T;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fill;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.levelledAt;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;

import org.junit.Test;

/** Issue #26: what auto-pick leaves unread on the battle screen, as the log and the report tell it. */
public class AutoPickReportTest {
    /** A frame of the battle with a box over cols 0..cols-1 of row 12 (about 157 calm tiles in all). */
    static int[] boxed(long t, int cols) {
        int[] p = levelledAt(t, 1, 1);
        fill(p, 0, 12 * T, cols * T, 13 * T, 0x202060);
        return p;
    }

    @Test
    public void settledTellsWhatBecameOfTheHeldFrame() {
        for (boolean auto : new boolean[]{true, false}) {
            FrameGateTest u = new FrameGateTest();
            u.settleOnLevelAt(1);
            u.g.autoPick(auto);
            int[] one = boxed(u.t, 10);
            fill(one, 0, 13 * T, 4 * T, 14 * T, 0x202060);
            assertEquals(Act.WAIT, u.look(one));
            u.t += 300;
            assertEquals(auto ? Act.SKIP : Act.READ, u.g.settled(u.t));
        }
    }

    /** A popup 2-10% off the battle screen taken for it stands until the check: the line says when it came, the frame is kept. */
    @Test
    public void theCheckThatFindsAPopupSaysWhenItCame() {
        FrameGateTest u = new FrameGateTest();
        u.settleOnLevelAt(1);
        // the check first, so that the next one comes a minute after the popup
        while (u.look(levelledAt(u.t, 1, 1)) != Act.READ) u.t += 500;
        assertNull(u.g.autoPickMiss(Need.IDLE, false));
        u.g.done(Need.IDLE, null, LEVEL);
        long came = u.t += 500;
        Act a;
        while ((a = u.look(boxed(u.t, 8))) != Act.READ) u.t += 500;   // 8 tiles: about 5% off
        assertEquals(FrameGate.AUTO_CHECK, u.g.reason());
        assertEquals(1, u.g.autoPickTaken());
        String line = u.g.autoPickMiss(Need.SCREEN, true);
        assertNotNull(line);
        assertTrue(line, line.startsWith("Auto-pick: a read for \"auto-pick check\" expected the battle screen and found a Pick One; "
                + "1 frame was taken for it without a read, from a change "));
        assertTrue(line, line.matches(".*, the last 1 of them more than 2% off it \\(up to 5\\.\\d%\\), from a change that began \\d+\\.\\d s before"));
        double tookS = Double.parseDouble(line.replaceAll(".*from a change that began (\\d+\\.\\d) s before", "$1"));
        assertEquals(line, u.t - came, tookS * 1000, 100);
        assertEquals(line.replace("a Pick One", "a screen the app reads (every)"), u.g.autoPickMiss(Need.EVERY, false));
        assertNull(u.g.autoPickMiss(Need.IDLE, false));
        u.g.done(Need.SCREEN, CARDS, null);
    }

    /** A late small change that finds a screen writes the line too; a popup read as one ("another screen") does not. */
    @Test
    public void onlyReadsThatExpectTheBattleScreenWriteTheLine() {
        FrameGateTest u = new FrameGateTest();
        u.settleOnLevelAt(1);
        int[] one = boxed(u.t, 10);   // 10 tiles: about 6% off, taken for the battle screen
        while (u.look(one) != Act.SKIP || u.g.autoPickSkipped() == null) {
            assertTrue(u.t < 30_000);
            u.t += 200;
        }
        int[] two = one.clone();
        fill(two, 0, 13 * T, 10 * T, 14 * T, 0x202060);   // 10 more: too far off, read as a small change
        while (u.look(two) != Act.READ) u.t += 200;
        assertTrue(u.g.reason(), u.g.reason().startsWith("small change; auto-pick: battle screen off "));
        String line = u.g.autoPickMiss(Need.SCREEN, false);
        assertNotNull(line);
        assertTrue(line, line.startsWith("Auto-pick: a read for \"small change; auto-pick: battle screen off ")
                && line.contains("found a screen the app reads (screen); 1 frame was taken for it without a read")
                && line.matches(".*the last 1 of them more than 2% off it \\(up to 6\\.\\d%\\).*"));
        u.g.done(Need.IDLE, null, LEVEL);

        FrameGateTest v = new FrameGateTest();
        v.settleOnLevelAt(1);
        v.open(null);
        assertNull(v.g.autoPickMiss(Need.SCREEN, true));

        FrameGateTest off = new FrameGateTest();
        off.settleOnLevelAt(1);
        off.g.autoPick(false);
        while (off.look(levelledAt(off.t, 1, 1)) != Act.READ) off.t += 500;
        assertEquals("safety", off.g.reason());
        assertNull(off.g.autoPickMiss(Need.SCREEN, true));
    }

    /** The "Text reader" line: what auto-pick left unread, by reason with the nearest and farthest off, and its checks. */
    @Test
    public void theTextReaderLineCountsWhatAutoPickLeftUnread() {
        ReaderStats s = new ReaderStats();
        s.unread(false, null, 0);
        s.unread(true, null, 0);
        s.unread(false, "small change", 1.3);
        s.unread(false, "small change", 7.6);
        s.unread(false, "small change", 0);
        s.unread(true, "another screen", 3.8);
        s.autoPickCheck(false);
        s.autoPickCheck(true);
        String line = s.line(4.0, 2000);
        assertTrue(line, line.contains("; skipped 6 (battle screen known 1)"));
        assertTrue(line, line.contains("; auto-pick, battle screen not read 4 (small change (off 0.0-7.6%) 3, another screen (off 3.8-3.8%) 1), checks 2, a screen found by them 1"));
        s.clear();
        assertEquals(false, s.line(4.0, 2000).contains("auto-pick"));
        s.autoPickCheck(false);
        assertTrue(s.line(4.0, 2000).contains("; auto-pick, battle screen not read 0, checks 1, a screen found by them 0"));
    }

    @Test
    public void offTextGivesTheShareAndTheTiles() {
        assertEquals("3.8% (6 of 157 calm tiles)", FrameGate.offText(6, 157));
        assertEquals("0.0% (0 of 157 calm tiles)", FrameGate.offText(0, 157));
    }
}
