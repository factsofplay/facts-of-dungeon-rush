package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * Every saved game screen must still parse exactly as before (src/test/resources/ocr/expected.tsv:
 * id, result from line boxes, result from ML Kit style word boxes). A new OCR rule that changes any of
 * them fails here instead of in the game. To accept an intended change, update the expected line.
 */
public class ParserSnapshotTest {

    static Map<String, String[]> expected() {
        Map<String, String[]> m = new LinkedHashMap<>();
        for (String l : Fixtures.lines("ocr/expected.tsv")) {
            String[] p = l.split("\t");
            m.put(p[0], new String[]{p[1], p[2]});
        }
        return m;
    }

    @Test
    public void everyFixtureHasAnExpectedResult() {
        Map<String, String[]> exp = expected();
        for (String id : Fixtures.ids()) assertTrue("expected.tsv has no line for " + id, exp.containsKey(id));
    }

    @Test
    public void screensParseAsBefore() throws Exception {
        List<String> diffs = new ArrayList<>();
        for (Map.Entry<String, String[]> e : expected().entrySet()) {
            String id = e.getKey();
            String lines = Fixtures.snapshot(Fixtures.boxes(id));
            String words = Fixtures.snapshot(Fixtures.words(id));
            if (!lines.equals(e.getValue()[0])) diffs.add(id + " (satır)\n  beklenen: " + e.getValue()[0] + "\n  çıkan:    " + lines);
            if (!words.equals(e.getValue()[1])) diffs.add(id + " (kelime)\n  beklenen: " + e.getValue()[1] + "\n  çıkan:    " + words);
        }
        if (System.getProperty("record") != null) {
            StringBuilder out = new StringBuilder();
            for (String id : expected().keySet())
                out.append(id).append('\t').append(Fixtures.snapshot(Fixtures.boxes(id))).append('\t').append(Fixtures.snapshot(Fixtures.words(id))).append('\n');
            java.nio.file.Files.write(java.nio.file.Paths.get(FullSnapshotTest.SRC + "expected.tsv"), out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return;
        }
        assertEquals(String.join("\n", diffs), 0, diffs.size());
    }
}
