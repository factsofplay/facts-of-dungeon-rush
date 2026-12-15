package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Icon lessons from the test screenshots, as the phone would take them: a profile's weapon tile named by that
 * player's weapon popup, an item popup's own picture, and pet circles named by their pet popups. The labels are the
 * names the tests already check (WeaponMatcherTest, PetsTest, OtherPetTest). A test reads one image with a bank
 * learned from all the others (bankWithout): never from the image it reads.
 */
final class IconLessons {
    private IconLessons() {}

    static final class Lesson {
        String image, name;
        boolean weapon, ranged;
        int rarity;
        WeaponMatcher.Icon icon;
    }

    private static List<Lesson> all;

    /** A profile's weapon tile named as its popup names it. */
    static Lesson weaponTile(String image, ProfileParser.Profile p, String name, boolean ranged) throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/" + image + ".png");
        IconBank was = IconBank.current();
        IconBank.use(new IconBank());
        try {
            ProfileParser.samplePixels(p, px);
        } finally {
            IconBank.use(was);
        }
        ProfileParser.Tile t = p.tiles[0];
        Lesson l = new Lesson();
        l.image = image;
        l.name = name;
        l.weapon = true;
        l.ranged = ranged;
        l.rarity = t.rarity;
        l.icon = IconLearner.cutTile(px, t.cx, t.cy, IconLearner.TILE_FRAME * p.pitch);
        l.icon.scale = IconLearner.TILE_FRAME;
        return l;
    }

    /** Pet circles of one image, left to right, named by their popups. */
    static List<Lesson> petCircles(String image, String... names) throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/" + image + ".png");
        int[] row = PetMatcher.findRow(px, 1450, 1800);
        List<Lesson> out = new ArrayList<>();
        for (int k = -1; k <= 1; k++) {
            Lesson l = new Lesson();
            l.image = image;
            l.name = names[k + 1];
            int x = (int) Math.round(px.width() / 2.0 + Ui.w(k * PetMatcher.SPACING, px.width()));
            l.icon = IconLearner.cutCircle(px, x, row[0], row[1]);
            out.add(l);
        }
        return out;
    }

    static synchronized List<Lesson> all() throws Exception {
        if (all != null) return all;
        List<Lesson> ls = new ArrayList<>();
        ls.add(weaponTile("profile_oppb_20261112", ProfileParser.parse(Fixtures.words("e42b5639"), 1182, 2576), "Sacred Spear", true));
        ls.add(weaponTile("profile_oppf_20261112", ProfileParser.parse(Fixtures.words("5493ac4b"), 1182, 2576), "Wild Axe", false));
        ls.add(weaponTile("profile_oppa_20261115", ProfileParser.parse(Fixtures.words("f27dcfa5"), 1182, 2576), "Blizzard Greatsword", false));
        ls.add(weaponTile("profile_oppc_20261113", GlyphReaderTest.profile(568, 1074, 715, 1111), "Dread Dagger", false));
        ls.add(weaponTile("profile_mloqr_20261113", GlyphReaderTest.profile(551, 1156, 729, 1194), "Arcane Bow", true));
        ls.add(weaponTile("profile_oppd_20261112", GlyphReaderTest.profile(562, 1115, 719, 1153), "Knight Sword", false));
        ls.add(weaponTile("profile_oppe_20261113", GlyphReaderTest.profile(545, 1074, 735, 1111), "Ice Javelin", true));
        ls.add(weaponTile("oppk_tiles_1272", ProfileParser.parse(Fixtures.boxes("profile_oppk_q"), 1272, 2772), "Eternal Crossbow", true));
        // an item popup's own picture: Tyrant Staff [Range], Immortal (two of the same player's screens)
        for (String[] pp : new String[][]{
                {"popup_oppr_staff_20261125", "Immortal@516,1294 +8@435,1386 Tyrant@506,1386 Staff@678,1386 Damage@435,1458 Lvl@203,1447"},
                {"popup_oppr_staff2_20261125", "Immortal@516,1294 +8@435,1386 Tyrant@506,1386 Staff@678,1386 Damage@435,1458 128.58K@637,1454 CLvI8@189,1551"}}) {
            BadgeSampler.Pixels px = TestImage.load("img/" + pp[0] + ".png");
            float[] pic = OtherItemParser.pictureCorner(OtherItemTest.logWords(pp[1]), 1182, px);
            Lesson l = new Lesson();
            l.image = pp[0];
            l.name = "Tyrant Staff";
            l.weapon = true;
            l.ranged = true;
            l.rarity = 8;
            l.icon = IconLearner.cutTile(px, pic[0] - pic[2] / 2, pic[1] + pic[2] / 2, pic[2]);
            l.icon.scale = IconLearner.TILE_FRAME;
            ls.add(l);
        }
        ls.addAll(petCircles("pets_oppe_20261114", "Arcane Paw", "Vital Root", "Glacier Fist"));
        ls.addAll(petCircles("pets_opph_20261114", "Radiant Talon", "Celestial Mind", "Halo Hare"));
        ls.addAll(petCircles("pets_e42b5639_20261112", "Storm Eye", "Flame Wing", "Life Horn"));
        ls.addAll(petCircles("pets_5493ac4b_20261112", "Blaze Tail", "Frost Claw", "Storm Eye"));
        ls.addAll(petCircles("profile_oppa_20261115", "Arcane Paw", "Blaze Tail", "Storm Eye"));
        all = ls;
        return ls;
    }

    /** A bank learned from every lesson but those of the images named. */
    static IconBank bankWithout(String... images) throws Exception {
        Set<String> held = new HashSet<>(Arrays.asList(images));
        IconBank b = new IconBank();
        for (Lesson l : all()) {
            if (held.contains(l.image) || l.icon.x.length == 0) continue;
            WeaponMatcher.Icon ic = IconBank.decode(IconBank.encode(l.icon));
            ic.scale = l.icon.scale;
            if (l.weapon) b.addWeapon(l.name, l.rarity, l.ranged, ic);
            else b.addPet(l.name, ic);
        }
        return b;
    }
}
