package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.OwnCheckTest.it;
import static org.junit.Assert.*;

import org.junit.Test;

/**
 * PvP video 2026-11-21 against an opponent (melee Void Scythe, DH 91%, 8/8 items and his pets' levels read): the app said
 * 42%, and it was lost 4 times out of 4. Video (t = walk start 12.22 s): my first javelin landed at 1.07 s, his
 * scythe at 1.67 s, 4 javelins of the 6 needed landed before it. The old timing (the fight starting at range, a 1.0 s
 * walk at 2/s) gave me all 6; the walk-in of the code (PvpSim class comment) gives 4.
 */
public class PvpVideoTest {
    static Build me() {
        Build b = Build.defaults();
        b.items.clear();
        b.items.put(Slot.WEAPON, it("Ice Javelin [Range]", 22468, 0, "Ancient", 1, Item.ATTACK_SPEED, 12.66, Item.CRIT_DAMAGE, 73.78).weapon("ranged"));
        b.items.put(Slot.HELMET, it("Druid Hat", 0, 49050, "Artifact", 6, Item.ATTACK_SPEED, 26.54, Item.DOUBLE_HIT, 30.82));
        b.items.put(Slot.GLOVES, it("Chill Gloves", 19258, 0, "Ancient", 1, Item.DOUBLE_HIT, 25.47, Item.HEALTH, 11.36));
        b.items.put(Slot.WINGS, it("Fiend", 149400, 498000, "Ancient", 44, Item.ATTACK_SPEED, 33.66, Item.DAMAGE, 10.0, Item.DOUBLE_HIT, 12.6, Item.HEALTH, 14.6));
        b.items.put(Slot.OFFHAND, it("Wild Quiver", 0, 78600, "Artifact", 108, Item.ATTACK_SPEED, 38.62, Item.RANGED, 3.68));
        b.items.put(Slot.NECKLACE, it("Frost Necklace", 0, 65143, "Ancient", 2, Item.RANGED, 10.69, Item.ATTACK_SPEED, 31.62));
        b.items.put(Slot.RING, it("Frost Ring", 20112, 0, "Ancient", 4, Item.RANGED, 10.18, Item.ATTACK_SPEED, 22.15));
        Item cl = Item.of("Orange Cloak", 0, 0).rarity("Uncommon").add(Item.DAMAGE, 16.0).add(Item.HEALTH, 16.0).add(Item.DOUBLE_HIT, 34.57);
        cl.level = 31;
        b.items.put(Slot.CLOAK, cl);
        int[] runes = {6, 2, 1, 7, 1, 5, 6, 0};
        Slot[] s = {Slot.WEAPON, Slot.HELMET, Slot.GLOVES, Slot.WINGS, Slot.OFFHAND, Slot.NECKLACE, Slot.RING, Slot.CLOAK};
        for (int i = 0; i < 8; i++) b.runes.put(s[i], runes[i]);
        b.pets.clear();
        // every owned pet adds its own damage / health (the report's build, 21.11 12:34)
        Object[][] pets = {{"Arcane Paw", 4950, 6600, 1}, {"Blaze Tail", 1640, 2190, 0}, {"Ember Fist", 33, 100, 0},
                {"Flame Wing", 141, 189, 0}, {"Frost Claw", 540, 5400, 0}, {"Glacier Fist", 3300, 9900, 1},
                {"Life Horn", 48, 480, 0}, {"Magic Wool", 16, 160, 0}, {"Snow Fang", 94, 283, 0},
                {"Spark Mouse", 48, 64, 0}, {"Storm Eye", 1130, 3380, 0}, {"Vital Root", 1650, 16500, 1}};
        for (Object[] p : pets) b.pets.put((String) p[0], new double[]{(Integer) p[1], (Integer) p[2], (Integer) p[3], 1});
        b.focus = "ranged";
        b.moveMastery = 1.20;   // Movement Speed mastery Lvl 4
        return b;
    }

