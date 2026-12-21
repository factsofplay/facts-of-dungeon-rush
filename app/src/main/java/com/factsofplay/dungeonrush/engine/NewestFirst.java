package com.factsofplay.dungeonrush.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A newest-first list of entries kept to a size, held in memory: the app's log, the OCR behind its lines, the PvP
 * results and the Pick One history (Store). Before 1.1.16 every new entry read the stored text, split it into lines
 * and joined it again, several times a Pick One. The text stays the same as that gave: the new entry, then at most
 * max - 1 of the earlier non-empty lines. An entry with line breaks counts as its non-empty lines from the next entry
 * on, as a reread of the text did. The newest entry can be replaced in place (the OCR of a frame gets one more log
 * line). The text is built only when asked for, and kept until the next change.
 */
public final class NewestFirst {
    private final int max;
    /** The newest entry as given, or null when it is still the first line of the loaded text. */
    private String head;
    /** The earlier entries' non-empty lines, newest first. */
    private final ArrayDeque<String> rest = new ArrayDeque<>();
    private String text, json;

    public NewestFirst(int max) {
        this.max = Math.max(1, max);
    }

    /** The text as it was stored: its non-empty lines are the entries. */
    public synchronized void load(String stored) {
        head = null;
        rest.clear();
        String s = stored == null ? "" : stored;
        for (String line : s.split("\n")) if (!line.isEmpty()) rest.add(line);
        text = s;
        json = null;
    }

    /** Entries one by one, newest first (each without line breaks: a JSON array's elements). */
    public synchronized void loadEntries(List<String> entries) {
        head = null;
        rest.clear();
        for (String e : entries) if (e != null && !e.isEmpty()) rest.add(e);
        text = null;
        json = null;
    }

    /** A new newest entry; the oldest go past max. */
    public synchronized void add(String entry) {
        if (head != null) {
            String[] pieces = head.split("\n");
            for (int i = pieces.length - 1; i >= 0; i--) if (!pieces[i].isEmpty()) rest.addFirst(pieces[i]);
        }
        while (rest.size() > max - 1) rest.removeLast();
        head = entry;
        text = null;
        json = null;
    }

    /** The newest entry (the first line of a loaded text), null when there is none. */
    public synchronized String newest() {
        return head != null ? head : rest.peekFirst();
    }

    /** Puts entry in the newest one's place (a new one when there is none). */
    public synchronized void replaceNewest(String entry) {
        if (head == null && !rest.isEmpty()) rest.removeFirst();
        head = entry;
        text = null;
        json = null;
    }

    public synchronized int size() {
        return (head != null ? 1 : 0) + rest.size();
    }

    /** The entries, newest first. */
    public synchronized List<String> entries() {
        List<String> out = new ArrayList<>(size());
        if (head != null) out.add(head);
        out.addAll(rest);
        return out;
    }

    /** The entries one a line, newest first: the stored text. */
    public synchronized String text() {
        if (text == null) text = join(new StringBuilder(), '\n').toString();
        return text;
    }

    /** The entries as the elements of a JSON array, newest first. */
    public synchronized String jsonArray() {
        if (json == null) json = join(new StringBuilder("["), ',').append(']').toString();
        return json;
    }

    private StringBuilder join(StringBuilder sb, char sep) {
        boolean first = true;
        if (head != null) {
            sb.append(head);
            first = false;
        }
        for (Iterator<String> it = rest.iterator(); it.hasNext(); ) {
            if (!first) sb.append(sep);
            sb.append(it.next());
            first = false;
        }
        return sb;
    }
}
