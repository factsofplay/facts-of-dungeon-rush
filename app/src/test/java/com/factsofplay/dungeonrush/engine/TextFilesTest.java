package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 1.1.16: the large texts are kept one a file (StorageLayout.TEXT_DIR), each written whole or not at all. */
public class TextFilesTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void writesReadsAndReplacesWhole() throws IOException {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        TextFiles t = new TextFiles(dir);
        assertNull(t.read("log"));
        t.write("log", "12:00:00  first\nä ğ ş");
        assertEquals("12:00:00  first\nä ğ ş", t.read("log"));
        t.write("log", "");
        assertEquals("", t.read("log"));
        Map<String, String> all = new LinkedHashMap<>();
        all.put("history", "[{\"t\":1}]");
        all.put("fights", "won");
        t.writeAll(all);
        assertEquals("[{\"t\":1}]", t.read("history"));
        assertEquals("won", t.read("fights"));
        // one file a key, no side file left behind
        String[] names = dir.list();
        java.util.Arrays.sort(names);
        assertArrayEquals(new String[]{"fights.txt", "history.txt", "log.txt"}, names);
    }

    /** The folder cannot be made (a file is in its place): the write fails and says so; nothing is read. */
    @Test
    public void aWriteThatCannotHappenFails() throws IOException {
        File notADir = tmp.newFile("texts");
        TextFiles t = new TextFiles(notADir);
        try {
            t.write("log", "x");
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("texts"));
        }
        assertNull(t.read("log"));
        File dir = tmp.newFolder("ok");
        Files.createDirectory(new File(dir, StorageLayout.fileName("log")).toPath());
        assertNull("a folder where the file should be", new TextFiles(dir).read("log"));
    }

    /** A file that is there but cannot be read is an error, not "no text" (a caller would take it for empty). */
    @Test
    public void aFileThatCannotBeReadIsAnError() throws IOException {
        File dir = tmp.newFolder("unreadable");
        TextFiles t = new TextFiles(dir);
        t.write("history", "[1]");
        File f = new File(dir, StorageLayout.fileName("history"));
        org.junit.Assume.assumeTrue("the test runs as a user that a file mode can keep out", f.setReadable(false, false) && !f.canRead());
        try {
            t.read("history");
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("history"));
        } finally {
            f.setReadable(true, false);
        }
        assertEquals("[1]", t.get("history"));
    }

    /** A batch syncs its folder: Linux (Android, the desktop) opens a folder for reading; a missing one is no sync. */
    @Test
    public void aBatchSyncsItsFolder() throws IOException {
        File dir = new File(tmp.getRoot(), "new");
        new TextFiles(dir).writeAll(java.util.Collections.singletonMap("log", "a"));
        assertTrue(dir.isDirectory());
        org.junit.Assume.assumeTrue("folders open for reading here", !System.getProperty("os.name").startsWith("Windows"));
        assertTrue(TextFiles.syncFolder(dir));
        assertTrue(!TextFiles.syncFolder(new File(tmp.getRoot(), "none")));
        assertTrue(!TextFiles.syncFolder(null));
    }

    /** A write that fails after its side file was made leaves no side file behind. */
    @Test
    public void aFailedWriteLeavesNoSideFile() throws IOException {
        File dir = tmp.newFolder("side");
        File inTheWay = new File(dir, StorageLayout.fileName("log"));
        assertTrue(inTheWay.mkdir());
        assertTrue(new File(inTheWay, "x").createNewFile());   // a folder that is not empty: the rename fails
        try {
            new TextFiles(dir).write("log", "a");
            fail();
        } catch (IOException expected) {
            // the rename over a folder
        }
        assertArrayEquals(new String[]{"log.txt"}, dir.list());
    }

    /**
     * The folder above is synced on a process's first batch, even when the texts folder is already there (a move
     * removes the old copy next), and when the folder was just made; later batches sync only the texts folder.
     */
    @Test
    public void theFolderAboveIsSyncedOnTheFirstBatch() throws IOException {
        File dir = tmp.newFolder(StorageLayout.TEXT_DIR);
        java.util.List<File> synced = new java.util.ArrayList<>();
        TextFiles t = new TextFiles(dir, f -> synced.add(f));
        t.writeAll(java.util.Collections.singletonMap("log", "a"));
        t.writeAll(java.util.Collections.singletonMap("log", "b"));
        t.writeAll(java.util.Collections.emptyMap());
        assertEquals(java.util.Arrays.asList(dir, dir.getAbsoluteFile().getParentFile(), dir), synced);
        assertNull(t.takeProblem());
    }

    /** A folder that cannot be synced is told once, as one line for the log; the write itself goes on. */
    @Test
    public void aFolderThatCannotBeSyncedIsToldOnce() throws IOException {
        File dir = new File(tmp.getRoot(), StorageLayout.TEXT_DIR);
        TextFiles t = new TextFiles(dir, f -> false);
        t.writeAll(java.util.Collections.singletonMap("log", "a"));
        t.writeAll(java.util.Collections.singletonMap("log", "b"));
        assertEquals("b", t.read("log"));
        assertEquals("Folder not synced to disk: " + dir, t.takeProblem());
        assertNull(t.takeProblem());
        t.writeAll(java.util.Collections.singletonMap("log", "c"));
        assertNull(t.takeProblem());
    }

    /** Deleting removes the files of the keys; a key without a file is no error. */
    @Test
    public void deletesTheFilesOfTheKeys() throws IOException {
        File dir = tmp.newFolder("del");
        TextFiles t = new TextFiles(dir);
        t.write("log", "a");
        t.write("history", "[]");
        t.delete(java.util.Arrays.asList("log", "fights"));
        assertNull(t.read("log"));
        assertEquals("[]", t.read("history"));
        t.delete(java.util.Collections.singletonList("log"));
        File inTheWay = new File(dir, StorageLayout.fileName("fights"));
        assertTrue(inTheWay.mkdir());
        assertTrue(new File(inTheWay, "x").createNewFile());
        try {
            t.delete(java.util.Collections.singletonList("fights"));
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("fights.txt"));
        }
    }
}
