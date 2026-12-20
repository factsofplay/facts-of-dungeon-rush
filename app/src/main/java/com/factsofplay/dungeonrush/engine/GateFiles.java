package com.factsofplay.dungeonrush.engine;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.tukaani.xz.ArrayCache;
import org.tukaani.xz.BasicArrayCache;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

/**
 * The gate recording's chunks on disk (GateRecorder): one xz file a minute, "<start epoch ms>.xz", the newest KEEP
 * kept. xz and not Deflater: on a sequence built from real report frames (a battle screen with its room animating, a
 * Pick One every 5 s, one minute a chunk) xz with a 1 MB dictionary wrote 55 to 110 KB a minute, Deflater at level 9
 * 80 to 147 KB (issue #32 notes, recording version 1; version 2 writes 0.94 to 1.75 MB a minute, GateRecorder.SUB).
 * The encoder needs about 12 MB with that dictionary, the decoder about 1 MB; the encoder's arrays are taken from
 * CACHE again for the next chunk (soft references: the system may still take them back).
 */
public final class GateFiles implements GateRecorder.Sink {
    /** Chunks kept, one a minute: about twice what a report can take at SUB 4 (REPORT_BUDGET), 11-21 MB on disk. */
    public static final int KEEP = 12;
    public static final String SUFFIX = ".xz";

    private final File dir;
    private final java.util.concurrent.Executor io;

    /** @param io where the chunks are compressed and written, one at a time and in order (not the gate's thread) */
    public GateFiles(File dir, java.util.concurrent.Executor io) {
        this.dir = dir;
        this.io = io;
    }

    @Override
    public void chunk(long startEpochMs, byte[] raw) {
        io.execute(() -> {
            try {
                write(dir, startEpochMs, raw);
            } catch (IOException ignored) {
                // the recording is a diagnostic: a chunk lost is left out of the report
            }
        });
    }

    static void write(File dir, long startEpochMs, byte[] raw) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder " + dir);
        File tmp = new File(dir, startEpochMs + SUFFIX + ".tmp"), out = new File(dir, startEpochMs + SUFFIX);
        try (OutputStream o = new FileOutputStream(tmp)) {
            o.write(compress(raw));
        }
        if (!tmp.renameTo(out)) throw new IOException("cannot rename " + tmp);
        List<File> all = files(dir);
        for (int i = 0; i < all.size() - KEEP; i++) //noinspection ResultOfMethodCallIgnored
            all.get(i).delete();
    }

    /**
     * The most bytes of chunks a bug report takes (the newest ones). A report may be 24 MB (BugBundle.MAX_BYTES) and was
     * about 8.4 MB without them (issue #32's, a 7-day journal); this leaves 5.6 MB for photos (about 7 at
     * PhotoScale's 1920 px). At SUB 4, 0.94-1.75 MB a minute: the last 5.7 to 10.6 minutes.
     */
    public static final long REPORT_BUDGET = 10_000_000L;
    /** Kept free beside the chunks for report.json and at least the newest hours of the journal. */
    static final long REPORT_RESERVE = 4_000_000L;

    /**
     * The bytes the chunks may take in a report whose other fixed parts (message, photos, failshots) take otherBytes:
     * REPORT_BUDGET at most, and never so much that those parts, the chunks and REPORT_RESERVE pass maxBytes.
     */
    public static long reportBudget(long otherBytes, long maxBytes) {
        return Math.max(0, Math.min(REPORT_BUDGET, maxBytes - REPORT_RESERVE - otherBytes));
    }

    /** The chunks a report takes: the newest within a budget; how many older ones were left out. */
    public static final class Selection {
        /** Oldest first. */
        public final List<File> kept;
        public final int dropped;
        public final long bytes;

        Selection(List<File> kept, int dropped, long bytes) {
            this.kept = kept;
            this.dropped = dropped;
            this.bytes = bytes;
        }

        /** The minutes the kept chunks span: from the oldest one's start to the newest one's end (a chunk is a minute at most). */
        public long minutes() {
            if (kept.isEmpty()) return 0;
            return (start(kept.get(kept.size() - 1)) - start(kept.get(0)) + GateRecorder.CHUNK_MS + 59_999) / 60_000;
        }
    }

    /** The newest chunks (oldest first in files) whose sizes add up to at most budget; the older ones are dropped. */
    public static Selection newestWithin(List<File> files, long budget) {
        long bytes = 0;
        int first = files.size();
        while (first > 0 && bytes + files.get(first - 1).length() <= budget) bytes += files.get(--first).length();
        return new Selection(new ArrayList<>(files.subList(first, files.size())), first, bytes);
    }

    /** The encoder's arrays, kept for the next chunk. */
    static final ArrayCache CACHE = new BasicArrayCache();

    public static byte[] compress(byte[] raw) throws IOException {
        LZMA2Options o = new LZMA2Options(6);
        o.setDictSize(1 << 20);
        ByteArrayOutputStream b = new ByteArrayOutputStream(raw.length / 8 + 64);
        try (XZOutputStream x = new XZOutputStream(b, o, CACHE)) {
            x.write(raw);
        }
        return b.toByteArray();
    }

    /**
     * The open chunk of rec written now (a bug report is made while the service runs): rec flushed on the gate's
     * thread, then waited for until this sink's executor has written it.
     *
     * @param gateThread runs on the thread that records (the gate's)
     * @return false when the wait timed out
     */
    public boolean flush(GateRecorder rec, java.util.concurrent.Executor gateThread, long timeoutMs) {
        java.util.concurrent.CountDownLatch written = new java.util.concurrent.CountDownLatch(1);
        try {
            gateThread.execute(() -> {
                rec.flush();
                // after the chunk's own task on the same executor
                io.execute(written::countDown);
            });
            return written.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return false;
        }
    }

    /** A chunk file's events (GateRecorder's format). */
    public static InputStream open(File f) throws IOException {
        return new XZInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16));
    }

    /** The chunks in a folder, oldest first. */
    public static List<File> files(File dir) {
        File[] fs = dir.listFiles((d, n) -> n.endsWith(SUFFIX));
        if (fs == null) return new ArrayList<>();
        Arrays.sort(fs, (a, b) -> Long.compare(start(a), start(b)));
        return new ArrayList<>(Arrays.asList(fs));
    }

    private static long start(File f) {
        try {
            return Long.parseLong(f.getName().substring(0, f.getName().length() - SUFFIX.length()));
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }
}
