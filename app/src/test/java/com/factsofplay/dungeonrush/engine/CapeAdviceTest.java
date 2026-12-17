package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.OwnCheckTest.it;
import static org.junit.Assert.*;
import org.junit.Test;

/** 2026-11-20: the Cloaks screen, the equipped Orange Cloak Lvl 30 and two Rare cloaks at Lvl 1. */
public class CapeAdviceTest {
    @Test
    public void readsTheCloaksThatAreNotEquipped() {
        for (boolean words : new boolean[]{false, true}) {
            DetailParser.Detail o = DetailParser.parse(words ? Fixtures.words("da16294d") : Fixtures.boxes("da16294d"));
            assertNotNull(DetailParser.lastFailure, o);
            assertEquals(Slot.CLOAK, o.slot);
            assertTrue(o.equipped);
            assertEquals("Orange Cloak", o.item.name);
            assertEquals(30, o.item.level);
            assertEquals(34.57, o.item.get(Item.DOUBLE_HIT), 1e-9);

            DetailParser.Detail r = DetailParser.parse(words ? Fixtures.words("c896e41f") : Fixtures.boxes("c896e41f"));
            assertNotNull(DetailParser.lastFailure, r);
            assertEquals(Slot.CLOAK, r.slot);
            assertFalse(r.equipped);
            assertEquals("Royal Cloak", r.item.name);
            assertEquals("Rare", r.item.rarity);
            assertEquals(1, r.item.level);
            assertEquals(15.0, r.item.get(Item.DAMAGE), 1e-9);
            assertEquals(-4.84, r.item.get(Item.COMP_COOLDOWN), 1e-9);
            assertTrue(r.buttonsBottom > r.top);

            DetailParser.Detail k = DetailParser.parse(words ? Fixtures.words("944efe1c") : Fixtures.boxes("944efe1c"));
            assertNotNull(DetailParser.lastFailure, k);
            assertFalse(k.equipped);
            assertEquals("Knight Cloak", k.item.name);
            assertEquals(2.5, k.item.get(Item.BLOCK), 1e-9);
        }
    }

    @Test
    public void mainStatGrowsTwoPercentOfLvl1PerLevel() {
        Item rare = Item.of("Royal Cloak", 0, 0).rarity("Rare").add(Item.DAMAGE, 15.0).add(Item.HEALTH, 15.0).add(Item.COMP_COOLDOWN, -4.84);
        rare.level = 1;
        Item r26 = CapeAdvice.atLevel(rare, 26);
        assertEquals(22.5, r26.get(Item.DAMAGE), 1e-9);    // an opponent's Royal / Knight Cloak Lvl 26
        assertEquals(-4.84, r26.get(Item.COMP_COOLDOWN), 1e-9);
        Item orange = Item.of("Orange Cloak", 0, 0).rarity("Uncommon").add(Item.DAMAGE, 15.8).add(Item.HEALTH, 15.8).add(Item.DOUBLE_HIT, 34.57);
        orange.level = 30;
        assertEquals(15.0, CapeAdvice.atLevel(orange, 26).get(Item.HEALTH), 1e-9);   // the maintainer's Orange at Lvl 26
        assertEquals(10.0, CapeAdvice.atLevel(orange, 1).get(Item.HEALTH), 1e-9);
        // a sub stat of the same kind stays on top of the main stat ("+7.9% Damage" main, "+8.51% Damage" sub)
        Item leather = Item.of("Leather Cloak", 0, 0).rarity("Common").add(Item.DAMAGE, 7.9 + 8.51).add(Item.HEALTH, 7.9);
        leather.level = 30;
        assertEquals(5.0 + 8.51, CapeAdvice.atLevel(leather, 1).get(Item.DAMAGE), 1e-9);
    }

