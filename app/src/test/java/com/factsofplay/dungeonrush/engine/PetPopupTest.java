package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** Pet popups of 2026-11-12 23:15 (equipped Blaze Tail / Frost Claw / Storm Eye, unequipped Flame Wing). */
public class PetPopupTest {
    @Test
    public void readsAllFour() {
        String[][] want = {{"c2a3f328", "Flame Wing", "114", "153"}, {"862059ce", "Blaze Tail", "832", "1110"},
                {"d3fc1867", "Frost Claw", "277", "2780"}, {"1fee8cc5", "Storm Eye", "540", "1620"}};
        for (String[] w : want)
            for (boolean words : new boolean[]{false, true}) {
                CompanionParser.Pet p = CompanionParser.parse(words ? Fixtures.words(w[0]) : Fixtures.boxes(w[0]));
                assertNotNull(w[0], p);
                assertEquals(w[1], p.name);
                assertEquals(Double.parseDouble(w[2]), p.damage, 1e-9);
                assertEquals(Double.parseDouble(w[3]), p.health, 1e-9);
                assertTrue(CompanionParser.looksLikePetPopup(Fixtures.words(w[0])));
            }
    }

    /** As ML Kit read them on the maintainer's phone (log 2026-11-12 23:52): grey Upgrade button read as "Upgrado". */
    @Test
    public void greyUpgradeButton() {
        CompanionParser.Pet s = CompanionParser.parse(Fixtures.boxes("mlkit_pet_storm_20261112"));
        assertNotNull(s);
        assertEquals("Storm Eye", s.name);
        assertEquals(540, s.damage, 1e-9);
        assertEquals(1620, s.health, 1e-9);
        CompanionParser.Pet l = CompanionParser.parse(Fixtures.boxes("mlkit_pet_lifehorn_20261112"));
        assertNotNull(l);
        assertEquals("Life Horn", l.name);
        assertEquals(39, l.damage, 1e-9);
        assertEquals(397, l.health, 1e-9);
    }

    /** The popup's button tells whether the pet is equipped: Storm Eye showed "Unequip", Life Horn "Equip". */
    @Test
    public void equippedFromTheButton() {
        assertTrue(CompanionParser.parse(Fixtures.boxes("mlkit_pet_storm_20261112")).equipped);
        assertFalse(CompanionParser.parse(Fixtures.boxes("mlkit_pet_lifehorn_20261112")).equipped);
    }

    /** The pets I fight with: the latest three read as equipped; my own pets fight at level 1 (see Build.equippedPets). */
    @Test
    public void myEquippedPets() {
        Build b = Build.defaults();
        b.pets.clear();
        b.pets.put("Storm Eye", new double[]{540, 1620, 1, 3000});      // 300 + 15 x 16 = 540
        b.pets.put("Spark Mouse", new double[]{39, 53, 1, 2000});       // 15 + 0.75 x 32 = 39
        b.pets.put("Blaze Tail", new double[]{787, 1050, 1, 1000});     // 450 + 22.5 x 15 = 787.5
        b.pets.put("Frost Claw", new double[]{270, 2700, 1, 500});      // oldest "equipped" reading: dropped (4 > 3)
        b.pets.put("Life Horn", new double[]{39, 397, 0, 4000});        // not equipped
        b.pets.put("Ember Fist", new double[]{28, 84});                 // old entry, not known
        java.util.List<Pets.Equipped> eq = b.equippedPets();
        assertEquals(3, eq.size());
        assertEquals("Storm Eye", eq.get(0).def.name);
        assertEquals(1, eq.get(0).level, 1e-9);
        assertEquals(141.75, eq.get(0).def.damage(eq.get(0).level), 1e-9);   // the 141 seen in the PvP video
        assertEquals("Spark Mouse", eq.get(1).def.name);
        assertEquals(1, eq.get(1).level, 1e-9);
        assertEquals("Blaze Tail", eq.get(2).def.name);
        assertEquals(1, eq.get(2).level, 1e-9);
        assertEquals(eq.size(), PvpSim.of(b).pets.size());
    }
}
