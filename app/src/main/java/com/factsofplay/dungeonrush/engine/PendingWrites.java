package com.factsofplay.dungeonrush.engine;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The large texts (StorageLayout.TEXTS) that wait to be written, the newest per key (Store). Before 1.1.16 a Pick One
 * wrote them several times, each time with the whole preferences file. They now wait here and go out together every
 * FLUSH_MS, when the service stops, before a bug report is built and when the app's screen is left. A value given as a
 * supplier is made only when it is written or read. Only the keys given to the constructor may wait: anything else
 * (the build, the last Pick One) is written at once, so a killed process does not lose it.
 */
public final class PendingWrites {
    /** Where a batch is written. */
    public interface Sink {
        /** Keeps the texts for good (written to disk when this returns). */
        void writeAll(Map<String, String> texts) throws java.io.IOException;
    }

    /** How often the service writes what waits. */
    public static final long FLUSH_MS = 45_000;

    private final Map<String, Supplier<String>> values = new LinkedHashMap<>();
    /** Each key's change count: a batch removes only what did not change after it was taken. */
    private final Map<String, Long> versions = new java.util.HashMap<>();
    private final java.util.Set<String> keys;

    /** @param keys the only keys that may wait */
    public PendingWrites(java.util.Collection<String> keys) {
        this.keys = new java.util.HashSet<>(keys);
    }

    public synchronized void put(String key, String value) {
        put(key, () -> value);
    }

    public synchronized void put(String key, Supplier<String> value) {
        if (!keys.contains(key)) throw new IllegalArgumentException(key + " is written at once, it does not wait");
        values.put(key, value);
        versions.merge(key, 1L, Long::sum);
    }

    public synchronized boolean has(String key) {
        return values.containsKey(key);
    }

    /** The value waiting for key, null when none waits. */
    public synchronized String get(String key) {
        Supplier<String> v = values.get(key);
        return v == null ? null : v.get();
    }

    /** Nothing waits for key any more (the value was removed from the preferences). */
    public synchronized void remove(String key) {
        values.remove(key);
        versions.merge(key, 1L, Long::sum);
    }

    public synchronized boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * Everything waiting, made into text, in the order first written. It keeps waiting (get() still answers) until
     * written(batch) is called, so a reader always finds the new value, here or in the preferences.
     */
    public synchronized Batch take() {
        Batch b = new Batch();
        for (Map.Entry<String, Supplier<String>> e : values.entrySet()) {
            b.text.put(e.getKey(), e.getValue().get());
            b.version.put(e.getKey(), versions.get(e.getKey()));
        }
        return b;
    }

    /** The batch is in the preferences: what it wrote waits no more, unless a newer value came meanwhile. */
    public synchronized void written(Batch b) {
        for (Map.Entry<String, Long> e : b.version.entrySet())
            if (e.getValue().equals(versions.get(e.getKey()))) values.remove(e.getKey());
    }

    /**
     * Writes what waits in one batch; returns how many values were written. When the sink fails, everything keeps
     * waiting for the next flush.
     */
    public int flush(Sink sink) throws java.io.IOException {
        Batch b = take();
        if (b.text.isEmpty()) return 0;
        sink.writeAll(b.text);
        written(b);
        return b.text.size();
    }

    /** What take() found: the text by key. */
    public static final class Batch {
        public final Map<String, String> text = new LinkedHashMap<>();
        private final Map<String, Long> version = new LinkedHashMap<>();
    }
}
