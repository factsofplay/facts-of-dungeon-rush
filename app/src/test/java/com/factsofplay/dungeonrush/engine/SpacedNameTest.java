package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/**
 * 2026-11-27: names with a space. ML Kit gives words, and the list took the word reaching lowest (like "Ipsy", "jkob":
 * their "y" / "j" hang below the line), the profile the tallest (like "Lorem", "QRS", or "jkob" on another frame), so
 * the list never found one of these players and the other was stored twice. The fixtures carry placeholder names
 * of the same shape (ocr/players.properties); the other tests use invented names.
 */
public class SpacedNameTest {
    /** The words of a fixture, with the descender of y / j / g / p / q pushing the word's box lower (as ML Kit does). */
    static List<PickParser.Box> mlkit(String id) {
        List<PickParser.Box> out = new ArrayList<>();
        for (PickParser.Box b : Fixtures.words(id)) {
            int down = b.text.matches(".*[gjpqy].*") ? Math.max(2, b.h() / 5) : 0;
            out.add(new PickParser.Box(b.text, b.l, b.t, b.r, b.b + down));
        }
        return out;
    }

    @Test
    public void listRows() {
        for (List<PickParser.Box> boxes : Arrays.asList(Fixtures.boxes("list_oppn_20261127"), Fixtures.words("list_oppn_20261127"), mlkit("list_oppn_20261127"))) {
            List<ChallengeParser.Row> rows = ChallengeParser.parse(boxes, 1182);
            assertNotNull(rows);
            List<String> names = new ArrayList<>();
            for (ChallengeParser.Row r : rows) names.add(r.name);
            for (String key : new String[]{"oppn", "oppo", "oppae", "oppaf"})
                assertTrue(names.toString(), names.contains(Fixtures.name(key)));
        }
    }

    @Test
    public void profiles() {
        String[][] cases = {{"profile_oppn_20261127", "oppn"}, {"profile_oppo_20261127", "oppo"}};
        for (String[] c : cases)
            for (List<PickParser.Box> boxes : Arrays.asList(Fixtures.boxes(c[0]), Fixtures.words(c[0]), mlkit(c[0])))
                assertEquals(c[0], Fixtures.name(c[1]), ProfileParser.parse(boxes, 1182, 2576).name);
    }

    @Test
    public void storedHalvesMatchTheWholeName() {
        // what was stored before the fix: one word, at the same power
        java.util.Map<String, Double> stored = new java.util.HashMap<>();
        stored.put("qrs", 3.61e12);
        stored.put("jkob", 3.61e12);
        assertTrue(NameMatch.same("QRS jkob", "jkob"));
        assertTrue(NameMatch.same("Lorem Ipsy", "Lorem"));
        assertFalse(NameMatch.same("QRS", "jkob"));
        // a new whole reading is filed under its own name, the halves go as duplicates
        assertEquals("qrs jkob", NameMatch.resolve("qrs jkob", 3.61e12, stored));
        java.util.Map<String, double[]> all = new java.util.HashMap<>();
        all.put("qrs", new double[]{3.61e12, 1});
        all.put("jkob", new double[]{3.61e12, 2});
        all.put("qrs jkob", new double[]{3.61e12, 3});
        assertEquals(new java.util.HashSet<>(Arrays.asList("qrs", "jkob")), NameMatch.duplicates(all));
        // one word on its own is not enough without the same power (find / resolve check it)
        assertNull(NameMatch.find("jkob", 2.0e12, java.util.Collections.singletonMap("qrs jkob", 3.61e12)));
    }

    @Test
    public void fightScreen() {
        List<String> texts = Arrays.asList("mloqr", "Lorem", "Ipsy", "Battle", "in", "Progress");
        assertEquals("Lorem Ipsy", BattleName.find(texts, Arrays.asList("Lorem Ipsy", "kkkk")));
    }
}
