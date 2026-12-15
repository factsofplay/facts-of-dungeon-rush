package com.factsofplay.dungeonrush.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * The bug report's journal: everything the app's rolling logs show (log lines, the raw OCR behind them, pixel
 * evidence, failure screenshots, fights, opponent profiles, crash records) for the last {@link #KEEP_DAYS} days,
 * append-only, so a report carries all of it while the app's own panels keep their short caps.
 *
 * Layout, one directory, one text file an hour: {@code yyyy-MM-dd.HH.jsonl} (one JSON object a line:
 * {@code {"t":ms,"k":kind,...}}), and that hour's binary files next to it as {@code yyyy-MM-dd.HH.<name>} (a failure
 * screenshot {@code 2026-12-15.21.shot-<t>.jpg}). Every name starts with its day and hour, so pruning works on whole
 * days: days older than KEEP_DAYS go, then the oldest day while the total is over {@link #MAX_BYTES}; when today
 * alone is over it, today's oldest hours go (the current hour stays). The hours exist for that last case: a heavy
 * day is cut by the hour, not dropped whole.
 *
 * Callers only queue the line (a string concatenation and a queue insert); one low-priority thread writes it. A line
 * is one unbuffered write, so a killed process loses only what was still queued.
 */
public final class Journal {
    public static final int KEEP_DAYS = 7;
    public static final long MAX_BYTES = 50L * 1024 * 1024;
    static final String TEXT = ".jsonl";

    private final File dir;
    private final ZoneId zone;
    private final LongSupplier clock;
    private final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();
    private final Thread writer;

    // writer thread only
    private String openUnit;
    private OutputStream out;
    private long total = -1;

    public Journal(File dir, ZoneId zone, LongSupplier clock) {
        this.dir = dir;
        this.zone = zone;
        this.clock = clock;
        writer = new Thread(this::run, "journal");
        writer.setDaemon(true);
        writer.setPriority(Thread.MIN_PRIORITY);
        writer.start();
    }

    public File dir() {
        return dir;
    }

    /** One line of the given kind; {@code fields} is the rest of the JSON object ("\"m\":\"...\""), or empty. */
    public void line(String kind, String fields) {
        long t = clock.getAsLong();
        String s = "{\"t\":" + t + ",\"k\":" + quote(kind) + (fields == null || fields.isEmpty() ? "" : "," + fields) + "}\n";
        queue.add(new Line(unit(t), s));
    }

    /** A log line as the app's log shows it. */
    public void log(String msg) {
        line("log", "\"m\":" + quote(msg));
    }

    /** A binary file, saved as {@code <day>.<hour>.<name>}, and a line of the given kind naming it. */
    public void file(String kind, String name, byte[] data, String fields) {
        long t = clock.getAsLong();
        String fileName = unit(t) + "." + name;
        queue.add(new Blob(fileName, data, null));
        line(kind, "\"file\":" + quote(fileName) + (fields == null || fields.isEmpty() ? "" : "," + fields));
    }

    /** A copy of a file the app wrote elsewhere (a crash record), as {@link #file} does with bytes. */
    public void copy(String kind, String name, File source, String fields) {
        long t = clock.getAsLong();
        String fileName = unit(t) + "." + name;
        queue.add(new Blob(fileName, null, source));
        line(kind, "\"file\":" + quote(fileName) + (fields == null || fields.isEmpty() ? "" : "," + fields));
    }

    /** Waits until everything queued before this call is on disk (the bug report reads the files after it). */
    public boolean flush(long timeoutMs) {
        CountDownLatch done = new CountDownLatch(1);
        queue.add(done);
        try {
            return done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The journal's files by hour ("2026-12-15.21"), oldest first (call {@link #flush} before). */
    public TreeMap<String, List<File>> hours() {
        TreeMap<String, List<File>> out = new TreeMap<>();
        File[] all = dir.listFiles(File::isFile);
        if (all == null) return out;
        Arrays.sort(all, (a, b) -> a.getName().compareTo(b.getName()));
        for (File f : all) {
            String u = unitOf(f.getName());
            if (u != null) out.computeIfAbsent(u, k -> new ArrayList<>()).add(f);
        }
        return out;
    }

    /** The day and hour of a time, as file names start: "2026-12-15.21". */
    String unit(long t) {
        java.time.LocalDateTime d = java.time.LocalDateTime.ofInstant(Instant.ofEpochMilli(t), zone);
        return d.toLocalDate() + (d.getHour() < 10 ? ".0" : ".") + d.getHour();
    }

    /** The day and hour a journal file belongs to ("2026-12-15.21"), null for a name that is not one. */
    static String unitOf(String name) {
        if (name.length() < 14 || name.charAt(10) != '.' || name.charAt(13) != '.') return null;
        try {
            LocalDate.parse(name.substring(0, 10));
            int h = Integer.parseInt(name.substring(11, 13));
            return h >= 0 && h < 24 ? name.substring(0, 13) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static final class Line {
        final String unit, text;

        Line(String unit, String text) {
            this.unit = unit;
            this.text = text;
        }
    }

    private static final class Blob {
        final String name;
        final byte[] data;
        final File source;

        Blob(String name, byte[] data, File source) {
            this.name = name;
            this.data = data;
            this.source = source;
        }
    }

    private void run() {
        List<Object> batch = new ArrayList<>();
        while (true) {
            try {
                batch.add(queue.take());
            } catch (InterruptedException e) {
                return;
            }
            queue.drainTo(batch);
            if (total < 0) {
                dir.mkdirs();
                total = sizeOf(dir);
            }
            StringBuilder pending = new StringBuilder();
            String pendingUnit = null;
            for (Object o : batch) {
                if (o instanceof Line) {
                    Line l = (Line) o;
                    if (pendingUnit != null && !pendingUnit.equals(l.unit)) {
                        append(pendingUnit, pending);
                        pending.setLength(0);
                    }
                    pendingUnit = l.unit;
                    pending.append(l.text);
                    continue;
                }
                // a file or a flush: the lines before it go first, in order
                if (pendingUnit != null) append(pendingUnit, pending);
                pending.setLength(0);
                pendingUnit = null;
                if (o instanceof Blob) writeBlob((Blob) o);
                else if (o instanceof CountDownLatch) {
                    closeOut();
                    ((CountDownLatch) o).countDown();
                }
            }
            if (pendingUnit != null) append(pendingUnit, pending);
            batch.clear();
        }
    }

    private void append(String unit, CharSequence text) {
        byte[] b = text.toString().getBytes(StandardCharsets.UTF_8);
        try {
            if (!unit.equals(openUnit) || out == null) {
                closeOut();
                boolean newUnit = !unit.equals(openUnit);
                out = new FileOutputStream(new File(dir, unit + TEXT), true);
                openUnit = unit;
                if (newUnit) prune(unit);
            }
            out.write(b);
            total += b.length;
        } catch (IOException e) {
            closeOut();
        }
        if (total > MAX_BYTES) prune(unit);
    }

    private void writeBlob(Blob b) {
        File f = new File(dir, b.name);
        try (OutputStream o = new FileOutputStream(f)) {
            if (b.data != null) o.write(b.data);
            else try (InputStream in = new java.io.FileInputStream(b.source)) {
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
        } catch (IOException e) {
            f.delete();
            return;
        }
        total += f.length();
        if (total > MAX_BYTES) prune(b.name.substring(0, 13));
    }

    private void closeOut() {
        if (out != null) try {
            out.close();
        } catch (IOException ignored) {
        }
        out = null;
    }

    private void prune(String now) {
        File[] all = dir.listFiles(File::isFile);
        if (all == null) return;
        Map<String, Long> sizes = new TreeMap<>();
        for (File f : all) sizes.put(f.getName(), f.length());
        for (String name : toDelete(sizes, now, KEEP_DAYS, MAX_BYTES)) {
            if (name.equals(openUnit + TEXT)) closeOut();
            new File(dir, name).delete();
        }
        total = sizeOf(dir);
    }

    private static long sizeOf(File dir) {
        long s = 0;
        File[] all = dir.listFiles(File::isFile);
        if (all != null) for (File f : all) s += f.length();
        return s;
    }

    /**
     * The files to delete, by name, {@code now} being the current day and hour ("2026-12-15.21"): every day before
     * {@code today - keepDays + 1} (and any name that is not a journal file), then whole days oldest first while the
     * rest is over maxBytes, then today's hours oldest first, then the current hour's binary files oldest first.
     * The current hour's text is never deleted, nor anything after the current hour (a clock set back).
     */
    public static List<String> toDelete(Map<String, Long> sizes, String now, int keepDays, long maxBytes) {
        List<String> out = new ArrayList<>();
        LocalDate today = LocalDate.parse(now.substring(0, 10));
        LocalDate first = today.minusDays(keepDays - 1);
        TreeMap<String, List<String>> byUnit = new TreeMap<>();
        long total = 0;
        for (Map.Entry<String, Long> e : new TreeMap<>(sizes).entrySet()) {
            String u = unitOf(e.getKey());
            if (u == null || LocalDate.parse(u.substring(0, 10)).isBefore(first)) {
                out.add(e.getKey());
                continue;
            }
            byUnit.computeIfAbsent(u, k -> new ArrayList<>()).add(e.getKey());
            total += e.getValue();
        }
        String todayKey = today.toString();
        // whole days before today
        while (total > maxBytes && !byUnit.isEmpty() && byUnit.firstKey().compareTo(todayKey) < 0) {
            String day = byUnit.firstKey().substring(0, 10);
            while (!byUnit.isEmpty() && byUnit.firstKey().startsWith(day))
                for (String n : byUnit.pollFirstEntry().getValue()) {
                    out.add(n);
                    total -= sizes.get(n);
                }
        }
        // today's hours before the current one
        while (total > maxBytes && !byUnit.isEmpty() && byUnit.firstKey().compareTo(now) < 0)
            for (String n : byUnit.pollFirstEntry().getValue()) {
                out.add(n);
                total -= sizes.get(n);
            }
        List<String> current = byUnit.get(now);
        if (current != null)
            for (String n : current) {
                if (total <= maxBytes) break;
                if (n.equals(now + TEXT)) continue;
                out.add(n);
                total -= sizes.get(n);
            }
        return out;
    }

    /** A JSON string literal. */
    public static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }
}
