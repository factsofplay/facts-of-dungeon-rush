package com.factsofplay.dungeonrush.engine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The large texts (StorageLayout.TEXTS) in memory and on disk, for Store: the Pick One history (PickHistory) and the
 * rolling texts (the log, the PvP results, the OCR behind the log lines, NewestFirst). Each is read from its file on
 * first use (moved out of the main preferences first, StorageMove) and waits in memory to be written (PendingWrites).
 *
 * <p>Locks: `writing` (one batch on disk at a time) is taken before `state` (the texts in memory), never inside it, and
 * neither calls out to code that takes another lock of the app: a caller may hold its own lock (Store's) or none, and
 * no order of the two can deadlock. A batch is taken from memory, then written with only `writing` held, so the slow
 * part (the files synced to disk) does not hold up a new log line or Pick One.
 *
 * <p>A file that is there but cannot be read is not taken for an empty text: nothing is kept in memory for it, the
 * next use reads it again, and nothing is written over it (what was added in the meantime is not kept).
 */
public final class LargeTexts {
    private final TextFiles files;
    /** Where a batch goes: the files (a test puts a slow disk in between). */
    private final PendingWrites.Sink sink;
    private final StorageMove.Source old;
    private final int historyMax;
    private final PendingWrites pending = new PendingWrites(StorageLayout.TEXTS);
    private final Object writing = new Object(), state = new Object();

    /** The texts left the old place (StorageMove). */
    private volatile boolean moved;
    /**
     * The move was tried on a first use. After a failure only a flush tries again (every PendingWrites.FLUSH_MS):
     * a try rereads and rewrites the texts holding both locks, too slow for every log line.
     */
    private volatile boolean moveTried;
    private final Map<String, NewestFirst> rolling = new HashMap<>();
    private PickHistory history;
    /** What went wrong and was not told yet (takeProblem), the first of each kind. */
    private String problem;
    private boolean readProblemTold, moveProblemTold;

    /**
     * @param files where the texts are kept
     * @param old where an older version kept them (the main preferences)
     * @param historyMax how many Pick Ones the history keeps
     */
    public LargeTexts(TextFiles files, StorageMove.Source old, int historyMax) {
        this(files, files, old, historyMax);
    }

    LargeTexts(TextFiles files, PendingWrites.Sink sink, StorageMove.Source old, int historyMax) {
        this.files = files;
        this.sink = sink;
        this.old = old;
        this.historyMax = historyMax;
    }

    /** A rolling text, read on first use; null while its file cannot be read. */
    public NewestFirst rolling(String key, int max) {
        move(false);
        synchronized (state) {
            return rollingLoaded(key, max);
        }
    }

    /** A rolling text's text: empty when there is none or its file cannot be read. */
    public String text(String key, int max) {
        NewestFirst r = rolling(key, max);
        return r == null ? "" : r.text();
    }

    /** Adds a line to a rolling text and lets it wait to be written; false when its file cannot be read. */
    public boolean addLine(String key, int max, String line) {
        move(false);
        synchronized (state) {
            NewestFirst r = rollingLoaded(key, max);
            if (r == null) return false;
            r.add(line);
            pending.put(key, r::text);
            return true;
        }
    }

    /** The rolling text was changed in place (NewestFirst.replaceNewest): it waits to be written. */
    public void changed(String key) {
        synchronized (state) {
            NewestFirst r = rolling.get(key);
            if (r != null) pending.put(key, r::text);
        }
    }

    /** The Pick One history, read on first use; null while its file cannot be read. */
    public PickHistory history() {
        move(false);
        synchronized (state) {
            return historyLoaded();
        }
    }

    /** A new newest history entry; false when the history cannot be read. */
    public boolean addHistory(String entry) {
        move(false);
        synchronized (state) {
            PickHistory h = historyLoaded();
            if (h == null) return false;
            h.add(entry);
            pending.put("history", h::jsonArray);
            return true;
        }
    }

    /** Notes the side auto-pick tapped on the newest history entry. */
    public void markChosen(boolean right) throws Exception {
        move(false);
        synchronized (state) {
            PickHistory h = historyLoaded();
            if (h != null && h.markChosen(right)) pending.put("history", h::jsonArray);
        }
    }

    /** Recently found items (PickHistory.found), none while the history cannot be read. */
    public List<Strategy.PoolItem> found() {
        PickHistory h = history();
        return h == null ? new ArrayList<>() : h.found();
    }

    /** The history as stored (a JSON array), "[]" while it cannot be read. */
    public String historyJson() {
        PickHistory h = history();
        return h == null ? "[]" : h.jsonArray();
    }

    /**
     * Writes what waits, in one batch; returns how many texts were written. When the write fails everything keeps
     * waiting for the next flush.
     */
    public int flush() throws IOException {
        move(true);
        synchronized (writing) {
            PendingWrites.Batch b = pending.take();
            if (b.text.isEmpty()) return 0;
            sink.writeAll(b.text);
            pending.written(b);
            return b.text.size();
        }
    }

    /**
     * The first read failure, the first failed move and the first folder not synced (TextFiles) not told yet, as one
     * line for the log; null when none.
     */
    public String takeProblem() {
        String synced = files.takeProblem();
        synchronized (state) {
            if (synced != null) tell(synced);
            String p = problem;
            problem = null;
            return p;
        }
    }

    /** A text as stored: its file, or its old place while it could not be moved yet. Holds `state`. */
    private String stored(String key) throws IOException {
        String v = files.read(key);
        return v != null ? v : old.get(key);
    }

    /** Holds `state`. */
    private PickHistory historyLoaded() {
        if (history != null) return history;
        String stored;
        try {
            stored = stored("history");
        } catch (IOException e) {
            readProblem("history", e);
            return null;
        }
        PickHistory h = new PickHistory(historyMax);
        h.load(stored);
        history = h;
        return h;
    }

    /** Holds `state`. */
    private NewestFirst rollingLoaded(String key, int max) {
        NewestFirst r = rolling.get(key);
        if (r != null) return r;
        String stored;
        try {
            stored = stored(key);
        } catch (IOException e) {
            readProblem(key, e);
            return null;
        }
        r = new NewestFirst(max);
        r.load(stored == null ? "" : stored);
        rolling.put(key, r);
        return r;
    }

    /**
     * Takes the texts out of the old place, until it worked once: on the first use, and after a failure on each flush
     * (fromFlush). Holds no lock when called.
     */
    private void move(boolean fromFlush) {
        if (moved || (!fromFlush && moveTried)) return;
        synchronized (writing) {
            synchronized (state) {
                if (moved || (!fromFlush && moveTried)) return;
                moveTried = true;
                try {
                    List<String> keys = StorageMove.move(old, files, StorageLayout.TEXTS);
                    moved = true;
                    // the one-time move leaves a line in the log, so a bug report shows that it ran and what it took
                    if (!keys.isEmpty()) tell("Large texts moved to their files: " + String.join(", ", keys));
                } catch (IOException | RuntimeException e) {
                    // the old place keeps what was not moved, and is read while no file is there; the next flush tries again
                    if (!moveProblemTold) {
                        moveProblemTold = true;
                        tell("Large texts not moved yet: " + e);
                    }
                }
            }
        }
    }

    private void readProblem(String key, IOException e) {
        if (readProblemTold) return;
        readProblemTold = true;
        tell(StorageLayout.fileName(key) + " not read, kept as it is: " + e);
    }

    private void tell(String p) {
        problem = problem == null ? p : problem + "; " + p;
    }
}
