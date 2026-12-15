package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.Map;


import org.junit.Test;

/** Rune levels from a real Enchantment screenshot: OCR text + badge pixels, like on the phone. */
public class EnchantScreenTest {

    /** A test screenshot (PNG crop, read without java.awt: see TestImage). */
    static BadgeSampler.Pixels image(String resource) throws Exception {
        return TestImage.load(resource);
    }

    /** 2026-11-12 01:58: bow +4, hat +3, gloves +4, wings +6, shield +1, ring +1, necklace none, cloak +2. */
    @Test
    public void runesFromScreenshot() throws Exception {
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        Map<Slot, EnchantParser.Badge> badges = BadgeSampler.sample("Enchantment", boxes, image("img/enchant_20261112.png"));
        Map<Slot, Integer> runes = EnchantParser.combine(EnchantParser.parse(boxes), badges);
        assertEquals("{WEAPON=4, HELMET=3, GLOVES=4, WINGS=6, OFFHAND=1, NECKLACE=0, RING=1, CLOAK=2}", runes.toString());
        // the badge digits, read with learned templates, are checked in GlyphReaderTest.enchantBadgeDigits
        // the colours alone give the same levels (ML Kit on the phone often reads no badge digits)
        for (Map.Entry<Slot, EnchantParser.Badge> e : badges.entrySet())
            if (Boolean.TRUE.equals(e.getValue().present))
                assertEquals(e.getKey().name(), runes.get(e.getKey()), EnchantParser.levelFromColor(e.getValue().rgb));
    }

    /** The same screen under the rune popup is dimmed: the pixels are not trusted. */
    @Test
    public void dimmedFrameIsIgnored() throws Exception {
        assertNull(BadgeSampler.sample("Enchantment", Fixtures.boxes("94c628dc"), image("img/enchant_popup_20261112.png")));
    }
}
