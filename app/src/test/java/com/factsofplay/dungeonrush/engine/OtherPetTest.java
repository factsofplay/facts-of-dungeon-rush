package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Pets tapped on another player's profile: the popup gives the pet's level. 2026-11-15: an opponent's pets were fitted
 * at Lv 0 from her power; he lost twice at "43%", once to her pets alone before she hit him.
 */
public class OtherPetTest {

    @Test
    public void popupOverProfile() {
        for (boolean words : new boolean[]{false, true}) {
            CompanionParser.OtherPet o = CompanionParser.parseOtherPet(words ? Fixtures.words("48655af3") : Fixtures.boxes("48655af3"));
            assertNotNull(o);
            assertEquals("Storm Eye", o.def.name);
            assertEquals(1, o.level);   // Damage 315 = 300 + 15 x 1, the popup's "Lvl 1"
        }
        // an item popup over a profile (his Wyrmling wings: Damage / Health too) is no pet
        assertNull(CompanionParser.parseOtherPet(Fixtures.words("ef14b0b5")));
        assertNull(CompanionParser.parseOtherPet(Fixtures.words("62699cbe")));
    }

    /** Her profile, its pets read with the pets learned from the other test screens (never from hers). */
    static ProfileParser.Profile opponentA() throws Exception {
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("f27dcfa5"), 1182, 2576);
        IconBank was = IconBank.current();
        IconBank.use(IconLessons.bankWithout("profile_oppa_20261115"));
        try {
            ProfileParser.samplePixels(p, EnchantScreenTest.image("img/profile_oppa_20261115.png"));
        } finally {
            IconBank.use(was);
        }
        return p;
    }

    @Test
    public void knownPetLevelsAreUsed() throws Exception {
        ProfileParser.Profile p = opponentA();
        assertEquals("[Arcane Paw, Blaze Tail, Storm Eye]", Pets.names(OpponentModel.estimate(p).pets).toString());
        OpponentModel.Estimate fit = OpponentModel.estimate(p);
        assertTrue(fit.notes.toString(), fit.notes.toString().contains("pet level estimated"));
        p.petLevels.put("Arcane Paw", 120);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(120, e.fighter.pets.get(0).level, 1e-9);
        assertTrue(e.petNote, e.petNote.startsWith("Arcane Paw Lv 120"));
    }
}
