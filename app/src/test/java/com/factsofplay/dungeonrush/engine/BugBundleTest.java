package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The bug report file: an encrypted inner zip inside a plain zip GitHub accepts, fitted under 24 MB by dropping old days. */
public class BugBundleTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static Map<String, byte[]> unzip(byte[] zip) throws Exception {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) out.put(e.getName(), readAll(z));
        }
        return out;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        BugBundle.copy(in, b);
        return b.toByteArray();
    }

    @Test
    public void innerAndOuterZips() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        File day = tmp.newFile("2026-12-15.jsonl");
        Files.write(day.toPath(), "{\"t\":1,\"k\":\"log\",\"m\":\"x\"}\n".getBytes(StandardCharsets.UTF_8));
        byte[] jpg = new byte[5000];
        new Random(2).nextBytes(jpg);
        List<BugBundle.Part> parts = Arrays.asList(BugBundle.Part.of("report.json", "{\"format\":1}"),
                BugBundle.Part.of("message.txt", "Kılıç yanlış okundu"), BugBundle.Part.of("photos/01.jpg", jpg),
                BugBundle.Part.of("journal/2026-12-15.jsonl", day), BugBundle.Part.of("journal/gone.jpg", new File(tmp.getRoot(), "gone.jpg")));
        File inner = tmp.newFile("inner.zip"), outer = new File(tmp.getRoot(), "report.zip");
        BugBundle.writeInner(parts, inner);
        BugBundle.writeOuter(inner, kp.getPublic(), outer);

        try (ZipFile z = new ZipFile(outer)) {
            assertEquals(Arrays.asList("README.txt", "report.enc"), names(z));
            String readme = new String(readAll(z.getInputStream(z.getEntry("README.txt"))), StandardCharsets.UTF_8);
            assertTrue(readme.contains("encrypted for the app's maintainer"));
            assertFalse(readme.contains("—"));
            byte[] enc = readAll(z.getInputStream(z.getEntry("report.enc")));
            Map<String, byte[]> in = unzip(ReportCipher.decrypt(kp.getPrivate(), enc));
            assertEquals(Arrays.asList("report.json", "message.txt", "photos/01.jpg", "journal/2026-12-15.jsonl"), new ArrayList<>(in.keySet()));
            assertEquals("Kılıç yanlış okundu", new String(in.get("message.txt"), StandardCharsets.UTF_8));
            assertArrayEquals(jpg, in.get("photos/01.jpg"));
            assertArrayEquals(Files.readAllBytes(day.toPath()), in.get("journal/2026-12-15.jsonl"));
        }
        try (ZipFile z = new ZipFile(inner)) {
            assertEquals(ZipEntry.DEFLATED, z.getEntry("photos/01.jpg").getMethod());
            assertTrue(z.getEntry("photos/01.jpg").getCompressedSize() >= jpg.length);   // stored blocks: not squeezed
        }
    }

    static List<String> names(ZipFile z) {
        List<String> n = new ArrayList<>();
        z.stream().forEach(e -> n.add(e.getName()));
        return n;
    }

    @Test
    public void fitDropsOldestDaysUntilItFits() throws Exception {
        Map<String, Long> size = new LinkedHashMap<>();
        size.put("2026-12-10", 10L);
        size.put("2026-12-11", 10L);
        size.put("2026-12-12", 10L);
        List<String> calls = new ArrayList<>();
        BugBundle.Fit f = BugBundle.fit(new ArrayList<>(size.keySet()), 25, (kept, dropped) -> {
            calls.add(kept + " -" + dropped);
            long s = 5;
            for (String d : kept) s += size.get(d);
            return s;
        });
        assertEquals(Arrays.asList("[2026-12-10, 2026-12-11, 2026-12-12] -[]", "[2026-12-11, 2026-12-12] -[2026-12-10]"), calls);
        assertEquals(Arrays.asList("2026-12-11", "2026-12-12"), f.kept);
        assertEquals(Arrays.asList("2026-12-10"), f.dropped);
        assertEquals(25, f.bytes);

        BugBundle.Fit none = BugBundle.fit(new ArrayList<>(size.keySet()), 6, (kept, dropped) -> 5 + 10L * kept.size());
        assertTrue(none.kept.isEmpty());
        assertEquals(3, none.dropped.size());

        BugBundle.TooLargeException e = assertThrows(BugBundle.TooLargeException.class,
                () -> BugBundle.fit(Arrays.asList("2026-12-12"), 4, (kept, dropped) -> 5));
        assertEquals(5, e.bytes);
    }

    @Test
    public void dropStepsAreOlderDaysThenTheNewestDaysHours() {
        assertEquals(Arrays.asList("2026-12-13", "2026-12-14", "2026-12-15.08", "2026-12-15.21"),
                BugBundle.dropSteps(Arrays.asList("2026-12-15.21", "2026-12-13.01", "2026-12-14.09", "2026-12-14.23", "2026-12-15.08")));
        assertEquals(Arrays.asList("2026-12-15.08"), BugBundle.dropSteps(Arrays.asList("2026-12-15.08")));
        assertTrue(BugBundle.dropSteps(new ArrayList<>()).isEmpty());
    }

    /**
     * End-to-end sample for tools/decrypt_report.py: a report encrypted with the key the app ships, written to
     * build/bugreport-e2e/ with its inner files next to it (expected/), so the tool's output can be compared with them.
     */
    @Test
    public void sampleWithTheShippedKey() throws Exception {
        PublicKey key = ReportCipher.publicKey(new String(Files.readAllBytes(new File("src/main/assets/bugreport_public.pem").toPath()),
                StandardCharsets.US_ASCII));
        File root = new File("build/bugreport-e2e"), expected = new File(root, "expected");
        deleteAll(root);
        assertTrue(expected.mkdirs());
        Random r = new Random(3);
        byte[] big = new byte[3_000_000];   // several 64 KB encryption steps
        r.nextBytes(big);
        byte[] shot = new byte[40_000];
        r.nextBytes(shot);
        StringBuilder day = new StringBuilder();
        for (int i = 0; i < 5000; i++) day.append("{\"t\":").append(1765756800000L + i).append(",\"k\":\"log\",\"m\":\"line ").append(i).append(" ığüşöç\"}\n");
        List<BugBundle.Part> parts = Arrays.asList(
                BugBundle.Part.of("report.json", "{\"format\":1,\"bugReport\":{\"droppedDays\":[]}}"),
                BugBundle.Part.of("message.txt", "Pick One ekranında kılıç yanlış okundu.\n"),
                BugBundle.Part.of("photos/01.jpg", big),
                BugBundle.Part.of("failshots/1765756800000.jpg", shot),
                BugBundle.Part.of("journal/2026-12-15.jsonl", day.toString()));
        for (BugBundle.Part p : parts) {
            File f = new File(expected, p.name);
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), p.data);
        }
        File inner = new File(root, "inner.zip.tmp");
        BugBundle.writeInner(parts, inner);
        File out = new File(root, "factsofplay_bugreport_sample.zip");
        BugBundle.writeOuter(inner, key, out);
        assertTrue(inner.delete());
        assertTrue(out.length() < BugBundle.MAX_BYTES);
    }

    static void deleteAll(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) deleteAll(x);
        f.delete();
    }

    /**
     * Size of one realistic day's journal in the saved file. Prints the numbers; asserts only what the size-fit needs.
     *
     * Assumptions (no journal from a phone exists yet): 3 hours of play; 50 log lines a minute (Store's note: 100 log
     * lines held two minutes of profile reading) = 9,000 lines; every line also writes an OCR line, a new screen's
     * OCR every third line (3,000), taken from the real OCR fixtures (ocr/*.tsv); pixel evidence for every new screen,
     * at the sizes Evidence's own note gives (deflated: about 2.5 KB for a cloak's lines, 10 - 14 KB for two cards),
     * as random base64 (deflated data does not compress again); a failure screenshot every 3 minutes (60) of 60,476
     * random bytes: the mean of the 5 full-screen screenshots in img/ (1182 x 2576) at half size and JPEG quality 60,
     * measured with Pillow, as Store.saveFailShot keeps them.
     */
    @Test
    public void realisticDaySize() throws Exception {
        List<List<String>> screens = new ArrayList<>();
        File[] tsv = new File("src/test/resources/ocr").listFiles((d, n) -> n.endsWith(".tsv"));
        org.junit.Assume.assumeTrue("no OCR fixtures", tsv != null && tsv.length > 0);
        Arrays.sort(tsv);
        for (File f : tsv) {
            List<String> boxes = new ArrayList<>();
            for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String[] c = l.split("\t", 5);
                if (c.length == 5) boxes.add(c[4] + "@" + c[0] + "," + c[1] + "," + c[2] + "," + c[3]);
            }
            screens.add(boxes);
        }
        for (int evidenceBytes : new int[]{2_500, 12_000}) day(screens, evidenceBytes);
    }

    private void day(List<List<String>> screens, int evidenceBytes) throws Exception {
        File dir = tmp.newFolder("journal-" + evidenceBytes);
        long[] now = {JournalTest.T0};
        Journal j = new Journal(dir, ZoneOffset.UTC, () -> now[0]);
        Random r = new Random(6);
        byte[] shot = new byte[60_476], ev = new byte[evidenceBytes];
        int lines = 9000, newScreens = 0, shots = 0;
        for (int i = 0; i < lines; i++) {
            now[0] += 1200;   // 3 hours over 9,000 lines
            String msg = "Pick One: Iron Sword (Rare, Lv " + (80 + r.nextInt(20)) + ") vs Ice Javelin: verdict RIGHT +" + r.nextInt(40) / 10.0 + "%";
            j.log(msg);
            if (i % 3 == 0) {
                List<String> s = screens.get((i / 3) % screens.size());
                StringBuilder a = new StringBuilder("[");
                for (int k = 0; k < s.size(); k++) a.append(k > 0 ? "," : "").append(Journal.quote(s.get(k)));
                j.line("ocr", "\"frame\":" + now[0] + ",\"m\":" + Journal.quote(msg) + ",\"ocr\":" + a.append(']'));
                r.nextBytes(ev);
                j.line("evidence", "\"frame\":" + now[0] + ",\"entry\":" + now[0] + ",\"pixels\":[{\"by\":\"CardReader\",\"bits\":\""
                        + java.util.Base64.getEncoder().encodeToString(ev) + "\"}]");
                newScreens++;
            } else j.line("ocr", "\"frame\":" + now[0] + ",\"m\":" + Journal.quote(msg));
            if (i % 150 == 0) {
                r.nextBytes(shot);
                j.file("failshot", "shot-" + now[0] + ".jpg", shot.clone(), "\"frame\":" + now[0]);
                shots++;
            }
        }
        assertTrue(j.flush(30000));
        java.util.TreeMap<String, List<File>> hours = j.hours();
        long raw = 0;
        for (List<File> fs : hours.values()) for (File f : fs) raw += f.length();
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        PublicKey key = g.generateKeyPair().getPublic();
        File inner = new File(tmp.getRoot(), "inner-" + evidenceBytes + ".zip"), outer = new File(tmp.getRoot(), "day-" + evidenceBytes + ".zip");
        long t0 = System.nanoTime();
        int[] builds = {0};
        // as BugReport.build does it, without report.json, message and photos
        BugBundle.Fit fit = BugBundle.fit(BugBundle.dropSteps(hours.keySet()), BugBundle.MAX_BYTES, (kept, dropped) -> {
            builds[0]++;
            List<BugBundle.Part> parts = new ArrayList<>();
            for (Map.Entry<String, List<File>> h : hours.entrySet())
                if (kept.contains(h.getKey()) || kept.contains(h.getKey().substring(0, 10)))
                    for (File f : h.getValue()) parts.add(BugBundle.Part.of("journal/" + f.getName(), f));
            BugBundle.writeInner(parts, inner);
            BugBundle.writeOuter(inner, key, outer);
            return outer.length();
        });
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.printf("DAY SIZE: %d log lines, %d new screens with %d bytes of evidence each (%d base64 chars), %d failure"
                        + " screenshots of 60476 bytes: journal %.2f MB on disk after its 50 MB cap (%d hour files left; 01:00 to 04:00 spans 4), saved file"
                        + " %.2f MB with hours %s, left out %s, %d build(s) in %d ms on this PC%n",
                lines, newScreens, evidenceBytes, (evidenceBytes + 2) / 3 * 4, shots, raw / 1e6, hours.size(),
                fit.bytes / 1e6, fit.kept, fit.dropped, builds[0], ms);
        assertTrue(raw <= Journal.MAX_BYTES);
        assertFalse(fit.kept.isEmpty());
    }

    /** Install and update times in report.json: ISO 8601 with the phone's offset (a reinstall wipes the journal). */
    @Test
    public void isoTimeWithOffset() {
        long t = 1797364186379L;
        assertEquals("2026-12-15T22:49:46+03:00", BugBundle.isoTime(t, java.time.ZoneId.of("Europe/Istanbul")));
        assertEquals("2026-12-15T19:49:46Z", BugBundle.isoTime(t, ZoneOffset.UTC));
    }
}
