package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Rune badge chip colours, quantised to 16 like the app does, as sampled from real screenshots. */
public class RuneColorTest {
    static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }

    @Test
    public void knownBadgeColours() {
        // profile screenshot 2026-11-12 01:54: +1 shield/ring, +2 cloak, +3 helmet, +4 bow, +6 wings
        assertEquals(Integer.valueOf(1), EnchantParser.levelFromColor(rgb(192, 192, 192)));
        assertEquals(Integer.valueOf(2), EnchantParser.levelFromColor(rgb(208, 192, 144)));
        assertEquals(Integer.valueOf(2), EnchantParser.levelFromColor(rgb(224, 192, 144)));
        assertEquals(Integer.valueOf(2), EnchantParser.levelFromColor(rgb(208, 192, 160)));
        assertEquals(Integer.valueOf(3), EnchantParser.levelFromColor(rgb(176, 224, 80)));
        assertEquals(Integer.valueOf(4), EnchantParser.levelFromColor(rgb(64, 192, 240)));
        assertEquals(Integer.valueOf(6), EnchantParser.levelFromColor(rgb(160, 128, 240)));
    }

    /** Every tier colour as the game draws it maps back to its tier. */
    @Test
    public void gameTierColours() {
        int[][] game = {{202, 202, 202}, {224, 198, 157}, {181, 224, 92}, {69, 196, 255}, {255, 221, 97}, {162, 136, 242},
                {73, 168, 114}, {60, 74, 194}, {230, 97, 97}, {255, 178, 54}, {100, 76, 173}};
        for (int i = 0; i < game.length; i++) {
            int[] c = game[i];
            int q = rgb(c[0] / 16 * 16, c[1] / 16 * 16, c[2] / 16 * 16);
            assertEquals("tier " + (i + 1), Integer.valueOf(i + 1), EnchantParser.levelFromColor(q));
        }
        // seen on screen 2026-11-11 for +8: one step darker in blue than the game colour
        assertEquals(Integer.valueOf(8), EnchantParser.levelFromColor(rgb(48, 64, 176)));
    }

    @Test
    public void unknownColourIsNotGuessed() {
        assertNull(EnchantParser.levelFromColor(rgb(0, 255, 0)));
    }
}
