package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.OwnCheckTest.it;
import static org.junit.Assert.*;

import org.junit.Test;

/**
 * 2026-11-26, an opponent (4.50T, melee Dread Dagger, DH 44%, all 8 items and his pets read): "48%", and two fights
 * lost. The fight is a race: his first swing as a double hit kills me before my sixth javelin (his DH 0: 85%, 100%:
 * 7%). When his swing lands depends on his walk, and his Movement Speed mastery is not on his profile: x1.1 was
 * assumed then (48%); since v148 the max, x2.0 (23%), and the note gives the slower ones (x1.0 47%, x1.2 33%).
 */
public class WalkNoteTest {
    static Build me() {
        Build b = Build.defaults();
        b.baseDamage = 1930;
        b.items.clear();
        b.items.put(Slot.WEAPON, it("Undying Bow [Range]", 71050, 0, "Immortal", 1, Item.CRIT_CHANCE, 4.6, Item.HEALTH, 4.28, Item.LIFESTEAL, 11.86).weapon("ranged"));
        b.items.put(Slot.HELMET, it("Chill Cape", 0, 144437, "Ancient", 1, Item.DAMAGE, 4.06, Item.DOUBLE_HIT, 21.66));
        b.items.put(Slot.GLOVES, it("Frost Gloves", 48573, 0, "Ancient", 104, Item.DOUBLE_HIT, 11.83, Item.RANGED, 9.64));
        b.items.put(Slot.WINGS, it("Fiend", 188550, 628500, "Ancient", 73, Item.ATTACK_SPEED, 33.66, Item.DAMAGE, 10.0, Item.DOUBLE_HIT, 12.6, Item.HEALTH, 14.6));
        b.items.put(Slot.OFFHAND, it("Frost Shield", 0, 96291, "Ancient", 1, Item.LIFESTEAL, 10.62, Item.ATTACK_SPEED, 35.75));
        b.items.put(Slot.NECKLACE, it("Chill Necklace", 0, 68938, "Ancient", 6, Item.ATTACK_SPEED, 16.05, Item.LIFESTEAL, 19.33));
        b.items.put(Slot.RING, it("Frost Ring", 19543, 0, "Ancient", 2, Item.ATTACK_SPEED, 18.75, Item.DOUBLE_HIT, 33.16));
        Item cl = Item.of("Orange Cloak", 0, 0).rarity("Uncommon").add(Item.DAMAGE, 17.2).add(Item.HEALTH, 17.2).add(Item.DOUBLE_HIT, 34.57);
        cl.level = 37;
        b.items.put(Slot.CLOAK, cl);
        int[] runes = {7, 6, 5, 7, 6, 4, 5, 4};
        Slot[] s = {Slot.WEAPON, Slot.HELMET, Slot.GLOVES, Slot.WINGS, Slot.OFFHAND, Slot.NECKLACE, Slot.RING, Slot.CLOAK};
        for (int i = 0; i < 8; i++) b.runes.put(s[i], runes[i]);
        b.pets.clear();
        Object[][] pets = {{"Arcane Paw", 7880, 10500, 1}, {"Blaze Tail", 2140, 2850, 0}, {"Ember Fist", 37, 112, 0},
                {"Flame Wing", 157, 210, 0}, {"Frost Claw", 727, 7280, 0}, {"Glacier Fist", 5100, 15300, 1},
                {"Life Horn", 52, 525, 0}, {"Magic Wool", 18, 180, 0}, {"Snow Fang", 103, 310, 0},
                {"Spark Mouse", 52, 70, 0}, {"Storm Eye", 1470, 4410, 0}, {"Vital Root", 2550, 25500, 1}};
        for (Object[] p : pets) b.pets.put((String) p[0], new double[]{(Integer) p[1], (Integer) p[2], (Integer) p[3], 1});
        b.focus = "ranged";
        b.moveMastery = 1.20;
        return b;
    }

    static PvpSim.Fighter opponentS() {
        PvpSim.Fighter o = new PvpSim.Fighter();
        o.name = "opponent S";
        o.hit = 1.32e6; o.maxHp = 3.80e6; o.attackSpeed = 34.75; o.doubleHit = 43.61; o.crit = 7.77; o.critDamage = 85.64;
        o.lifesteal = 11.72; o.block = 12.86; o.regen = 8.58; o.ranged = false;
        for (String n : new String[]{"Phantom Gaze", "Echo Wing", "Star Feather"})
            o.pets.add(new Pets.Equipped(Pets.byName(n), 1, 0, -1.36));
        return o;
    }

    @Test
    public void raceDependsOnHisWalk() {
        PvpSim.Fighter me = PvpSim.of(me());
        assertEquals(707105, me.hit, 707105 * 0.01);
        assertEquals(1959017, me.maxHp, 1959017 * 0.01);
        PvpSim.Fighter o = opponentS();
        double w = PvpSim.simulate(me, o, 4000, 1).win;
        assertTrue("" + w, w > 0.17 && w < 0.29);
        // the mastery assumed before v148: the 48% that was shown
        PvpSim.Fighter slow = o.copy();
        slow.moveSpeed = PvpSim.walkSpeed(1.1, 0);
        double ws = PvpSim.simulate(me, slow, 4000, 1).win;
        assertTrue("" + ws, ws > 0.40 && ws < 0.56);
    }
}
