package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Slot and weapon type come from the game's item list, also for names the keywords got wrong. */
public class ItemNamesTest {

    static Slot slot(String name) {
        return Slot.guess(Item.of(name, 0, 0));
    }

    @Test
    public void namesKeywordsGotWrong() {
        assertEquals(Slot.HELMET, slot("Royal Cape"));        // "cape" used to mean cloak
        assertEquals(Slot.HELMET, slot("Peasant Cape"));
        assertEquals(Slot.HELMET, slot("Blessed Tiara"));
        assertEquals(Slot.HELMET, slot("Viking Horns"));
        assertEquals(Slot.GLOVES, slot("Hand Wraps"));
        assertEquals(Slot.OFFHAND, slot("Celestial Lyre"));
        assertEquals(Slot.OFFHAND, slot("Bed Roll"));
        assertEquals(Slot.OFFHAND, slot("Arrow Bundle"));
        assertEquals(Slot.WEAPON, slot("Mystic Kunai"));
        assertEquals(Slot.WEAPON, slot("Celestial Lightning"));
        assertEquals(Slot.CLOAK, slot("Peasant Cloak"));
        assertEquals(Slot.WINGS, slot("Onyx"));
    }

    @Test
    public void ocrMistakesStillMatch() {
        assertEquals(Slot.OFFHAND, slot("MysticShield"));
        assertEquals(Slot.OFFHAND, slot("ArcaneBackpack"));
        assertEquals(Slot.GLOVES, slot("Crystal Glovez"));     // one letter off
        assertEquals("ranged", Item.of("Wizard Staff (Range]", 0, 0).weaponKind());
        assertEquals("melee", Item.of("Royal Sword [Melee)", 0, 0).weaponKind());
        assertEquals("ranged", Item.of("Sacred Spear", 0, 0).weaponKind());
        assertEquals("ranged", Item.of("Throwing Stick", 0, 0).weaponKind());
        assertEquals("melee", Item.of("Pitchfork", 0, 0).weaponKind());
        assertEquals(Slot.WEAPON, Slot.guess(Item.of("Twin Dagger [Meleel", 0, 0)));   // report 2026-11-12
        assertEquals(Slot.WEAPON, Slot.guess(Item.of("Flame Staff [Rangel", 0, 0)));
    }

    @Test
    public void unknownNamesFallBackToKeywords() {
        assertNull(ItemNames.find("Totally New Thing"));
        assertEquals(Slot.RING, slot("Moon Ring"));            // not in the item list, keyword still works
    }
}
