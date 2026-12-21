package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 1.1.16: the large texts and the opponent profiles leave the main preferences once, without loss. */
public class StorageMoveTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** Preferences as a map; remove can be made to fail like a process killed before it. */
    static final class Prefs implements StorageMove.Source, StorageMove.Target {
        final Map<String, String> values = new LinkedHashMap<>();
        boolean failRemove, failWrite;

        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public void remove(Collection<String> keys) throws IOException {
            if (failRemove) throw new IOException("killed");
            values.keySet().removeAll(keys);
        }

        @Override
        public void writeAll(Map<String, String> v) throws IOException {
            if (failWrite) throw new IOException("disk full");
            values.putAll(v);
        }

        @Override
        public void delete(Collection<String> keys) {
            values.keySet().removeAll(keys);
        }
    }

    @Test
    public void movesOnlyTheGivenKeysThatHaveAValue() throws IOException {
        Prefs main = new Prefs(), texts = new Prefs();
        main.values.put("build_v1", "{}");
        main.values.put("history", "[1]");
        main.values.put("log", "a\nb");
        List<String> moved = StorageMove.move(main, texts, StorageLayout.TEXTS);
        assertEquals(Arrays.asList("history", "log"), moved);
        assertEquals("{build_v1={}}", main.values.toString());
        assertEquals("{history=[1], log=a\nb}", texts.values.toString());
        // the second start finds nothing to move and changes nothing
        assertTrue(StorageMove.move(main, texts, StorageLayout.TEXTS).isEmpty());
        assertEquals("[1]", texts.get("history"));
    }

    /** Killed after the new copy was written: the next start moves it again, the same text. */
    @Test
    public void aMoveCutShortIsDoneAgain() throws IOException {
        Prefs main = new Prefs(), texts = new Prefs();
        main.values.put("history", "[1]");
        main.failRemove = true;
        try {
            StorageMove.move(main, texts, StorageLayout.TEXTS);
            fail();
        } catch (IOException expected) {
            assertEquals("killed", expected.getMessage());
        }
        assertEquals("[1]", main.get("history"));
        assertEquals("[1]", texts.get("history"));
        main.failRemove = false;
        StorageMove.move(main, texts, StorageLayout.TEXTS);
        assertEquals("{}", main.values.toString());
        assertEquals("[1]", texts.get("history"));
    }

    /** The new copy could not be written: the old one stays where it was. */
    @Test
    public void aFailedWriteKeepsTheOldCopy() {
        Prefs main = new Prefs(), texts = new Prefs();
        main.values.put("log", "a");
        texts.failWrite = true;
        try {
            StorageMove.move(main, texts, StorageLayout.TEXTS);
            fail();
        } catch (IOException expected) {
            assertEquals("disk full", expected.getMessage());
        }
        assertEquals("a", main.get("log"));
    }

    /**
     * The new place already holds the text (written by a flush after a move whose removal failed): it is newer than
     * the old place's and is kept; the old key is only removed.
     */
    @Test
    public void aValueAlreadyInTheNewPlaceIsKept() throws IOException {
        Prefs main = new Prefs(), texts = new Prefs();
        texts.values.put("history", "[2,1]");
        main.values.put("history", "[1]");
        assertEquals(Arrays.asList("history"), StorageMove.move(main, texts, StorageLayout.TEXTS));
        assertEquals("[2,1]", texts.get("history"));
        assertEquals("{}", main.values.toString());
    }

    /** The same through the files: a flush between the failed removal and the retry is not undone by the retry. */
    @Test
    public void aRetryDoesNotPutTheOldTextOverANewerFile() throws IOException {
        TextFiles files = new TextFiles(tmp.newFolder(StorageLayout.TEXT_DIR));
        Prefs main = new Prefs();
        main.values.put("fights", "old fight");
        main.failRemove = true;
        try {
            StorageMove.move(main, files, StorageLayout.TEXTS);
            fail();
        } catch (IOException expected) {
            assertEquals("killed", expected.getMessage());
        }
        PendingWrites pending = new PendingWrites(StorageLayout.TEXTS);
        pending.put("fights", "new fight\nold fight");
        pending.flush(files);
        main.failRemove = false;
        StorageMove.move(main, files, StorageLayout.TEXTS);
        assertEquals("new fight\nold fight", files.read("fights"));
        assertEquals("{}", main.values.toString());
    }

    /**
     * What the new place reads back is not what was written: the old place keeps it, and the copies just written are
     * deleted again, so a retry does not take a wrong copy for the newer value.
     */
    @Test
    public void aValueThatDoesNotReadBackStaysInTheOldPlace() throws IOException {
        Prefs main = new Prefs();
        main.values.put("history", "[1]");
        main.values.put("log", "a\nb");
        Map<String, String> kept = new LinkedHashMap<>();
        StorageMove.Target lossy = new StorageMove.Target() {
            @Override
            public String get(String key) {
                return kept.get(key);
            }

            @Override
            public void writeAll(Map<String, String> v) {
                for (Map.Entry<String, String> e : v.entrySet()) kept.put(e.getKey(), e.getValue().substring(0, 1));
            }

            @Override
            public void delete(Collection<String> keys) {
                kept.keySet().removeAll(keys);
            }
        };
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                StorageMove.move(main, lossy, StorageLayout.TEXTS);
                fail();
            } catch (IOException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().startsWith("history "));
            }
            assertEquals("{history=[1], log=a\nb}", main.values.toString());
            assertTrue(kept.toString(), kept.isEmpty());
        }
    }

    /** The copies cannot be deleted either: the old place still keeps the value, and the delete's error is kept. */
    @Test
    public void aCopyThatCannotBeDeletedIsReported() {
        Prefs main = new Prefs();
        main.values.put("log", "a\nb");
        Map<String, String> kept = new LinkedHashMap<>();
        StorageMove.Target lossy = new StorageMove.Target() {
            @Override
            public String get(String key) {
                return kept.get(key);
            }

            @Override
            public void writeAll(Map<String, String> v) {
                for (Map.Entry<String, String> e : v.entrySet()) kept.put(e.getKey(), e.getValue().substring(0, 1));
            }

            @Override
            public void delete(Collection<String> keys) throws IOException {
                throw new IOException("read-only");
            }
        };
        try {
            StorageMove.move(main, lossy, StorageLayout.TEXTS);
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("log "));
            assertEquals("read-only", expected.getSuppressed()[0].getMessage());
        }
        assertEquals("a\nb", main.get("log"));
    }

    /**
     * Through the files: a text with an unpaired surrogate (UTF-8 writes it as "?") does not read back the same. No
     * file is left, so the next try copies again instead of removing the old key without a check.
     */
    @Test
    public void aTextThatDoesNotReadBackLeavesNoFile() throws IOException {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        TextFiles files = new TextFiles(dir);
        Prefs main = new Prefs();
        String old = "10:00:00  a\uD83Db";
        main.values.put("log", old);
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                StorageMove.move(main, files, StorageLayout.TEXTS);
                fail();
            } catch (IOException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().startsWith("log reads back different"));
            }
            assertEquals(old, main.get("log"));
            assertNull(files.read("log"));
        }
    }
}
