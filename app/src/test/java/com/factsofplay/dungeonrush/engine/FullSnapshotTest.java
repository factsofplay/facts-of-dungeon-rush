package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

import org.junit.Test;

/**
 * The safety net (2026-11-28, before the OCR rework): every fixture screen (all of ocr/*.tsv, not only index.txt), run
 * through every parser (Pick One, item / pet popups, enchant, profile, opponent list, clan war list, his item and pet
 * popups, my item popups over my profile, forge, mastery), as lines and as ML Kit words, must give what ocr/expected_all.tsv says. A change in reading
 * shows here as a diff. After a game update: add the new screens and look at what changed.
 *
 * To record: run with -Drecord=1 (writes expected_all.tsv in the source tree).
 */
public class FullSnapshotTest {

    /** Gradle runs unit tests in the module folder (app/). */
    static final String SRC = "src/test/resources/ocr/";

    static List<String> allIds() {
        TreeSet<String> ids = new TreeSet<>();
        File[] fs = new File(SRC).listFiles();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".tsv") && !f.getName().startsWith("expected"))
            ids.add(f.getName().substring(0, f.getName().length() - 4));
        return new ArrayList<>(ids);
    }

    static int[] size(List<PickParser.Box> boxes) {
        int r = 0, b = 0;
        for (PickParser.Box x : boxes) { r = Math.max(r, x.r); b = Math.max(b, x.b); }
        int w = r <= 1080 ? 1080 : r <= 1182 ? 1182 : r <= 1272 ? 1272 : 1440;
        int h = w == 1080 ? 2400 : w == 1182 ? 2576 : w == 1272 ? 2772 : 3120;
        return new int[]{w, Math.max(h, b + 40)};
    }

    static String f(double v) { return String.format(Locale.US, "%.4g", v); }

    static String snap(List<PickParser.Box> boxes) {
        int[] wh = size(boxes);
        return snap(boxes, wh[0], wh[1]);
    }

    static String snap(List<PickParser.Box> boxes, int w, int h) {
        List<String> parts = new ArrayList<>();
        String base = Fixtures.snapshot(boxes);
        if (!base.equals("-")) parts.add(base);
        ProfileParser.Profile p = ProfileParser.parse(boxes, w, h);
        if (p != null) parts.add("PROFILE " + p.describe());
        List<ChallengeParser.Row> rows = ChallengeParser.parse(boxes, w);
        if (rows != null && !rows.isEmpty()) {
            StringBuilder sb = new StringBuilder("LIST");
            for (ChallengeParser.Row r : rows) sb.append(' ').append(r.name).append(' ').append(f(r.power)).append(" +").append(r.stars).append(',');
            parts.add(sb.toString());
        }
        List<ChallengeParser.Row> cw = ChallengeParser.parseClanWar(boxes, w);
        if (cw != null && !cw.isEmpty()) {
            StringBuilder sb = new StringBuilder("CLANWAR");
            for (ChallengeParser.Row r : cw) sb.append(' ').append(r.name).append(' ').append(f(r.power)).append(' ').append(r.stars).append("p,");
            parts.add(sb.toString());
        }
        CompanionParser.OtherPet op = CompanionParser.parseOtherPet(boxes);
        if (op != null) parts.add("HISPET " + op.def.name + " Lv " + op.level);
        OtherItemParser.OtherItem oi = OtherItemParser.parse(boxes);
        if (oi != null) parts.add("HISITEM " + oi.slot + " " + oi.name + " " + f(oi.damage) + "/" + f(oi.health) + "/" + f(oi.capePct)
                + (oi.weaponKind == null ? "" : " " + oi.weaponKind));
        OwnItemParser.OwnItem own = OwnItemParser.parse(boxes, w, h);
        if (own != null) parts.add("MYITEM " + own.describe());
        int forge = ForgeLevelParser.parse(boxes, w);
        if (forge > 0) parts.add("FORGE " + forge);
        MasteryGrid.Result m = MasteryGrid.parse(boxes, w);
        if (m != null && !m.tiles.isEmpty()) {
            StringBuilder sb = new StringBuilder("MASTERY");
            for (MasteryGrid.Tile t : m.tiles) sb.append(' ').append(t.index).append(':').append(t.level);
            parts.add(sb.toString());
        }
        AutoLootParser.Result loot = AutoLootParser.parse(boxes, null);
        if (loot != null) parts.add("AUTOLOOT " + loot.keepTiers + " " + loot.kept);
        return parts.isEmpty() ? "-" : String.join(" ; ", parts);
    }

    static Map<String, String[]> expected() {
        Map<String, String[]> m = new LinkedHashMap<>();
        File f = new File(SRC + "expected_all.tsv");
        if (!f.exists()) return m;
        for (String l : Fixtures.lines("ocr/expected_all.tsv")) {
            String[] p = l.split("\t");
            m.put(p[0], new String[]{p[1], p.length > 2 ? p[2] : ""});
        }
        return m;
    }

    @Test
    public void everyScreenReadsAsRecorded() throws Exception {
        boolean record = System.getProperty("record") != null;
        org.junit.Assume.assumeTrue("the OCR fixtures are not published", record || new File(SRC + "expected_all.tsv").exists());
        Map<String, String[]> exp = expected();
        List<String> diffs = new ArrayList<>(), out = new ArrayList<>();
        for (String id : allIds()) {
            String lines = snap(Fixtures.boxes(id)), words = snap(Fixtures.words(id));
            out.add(id + "\t" + lines + "\t" + words);
            String[] e = exp.get(id);
            if (e == null) { diffs.add(id + ": kayıt yok"); continue; }
            if (!lines.equals(e[0])) diffs.add(id + " (satır)\n  beklenen: " + e[0] + "\n  çıkan:    " + lines);
            if (!words.equals(e[1])) diffs.add(id + " (kelime)\n  beklenen: " + e[1] + "\n  çıkan:    " + words);
        }
        if (record) {
            Files.write(new File(SRC + "expected_all.tsv").toPath(), (String.join("\n", out) + "\n").getBytes(StandardCharsets.UTF_8));
            return;
        }
        assertEquals(String.join("\n", diffs), 0, diffs.size());
    }
}
