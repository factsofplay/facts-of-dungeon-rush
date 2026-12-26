package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * The self-replay of a real session (issue #34's recording: 242 of 2832 acts differed): a report holds the newest
 * minutes only, the service can start again between two chunks, another app can be in front for a while, and a bug
 * report can flush the open minute. Each of these must replay with the acts the recording has.
 */
public class GateReplayFidelityTest {
    /** A sink that keeps each chunk. */
    static GateRecorder.Sink into(List<byte[]> chunks) {
        return (start, raw) -> chunks.add(raw);
    }

    /** Auto-pick rounds: a Pick One, the app's tap, the battle screen in another room. */
    static void rounds(FrameGateTest u, int from, int count) {
        for (int room = from; room < from + count; room++) {
            u.openPick();
            u.g.verdict(true);
            u.g.tapped(u.t);
            u.t += 200;
            u.look(FrameGateTest.animated(u.t, 5, 0));
            u.t += 1000;
            FrameGate.Act a;
            while ((a = u.look(FrameGateTest.roomed(u.t, room))) == FrameGate.Act.WAIT) u.t += 80;
            if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            u.inRoom(room, 4000);
        }
    }

    static GateReplay.Result replay(List<byte[]> chunks) throws Exception {
        return GateReplay.run(GateRecorderTest.streams(chunks), false, "test 1", true);
    }

    static void assertSameActs(GateReplay.Result r) {
        assertTrue(r.summary(), r.looks > 50 && r.recordedReads > 3);
        assertEquals(r.summary(), 0, r.actsDiffer);
        assertEquals(r.summary(), 0, r.screensMissed);
        assertEquals(r.summary(), r.recorded, r.replayed);
        // every tile test had its recorded outcome: nothing was taken from the block means
        assertEquals(r.summary(), 0, r.drawnTests);
        assertEquals(r.summary(), 0, r.statesDiffer);
    }

    /** A report keeps the newest minutes: the replay starts in the middle of the session and decides as the phone did. */
    @Test
    public void aReplayFromTheMiddleOfASessionHasTheSameActs() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1", GateRecorder.SUB, 10_000);
        u.g.record(rec);
        u.learnTwoRooms();
        rounds(u, 3, 8);
        rec.flush();
        assertTrue("chunks " + chunks.size(), chunks.size() >= 4);
        assertSameActs(replay(chunks.subList(1, chunks.size())));
        for (int from = 2; from < chunks.size(); from++) {
            GateReplay.Result r = replay(chunks.subList(from, chunks.size()));
            assertTrue(r.summary(), r.looks > 10);
            assertEquals(r.summary(), 0, r.actsDiffer);
            assertEquals(r.summary(), 1, r.statesTaken);
        }
    }

    /** The service starts again between two chunks: a new gate (nothing kept), a new recorder. */
    @Test
    public void aNewGateBetweenTwoChunksHasTheSameActs() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1");
        u.g.record(rec);
        u.learnTwoRooms();
        rounds(u, 3, 2);
        rec.flush();
        FrameGateTest v = new FrameGateTest();
        v.t = u.t + 9000;
        GateRecorder again = new GateRecorder(into(chunks), () -> 6L, "test 1");
        v.g.record(again);
        v.learnTwoRooms();
        rounds(v, 3, 2);
        again.flush();
        assertEquals(2, chunks.size());
        assertSameActs(replay(chunks));
    }

    /**
     * Another app in front for a while (its looks keep no picture, its reads still change the gate), then the game
     * again: the gate starts over (CaptureService: gate.reset()), the battle screen's signature stays.
     */
    @Test
    public void looksBehindAnotherAppDoNotLeaveTheReplayBehind() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1");
        u.g.record(rec);
        u.learnTwoRooms();
        rounds(u, 3, 1);
        rec.foreign(true);
        for (int i = 0; i < 6; i++) {
            u.t += 3000;
            // the game seen behind a wrong foreground guess: an idle screen with its level label, read eagerly
            if (u.look(banded(u.t, 7 + i % 2), true, false) == FrameGate.Act.READ)
                u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
        }
        rec.foreign(false);
        u.g.reset();
        u.inRoom(3, 2000);
        rounds(u, 4, 2);
        for (int i = 0; i < 20; i++) {
            u.t += 200;
            if (u.look(banded(u.t, 4)) == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
        }
        rounds(u, 6, 2);
        rec.flush();
        GateReplay.Result r = replay(chunks);
        assertEquals(r.summary(), 6, r.foreign);
        assertSameActs(r);
    }

    /** The battle screen in a room with another band under the room (in the signature's tiles until it moves). */
    static int[] banded(long t, int room) {
        int[] p = FrameGateTest.roomed(t, room);
        FrameGateTest.fill(p, 0, 12 * FrameGateTest.T, FrameGateTest.W, 15 * FrameGateTest.T, 0x6a2050);
        return p;
    }

    /**
     * A bug report flushes the open minute while a read is under way: what comes before the next look (the read's
     * outcome, the verdict, the app's tap) is in no chunk.
     */
    @Test
    public void aFlushInTheMiddleOfAReadLosesNothing() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1");
        u.g.record(rec);
        u.learnTwoRooms();
        rounds(u, 3, 1);
        u.pickShown = true;
        FrameGate.Act a;
        while ((a = u.look(FrameGateTest.animated(u.t, 0, 0))) == FrameGate.Act.WAIT) u.t += 80;
        u.pickShown = false;
        assertEquals(FrameGate.Act.READ, a);
        rec.flush();
        u.g.done(FrameGate.Need.SCREEN, FrameGateTest.CARDS, null, false, FrameGateTest.pictures());
        u.g.verdict(true);
        u.g.tapped(u.t);
        u.t += 200;
        u.look(FrameGateTest.animated(u.t, 5, 0));
        u.t += 1000;
        while ((a = u.look(FrameGateTest.roomed(u.t, 4))) == FrameGate.Act.WAIT) u.t += 80;
        if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
        u.inRoom(4, 4000);
        rounds(u, 5, 2);
        rec.flush();
        assertEquals(2, chunks.size());
        assertSameActs(replay(chunks));
    }

    /**
     * The same two tiles tested twice in one event with other overlay covers, to other outcomes (the idle screen's
     * picture and the signature's, each with its own cover): version 2 kept neither and the replay guessed both from
     * the block means (issue #34: 3678 tile tests in 93 events after the service started again). Each is kept with
     * its cover.
     */
    @Test
    public void aTileTestedWithOtherCoversKeepsEachOutcome() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "x");
        int w = 128, h = 128, tx = 2, ty = 2, cols = w / FrameGate.STEP_X, rows = h / FrameGate.STEP_Y;
        int[] px = new int[cols * rows];
        boolean[] none = new boolean[tx * ty];
        rec.look(1000, 1, w, h, tx, ty, cols, rows, false, false, false, true, none, px, null, FrameGate.Act.READ.ordinal(), "first");
        rec.compared(1, 2, 0, 0, false);
        rec.compared(1, 2, 0, 77, true);
        rec.compared(1, 2, 0, 77, true);
        rec.compared(1, 2, 1, 0, true);
        rec.compared(1, 2, 3, 0, false);
        rec.compared(1, 2, 3, 9, false);
        rec.look(1200, 2, w, h, tx, ty, cols, rows, false, false, false, false, none, px, null, FrameGate.Act.SKIP.ordinal(), "");
        rec.flush();
        GateRecorder.Reader r = new GateRecorder.Reader(new java.io.ByteArrayInputStream(chunks.get(0)));
        assertEquals(GateRecorder.VERSION, r.version);
        GateReplay.Oracle o = new GateReplay.Oracle();
        assertEquals(GateRecorder.LOOK, r.next());
        r.in.readUnsignedByte();
        r.tests(1, o.tests, o.byCover);
        r.bits(tx * ty);
        for (int b = 0; b < tx * ty * GateRecorder.SUB * GateRecorder.SUB * 3; b++) r.in.readUnsignedByte();
        r.in.readUnsignedByte();
        r.str();
        assertEquals(GateRecorder.LOOK, r.next());
        r.in.readUnsignedByte();
        r.tests(2, o.tests, o.byCover);
        assertEquals(0, o.known(1, 2, 0, 0));
        assertEquals(1, o.known(1, 2, 0, 77));
        assertEquals("a cover not tested: the pixels decide", -1, o.known(1, 2, 0, 5));
        assertEquals(1, o.known(1, 2, 1, 0));
        assertEquals(1, o.known(1, 2, 1, 77));
        assertEquals(0, o.known(1, 2, 3, 9));
        assertEquals(-1, o.known(1, 2, 2, 0));
    }

    /** The app's advice drawn over the Pick Ones (OverlayCover): the tests with covers replay as they were made. */
    @Test
    public void aSessionWithTheAdviceDrawnReplaysWithTheSameActs() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1", GateRecorder.SUB, 10_000);
        u.g.record(rec);
        u.learnTwoRooms();
        OverlayCover drawn = new OverlayCover();
        for (int room = 3; room < 7; room++) {
            u.openPick();
            drawn.drawn(FrameGateTest.adviceCells(), u.t);
            for (int i = 0; i < 4; i++) {
                u.t += 200;
                u.g.cover(drawn.at(u.t));
                u.look(FrameGateTest.advice(FrameGateTest.animated(u.t, 0, i % 2)));
            }
            u.g.verdict(true);
            u.g.tapped(u.t);
            drawn.drawn(null, u.t);
            u.t += 1000;
            FrameGate.Act a;
            do {
                u.g.cover(drawn.at(u.t));
                a = u.look(FrameGateTest.advice(FrameGateTest.roomed(u.t, room)));
                u.t += 80;
            } while (a == FrameGate.Act.WAIT);
            if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            u.inRoom(room, 3000);
        }
        rec.flush();
        assertSameActs(replay(chunks));
        assertSameActs(replay(chunks.subList(1, chunks.size())));
    }

    /**
     * A recording of version 2 (1.1.15: no states) still replays: from its start, and after the service started
     * again (a "first" read with no reset before it is a new gate); started in the middle, the acts that differ
     * before the recorded gate starts afresh are counted apart.
     */
    @Test
    public void aRecordingWithoutStatesStillReplays() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1", GateRecorder.SUB, 10_000, 2);
        u.g.record(rec);
        u.learnTwoRooms();
        rounds(u, 3, 4);
        rec.flush();
        int before = chunks.size();
        FrameGateTest v = new FrameGateTest();
        v.t = u.t + 9000;
        GateRecorder again = new GateRecorder(into(chunks), () -> 6L, "test 1", GateRecorder.SUB, 10_000, 2);
        v.g.record(again);
        v.learnTwoRooms();
        rounds(v, 3, 2);
        again.flush();
        assertEquals(2, new GateRecorder.Reader(new java.io.ByteArrayInputStream(chunks.get(0))).version);
        GateReplay.Result all = replay(chunks);
        assertSameActs(all);
        assertEquals(0, all.statesTaken);
        GateReplay.Result late = replay(chunks.subList(1, chunks.size()));
        assertEquals(late.summary(), late.actsDiffer, late.coldActsDiffer);
        assertTrue(late.summary(), late.actsDiffer == 0 || late.summary().contains(" of them before the replay had the recorded gate's state"));
        // from the new gate on, nothing differs
        assertSameActs(replay(chunks.subList(before, chunks.size())));
    }

    /** A look behind another app leaves no colour of that app's screen in the state that follows. */
    @Test
    public void theStateKeepsNoPictureOfAnotherApp() throws Exception {
        List<byte[]> chunks = new ArrayList<>();
        FrameGateTest u = new FrameGateTest();
        GateRecorder rec = new GateRecorder(into(chunks), () -> 5L, "test 1");
        u.g.record(rec);
        u.learnTwoRooms();
        int[] other = new int[FrameGateTest.W * FrameGateTest.H];
        java.util.Arrays.fill(other, 0x5A3C1E);
        rec.foreign(true);
        for (int i = 0; i < 3; i++) {
            u.t += 3000;
            if (u.look(other, true, false) == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, null);
        }
        rec.foreign(false);
        u.t += 200;
        u.look(FrameGateTest.roomed(u.t, 2));
        rec.flush();
        byte[] raw = chunks.get(0);
        for (int i = 0; i + 6 <= raw.length; i++)
            assertTrue("the other app's colour at " + i, !(raw[i] == 0x5A && raw[i + 1] == 0x3C && raw[i + 2] == 0x1E
                    && raw[i + 3] == 0x5A && raw[i + 4] == 0x3C && raw[i + 5] == 0x1E));
        GateReplay.Result r = replay(chunks);
        assertEquals(r.summary(), 2, r.statesTaken);
        assertEquals(r.summary(), 0, r.actsDiffer);
    }

    /**
     * Every field of the gate is in its recorded state (FrameGate.saveState) or is one that each call sets before it
     * reads it: a new field must be put in one of the two lists (and in saveState, raising STATE_LAYOUT).
     */
    @Test
    public void everyFieldOfTheGateIsInItsStateOrSetBeforeUse() {
        java.util.Set<String> saved = new java.util.TreeSet<>(java.util.Arrays.asList(("signRef signCover signLoose signMiss signStable"
                + " signLearned signRejects signRestarts signRejected tapAt prev ref heat hist prevCover refCover need focus pictures verdict"
                + " picturesLeftAt idleReads everyReads changeSince mass heatBefore readAt deepAt moving quick standing watch watchReadAt"
                + " againLeft reading readMass readIgnored readKeeps homeRef homeHeat homeCover homeWatch homeDeepAt atHome homeLoose seenRef"
                + " seenHeat seenCover seenFocus onSeen seenKept seenFor readLearn brakeGapMs autoPick taken away takenRead awayRead readAuto"
                + " screenNearHome lastLook lookId lastEvery diffSince readWhy waitWhy homeOff offTiles readOff"
                + " scrollFixed scrollReads").split(" ")));
        java.util.Set<String> notSaved = new java.util.TreeSet<>(java.util.Arrays.asList((
                // set by each comparison or look before they are read
                "signOffCount signText bySignature signOff heldBack picturesLeft autoWhy autoOff autoOffText autoMeasured seenOff offCount offCalm"
                        + " moved changed restless"
                        // given before each look; the frame's size (size()); the wiring; a cache of the cover keys
                        + " cover w h cols rows tx ty cur stampAt pickOnes recorder tileLog keyed keys keyNext noKeys").split(" ")));
        java.util.Set<String> fields = new java.util.TreeSet<>();
        for (java.lang.reflect.Field f : FrameGate.class.getDeclaredFields())
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()) fields.add(f.getName());
        java.util.Set<String> listed = new java.util.TreeSet<>(saved);
        listed.addAll(notSaved);
        assertEquals(listed, fields);
    }

    /** What a session looks like to a gate: its acts and reasons, look by look. */
    static List<String> acts(FrameGateTest u, GateRecorder rec) {
        List<String> out = new ArrayList<>();
        if (rec != null) u.g.record(rec);
        u.settleOnLevelAt(1);
        for (int room = 1; room <= 6; room++) {
            if (rec != null) rec.foreign(room == 4);
            FrameGate.Act a = u.pickAndBack(FrameGateTest.roomed(u.t, room));
            out.add(a + " " + u.g.reason() + " " + u.g.autoPickSkipped());
            if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            for (long end = u.t + 3000; u.t < end; u.t += 200) {
                a = u.look(FrameGateTest.roomed(u.t, room));
                out.add(a + " " + (a == FrameGate.Act.READ ? u.g.reason() : u.g.autoPickSkipped()));
                if (a == FrameGate.Act.READ) u.g.done(FrameGate.Need.IDLE, null, FrameGateTest.LEVEL);
            }
        }
        return out;
    }

    /** The recording, a state written every chunk included, changes no decision of the gate. */
    @Test
    public void theRecordingChangesNoDecision() {
        List<byte[]> chunks = new ArrayList<>();
        List<String> plain = acts(new FrameGateTest(), null);
        List<String> recorded = acts(new FrameGateTest(), new GateRecorder(into(chunks), () -> 5L, "test 1", GateRecorder.SUB, 1_000));
        assertTrue("chunks " + chunks.size(), chunks.size() > 10);
        assertEquals(plain, recorded);
    }
}
