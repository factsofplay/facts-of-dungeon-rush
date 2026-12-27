package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/**
 * Issue #13 (2026-12-17, 08:57): on a Gloves Pick One the Found card's power difference "+1.80T" was read "+1.8OT".
 * The row was neither a power row nor the end of the stats, so it joined them as "+1.8%ot", a sub stat with no name,
 * and every frame came out "a line could not be read". The Found card's power ("37.66T") had also lost its icon.
 */
public class PowerZeroAsOTest {

    static void check(PickParser.Pick p) {
        assertNotNull(PickParser.lastFailure, p);
        assertFalse("suspect: " + p.left.raw + " / " + p.right.raw, p.suspect);
        assertEquals("Tyrant Gloves", p.left.name);
        assertEquals(85200, p.left.flatDamage, 1);
        assertEquals(3, p.left.pct.size());
        assertEquals(30.59, p.left.get(Item.DOUBLE_HIT), 1e-9);
        assertEquals("Crimson Gloves", p.right.name);
        assertEquals(31, p.right.level);
        assertEquals(87900, p.right.flatDamage, 1);
        assertEquals(3, p.right.pct.size());
        assertEquals(8.39, p.right.get(Item.DAMAGE), 1e-9);
        assertEquals(2.89, p.right.get(Item.BLOCK), 1e-9);
        assertEquals(21.00, p.right.get(Item.COMP_DAMAGE), 1e-9);
    }

    @Test
    public void crimsonGlovesAsRead() { check(PickParser.parse(Fixtures.boxes("pick_crimson_gloves_power_ot"))); }

    /** Issue #44 (2026-12-27): "+2.40T" read "+2.40OT", the zero twice, on a weapon Pick One. */
    @Test
    public void voidScytheAsRead() {
        PickParser.Pick p = PickParser.parse(Fixtures.boxes("pick_void_scythe_power_0ot"));
        assertNotNull(PickParser.lastFailure, p);
        assertFalse("suspect: " + p.left.raw + " / " + p.right.raw, p.suspect);
        assertEquals("[EXP] Void Javelin [Range]", p.left.name);
        assertEquals(4, p.left.pct.size());
        assertEquals("Void Scythe [Melee]", p.right.name);
        assertEquals(96, p.right.level);
        assertEquals(219600, p.right.flatDamage, 1);
        assertEquals(3, p.right.pct.size());
        assertEquals(31.68, p.right.get(Item.DOUBLE_HIT), 1e-9);
        assertEquals(2.90, p.right.get(Item.BLOCK), 1e-9);
    }

    @Test
    public void powerRowsWithAnO() {
        assertEquals("+1.80t", PickParser.normalize("+1.8OT"));
        assertEquals("37.0t", PickParser.normalize("37.OT"));
        assertEquals("+2.40t", PickParser.normalize("+2.40OT"));
        assertEquals("-1.00q", PickParser.normalize("-1.00Oq"));
        // a sub stat whose % was read as an O keeps its stat
        assertEquals("+10.0%thorns", PickParser.normalize("+10.0o Thorns"));
        assertEquals("+10.0%triplehitchance", PickParser.normalize("+10.0o Triple Hit Chance"));
    }
}