    @Test
    public void knightCloakAgainstOrange() {
        Build b = Build.defaults();
        b.items.clear();
        b.items.put(Slot.WEAPON, it("Ice Javelin [Range]", 22468, 0, "Ancient", 1, Item.ATTACK_SPEED, 12.66, Item.CRIT_DAMAGE, 73.78).weapon("ranged"));
        b.items.put(Slot.HELMET, it("Druid Hat", 0, 49050, "Artifact", 6, Item.ATTACK_SPEED, 26.54, Item.DOUBLE_HIT, 30.82));
        b.items.put(Slot.GLOVES, it("Sacred Gloves", 6090, 0, "Artifact", 1, Item.CRIT_CHANCE, 4.35, Item.ATTACK_SPEED, 35.79));
        b.items.put(Slot.WINGS, it("Green Dragon", 46390, 154640, "Artifact", 42, Item.DAMAGE, 12.20, Item.DOUBLE_HIT, 22.41, Item.RANGED, 11.40, Item.ATTACK_SPEED, 19.38));
        b.items.put(Slot.OFFHAND, it("Wild Quiver", 0, 78600, "Artifact", 108, Item.ATTACK_SPEED, 38.62, Item.RANGED, 3.68));
        b.items.put(Slot.NECKLACE, it("Ice Necklace", 0, 64194, "Ancient", 1, Item.CRIT_CHANCE, 7.38, Item.DOUBLE_HIT, 18.27));
        b.items.put(Slot.RING, it("Frost Ring", 20112, 0, "Ancient", 4, Item.RANGED, 10.18, Item.ATTACK_SPEED, 22.15));
        Item orange = Item.of("Orange Cloak", 0, 0).rarity("Uncommon").add(Item.DAMAGE, 15.8).add(Item.HEALTH, 15.8).add(Item.DOUBLE_HIT, 34.57);
        orange.level = 30;
        b.items.put(Slot.CLOAK, orange);
        int[] runes = {7, 4, 3, 6, 4, 5, 5, 3};
        for (int i = 0; i < 8; i++) b.runes.put(ProfileParser.TILE_SLOTS[i], runes[i]);
        b.focus = "ranged";
        Item knight = Item.of("Knight Cloak", 0, 0).rarity("Rare").add(Item.DAMAGE, 15.0).add(Item.HEALTH, 15.0).add(Item.BLOCK, 2.5);
        knight.level = 1;
        CapeAdvice.Result r = CapeAdvice.compare(b, knight);
        assertTrue(r.winCur - r.winCand > 0.04);              // Double Hit 100% -> 71.5%
        assertTrue(r.winCandSameLevel < r.winCur);
        assertTrue("" + r.winsFrom, r.winsFrom > 35 && r.winsFrom < 70);   // the harness: Lvl 50 is about even
        T.Msg[] l = CapeAdvice.lines(r);
        assertEquals("Stay with your cape", l[0].en());
        assertTrue(l[2].en(), l[2].en().startsWith("Level it needs to pass: Lvl " + r.winsFrom));
        assertTrue(l[2].in(T.TR), l[2].in(T.TR).startsWith("Geçmesi için gereken seviye: Lvl " + r.winsFrom));
        // the switch as it is done: the Orange Lvl 30 burned into the Knight makes it Lvl 20; the other way round
        // the Knight Lvl 1 (22 XP) does not lift the Orange
        assertEquals(20, r.candAfter);
        assertEquals(30, r.curAfter);
        assertFalse(r.switchTo);
        assertTrue(l[4].en(), l[4].en().startsWith("Switch and burn the old one: Knight Cloak Lvl 20"));
        assertTrue(l[5].en(), l[5].en().startsWith("Stay and burn this one: Orange Cloak Lvl 30"));
        assertTrue(l[4].in(T.TR), l[4].in(T.TR).startsWith("Geçip eskisini yakarsan: Knight Cloak Lvl 20"));
    }

    /** Cloak XP per level: the XP to the next level and what a burned cloak gives. */
    @Test
    public void cloakXp() {
        assertEquals(28, CapeAdvice.levelXp(2, 1));      // Rare 28.419 + 0.4383 * 0^2.151
        assertEquals(156, CapeAdvice.levelXp(2, 29));    // the power curve up to Lvl 29
        assertEquals(177, CapeAdvice.levelXp(2, 30));    // then 145.922 + 2.1282 * 29 / 2
        assertEquals(22, CapeAdvice.salvageXp(2, 1));    // burn base XP alone
        // a cloak burned into one of its rarity at Lvl 1 brings it to its own level
        for (int lv : new int[]{2, 10, 26, 30, 45})
            assertEquals(lv, CapeAdvice.levelAfter(2, 1, CapeAdvice.salvageXp(2, lv)));
        assertEquals(16, CapeAdvice.levelAfter(3, 1, CapeAdvice.salvageXp(2, 26)));   // Rare Lvl 26 into an Epic
    }

    /** Same rarity: after the burn both are at the old one's level, the sub stats decide (the user's switch). */
    @Test
    public void sameRarityDecidesOnTheSubStat() {
        Build b = Build.defaults();
        Item knight = Item.of("Knight Cloak", 0, 0).rarity("Rare").add(Item.DAMAGE, 22.5).add(Item.HEALTH, 22.5).add(Item.BLOCK, 0.5);
        knight.level = 26;
        b.items.put(Slot.CLOAK, knight);
        Item royal = Item.of("Royal Cloak", 0, 0).rarity("Rare").add(Item.DAMAGE, 15.0).add(Item.HEALTH, 15.0).add(Item.DOUBLE_HIT, 10.0);
        royal.level = 1;
        CapeAdvice.Result r = CapeAdvice.compare(b, royal);
        assertEquals(26, r.candAfter);
        assertTrue(r.winCur + " " + r.winCand, r.winCur > r.winCand);   // as it is now (Lvl 1) it loses: the old "GEÇME"
        assertTrue(r.winSwitch + " " + r.winKeep, r.switchTo);   // after the burn it wins
        assertEquals("Switch to this cape", CapeAdvice.lines(r)[0].en());
    }
}
