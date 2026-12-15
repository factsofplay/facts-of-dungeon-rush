package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;
import org.junit.Test;

/** 2026-11-13 01:40 report: the Artifact Green Dragon carries 4 sub stats and was rejected as "too many stats". */
public class GreenDragonTest {
    @Test
    public void wingWithFourSubStats() {
        java.util.List<PickParser.Box> boxes = Fixtures.boxes("mlkit_wing_greendragon_20261113");
        DetailParser.Detail d = DetailParser.parse(boxes);
        assertNotNull(PickParser.lastColumnFailure, d);
        assertEquals(Slot.WINGS, d.slot);
        assertEquals("Green Dragon", d.item.name);
        assertEquals(29310, d.item.flatDamage, 1);
        assertEquals(97710, d.item.flatHealth, 1);
        assertEquals(13.14, d.item.get(Item.LIFESTEAL), 1e-9);
        assertEquals(22.41, d.item.get(Item.DOUBLE_HIT), 1e-9);
        assertEquals(-3.80, d.item.get(Item.COMP_COOLDOWN), 1e-9);
        assertEquals(19.38, d.item.get(Item.ATTACK_SPEED), 1e-9);
        // its "Companion Cooldown" line is no pet popup
        assertFalse(CompanionParser.looksLikePetPopup(boxes));
        assertNull(CompanionParser.parse(boxes));
    }
    /** 2026-11-17: Green Dragon Lvl 20; the phone read "37.0OK" and "+22.41l%", and that took the wing for a 4-stat item. */
    @Test
    public void lvl20AsThePhoneReadIt() {
        for (boolean phone : new boolean[]{false, true}) {
            java.util.List<PickParser.Box> boxes = new java.util.ArrayList<>();
            for (PickParser.Box b : Fixtures.boxes("356fb238")) {
                String t = b.text;
                if (phone) t = t.replace("37.00K", "37.0OK").replace("+22.41%", "+22.41l%");
                boxes.add(new PickParser.Box(t, b.l, b.t, b.r, b.b));
            }
            DetailParser.Detail d = DetailParser.parse(boxes);
            assertNotNull(PickParser.lastColumnFailure, d);
            assertEquals(Slot.WINGS, d.slot);
            assertEquals(20, d.item.level);
            assertEquals(37000, d.item.flatDamage, 1);
            assertEquals(123330, d.item.flatHealth, 1);
            assertEquals(22.41, d.item.get(Item.DOUBLE_HIT), 1e-9);
            assertEquals(11.40, d.item.get(Item.RANGED), 1e-9);
        }
        assertEquals("damage37.00k", PickParser.normalize("Damage 37.0OK"));
        assertEquals("damage1.20k", PickParser.normalize("Damage 1.2OK"));
        assertEquals("+5onyx", PickParser.normalize("+5 Onyx"));
        assertEquals("health489.00k", PickParser.normalize("Health 489.00OK"));
    }
}
