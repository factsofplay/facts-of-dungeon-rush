package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * An opponent's eight item popups (2026-11-15). Her profile says 187.85B; her items give hit 289K / HP 930K with every
 * rune applied as the fight code does, and she killed him with one hit (his HP 276K). With all eight read, her gear
 * is taken as it is.
 */
public class OtherItemTest {
    static final String[] IDS = {"f89ccf21", "e01856bb", "1e8ac5fe", "718cf426", "30a18512", "7727410c", "3f99f461", "882accce"};

    static String show(OtherItemParser.OtherItem o) {
        return o.slot + " " + o.name + " " + Math.round(o.damage) + "/" + Math.round(o.health) + (o.capePct > 0 ? " " + o.capePct + "%" : "");
    }

    @Test
    public void popups() {
        String[] want = {"WEAPON Blizzard Greatsword 49480/0", "HELMET Frost Helmet 0/205140", "GLOVES Verdant Gloves 8630/0",
                "WINGS Green Dragon 41270/137560", "OFFHAND Wild Quiver 0/44200", "NECKLACE Chill Necklace 0/69970",
                "RING Druidic Ring 9570/0", "CLOAK Vampire Cloak 0/0 33.6%"};
        for (boolean words : new boolean[]{false, true})
            for (int i = 0; i < IDS.length; i++) {
                OtherItemParser.OtherItem o = OtherItemParser.parse(words ? Fixtures.words(IDS[i]) : Fixtures.boxes(IDS[i]));
                assertNotNull(IDS[i], o);
                assertEquals(IDS[i], want[i], show(o));
            }
        assertEquals("melee", OtherItemParser.parse(Fixtures.words("f89ccf21")).weaponKind);
        // a pet popup, the profile itself, and the profile's own stat lines are no item popup
        assertNull(OtherItemParser.parse(Fixtures.words("4c018450")));
        assertNull(OtherItemParser.parse(Fixtures.words("f27dcfa5")));
        assertNull(OtherItemParser.parse(Fixtures.words("48655af3")));
        // another opponent's (2026-11-12): wings with Damage and Health, a cloak, a ranged weapon
        assertEquals("WINGS Wyrmling 3230/10770", show(OtherItemParser.parse(Fixtures.words("ef14b0b5"))));
        assertEquals("CLOAK Knight Cloak 0/0 16.8%", show(OtherItemParser.parse(Fixtures.words("2dcdff4a"))));
        assertEquals("WEAPON Sacred Spear 8880/0", show(OtherItemParser.parse(Fixtures.words("62699cbe"))));
    }

    /** On the maintainer's phone (2026-11-16) seven of the eight were read, not the cloak: her tiles are clear, so the gear stands. */
    @Test
    public void sevenOfEight() throws Exception {
        // her tile levels from templates learned on the other screenshots
        GlyphReaderTest.learnExcept("img/profile_oppa_20261115.png");
        ProfileParser.Profile p;
        try {
            p = OtherPetTest.opponentA();
        } finally {
            GlyphReaderTest.forget();
        }
        for (int i = 0; i < 7; i++) {
            OtherItemParser.OtherItem o = OtherItemParser.parse(Fixtures.words(IDS[i]));
            p.knownItems.put(o.slot, o.values());
        }
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(289.1e3, e.fighter.hit, 3e3);
        assertTrue(e.notes.toString(), e.notes.toString().contains("7/8 read from item popups (missing: Cape); the profile power"));
        // the cloak's lines as ML Kit may give them: no "+", a split percent sign
        java.util.List<PickParser.Box> b = new java.util.ArrayList<>();
        for (PickParser.Box x : Fixtures.words("882accce")) b.add(new PickParser.Box(x.text.replace("+33.6%", "33.6%"), x.l, x.t, x.r, x.b));
        assertEquals(33.6, OtherItemParser.parse(b).capePct, 1e-9);
    }

    @Test
    public void opponentAFromHerItems() throws Exception {
        ProfileParser.Profile p = OtherPetTest.opponentA();
        for (String id : IDS) {
            OtherItemParser.OtherItem o = OtherItemParser.parse(Fixtures.words(id));
            p.knownItems.put(o.slot, o.values());
            if (o.slot == Slot.WEAPON) p.knownWeapon = o.name;
        }
        p.petLevels.put("Arcane Paw", 1); p.petLevels.put("Blaze Tail", 33); p.petLevels.put("Storm Eye", 31);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(289.1e3, e.fighter.hit, 2e3);
        assertEquals(930.3e3, e.fighter.maxHp, 6e3);
        assertTrue(e.notes.toString(), e.notes.toString().contains("the items were used"));
        assertEquals("Blizzard Greatsword", e.weapon);
        assertTrue(e.sigma < 0.1);
        PvpSim.Fighter me = PvpSim.of(RarityTieTest.now());
        assertTrue(PvpSim.simulateUncertain(me, e.fighter, e.sigma, 2000, 1).win < 0.1);
    }

