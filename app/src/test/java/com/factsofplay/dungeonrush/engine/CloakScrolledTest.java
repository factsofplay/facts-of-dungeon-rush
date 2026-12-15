package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/**
 * A cloak's popup with the list scrolled past the equipped one (2026-12-07, report 2139: eleven cloaks, no "Equipped"
 * tile on screen, none of the popups read and no advice; the Companion Cooldown line made the pet screen claim it).
 */
public class CloakScrolledTest {

    @Test
    public void readByTheCloaksTitle() {
        DetailParser.Detail d = DetailParser.parse(Fixtures.boxes("cape_orange_companion_cd"));
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(Slot.CLOAK, d.slot);
        assertEquals("Orange Cloak", d.item.name);
        assertEquals(-2.37, d.item.get(Item.COMP_COOLDOWN), 1e-9);
    }

    /** The equipped cloak's own popup: "Unequip", no "Equipped" tile, a "Summon" button (report 2235: never read). */
    @Test
    public void equippedOneReadToo() {
        java.util.List<PickParser.Box> bs = Fixtures.boxes("cape_orange_equipped_55");
        org.junit.Assert.assertTrue(DetailParser.looksLikeDetail(bs));
        DetailParser.Detail d = DetailParser.parse(bs);
        assertNotNull(DetailParser.lastFailure, d);
        org.junit.Assert.assertTrue(d.equipped);
        assertEquals(Slot.CLOAK, d.slot);
        assertEquals(55, d.item.level);
        assertEquals(30.01, d.item.get(Item.DOUBLE_HIT), 1e-9);
    }
}
