package com.factsofplay.dungeonrush.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;

/**
 * Texts kept one a file in a folder (StorageLayout.TEXT_DIR). A write goes to a side file, is synced and then moved
 * over the old one, so a process killed while writing leaves the old text or the new one, never half of it. After a
 * batch (writeAll) the folder is synced too, so the new names survive a power cut.
 */
public final class TextFiles implements PendingWrites.Sink, StorageMove.Target {
    private final File dir;
    /** Syncs a folder (syncFolder; a test puts a failing one in). */
    private final java.util.function.Predicate<File> syncFolder;
    /** The folder above was synced in this process (writeAll). */
    private volatile boolean parentSynced;
    private String syncProblem;
    private boolean syncProblemTold;

    public TextFiles(File dir) {
        this(dir, TextFiles::syncFolder);
    }

    TextFiles(File dir, java.util.function.Predicate<File> syncFolder) {
        this.dir = dir;
        this.syncFolder = syncFolder;
    }

    /**
     * The text kept for key, null when there is no file for it.
     * @throws IOException the file is there but could not be read: not the same as no text
     */
    public String read(String key) throws IOException {
        File f = new File(dir, StorageLayout.fileName(key));
        if (!f.isFile()) return null;
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Override
    public String get(String key) throws IOException {
        return read(key);
    }

    /** Writes one text; a write that fails leaves no side file behind. */
    public void write(String key, String text) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder " + dir);
        File f = new File(dir, StorageLayout.fileName(key)), tmp = new File(dir, StorageLayout.fileName(key) + ".tmp");
        boolean done = false;
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            done = true;
        } finally {
            if (!done) tmp.delete();
        }
    }

    /**
     * Writes each text, then syncs the folder (the renames) and the folder above it (the folder's own name): on the
     * first batch of a process and when the folder was just made, so a move (StorageMove) that removes the old copy
     * next never relies on a folder name still in the disk cache.
     */
    @Override
    public void writeAll(Map<String, String> texts) throws IOException {
        boolean newFolder = !dir.isDirectory();
        for (Map.Entry<String, String> e : texts.entrySet()) write(e.getKey(), e.getValue());
        if (texts.isEmpty()) return;
        synced(dir);
        if (newFolder || !parentSynced) parentSynced = synced(dir.getAbsoluteFile().getParentFile());
    }

    /** Deletes the files of the keys, then syncs the folder. */
    @Override
    public void delete(java.util.Collection<String> keys) throws IOException {
        boolean any = false;
        for (String k : keys) {
            File f = new File(dir, StorageLayout.fileName(k));
            if (!f.exists()) continue;
            if (!f.delete()) throw new IOException("not deleted: " + f);
            any = true;
        }
        if (any) synced(dir);
    }

    /** The first folder that could not be synced, as one line for the log, once; null when none. */
    public synchronized String takeProblem() {
        String p = syncProblem;
        syncProblem = null;
        return p;
    }

    private boolean synced(File folder) {
        if (syncFolder.test(folder)) return true;
        synchronized (this) {
            if (!syncProblemTold) {
                syncProblemTold = true;
                syncProblem = "Folder not synced to disk: " + folder;
            }
        }
        return false;
    }

    /**
     * Syncs a folder's entries to disk. Best effort: Linux (Android, the desktop) opens a folder for reading and syncs
     * it; a platform that refuses to open a folder (Windows) is left as it is.
     * @return whether the folder was synced
     */
    static boolean syncFolder(File folder) {
        if (folder == null) return false;
        try (FileChannel ch = FileChannel.open(folder.toPath(), StandardOpenOption.READ)) {
            ch.force(true);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
