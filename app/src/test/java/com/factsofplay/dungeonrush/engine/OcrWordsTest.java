package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * PP-OCR's lines as words for the parsers. Every line here is a reading of the maintainer's recorded frames (2026-12-10/11): text,
 * mean score, box corners and the reader's character places, with what the picture really showed.
 */
public class OcrWordsTest {

    static PaddleOcr.Line line(String text, float score, String quad, String at) {
        float[] q = floats(quad), a = floats(at);
        PaddleOcr.Line l = new PaddleOcr.Line(text, score, text.length(), q);
        l.at = a;
        return l;
    }

    static float[] floats(String s) {
        String[] p = s.split(",");
        float[] f = new float[p.length];
        for (int i = 0; i < p.length; i++) f[i] = Float.parseFloat(p[i]);
        return f;
    }

    static List<String> words(PaddleOcr.Line... lines) {
        List<String> out = new ArrayList<>();
        for (PickParser.Box b : OcrWords.boxes(Arrays.asList(lines))) out.add(b.text);
        return out;
    }

    @Test
    public void levelBadgesReadAsOneWordSplitLikeMlKit() {
        // Lvl 16: the l read as i, the 1 a full character further on: a digit
        assertEquals(Arrays.asList("Lvl", "16"), words(line("Lvi16", 0.868f,
                "251,1128,410,1125,411,1182,252,1184", "0.20588,0.38235,0.50000,0.67647,0.85294")));
        assertEquals(Arrays.asList("Lvl", "105"), words(line("Lvl105", 0.900f,
                "847,1125,1033,1125,1033,1183,847,1183", "0.13158,0.28947,0.39474,0.60526,0.71053,0.86842")));
        // Lvl 3 (1796887786828, right card): the l read as 1
        assertEquals(Arrays.asList("Lvl", "3"), words(line("Lv13", 0.920f,
                "875,1158,1003,1158,1003,1210,875,1210", "0.16667,0.43333,0.56667,0.83333")));
        // Lvl 96: no l read at all, the 9 a space further on than an l would be
        assertEquals(Arrays.asList("Lvl", "96"), words(line("LV96", 0.959f,
                "485,2191,645,2191,645,2262,485,2262", "0.19231,0.42308,0.73077,0.96154")));
        // Lvl 96 with the v read as 0 and the l as 1
        assertEquals(Arrays.asList("Lvl", "96"), words(line("L0196", 0.748f,
                "859,1106,1023,1106,1023,1187,859,1187", "0.20833,0.37500,0.45833,0.70833,0.87500")));
        // a dash after the l: the l (Lvl 91, Lvl 37)
        assertEquals(Arrays.asList("Lvl", "91"), words(line("Lv1-91", 0.833f,
                "865,1158,1012,1158,1012,1211,865,1211", "0.14706,0.32353,0.50000,0.55882,0.73529,0.85294")));
        assertEquals(Arrays.asList("Lvl", "37"), words(line("Lv1-37", 0.879f,
                "219,1540,370,1540,370,1596,219,1596", "0.15625,0.34375,0.46875,0.59375,0.71875,0.84375")));
        // an opponent's "Lvl 1": l read as 1, then the level
        assertEquals(Arrays.asList("Lvl", "1"), words(line("Lv11", 0.812f,
                "300,1484,409,1484,409,1531,300,1531", "0.17857,0.39286,0.60714,0.82143")));
    }

    /**
     * A part of the item's picture next to the badge, read as a sign before it (issue #30, the kept frames of the
     * audits of 1797764289023 and 1797764224358, read again on the desktop): no level was found at all.
     */
    @Test
    public void aSignBeforeALevelBadgeIsNotPartOfIt() {
        assertEquals(Arrays.asList("Lvl", "5"), words(line("-Lv15", 0.886f,
                "859,1153,1005,1153,1005,1212,859,1212", "0.16667,0.30000,0.50000,0.56667,0.83333")));
        assertEquals(Arrays.asList("Lvl", "6"), words(line("\"Lv1 6", 0.769f,
                "859,1155,1005,1155,1005,1211,859,1211", "0.15625,0.28125,0.46875,0.59375,0.71875,0.84375")));
        // a sign before anything else stays
        assertEquals(Arrays.asList("-2.59%"), words(line("-2.59%", 0.99f,
                "738,1554,890,1554,890,1590,738,1590", "0.1,0.3,0.5,0.6,0.8,0.9")));
        assertEquals(Arrays.asList("-Lvx"), words(line("-Lvx", 0.9f,
                "859,1153,1005,1153,1005,1212,859,1212", "0.2,0.4,0.6,0.8")));
    }