    static PvpSim.Fighter opponentR() {
        PvpSim.Fighter f = new PvpSim.Fighter();
        f.name = "opponent R"; f.hit = 1.46e6; f.maxHp = 2.76e6; f.attackSpeed = 35.11; f.doubleHit = 90.65; f.critDamage = 75.13;
        f.lifesteal = 16.15; f.regen = 8.33; f.ranged = false;
        f.moveSpeed = 2.27;   // measured on the video
        f.pets.add(new Pets.Equipped(Pets.byName("Vital Root"), 18, 22.59, 0));
        f.pets.add(new Pets.Equipped(Pets.byName("Glacier Fist"), 19, 22.59, 0));
        f.pets.add(new Pets.Equipped(Pets.byName("Arcane Paw"), 18, 22.59, 0));
        return f;
    }

    @Test
    public void opponentRIsALoss() {
        PvpSim.Fighter me = PvpSim.of(me());
        assertEquals(472.06e3, me.hit, 1.5e3);   // the video's numbers: 472.06K
        PvpSim.Result r = PvpSim.simulateUncertain(me, opponentR(), 0.03, 4000, 1);
        assertTrue("win " + r.win + " " + r.lo + "-" + r.hi, r.win < 0.1 && r.hi < 0.2);
        assertNull("no 1-vs-2-hits note for a DH 91% swing", PvpSim.edgeNote(me, opponentR(), r));
    }

    @Test
    public void walkInAsInTheVideo() {
        PvpSim.Fighter me = PvpSim.of(me());
        assertEquals(2.46, me.moveSpeed, 0.01);   // video 2.38
        double[] st = PvpSim.startTimes(me, opponentR());
        assertEquals(0.74, st[0], 0.02);   // video: I stopped 0.78 s after the walk start
        // his first swing: double hit, the first of two at a quarter of his 1 / 1.3511 s cycle; video 1.67 s
        double swing = st[1] + 1 / 1.3511 / 4;
        assertEquals(1.67, swing, 0.1);
    }

    @Test
    public void glacierFistSlowsTheWalkIn() {
        // a melee fighter still walking in when my Glacier Fist's ice ball lands (1.4 + 0.3 s) reaches me later
        PvpSim.Fighter me = new PvpSim.Fighter(), him = new PvpSim.Fighter();
        me.hit = 1; me.maxHp = 1e9; him.hit = 1; him.maxHp = 1e9; him.ranged = false;
        him.moveSpeed = 0.8;   // 3.5 - 1.5 at 0.8/s: still walking at 1.7 s
        PvpSim.Result plain = PvpSim.simulate(me, him, 20, 1);
        me.pets.add(new Pets.Equipped(Pets.byName("Glacier Fist"), 1, 0, 0));
        PvpSim.Result slowed = PvpSim.simulate(me, him, 20, 1);
        assertTrue(plain.theirLanded + " -> " + slowed.theirLanded, slowed.theirLanded < plain.theirLanded);
    }

    /** Past results never change the estimate itself; they give a second number (only won / lost is known). */
    @Test
    public void resultsAreASecondNumber() {
        PvpSim.Fighter me = PvpSim.of(me());
        // like another opponent (2026-11-22): one swing kills me only if his hit is a little over the estimate
        PvpSim.Fighter bal = new PvpSim.Fighter();
        bal.hit = 1.33e6; bal.maxHp = 3.47e6; bal.attackSpeed = 35.45; bal.lifesteal = 29.53; bal.block = 2.73; bal.regen = 14.23;
        bal.ranged = false;
        PvpSim.Result none = PvpSim.simulateUncertain(me, bal, 0.06, 2000, 7, 0, 0);
        PvpSim.Result two = PvpSim.simulateUncertain(me, bal, 0.06, 2000, 7, 2, 0);
        assertTrue(none.lo + " - " + none.hi, none.hi - none.lo > 0.5);
        assertEquals(none.win, two.win, 1e-12);
        assertEquals(-1, none.winWithResults, 0);
        assertTrue(two.winWithResults > two.win);
        // results no split explains (two wins at 0% for every split): not used
        PvpSim.Fighter strong = opponentR();
        strong.hit *= 10;
        PvpSim.Result odd = PvpSim.simulateUncertain(me, strong, 0.03, 500, 7, 2, 0);
        assertTrue(odd.resultsContradict);
        assertEquals(-1, odd.winWithResults, 0);
    }
}
