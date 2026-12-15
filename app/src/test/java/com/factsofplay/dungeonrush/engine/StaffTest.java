package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Staffs shoot slower (speed 7 vs 8): with equal numbers the bow / spear wins the Pick One. */
public class StaffTest {

    static Item weapon(String name) {
        return Item.of(name + " [Range]", 5630, 0).rarity("Ancient").weapon("ranged")
                .add(Item.ATTACK_SPEED, 29.73).add(Item.LIFESTEAL, 15.53);
    }

    @Test
    public void equalStaffLosesToBow() {
        Build b = Build.defaults();
        b.items.put(Slot.WEAPON, weapon("Frost Bow"));
        Evaluator.Result r = Evaluator.compare(b, Slot.WEAPON, weapon("Frost Bow"), weapon("Ice Staff"));
        assertEquals(Evaluator.Pick.LEFT, r.pick);
        // the slower shot costs win chance (v136: x0.98 against the 28 fixed opponents; v137 RefSet: about x0.93,
        // the set leans on fights I mostly lose, where a small loss is a larger share)
        assertTrue(r.details(), r.score < 1 && r.score > 0.85);
        assertTrue(r.details(), "the right one is a staff (slow shots, -2%)".equals(r.shotNote));

        b.items.put(Slot.WEAPON, weapon("Ice Staff"));
        r = Evaluator.compare(b, Slot.WEAPON, weapon("Ice Staff"), weapon("Ice Javelin"));
        assertEquals(Evaluator.Pick.RIGHT, r.pick);
        assertTrue(r.details(), "the equipped one is a staff (slow shots, -2%)".equals(r.shotNote));
    }

    @Test
    public void bowsAreUnchanged() {
        Build b = Build.defaults();
        b.items.put(Slot.WEAPON, weapon("Frost Bow"));
        Evaluator.Result r = Evaluator.compare(b, Slot.WEAPON, weapon("Frost Bow"), weapon("Ice Javelin"));
        assertEquals(1.0, r.score, 1e-9);
        assertEquals(Evaluator.Pick.TIE, r.pick);
        assertEquals(null, r.shotNote);
    }
}
