package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Test;

/**
 * Glyph templates learned from the other screenshots read the Enchantment screen's badge digits (see GlyphReaderTest).
 * Apart from GlyphReaderTest so that its slow cases run in different test JVMs.
 */
public class GlyphReaderEnchantTest {

    @After
    public void emptyBank() {
        GlyphReaderTest.forget();
    }

    /** The Enchantment screen's badge digits, the screenshot held out. */
    @Test
    public void enchantBadgeDigits() throws Exception {
        GlyphReaderTest.learnExcept("img/enchant_20261112.png");
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        StringBuilder d = new StringBuilder();
        for (Map.Entry<Slot, EnchantParser.Badge> e : BadgeSampler.sample("Enchantment", boxes, TestImage.load("img/enchant_20261112.png")).entrySet())
            d.append(e.getKey()).append('=').append(e.getValue().digits).append(' ');
        assertEquals("WEAPON=4 HELMET=3 GLOVES=4 WINGS=6 OFFHAND=1 NECKLACE=null RING=1 CLOAK=2 ", d.toString());
    }
}