    /** An opponent (2026-11-16): five of his popups; and a bare profile is no "Fiend" wing because of "Add Friend". */
    @Test
    public void opponentPopups() {
        String[][] c = {{"a18d6be0", "HELMET Druid Hat 0/147490"}, {"7aeb6161", "GLOVES Chill Gloves 26190/0"},
                {"febb766d", "WINGS Green Dragon 42980/143250"}, {"c1d10ff0", "WEAPON Blizzard Greatsword 44310/0"},
                {"e1f63589", "OFFHAND Frost Shield 0/130960"}};
        for (String[] x : c) {
            assertEquals(x[1], show(OtherItemParser.parse(Fixtures.words(x[0]))));
            assertEquals(x[1], show(OtherItemParser.parse(Fixtures.boxes(x[0]))));
        }
        for (String id : new String[]{"97cab86f", "f27dcfa5", "e344d44c"}) {
            assertNull(OtherItemParser.parse(Fixtures.words(id)));
            assertEquals(id, "", OtherItemParser.lastFailure);
        }
    }

    /** His other three; the cloak whatever order OCR lists its lines in, and zeros read as the letter O. */
    @Test
    public void opponentPopupsRest() {
        String[][] c = {{"210b29b5", "NECKLACE Sacred Necklace 0/63250"}, {"5f0a2a31", "RING Sacred Ring 10000/0"},
                {"8b6755c6", "CLOAK Knight Cloak 0/0 15.0%"}};
        for (String[] x : c) {
            assertEquals(x[1], show(OtherItemParser.parse(Fixtures.words(x[0]))));
            assertEquals(x[1], show(OtherItemParser.parse(Fixtures.boxes(x[0]))));
            // bottom-up box order
            java.util.List<PickParser.Box> rev = new java.util.ArrayList<>(Fixtures.words(x[0]));
            java.util.Collections.reverse(rev);
            assertEquals(x[1], show(OtherItemParser.parse(rev)));
            // the font's 0 as O
            java.util.List<PickParser.Box> oh = new java.util.ArrayList<>();
            for (PickParser.Box b : Fixtures.words(x[0]))
                oh.add(new PickParser.Box(b.text.matches(".*\\d.*") ? b.text.replace('0', 'O') : b.text, b.l, b.t, b.r, b.b));
            assertEquals(x[1], show(OtherItemParser.parse(oh)));
        }
        // opponent A's cloak bottom-up too
        java.util.List<PickParser.Box> rev = new java.util.ArrayList<>(Fixtures.words("882accce"));
        java.util.Collections.reverse(rev);
        assertEquals(33.6, OtherItemParser.parse(rev).capePct, 1e-9);
    }
    /** An opponent's Orange Cloak on the phone (2026-11-17): a stray "l" between "10.0" and "%". */
    @Test
    public void strayStrokeBeforePercent() {
        String log = "B@127,1777 [Uncommon]@172,1326 Lvl@247,1560 1@323,1560 Orange@453,1268 Cloak@668,1265 +10.0l%@437,1376 "
                + "Damage@641,1382 +10.0%@439,1444 Health@643,1444 +6.44%@439,1517 Critical@613,1517 Chance@774,1517 2@1152,1577";
        java.util.List<PickParser.Box> bs = new java.util.ArrayList<>();
        for (String w : log.split(" ")) {
            int at = w.lastIndexOf('@');
            String[] xy = w.substring(at + 1).split(",");
            int l = Integer.parseInt(xy[0]), t = Integer.parseInt(xy[1]);
            bs.add(new PickParser.Box(w.substring(0, at), l, t, l + 22 * at, t + 50));
        }
        assertEquals("CLOAK Orange Cloak 0/0 10.0%", show(OtherItemParser.parse(bs)));
        assertEquals("CLOAK Orange Cloak 0/0 10.0%", show(OtherItemParser.parse(Fixtures.words("c64284fb"))));
        assertEquals("+6.44%criticalchance", PickParser.normalize("+6.44l% Critical Chance"));
        // an opponent's Royal Cloak, two phone readings of its first line
        for (String first : new String[]{"+22.5%%", "+22.5%o"}) {
            String log2 = "[Rare]@234,1324 Lvl@230,1561 26@308,1561 Royal@480,1269 Cloak@643,1267 " + first + "@438,1376 Damage@638,1383 "
                    + "+22.5%@439,1444 Health@641,1444 +2.95%@437,1511 Damage@610,1516 2@1152,1577";
            java.util.List<PickParser.Box> b2 = new java.util.ArrayList<>();
            for (String w : log2.split(" ")) {
                int at = w.lastIndexOf('@');
                String[] xy = w.substring(at + 1).split(",");
                int l = Integer.parseInt(xy[0]), t = Integer.parseInt(xy[1]);
                b2.add(new PickParser.Box(w.substring(0, at), l, t, l + 22 * at, t + 50));
            }
            assertEquals("CLOAK Royal Cloak 0/0 22.5%", show(OtherItemParser.parse(b2)));
        }
        assertEquals("+2.95%damage", PickParser.normalize("+2.95%o Damage"));
        // an opponent's Knight Cloak (2026-11-19): "%%" on the Damage line, the % of the Health line read as "l"
        String log3 = "[Rare]@235,1326 Lyl@230,1561 26@308,1561 Knight@461,1268 Cloak@662,1267 +22.5%%@438,1375 Damage@639,1381 "
                + "+22.5l@439,1444 Health@641,1444 +7.94%@438,1510 Ranged@611,1513 Damage@776,1517 2@1152,1577";
        java.util.List<PickParser.Box> b3 = new java.util.ArrayList<>();
        for (String w : log3.split(" ")) {
            int at = w.lastIndexOf('@');
            String[] xy = w.substring(at + 1).split(",");
            int l = Integer.parseInt(xy[0]), t = Integer.parseInt(xy[1]);
            b3.add(new PickParser.Box(w.substring(0, at), l, t, l + 22 * at, t + 50));
        }
        assertEquals("CLOAK Knight Cloak 0/0 22.5%", show(OtherItemParser.parse(b3)));
        assertEquals("+22.5%health", PickParser.normalize("+22.5l Health"));
        assertEquals("+12.5lifesteal", PickParser.normalize("+12.5 Lifesteal"));
        assertEquals("+12.5%lifesteal", PickParser.normalize("+12.5l Lifesteal"));
    }

