package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 1.1.16: the large texts in memory and in their files (Store's part of them, without Android). */
public class LargeTextsTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** The main preferences as a map; removing can be made to fail. */
    static final class Old implements StorageMove.Source {
        final Map<String, String> values = new LinkedHashMap<>();
        boolean failRemove;
        int removeTries;

        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public void remove(Collection<String> keys) throws IOException {
            removeTries++;
            if (failRemove) throw new IOException("commit false");
            values.keySet().removeAll(keys);
        }
    }

    /**
     * A move that fails is tried on the first use, then only by a flush: a log line or a read does not reread and
     * rewrite the texts holding the locks each time.
     */
    @Test
    public void aFailedMoveIsTriedAgainOnlyByAFlush() throws Exception {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        Old old = new Old();
        old.values.put("log", "a");
        old.failRemove = true;
        LargeTexts t = new LargeTexts(new TextFiles(dir), old, 250);
        assertTrue(t.addLine("log", 10, "b"));
        assertEquals(1, old.removeTries);
        for (int i = 0; i < 5; i++) assertTrue(t.addLine("log", 10, "c" + i));
        assertTrue(t.text("log", 10), t.text("log", 10).endsWith("c0\nb\na"));
        t.history();
        t.markChosen(true);
        assertEquals(1, old.removeTries);
        assertEquals(1, t.flush());
        assertEquals(2, old.removeTries);
        old.failRemove = false;
        assertEquals(0, t.flush());
        assertEquals(3, old.removeTries);
        assertTrue(old.values.isEmpty());
        assertEquals(0, t.flush());
        assertEquals(3, old.removeTries);
        assertTrue(t.takeProblem().startsWith("Large texts not moved yet: "));
    }

    /** A folder that could not be synced goes to the log line with the other problems. */
    @Test
    public void aFolderNotSyncedIsAProblem() throws Exception {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        LargeTexts t = new LargeTexts(new TextFiles(dir, f -> false), new Old(), 250);
        assertTrue(t.addLine("log", 10, "a"));
        assertEquals(1, t.flush());
        assertEquals("Folder not synced to disk: " + dir, t.takeProblem());
        assertNull(t.takeProblem());
    }

    private static String history(int n) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = n; i >= 1; i--) sb.append(i < n ? "," : "").append("{\"t\":").append(i).append(",\"status\":\"SUSPECT\"}");
        return sb.append("]").toString();
    }

    @Test
    public void movesReadsAddsAndWrites() throws Exception {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        Old old = new Old();
        old.values.put("log", "b\na");
        old.values.put("history", history(2));
        LargeTexts t = new LargeTexts(new TextFiles(dir), old, 250);
        assertEquals("b\na", t.text("log", 3));
        assertTrue(old.values.isEmpty());
        assertTrue(t.addLine("log", 3, "c"));
        assertTrue(t.addHistory("{\"t\":3}"));
        t.markChosen(true);
        assertEquals(3, t.history().size());
        assertEquals("R", new org.json.JSONArray(t.historyJson()).getJSONObject(0).getString("chosen"));
        assertTrue(t.found().isEmpty());
        assertEquals(2, t.flush());
        assertEquals(0, t.flush());
        TextFiles files = new TextFiles(dir);
        assertEquals("c\nb\na", files.read("log"));
        assertEquals(3, new org.json.JSONArray(files.read("history")).length());
        NewestFirst frames = t.rolling("ocrFrames", 2);
        frames.replaceNewest("{\"t\":1}");
        t.changed("ocrFrames");
        t.changed("fights");   // never read: nothing waits for it
        assertEquals(1, t.flush());
        assertEquals("{\"t\":1}", files.read("ocrFrames"));
        assertNull(files.read("fights"));
        // the one-time move is told once, for the log; nothing else went wrong
        String told = t.takeProblem();
        assertTrue(told, told.startsWith("Large texts moved to their files: ") && !told.contains(";"));
        assertNull(t.takeProblem());
    }

    /**
     * A history file that cannot be read is not taken for an empty history: found() has nothing while it cannot be
     * read, and no flush writes a one-entry history over its 250 entries. Read again once it can be.
     */
    @Test
    public void aHistoryThatCannotBeReadIsNotOverwritten() throws Exception {
        File dir = tmp.newFolder(StorageLayout.TEXT_DIR);
        TextFiles files = new TextFiles(dir);
        files.write("history", history(250));
        files.write("log", "a");
        File f = new File(dir, StorageLayout.fileName("history")), log = new File(dir, StorageLayout.fileName("log"));
        Assume.assumeTrue("a file mode can keep this user out", f.setReadable(false, false) && !f.canRead());
        log.setReadable(false, false);
        LargeTexts t = new LargeTexts(files, new Old(), 250);
        try {
            assertNull(t.history());
            assertTrue(t.found().isEmpty());
            assertEquals("[]", t.historyJson());
            assertFalse(t.addHistory("{\"t\":251}"));
            t.markChosen(false);
            assertNull(t.rolling("log", 10));
            assertEquals("", t.text("log", 10));
            assertFalse(t.addLine("log", 10, "b"));
            t.changed("log");
            assertEquals(0, t.flush());
            String problem = t.takeProblem();
            assertTrue(problem, problem.startsWith("history.txt not read, kept as it is: "));
            assertFalse(problem, problem.contains("log.txt"));   // the first read failure only
            assertNull(t.takeProblem());
        } finally {
            f.setReadable(true, false);
            log.setReadable(true, false);
        }
        assertEquals(history(250), new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        assertEquals(250, t.history().size());
        assertEquals("a", t.text("log", 10));
        assertTrue(t.addHistory("{\"t\":251}"));
        assertEquals(1, t.flush());
        assertEquals(250, new org.json.JSONArray(files.read("history")).length());
        assertTrue(files.read("history").startsWith("[{\"t\":251}"));
    }

    /**
     * The old keys could not be removed after the texts were copied: the files are used from then on and the next try
     * only removes the keys; a flush in between is not undone.
     */
    @Test
    public void aFailedRemovalDoesNotRevertALaterFlush() throws Exception {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        Old old = new Old();
        old.values.put("fights", "old fight");
        old.failRemove = true;
        LargeTexts t = new LargeTexts(new TextFiles(dir), old, 250);
        assertTrue(t.addLine("fights", 80, "new fight"));
        assertTrue(t.takeProblem().startsWith("Large texts not moved yet: java.io.IOException: commit false"));
        assertEquals(1, t.flush());
        old.failRemove = false;
        // the next process
        LargeTexts next = new LargeTexts(new TextFiles(dir), old, 250);
        assertEquals("new fight\nold fight", next.text("fights", 80));
        assertTrue(old.values.isEmpty());
        assertEquals("new fight\nold fight", new TextFiles(dir).read("fights"));
    }

    /** No file and the old key could not be moved: the old key is read, and the first flush makes the file. */
    @Test
    public void aTextThatCouldNotBeMovedIsReadWhereItWas() throws Exception {
        File notADir = tmp.newFile("texts");
        Old old = new Old();
        old.values.put("log", "a");
        LargeTexts t = new LargeTexts(new TextFiles(notADir), old, 250);
        assertEquals("a", t.text("log", 10));
        assertTrue(t.addLine("log", 10, "b"));
        try {
            t.flush();
            org.junit.Assert.fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("texts"));
        }
        assertEquals("a", old.values.get("log"));
        assertEquals("b\na", t.text("log", 10));
    }

    /**
     * A flush writes outside the lock of the texts in memory: while the disk is slow, a log line, a Pick One and a
     * reader do not wait for it; what came meanwhile waits for the next flush.
     */
    @Test(timeout = 20_000)
    public void aSlowDiskDoesNotHoldUpNewLines() throws Exception {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        TextFiles files = new TextFiles(dir);
        CountDownLatch writing = new CountDownLatch(1), release = new CountDownLatch(1);
        Map<String, String> disk = new LinkedHashMap<>();
        LargeTexts t = new LargeTexts(files, texts -> {
            writing.countDown();
            try {
                if (!release.await(15, TimeUnit.SECONDS)) throw new IOException("never released");
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            disk.putAll(texts);
        }, new Old(), 250);
        t.addLine("log", 10, "a");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Integer> flush = pool.submit(t::flush);
            assertTrue(writing.await(10, TimeUnit.SECONDS));
            // the disk is busy: these return at once (a 20 s timeout fails the test if they wait for it)
            assertTrue(t.addLine("log", 10, "b"));
            assertTrue(t.addHistory("{\"t\":1}"));
            assertEquals("b\na", t.text("log", 10));
            release.countDown();
            assertEquals(1, (int) flush.get(10, TimeUnit.SECONDS));
            assertEquals("a", disk.get("log"));
            release.countDown();
            assertEquals(2, t.flush());
            assertEquals("b\na", disk.get("log"));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
