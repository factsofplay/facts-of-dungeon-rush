package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Critical Damage Taken (2026-12-04): shown and read as "-40.85%", it takes 40.85% off the attacker's extra crit damage
 * (the game: (CritDamage - 1) * (1 - Taken / 100) + 1). Before v189 the minus went into the fight and made crits on
 * five opponents bigger instead of smaller.
 */
public class CritTakenTest {

    @Test
    public void readAndRolledValuesAddUp() {
        Item read = new Item().add(Item.CRIT_TAKEN, -40.85);
        Item rolled = new Item().add(Item.CRIT_TAKEN, 40.85);
        assertEquals(-40.85, read.get(Item.CRIT_TAKEN), 1e-9);
        assertEquals(-40.85, rolled.get(Item.CRIT_TAKEN), 1e-9);
    }

    @Test
    public void itMakesCritsOnHimSmaller() {
        PvpSim.Fighter me = PvpSim.of(OwnCheckTest.build(true));
        PvpSim.Fighter plain = me.copy(), tough = me.copy(), old = me.copy();
        tough.critTaken = 50;
        old.critTaken = -50;     // a profile stored before v189
        double raw = me.critMult(plain), m = me.critMult(tough);
        assertTrue(m + " < " + raw, m < raw);
        assertEquals((raw - 1) * 0.5 + 1, m, 1e-9);
        assertEquals(m, me.critMult(old), 1e-9);
    }

    @Test
    public void hisOwnCritTakenIsADefence() {
        Build b = OwnCheckTest.build(true);
        double before = b.stats().defenceMult;
        Item ring = b.items.get(Slot.RING);
        ring.add(Item.CRIT_TAKEN, -30);
        assertTrue(b.stats().critTaken > 0);
        assertTrue(b.stats().defenceMult >= before);
    }
}
