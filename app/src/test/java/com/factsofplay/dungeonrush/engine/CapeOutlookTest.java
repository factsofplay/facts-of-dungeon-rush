package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The cloak switch over the items still to come (CapeOutlook, 2026-12-04). */
public class CapeOutlookTest {

    static DropModel.Settings settings() {
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 30;
        s.maxLevel = 40;
        return s;
    }

    @Test
    public void sameCloakBothWaysIsATie() {
        RefSet.stored = java.util.Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Item c = b.items.get(Slot.CLOAK);
        CapeOutlook.Result o = CapeOutlook.run(b, c, c, settings(), 3, 1, null);
        assertEquals(0, o.diff, 1e-12);
        assertFalse(o.clear());
        CapeAdvice.Result r = new CapeAdvice.Result();
        CapeAdvice.decide(r, o, c, c);
        assertTrue(r.tie);
        assertFalse(r.switchTo);
    }

    /** A tie the outlook can tell from zero keeps its sign (2026-12-06, the maintainer's Green vs Orange: -0.39, "≈ 0" before). */
    @Test
    public void badgeKeepsTheSignOfAClearTie() {
        assertEquals("≈ −0.4", CapeAdvice.badge(true, true, -0.39));
        assertEquals("≈ 0", CapeAdvice.badge(true, false, -0.39));
        assertEquals("≈ 0", CapeAdvice.badge(true, true, 0.02));
        assertEquals("+2.4", CapeAdvice.badge(false, true, 2.38));
        assertEquals("−3.6", CapeAdvice.badge(false, true, -3.61));
    }

