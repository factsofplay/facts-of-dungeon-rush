package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** An opponent (2026-11-15): her Ancient necklace's small "Lvl 1" is missed by OCR in most frames. */
public class AncientNecklaceLevelTest {
    @Test
    public void necklaceLevel() throws Exception {
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("f27dcfa5"), 1182, 2576);
        // the level digits from templates learned on the other screenshots
        GlyphReaderTest.learnExcept("img/profile_oppa_20261115.png");
        try {
            ProfileParser.samplePixels(p, EnchantScreenTest.image("img/profile_oppa_20261115.png"));
        } finally {
            GlyphReaderTest.forget();
        }
        StringBuilder sb = new StringBuilder();
        for (ProfileParser.Tile t : p.tiles) sb.append(t).append("; ");
        System.out.println(sb);
        assertEquals(sb.toString(), "[1]", p.tiles[5].levels.toString());
    }
}
