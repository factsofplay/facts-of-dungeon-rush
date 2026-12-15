package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/**
 * An exceptional item with two exceptional lines (2026-12-07 20:59, report 2059): "[EXP] Void Scythe [Melee]" with
 * Block, Critical Chance, Health Regen and Mega Crit, Thorns, five lines. "Cards not read: transition frame (5 sub
 * stats (at most 4))": no advice, no auto pick.
 */
public class ExceptionalPickTest {

    @Test
    public void fiveLinesWithTwoExceptional() {
        PickParser.Pick p = PickParser.parse(Fixtures.boxes("pick_exp_scythe_5subs"));
        assertNotNull(PickParser.lastFailure, p);
        assertEquals(5, p.right.pct.size());
        assertEquals(9.87, p.right.get(Item.MEGA_CRIT), 1e-9);
        assertEquals(5.67, p.right.get(Item.THORNS), 1e-9);
        assertEquals(3, p.left.pct.size());
    }

    /** Six lines with two exceptional, or five with one, are still too many for an Immortal. */
    @Test
    public void notMoreThanTwoExceptional() {
        Item it = Item.of("x", 1000, 0).rarity("Immortal");
        it.add(Item.BLOCK, 2).add(Item.CRIT_CHANCE, 4).add(Item.REGEN, 3).add(Item.MEGA_CRIT, 9);
        assertEquals(null, PickParser.pickShape(it));
        it.add(Item.DAMAGE, 5);
        assertNotNull(PickParser.pickShape(it));
    }
}
