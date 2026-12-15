package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The font reading of a Pick One card set against ML Kit's (PickFont.fix): a complete card corrects the item, an
 * incomplete one leaves it as ML Kit read it. The cards are built by hand; the font reader itself ships off.
 */
public class PickFontTest {
    static Item mythic(double damage) {
        Item it = Item.of("Crystal Gloves", damage, 0).add(Item.MELEE, 33.74).add(Item.LIFESTEAL, 15.5);
        it.rarity = "Mythic";
        it.level = 102;
        return it;
    }

    static CardReader.Card card(double damage, double health, Object... subs) {
        CardReader.Card c = new CardReader.Card();
        c.damage = damage;
        c.health = health;
        for (int i = 0; i < subs.length; i += 2) c.subs.put((String) subs[i], (Double) subs[i + 1]);
        return c;
    }

    @Test
    public void aCompleteCardThatAgreesChangesNothing() {
        Item it = mythic(4800);
        assertNull(PickFont.fix(it, card(4800, Double.NaN, Item.MELEE, 33.74, Item.LIFESTEAL, 15.5)));
        assertEquals(4800, it.flatDamage, 0);
    }

    @Test
    public void aCompleteCardCorrectsTheMainStatAndTheSubStats() {
        Item it = mythic(4080);   // "4.80K" read as "4.08K"
        String n = PickFont.fix(it, card(4800, Double.NaN, Item.MELEE, 38.74, Item.LIFESTEAL, 15.5));
        assertNotNull(n);
        assertTrue(n, n.startsWith("fixed from the font: Hasar 4.1K→4.8K"));
        assertEquals(4800, it.flatDamage, 0);
        assertEquals(38.74, it.get(Item.MELEE), 1e-9);
        // a health item read as a damage one turns into a health item
        Item hp = mythic(1000);
        PickFont.fix(hp, card(Double.NaN, 36430, Item.MELEE, 33.74, Item.LIFESTEAL, 15.5));
        assertEquals(0, hp.flatDamage, 0);
        assertEquals(36430, hp.flatHealth, 0);
    }

    @Test
    public void aLineOcrLostIsPutBack() {
        Item it = mythic(4800);
        it.pct.remove(Item.LIFESTEAL);
        it.unreadable = 1;
        String n = PickFont.fix(it, card(4800, Double.NaN, Item.MELEE, 33.74, Item.LIFESTEAL, 15.5));
        assertTrue(n, n.endsWith("(a line OCR could not read was read from the font)"));
        assertEquals(0, it.unreadable);
        assertEquals(15.5, it.get(Item.LIFESTEAL), 1e-9);
    }

    @Test
    public void anIncompleteCardLeavesTheItem() {
        Item it = mythic(4080);
        // one sub stat where a Mythic rolls two; no main stat; no sub stats
        assertNull(PickFont.fix(it, card(4800, Double.NaN, Item.MELEE, 38.74)));
        assertNull(PickFont.fix(it, card(Double.NaN, Double.NaN, Item.MELEE, 38.74, Item.LIFESTEAL, 15.5)));
        assertNull(PickFont.fix(it, card(4800, Double.NaN)));
        assertEquals(4080, it.flatDamage, 0);
    }

    /** The two cards' screen region on a real Pick One screen; the reader is off, so nothing changes. */
    @Test
    public void cardsOfARealScreen() {
        PickParser.Pick p = PickParser.parse(Fixtures.boxes("07fc5150"));
        assertNotNull(p);
        int[] r = PickFont.region(p, 1182, 2576);
        assertTrue(java.util.Arrays.toString(r), r[0] >= 0 && r[0] < r[2] && r[1] < r[3] && r[2] <= 1182 && r[3] < 2576);
        int[][] c = PickFont.cards(p, 1182, 2576);
        assertTrue(c[0][1] <= c[1][0] + 1);
        assertTrue(PickFont.apply(p, new TestCanvas(1182, 2576, 0).pixels()).isEmpty());
        assertEquals(null, CardReader.number(new TestCanvas(100, 100, 0).pixels(), 0, 50, 0, 50, "0123456789"));
        assertTrue(StatReader.read(new TestCanvas(100, 100, 0).pixels(), 0, 99).isEmpty());
    }
}
