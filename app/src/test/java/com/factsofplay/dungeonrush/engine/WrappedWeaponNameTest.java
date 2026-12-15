package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * 2026-11-28 02:33: "Blizzard Greatsword [Melee]" wraps to two rows and OCR read the tag "[Meleo]"; the tag row alone
 * was taken as the name, the weapon had no type, and the ranged focus rule did not apply to it.
 */
public class WrappedWeaponNameTest {

    static List<PickParser.Box> with(String tag) {
        List<PickParser.Box> out = new ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("90bfb299"))
            out.add(b.text.equals("[Melee]") ? new PickParser.Box(tag, b.l, b.t, b.r, b.b) : b);
        return out;
    }

    static void check(String tag) {
        PickParser.Pick p = PickParser.parse(with(tag));
        assertNotNull(PickParser.lastFailure, p);
        assertEquals("ranged", p.left.weaponKind());
        assertTrue(p.right.name, p.right.name.startsWith("Blizzard Greatsword"));
        assertEquals("melee", p.right.weaponKind());
        assertEquals(70300, p.right.flatDamage, 1);
    }

    @Test
    public void tagReadRight() { check("[Melee]"); }

    @Test
    public void tagMisread() { check("[Meleo]"); }

    @Test
    public void tagVariants() {
        assertEquals("melee", Item.tagType("[meleo]"));
        assertEquals("ranged", Item.tagType("(range]"));
        assertEquals("ranged", Item.tagType("[(range]"));
        assertEquals("ranged", Item.tagType("[rangel"));
        assertNull(Item.tagType("+13.98%rangeddamage"));
        assertNull(Item.tagType("+38.05%meleedamage"));
        assertTrue(PickParser.isTagOnly("[Meleo]"));
        assertFalse(PickParser.isTagOnly("Blizzard Greatsword"));
    }
}
