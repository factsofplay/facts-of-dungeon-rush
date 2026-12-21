package com.factsofplay.dungeonrush.engine;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The frame gate's state written into its recording (FrameGate.saveState, GateRecorder's STATE event), so that a
 * replay can start in the middle of a session: a report keeps the newest minutes only, the service can start again,
 * and the looks behind another app are not recorded (issue #34: with a cold start, 242 of 2832 acts differed).
 *
 * Two parts. The core: every field; the arrays the gate writes to once each (a second use of the same array is
 * written as a reference, so that what the gate shares stays shared on reading), the others by value; of each picture the look each tile comes from (FrameGate's
 * stamp). The means: the colours of each tile of a picture as SUB x SUB block means (GateRecorder.means), once for a
 * tile of a look; none for a look behind another app. A self-replay compares its own core with the recorded one.
 */
final class GateState {
    private GateState() {}

    /** The looks behind another app, by number: their pictures' means are not written. */
    interface Foreign {
        boolean is(int look);
    }

    static final class Out {
        final GateRecorder.Bytes core = new GateRecorder.Bytes(), means = new GateRecorder.Bytes();
        private final int sub;
        private final Foreign foreign;
        private final IdentityHashMap<Object, Integer> refs = new IdentityHashMap<>();
        private final Set<Long> given = new HashSet<>();
        private int[] sums = new int[0];

        /** @param foreign null: no means at all (the core alone, for a comparison) */
        Out(int sub, Foreign foreign) {
            this.sub = sub;
            this.foreign = foreign;
        }

        /** Null: 0; an array already written: 2 + its number; a new one: 1, and true (its content follows). */
        private boolean open(Object a) {
            if (a == null) {
                v(0);
                return false;
            }
            Integer k = refs.get(a);
            if (k != null) {
                v(k + 2);
                return false;
            }
            refs.put(a, refs.size());
            v(1);
            return true;
        }

        void v(long x) {
            while ((x & ~0x7FL) != 0) {
                core.write((int) (x & 0x7F) | 0x80);
                x >>>= 7;
            }
            core.write((int) x);
        }

        /** A signed number. */
        void z(long x) {
            v(x << 1 ^ x >> 63);
        }

        void flag(boolean b) {
            core.write(b ? 1 : 0);
        }

        void d(double x) {
            z(Double.doubleToLongBits(x));
        }

        /** Null: 0, else 1 and the content follows (arrays the gate never writes to, strings: by value). */
        private boolean present(Object a) {
            v(a == null ? 0 : 1);
            return a != null;
        }

        void s(String x) {
            if (!present(x)) return;
            byte[] b = x.getBytes(StandardCharsets.UTF_8);
            v(b.length);
            core.write(b, 0, b.length);
        }

        void ints(int[] a) {
            if (!open(a)) return;
            v(a.length);
            for (int x : a) z(x);
        }

        void bools(boolean[] a) {
            if (!present(a)) return;
            v(a.length);
            int acc = 0, n = 0;
            for (boolean b : a) {
                acc = acc << 1 | (b ? 1 : 0);
                if (++n == 8) {
                    core.write(acc);
                    acc = n = 0;
                }
            }
            if (n > 0) core.write(acc << (8 - n));
        }

        void rects(int[][] a) {
            if (!present(a)) return;
            v(a.length);
            for (int[] r : a) values(r);
        }

        /** An int array the gate never writes to: by value. */
        void values(int[] a) {
            if (!present(a)) return;
            v(a.length);
            for (int x : a) z(x);
        }

        /** A picture: true when it is new (its tiles follow, tile()). */
        boolean picture(int[] pic) {
            return open(pic);
        }

        /**
         * Tile (i, j), number t, of a picture (cols x rows) whose look is stamp (0 or less: not known): the look in the
         * core; the block means, unless that look's tile was given before or the look was behind another app.
         */
        void tile(int[] pic, int cols, int rows, int i, int j, int t, int stamp) {
            z(stamp);
            if (foreign == null) return;
            if (stamp > 0 && !given.add(GateRecorder.key(stamp, 0, t))) return;
            if (stamp > 0 && foreign.is(stamp)) {
                means.write(0);
                return;
            }
            means.write(1);
            if (sums.length < 4 * sub * sub) sums = new int[4 * sub * sub];
            GateRecorder.means(pic, cols, rows, i, j, sub, sums, means);
        }
    }

    static final class In {
        private final DataInputStream core, means;
        private final int sub;
        private final List<Object> refs = new ArrayList<>();
        private final Map<Long, int[]> given = new HashMap<>();

        In(byte[] core, byte[] means, int sub) {
            this.core = new DataInputStream(new ByteArrayInputStream(core));
            this.means = new DataInputStream(new ByteArrayInputStream(means));
            this.sub = sub;
        }

        /** -1: null; -2: new (read it, then keep()); else an array read before. */
        private int open() throws IOException {
            long k = v();
            if (k == 0) return -1;
            if (k == 1) return -2;
            return (int) (k - 2);
        }

        private <T> T keep(T a) {
            refs.add(a);
            return a;
        }

        @SuppressWarnings("unchecked")
        private <T> T old(int k) {
            return (T) refs.get(k);
        }

        long v() throws IOException {
            long x = 0;
            for (int s = 0; ; s += 7) {
                int b = core.readUnsignedByte();
                x |= (long) (b & 0x7F) << s;
                if ((b & 0x80) == 0) return x;
            }
        }

        long z() throws IOException {
            long x = v();
            return x >>> 1 ^ -(x & 1);
        }

        int i() throws IOException {
            return (int) z();
        }

        boolean flag() throws IOException {
            return core.readUnsignedByte() != 0;
        }

        double d() throws IOException {
            return Double.longBitsToDouble(z());
        }

        String s() throws IOException {
            if (v() == 0) return null;
            byte[] b = new byte[(int) v()];
            core.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        }

        int[] ints() throws IOException {
            int k = open();
            if (k == -1) return null;
            if (k >= 0) return old(k);
            int[] a = keep(new int[(int) v()]);
            for (int x = 0; x < a.length; x++) a[x] = i();
            return a;
        }

        boolean[] bools() throws IOException {
            if (v() == 0) return null;
            boolean[] a = new boolean[(int) v()];
            int acc = 0;
            for (int x = 0; x < a.length; x++) {
                if (x % 8 == 0) acc = core.readUnsignedByte();
                a[x] = (acc >> (7 - x % 8) & 1) != 0;
            }
            return a;
        }

        int[][] rects() throws IOException {
            if (v() == 0) return null;
            int[][] a = new int[(int) v()][];
            for (int x = 0; x < a.length; x++) a[x] = values();
            return a;
        }

        int[] values() throws IOException {
            if (v() == 0) return null;
            int[] a = new int[(int) v()];
            for (int x = 0; x < a.length; x++) a[x] = i();
            return a;
        }

        /** The picture's array: null, one read before (done[0] true), or a new one of size n whose tiles follow. */
        int[] picture(int n, boolean[] done) throws IOException {
            int k = open();
            done[0] = k != -2;
            if (k == -1) return null;
            if (k >= 0) return old(k);
            return keep(new int[n]);
        }

        /** Tile (i, j), number t, of a new picture: drawn in its block means (black when not given); its look. */
        int tile(int[] pic, int cols, int rows, int i, int j, int t) throws IOException {
            int stamp = i();
            int kk = sub * sub;
            int[] block = stamp > 0 ? given.get(GateRecorder.key(stamp, 0, t)) : null;
            if (block == null) {
                block = new int[kk];
                if (means.readUnsignedByte() != 0)
                    for (int b = 0; b < kk; b++) block[b] = means.readUnsignedByte() << 16 | means.readUnsignedByte() << 8 | means.readUnsignedByte();
                if (stamp > 0) given.put(GateRecorder.key(stamp, 0, t), block);
            }
            int perX = FrameGate.TILE / FrameGate.STEP_X, perY = FrameGate.TILE / FrameGate.STEP_Y;
            int x0 = i * perX, x1 = Math.min(cols, x0 + perX), y0 = j * perY, y1 = Math.min(rows, y0 + perY);
            int tw = Math.max(1, x1 - x0), th = Math.max(1, y1 - y0);
            for (int y = y0; y < y1; y++) {
                int row = GateRecorder.block(y - y0, th, sub) * sub;
                for (int x = x0; x < x1; x++) pic[y * cols + x] = block[row + GateRecorder.block(x - x0, tw, sub)];
            }
            return stamp;
        }

        /** The core was read to its end (a state of another layout is not). */
        boolean atEnd() throws IOException {
            return core.available() == 0;
        }
    }
}