    @Test
    public void lvOneBeforeANumberOrAloneIsTheLabel() {
        // Lvl 24: "Lv1" "24" would join to 124
        assertEquals(Arrays.asList("Lvl", "24"), words(line("Lv1 24", 0.960f,
                "258,1158,409,1158,409,1211,258,1211", "0.14706,0.32353,0.44118,0.55882,0.67647,0.85294")));
        // Lvl 9 with the 9 outside the detected box: no level 1, the parsers read the number from the pixels
        assertEquals(Arrays.asList("Lvl"), words(line("Lv1", 0.823f,
                "678,1491,746,1491,746,1525,678,1525", "0.20833,0.54167,0.87500")));
    }

    @Test
    public void bracketsEndAWord() {
        // the popup's rarity word must stand alone ("[Immortal]" then "Celestial", as ML Kit gave them)
        assertEquals(Arrays.asList("[Immortal]", "Celestial"), words(line("[Immortal]Celestial", 0.998f,
                "358,1178,916,1178,916,1252,358,1252",
                "0.03333,0.07778,0.12222,0.21111,0.30000,0.34444,0.38889,0.43333,0.47778,0.52222,0.58889,0.65556,0.70000,0.74444,0.81111,0.85556,0.90000,0.92222,0.96667")));
    }

    @Test
    public void wordsOfALineDoNotOverlap() {
        // Lvl 3 on the mastery grid: the padding made "Lvl" end past the start of its "3"
        List<PickParser.Box> b = OcrWords.boxes(Arrays.asList(line("Lvl 3", 0.838f,
                "233,1292,351,1292,351,1350,233,1350", "0.20833,0.45833,0.62500,0.70833,0.79167")));
        assertEquals(2, b.size());
        assertTrue(b.get(0).r + " < " + b.get(1).l, b.get(0).r < b.get(1).l);
    }

    @Test
    public void guessesBelowHalfAreLeftOut() {
        // a "3" read off a pet icon took the place of a player's name
        PaddleOcr.Line junk = line("3", 0.320f, "416,933,489,929,495,1034,422,1038", "0.62500");
        PaddleOcr.Line name = line("lvo", 0.998f, "583,582,694,590,689,661,578,653", "0.27778,0.50000,0.83333");
        assertEquals(Arrays.asList("lvo"), words(name, junk));
        assertEquals("lvo", OcrWords.text(Arrays.asList(name, junk)));
    }

    @Test
    public void wordBoxFollowsTheCharacterPlaces() {
        // "Health 1.76M": two words, the second starting right of the first, both inside the line's box
        List<PickParser.Box> b = OcrWords.boxes(Arrays.asList(line("Health 1.76M", 0.990f,
                "460,1314,772,1314,772,1370,460,1370",
                "0.10606,0.19697,0.25758,0.34848,0.40909,0.46970,0.53030,0.59091,0.65152,0.74242,0.83333,0.92424")));
        assertEquals("Health", b.get(0).text);
        assertEquals("1.76M", b.get(1).text);
        assertTrue(b.get(0).l >= 460 && b.get(1).r <= 772 && b.get(0).r < b.get(1).l);
        assertTrue(b.get(0).t > 1314 && b.get(0).b < 1370);
    }

    @Test
    public void unknownPlacesGiveTheWholeLine() {
        PaddleOcr.Line l = new PaddleOcr.Line("Damage 527.94K", 0.999f, 14, floats("459,1378,865,1378,865,1439,459,1439"));
        List<PickParser.Box> b = OcrWords.boxes(Arrays.asList(l));
        assertEquals(1, b.size());
        assertEquals("Damage 527.94K", b.get(0).text);
    }
}
