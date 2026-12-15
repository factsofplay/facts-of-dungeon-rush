package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.After;
import org.junit.Test;

/**
 * The icon store and loader (IconBank) and the template cut (IconLearner), on synthetic screens drawn here (no game
 * data): item tiles as squares of a rarity colour with an outline, simple shapes as their art, a white "Lvl" bar at
 * the bottom and a badge at the top left; pet circles with a shape on their fill.
 */
public class IconLearnerTest {

    static final int BG = 0x2E2C2D;

    @After
    public void emptyBank() {
        IconBank.use(new IconBank());
        IconLearner.forgetSeen();
    }

    /** A screen: the popup's dark background, things drawn where asked. */
    static final class Screen implements BadgeSampler.Pixels {
        final int w, h;
        final int[] rgb;

        Screen(int w, int h) {
            this.w = w; this.h = h;
            rgb = new int[w * h];
            Arrays.fill(rgb, BG);
        }

        @Override public int width() { return w; }
        @Override public int height() { return h; }
        @Override public int rgb(int x, int y) { return x < 0 || y < 0 || x >= w || y >= h ? 0 : rgb[y * w + x]; }

        void fill(double x0, double y0, double x1, double y1, int c) {
            for (int y = (int) y0; y < (int) y1; y++)
                for (int x = (int) x0; x < (int) x1; x++) if (x >= 0 && y >= 0 && x < w && y < h) rgb[y * w + x] = c;
        }

        /** An item tile of this side centred at (cx, cy), its art one of the shapes below. */
        void tile(double cx, double cy, double side, int rarityRgb, int shape, boolean badge) {
            double x0 = cx - side / 2, y0 = cy - side / 2;
            fill(x0, y0, x0 + side, y0 + side, 0x101010);
            fill(x0 + 0.05 * side, y0 + 0.05 * side, x0 + 0.95 * side, y0 + 0.95 * side, rarityRgb);
            art(x0, y0, side, shape);
            fill(x0 + 0.2 * side, y0 + 0.72 * side, x0 + 0.8 * side, y0 + 0.88 * side, 0xFFFFFF);   // "Lvl N"
            if (badge) fill(x0 - 0.05 * side, y0 - 0.05 * side, x0 + 0.2 * side, y0 + 0.18 * side, 0xF0C040);
        }

        /** A pet circle of diameter d centred at (cx, cy). */
        void circle(double cx, double cy, double d, int fillRgb, int shape) {
            for (int y = (int) (cy - d / 2); y < cy + d / 2; y++)
                for (int x = (int) (cx - d / 2); x < cx + d / 2; x++) {
                    double r = Math.hypot(x - cx, y - cy);
                    if (r <= d / 2) rgb[y * w + x] = r > 0.45 * d ? 0x101010 : fillRgb;
                }
            art(cx - d / 2, cy - d / 2, d, shape);
        }

        /** Three plain shapes in different colours, inside the frame's upper middle. */
        void art(double x0, double y0, double side, int shape) {
            if (shape == 0) {   // a red diagonal bar
                for (int i = 0; i < 40; i++) {
                    double t = i / 40.0;
                    fill(x0 + (0.22 + 0.42 * t) * side, y0 + (0.46 - 0.26 * t) * side, x0 + (0.36 + 0.42 * t) * side, y0 + (0.62 - 0.26 * t) * side, 0xC02020);
                }
            } else if (shape == 1) {   // a green block with a dark core
                fill(x0 + 0.30 * side, y0 + 0.22 * side, x0 + 0.70 * side, y0 + 0.60 * side, 0x20A040);
                fill(x0 + 0.42 * side, y0 + 0.34 * side, x0 + 0.58 * side, y0 + 0.48 * side, 0x103010);
            } else {   // a blue cross
                fill(x0 + 0.42 * side, y0 + 0.20 * side, x0 + 0.58 * side, y0 + 0.62 * side, 0x2040D0);
                fill(x0 + 0.28 * side, y0 + 0.33 * side, x0 + 0.72 * side, y0 + 0.49 * side, 0x2040D0);
            }
        }
    }

    static final int GOLD = 0xFFB236, RED = 0xE66161;

    static WeaponMatcher.Icon learnTile(Screen s, double cx, double cy, double side) {
        WeaponMatcher.Icon ic = IconLearner.cutTile(s, cx, cy, side);
        ic.scale = IconLearner.TILE_FRAME;
        return ic;
    }

    /** Leaves out the background, the level label and the badge: only the art's colours are in the template. */
    @Test
    public void templateKeepsOnlyTheArt() {
        Screen s = new Screen(600, 400);
        s.tile(150, 150, 200, GOLD, 0, true);
        WeaponMatcher.Icon ic = IconLearner.cutTile(s, 150, 150, 200);
        assertTrue("pixels " + ic.x.length, ic.x.length >= IconLearner.MIN_PIXELS);
        for (int i = 0; i < ic.x.length; i++) {
            assertEquals(0xC02020, ic.rgb[i]);
            assertTrue(ic.y[i] <= 0.64f);
            assertFalse(ic.x[i] < 0.30f && ic.y[i] < 0.30f);
        }
        // a tile with no art teaches nothing
        Screen empty = new Screen(600, 400);
        empty.tile(150, 150, 200, GOLD, 0, false);
        empty.fill(60, 60, 240, 190, GOLD);
        assertEquals(0, IconLearner.cutTile(empty, 150, 150, 200).x.length);
    }

