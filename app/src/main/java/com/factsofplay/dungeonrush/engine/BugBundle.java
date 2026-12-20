package com.factsofplay.dungeonrush.engine;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The bug report file. Inner zip (encrypted, never seen by anyone but the maintainer): report.json, journal/...,
 * message.txt, photos/NN.jpg, failshots/<t>.jpg, gate/<t>.xz (GateRecorder). Outer file, the one the user saves and attaches to a GitHub issue:
 * a plain zip (GitHub accepts .zip attachments up to 25 MB, not a custom extension) holding README.txt and
 * report.enc ({@link ReportCipher}).
 */
public final class BugBundle {
    private BugBundle() {}

    /** The saved file stays under GitHub's 25 MB attachment limit, whichever way GitHub counts a megabyte. */
    public static final long MAX_BYTES = 24_000_000L;
    public static final String ENCRYPTED = "report.enc", README = "README.txt";

    public static final String README_TEXT =
            "Facts of Dungeon Rush - bug report\n"
                    + "\n"
                    + "report.enc is encrypted for the app's maintainer. Only he can open it, with a private key that\n"
                    + "never leaves his computer. Attach this zip to the GitHub issue as it is; do not unpack it.\n"
                    + "Only the app version, the game version and the phone model are shown in the issue in clear text.\n"
                    + "\n"
                    + "Facts of Dungeon Rush - hata bildirimi\n"
                    + "\n"
                    + "report.enc, uygulamanın geliştiricisi için şifrelidir. Onu yalnız geliştirici açabilir.\n"
                    + "Gereken özel anahtar onun bilgisayarından hiç çıkmaz. Bu zip dosyasını açmadan GitHub\n"
                    + "issue'suna ekleyin. Issue'da yalnız uygulama sürümü, oyun sürümü ve telefon modeli açık görünür.\n";

    /** One file of the inner zip: bytes, or a file read when the zip is written. */
    public static final class Part {
        public final String name;
        final byte[] data;
        final File file;

        private Part(String name, byte[] data, File file) {
            this.name = name;
            this.data = data;
            this.file = file;
        }

        public static Part of(String name, byte[] data) {
            return new Part(name, data, null);
        }

        public static Part of(String name, String text) {
            return new Part(name, text.getBytes(StandardCharsets.UTF_8), null);
        }

        /** Its size before the zip compresses it (a file gone meanwhile: 0). */
        public long bytes() {
            return data != null ? data.length : file != null ? file.length() : 0;
        }

        public static Part of(String name, File file) {
            return new Part(name, null, file);
        }
    }

    /** The inner zip. JPEGs are stored (deflate gains nothing on them), the rest deflated; a file gone is left out. */
    public static void writeInner(List<Part> parts, File out) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out), 1 << 16))) {
            for (Part p : parts) {
                if (p.file != null && !p.file.isFile()) continue;   // pruned by the journal meanwhile
                // JPEGs and xz chunks are compressed already
                boolean stored = p.name.endsWith(".jpg") || p.name.endsWith(".xz");
                z.setLevel(stored ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
                z.putNextEntry(new ZipEntry(p.name));
                if (p.data != null) z.write(p.data);
                else try (InputStream in = new FileInputStream(p.file)) {
                    copy(in, z);
                }
                z.closeEntry();
            }
        }
    }

    /** The outer zip: README.txt and the inner zip encrypted as report.enc. */
    public static void writeOuter(File inner, PublicKey key, File out) throws IOException, GeneralSecurityException {
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out), 1 << 16))) {
            z.putNextEntry(new ZipEntry(README));
            z.write(README_TEXT.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.setLevel(Deflater.NO_COMPRESSION);   // encrypted bytes do not compress
            z.putNextEntry(new ZipEntry(ENCRYPTED));
            try (InputStream in = new FileInputStream(inner)) {
                ReportCipher.encrypt(key, in, z);
            }
            z.closeEntry();
        }
    }

    /** A time for report.json in ISO 8601 with the zone's offset, to the second: "2026-12-15T22:49:46+03:00". */
    public static String isoTime(long epochMs, java.time.ZoneId zone) {
        return java.time.OffsetDateTime.ofInstant(java.time.Instant.ofEpochMilli(epochMs), zone)
                .truncatedTo(java.time.temporal.ChronoUnit.SECONDS).format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    /**
     * What the size-fit drops, oldest first, from the journal's hours ("2026-12-15.21"): each day before the newest
     * as one step ("2026-12-14"), then the newest day hour by hour ("2026-12-15.08"). A journal file belongs to a
     * step when its name starts with the step and a dot.
     */
    public static List<String> dropSteps(java.util.Collection<String> hours) {
        java.util.TreeSet<String> sorted = new java.util.TreeSet<>(hours);
        List<String> out = new ArrayList<>();
        if (sorted.isEmpty()) return out;
        String newestDay = sorted.last().substring(0, 10);
        for (String h : sorted) {
            String day = h.substring(0, 10);
            String step = day.equals(newestDay) ? h : day;
            if (out.isEmpty() || !out.get(out.size() - 1).equals(step)) out.add(step);
        }
        return out;
    }

    /** Builds the file with the given journal steps (oldest first) and the ones left out; returns its size. */
    public interface Builder {
        long build(List<String> kept, List<String> dropped) throws Exception;
    }

    /** What went into the file that fit. */
    public static final class Fit {
        public final List<String> kept, dropped;
        public final long bytes;

        Fit(List<String> kept, List<String> dropped, long bytes) {
            this.kept = kept;
            this.dropped = dropped;
            this.bytes = bytes;
        }
    }

    public static final class TooLargeException extends IOException {
        public final long bytes;

        TooLargeException(long bytes) {
            super("the report is " + bytes + " bytes without any journal, over " + MAX_BYTES);
            this.bytes = bytes;
        }
    }

    /**
     * Builds with every step ({@link #dropSteps}), then without the oldest, and so on until the file is at most
     * maxBytes. Throws TooLargeException when even no journal is too much (the photos alone).
     */
    public static Fit fit(List<String> stepsOldestFirst, long maxBytes, Builder b) throws Exception {
        List<String> kept = new ArrayList<>(stepsOldestFirst), dropped = new ArrayList<>();
        while (true) {
            long size = b.build(new ArrayList<>(kept), new ArrayList<>(dropped));
            if (size <= maxBytes) return new Fit(kept, dropped, size);
            if (kept.isEmpty()) throw new TooLargeException(size);
            dropped.add(kept.remove(0));
        }
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
    }
}
