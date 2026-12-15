package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Test;

/**
 * Badge digits and tile levels read with templates learned from other screenshots: the read image is never one the
 * templates learned from. The teachers are the PP-OCR lines of a teacher's shape on each fixture image
 * (ocr/pp_teachers.txt: image, score, box, text; written by the app's live PP-OCR setting on the desktop).
 */
public class GlyphReaderTest {

    /** A profile whose words were not kept: the popup's own boxes around the green power text. */
    static ProfileParser.Profile profile(int l, int t, int r, int b) {
        return ProfileParser.parse(Arrays.asList(new PickParser.Box("Report", 205, 2290, 350, 2330),
                new PickParser.Box("Add", 800, 2290, 870, 2330), new PickParser.Box("Friend", 880, 2290, 1000, 2330),
                new PickParser.Box("x", (l + r) / 2 - 60, t - 520, (l + r) / 2 + 60, t - 470),
                new PickParser.Box("9.99B", l, t, r, b)), 1182, 2576);
    }

    /** The teacher lines per image. */
    static Map<String, List<GlyphLearner.Seen>> teachers() {
        Map<String, List<GlyphLearner.Seen>> out = new LinkedHashMap<>();
        for (String line : Fixtures.lines("ocr/pp_teachers.txt")) {
            String[] f = line.split("\t", 7);
            out.computeIfAbsent(f[0], k -> new ArrayList<>()).add(new GlyphLearner.Seen(f[6], Double.parseDouble(f[1]),
                    Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5])));
        }
        return out;
    }

    /** A new bank, in use, learned from every fixture image but the ones given (they are the ones read afterwards). */
    static GlyphBank learnExcept(String... held) throws Exception {
        GlyphBank bank = new GlyphBank();
        GlyphLearner.forgetRecent();
        for (Map.Entry<String, List<GlyphLearner.Seen>> e : teachers().entrySet())
            if (!Arrays.asList(held).contains(e.getKey())) GlyphLearner.learn(bank, e.getValue(), TestImage.load(e.getKey()));
        GlyphBank.use(bank);
        return bank;
    }

    /** Back to the empty bank the app starts with (other tests read without learned templates). */
    static void forget() {
        GlyphBank.use(new GlyphBank());
        GlyphLearner.forgetRecent();
    }

    @After
    public void emptyBank() {
        forget();
    }

    static String badges(ProfileParser.Profile p, String img) throws Exception {
        BadgeSampler.Pixels px = TestImage.load(img);
        StringBuilder sb = new StringBuilder();
        for (ProfileParser.Tile t : p.tiles) {
            Integer v = GlyphReader.readBadge(px, t.cx - Math.round(0.424f * p.pitch), t.cy - Math.round(0.43f * p.pitch), p.pitch);
            sb.append(sb.length() > 0 ? "," : "").append(v == null ? "-" : v);
        }
        return sb.toString();
    }

    /** Rune badges read from their digits on every profile screenshot we have, all of them held out. */
    @Test
    public void badgeDigits() throws Exception {
        Object[][] cases = {
                {"e42b5639", "img/profile_oppb_20261112.png", "5,1,1,1,2,1,2,3"},
                {"5493ac4b", "img/profile_oppf_20261112.png", "5,4,5,4,4,4,4,4"},
                {null, "img/profile_oppd_20261112.png", "3,3,3,3,3,3,3,3", new int[]{562, 1115, 719, 1153}},
                {null, "img/profile_mloqr_20261113.png", "5,4,3,6,2,-,1,3", new int[]{551, 1156, 729, 1194}},
                {null, "img/profile_oppe_20261113.png", "-,-,-,-,-,-,-,-", new int[]{545, 1074, 735, 1111}}};
        String[] held = new String[cases.length];
        for (int i = 0; i < cases.length; i++) held[i] = (String) cases[i][1];
        GlyphBank bank = learnExcept(held);
        assertTrue(bank.summary(), bank.ready(GlyphBank.DIGITS));
        StringBuilder bad = new StringBuilder();
        for (Object[] c : cases) {
            ProfileParser.Profile p;
            if (c[0] != null) p = ProfileParser.parse(Fixtures.words((String) c[0]), 1182, 2576);
            else { int[] b = (int[]) c[3]; p = profile(b[0], b[1], b[2], b[3]); }
            String got = badges(p, (String) c[1]);
            if (!c[2].equals(got)) bad.append(c[1]).append(": ").append(got).append("  ");
        }
        assertEquals("", bad.toString());
    }

    /** The Enchantment screen's badge digits, the screenshot held out. */
    @Test
    public void enchantBadgeDigits() throws Exception {
        learnExcept("img/enchant_20261112.png");
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        StringBuilder d = new StringBuilder();
        for (Map.Entry<Slot, EnchantParser.Badge> e : BadgeSampler.sample("Enchantment", boxes, TestImage.load("img/enchant_20261112.png")).entrySet())
            d.append(e.getKey()).append('=').append(e.getValue().digits).append(' ');
        assertEquals("WEAPON=4 HELMET=3 GLOVES=4 WINGS=6 OFFHAND=1 NECKLACE=null RING=1 CLOAK=2 ", d.toString());
    }

    /** Nothing learned: no reader reads, so the text recognizer's reading stands. */
    @Test
    public void nothingShippedNothingRead() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/profile_oppf_20261112.png");
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("5493ac4b"), 1182, 2576);
        assertEquals("-,-,-,-,-,-,-,-", badges(p, "img/profile_oppf_20261112.png"));
        for (ProfileParser.Tile t : p.tiles) assertNull(GlyphReader.readLevel(px, t.cx, t.cy, p.pitch));
    }

    /** Power suffix letters are not learned: the power fix leaves the recognizer's text as it is. */
    @Test
    public void powersStayAsRead() throws Exception {
        learnExcept("img/profile_oppd_20261112.png");
        BadgeSampler.Pixels px = TestImage.load("img/profile_oppd_20261112.png");
        assertEquals("A9.4OB", GlyphReader.fixPowers(Arrays.asList(new PickParser.Box("A9.4OB", 562, 1115, 719, 1153)), px).get(0).text);
    }
}