    /**
     * Learned from a large popup picture, read on a small profile tile; a weapon not learned is not guessed, and with
     * one kind learned in the rarity a poor fit does not pass.
     */
    @Test
    public void learnedFromPopupReadOnProfile() {
        Screen pop = new Screen(800, 400);
        pop.tile(150, 200, 220, GOLD, 0, false);   // ranged
        pop.tile(450, 200, 220, GOLD, 1, false);   // melee
        IconBank b = new IconBank();
        b.addWeapon("Bar Bow", 9, true, learnTile(pop, 150, 200, 220));
        IconBank.use(b);
        int pitch = 174;
        double side = IconLearner.TILE_FRAME * pitch;
        Screen prof = new Screen(1182, 600);
        prof.tile(300, 300, side, GOLD, 0, true);
        prof.tile(600, 300, side, GOLD, 1, true);
        prof.tile(900, 300, side, GOLD, 2, true);
        WeaponMatcher.Match m = WeaponMatcher.match(prof, 300, 300, pitch, 9);
        assertNotNull(m);
        assertEquals("Bar Bow", m.name);
        assertTrue(m.ranged);
        // only the ranged one learned: the block (melee) and the cross are not guessed as it
        assertNull(WeaponMatcher.match(prof, 600, 300, pitch, 9));
        assertNull(WeaponMatcher.match(prof, 900, 300, pitch, 9));
        // another rarity: nothing learned there
        assertNull(WeaponMatcher.match(prof, 300, 300, pitch, 8));
        // both kinds learned: each tile its own, the cross still unread
        b.addWeapon("Green Club", 9, false, learnTile(pop, 450, 200, 220));
        assertEquals("Green Club", WeaponMatcher.match(prof, 600, 300, pitch, 9).name);
        assertFalse(WeaponMatcher.match(prof, 600, 300, pitch, 9).ranged);
        assertEquals("Bar Bow", WeaponMatcher.match(prof, 300, 300, pitch, 9).name);
        assertNull(WeaponMatcher.match(prof, 900, 300, pitch, 9));
    }

    /** Pets: a circle learned on one profile is read on another; a pet not learned is left out. */
    @Test
    public void petCircles() {
        Screen a = new Screen(1182, 400), c = new Screen(1182, 400);
        int d = 101;
        a.circle(400, 200, d, 0x45C4FF, 0);
        a.circle(600, 200, d, 0x45C4FF, 1);
        c.circle(500, 200, d, 0x45C4FF, 0);
        c.circle(700, 200, d, 0x45C4FF, 2);
        IconBank b = new IconBank();
        b.addPet("Storm Eye", IconLearner.cutCircle(a, 400, 200, d));
        IconBank.use(b);
        PetMatcher.Match m = PetMatcher.match(c, 500, 200, d);
        assertNotNull(m);
        assertEquals("Storm Eye", m.def.name);
        assertNull(PetMatcher.match(c, 700, 200, d));
        b.addPet("Flame Wing", IconLearner.cutCircle(a, 600, 200, d));
        assertEquals("Storm Eye", PetMatcher.match(c, 500, 200, d).def.name);
        assertNull(PetMatcher.match(c, 700, 200, d));
    }

    /** A pet popup's picture picks its circle among the three; a circle another learned pet claims is skipped. */
    @Test
    public void popupPicksItsCircle() {
        Screen prof = new Screen(1182, 400);
        int d = 101;
        IconLearner.Seen seen = new IconLearner.Seen();
        seen.petPx = prof;
        seen.y = 200;
        seen.d = d;
        seen.xs = new int[]{471, 591, 711};
        prof.circle(471, 200, d, 0xA288F2, 2);
        prof.circle(591, 200, d, 0xA288F2, 0);
        prof.circle(711, 200, d, 0xA288F2, 1);
        Screen pop = new Screen(600, 400);
        pop.tile(200, 200, 168, 0xFFDD61, 0, false);
        WeaponMatcher.Icon art = IconLearner.cutTile(pop, 200, 200, 168);
        assertEquals(1, IconLearner.pickCircle(seen, art, "Storm Eye"));
        Screen pop2 = new Screen(600, 400);
        pop2.tile(200, 200, 168, 0xFFDD61, 1, false);
        assertEquals(2, IconLearner.pickCircle(seen, IconLearner.cutTile(pop2, 200, 200, 168), "Frost Claw"));
    }

