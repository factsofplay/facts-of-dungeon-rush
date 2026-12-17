package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** The weapon on a profile's weapon tile, from weapon pictures learned on the phone (IconBank). */
public class WeaponMatcherTest {
    @org.junit.After
    public void emptyBank() {
        IconBank.use(new IconBank());
    }

    static String weapon(ProfileParser.Profile p, String img) throws Exception {
        BadgeSampler.Pixels px = EnchantScreenTest.image(img);
        ProfileParser.samplePixels(p, px);
        ProfileParser.Tile t = p.tiles[0];
        WeaponMatcher.Match m = WeaponMatcher.match(px, t.cx, t.cy, p.pitch, t.rarity);
        return m == null ? "?" : m.name + (m.ranged ? " R" : " M");
    }

    /**
     * Each profile read with the weapons learned from all the other test screens. None of them carries another
     * player's weapon at the same rarity, so every tile stays unread: a weapon not learned is never guessed.
     */
    @Test
    public void weaponsNotLearnedAreNotGuessed() throws Exception {
        Object[][] cases = {
                {GlyphReaderTest.profile(568, 1074, 715, 1111), "profile_oppc_20261113"},
                {GlyphReaderTest.profile(551, 1156, 729, 1194), "profile_mloqr_20261113"},
                {GlyphReaderTest.profile(562, 1115, 719, 1153), "profile_oppd_20261112"},
                {GlyphReaderTest.profile(545, 1074, 735, 1111), "profile_oppe_20261113"},
                {ProfileParser.parse(Fixtures.words("e42b5639"), 1182, 2576), "profile_oppb_20261112"},
                {ProfileParser.parse(Fixtures.words("5493ac4b"), 1182, 2576), "profile_oppf_20261112"},
                {ProfileParser.parse(Fixtures.words("f27dcfa5"), 1182, 2576), "profile_oppa_20261115"},
                {ProfileParser.parse(Fixtures.words("97cab86f"), 1182, 2576), "profile_oppg_clanwar_20261115"}};
        StringBuilder sb = new StringBuilder();
        for (Object[] c : cases) {
            IconBank.use(IconLessons.bankWithout((String) c[1]));
            sb.append(weapon((ProfileParser.Profile) c[0], "img/" + c[1] + ".png")).append("; ");
        }
        assertEquals("?; ?; ?; ?; ?; ?; ?; ?; ", sb.toString());
    }

