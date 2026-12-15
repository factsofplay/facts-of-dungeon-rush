package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The Enchantment screen's badges and owned runes from the pixels, on a painted screen: the OCR text of a real screen
 * places the spots, the chips are painted in the game's tier colours. The badge colour decides over the OCR digits,
 * an empty spot is no rune, a dimmed screen is not trusted.
 */
public class EnchantPixelsTest {
    /** The game's chip colour of each rune tier (tier n at n - 1). */
    static final int[][] TIER_RGB = {{202, 202, 202}, {224, 198, 157}, {181, 224, 92}, {69, 196, 255}, {255, 221, 97},
            {162, 136, 242}, {73, 168, 114}, {60, 74, 194}};
    static final int PANEL = TestCanvas.rgb(30, 28, 32);

    @Before
    @After
    public void noScreenSize() {
        Ui.screen(0, 0);
    }

    /** The screen of fixture f780f915 with a chip of the given tier at each slot's badge (0: none). */
    static TestCanvas paint(List<PickParser.Box> boxes, Map<Slot, Integer> tiers, int titleColour) {
        PickParser.Box title = EnchantParser.title(boxes);
        TestCanvas c = new TestCanvas(2 * title.cx(), 2576, PANEL);
        c.rect(title.l, title.t, title.r, title.b, titleColour);
        for (EnchantParser.Spot s : EnchantParser.badgeSpots(boxes)) {
            Integer tier = tiers.get(s.slot);
            if (tier != null && tier > 0) c.square(s.x, s.y, 2 * s.half + 2, TestCanvas.rgb(TIER_RGB[tier - 1]));
        }
        return c;
    }

    static Map<Slot, Integer> tiers(Object... slotTier) {
        Map<Slot, Integer> m = new java.util.EnumMap<>(Slot.class);
        for (int i = 0; i < slotTier.length; i += 2) m.put((Slot) slotTier[i], (Integer) slotTier[i + 1]);
        return m;
    }

    @Test
    public void chipColoursGiveTheLevelsAndAnEmptySpotIsNoRune() {
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        // the OCR read no wings badge; the painted chip has tier 6 there, and nothing at the necklace
        TestCanvas c = paint(boxes, tiers(Slot.WEAPON, 4, Slot.HELMET, 3, Slot.GLOVES, 4, Slot.WINGS, 6, Slot.OFFHAND, 1,
                Slot.RING, 1, Slot.CLOAK, 2), 0xFFFFFF);
        // three owned runes in the panel under the slots: tiers 3, 8, 1
        List<int[]> owned = EnchantParser.ownedSpots(boxes);
        int[][] ownedTiers = {{0, 3}, {1, 8}, {5, 1}};
        for (int[] o : ownedTiers) {
            int[] s = owned.get(o[0]);
            c.square(s[0], s[1], s[2] + 3, TestCanvas.rgb(TIER_RGB[o[1] - 1]));
        }
        EnchantParser.Badges badges = (EnchantParser.Badges) BadgeSampler.sample("Enchantment", boxes, c.pixels());
        Map<Slot, Integer> runes = EnchantParser.combine(EnchantParser.parse(boxes), badges);
        assertEquals("{WEAPON=4, HELMET=3, GLOVES=4, WINGS=6, OFFHAND=1, NECKLACE=0, RING=1, CLOAK=2}", runes.toString());
        assertEquals(Boolean.FALSE, badges.get(Slot.NECKLACE).present);
        assertEquals(java.util.Arrays.asList(8, 3, 1), badges.owned);
        assertTrue(EnchantParser.unread(EnchantParser.parse(boxes), badges).isEmpty());
    }

    @Test
    public void aChipOfNoKnownColourIsLeftOutAndListed() {
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        TestCanvas c = paint(boxes, tiers(Slot.WEAPON, 4), 0xFFFFFF);
        for (EnchantParser.Spot s : EnchantParser.badgeSpots(boxes))
            if (s.slot == Slot.NECKLACE) c.square(s.x, s.y, 2 * s.half + 2, TestCanvas.rgb(250, 0, 250));
        EnchantParser.Badges badges = (EnchantParser.Badges) BadgeSampler.sample("Enchantment", boxes, c.pixels());
        assertEquals(Boolean.TRUE, badges.get(Slot.NECKLACE).present);
        Map<Slot, Integer> runes = EnchantParser.combine(java.util.Collections.emptyMap(), badges);
        assertEquals(null, runes.get(Slot.NECKLACE));
        assertEquals(Integer.valueOf(4), runes.get(Slot.WEAPON));
        assertEquals(Integer.valueOf(0), runes.get(Slot.HELMET));
        assertEquals(java.util.Collections.singletonList("Necklace (color #F000F0)"),
                EnchantParser.unread(java.util.Collections.emptyMap(), badges));
        assertTrue(badges.owned.isEmpty());
    }

    @Test
    public void dimmedOrOtherScreensAreNotSampled() {
        List<PickParser.Box> boxes = Fixtures.boxes("f780f915");
        // a popup over the screen dims the title: the colours are not the badges' own
        assertNull(BadgeSampler.sample("Enchantment", boxes, paint(boxes, tiers(Slot.WEAPON, 4), TestCanvas.rgb(150, 150, 150)).pixels()));
        assertNull(BadgeSampler.sample("Pick One", boxes, paint(boxes, tiers(), 0xFFFFFF).pixels()));
        assertNull(BadgeSampler.sample(null, boxes, paint(boxes, tiers(), 0xFFFFFF).pixels()));
    }

    @Test
    public void colourAndPresenceRules() {
        // each tier's game colour, quantised like the sampled pixels, is its level
        for (int t = 1; t <= TIER_RGB.length; t++) {
            int[] c = TIER_RGB[t - 1];
            assertEquals(Integer.valueOf(t), EnchantParser.levelFromColor(TestCanvas.rgb(c[0] / 16 * 16, c[1] / 16 * 16, c[2] / 16 * 16)));
        }
        assertNull(EnchantParser.levelFromColor(-1));
        assertNull(EnchantParser.levelFromColor(TestCanvas.rgb(0, 0, 0)));
        assertEquals(Boolean.TRUE, EnchantParser.presence(0.65));
        assertEquals(Boolean.FALSE, EnchantParser.presence(0.0));
        assertNull(EnchantParser.presence(0.25));
    }
}
