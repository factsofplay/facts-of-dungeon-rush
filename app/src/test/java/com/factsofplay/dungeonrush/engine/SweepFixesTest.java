package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** What a sweep of 41 reports with the parsers of v205 turned up (2026-12-09), before the cases came up in use. */
public class SweepFixesTest {

    /** "New Cloak Obtained!" after a Summon: read as a cloak not equipped (it was "Pet popup not read"). */
    @Test
    public void newCloakObtained() {
        DetailParser.Detail d = DetailParser.parse(Fixtures.boxes("cloak_obtained_orange"));
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(Slot.CLOAK, d.slot);
        assertFalse(d.equipped);
        assertEquals(1, d.item.level);
        assertEquals(10.0, d.item.get(Item.DAMAGE), 1e-9);
        assertEquals(10.0, d.item.get(Item.HEALTH), 1e-9);
        assertEquals(8.38, d.item.get(Item.COMP_DAMAGE), 1e-9);
        assertTrue(d.buttonsBottom > d.top);
    }

    /** "+10.0o Damage": the o is the %. */
    @Test
    public void percentReadAsO() {
        DetailParser.Detail d = DetailParser.parse(Fixtures.boxes("cape_orange_damage_o"));
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(10.0, d.item.get(Item.DAMAGE), 1e-9);
        assertEquals(29.57, d.item.get(Item.ATTACK_SPEED), 1e-9);
    }

    /** "+18.58, Companion Damage": the comma is the %. */
    @Test
    public void percentReadAsComma() {
        DetailParser.Detail d = DetailParser.parse(Fixtures.boxes("cape_peasant_comma_pct"));
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(18.58, d.item.get(Item.COMP_DAMAGE), 1e-9);
        assertEquals(5.0, d.item.get(Item.DAMAGE), 1e-9);
    }

    /** One main line lost: the other one gives it (they are always equal on a cloak). */
    @Test
    public void lostMainLine() {
        Item it = Item.of("Orange Cloak", 0, 0);
        it.raw = "+10.0%health+29.57%attackspeed";
        it.add(Item.HEALTH, 10.0).add(Item.ATTACK_SPEED, 29.57);
        assertTrue(DetailParser.mainLost(it));
        assertEquals(10.0, it.get(Item.DAMAGE), 1e-9);
        Item both = Item.of("Orange Cloak", 0, 0);
        both.raw = "+10.0%damage+10.0%health";
        both.add(Item.DAMAGE, 10.0).add(Item.HEALTH, 10.0);
        assertFalse("both there: the sub stat is what was lost", DetailParser.mainLost(both));
    }

    /** A row whose power is not read at all keeps its place (power -1, the stored profile gives it). */
    @Test
    public void rowWithoutPower() {
        List<ChallengeParser.Row> rows = ChallengeParser.parse(Fixtures.boxes("challenge_oppm_no_power"), 1272);
        assertEquals(5, rows.size());
        assertEquals(Fixtures.name("oppm"), rows.get(0).name);
        assertEquals(-1, rows.get(0).power, 0);
        StringBuilder st = new StringBuilder();
        for (ChallengeParser.Row r : rows) st.append(r.stars);
        assertEquals("54321", st.toString());
    }
}