    /** An opponent's Knight Cloak (2026-11-24): the % of all three lines read as "lo", "l" and "l,". */
    @Test
    public void knightCloakPercentAsLo() {
        String log = "[Rare]@235,1326 Lvl@238,1551 34@307,1552 Knight@461,1269 Cloak@662,1267 +24.9lo@438,1375 Damage@641,1381 "
                + "+24.9l@439,1444 Health@643,1444 +13.97l,@438,1509 Damage@629,1516 2@1152,1577";
        java.util.List<PickParser.Box> b = new java.util.ArrayList<>();
        for (String w : log.split(" ")) {
            int at = w.lastIndexOf('@');
            String[] xy = w.substring(at + 1).split(",");
            int l = Integer.parseInt(xy[0]), t = Integer.parseInt(xy[1]);
            b.add(new PickParser.Box(w.substring(0, at), l, t, l + 22 * at, t + 50));
        }
        assertEquals("CLOAK Knight Cloak 0/0 24.9%", show(OtherItemParser.parse(b)));
        assertEquals("+24.9%damage", PickParser.normalize("+24.9lo Damage"));
        assertEquals("+13.97%damage", PickParser.normalize("+13.97l, Damage"));
        assertEquals("+12.5lifesteal", PickParser.normalize("+12.5 Lifesteal"));
    }

    /** Item and pet popups are seen as popups whatever their name gave; the profile itself is not one. */
    @Test
    public void popupShown() {
        for (String id : new String[]{"f89ccf21", "7727410c", "882accce", "4c018450", "48655af3"})
            assertTrue(id, OtherItemParser.popupShown(Fixtures.words(id)) && OtherItemParser.popupShown(Fixtures.boxes(id)));
        assertTrue(!OtherItemParser.popupShown(Fixtures.words("f27dcfa5")));
    }

    /** The tick goes on the picture's top-right corner (an opponent's Knight Cloak: picture ~197..348 x 1286..1432). */
    @Test
    public void pictureCorner() {
        float[] c = OtherItemParser.pictureCorner(Fixtures.words("2dcdff4a"), 1182);
        assertNotNull(c);
        assertEquals(348, c[0], 20);
        assertEquals(1286, c[1], 20);
    }

