package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** 2026-11-24: the first Immortal in Pick One (3 sub stats) was refused as a "transition frame". */
public class ImmortalPickTest {

    static void check(PickParser.Pick p) {
        assertNotNull(PickParser.lastFailure, p);
        assertEquals("Chill Gloves", p.left.name);
        assertEquals(2, p.left.pct.size());
        assertEquals("Dread Gloves", p.right.name);
        assertEquals(60900, p.right.flatDamage, 1);
        assertEquals(3, p.right.pct.size());
        assertEquals(15.97, p.right.get(Item.MELEE), 1e-9);
        assertEquals(2.19, p.right.get(Item.BLOCK), 1e-9);
        assertEquals(11.50, p.right.get(Item.LIFESTEAL), 1e-9);
    }

    @Test
    public void dreadGlovesLines() { check(PickParser.parse(Fixtures.boxes("c496b472"))); }

    @Test
    public void dreadGlovesWords() { check(PickParser.parse(Fixtures.words("c496b472"))); }

    /** Two Ancient cards blended still count as a transition frame. */
    @Test
    public void fourSubsOnAncientIsStillATransition() {
        Item it = Item.of("x", 1000, 0).rarity("Ancient").add(Item.MELEE, 1).add(Item.BLOCK, 1).add(Item.LIFESTEAL, 1);
        assertNotNull(PickParser.pickShape(it));
        it.rarity = "Immortal";
        assertNull(PickParser.pickShape(it));
        it.add(Item.DAMAGE, 2);
        assertNotNull(PickParser.pickShape(it));
    }
}
