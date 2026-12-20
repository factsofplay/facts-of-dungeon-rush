package com.factsofplay.dungeonrush.engine;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Runs a gate recording (GateRecorder, GateFiles) through this build's FrameGate and says which looks it would read,
 * next to what the recorded gate did. Run the same recording against two builds to compare their rules:
 *
 *   java -cp <app classes>:<xz jar> com.factsofplay.dungeonrush.engine.GateReplay [-v] [-b version] <folder of .xz chunks or files>
 *
 * A tile test this build makes that the recorded gate made too (the same tile of the same two looks' pictures) gets
 * the recorded outcome; any other is made on frames drawn from the recording, each tile in its block means (an
 * approximation: a pixel can differ inside a block whose mean does not). So the build that made the recording
 * decides as it did, but where the recording starts (its gate had pictures from before) and after a look behind
 * another app (not recorded): "acts that differ" in the summary is the replay's own error when the recording is
 * replayed by the build that made it (-b names this build's version; the summary says "self-replay" when it is the
 * recording's).
 *
 * A read the recorded gate also made gets its recorded outcome (done()); a read only this build makes gets the
 * outcome of the screen the recorded gate was on: its last read's, or the idle screen's (or the screen seen before's)
 * when it had gone back to it (HOME, BACK). The Pick One test (PickOnes) gets the recorded answers in order, beyond
 * them whether that outcome had cards. The handlers' calls (verdict, the app's tap) come at their recorded times.
 */
public final class GateReplay {
    private GateReplay() {}

    /** What a replay found. */
    public static final class Result {
        public int looks, foreign, recordedReads, replayReads;
        /** Looks and held frames (settled) whose act this build made otherwise than the recorded gate. */
        public int actsDiffer;
        /** Recorded reads that found a screen the app reads (need != IDLE) where this build read nothing. */
        public int screensMissed;
        /** The recording's build(s), and this build's version when given. */
        public String recordedBuild = "", build = "";
        /** Reads by their reason's first part ("another screen", "card changed"...). */
        public final Map<String, Integer> recorded = new TreeMap<>(), replayed = new TreeMap<>();
        /** One line per read (verbose). */
        public final List<String> lines = new ArrayList<>();

        public String summary() {
            boolean self = !build.isEmpty() && build.equals(recordedBuild);
            return "recorded by " + (recordedBuild.isEmpty() ? "?" : recordedBuild) + (build.isEmpty() ? "" : ", replayed by " + build)
                    + "; looks " + looks + (foreign > 0 ? " (behind another app, not replayed: " + foreign + ")" : "")
                    + "; acts that differ from the recording " + actsDiffer + (self ? " (self-replay: the replay's own error)" : "")
                    + "; recorded reads that found a screen the app reads and this build did not read " + screensMissed
                    + "; recorded reads " + recordedReads + " " + recorded + "; this build's reads " + replayReads + " " + replayed;
        }
    }

    private static final class Done {
        FrameGate.Need need;
        int[][] focus;
        int[] level;
        boolean remember;
        boolean[] pictures;
    }

    private static String key(String reason) {
        int i = reason.indexOf(';');
        String k = i < 0 ? reason : reason.substring(0, i);
        return k.replaceAll(" \\(.*", "");
    }

    /** The recorded tile tests of the event being replayed, and its Pick One answers. */
    private static final class Oracle implements FrameGate.TileLog {
        final Map<Long, Integer> tests = new HashMap<>();
        boolean on = true;

        @Override
        public int known(int a, int b, int t) {
            if (!on) return -1;
            Integer k = tests.get(GateRecorder.key(a, b, t));
            return k == null ? -1 : k;
        }

        @Override
        public void compared(int a, int b, int t, boolean differs) {
        }
    }

    public static Result run(List<InputStream> chunks, boolean verbose) throws IOException {
        return run(chunks, verbose, "", true);
    }

    /**
     * @param build   this build's version, for the summary ("" not known)
     * @param useLog  false: every tile test is made on the drawn frames (what the block means alone are worth)
     */
    public static Result run(List<InputStream> chunks, boolean verbose, String build, boolean useLog) throws IOException {
        Result res = new Result();
        res.build = build == null ? "" : build;
        FrameGate g = new FrameGate();
        Oracle oracle = new Oracle();
        oracle.on = useLog;
        g.replayWith(oracle);
        // the outcome of the screen the recorded gate was on; the last idle one; the last one kept for BACK
        final Done[] last = {null};
        Done lastIdle = null, lastKept = null;
        final boolean[][] picks = {new boolean[0]};
        final int[] pickAt = {0};
        g.pickOnes(() -> pickAt[0] < picks[0].length ? picks[0][pickAt[0]++] : last[0] != null && last[0].focus != null);
        int[] col = null;
        int[] row = null;
        boolean held = false, applyNext = false, readHere = false, recordedRead = false;
        java.util.Set<String> builds = new java.util.LinkedHashSet<>();
        for (InputStream in : chunks) {
            GateRecorder.Reader r = new GateRecorder.Reader(in);
            builds.add(r.build);
            int n = r.tx * r.ty, k = r.sub, blocks = k * k;
            g.size(r.w, r.h);
            int cols = (r.w + FrameGate.STEP_X - 1) / FrameGate.STEP_X, rows = (r.h + FrameGate.STEP_Y - 1) / FrameGate.STEP_Y;
            if (col == null || col.length != n * blocks) {
                col = new int[n * blocks];
                row = new int[r.w];
            }
            for (int type; (type = r.next()) >= 0; ) {
                long t = r.t;
                switch (type) {
                    case GateRecorder.LOOK: {
                        int flags = r.in.readUnsignedByte();
                        if ((flags & GateRecorder.FOREIGN) != 0) {
                            r.in.readUnsignedByte();
                            r.str();
                            g.skipLook();
                            res.foreign++;
                            held = applyNext = false;
                            break;
                        }
                        int id = g.lookId() + 1;
                        picks[0] = r.tests(id, oracle.tests);
                        pickAt[0] = 0;
                        boolean[] moved = r.bits(n);
                        boolean full = (flags & GateRecorder.FULL) != 0;
                        for (int i = 0; i < n; i++)
                            if (full || moved[i])
                                for (int b = 0; b < blocks; b++)
                                    col[i * blocks + b] = r.in.readUnsignedByte() << 16 | r.in.readUnsignedByte() << 8 | r.in.readUnsignedByte();
                        boolean[] cover = (flags & GateRecorder.COVER) != 0 ? r.bits((int) r.v()) : null;
                        FrameGate.Act was = FrameGate.Act.values()[r.in.readUnsignedByte()];
                        String why = r.str();
                        if (was == FrameGate.Act.HOME && lastIdle != null) last[0] = lastIdle;
                        if (was == FrameGate.Act.BACK && lastKept != null) last[0] = lastKept;
                        draw(g, col, row, r, cols, rows, k);
                        g.cover(cover);
                        g.autoPick((flags & GateRecorder.AUTO) != 0);
                        FrameGate.Act a = g.look(t, (flags & GateRecorder.EAGER) != 0, (flags & GateRecorder.EVERY) != 0);
                        res.looks++;
                        if (a != was) res.actsDiffer++;
                        recordedRead = was == FrameGate.Act.READ;
                        if (recordedRead) count(res.recorded, why, () -> res.recordedReads++);
                        held = a == FrameGate.Act.WAIT;
                        readHere = a == FrameGate.Act.READ;
                        applyNext = readHere && readMade(g, res, t, r, was, why, last[0], verbose);
                        break;
                    }
                    case GateRecorder.SETTLED: {
                        picks[0] = r.tests(g.lookId(), oracle.tests);
                        pickAt[0] = 0;
                        FrameGate.Act was = FrameGate.Act.values()[r.in.readUnsignedByte()];
                        String why = r.str();
                        if (was == FrameGate.Act.HOME && lastIdle != null) last[0] = lastIdle;
                        recordedRead = was == FrameGate.Act.READ;
                        if (recordedRead) count(res.recorded, why, () -> res.recordedReads++);
                        applyNext = readHere = false;
                        if (held) {
                            held = false;
                            FrameGate.Act a = g.settled(t);
                            if (a != was) res.actsDiffer++;
                            readHere = a == FrameGate.Act.READ;
                            if (readHere) applyNext = readMade(g, res, t, r, was, why, last[0], verbose);
                        } else res.actsDiffer++;
                        break;
                    }
                    case GateRecorder.DONE: {
                        picks[0] = r.tests(g.lookId(), oracle.tests);
                        pickAt[0] = 0;
                        Done d = new Done();
                        d.need = FrameGate.Need.values()[r.in.readUnsignedByte()];
                        int f = r.in.readUnsignedByte();
                        d.remember = (f & 1) != 0;
                        if ((f & 2) != 0) d.level = new int[]{(int) r.v(), (int) r.v(), (int) r.v(), (int) r.v()};
                        if ((f & 4) != 0) {
                            d.focus = new int[(int) r.v()][];
                            for (int i = 0; i < d.focus.length; i++) d.focus[i] = new int[]{(int) r.v(), (int) r.v(), (int) r.v(), (int) r.v()};
                        }
                        if ((f & 8) != 0) d.pictures = r.bits(n);
                        last[0] = d;
                        if (d.need == FrameGate.Need.IDLE) lastIdle = d;
                        if (d.remember) lastKept = d;
                        if (recordedRead && !readHere && d.need != FrameGate.Need.IDLE) res.screensMissed++;
                        if (applyNext) apply(g, d);
                        applyNext = recordedRead = readHere = false;
                        break;
                    }
                    case GateRecorder.VERDICT:
                        g.verdict(r.in.readUnsignedByte() != 0);
                        break;
                    case GateRecorder.TAPPED:
                        g.tapped(t);
                        break;
                    case GateRecorder.RESET:
                        g.reset();
                        break;
                    case GateRecorder.FORGET:
                        g.forgetSeen();
                        break;
                    case GateRecorder.BRAKE:
                        g.brake(r.v());
                        break;
                    default:
                        throw new IOException("unknown event " + type);
                }
                oracle.tests.clear();
            }
        }
        res.recordedBuild = String.join(", ", builds);
        return res;
    }

    /** The frame as the recording has it: each tile in its block means (GateRecorder.means), row by row into g. */
    private static void draw(FrameGate g, int[] col, int[] row, GateRecorder.Reader r, int cols, int rows, int k) {
        int perX = FrameGate.TILE / FrameGate.STEP_X, perY = FrameGate.TILE / FrameGate.STEP_Y;
        for (int y = 0; y < r.h; y += FrameGate.STEP_Y) {
            int ty = y / FrameGate.STEP_Y, j = ty / perY, y0 = j * perY, th = Math.max(1, Math.min(rows, y0 + perY) - y0);
            int by = GateRecorder.block(ty - y0, th, k);
            for (int x = 0; x < r.w; x += FrameGate.STEP_X) {
                int tx = x / FrameGate.STEP_X, i = tx / perX, x0 = i * perX, tw = Math.max(1, Math.min(cols, x0 + perX) - x0);
                row[x] = col[((j * r.tx + i) * k + by) * k + GateRecorder.block(tx - x0, tw, k)];
            }
            g.row(y, row, 0);
        }
    }

    /** This build read at t: counted; true when the recorded gate read too (its outcome follows), else the last one is applied now. */
    private static boolean readMade(FrameGate g, Result res, long t, GateRecorder.Reader r, FrameGate.Act was, String recordedWhy, Done last,
                                    boolean verbose) {
        String why = g.reason();
        count(res.replayed, why, () -> res.replayReads++);
        if (verbose)
            res.lines.add(String.format(java.util.Locale.US, "%d read: %s (recorded: %s%s)", r.startEpoch + (t - r.startUptime), why,
                    was.name().toLowerCase(java.util.Locale.US), recordedWhy.isEmpty() ? "" : ", " + recordedWhy));
        if (was == FrameGate.Act.READ) return true;
        if (last != null) apply(g, last);
        else g.done(FrameGate.Need.IDLE, null, null);
        return false;
    }

    private static void apply(FrameGate g, Done d) {
        g.done(d.need, d.focus, d.level, d.remember, d.pictures);
    }

    private static void count(Map<String, Integer> m, String why, Runnable total) {
        m.merge(key(why), 1, Integer::sum);
        total.run();
    }

    /** Usage: [-v] [-b version] folder-or-files... */
    public static void main(String[] args) throws IOException {
        boolean verbose = false;
        String build = "";
        List<File> files = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equals("-v")) verbose = true;
            else if (a.equals("-b") && i + 1 < args.length) build = args[++i];
            else if (new File(a).isDirectory()) files.addAll(GateFiles.files(new File(a)));
            else files.add(new File(a));
        }
        if (files.isEmpty()) {
            System.err.println("usage: GateReplay [-v] [-b version] <folder of gate chunks (.xz) | files>");
            System.exit(2);
        }
        List<InputStream> in = new ArrayList<>();
        for (File f : files) in.add(GateFiles.open(f));
        Result res = run(in, verbose, build, true);
        PrintStream out = System.out;
        for (String l : res.lines) out.println(l);
        out.println(res.summary());
    }
}
