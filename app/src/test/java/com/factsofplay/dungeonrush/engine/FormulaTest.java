package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Game formulas, checked against hits measured in the game. */
public class FormulaTest {

    /** Equipment of 2026-11-12 00:14 (ranged, Arcane Bow). */
    static Build current() {
        Build b = new Build();
        b.focus = "ranged";
        Object[][] pets = {{"Ember Fist", 28, 84}, {"Magic Wool", 13, 135}, {"Spark Mouse", 40, 54}, {"Flame Wing", 112, 150},
                {"Life Horn", 39, 390}, {"Snow Fang", 76, 229}, {"Blaze Tail", 810, 1080}, {"Frost Claw", 270, 2700}, {"Storm Eye", 525, 1580}};
        for (Object[] p : pets) b.pets.put((String) p[0], new double[]{(Integer) p[1], (Integer) p[2]});
        b.items.put(Slot.WEAPON, Item.of("Arcane Bow [Range]", 5600, 0).weapon("ranged").add(Item.HEALTH, 4.54).add(Item.ATTACK_SPEED, 27.02));
        b.items.put(Slot.HELMET, Item.of("Wizard Hat", 0, 36430).add(Item.LIFESTEAL, 15.48).add(Item.RANGED, 12.24));
        b.items.put(Slot.GLOVES, Item.of("Sacred Gloves", 6090, 0).add(Item.DAMAGE, 13.16).add(Item.HEALTH, 3.78));
        b.items.put(Slot.WINGS, Item.of("Onyx", 14130, 47100).add(Item.LIFESTEAL, 5.12).add(Item.BLOCK, 3.5).add(Item.DOUBLE_HIT, 11.77));
        b.items.put(Slot.OFFHAND, Item.of("Templar Shield", 0, 7410).add(Item.DOUBLE_HIT, 26.13).add(Item.ATTACK_SPEED, 37.99));
        b.items.put(Slot.NECKLACE, Item.of("Royal Necklace", 0, 4940).add(Item.DOUBLE_HIT, 27.76).add(Item.ATTACK_SPEED, 27.06));
        b.items.put(Slot.RING, Item.of("Templar Ring", 1480, 0).add(Item.DOUBLE_HIT, 34.32).add(Item.ATTACK_SPEED, 24.50));
        b.items.put(Slot.CLOAK, Item.of("Peasant Cloak", 0, 0).add(Item.DAMAGE, 8.10).add(Item.HEALTH, 8.10).add(Item.ATTACK_SPEED, 16.59));
        b.runes.put(Slot.WEAPON, 4);
        b.runes.put(Slot.HELMET, 1);
        b.runes.put(Slot.GLOVES, 4);
        b.runes.put(Slot.WINGS, 6);
        b.runes.put(Slot.CLOAK, 1);
        return b;
    }

    @Test
    public void normalHitMatchesTheGame() {
        // the game showed 48.32K on 2026-11-12 (screenshots of 00:08-00:14)
        assertEquals(48.32, current().stats().hit / 1000, 0.005);
    }

    @Test
    public void cloakRuneMultipliesItsMainStats() {
        // 2026-11-12 01:54: wings Lv39, helmet +3, shield +1, ring +1, cloak +2 -> the game hit 48.68K
        Build b = current();
        b.items.put(Slot.WINGS, Item.of("Onyx", 14270, 47550).add(Item.LIFESTEAL, 5.12).add(Item.BLOCK, 3.5).add(Item.DOUBLE_HIT, 11.77));
        b.runes.put(Slot.HELMET, 3);
        b.runes.put(Slot.OFFHAND, 1);
        b.runes.put(Slot.RING, 1);
        b.runes.put(Slot.CLOAK, 2);
        assertEquals(48.68, b.stats().hit / 1000, 0.005);
    }

    @Test
    public void doubleHitIsCappedAt100() {
        // the game rolls Random(0,100) <= Double Hit%, more than 100 does nothing
        Build b = current();
        b.items.get(Slot.RING).add(Item.DOUBLE_HIT, 1);   // 99.98% -> 100.98%
        double dps = b.stats().dps;
        b.items.get(Slot.RING).add(Item.DOUBLE_HIT, 20);
        assertEquals(1.0, b.stats().doubleHit, 1e-9);
        assertEquals(dps, b.stats().dps, 1e-6);
    }

    @Test
    public void exactItemValues() {
        Object[][] cases = {
                {Slot.WEAPON, "Arcane Bow [Range]", "Mythic", 102, 5600.0},
                {Slot.HELMET, "Wizard Hat", "Mythic", 104, 36430.0},
                {Slot.OFFHAND, "Templar Shield", "Legendary", 98, 7410.0},
                {Slot.GLOVES, "Sacred Gloves", "Artifact", 1, 6090.0},
                {Slot.RING, "Templar Ring", "Legendary", 98, 1482.0},
                {Slot.NECKLACE, "Royal Necklace", "Legendary", 98, 4940.0},
        };
        for (Object[] c : cases) {
            Item it = Item.of((String) c[1], 0, 0);
            if (c[0] == Slot.WEAPON) it.weapon("ranged");
            it.rarity = (String) c[2];
            it.level = (Integer) c[3];
            double v = ItemMath.exact((Slot) c[0], it);
            assertTrue(c[1] + " " + v, Math.abs(v - (Double) c[4]) <= 5);
        }
    }

    @Test
    public void runeMultiplierIsQuadratic() {
        assertEquals(1.01, Build.runeMult(1), 1e-9);
        assertEquals(1.36, Build.runeMult(6), 1e-9);
        assertEquals(2.00, Build.runeMult(10), 1e-9);
    }
}
