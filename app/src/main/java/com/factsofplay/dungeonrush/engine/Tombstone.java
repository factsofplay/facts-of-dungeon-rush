package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the crash record Android keeps for a native crash (the tombstone, protobuf; Android 12+ hands it to the app
 * through ApplicationExitInfo) into one line for the log: the signal, the address, and the crashing thread's top
 * frames. A native crash throws no Java exception, so this is the closest there is to one. Without debug symbols
 * (onnxruntime's Android library has none) a frame shows as library + offset.
 *
 * Field numbers from Android's system/core/debuggerd/proto/tombstone.proto: Tombstone tid = 6, signal_info = 10,
 * abort_message = 14, threads = 16 (map entry: key 1, value 2); Signal name = 2, code_name = 4, has_fault_address =
 * 8, fault_address = 9; Thread id = 1, name = 2, current_backtrace = 4; BacktraceFrame rel_pc = 1, function_name =
 * 4, function_offset = 5, file_name = 6.
 */
public final class Tombstone {
    private Tombstone() {}

    /** One line, or null when the bytes are not a tombstone that can be read. */
    public static String summary(byte[] b, int frames) {
        try {
            List<Object[]> top = fields(b, 0, b.length);
            long tid = -1;
            String sig = null, code = null, abort = null;
            long fault = 0;
            boolean hasFault = false;
            List<byte[]> threads = new ArrayList<>();
            for (Object[] f : top) {
                int n = (Integer) f[0];
                if (n == 6) tid = (Long) f[1];
                else if (n == 14) abort = str(f[1]);
                else if (n == 16) threads.add((byte[]) f[1]);
                else if (n == 10) {
                    byte[] s = (byte[]) f[1];
                    for (Object[] g : fields(s, 0, s.length)) {
                        int m = (Integer) g[0];
                        if (m == 2) sig = str(g[1]);
                        else if (m == 4) code = str(g[1]);
                        else if (m == 9) {
                            fault = (Long) g[1];
                            hasFault = true;
                        }
                    }
                }
            }
            if (sig == null) return null;
            StringBuilder out = new StringBuilder(sig);
            if (code != null && !code.isEmpty()) out.append(" (").append(code).append(')');
            if (hasFault) out.append(" at 0x").append(Long.toHexString(fault & 0x00ffffffffffffffL));
            if (abort != null && !abort.isEmpty()) out.append(", abort: ").append(abort);
            for (byte[] e : threads) {
                byte[] th = null;
                long key = -1;
                for (Object[] g : fields(e, 0, e.length)) {
                    if ((Integer) g[0] == 1) key = (Long) g[1];
                    else if ((Integer) g[0] == 2) th = (byte[]) g[1];
                }
                if (th == null || key != tid) continue;
                String name = null;
                List<String> st = new ArrayList<>();
                String firstNamed = null;
                for (Object[] g : fields(th, 0, th.length)) {
                    int m = (Integer) g[0];
                    if (m == 2) name = str(g[1]);
                    else if (m == 4) {
                        String fr = frame((byte[]) g[1]);
                        if (st.size() < frames) st.add(fr);
                        else if (firstNamed == null && !fr.contains(" +0x")) firstNamed = fr;   // the first frame with a name
                    }
                }
                out.append(", thread ").append(name);
                if (!st.isEmpty()) out.append(": ").append(String.join(" <- ", st));
                if (firstNamed != null) out.append(" <- ... <- ").append(firstNamed);
            }
            return out.toString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** "libname.so function+off" or "libname.so +0xrelpc". */
    private static String frame(byte[] f) {
        long rel = 0, off = 0;
        String fn = null, file = null;
        for (Object[] g : fields(f, 0, f.length)) {
            int m = (Integer) g[0];
            if (m == 1) rel = (Long) g[1];
            else if (m == 4) fn = str(g[1]);
            else if (m == 5) off = (Long) g[1];
            else if (m == 6) file = str(g[1]);
        }
        String lib = file == null ? "?" : file;
        int bang = lib.lastIndexOf('!');
        int slash = lib.lastIndexOf('/');
        lib = lib.substring(Math.max(bang, slash) + 1);
        return fn != null && !fn.isEmpty() ? lib + " " + fn + "+" + off : lib + " +0x" + Long.toHexString(rel);
    }

    private static String str(Object o) {
        return o instanceof byte[] ? new String((byte[]) o, java.nio.charset.StandardCharsets.UTF_8) : String.valueOf(o);
    }

    /** {field number, Long or byte[]} for each field between from and to. */
    static List<Object[]> fields(byte[] b, int from, int to) {
        List<Object[]> out = new ArrayList<>();
        int[] i = {from};
        while (i[0] < to) {
            long k = varint(b, i);
            int n = (int) (k >>> 3), wt = (int) (k & 7);
            if (wt == 0) out.add(new Object[]{n, varint(b, i)});
            else if (wt == 1) {
                long v = 0;
                for (int j = 7; j >= 0; j--) v = (v << 8) | (b[i[0] + j] & 0xff);
                i[0] += 8;
                out.add(new Object[]{n, v});
            } else if (wt == 5) {
                long v = 0;
                for (int j = 3; j >= 0; j--) v = (v << 8) | (b[i[0] + j] & 0xff);
                i[0] += 4;
                out.add(new Object[]{n, v});
            } else if (wt == 2) {
                int len = (int) varint(b, i);
                if (len < 0 || i[0] + len > to) throw new IllegalArgumentException("bad length");
                byte[] v = new byte[len];
                System.arraycopy(b, i[0], v, 0, len);
                i[0] += len;
                out.add(new Object[]{n, v});
            } else {
                throw new IllegalArgumentException("wire type " + wt);
            }
        }
        return out;
    }

    private static long varint(byte[] b, int[] i) {
        long v = 0;
        int s = 0;
        while (true) {
            int c = b[i[0]++] & 0xff;
            v |= (long) (c & 0x7f) << s;
            if (c < 0x80) return v;
            s += 7;
            if (s > 63) throw new IllegalArgumentException("varint");
        }
    }
}
