package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

/** PvP: opponent profile popup -> fighter -> win chance. Screens of 2026-11-12 (an opponent, 3.36B). */
public class PvpTest {

    static ProfileParser.Profile opponentB(boolean words) throws Exception {
        List<PickParser.Box> boxes = words ? Fixtures.words("e42b5639") : Fixtures.boxes("e42b5639");
        ProfileParser.Profile p = ProfileParser.parse(boxes, 1182, 2576);
        ProfileParser.samplePixels(p, EnchantScreenTest.image("img/profile_oppb_20261112.png"));
        return p;
    }

    @Test
    public void profileScreen() throws Exception {
        for (boolean words : new boolean[]{false, true}) {
            ProfileParser.Profile p = opponentB(words);
            System.out.println(p.describe());
            assertEquals(Fixtures.name("oppb"), p.name);
            assertEquals(3.36e9, p.power, 1e6);
            String[] want = {"Artifact", "Mythic", "Mythic", "Legendary", "Artifact", "Mythic", "Artifact", "Rare"};
            int[] runes = {5, 1, 1, 1, 2, 1, 2, 3};
            for (int i = 0; i < 8; i++) {
                assertEquals("tile " + i, want[i], ProfileParser.RARITY_NAMES[p.tiles[i].rarity]);
                assertEquals("rune " + i, runes[i], (int) p.tiles[i].rune);
            }
            assertEquals(47.76, p.stats.get(Item.ATTACK_SPEED), 1e-9);
            assertEquals(24.69, p.stats.get(Item.RANGED), 1e-9);
            assertEquals(19.68, p.stats.get(Item.DOUBLE_HIT), 1e-9);
            assertEquals(1.94, p.stats.get(Item.BLOCK), 1e-9);
            assertEquals(11, p.stats.size());
        }
    }

    /** His item popups: spear 8.88K, helmet 15.88K, gloves 2.12K, book 31.67K, necklace 7.15K, ring 6.33K, wings 3.23K / 10.77K (no rune). */
    @Test
    public void opponentFromProfile() throws Exception {
        OpponentModel.Estimate e = OpponentModel.estimate(opponentB(true));
        System.out.println(e.describe());
        assertTrue(e.fighter.ranged);
        // items alone (no companions): 20.59K flat damage, 65.58K flat health
        // -> hit 20.59K * 1.7252 = 35.5K, HP 65.58K * 1.321 = 86.6K; the power (3.36B) adds companions
        assertEquals(1.0, e.calib, 0.12);
        assertEquals(37e3, e.fighter.hit, 2.5e3);
        assertEquals(90e3, e.fighter.maxHp, 6e3);
    }

    @Test
    public void winChance() throws Exception {
        PvpSim.Fighter me = new PvpSim.Fighter();
        me.hit = 48.2e3; me.maxHp = 141.6e3; me.attackSpeed = 133.2; me.doubleHit = 100; me.lifesteal = 33.5; me.block = 3.5;
        PvpSim.Fighter op = OpponentModel.estimate(opponentB(true)).fighter;
        PvpSim.Result r = PvpSim.simulate(me, op, 2000, 1);
        System.out.println("opponent B: win " + r.win + " t " + r.avgTime + " hits " + r.myHits + "/" + r.theirHits);
        assertTrue(r.win > 0.97);
        // a mirror match is a coin flip
        PvpSim.Result m = PvpSim.simulate(me, me, 4000, 2);
        assertEquals(0.5, m.win, 0.05);
    }

