package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * 1.1.16: the log, the OCR behind it, the PvP results and the Pick One history are kept in memory (NewestFirst) and
 * give the same text as the reread-and-rewrite of each entry before.
 */
public class NewestFirstTest {
    /** How Store.log, addFight and ocrForLog made the new text before 1.1.16. */
    static String legacyAdd(String old, String entry, int max) {
        StringBuilder sb = new StringBuilder(entry);
        int n = 1;
        for (String line : old.split("\n")) {
            if (line.isEmpty()) continue;
            if (++n > max) break;
            sb.append('\n').append(line);
        }
        return sb.toString();
    }

    /** How ocrForLog replaced the newest entry before 1.1.16. */
    static String legacyReplace(String all, String entry) {
        int nl = all.indexOf('\n');
        String rest = nl < 0 ? "" : all.substring(nl + 1);
        return entry + (rest.isEmpty() ? "" : "\n" + rest);
    }

    static String entry(Random g, int i, boolean breaks) {
        int k = g.nextInt(10);
        if (breaks && k == 0) return "multi " + i + "\nsecond line\n\nfourth";
        if (breaks && k == 1) return "trailing " + i + "\n";
        return "line " + i + " " + Long.toHexString(g.nextLong());
    }

    @Test
    public void addGivesTheSameTextAsTheRewrite() {
        Random g = new Random(1);
        for (int max : new int[]{1, 2, 5, 250}) {
            String stored = "";
            for (int i = 0; i < 40; i++) stored = legacyAdd(stored, entry(g, i, true), max);
            NewestFirst nf = new NewestFirst(max);
            nf.load(stored);
            assertEquals(stored, nf.text());
            String legacy = stored;
            for (int i = 0; i < 600; i++) {
                String e = entry(g, 1000 + i, true);
                legacy = legacyAdd(legacy, e, max);
                nf.add(e);
                assertEquals("max " + max + ", entry " + i, legacy, nf.text());
            }
        }
    }

    @Test
    public void replacingTheNewestGivesTheSameText() {
        Random g = new Random(2);
        String legacy = "";
        NewestFirst nf = new NewestFirst(120);
        nf.load("");
        assertNull(nf.newest());
        for (int i = 0; i < 2000; i++) {
            String e = entry(g, i, false);
            if (g.nextInt(3) == 0 && !legacy.isEmpty()) {
                legacy = legacyReplace(legacy, e);
                nf.replaceNewest(e);
            } else {
                legacy = legacyAdd(legacy, e, 120);
                nf.add(e);
            }
            assertEquals(legacy, nf.text());
            assertEquals(legacy.split("\n")[0], nf.newest());
        }
        // and from a loaded text
        NewestFirst again = new NewestFirst(120);
        again.load(legacy);
        assertEquals(legacy.split("\n")[0], again.newest());
        again.replaceNewest("x");
        assertEquals(legacyReplace(legacy, "x"), again.text());
    }

    /** The history: a JSON array, the new entry and at most max - 1 earlier ones, as the JSONArray rewrite gave. */
    @Test
    public void entriesAsAJsonArray() {
        NewestFirst h = new NewestFirst(3);
        assertEquals("[]", h.jsonArray());
        h.loadEntries(Arrays.asList("{\"a\":2}", "{\"a\":1}"));
        assertEquals("[{\"a\":2},{\"a\":1}]", h.jsonArray());
        h.add("{\"a\":3}");
        h.add("{\"a\":4}");
        assertEquals("[{\"a\":4},{\"a\":3},{\"a\":2}]", h.jsonArray());
        h.replaceNewest("{\"a\":4,\"chosen\":\"R\"}");
        assertEquals("[{\"a\":4,\"chosen\":\"R\"},{\"a\":3},{\"a\":2}]", h.jsonArray());
        assertEquals(3, h.size());
        List<String> want = new ArrayList<>(Arrays.asList("{\"a\":4,\"chosen\":\"R\"}", "{\"a\":3}", "{\"a\":2}"));
        assertEquals(want, h.entries());
        NewestFirst empty = new NewestFirst(3);
        empty.replaceNewest("{}");
        assertEquals("[{}]", empty.jsonArray());
    }
}
