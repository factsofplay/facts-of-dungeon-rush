package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReaderStatsTest {
    private static PaddleOcr.Result r(String mode, int lines, int cached, long det, long rec, long rec2) {
        PaddleOcr.Result r = new PaddleOcr.Result();
        r.mode = mode;
        for (int i = 0; i < lines; i++) r.lines.add(null);
        r.cached = cached;
        r.detRunMs = det;
        r.recRunMs = rec;
        r.rec2RunMs = rec2;
        return r;
    }

    @Test
    public void pickOneCardReadsAndTheirTally() {
        ReaderStats s = new ReaderStats();
        s.read(r("cards", 12, 0, 40, 30, 0), 80, "another screen", false);
        s.picks.pick();
        String line = s.line(4.0, 2000);
        assertEquals(line, true, line.contains(", read whole 0, Pick One cards alone 1; lines 12"));
        assertEquals(line, true, line.contains("; Pick Ones 1, the window's app CPU (all its work, not only these) per Pick One 2.00 s"));
        s.clear();
        assertEquals(false, s.line(4.0, 2000).contains("Pick One"));
    }

    /** The card reads' median stands next to the whole reads', fallbacks' card reads included. */
    @Test
    public void cardReadsHaveTheirOwnMedian() {
        ReaderStats s = new ReaderStats();
        s.read(r("whole", 30, 10, 200, 110, 70), 330, "another screen", false);
        s.read(r("cards", 12, 0, 40, 30, 0), 90, "card changed", false);
        s.cardRead(90);
        s.read(r("whole", 30, 10, 200, 110, 70), 350, "card changed", false);
        s.cardRead(120);
        s.cardRead(70);
        String line = s.line(4.0, 2000);
        assertEquals(line, true, line.contains("(whole reads 350: detection 200, tiny reader 110, small reader 70) (Pick One card reads 90 ms, 3 of them)"));
        s.clear();
        assertEquals(false, s.line(4.0, 2000).contains("card reads"));
    }

    /** 1.1.16: the Pick Ones' bookkeeping and the writes of what waited, with their CPU time; the writes with their wall time too. */
    @Test
    public void pickOneBookkeepingAndPreferencesWrites() {
        ReaderStats s = new ReaderStats();
        assertEquals(false, s.line(4.0, 2000).contains("bookkeeping"));
        s.kept(3_400_000);
        s.kept(1_700_000);
        s.saved(4, 12_000_000, 95_000_000);
        String line = s.line(4.0, 2000);
        assertEquals(line, true, line.contains("; Pick One bookkeeping 5 ms (2 times), large texts written 1 times (4 files, 12 ms CPU, 95 ms wall); looking thread:"));
        s.clear();
        assertEquals(false, s.line(4.0, 2000).contains("bookkeeping"));
    }

    @Test
    public void countsWhyFramesWereRead() {
        ReaderStats s = new ReaderStats();
        for (int i = 0; i < 3; i++) s.read(r("whole", 30, 10, 200, 110, 70), 330, "another screen; home off >35%", false);
        s.read(r("whole", 30, 10, 200, 110, 70), 330, "safety", false);
        s.read(r("whole", 30, 10, 200, 110, 70), 330, "small change", true);
        s.read(r("parts", 31, 29, 20, 10, 0), 40, "card changed", false);
        String line = s.line(4.0, 2000);
        assertEquals(line, true, line.contains("; whole reads for: another screen (home off >35%) 3, safety 1, small change (grew) 1"
                + "; parts for: card changed 1; looking thread:"));
    }

    /** Issue #15: where the battle screen was off, and what the looking thread spent its time on. */
    @Test
    public void saysWhereTheBattleScreenWasOffAndWhatTheLookingThreadDid() {
        ReaderStats s = new ReaderStats();
        s.homeOff(new int[]{3, 25}, 20);
        s.homeOff(new int[]{25}, 20);
        s.homeOff(null, 20);
        s.looked(1_500_000_000L);
        s.bitmap(2_000_000_000L);
        s.handled(3_250_000_000L);
        s.skipped();
        String line = s.line(72, 1000);
        assertEquals(line, true, line.endsWith("; battle screen off at (64 px tiles, x,y): 320,64 2, 192,0 1"
                + "; looking thread: looks 1.5 s, bitmaps 2.0 s, screen handlers 3.3 s"));
        s.clear();
        assertEquals(false, s.line(72, 1000).contains("battle screen off"));
    }

    /** Issue #23: reads the screen seen before saved, and what the PvP estimates' fights cost. */
    @Test
    public void countsTheScreenSeenBeforeAndThePvpFights() {
        ReaderStats s = new ReaderStats();
        s.known();
        s.back();
        s.back();
        s.fights(120_000_000L);
        s.fights(180_000_000L);
        String line = s.line(72, 1000);
        assertEquals(line, true, line.contains("; skipped 3 (battle screen known 1, screen seen before 2), unchanged 0"));
        assertEquals(line, true, line.endsWith("screen handlers 0.0 s; PvP estimates 2, their fights 0.3 s on the looking thread"));
        s.clear();
        line = s.line(72, 1000);
        assertEquals(line, false, line.contains("seen before") || line.contains("PvP"));
    }

    /** Issue #23: the mirror's frames as the looks found them, cleared with the block. */
    @Test
    public void saysWhatTheMirrorGaveTheLooks() {
        ReaderStats s = new ReaderStats();
        for (int i = 1; i <= 10; i++) s.mirror.frame(i * 800_000L);
        s.mirror.none();
        String line = s.line(72, 1000);
        assertEquals(line, true, line.contains("; mirror: a new frame at 10 of 11 looks, 10 of them under 50 ms old (median 4.8 ms, "
                + "90% under 7.2 ms: about 125 frames a second while the screen changes, estimated); looking thread:"));
        s.clear();
        assertEquals(false, s.line(72, 1000).contains("mirror"));
    }

    @Test
    public void countsReadAndSkippedFrames() {
        ReaderStats s = new ReaderStats();
        s.read(r("whole", 30, 10, 200, 110, 70), 330);
        s.read(r("parts", 31, 29, 20, 10, 0), 40);
        s.read(r("same", 31, 31, 0, 0, 0), 8);
        for (int i = 0; i < 6; i++) s.skipped();
        s.known();
        for (int i = 0; i < 10; i++) s.looked(1_500_000);
        assertEquals(10, s.frames());
        assertEquals("Text reader, last 10 frames: median 40 ms (whole reads 330: detection 200, tiny reader 110, small reader 70), "
                + "slowest 330 ms; skipped 7 (battle screen known 1), unchanged 1, read in parts 1, read whole 1; lines 92, taken from "
                + "the frame before 70; a look 1.5 ms; app CPU 0.50 s a second, 200 ms a frame (4 s)"
                + "; looking thread: looks 0.0 s, bitmaps 0.0 s, screen handlers 0.0 s", s.line(4.0, 2000));
        s.clear();
        s.skipped();
        assertEquals("Text reader, last 1 frames: none read; skipped 1 (battle screen known 0), unchanged 0, read in parts 0, read "
                + "whole 0; lines 0, taken from the frame before 0; a look 0.0 ms; app CPU 0.00 s a second, 0 ms a frame (1 s)"
                + "; looking thread: looks 0.0 s, bitmaps 0.0 s, screen handlers 0.0 s", s.line(1, 0));
    }

    /** Issue #32: the looks the gate held back are counted by rule in the line. */
    @Test
    public void looksHeldBackAreCounted() {
        ReaderStats s = new ReaderStats();
        s.heldBack(null);
        assertEquals(false, s.line(1, 0).contains("held back"));
        s.heldBack("after the app's tap");
        s.heldBack("a moving screen");
        s.heldBack("a moving screen");
        String line = s.line(1, 0);
        assertEquals(line, true, line.contains("; looks held back, not read: a moving screen 2, after the app's tap 1"));
        s.clear();
        assertEquals(false, s.line(1, 0).contains("held back"));
    }

    /** Review of 1.1.15: the battle screen's signature (its size, restarts, rejected learns) is in the line. */
    @Test
    public void theSignatureIsInTheLine() {
        ReaderStats s = new ReaderStats();
        assertEquals(false, s.line(1, 0).contains("signature"));
        s.signature(412, 1, 3);
        String line = s.line(1, 0);
        assertEquals(line, true, line.contains("; battle screen signature 412 tiles, since the start restarts 1, rejected learns 3"));
    }

    /** Review of 1.1.15: how often a Pick One's second reading (from a read frame) differed from its first. */
    @Test
    public void secondReadingsOfAPickOneAreCounted() {
        ReaderStats s = new ReaderStats();
        s.picks.second(false);
        s.picks.second(true);
        s.picks.second(false);
        String line = s.line(1, 0);
        assertEquals(line, true, line.contains("; first and second reading of a Pick One differed 1 of 3"));
        s.clear();
        assertEquals(false, s.line(1, 0).contains("second reading"));
    }
}