    /** In a tie the cloak with Double Hit stays on, even against a rarer one (2026-12-06, the maintainer's Orange vs Knight). */
    @Test
    public void tieGoesToDoubleHitThenRarity() {
        Item orange = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        orange.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.DOUBLE_HIT, 30.01);
        Item knight = Item.of("Knight Cloak", 0, 0).rarity("Rare");
        knight.add(Item.DAMAGE, 15).add(Item.HEALTH, 15).add(Item.ATTACK_SPEED, 19.12);
        assertFalse("the Knight does not take the Orange's place", CapeAdvice.tieSwitch(knight, orange));
        assertTrue("the Orange takes the Knight's place", CapeAdvice.tieSwitch(orange, knight));
        Item green = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        green.add(Item.DAMAGE, 10).add(Item.HEALTH, 10).add(Item.DOUBLE_HIT, 28.0);
        assertFalse("2 points less Double Hit", CapeAdvice.tieSwitch(green, orange));
        Item knight2 = Item.of("Knight Cloak", 0, 0).rarity("Rare");
        knight2.add(Item.DAMAGE, 15).add(Item.HEALTH, 15).add(Item.LIFESTEAL, 14.65);
        Item peasant = Item.of("Peasant Cloak", 0, 0).rarity("Common");
        peasant.add(Item.DAMAGE, 5).add(Item.HEALTH, 5).add(Item.LIFESTEAL, 10);
        assertTrue("no Double Hit either way: the rarer", CapeAdvice.tieSwitch(knight2, peasant));
        // report 2242: Green 30.11% against the maintainer's Orange 30.01%, the outlook -0.07 (-0.26..+0.13)
        Item green2 = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        green2.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.DOUBLE_HIT, 30.11);
        CapeOutlook.Result even = new CapeOutlook.Result();
        even.diff = -0.0007; even.lo = -0.0026; even.hi = 0.0013;
        assertTrue("a little more Double Hit decides a tie", CapeAdvice.tieSwitch(green2, orange, even));
        assertFalse("the other way round", CapeAdvice.tieSwitch(orange, green2, even));
        CapeOutlook.Result worse = new CapeOutlook.Result();
        worse.diff = -0.004; worse.lo = -0.006; worse.hi = -0.002;
        assertFalse("not against a clear loss (under DH_TIE)", CapeAdvice.tieSwitch(green2, orange, worse));
    }

    /** A clear result stops after the first batch; a close one keeps going. */
    @Test
    public void stopsEarlyWhenSettled() {
        CapeOutlook.Result r = new CapeOutlook.Result();
        r.diff = 0.03; r.lo = 0.02; r.hi = 0.04;
        assertTrue(CapeOutlook.settled(r));
        r.diff = 0.01; r.lo = -0.002; r.hi = 0.022;
        assertFalse(CapeOutlook.settled(r));
        r.diff = 0.001; r.lo = -0.005; r.hi = 0.007;
        assertTrue("inside a tie both ways", CapeOutlook.settled(r));
    }

    @Test
    public void stopsWhenAsked() {
        RefSet.stored = java.util.Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Item c = b.items.get(Slot.CLOAK);
        assertNull(CapeOutlook.run(b, c, c, settings(), 30, 1, (done, total) -> false));
    }

    /** Worse for sure: no outlook (2026-12-07, the user: a Melee cloak on a ranged build, the build's sub stat but less of it). */
    @Test
    public void dominatedCloakSkipsTheOutlook() {
        Item mine = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        mine.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.DOUBLE_HIT, 30.01);
        Item bare = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        bare.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8);
        assertTrue("its only line changes nothing (dropped by effective)", CapeAdvice.dominated(bare, mine));
        Item less = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        less.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.DOUBLE_HIT, 23.83);
        assertTrue("the same line, less of it", CapeAdvice.dominated(less, mine));
        assertTrue("the very same", CapeAdvice.dominated(mine, mine));
        Item more = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        more.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.DOUBLE_HIT, 30.11);
        assertFalse("more Double Hit", CapeAdvice.dominated(more, mine));
        Item other = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        other.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.ATTACK_SPEED, 5);
        assertFalse("another line", CapeAdvice.dominated(other, mine));
        Item rare = Item.of("Knight Cloak", 0, 0).rarity("Rare");
        rare.add(Item.DAMAGE, 15).add(Item.HEALTH, 15);
        assertFalse("rarer", CapeAdvice.dominated(rare, mine));
        Item cd = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        cd.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.COMP_COOLDOWN, -2.37);
        Item mineCd = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        mineCd.add(Item.DAMAGE, 19.8).add(Item.HEALTH, 19.8).add(Item.COMP_COOLDOWN, -5.14);
        assertTrue("less cooldown cut", CapeAdvice.dominated(cd, mineCd));
        assertFalse("more cooldown cut", CapeAdvice.dominated(mineCd, cd));
    }

    /** Lines that change nothing for the build are dropped: Melee on a ranged build. */
    @Test
    public void meleeLineIsNothingOnARangedBuild() {
        Build b = OwnCheckTest.build(true);
        b.focus = "ranged";
        Item c = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        c.level = 1;
        c.add(Item.DAMAGE, 10).add(Item.HEALTH, 10).add(Item.MELEE, 24.02);
        Item e = CapeAdvice.effective(b, c);
        assertEquals(0, e.get(Item.MELEE), 0);
        assertEquals(10, e.get(Item.DAMAGE), 0);
        Item d = Item.of("Orange Cloak", 0, 0).rarity("Uncommon");
        d.level = 1;
        d.add(Item.DAMAGE, 10).add(Item.HEALTH, 10).add(Item.DOUBLE_HIT, 24.02);
        assertEquals(24.02, CapeAdvice.effective(b, d).get(Item.DOUBLE_HIT), 0);
    }

    /** The equipped side reused from another cloak gives the very numbers worked out from scratch. */
    @Test
    public void reusedEquippedSideChangesNothing() {
        RefSet.stored = java.util.Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Item keep = b.items.get(Slot.CLOAK);
        Item x = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        x.add(Item.DAMAGE, 10).add(Item.HEALTH, 10).add(Item.CRIT_CHANCE, 10);
        Item y = Item.of("Green Cloak", 0, 0).rarity("Uncommon");
        y.add(Item.DAMAGE, 10).add(Item.HEALTH, 10).add(Item.ATTACK_SPEED, 20);
        CapeOutlook.clearKeepSides();
        CapeOutlook.Result fresh = CapeOutlook.run(b, x, keep, settings(), 4, 2, null);
        assertEquals(0, fresh.keepReused);
        CapeOutlook.clearKeepSides();
        CapeOutlook.run(b, y, keep, settings(), 4, 2, null);
        CapeOutlook.Result reused = CapeOutlook.run(b, x, keep, settings(), 4, 2, null);
        assertEquals(4, reused.keepReused);
        assertEquals(fresh.diff, reused.diff, 0);
        assertEquals(fresh.lo, reused.lo, 0);
    }
}