    /** A weapon learned from one screen is read on another: the item pictures share one frame (IconLearner.TILE_FRAME). */
    @Test
    public void learnedPictureFitsAnotherScreensTile() throws Exception {
        // an opponent's Knight Cloak: learned from its popup, found on his profile's cloak tile (and on no other tile)
        BadgeSampler.Pixels pop = TestImage.load("img/popup_oppb_cloak_20261112.png");
        float[] pic = OtherItemParser.pictureCorner(java.util.Collections.singletonList(new PickParser.Box("LvI7", 222, 1446, 321, 1481)), 1182, pop);
        WeaponMatcher.Icon ic = IconLearner.cutTile(pop, pic[0] - pic[2] / 2, pic[1] + pic[2] / 2, pic[2]);
        ic.scale = IconLearner.TILE_FRAME;
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("e42b5639"), 1182, 2576);
        BadgeSampler.Pixels px = TestImage.load("img/profile_oppb_20261112.png");
        ProfileParser.refineGrid(p, px);
        double[] sc = new double[8];
        for (int i = 0; i < 8; i++) sc[i] = WeaponMatcher.place(px, p.tiles[i].cx, p.tiles[i].cy, p.pitch, ic);
        assertTrue(java.util.Arrays.toString(sc), sc[7] < WeaponMatcher.SURE_SCORE);
        for (int i = 0; i < 7; i++) assertTrue(java.util.Arrays.toString(sc), sc[i] > WeaponMatcher.MAX_SCORE);
    }

    static String levels(ProfileParser.Profile p, String img) throws Exception {
        BadgeSampler.Pixels px = EnchantScreenTest.image(img);
        ProfileParser.refineGrid(p, px);
        StringBuilder sb = new StringBuilder();
        for (ProfileParser.Tile t : p.tiles) {
            Integer v = GlyphReader.readLevel(px, t.cx, t.cy, p.pitch);
            sb.append(sb.length() > 0 ? "," : "").append(v == null ? "-" : v);
        }
        return sb.toString();
    }

    /** Levels read with templates learned from the other screenshots (the five read ones held out). */
    @Test
    public void levelsFromDigits() throws Exception {
        // "-" = not read (then ML Kit or the power fit decides); no wrong number anywhere. mloqr's cloak 33 and an opponent's
        // gloves 1 are read since icon art touching the region's top is cleared (both right: Leather Cloak Lvl 33, Lvl 1)
        GlyphReaderTest.learnExcept("img/profile_oppc_20261113.png", "img/profile_mloqr_20261113.png",
                "img/profile_oppd_20261112.png", "img/profile_oppe_20261113.png", "img/profile_oppb_20261112.png");
        try {
            assertEquals("24,16,1,33,8,3,6,21 | 103,104,100,2,98,98,98,33 | 92,1,1,17,100,100,91,- | 1,11,1,31,1,5,1,- | 1,7,7,9,1,8,1,7",
                    levels(GlyphReaderTest.profile(568, 1074, 715, 1111), "img/profile_oppc_20261113.png")
                    + " | " + levels(GlyphReaderTest.profile(551, 1156, 729, 1194), "img/profile_mloqr_20261113.png")
                    + " | " + levels(GlyphReaderTest.profile(562, 1115, 719, 1153), "img/profile_oppd_20261112.png")
                    + " | " + levels(GlyphReaderTest.profile(545, 1074, 735, 1111), "img/profile_oppe_20261113.png")
                    + " | " + levels(ProfileParser.parse(Fixtures.words("e42b5639"), 1182, 2576), "img/profile_oppb_20261112.png"));
        } finally {
            GlyphReaderTest.forget();
        }
    }

    /** Two readings of the same profile: the second fills what it missed from the first. */
    @Test
    public void framesAddUp() {
        ProfileParser.Profile a = GlyphReaderTest.profile(568, 1074, 715, 1111), b = GlyphReaderTest.profile(568, 1074, 715, 1111);
        a.tiles[0].levels.add(24);
        a.tiles[2].levels.add(1);
        a.tiles[1].levels.add(16);
        b.tiles[1].levels.add(6);
        b.tiles[1].levels.add(16);        // ambiguous "lv16" in this frame
        b.tiles[2].levels.add(1);
        a.weaponName = "Dread Dagger";
        a.weaponRanged = false;
        ProfileParser.fillFrom(b, a);
        assertEquals("[24]", b.tiles[0].levels.toString());
        assertEquals("[16]", b.tiles[1].levels.toString());
        assertEquals("[1]", b.tiles[2].levels.toString());
        assertEquals(Boolean.FALSE, b.weaponRanged);
    }

    /** With the weapon known from its icon, the model no longer guesses the kind from the stats. */
    @Test
    public void weaponDecidesTheKind() throws Exception {
        // the dagger learned from this very tile (as his weapon popup would name it): the point here is the model
        IconBank b = new IconBank();
        IconLessons.Lesson l = IconLessons.weaponTile("profile_oppc_20261113", GlyphReaderTest.profile(568, 1074, 715, 1111), "Dread Dagger", false);
        b.addWeapon(l.name, l.rarity, l.ranged, l.icon);
        IconBank.use(b);
        ProfileParser.Profile p = GlyphReaderTest.profile(568, 1074, 715, 1111);
        p.stats.put(Item.MELEE, 201.66);
        p.stats.put(Item.RANGED, 13.87);
        ProfileParser.samplePixels(p, EnchantScreenTest.image("img/profile_oppc_20261113.png"));
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertTrue(e.kindSure);
        assertFalse(e.fighter.ranged);
        assertEquals("Dread Dagger", e.weapon);
        assertFalse(e.notes.toString(), e.notes.toString().contains("Dread Dagger"));
    }

    /** An opponent on the maintainer's 1272 x 2772 phone: the crossbow sits 0.10 of a tile off the centre the OCR boxes give. */
    @org.junit.Test
    public void opponentKCrossbowOffCentre() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/oppk_tiles_1272.png");
        // learned at the tile's true centre (refined grid), read from the centre the OCR boxes give
        IconBank b = new IconBank();
        IconLessons.Lesson l = IconLessons.weaponTile("oppk_tiles_1272", ProfileParser.parse(Fixtures.boxes("profile_oppk_q"), 1272, 2772), "Eternal Crossbow", true);
        b.addWeapon(l.name, l.rarity, l.ranged, l.icon);
        IconBank.use(b);
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.boxes("profile_oppk_q"), 1272, 2772);
        ProfileParser.samplePixels(p, px);
        org.junit.Assert.assertEquals("Eternal Crossbow", p.weaponName);
    }
}