    /** An opponent's popups (2026-11-25): bracket read as "(", the I of Immortal as "l", "Lv." with a dot. */
    @Test
    public void popupWordsAsOcrMisreadsThem() {
        for (String r : new String[]{"[Rare]", "(Rare]", "[Rare)", "Immortal", "lmmortal", "1mmortal", "Divine", "Ancient"})
            assertTrue(r, OtherItemParser.RARITY_WORD.matcher(r.toLowerCase()).matches());
        for (String l : new String[]{"Lvl 7", "LvI7", "LVI 4", "Lvl-1", "Lv. 9", "1vl 3", "Lvl"})
            assertTrue(l, OtherItemParser.LEVEL_WORD.matcher(l.toLowerCase()).matches());
        for (String n : new String[]{"Level", "Lively", "Rarely", "Immortals"})
            assertTrue(n, !OtherItemParser.RARITY_WORD.matcher(n.toLowerCase()).matches() && !OtherItemParser.LEVEL_WORD.matcher(n.toLowerCase()).matches());
    }

    /**
     * The tick's corner found in the pixels (2026-11-25): the level label is inside the picture at its bottom for
     * one opponent's Crimson Backpack and pets, under the picture for another's cloak. Pictures measured on the screenshots:
     * backpack 145..365 x 1284..1505, pets 190..358 x 1325..1495, cloak 197..348 x 1284..1432.
     */
    @Test
    public void pictureCornerFromPixels() throws Exception {
        Object[][] cases = {
                {"img/popup_oppr_backpack_20261125.png", new PickParser.Box("Lvl", 192, 1447, 252, 1483), new PickParser.Box("14", 262, 1447, 318, 1483), 365, 1284},
                {"img/popup_oppr_phantomgaze_20261125.png", new PickParser.Box("Lvl-14", 212, 1440, 332, 1475), null, 358, 1325},
                {"img/popup_oppr_echowing_20261125.png", new PickParser.Box("Lvl", 212, 1440, 262, 1475), new PickParser.Box("14", 274, 1440, 332, 1475), 358, 1325},
                {"img/popup_oppb_cloak_20261112.png", new PickParser.Box("LvI7", 222, 1446, 321, 1481), null, 348, 1284},
                // his Tyrant Gloves, Royal Cloak (label under the picture), Dread Helm and Tyrant Staff (label over the art)
                {"img/popup_oppr_gloves_20261125.png", new PickParser.Box("Lvl", 192, 1447, 252, 1483), new PickParser.Box("17", 262, 1447, 318, 1483), 365, 1284},
                {"img/popup_oppr_cloak_20261125.png", new PickParser.Box("Lvl", 212, 1446, 268, 1481), new PickParser.Box("35", 280, 1446, 332, 1481), 350, 1282},
                {"img/popup_oppr_helm_20261125.png", new PickParser.Box("Lvl", 203, 1447, 262, 1483), new PickParser.Box("9", 278, 1447, 305, 1483), 365, 1284},
                {"img/popup_oppr_staff_20261125.png", new PickParser.Box("Lvl", 203, 1447, 262, 1483), new PickParser.Box("8", 278, 1447, 305, 1483), 365, 1284},
        };
        for (Object[] c : cases) {
            java.util.List<PickParser.Box> boxes = new java.util.ArrayList<>();
            boxes.add((PickParser.Box) c[1]);
            if (c[2] != null) boxes.add((PickParser.Box) c[2]);
            float[] p = OtherItemParser.pictureCorner(boxes, 1182, TestImage.load((String) c[0]));
            String msg = c[0] + ": " + p[0] + "," + p[1] + " w " + p[2];
            assertEquals(msg, (Integer) c[3], p[0], 10);
            assertEquals(msg, (Integer) c[4], p[1], 10);
        }
    }

    /** Words of a report line ("Immortal@516,1293 +7@435,1395 ...", 1272 px wide phone) on the 1182 px screenshot. */
    static java.util.List<PickParser.Box> logWords(String line) {
        java.util.List<PickParser.Box> out = new java.util.ArrayList<>();
        double k = 1182.0 / 1272;
        for (String w : line.trim().split(" ")) {
            int at = w.lastIndexOf('@');
            String[] xy = w.substring(at + 1).split(",");
            int l = Integer.parseInt(xy[0]), t = Integer.parseInt(xy[1]);
            String text = w.substring(0, at);
            out.add(new PickParser.Box(text, (int) (l * k), (int) (t * k), (int) ((l + 24 * text.length()) * k), (int) ((t + 48) * k)));
        }
        return out;
    }