    @Test
    public void opponentList() {
        for (boolean words : new boolean[]{false, true}) {
            List<ChallengeParser.Row> rows = ChallengeParser.parse(words ? Fixtures.words("63f65b15") : Fixtures.boxes("63f65b15"), 1182);
            StringBuilder sb = new StringBuilder();
            for (ChallengeParser.Row r : rows) sb.append(r.name).append(' ').append(PvpSim.k(r.power)).append(" +").append(r.stars).append("; ");
            assertEquals(String.format("%s 3.36B +5; %s 6.42B +4; %s 11.31B +3; %s 12.48B +2; %s 16.97B +1; ", Fixtures.name("oppb"),
                    Fixtures.name("oppf"), Fixtures.name("oppu"), Fixtures.name("oppv"), Fixtures.name("oppw")), sb.toString());
        }
        assertNull(ChallengeParser.parse(Fixtures.words("e42b5639"), 1182));
        // with our own chips on screen (2026-11-12 23:19), and with a "Challenge" word OCR'd without its first letter
        for (String id : new String[]{"f9ac4b59", "28d4d647"}) {
            List<PickParser.Box> w = Fixtures.words(id);
            assertEquals(id, 5, ChallengeParser.parse(w, 1182).size());
            List<PickParser.Box> cut = new java.util.ArrayList<>();
            for (PickParser.Box b : w)
                cut.add(b.text.equals("Challenge") && b.t < 1100 ? new PickParser.Box("hallenge", b.l + 10, b.t, b.r, b.b) : b);
            List<ChallengeParser.Row> rows = ChallengeParser.parse(cut, 1182);
            assertEquals(5, rows.size());
            assertEquals(Fixtures.name("oppb"), rows.get(0).name);
            assertEquals(5, rows.get(0).stars);
        }
    }

