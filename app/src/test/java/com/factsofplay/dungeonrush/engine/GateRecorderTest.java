package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.Test;

/** The frame gate's recording (issue #32): written, compressed, the newest KEEP minutes kept, replayed through FrameGate. */
public class GateRecorderTest {
    /** A session of FrameGateTest's drawn screens, recorded: auto-pick, Pick Ones, the battle screen in other rooms. */
    static List<byte[]> session(FrameGateTest u, int rooms) {
        List<byte[]> chunks = new ArrayList<>();
        GateRecorder rec = new GateRecorder((start, raw) -> chunks.add(raw), () -> 1_000_000L, "test 1");
        u.g.record(rec);
        u.learnTwoRooms();
        for (int room = 3; room < 3 + rooms; room++) {
            u.openPick();
            u.g.verdict(true);
            u.g.tapped(u.t);
            u.t += 200;
            u.look(FrameGateTest.animated(u.t, 5, 0));
            u.t += 1000;
            FrameGate.Act a;
            while ((a = u.look(FrameGateTest.roomed(u.t, room))) == FrameGate.Act.WAIT) u.t += 80;
            if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            for (int i = 0; i < 20; i++) {
                u.t += 200;
                if (u.look(FrameGateTest.roomed(u.t, room)) == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            }
        }
        u.g.reset();
        u.g.brake(800);
        u.g.forgetSeen();
        rec.flush();
        return chunks;
    }

    static List<InputStream> streams(List<byte[]> chunks) {
        List<InputStream> in = new ArrayList<>();
        for (byte[] c : chunks) in.add(new ByteArrayInputStream(c));
        return in;
    }

    /**
     * The build that made a recording decides on it as it did (self-replay): the same reads, the forge level's
     * included (1.1.15's first build missed those: one mean per tile), and no act that differs.
     */
    @Test
    public void aRecordedSessionReplaysWithTheSameActs() throws Exception {
        FrameGateTest u = new FrameGateTest();
        List<byte[]> chunks = session(u, 13);
        assertTrue("chunks " + chunks.size(), chunks.size() >= 2);   // one a minute
        GateReplay.Result r = GateReplay.run(streams(chunks), true, "test 1", true);
        assertTrue(r.summary(), r.recordedReads > 5);
        assertEquals(r.summary(), r.recorded, r.replayed);
        assertEquals(r.summary(), 0, r.actsDiffer);
        assertEquals(r.summary(), 0, r.screensMissed);
        assertTrue(r.summary(), r.summary().contains("recorded by test 1, replayed by test 1") && r.summary().contains("(self-replay: the replay's own error)"));
        assertEquals(r.replayReads, r.lines.size());
        assertTrue(r.lines.get(0), r.lines.get(0).contains(" read: first (recorded: read, first)"));
        // the block means alone, without the recorded tests: what another build's own tests rest on
        GateReplay.Result means = GateReplay.run(streams(chunks), false, "", false);
        assertEquals(r.looks, means.looks);
        assertFalse(means.summary(), means.summary().contains("self-replay"));
    }

    /** A recorded read that found a screen the app reads, where the replaying build reads nothing, is counted. */
    @Test
    public void aScreenTheReplayDoesNotReadIsCounted() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        GateRecorder rec = new GateRecorder((start, raw) -> chunks.add(raw), () -> 5L, "x");
        int w = 128, h = 128, tx = 2, ty = 2, cols = w / FrameGate.STEP_X, rows = h / FrameGate.STEP_Y;
        int[] px = new int[cols * rows];
        boolean[] none = new boolean[tx * ty];
        rec.look(1000, 1, w, h, tx, ty, cols, rows, false, false, false, true, none, px, null, FrameGate.Act.READ.ordinal(), "first");
        rec.done(1000, 1, FrameGate.Need.IDLE.ordinal(), null, null, false, null);
        // the same frame: this build skips it; the recorded gate read it and found a screen
        rec.look(1200, 2, w, h, tx, ty, cols, rows, false, false, false, false, none, px, null, FrameGate.Act.READ.ordinal(), "safety");
        rec.done(1200, 2, FrameGate.Need.SCREEN.ordinal(), null, null, false, null);
        rec.flush();
        GateReplay.Result r = GateReplay.run(streams(chunks), false);
        assertEquals(r.summary(), 1, r.screensMissed);
        assertEquals(r.summary(), 1, r.actsDiffer);
        assertEquals(2, r.recordedReads);
        assertEquals(1, r.replayReads);
    }

