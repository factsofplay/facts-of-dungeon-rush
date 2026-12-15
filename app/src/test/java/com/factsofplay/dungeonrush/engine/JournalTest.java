package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The bug report's 7-day journal: lines and files by day, nothing lost within the days kept, pruning by day. */
public class JournalTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static final long DAY = 24L * 3600 * 1000;
    static final long T0 = LocalDate.parse("2026-12-15").atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + 3600_000;

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void linesAndFilesGoToTheirDay() throws Exception {
        AtomicLong now = new AtomicLong(T0);
        File dir = tmp.newFolder("journal");
        Journal j = new Journal(dir, ZoneOffset.UTC, now::get);
        j.log("Pick One: left \"Iron Sword\"\nsecond line");
        j.line("fight", "\"m\":\"won\"");
        j.file("failshot", "shot-1.jpg", new byte[]{1, 2, 3}, "\"frame\":1");
        now.addAndGet(DAY);
        j.line("ocr", null);
        File src = tmp.newFile("exit_1.tombstone.pb");
        Files.write(src.toPath(), new byte[]{9, 9});
        j.copy("crash", "exit_1.tombstone.pb", src, "");
        assertTrue(j.flush(5000));

        String d1 = read(new File(dir, "2026-12-15.01.jsonl"));
        String[] lines = d1.split("\n");
        assertEquals(3, lines.length);
        assertEquals("{\"t\":" + T0 + ",\"k\":\"log\",\"m\":\"Pick One: left \\\"Iron Sword\\\"\\nsecond line\"}", lines[0]);
        assertTrue(lines[1].endsWith(",\"k\":\"fight\",\"m\":\"won\"}"));
        assertTrue(lines[2], lines[2].endsWith(",\"k\":\"failshot\",\"file\":\"2026-12-15.01.shot-1.jpg\",\"frame\":1}"));
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(new File(dir, "2026-12-15.01.shot-1.jpg").toPath()));
        String d2 = read(new File(dir, "2026-12-16.01.jsonl"));
        assertTrue(d2, d2.contains("\"k\":\"ocr\"}") && d2.contains("\"file\":\"2026-12-16.01.exit_1.tombstone.pb\""));
        assertArrayEquals(new byte[]{9, 9}, Files.readAllBytes(new File(dir, "2026-12-16.01.exit_1.tombstone.pb").toPath()));
        now.addAndGet(13 * 3600_000L);
        j.log("afternoon");
        assertTrue(j.flush(5000));

        Map<String, List<File>> hours = j.hours();
        assertEquals(Arrays.asList("2026-12-15.01", "2026-12-16.01", "2026-12-16.14"), new java.util.ArrayList<>(hours.keySet()));
        assertEquals(2, hours.get("2026-12-15.01").size());
        assertEquals(dir, j.dir());
    }

    @Test
    public void manyThreadsLoseNoLine() throws Exception {
        File dir = tmp.newFolder("journal");
        Journal j = new Journal(dir, ZoneOffset.UTC, () -> T0);
        Thread[] ts = new Thread[4];
        for (int k = 0; k < ts.length; k++) {
            final int id = k;
            ts[k] = new Thread(() -> {
                for (int i = 0; i < 2000; i++) j.log(id + ":" + i);
            });
            ts[k].start();
        }
        for (Thread t : ts) t.join();
        assertTrue(j.flush(10000));
        String[] lines = read(new File(dir, "2026-12-15.01.jsonl")).split("\n");
        assertEquals(8000, lines.length);
        // each thread's lines stay in its order
        int[] next = new int[4];
        for (String l : lines) {
            String m = l.substring(l.indexOf("\"m\":\"") + 5, l.lastIndexOf('"'));
            int id = Integer.parseInt(m.split(":")[0]), i = Integer.parseInt(m.split(":")[1]);
            assertEquals(next[id]++, i);
        }
    }

    @Test
    public void oldDaysArePrunedWhenADayStarts() throws Exception {
        File dir = tmp.newFolder("journal");
        for (String d : new String[]{"2026-12-01.10", "2026-12-08.23", "2026-12-09.00", "2026-12-14.12"}) {
            Files.write(new File(dir, d + ".jsonl").toPath(), "{}\n".getBytes(StandardCharsets.UTF_8));
            Files.write(new File(dir, d + ".shot-1.jpg").toPath(), new byte[10]);
        }
        Files.write(new File(dir, "stray.txt").toPath(), new byte[1]);
        Journal j = new Journal(dir, ZoneOffset.UTC, () -> T0);
        j.log("first line of the day");
        assertTrue(j.flush(5000));
        assertEquals(Arrays.asList("2026-12-09.00", "2026-12-14.12", "2026-12-15.01"), new java.util.ArrayList<>(j.hours().keySet()));
        assertFalse(new File(dir, "stray.txt").exists());
    }

    @Test
    public void sizeCapDropsOldestDaysThenTodaysHoursThenPictures() {
        String now = "2026-12-15.21";
        Map<String, Long> s = new HashMap<>();
        s.put("2026-12-13.08.jsonl", 30L);
        s.put("2026-12-13.20.shot-1.jpg", 30L);
        s.put("2026-12-14.10.jsonl", 30L);
        s.put("2026-12-15.09.jsonl", 20L);
        s.put("2026-12-15.09.shot-1.jpg", 20L);
        s.put("2026-12-15.21.jsonl", 40L);
        s.put("2026-12-15.21.shot-2.jpg", 20L);
        s.put("2026-12-15.21.shot-3.jpg", 20L);
        s.put("2026-12-15.22.jsonl", 5L);   // a clock set back: a later hour is not touched
        s.put("2026-12-08.23.jsonl", 1L);   // 8 days old
        s.put("2026-13-40.01.jsonl", 1L);   // not a date
        s.put("2026-12-15.jsonl", 1L);      // no hour
        List<String> always = Arrays.asList("2026-12-08.23.jsonl", "2026-12-15.jsonl", "2026-13-40.01.jsonl");
        assertEquals(always, Journal.toDelete(s, now, 7, 1000));
        List<String> e = new java.util.ArrayList<>(always);
        e.addAll(Arrays.asList("2026-12-13.08.jsonl", "2026-12-13.20.shot-1.jpg"));   // the whole oldest day
        assertEquals(e, Journal.toDelete(s, now, 7, 190));
        e.addAll(Arrays.asList("2026-12-14.10.jsonl", "2026-12-15.09.jsonl", "2026-12-15.09.shot-1.jpg"));
        assertEquals(e, Journal.toDelete(s, now, 7, 85));
        // the current hour alone over the cap: its pictures go oldest first, its text stays
        e.addAll(Arrays.asList("2026-12-15.21.shot-2.jpg", "2026-12-15.21.shot-3.jpg"));
        assertEquals(e, Journal.toDelete(s, now, 7, 10));
    }

    @Test
    public void runningOverTheCapPrunesWhileWriting() throws Exception {
        File dir = tmp.newFolder("journal");
        File old = new File(dir, "2026-12-14.08.shot-1.jpg");
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(old, "rw")) {
            f.setLength(Journal.MAX_BYTES - 100);   // sparse: no disk used
        }
        Journal j = new Journal(dir, ZoneOffset.UTC, () -> T0);
        j.file("failshot", "shot-2.jpg", new byte[500], null);
        assertTrue(j.flush(5000));
        assertFalse(old.exists());
        assertTrue(new File(dir, "2026-12-15.01.shot-2.jpg").exists());
    }

    @Test
    public void dayNamesAndQuoting() {
        assertEquals("2026-12-15.07", Journal.unitOf("2026-12-15.07.jsonl"));
        assertNull(Journal.unitOf("2026-12-15.jsonl.x"));
        assertNull(Journal.unitOf("2026-12-15.24.jsonl"));
        assertNull(Journal.unitOf("notadate!x.07.jsonl"));
        assertEquals("\"a\\u0001\\t\\r\\\\\"", Journal.quote("a\u0001\t\r\\"));
        assertEquals("null", Journal.quote(null));
        Journal j = new Journal(tmp.getRoot(), ZoneId.of("Europe/Istanbul"), () -> T0 - 3600_000 - 1);
        assertEquals("2026-12-15.02", j.unit(T0 - 3600_000 - 1));   // 23:59:59 UTC is 02:59:59 in Istanbul
        assertEquals("2026-12-15.13", j.unit(T0 + 9 * 3600_000L));
    }

    /**
     * What a journal line costs the thread that writes it (CaptureService's OCR and worker threads, the UI thread):
     * the line is built and queued; the disk write happens on the journal's own thread. Prints the measured cost.
     */
    @Test
    public void queueingALineIsCheap() throws Exception {
        File dir = tmp.newFolder("journal");
        Journal j = new Journal(dir, ZoneOffset.UTC, System::currentTimeMillis);
        StringBuilder ocr = new StringBuilder("[");
        for (int i = 0; i < 40; i++) ocr.append(i > 0 ? "," : "").append("\"Damage +12.5%@100,").append(200 + i * 30).append(",420,").append(225 + i * 30).append('"');
        String ocrFields = "\"frame\":1,\"m\":\"Pick One: verdict RIGHT\",\"ocr\":" + ocr.append(']');
        for (int i = 0; i < 2000; i++) j.line("ocr", ocrFields);   // warm-up
        assertTrue(j.flush(10000));
        int n = 20000;
        long[] each = new long[n];
        for (int i = 0; i < n; i++) {
            long a = System.nanoTime();
            if (i % 2 == 0) j.log("Pick One: Iron Sword (Rare, Lv 98) vs Ice Javelin, verdict RIGHT +3.2%");
            else j.line("ocr", ocrFields);
            each[i] = System.nanoTime() - a;
        }
        long q = System.nanoTime();
        assertTrue(j.flush(30000));
        long drain = System.nanoTime() - q;
        long[] sorted = each.clone();
        Arrays.sort(sorted);
        long sum = 0;
        for (long e : each) sum += e;
        long bytes = 0;
        for (List<File> fs : j.hours().values()) for (File f : fs) bytes += f.length();
        System.out.printf("JOURNAL COST: %d lines (%.0f bytes avg), queue call mean %.1f us, median %.1f us, p99 %.1f us, max %.1f us;"
                        + " writer drained the rest in %.1f ms%n", n, bytes / (double) (n + 2000),
                sum / 1e3 / n, sorted[n / 2] / 1e3, sorted[n * 99 / 100] / 1e3, sorted[n - 1] / 1e3, drain / 1e6);
        assertTrue("median queue call " + sorted[n / 2] + " ns", sorted[n / 2] < 200_000);
    }

    @Test
    public void flushTimesOutWhenInterrupted() throws Exception {
        Journal j = new Journal(tmp.newFolder("journal"), ZoneOffset.UTC, () -> T0);
        Thread.currentThread().interrupt();
        assertFalse(j.flush(1000));
        assertTrue(Thread.interrupted());
        TreeMap<String, List<File>> none = new Journal(new File(tmp.getRoot(), "absent/x"), ZoneOffset.UTC, () -> T0).hours();
        assertTrue(none.isEmpty());
    }
}