    /**
     * His popups as v142 read them (report 2026-11-25 01:08): the level label misread or missing ("CLvI8", none on
     * the helm and Phantom Gaze, "Ll10", "Lyl 35"). The picture is found left of the text instead (measured on the
     * screenshots: items 145..365 x 1284..1505, the pet 190..358 x 1325..1495, the cloak 192..350 x 1282..1438).
     */
    @Test
    public void pictureCornerWithoutLevelLabel() throws Exception {
        Object[][] cases = {
                {"staff2", "Immortal@516,1294 +8@435,1386 Tyrant@506,1386 Staff@678,1386 Damage@435,1458 128.58K@637,1454 CLvI8@189,1551", 365, 1284},
                {"helm2", "Immortal@516,1293 +7@435,1395 Dread@506,1395 Helm@661,1395 Health@435,1460 761.02K@607,1460", 365, 1284},
                {"necklace2", "Ll10@205,1550 Immortal@516,1293 +5@435,1395 Dread@507,1395 Necklace@662,1395 Health@435,1460", 365, 1284},
                {"cloak2", "[Rare]@234,1324 Lyl@240,1550 35@307,1552 Royal@480,1269 Cloak@643,1267 +25.2o@437,1375 Damage@638,1381", 350, 1282},
                {"phantomgaze2", "Phantom@436,1240 Gaze@702,1240 Legendary@518,1320 Fires@464,1439 a@550,1439 spectral@577,1439 Damage@464,1634", 358, 1325},
        };
        for (Object[] c : cases) {
            float[] p = OtherItemParser.pictureCorner(logWords((String) c[1]), 1182, TestImage.load("img/popup_oppr_" + c[0] + "_20261125.png"));
            assertNotNull((String) c[0], p);
            String msg = c[0] + ": " + p[0] + "," + p[1] + " w " + p[2];
            assertEquals(msg, (Integer) c[2], p[0], 12);
            assertEquals(msg, (Integer) c[3], p[1], 12);
        }
    }

    /** An opponent's Green Dragon (2026-11-25 19:27): "Damage 50.6óK" for 50.66K, the 6 read as ó; the popup got the red cross. */
    @Test
    public void sixReadAsAccentedO() {
        java.util.List<PickParser.Box> b = OtherItemTest.logWords("Artifact@526,1295 Lv0@221,1549 52@290,1549 Green@433,1390 Dragon@591,1395 "
                + "Damage@435,1459 50.6óK@639,1455 Health@435,1526 168.87K@606,1526 +8.00%@435,1590 Critical@616,1590 Chance@777,1590");
        OtherItemParser.OtherItem o = OtherItemParser.parse(b);
        assertNotNull(OtherItemParser.lastFailure, o);
        assertEquals("WINGS Green Dragon 50660/168870", show(o));
    }

    /** An opponent (2026-12-03): "[EXP] +9 Celestial" / "Lightning [Range]", a wrapped weapon name, not the wing. */
    @Test
    public void wrappedWeaponName() {
        OtherItemParser.OtherItem o = OtherItemParser.parse(Fixtures.boxes("oppq_celestial_lightning"));
        assertNotNull(OtherItemParser.lastFailure, o);
        assertEquals("WEAPON Celestial Lightning 779280/0", show(o));
        assertEquals("ranged", o.weaponKind);
    }

    /**
     * Another opponent (issue #2, 2026-12-15): "[EXP] +11 Celestial" / "Lightning [Range]" with a wider gap between the
     * two lines (top 1390..1433, next line at 1456), five sub stats with the exceptional Movement Speed and Mega Crit.
     * Every frame logged "Celestial: Damage/Health line not read": the second line was not taken as the name's.
     */
    @Test
    public void wrappedWeaponNameWiderLineGap() {
        for (String id : new String[]{"oppag_celestial_lightning_a", "oppag_celestial_lightning_b", "oppag_celestial_lightning_c"})
            for (boolean words : new boolean[]{false, true}) {
                OtherItemParser.OtherItem o = OtherItemParser.parse(words ? Fixtures.words(id) : Fixtures.boxes(id));
                assertNotNull(id + " " + OtherItemParser.lastFailure, o);
                assertEquals(id, "WEAPON Celestial Lightning 1150000/0", show(o));
                assertEquals("ranged", o.weaponKind);
            }
    }
}