    /** Popups opened from someone else's profile must not touch my own build (his Wyrmling, Knight Cloak, Storm Eye). */
    @Test
    public void popupsOverProfileAreNotMine() throws Exception {
        for (String id : new String[]{"ef14b0b5", "2dcdff4a", "48655af3", "62699cbe"}) {
            assertTrue(id, ProfileParser.isProfileContext(Fixtures.words(id)));
        }
        assertFalse(ProfileParser.isProfileContext(Fixtures.words("63f65b15")));
        // the item popup over the profile dims it: no tile colours from that frame
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("62699cbe"), 1182, 2576);
        if (p != null) assertTrue(ProfileParser.dimmed(p, EnchantScreenTest.image("img/profile_oppb_popup_20261112.png")));
        assertFalse(ProfileParser.dimmed(opponentB(true), EnchantScreenTest.image("img/profile_oppb_20261112.png")));
    }

    /** What ML Kit read on the maintainer's phone (log 2026-11-12 23:30): the opponent's name in capitals, the swords icon as "M" in "M6.42B", "+5" as "5". */
    @Test
    public void opponentListAsReadOnThePhone() {
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("mlkit_list_20261112_2330"), 1272);
        StringBuilder sb = new StringBuilder();
        for (ChallengeParser.Row r : rows) sb.append(r.name).append(' ').append(PvpSim.k(r.power)).append(" +").append(r.stars).append("; ");
        String caps = Fixtures.name("oppf").toUpperCase(java.util.Locale.ROOT);
        assertEquals(String.format("%s 5.73B +5; %s 6.42B +4; %s 11.31B +3; %s 16.86B +2; %s 16.97B +1; ", Fixtures.name("oppb"), caps,
                Fixtures.name("oppu"), Fixtures.name("oppv"), Fixtures.name("oppw")), sb.toString());
        // a missed row does not shift the stars of the others
        List<PickParser.Box> noWow = new java.util.ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("mlkit_list_20261112_2330"))
            if (!b.text.equals(caps) && !b.text.equals("M6.42B") && !b.text.equals("+4") && !b.text.equals("+3") && !b.text.equals("5")) noWow.add(b);
        rows = ChallengeParser.parse(noWow, 1272);
        sb.setLength(0);
        for (ChallengeParser.Row r : rows) sb.append(r.name).append(" +").append(r.stars).append("; ");
        assertEquals(String.format("%s +5; %s +3; %s +2; %s +1; ", Fixtures.name("oppb"), Fixtures.name("oppu"), Fixtures.name("oppv"),
                Fixtures.name("oppw")), sb.toString());
    }

    /** Rune badges from their colours (ML Kit rarely reads the small "+N"): an opponent's profile, all +4 / +5. */
    @Test
    public void runesFromBadgeColours() throws Exception {
        String[][] cases = {{"e42b5639", "img/profile_oppb_20261112.png", "5,1,1,1,2,1,2,3"},
                {"5493ac4b", "img/profile_oppf_20261112.png", "5,4,5,4,4,4,4,4"}};
        for (String[] c : cases) {
            List<PickParser.Box> w = new java.util.ArrayList<>();
            for (PickParser.Box b : Fixtures.words(c[0])) if (!b.text.matches("^\\+\\d$")) w.add(b);
            ProfileParser.Profile p = ProfileParser.parse(w, 1182, 2576);
            ProfileParser.samplePixels(p, EnchantScreenTest.image(c[1]));
            StringBuilder sb = new StringBuilder();
            for (ProfileParser.Tile t : p.tiles) sb.append(sb.length() > 0 ? "," : "").append(t.rune);
            assertEquals(c[0], c[2], sb.toString());
        }
    }

    /** 23:55 report: "A9.4OB" (a zero read as the letter O) dropped an opponent's row and his chip. */
    @Test
    public void zeroReadAsLetterO() {
        assertEquals("A9.40B", ProfileParser.digits("A9.4OB"));
        assertEquals("16.42B", ProfileParser.digits("16.42B"));
        assertEquals("l6.42B", ProfileParser.digits("l6.42B"));   // an icon read as "l" before the number stays a letter
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("mlkit_list_20261112_2355"), 1272);
        StringBuilder sb = new StringBuilder();
        for (ChallengeParser.Row r : rows) sb.append(r.name).append(' ').append(PvpSim.k(r.power)).append(" +").append(r.stars).append("; ");
        assertEquals(String.format("%s 18.58B +5; %s 46.57B +4; %s 9.40B +3; %s 8.76B +2; %s 24.45B +1; ", Fixtures.name("oppx"),
                Fixtures.name("oppy"), Fixtures.name("oppd"), Fixtures.name("oppz"), Fixtures.name("oppaa")), sb.toString());
    }

    /** A melee opponent that dies while walking in lands no hit: "4 vs 3 hits" is still a sure win. */
    @Test
    public void meleeDiesWalkingIn() {
        PvpSim.Fighter me = new PvpSim.Fighter();
        me.name = "ben"; me.hit = 50000; me.maxHp = 150000; me.ranged = true; me.attackSpeed = 120; me.doubleHit = 100;
        PvpSim.Fighter op = new PvpSim.Fighter();
        op.name = "o"; op.hit = 62000; op.maxHp = 151500; op.ranged = false; op.attackSpeed = 38;
        PvpSim.Result r = PvpSim.simulate(me, op, 500, 1);
        assertEquals(4, r.myHits);
        assertEquals(3, r.theirHits);
        assertTrue(r.win > 0.99);
        assertTrue("landed " + r.theirLanded, r.theirLanded < 0.5);
    }

    /** An opponent (2026-11-13): Melee and Ranged Damage both on the profile, an Ice Javelin: the kind is not known. */
    @Test
    public void bothDamageKindsMeanUnknownWeapon() {
        ProfileParser.Profile opponentF = ProfileParser.parse(Fixtures.words("5493ac4b"), 1182, 2576);   // +86.58% Melee, +24.42% Ranged
        OpponentModel.Estimate e = OpponentModel.estimate(opponentF);
        assertFalse(e.kindSure);
        assertTrue(OpponentModel.estimate(opponentF, true).fighter.ranged);
        assertFalse(OpponentModel.estimate(opponentF, false).fighter.ranged);
        ProfileParser.Profile opponentB = ProfileParser.parse(Fixtures.words("e42b5639"), 1182, 2576);   // Ranged only
        assertTrue(OpponentModel.estimate(opponentB).kindSure);
    }

    /** 2026-11-13 14:00: "16.18T" (a trillion) dropped an opponent's row. */
    @Test
    public void trillionPower() {
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("mlkit_list_20261113_1400"), 1272);
        StringBuilder sb = new StringBuilder();
        for (ChallengeParser.Row r : rows) sb.append(r.name).append(' ').append(PvpSim.k(r.power)).append(" +").append(r.stars).append("; ");
        assertTrue(sb.toString(), sb.toString().contains(Fixtures.name("oppab") + " 16.18T +4; "));
        assertEquals(5, rows.size());
    }

    /** All the game's suffixes: K M B T q Q s S O N D, then aa ab ... */
    @Test
    public void gameSuffixes() {
        String[] u = {"K", "M", "B", "T", "q", "Q", "s", "S", "O", "N", "D", "aa", "ab", "ba"};
        double[] e = {1e3, 1e6, 1e9, 1e12, 1e15, 1e18, 1e21, 1e24, 1e27, 1e30, 1e33, 1e36, 1e39, 1e36 * Math.pow(1000, 26)};
        for (int i = 0; i < u.length; i++)
            assertEquals(u[i], 2.5 * e[i], ProfileParser.powerValue(new PickParser.Box("A2.5" + u[i], 0, 0, 10, 10)), e[i] * 1e-9);
        assertEquals(9.4e9, ProfileParser.powerValue(new PickParser.Box("A9.4OB", 0, 0, 10, 10)), 1);
        assertEquals(1.2e27, ProfileParser.powerValue(new PickParser.Box("1.2O", 0, 0, 10, 10)), 1e18);
        assertEquals(6.97e9, ProfileParser.powerValue(new PickParser.Box("6.97b", 0, 0, 10, 10)), 1);
        assertEquals(-1, ProfileParser.powerValue(new PickParser.Box("3h", 0, 0, 10, 10)), 0);
        assertEquals(-1, ProfileParser.powerValue(new PickParser.Box("Opponent", 0, 0, 10, 10)), 0);
        assertEquals("1.23q", PvpSim.k(1.23e15));
    }

    /** q / Q (and s / S) are 1000x apart; when OCR may have mixed up the case, the gear or the other rows decide. */
    @Test
    public void suffixCaseFromContext() {
        double[] alts = ProfileParser.powerCandidates(new PickParser.Box("A1.5q", 0, 0, 10, 10));
        assertEquals(2, alts.length);
        assertEquals(1.5e15, alts[0], 1);
        assertEquals(1.5e18, alts[1], 1e3);
        assertEquals(1.5e18, ProfileParser.closest(alts, 9e17), 1e3);
        assertEquals(1, ProfileParser.powerCandidates(new PickParser.Box("16.18T", 0, 0, 10, 10)).length);
        // the list: a row read as "50.0Q" among rows of 34q .. 436q is taken as 50.0q
        List<PickParser.Box> boxes = new java.util.ArrayList<>(Fixtures.boxes("mlkit_list_20261113_1400"));
        for (int i = 0; i < boxes.size(); i++) {
            PickParser.Box b = boxes.get(i);
            String t = b.text.endsWith("B") && !b.text.equals("15.92B") ? b.text.replace("B", "q")
                    : b.text.equals("A16.18T") ? "A50.0Q" : b.text;
            if (!t.equals(b.text)) boxes.set(i, new PickParser.Box(t, b.l, b.t, b.r, b.b));
        }
        for (ChallengeParser.Row r : ChallengeParser.parse(boxes, 1272))
            assertTrue(r.name + " " + r.power, r.power > 1e15 && r.power < 1e18);
        // the profile: gear that explains about 1e9 picks "B"-level over a 1000x reading
        ProfileParser.Profile opponentF = ProfileParser.parse(Fixtures.words("5493ac4b"), 1182, 2576);
        double real = opponentF.power;
        opponentF.powerAlts = new double[]{real * 1000, real};
        opponentF.power = real * 1000;
        OpponentModel.Estimate e = OpponentModel.estimate(opponentF);
        assertEquals(real, opponentF.power, 1);
        assertTrue(e.notes.toString(), e.notes.toString().contains("power unit"));
    }

    /** An opponent (2026-11-13): "+130.84% Double Hit Chance" read as "•130.84%", "+3.06%" as "+3.06l". */
    @Test
    public void profileStatSignMisread() {
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.boxes("mlkit_profile_oppa_20261113"), 1272, 2772);
        assertNotNull(p);
        assertEquals(Fixtures.name("oppa"), p.name);
        assertEquals(130.84, p.stats.get(Item.DOUBLE_HIT), 1e-9);
        assertEquals(3.06, p.stats.get(Item.CRIT_CHANCE), 1e-9);
        assertEquals(31.31, p.stats.get(Item.LIFESTEAL), 1e-9);
        assertEquals(8, p.stats.size());
        // the profile's "Companion Damage" line is no pet popup
        assertFalse(CompanionParser.looksLikePetPopup(Fixtures.boxes("mlkit_profile_oppa_20261113")));
    }
}
