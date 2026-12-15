package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Another player's profile: the tile rarities and rune badges from the pixels, on a painted screen. The OCR text of a
 * real profile places the tiles; the tiles are painted in the game's rarity colours and the chips in the rune
 * tiers' colours (the "+N" boxes are taken out, as when ML Kit misses them).
 */
public class ProfilePixelsTest {
    static final int BACKGROUND = TestCanvas.rgb(22, 20, 24);
    /** Half the painted tile, in tile spacings: the rarity ring is sampled inside it, the badge corner stays outside. */
    static final float TILE_HALF = 0.33f;

    @Before
    @After
    public void noScreenSize() {
        Ui.screen(0, 0);
    }

    static ProfileParser.Profile profileWithoutBadgeText() {
        List<PickParser.Box> boxes = new ArrayList<>();
        for (PickParser.Box b : Fixtures.words("e42b5639")) if (!b.text.matches("^\\+\\d+$")) boxes.add(b);
        ProfileParser.Profile p = ProfileParser.parse(boxes, 1182, 2576);
        assertNotNull(p);
        for (ProfileParser.Tile t : p.tiles) assertNull(t.rune);
        return p;
    }

    /** Tiles of the given rarities and chips of the given rune tiers (0: no chip), the power text in green or grey. */
    static TestCanvas paint(ProfileParser.Profile p, int[] rarity, int[] rune, boolean powerGreen) {
        TestCanvas c = new TestCanvas(1182, 2576, BACKGROUND);
        int s = p.pitch;
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = p.tiles[i];
            c.square(t.cx, t.cy, Math.round(TILE_HALF * s), TestCanvas.rgb(ProfileParser.RARITY_RGB[rarity[i]]));
            if (rune[i] > 0)
                c.square(t.cx - Math.round(0.424f * s), t.cy - Math.round(0.43f * s), Math.round(0.12f * s),
                        TestCanvas.rgb(ProfileParser.RARITY_RGB[rune[i] - 1]));
        }
        PickParser.Box pw = p.powerBox;
        c.rect(pw.l, pw.t, pw.r, pw.b, powerGreen ? TestCanvas.rgb(60, 235, 70) : TestCanvas.rgb(90, 120, 90));
        return c;
    }

    @Test
    public void rarityFromTheTileAndRuneFromTheChip() {
        ProfileParser.Profile p = profileWithoutBadgeText();
        int[] rarity = {6, 5, 5, 4, 6, 5, 6, 2};
        int[] rune = {5, 1, 1, 1, 2, 1, 2, 0};
        TestCanvas c = paint(p, rarity, rune, true);
        int[] before = new int[8];
        for (int i = 0; i < 8; i++) before[i] = p.tiles[i].cx;
        ProfileParser.samplePixels(p, c.pixels());
        for (int i = 0; i < 8; i++) {
            assertEquals("tile " + i, Integer.valueOf(rarity[i]), p.tiles[i].rarity);
            assertEquals("rune " + i, Integer.valueOf(rune[i]), p.tiles[i].rune);
            // the painted grid has the parsed spacing: the tiles stay where the text put them
            assertEquals("tile " + i, before[i], p.tiles[i].cx);
        }
        assertTrue(p.describe(), p.describe().contains("Weapon Artifact"));
        assertFalse(ProfileParser.dimmed(p, c.pixels()));
    }

    @Test
    public void aDimmedPopupAndUnknownColoursLeaveTheTilesOpen() {
        ProfileParser.Profile p = profileWithoutBadgeText();
        // the power text is not bright green: a popup over the profile dims it
        TestCanvas c = paint(p, new int[]{6, 5, 5, 4, 6, 5, 6, 2}, new int[8], false);
        assertTrue(ProfileParser.dimmed(p, c.pixels()));
        // a tile of no rarity colour stays unknown
        ProfileParser.Tile t0 = p.tiles[0];
        c.square(t0.cx, t0.cy, Math.round(TILE_HALF * p.pitch), TestCanvas.rgb(10, 120, 10));
        ProfileParser.samplePixels(p, c.pixels());
        assertNull(p.tiles[0].rarity);
        assertEquals(Integer.valueOf(5), p.tiles[1].rarity);
        // no chip: the dark corner is no rune
        for (int i = 0; i < 8; i++) assertEquals("rune " + i, Integer.valueOf(0), p.tiles[i].rune);
    }

    @Test
    public void nearestRarityHasATolerance() {
        for (int i = 0; i < ProfileParser.RARITY_RGB.length; i++) {
            int[] c = ProfileParser.RARITY_RGB[i];
            assertEquals(Integer.valueOf(i), ProfileParser.nearestRarity(TestCanvas.rgb(Math.min(255, c[0] + 8), c[1], Math.max(0, c[2] - 8)), 30));
        }
        assertNull(ProfileParser.nearestRarity(TestCanvas.rgb(0, 0, 0), 30));
    }
}
