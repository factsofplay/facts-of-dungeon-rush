package com.factsofplay.dungeonrush.engine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Moves stored values from where an older version kept them to their new place (StorageLayout), once. Each value is
 * written to the new place and read back from it before it is removed from the old one, so a process killed in between
 * finds it in both places; a value that reads back different is deleted from the new place again. A value already in
 * the new place is kept there and only removed from the old one: the new place is where every write goes from the
 * first move on, so its value is the same or newer (no older version runs after this one: the version code only
 * rises).
 */
public final class StorageMove {
    /** Where the values were. */
    public interface Source {
        /** The value of key, null when there is none. */
        String get(String key);

        /** Removes the keys for good (written to disk when this returns). */
        void remove(Collection<String> keys) throws IOException;
    }

    /** Where the values go. */
    public interface Target {
        /** The value kept for key, null when there is none. */
        String get(String key) throws IOException;

        /** Keeps the values for good (written to disk when this returns). */
        void writeAll(Map<String, String> values) throws IOException;

        /** Removes the values of the keys for good (written to disk when this returns). */
        void delete(Collection<String> keys) throws IOException;
    }

    private StorageMove() {}

    /** Moves the keys from one place to the other; returns the keys that had a value in the old place. */
    public static List<String> move(Source from, Target to, Collection<String> keys) throws IOException {
        List<String> found = new ArrayList<>();
        Map<String, String> copy = new LinkedHashMap<>();
        for (String k : keys) {
            String v = from.get(k);
            if (v == null) continue;
            found.add(k);
            if (to.get(k) == null) copy.put(k, v);
        }
        if (found.isEmpty()) return found;
        if (!copy.isEmpty()) {
            to.writeAll(copy);
            for (Map.Entry<String, String> e : copy.entrySet())
                if (!e.getValue().equals(to.get(e.getKey()))) throw readsBackDifferent(to, copy, e.getKey());
        }
        from.remove(found);
        return found;
    }

    /**
     * Deletes the copies just written, so the old place stays the only copy: a copy left in the new place would be
     * taken for the newer value by the next try, which would then remove the old one without a check.
     */
    private static IOException readsBackDifferent(Target to, Map<String, String> copy, String key) {
        IOException e = new IOException(key + " reads back different after the move");
        try {
            to.delete(copy.keySet());
        } catch (IOException | RuntimeException d) {
            e.addSuppressed(d);
        }
        return e;
    }
}