    /** While another app is in front a look keeps its flags, act and reason: no picture of that app's screen. */
    @Test
    public void looksBehindAnotherAppKeepNoPicture() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        GateRecorder rec = new GateRecorder((start, raw) -> chunks.add(raw), () -> 5L, "x");
        FrameGateTest u = new FrameGateTest();
        u.g.record(rec);
        u.settleOnBattle(2000);
        rec.flush();
        int before = chunks.get(0).length;
        chunks.clear();
        rec.foreign(true);
        for (int i = 0; i < 10; i++) {
            u.t += 200;
            u.look(FrameGateTest.popup(u.t, 1, i));
        }
        rec.flush();
        // 10 looks: type, time, flags, act, a short reason; the header (with "x") is 40 bytes
        assertTrue("bytes " + chunks.get(0).length, chunks.get(0).length < 40 + 10 * 60);
        assertTrue(before > 2000);
        GateReplay.Result r = GateReplay.run(streams(chunks), false);
        assertEquals(10, r.foreign);
        assertEquals(0, r.looks);
        assertTrue(r.summary(), r.summary().contains("(behind another app, not replayed: 10)"));
    }

    /** A chunk is dated by the wall clock when it begins: the uptime stops while the phone sleeps. */
    @Test
    public void chunksAreDatedByTheWallClockWhenTheyBegin() throws Exception {
        List<Long> starts = new ArrayList<>();
        List<byte[]> chunks = new ArrayList<>();
        long[] wall = {1_000_000};
        GateRecorder rec = new GateRecorder((start, raw) -> { starts.add(start); chunks.add(raw); }, () -> wall[0], "x");
        FrameGateTest u = new FrameGateTest();
        u.g.record(rec);
        u.look(FrameGateTest.battle(u.t, 0));
        u.g.done(FrameGate.Need.IDLE, null, null);
        // an hour of deep sleep: the wall clock goes on, the uptime only by the next look's pace
        wall[0] += 3_600_000 + GateRecorder.CHUNK_MS;
        u.t += GateRecorder.CHUNK_MS;
        u.look(FrameGateTest.battle(u.t, 0));
        rec.flush();
        assertEquals(2, starts.size());
        assertEquals(1_000_000L, (long) starts.get(0));
        assertEquals(1_000_000L + 3_600_000 + GateRecorder.CHUNK_MS, (long) starts.get(1));
        assertEquals((long) starts.get(1), new GateRecorder.Reader(new ByteArrayInputStream(chunks.get(1))).startEpoch);
    }

    /** A bug report made while the service runs gets the open minute: flushed on the gate's thread, written, then returned. */
    @Test
    public void flushWritesTheOpenChunkBeforeItReturns() throws Exception {
        File dir = Files.createTempDirectory("gate").toFile();
        ExecutorService io = Executors.newSingleThreadExecutor(), gateThread = Executors.newSingleThreadExecutor();
        try {
            GateFiles files = new GateFiles(dir, io);
            GateRecorder rec = new GateRecorder(files, () -> 7000L, "x");
            FrameGateTest u = new FrameGateTest();
            gateThread.submit(() -> {
                u.g.record(rec);
                u.settleOnBattle(1000);
            }).get();
            assertTrue(GateFiles.files(dir).isEmpty());
            assertTrue(files.flush(rec, gateThread, 5000));
            assertEquals(1, GateFiles.files(dir).size());
            assertEquals("7000.xz", GateFiles.files(dir).get(0).getName());
            io.shutdownNow();
            assertFalse("the writer gone: times out or is refused", files.flush(rec, gateThread, 50));
        } finally {
            io.shutdownNow();
            gateThread.shutdownNow();
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }

    @Test
    public void chunksAreCompressedAndTheNewestKept() throws Exception {
        File dir = Files.createTempDirectory("gate").toFile();
        try {
            List<byte[]> chunks = new ArrayList<>();
            GateRecorder rec = new GateRecorder((start, raw) -> chunks.add(raw), () -> 5L, "x");
            FrameGateTest u = new FrameGateTest();
            u.g.record(rec);
            u.settleOnBattle(3000);
            rec.flush();
            byte[] raw = chunks.get(0);
            for (int i = 0; i < GateFiles.KEEP + 2; i++) GateFiles.write(dir, 1000L + i, raw);
            List<File> files = GateFiles.files(dir);
            assertEquals(GateFiles.KEEP, files.size());
            assertEquals("1002.xz", files.get(0).getName());
            try (InputStream in = GateFiles.open(files.get(0))) {
                assertArrayEquals(raw, in.readAllBytes());
            }
            assertTrue(files.get(0).length() < raw.length / 2);
            // the replay's entry point reads the folder
            java.io.PrintStream out = System.out;
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            System.setOut(new java.io.PrintStream(b, true, "UTF-8"));
            try {
                GateReplay.main(new String[]{"-b", "x", files.get(0).getPath()});
            } finally {
                System.setOut(out);
            }
            assertTrue(b.toString("UTF-8"), b.toString("UTF-8").startsWith("recorded by x, replayed by x; looks "));
            // a sink writes on its executor
            new GateFiles(dir, Runnable::run).chunk(5000L, raw);
            assertTrue(new File(dir, "5000.xz").isFile());
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }

    /**
     * A report takes the newest chunks within its byte budget and drops the oldest: chunks of 3 MB, a 10 MB budget
     * keeps the newest 3 (minutes 5-7 of 7) and drops 4.
     */
    @Test
    public void aReportKeepsTheNewestChunksWithinItsBudget() throws Exception {
        File dir = Files.createTempDirectory("gate").toFile();
        try {
            for (int m = 0; m < 7; m++) Files.write(new File(dir, (1_000_000L + m * GateRecorder.CHUNK_MS) + GateFiles.SUFFIX).toPath(), new byte[3_000_000]);
            GateFiles.Selection s = GateFiles.newestWithin(GateFiles.files(dir), 10_000_000);
            assertEquals(3, s.kept.size());
            assertEquals(4, s.dropped);
            assertEquals(9_000_000, s.bytes);
            assertEquals((1_000_000L + 4 * GateRecorder.CHUNK_MS) + GateFiles.SUFFIX, s.kept.get(0).getName());
            assertEquals(3, s.minutes());
            GateFiles.Selection all = GateFiles.newestWithin(GateFiles.files(dir), 30_000_000);
            assertEquals(7, all.kept.size());
            assertEquals(0, all.dropped);
            assertEquals(0, GateFiles.newestWithin(GateFiles.files(dir), 1).kept.size());
            assertEquals(0, GateFiles.newestWithin(new ArrayList<>(), 1).minutes());
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        // the budget: REPORT_BUDGET, less when the photos leave less room, never below 0
        assertEquals(GateFiles.REPORT_BUDGET, GateFiles.reportBudget(500_000, BugBundle.MAX_BYTES));
        assertEquals(BugBundle.MAX_BYTES - GateFiles.REPORT_RESERVE - 15_000_000, GateFiles.reportBudget(15_000_000, BugBundle.MAX_BYTES));
        assertEquals(0, GateFiles.reportBudget(30_000_000, BugBundle.MAX_BYTES));
        // what is left beside a full budget fits today's report of about 8.4 MB
        assertTrue(BugBundle.MAX_BYTES - GateFiles.REPORT_BUDGET >= 8_400_000 + 5_000_000);
    }

    /** The xz encoder's arrays (about 12 MB with a 1 MB dictionary) are taken again for the next chunk. */
    @Test
    public void theEncodersArraysAreReused() throws Exception {
        // the desktop JVM's allocation counter (the test classpath is Android's, without java.lang.management)
        Object mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
        java.lang.reflect.Method allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", long.class);
        byte[] raw = new byte[20_000];
        new java.util.Random(1).nextBytes(raw);
        GateFiles.compress(raw);
        long id = Thread.currentThread().getId(), before = (long) allocated.invoke(mx, id);
        GateFiles.compress(raw);
        long used = (long) allocated.invoke(mx, id) - before;
        assertTrue("allocated " + used, used < 2_000_000);
    }

    @Test(expected = java.io.IOException.class)
    public void notARecording() throws Exception {
        new GateRecorder.Reader(new ByteArrayInputStream("FDXX".getBytes()));
    }

    @Test(expected = java.io.IOException.class)
    public void anotherVersion() throws Exception {
        new GateRecorder.Reader(new ByteArrayInputStream(new byte[]{'F', 'D', 'G', 'R', 1}));
    }
}