    /** Saved and loaded: the same templates and counts; the summary carries counts only. */
    @Test
    public void saveLoadAndCounts() {
        Screen pop = new Screen(800, 400);
        pop.tile(150, 200, 220, GOLD, 0, false);
        pop.tile(450, 200, 220, RED, 1, false);
        IconBank b = new IconBank();
        b.addWeapon("Bar Bow", 9, true, learnTile(pop, 150, 200, 220));
        b.addWeapon("Green Club", 8, false, learnTile(pop, 450, 200, 220));
        Screen a = new Screen(1182, 400);
        a.circle(400, 200, 101, 0x45C4FF, 2);
        b.addPet("Storm Eye", IconLearner.cutCircle(a, 400, 200, 101));
        assertTrue(b.takeChanged());
        assertFalse(b.takeChanged());
        assertEquals("[2, 1, " + Pets.DEFS.length + ", 3, 3]", Arrays.toString(b.counts()));
        assertEquals(1, b.weaponsPerRarity()[9]);
        assertEquals(1, b.weaponsPerRarity()[8]);
        String sum = b.summary();
        assertEquals("2 weapons learned (Immortal 1, Divine 1); 1/" + Pets.DEFS.length + " pets learned (3 templates from 3 lessons)", sum);

        String text = b.save();
        IconBank c = IconBank.load(text);
        assertEquals(text, c.save());
        assertEquals(Arrays.toString(b.counts()), Arrays.toString(c.counts()));
        assertEquals(IconLearner.TILE_FRAME, c.weapons().get(0).scale, 1e-4);
        assertTrue(c.weapons().get(0).ranged);
        assertEquals(9, c.weapons().get(0).rarity);
        // read back, the learned weapon is found again
        IconBank.use(c);
        Screen prof = new Screen(1182, 600);
        prof.tile(300, 300, IconLearner.TILE_FRAME * 174, GOLD, 0, true);
        assertEquals("Bar Bow", WeaponMatcher.match(prof, 300, 300, 174, 9).name);
        // nothing readable: an empty bank
        assertEquals(0, IconBank.load(null).counts()[3]);
        assertEquals(0, IconBank.load("something else").counts()[3]);
        assertEquals(0, IconBank.load("icons 1\nW\tx\tnine\tR\t0.8\t0000ffffff\n").counts()[3]);
    }

    /** At most MAX_SAMPLES templates per weapon; more lessons of it are not kept. */
    @Test
    public void samplesAreCapped() {
        Screen pop = new Screen(800, 400);
        pop.tile(150, 200, 220, GOLD, 0, false);
        IconBank b = new IconBank();
        for (int i = 0; i < IconBank.MAX_SAMPLES + 3; i++) b.addWeapon("Bar Bow", 9, true, learnTile(pop, 150, 200, 220));
        assertEquals(IconBank.MAX_SAMPLES, b.counts()[3]);
        assertTrue(b.full(true, "Bar Bow", 9));
        assertFalse(b.full(true, "Bar Bow", 8));
    }

    /** An item popup on a test screen (Tyrant Staff, "[Range]"): the weapon is learned with its rarity and kind. */
    @Test
    public void itemPopupTeaches() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/popup_oppr_staff_20261125.png");
        java.util.List<PickParser.Box> words = OtherItemTest.logWords(
                "Immortal@516,1294 +8@435,1386 Tyrant@506,1386 Staff@678,1386 [Range]@820,1386 Damage@435,1458 128.58K@637,1454 CLvI8@189,1551");
        IconBank b = new IconBank();
        assertEquals("weapon Tyrant Staff", IconLearner.learn(b, words, px, 1182, null));
        assertEquals(1, b.weaponsPerRarity()[8]);
        assertTrue(b.weapons().get(0).ranged);
        // without the kind on screen it does not teach
        IconBank c = new IconBank();
        assertNull(IconLearner.learn(c, OtherItemTest.logWords(
                "Immortal@516,1294 +8@435,1386 Tyrant@506,1386 Staff@678,1386 Damage@435,1458 128.58K@637,1454 CLvI8@189,1551"), px, 1182, null));
        assertEquals(0, c.counts()[0]);
    }

    /** The Pick One cards: each card's picture is found under its header (both gloves: no weapon, nothing taught). */
    @Test
    public void pickOneCards() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/pick_font_c496b472.png");
        PickParser.Pick p = PickParser.parse(Fixtures.boxes("c496b472"));
        double[] l = IconLearner.cardPicture(px, p.leftHeader.cx(), p.leftHeader.b, p.leftChoose.t, 1182);
        double[] r = IconLearner.cardPicture(px, p.rightHeader.cx(), p.rightHeader.b, p.rightChoose.t, 1182);
        // checked by eye on the screenshot: pictures about 210..408 and 773..972 wide, 966..1165 high
        assertEquals(309, l[0], 6);
        assertEquals(1066, l[1], 6);
        assertEquals(200, l[2], 8);
        assertEquals(872, r[0], 6);
        assertEquals(1066, r[1], 6);
        IconBank b = new IconBank();
        assertEquals(0, IconLearner.learnPickOne(b, Fixtures.boxes("c496b472"), px, 1182));
        assertEquals(0, b.counts()[3]);
    }
}
