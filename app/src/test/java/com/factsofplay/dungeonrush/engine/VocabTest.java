package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** The closed vocabulary (2026-11-28): names as ML Kit read them on the maintainer's phone, from the bug reports. */
public class VocabTest {
    @Test
    public void itemNamesFromHisReports() {
        assertEquals("Ice Javelin [Range]", Vocab.itemName("lce Javelin [(Range]"));
        assertEquals("Ice Javelin [Range]", Vocab.itemName("lee Javelin [(Range]"));
        assertEquals("Ice Javelin [Range]", Vocab.itemName("lce Javelin (Range]"));
        assertEquals("Frost Bow [Range]", Vocab.itemName("Frost Bow [Rangel"));
        assertEquals("Frost Bow [Range]", Vocab.itemName("Frost Bow [(Rangel"));
        assertEquals("Ice Staff [Range]", Vocab.itemName("lce Staff [Rangel"));
        assertEquals("Ice Gloves", Vocab.itemName("lce Gloves"));
        assertEquals("Ice Necklace", Vocab.itemName("lce Necklace"));
        assertEquals("Ice Shield", Vocab.itemName("lce Shield"));
        assertEquals("Blizzard Greatsword [Melee]", Vocab.itemName("Blizzard Greatsword [Meleo]"));
        assertEquals("Crystal Gloves", Vocab.itemName("CrystalGloves"));
        assertEquals("Undying Bow [Range]", Vocab.itemName("Undying Bow"));   // the tag comes from the item list
        assertEquals("Fiend", Vocab.itemName("Fiend"));
        // not an item of the game: left as read
        assertEquals("Something Odd", Vocab.itemName("Something Odd"));
    }

    @Test
    public void rarities() {
        assertEquals("Immortal", Vocab.rarity("lmmortal"));
        assertEquals("Immortal", Vocab.rarity("IMMORTAL"));
        assertEquals("Legendary", Vocab.rarity("Legendarv"));
        assertEquals("Ancient", Vocab.rarity("Ancient"));
        assertEquals("Rare", Vocab.rarity("Rare"));
        assertNull(Vocab.rarity("rate"));        // "attack rate" in a pet's text
        assertNull(Vocab.rarity("Equip"));
        assertNull(Vocab.rarity("Crystal Gloves"));
    }

    @Test
    public void pets() {
        assertEquals("Storm Eye", Vocab.pet("Storm Eye").name);
        assertEquals("Frost Claw", Vocab.pet("Frost CIaw").name);
        assertEquals("Arcane Paw", Vocab.pet("Arcane Pavv").name);
        assertNull(Vocab.pet("Damage"));
    }
}
