package com.factsofplay.dungeonrush.engine;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TombstoneTest {
    private static byte[] res(String name) throws Exception {
        try (InputStream in = TombstoneTest.class.getClassLoader().getResourceAsStream(name)) {
            // The phone's crash record is not published; the test that reads it skips without it.
            org.junit.Assume.assumeTrue("missing test resource " + name, in != null);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    /** The XNNPACK crash of 2026-12-10 15:48 (v221, measuring process): what the log line says about it. */
    @Test
    public void readsSignalAddressAndCrashingThread() throws Exception {
        String s = Tombstone.summary(res("crash/xnnpack_bench_1210.tombstone.pb"), 3);
        assertTrue(s, s.startsWith("SIGSEGV (SEGV_ACCERR) at 0x7671400000"));
        assertTrue(s, s.contains("thread ocrbench: libonnxruntime.so +0x9b67a4 <- libonnxruntime.so +0x993d44 <- libonnxruntime.so +0x9cb1ec"));
        assertTrue(s, s.contains("Java_ai_onnxruntime_OrtSession_run"));
    }

    @Test
    public void notATombstone() {
        assertNull(Tombstone.summary(new byte[]{1, 2, 3, 4, 5}, 3));
        assertEquals(null, Tombstone.summary(new byte[0], 3));
        // a wire type protobuf does not use (3, start group), a length past the end, a varint over 64 bits
        assertNull(Tombstone.summary(new byte[]{(10 << 3) | 3}, 3));
        assertNull(Tombstone.summary(new byte[]{(10 << 3) | 2, 50, 1}, 3));
        assertNull(Tombstone.summary(new byte[]{(6 << 3), -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, 1}, 3));
    }

    /** A small protobuf writer for synthetic tombstones (field numbers as in Tombstone's comment). */
    static final class Pb {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        private void varint(long v) {
            while ((v & ~0x7fL) != 0) { out.write((int) ((v & 0x7f) | 0x80)); v >>>= 7; }
            out.write((int) v);
        }

        Pb num(int field, long v) { varint((long) field << 3); varint(v); return this; }

        Pb bytes(int field, byte[] b) { varint((long) field << 3 | 2); varint(b.length); out.write(b, 0, b.length); return this; }

        Pb str(int field, String s) { return bytes(field, s.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

        Pb msg(int field, Pb m) { return bytes(field, m.out.toByteArray()); }

        Pb fixed64(int field, long v) {
            varint((long) field << 3 | 1);
            for (int i = 0; i < 8; i++) out.write((int) (v >>> (8 * i)));
            return this;
        }

        Pb fixed32(int field, int v) {
            varint((long) field << 3 | 5);
            for (int i = 0; i < 4; i++) out.write(v >>> (8 * i));
            return this;
        }

        byte[] bytes() { return out.toByteArray(); }
    }

    static Pb frame(long relPc, String function, long offset, String file) {
        Pb f = new Pb().num(1, relPc);
        if (function != null) f.str(4, function).num(5, offset);
        return f.str(6, file);
    }

    static Pb thread(long id, String name, Pb... frames) {
        Pb t = new Pb().num(1, id).str(2, name);
        for (Pb f : frames) t.msg(4, f);
        return new Pb().num(1, id).msg(2, t);
    }

    /** The crashing thread's first frames, then its first named frame further down; other threads are left out. */
    @Test
    public void syntheticCrashReadsLikeTheLogLine() {
        byte[] b = new Pb()
                .num(6, 4242)
                .fixed64(3, 0x1122334455667788L)   // fields of other wire types are skipped
                .fixed32(4, 7)
                .msg(10, new Pb().str(2, "SIGSEGV").str(4, "SEGV_MAPERR").num(8, 1).num(9, 0xb400007671400010L))
                .str(14, "out of memory")
                .msg(16, thread(17, "main", frame(0x10, "nativePollOnce", 8, "/system/lib64/libandroid_runtime.so")))
                .msg(16, thread(4242, "worker",
                        frame(0x9b67a4, null, 0, "/data/app/base.apk!libonnxruntime.so"),
                        frame(0x993d44, null, 0, "/data/app/base.apk!libonnxruntime.so"),
                        frame(0x1000, null, 0, "/data/app/base.apk!libonnxruntime.so"),
                        frame(0x2000, "Java_run", 36, "/data/app/base.apk!libonnxruntime.so"),
                        frame(0x3000, "art_quick_invoke", 4, "/apex/lib64/libart.so")))
                .bytes();
        assertEquals("SIGSEGV (SEGV_MAPERR) at 0x7671400010, abort: out of memory, thread worker: libonnxruntime.so +0x9b67a4"
                + " <- libonnxruntime.so +0x993d44 <- ... <- libonnxruntime.so Java_run+36", Tombstone.summary(b, 2));
        // all frames fit: no "..." part
        assertTrue(Tombstone.summary(b, 10).endsWith("libonnxruntime.so Java_run+36 <- libart.so art_quick_invoke+4"));
    }

    @Test
    public void signalWithoutCodeOrAddress() {
        byte[] b = new Pb().num(6, 1).msg(10, new Pb().str(2, "SIGABRT")).bytes();
        assertEquals("SIGABRT", Tombstone.summary(b, 3));
    }
}
