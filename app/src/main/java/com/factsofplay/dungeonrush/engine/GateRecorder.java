package com.factsofplay.dungeonrush.engine;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * What the frame gate saw and decided, look by look, so that a change of its rules can be run offline on a real
 * session before it ships (GateReplay). Until 1.1.14 the log kept the gate's decisions only, and a new rule could be
 * judged only from the next report of the phone.
 *
 * Per look: the outcome of every tile test the gate made (FrameGate.TileLog: which two looks' pictures, which tile,
 * differs or not), so that the build that made the recording decides the same on replay; for another build's tests,
 * the colours of each tile that moved as SUB x SUB block means of the gate's thinned picture (a coarse mosaic of 16 x 16 px
 * blocks: small text cannot be read from it, large text such as a window title or a big number still can); the tiles that moved; the overlay's cover; the look's flags; the answers of the Pick One test (pickOnes); the
 * gate's act with its reason. While another app is in front a look keeps its flags, act and reason only. Besides the
 * looks, the calls that change the gate's state: settled(), done() with what the read showed, verdict(), tapped(),
 * reset(), forgetSeen(), brake().
 *
 * Version 3 (issue #34: 1.1.15's first real recording replayed with 242 of 2832 acts other than the phone's) adds the
 * gate's whole state (GateState) before the first look of each chunk and before the first look after looks behind
 * another app, so a replay can start at any chunk, after the service started again and after another app; and the
 * outcomes of a tile tested more than once in one event with other overlay covers (they can differ: version 2 kept
 * neither, and the replay guessed them from the block means).
 *
 * The events go into chunks of CHUNK_MS; each full chunk goes to the sink (GateFiles compresses it and keeps the
 * newest GateFiles.KEEP chunks, 12 of a minute each). One thread records (the gate's).
 *
 * Chunk format, version 3 (all integers big-endian; v: unsigned LEB128 varint):
 *   "FDGR" | version u8 | start uptime ms i64 | start wall clock ms i64 | frame width i32 | height i32 |
 *   tiles across i32 | tiles down i32 | block means per tile side u8 | build str | events...
 *   event: type u8 | ms since the event before (the chunk's start for the first) v | payload
 *   tests: groups v, each: look a back from the event's look v | look b back v | tested bits (tiles + 1, the last
 *          one the watched rectangle) | outcome bits (one per tested; a tile tested to two outcomes is not) ;
 *          tests by cover v, each: group v | tile v | cover key i64 | outcome u8 (every test of a tile tested
 *          with other covers in the event) ;  then Pick One answers v | bits
 *   LOOK     flags u8 (1 eager, 2 every, 4 auto-pick, 8 cover follows, 16 another app: act and reason follow,
 *            32 every tile's means follow) | tests | moved bits | means R, G, B u8 per block, block rows first, of
 *            every tile (32) or of the moved ones | [cover: cells v, bits] | act u8 | reason str
 *   SETTLED  tests | act u8 | reason str
 *   DONE     tests | need u8 | flags u8 (1 remember, 2 level, 4 focus, 8 pictures) | [level: 4 v] |
 *            [focus: count v, 4 v each] | [pictures: bits]
 *   VERDICT  made u8;  TAPPED, RESET, FORGET: nothing;  BRAKE gap ms v
 *   STATE    session v (the wall clock when this recorder's first chunk began: another one is another gate) |
 *            lost u8 (1: events were left out since the chunk before, see event()) | core: length v, bytes |
 *            means: length v, bytes (GateState, FrameGate.saveState)
 *   str: length v | UTF-8
 * A LOOK's look is its own; any other event's is the last LOOK's (a STATE's: the LOOK that follows it, before it is
 * counted). The first LOOK of a chunk carries every tile's means. Version 2 (1.1.15): no STATE, no tests by cover.
 */
public final class GateRecorder implements FrameGate.TileLog {
    public interface Sink {
        /** A chunk is full (or flushed): its bytes, uncompressed. */
        void chunk(long startEpochMs, byte[] raw);
    }

    static final byte[] MAGIC = {'F', 'D', 'G', 'R'};
    static final int VERSION = 3;
    static final int LOOK = 1, SETTLED = 2, DONE = 3, VERDICT = 4, TAPPED = 5, RESET = 6, FORGET = 7, BRAKE = 8, STATE = 9;
    static final int EAGER = 1, EVERY = 2, AUTO = 4, COVER = 8, FOREIGN = 16, FULL = 32;
    public static final long CHUNK_MS = 60_000;
    /**
     * Block means per tile side. On a 1272 x 2772 sequence built from the maintainer's lossless battle and Pick One
     * screenshots (the fight moving in 217 of the 880 tiles, a Pick One every 5.2 s), 30 minutes compressed to 3.9-4.0 MB
     * with 1, 10.1-13.7 MB with 2, 28-52 MB with 4, 73-210 MB with 8 (the second figure with each pixel jittered by up
     * to 3), the thinned pixels themselves to about 310 MB. With the recorded tests the build that made the recording
     * got every act again (3000 looks); on the block means alone, which a new rule's own tests rest on, 831-836 of the
     * 3000 looks got another act with 1, 781-795 with 2, 35-46 with 4, none with 8. 4: the recording is there to
     * measure new rules; a report takes its newest chunks within GateFiles.REPORT_BUDGET (0.94-1.75 MB a minute).
     */
    public static final int SUB = 4;

    private final Sink sink;
    private final LongSupplier wallClock;
    private final String build;
    private final int sub;
    private final long chunkMs;
    /** The format written: VERSION, or 2 as 1.1.15 wrote it (for the tests of the replay of such recordings). */
    private final int version;
    /** The open chunk; null: none. Its array is taken again for the next chunk (spare). */
    private Bytes buf, spare;
    private long chunkStart, last;
    private int w, h, tx, ty;
    private boolean foreign;
    /** The open chunk has had no LOOK yet: the first one carries every tile's means. */
    private boolean fresh;
    /** The wall clock when the first chunk began (0: none yet); an event was left out since the last chunk. */
    private long session;
    private boolean lost;
    /** A look behind another app was recorded since the last STATE. */
    private boolean afterForeign;
    /** The looks behind another app, as ranges {from, to} by look number: their pictures' means are never written. */
    private int[] foreignLooks = new int[16];
    private int foreignCount;

    /** The tile tests since the last event: groups by the two looks; tested and outcome per tile (+ the rectangle). */
    private int groups;
    private int[] groupA = new int[8], groupB = new int[8];
    private boolean[][] tested = new boolean[8][], outcome = new boolean[8][], clash = new boolean[8][], multi = new boolean[8][];
    private long[][] coverKey = new long[8][];
    private int lastGroup = -1;
    /** Tests of a tile tested with other covers in this event (multi): group, tile, cover key, outcome. */
    private int byCover;
    private int[] byCoverGroup = new int[16], byCoverTile = new int[16];
    private long[] byCoverKey = new long[16];
    private boolean[] byCoverOutcome = new boolean[16];
    private boolean[] picks = new boolean[16];
    private int pickCount;

    /**
     * @param wallClock the wall clock (System::currentTimeMillis), read when a chunk begins: uptime stops while the
     *                  phone sleeps
     * @param build     the app's version, to tell a self-replay
     */
    public GateRecorder(Sink sink, LongSupplier wallClock, String build) {
        this(sink, wallClock, build, SUB, CHUNK_MS);
    }

    GateRecorder(Sink sink, LongSupplier wallClock, String build, int sub, long chunkMs) {
        this(sink, wallClock, build, sub, chunkMs, VERSION);
    }

    GateRecorder(Sink sink, LongSupplier wallClock, String build, int sub, long chunkMs, int version) {
        this.sink = sink;
        this.wallClock = wallClock;
        this.build = build == null ? "" : build;
        this.sub = sub;
        this.chunkMs = chunkMs;
        this.version = version;
    }

    /** Another app is in front: the looks from now on keep their flags, act and reason only. */
    public void foreign(boolean on) {
        foreign = on;
    }

    @Override
    public int known(int a, int b, int t, long cover) {
        return -1;
    }

    @Override
    public void compared(int a, int b, int t, long cover, boolean differs) {
        int g = lastGroup >= 0 && groupA[lastGroup] == a && groupB[lastGroup] == b ? lastGroup : -1;
        for (int i = 0; g < 0 && i < groups; i++) if (groupA[i] == a && groupB[i] == b) g = i;
        int n = tx * ty + 1;
        if (g < 0) {
            if (groups == groupA.length) {
                groupA = Arrays.copyOf(groupA, groups * 2);
                groupB = Arrays.copyOf(groupB, groups * 2);
                tested = Arrays.copyOf(tested, groups * 2);
                outcome = Arrays.copyOf(outcome, groups * 2);
                clash = Arrays.copyOf(clash, groups * 2);
                multi = Arrays.copyOf(multi, groups * 2);
                coverKey = Arrays.copyOf(coverKey, groups * 2);
            }
            g = groups++;
            groupA[g] = a;
            groupB[g] = b;
            if (tested[g] == null || tested[g].length != n) {
                tested[g] = new boolean[n];
                outcome[g] = new boolean[n];
                clash[g] = new boolean[n];
                multi[g] = new boolean[n];
                coverKey[g] = new long[n];
            }
        }
        lastGroup = g;
        if (t < 0 || t >= tested[g].length) return;
        if (!tested[g][t]) {
            tested[g][t] = true;
            outcome[g][t] = differs;
            coverKey[g][t] = cover;
            return;
        }
        // the same two tiles tested again with other overlay covers: each outcome is kept with its cover
        if (cover != coverKey[g][t] || multi[g][t]) {
            if (!multi[g][t]) {
                multi[g][t] = true;
                byCover(g, t, coverKey[g][t], outcome[g][t]);
            }
            byCover(g, t, cover, differs);
        }
        // to another outcome: not kept for the tile alone (the covers decide)
        if (outcome[g][t] != differs) clash[g][t] = true;
    }

    private void byCover(int g, int t, long cover, boolean differs) {
        for (int i = 0; i < byCover; i++) if (byCoverGroup[i] == g && byCoverTile[i] == t && byCoverKey[i] == cover) return;
        if (byCover == byCoverGroup.length) {
            byCoverGroup = Arrays.copyOf(byCoverGroup, byCover * 2);
            byCoverTile = Arrays.copyOf(byCoverTile, byCover * 2);
            byCoverKey = Arrays.copyOf(byCoverKey, byCover * 2);
            byCoverOutcome = Arrays.copyOf(byCoverOutcome, byCover * 2);
        }
        byCoverGroup[byCover] = g;
        byCoverTile[byCover] = t;
        byCoverKey[byCover] = cover;
        byCoverOutcome[byCover++] = differs;
    }

    /** The Pick One test's answer (FrameGate.pickShown). */
    void pickShown(boolean shown) {
        if (pickCount == picks.length) picks = Arrays.copyOf(picks, pickCount * 2);
        picks[pickCount++] = shown;
    }

    /** Before an event at now: a new chunk when the size changed, the chunk is full or none is open. */
    private boolean begin(long now, int w, int h, int tx, int ty) {
        if (buf != null && (now - chunkStart >= chunkMs || w != this.w || h != this.h)) flush();
        if (buf != null) return false;
        if (tx * ty != this.tx * this.ty) forgetTests();
        this.w = w;
        this.h = h;
        this.tx = tx;
        this.ty = ty;
        buf = spare != null ? spare : new Bytes();
        spare = null;
        buf.size = 0;
        chunkStart = last = now;
        buf.write(MAGIC, 0, 4);
        buf.write(version);
        i64(chunkStart);
        long wall = wallClock.getAsLong();
        if (session == 0) session = Math.max(1, wall);
        i64(wall);
        i32(w);
        i32(h);
        i32(tx);
        i32(ty);
        buf.write(sub);
        str(build);
        fresh = true;
        return true;
    }

    /**
     * Events other than a look go to the open chunk. None open: nothing was looked at yet, or the chunk was flushed
     * (a bug report) and no look came since: the event is left out, and the next STATE says so (lost).
     */
    private boolean event(long now, int type) {
        if (buf == null) {
            forgetTests();
            if (session != 0) lost = true;
            return false;
        }
        buf.write(type);
        v(Math.max(0, now - last));
        last = Math.max(last, now);
        return true;
    }

    private void forgetTests() {
        for (int g = 0; g < groups; g++) {
            Arrays.fill(tested[g], false);
            Arrays.fill(clash[g], false);
            Arrays.fill(multi[g], false);
        }
        groups = 0;
        lastGroup = -1;
        byCover = 0;
        pickCount = 0;
    }

    /** The tile tests and Pick One answers since the last event, numbered back from look id. */
    private void tests(int id) {
        int kept = 0;
        int[] index = new int[groups];
        for (int g = 0; g < groups; g++) index[g] = groupA[g] <= id && groupB[g] <= id ? kept++ : -1;
        v(kept);
        for (int g = 0; g < groups; g++) {
            if (index[g] < 0) continue;
            v(id - groupA[g]);
            v(id - groupB[g]);
            boolean[] t = tested[g], c = clash[g];
            int acc = 0, n = 0;
            for (int i = 0; i < t.length; i++) {
                acc = acc << 1 | (t[i] && !c[i] ? 1 : 0);
                if (++n == 8) {
                    buf.write(acc);
                    acc = n = 0;
                }
            }
            if (n > 0) buf.write(acc << (8 - n));
            acc = n = 0;
            for (int i = 0; i < t.length; i++) {
                if (!t[i] || c[i]) continue;
                acc = acc << 1 | (outcome[g][i] ? 1 : 0);
                if (++n == 8) {
                    buf.write(acc);
                    acc = n = 0;
                }
            }
            if (n > 0) buf.write(acc << (8 - n));
        }
        if (version >= 3) {
            int count = 0;
            for (int i = 0; i < byCover; i++) if (index[byCoverGroup[i]] >= 0) count++;
            v(count);
            for (int i = 0; i < byCover; i++) {
                if (index[byCoverGroup[i]] < 0) continue;
                v(index[byCoverGroup[i]]);
                v(byCoverTile[i]);
                i64(byCoverKey[i]);
                buf.write(byCoverOutcome[i] ? 1 : 0);
            }
        }
        v(pickCount);
        bits(picks, pickCount);
        forgetTests();
    }

    /**
     * At the start of a look, before the gate changes anything (FrameGate.look): opens the chunk the look goes to, and
     * writes the gate's state when the chunk is new or the looks before were behind another app.
     */
    void before(long now, int w, int h, int tx, int ty, FrameGate gate) {
        boolean opened = begin(now, w, h, tx, ty);
        // behind another app the state waits for the game's first look (the replay does not replay those looks)
        if (version >= 3 && !foreign && (opened || afterForeign)) state(now, gate);
    }

    private void state(long now, FrameGate gate) {
        GateState.Out o = new GateState.Out(sub, this::isForeign);
        gate.saveState(o);
        event(now, STATE);
        v(session);
        buf.write(lost ? 1 : 0);
        v(o.core.size);
        buf.write(o.core.a, 0, o.core.size);
        v(o.means.size);
        buf.write(o.means.a, 0, o.means.size);
        lost = afterForeign = false;
    }

    /** The look was behind another app. */
    boolean isForeign(int look) {
        for (int i = foreignCount - 2; i >= 0; i -= 2) if (look >= foreignLooks[i] && look <= foreignLooks[i + 1]) return true;
        return false;
    }

    private void foreignLook(int id) {
        if (foreignCount > 0 && foreignLooks[foreignCount - 1] == id - 1) {
            foreignLooks[foreignCount - 1] = id;
            return;
        }
        if (foreignCount == foreignLooks.length) foreignLooks = Arrays.copyOf(foreignLooks, foreignCount * 2);
        foreignLooks[foreignCount++] = id;
        foreignLooks[foreignCount++] = id;
    }

    /**
     * @param id     the look's number (FrameGate.lookId)
     * @param first  the gate's first look at this size: nothing moved, every tile's means follow
     * @param pixels the gate's thinned picture of the frame (cols x rows), means are taken from it
     */
    void look(long now, int id, int w, int h, int tx, int ty, int cols, int rows, boolean eager, boolean every, boolean auto, boolean first,
              boolean[] moved, int[] pixels, boolean[] cover, int act, String reason) {
        begin(now, w, h, tx, ty);
        event(now, LOOK);
        int flags = (eager ? EAGER : 0) | (every ? EVERY : 0) | (auto ? AUTO : 0);
        if (foreign) {
            // another app's screen: not even its tile tests
            forgetTests();
            foreignLook(id);
            afterForeign = true;
            buf.write(flags | FOREIGN);
        } else {
            boolean full = fresh || first;
            fresh = false;
            buf.write(flags | (cover != null ? COVER : 0) | (full ? FULL : 0));
            tests(id);
            bits(moved, moved.length);
            for (int t = 0; t < tx * ty; t++) if (full || moved[t]) means(pixels, cols, rows, t % tx, t / tx);
            if (cover != null) {
                v(cover.length);
                bits(cover, cover.length);
            }
        }
        buf.write(act);
        str(reason);
    }

    /** Tile (i, j)'s block means, block rows first: as GateReplay draws them back (block()). */
    private void means(int[] px, int cols, int rows, int i, int j) {
        int x0 = i * FrameGate.TILE / FrameGate.STEP_X, x1 = Math.min(cols, x0 + FrameGate.TILE / FrameGate.STEP_X);
        int y0 = j * FrameGate.TILE / FrameGate.STEP_Y, y1 = Math.min(rows, y0 + FrameGate.TILE / FrameGate.STEP_Y);
        if (sums.length < 4 * sub * sub) sums = new int[4 * sub * sub];
        means(px, cols, x0, x1, y0, y1, sub, blocks(Math.max(1, x1 - x0)), blocks(Math.max(1, y1 - y0)), sums, buf);
    }

    /** Tile (i, j)'s block means (k x k, block rows first) into out; sums: at least 4 k k ints, a scratch array. */
    static void means(int[] px, int cols, int rows, int i, int j, int k, int[] sums, Bytes out) {
        int x0 = i * FrameGate.TILE / FrameGate.STEP_X, x1 = Math.min(cols, x0 + FrameGate.TILE / FrameGate.STEP_X);
        int y0 = j * FrameGate.TILE / FrameGate.STEP_Y, y1 = Math.min(rows, y0 + FrameGate.TILE / FrameGate.STEP_Y);
        int[] bx = new int[Math.max(1, x1 - x0)], by = new int[Math.max(1, y1 - y0)];
        for (int l = 0; l < bx.length; l++) bx[l] = block(l, bx.length, k);
        for (int l = 0; l < by.length; l++) by[l] = block(l, by.length, k);
        means(px, cols, x0, x1, y0, y1, k, bx, by, sums, out);
    }

    private static void means(int[] px, int cols, int x0, int x1, int y0, int y1, int k, int[] bx, int[] by, int[] s, Bytes out) {
        int kk = k * k;
        Arrays.fill(s, 0, 4 * kk, 0);
        // every MEAN_STEP-th pixel of every MEAN_STEP-th row: a quarter of the work for nearly the same means
        for (int y = y0; y < y1; y += MEAN_STEP) {
            int row = by[y - y0] * k;
            for (int o = y * cols + x0, e = y * cols + x1, x = 0; o < e; o += MEAN_STEP, x += MEAN_STEP) {
                int b = (row + bx[x]) << 2, p = px[o];
                s[b] += p >> 16 & 255;
                s[b + 1] += p >> 8 & 255;
                s[b + 2] += p & 255;
                s[b + 3]++;
            }
        }
        for (int b = 0; b < kk; b++) {
            int n = Math.max(1, s[4 * b + 3]);
            out.write(s[4 * b] / n);
            out.write(s[4 * b + 1] / n);
            out.write(s[4 * b + 2] / n);
        }
    }

    static final int MEAN_STEP = 2;
    private int[] sums = new int[64];
    /** block() along a tile side of each length, kept. */
    private final int[][] blockOf = new int[Math.max(FrameGate.TILE / FrameGate.STEP_X, FrameGate.TILE / FrameGate.STEP_Y) + 1][];

    private int[] blocks(int len) {
        int[] b = blockOf[len];
        if (b == null) {
            b = blockOf[len] = new int[len];
            for (int l = 0; l < len; l++) b[l] = block(l, len, sub);
        }
        return b;
    }

    /** The block of a pixel l along a tile side of len pixels cut in k. */
    static int block(int l, int len, int k) {
        return Math.min(k - 1, l * k / len);
    }

    void settled(long now, int id, int act, String reason) {
        if (!event(now, SETTLED)) return;
        tests(id);
        buf.write(act);
        str(reason);
    }

    void done(long now, int id, int need, int[][] focus, int[] level, boolean remember, boolean[] pictures) {
        if (!event(now, DONE)) return;
        tests(id);
        buf.write(need);
        buf.write((remember ? 1 : 0) | (level != null ? 2 : 0) | (focus != null ? 4 : 0) | (pictures != null ? 8 : 0));
        if (level != null) for (int x : level) v(x);
        if (focus != null) {
            v(focus.length);
            for (int[] r : focus) for (int x : r) v(x);
        }
        if (pictures != null) bits(pictures, pictures.length);
    }

    void verdict(long now, boolean made) {
        if (event(now, VERDICT)) buf.write(made ? 1 : 0);
    }

    void simple(long now, int type) {
        event(now, type);
    }

    void brake(long now, long gap) {
        if (event(now, BRAKE)) v(gap);
    }

    /** The open chunk to the sink (the service stops, a report is made). Called on the gate's thread. */
    public void flush() {
        if (buf == null) return;
        byte[] raw = buf.toByteArray();
        long start = wallStart(raw);
        spare = buf;
        buf = null;
        sink.chunk(start, raw);
    }

    /** The wall clock time written in a chunk's header. */
    private static long wallStart(byte[] raw) {
        long x = 0;
        for (int i = 13; i < 21; i++) x = x << 8 | (raw[i] & 255);
        return x;
    }

    private void bits(boolean[] b, int count) {
        int acc = 0, n = 0;
        for (int i = 0; i < count; i++) {
            acc = acc << 1 | (b[i] ? 1 : 0);
            if (++n == 8) {
                buf.write(acc);
                acc = n = 0;
            }
        }
        if (n > 0) buf.write(acc << (8 - n));
    }

    private void v(long x) {
        while ((x & ~0x7FL) != 0) {
            buf.write((int) (x & 0x7F) | 0x80);
            x >>>= 7;
        }
        buf.write((int) x);
    }

    private void i32(int x) {
        for (int s = 24; s >= 0; s -= 8) buf.write(x >> s & 255);
    }

    private void i64(long x) {
        for (int s = 56; s >= 0; s -= 8) buf.write((int) (x >> s & 255));
    }

    private void str(String s) {
        byte[] b = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
        v(b.length);
        buf.write(b, 0, b.length);
    }

    /** A growing byte array without ByteArrayOutputStream's locking (one thread writes). */
    static final class Bytes {
        byte[] a = new byte[1 << 16];
        int size;

        void write(int b) {
            if (size == a.length) a = Arrays.copyOf(a, a.length * 2);
            a[size++] = (byte) b;
        }

        void write(byte[] b, int off, int len) {
            if (size + len > a.length) a = Arrays.copyOf(a, Math.max(a.length * 2, size + len));
            System.arraycopy(b, off, a, size, len);
            size += len;
        }

        byte[] toByteArray() {
            return Arrays.copyOf(a, size);
        }
    }

    // ---- reading (GateReplay) ----

    /** A chunk's events in order, read back. */
    static final class Reader {
        final DataInputStream in;
        final int version;
        final long startUptime, startEpoch;
        final int w, h, tx, ty, sub;
        final String build;
        long t;

        Reader(InputStream raw) throws IOException {
            in = new DataInputStream(raw);
            byte[] m = new byte[4];
            in.readFully(m);
            if (m[0] != 'F' || m[1] != 'D' || m[2] != 'G' || m[3] != 'R') throw new IOException("not a gate recording");
            version = in.readUnsignedByte();
            if (version != VERSION && version != 2) throw new IOException("gate recording version " + version);
            startUptime = in.readLong();
            startEpoch = in.readLong();
            w = in.readInt();
            h = in.readInt();
            tx = in.readInt();
            ty = in.readInt();
            sub = in.readUnsignedByte();
            build = str();
            t = startUptime;
        }

        /** The next event's type, its time in t; -1 at the end. */
        int next() throws IOException {
            int type = in.read();
            if (type < 0) return -1;
            t += v();
            return type;
        }

        long v() throws IOException {
            long x = 0;
            for (int s = 0; ; s += 7) {
                int b = in.readUnsignedByte();
                x |= (long) (b & 0x7F) << s;
                if ((b & 0x80) == 0) return x;
            }
        }

        boolean[] bits(int n) throws IOException {
            boolean[] b = new boolean[n];
            int acc = 0;
            for (int i = 0; i < n; i++) {
                if (i % 8 == 0) acc = in.readUnsignedByte();
                b[i] = (acc >> (7 - i % 8) & 1) != 0;
            }
            return b;
        }

        String str() throws IOException {
            byte[] b = new byte[(int) v()];
            in.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        }

        byte[] bytes() throws IOException {
            byte[] b = new byte[(int) v()];
            in.readFully(b);
            return b;
        }

        /**
         * An event's tile tests, numbered from look id, into tests (key(a, b, t) to 0 or 1) and byCover (key(a, b, t)
         * to each cover key's outcome); its Pick One answers.
         */
        boolean[] tests(int id, java.util.Map<Long, Integer> tests, java.util.Map<Long, java.util.Map<Long, Integer>> byCover) throws IOException {
            tests.clear();
            byCover.clear();
            int n = tx * ty + 1;
            int groups = (int) v();
            int[] as = new int[groups], bs = new int[groups];
            for (int g = 0; g < groups; g++) {
                int a = as[g] = id - (int) v(), b = bs[g] = id - (int) v();
                boolean[] tested = bits(n);
                int count = 0;
                for (boolean x : tested) if (x) count++;
                boolean[] out = bits(count);
                for (int i = 0, k = 0; i < n; i++) if (tested[i]) tests.put(key(a, b, i), out[k++] ? 1 : 0);
            }
            if (version >= 3)
                for (long c = v(); c > 0; c--) {
                    int g = (int) v(), t = (int) v();
                    long cover = in.readLong();
                    int outcome = in.readUnsignedByte();
                    byCover.computeIfAbsent(key(as[g], bs[g], t), x -> new java.util.HashMap<>()).put(cover, outcome);
                }
            return bits((int) v());
        }
    }

    /** The key of a tile test of tile t between the pictures of looks a and b. */
    static long key(int a, int b, int t) {
        return ((long) a & 0xFFFFFF) << 40 | ((long) b & 0xFFFFFF) << 16 | (t & 0xFFFF);
    }
}
