package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.Test;

/** The app's texts: all 10 languages filled, the same arguments in each, every key the code uses present. */
public class TextsTest {
    @After
    public void english() { T.setLang(T.EN); }

    @Test
    public void everyRowHasTenLanguagesWithTheSameArguments() {
        Pattern ph = Pattern.compile("\\{\\d\\}");
        for (String[] row : Strings.ROWS) {
            assertEquals(row[0], 1 + T.CODES.length, row.length);
            Set<String> en = args(ph, row[1]);
            for (int l = 1; l <= T.CODES.length; l++) {
                assertFalse(row[0] + " " + T.CODES[l - 1] + " empty", row[l].trim().isEmpty());
                assertEquals(row[0] + " " + T.CODES[l - 1], en, args(ph, row[l]));
            }
        }
    }

    private static Set<String> args(Pattern ph, String s) {
        Set<String> out = new TreeSet<>();
        Matcher m = ph.matcher(s);
        while (m.find()) out.add(m.group());
        return out;
    }

    @Test
    public void percentSignWhereEachLanguagePutsIt() {
        assertEquals("39%", T.pct(T.EN, 0.39, 0, false));
        assertEquals("%39", T.pct(T.TR, 0.39, 0, false));
        assertEquals("39 %", T.pct(T.index("fr"), 0.39, 0, false));
        assertEquals("+5.0%", T.pct(T.EN, 0.05, 1, true));
        assertEquals("−2.3%", T.pct(T.EN, -0.023, 1, true));
        assertEquals("+%5.0", T.pct(T.TR, 0.05, 1, true));
        assertEquals("0.0%", T.pct(T.EN, -0.0001, 1, true));   // no sign on a zero
    }

    @Test
    public void messageIsEnglishInTheLogAndHisLanguageOnScreen() {
        T.Msg m = T.m("note.item", T.m("slot.WINGS"), "Onyx Wings Lvl 42");
        T.setLang(T.TR);
        assertEquals("Wing updated: Onyx Wings Lvl 42", m.en());
        assertEquals("Kanat güncellendi: Onyx Wings Lvl 42", m.loc());
        assertEquals("ペットを読み取り：Storm Eye · 装備中 · 変化なし",
                T.m("note.pet.same", T.m("pet.equipped", "Storm Eye")).in(T.index("ja")));
        assertEquals("Win 40.0% → 52.5%", T.m("cape.win", T.p1(0.4), T.p1(0.525)).en());
        assertEquals("Kazanma %40.0 → %52.5", T.m("cape.win", T.p1(0.4), T.p1(0.525)).in(T.TR));
        assertEquals("Weapon +3→+4, Ring +1→+2",
                T.list(java.util.Arrays.asList(T.m("rune.change", T.m("slot.WEAPON"), 3, 4), T.m("rune.change", T.m("slot.RING"), 1, 2))).en());
    }

    @Test
    public void unknownLanguageIsEnglish() {
        assertEquals(T.EN, T.index("xx"));
        T.setLang(99);
        assertEquals(T.EN, T.lang());
    }

    /** Every T key the app's code names is in the table (the generator checks it too; this keeps hand edits honest). */
    @Test
    public void everyKeyInTheCodeExists() throws Exception {
        File root = null;
        for (String c : new String[]{"src/main/java", "dr/proj/app/src/main/java", "../src/main/java"})
            if (new File(c, "com/factsofplay/dungeonrush/engine/T.java").exists()) { root = new File(c); break; }
        if (root == null) return;   // run from somewhere else: the generator's check stands
        Pattern call = Pattern.compile("T\\.(?:t|m|en)\\(\\s*\"([a-z0-9_.]+)\"\\s*[,)]");
        Set<String> missing = new TreeSet<>();
        for (File f : files(root)) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = call.matcher(s);
            while (m.find()) if (!m.group(1).endsWith(".") && !T.has(m.group(1))) missing.add(m.group(1) + " (" + f.getName() + ")");
        }
        assertTrue(missing.toString(), missing.isEmpty());
        for (Slot s : Slot.values()) assertTrue(s.name(), T.has("slot." + s.name()));
    }

    private static java.util.List<File> files(File dir) {
        java.util.List<File> out = new java.util.ArrayList<>();
        File[] fs = dir.listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            if (f.isDirectory()) out.addAll(files(f));
            else if (f.getName().endsWith(".java")) out.add(f);
        }
        return out;
    }
}
