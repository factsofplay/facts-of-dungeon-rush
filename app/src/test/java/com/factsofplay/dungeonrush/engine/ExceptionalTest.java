package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** Exceptional sub stats: names, and their effect in the formulas. */
public class ExceptionalTest {

    /** The game's labels, as OCR text without spaces. */
    @Test
    public void gameLabels() {
        String[][] labels = {{"Triple Hit Chance", Item.TRIPLE}, {"Melee Defense", Item.MELEE_DEF}, {"Ranged Defense", Item.RANGED_DEF},
                {"Mega Crit Chance", Item.MEGA_CRIT}, {"Thorns", Item.THORNS}, {"Critical Damage Taken", Item.CRIT_TAKEN},
                {"Movement Speed", Item.MOVE_SPEED}, {"Knockback", Item.KNOCKBACK},
                {"Double Hit Chance", Item.DOUBLE_HIT}, {"Critical Damage", Item.CRIT_DAMAGE}, {"Melee Damage", Item.MELEE},
                {"Ranged Damage", Item.RANGED}, {"Health Regen", Item.REGEN}, {"Block Chance", Item.BLOCK}};
        for (String[] l : labels) assertEquals(l[0], l[1], PickParser.statKey(PickParser.normalize(l[0])));
    }

    @Test
    public void names() {
        assertEquals(Item.TRIPLE, PickParser.statKey("triplehitchance"));
        assertEquals(Item.MEGA_CRIT, PickParser.statKey("megacritchance"));
        assertEquals(Item.THORNS, PickParser.statKey("thorns"));
        // must not fall into the ordinary ones that share their first word
        assertEquals(Item.CRIT_TAKEN, PickParser.statKey("criticaldamagetaken"));
        assertEquals(Item.MELEE_DEF, PickParser.statKey("meleedefence"));
        assertEquals(Item.RANGED_DEF, PickParser.statKey("rangeddefense"));
        assertEquals(Item.MELEE_DEF, PickParser.statKey("meleedefnce"));     // OCR typo
        assertEquals(Item.MELEE, PickParser.statKey("meleedamage"));
        assertEquals(Item.CRIT_DAMAGE, PickParser.statKey("criticaldamage"));
        assertEquals(Item.MOVE_SPEED, PickParser.statKey("movementspeed"));
        assertEquals(Item.KNOCKBACK, PickParser.statKey("knockback"));
        // the item text round trip used by the report / history
        Item it = ItemText.parse("Exceptional Bow [Range] | Hasar 5.60K | +10.00% Triple Hit | +5.00% Thorns");
        assertEquals(10, it.get(Item.TRIPLE), 1e-9);
        assertEquals(5, it.get(Item.THORNS), 1e-9);
    }

    static Build base() {
        Build b = new Build();
        b.items.put(Slot.WEAPON, Item.of("Bow", 5000, 0).weapon("ranged").add(Item.DOUBLE_HIT, 100).add(Item.CRIT_CHANCE, 10));
        b.items.put(Slot.HELMET, Item.of("Hat", 0, 40000));
        return b;
    }

    @Test
    public void tripleCountsEvenAtFullDoubleHit() {
        Build b = base();
        double dps = b.stats().dps;
        b.items.get(Slot.HELMET).add(Item.TRIPLE, 10);
        // 3 * 0.1 + 0.9 * 2 = 2.1 hits instead of 2
        assertEquals(1.05, b.stats().dps / dps, 1e-9);
    }

    @Test
    public void megaCritAndDefences() {
        Build b = base();
        Build.Stats s0 = b.stats();
        b.items.get(Slot.HELMET).add(Item.MEGA_CRIT, 5);
        double m = 1 + Build.BASE_CRIT_MULT;
        double want = (0.05 * 2 * m + 0.95 * (0.1 * m + 0.9)) / (0.1 * m + 0.9);
        assertEquals(want, b.stats().dps / s0.dps, 1e-9);

        Build d = base();
        d.items.get(Slot.HELMET).add(Item.MELEE_DEF, 100).add(Item.RANGED_DEF, 100);
        assertEquals(2.0, d.stats().defenceMult, 1e-9);
        assertTrue(Evaluator.score(d.stats(), 0) > 1.9 * Evaluator.score(s0, 0));
        // the simulator gets them too
        PvpSim.Fighter f = PvpSim.of(d);
        assertEquals(100, f.meleeDef, 1e-9);
        assertEquals(100, f.rangedDef, 1e-9);
    }

    @Test
    public void pickOneWithExceptionalStatsIsNotRejected() {
        Item it = new Item();
        it.name = "Exceptional Ring";
        it.rarity = "Mythic";
        it.flatDamage = 2000;
        it.add(Item.DAMAGE, 10).add(Item.LIFESTEAL, 10).add(Item.TRIPLE, 12);
        assertNull(PickParser.implausible(it));
    }

    /** Knockback: a ranged build pushes melee out of their 1.5 range (game physics); against ranged it is about even. */
    @Test
    public void knockbackHelpsRangedAgainstMelee() {
        PvpSim.Fighter me = new PvpSim.Fighter();
        me.hit = 48e3; me.maxHp = 140e3; me.attackSpeed = 133; me.doubleHit = 100; me.lifesteal = 33;
        PvpSim.Fighter melee = new PvpSim.Fighter();
        melee.hit = 60e3; melee.maxHp = 160e3; melee.attackSpeed = 60; melee.doubleHit = 50; melee.lifesteal = 25; melee.ranged = false;
        // the walk this was measured with (Movement Speed mastery x1.1 for both)
        me.moveSpeed = melee.moveSpeed = PvpSim.walkSpeed(1.1, 0);
        // make him an even match for me without knockback
        double lo = 0.2, hi = 20;
        for (int i = 0; i < 16; i++) {
            double k = Math.sqrt(lo * hi);
            PvpSim.Fighter t = copy(melee);
            t.hit *= Math.sqrt(k); t.maxHp *= Math.sqrt(k);
            if (PvpSim.simulate(me, t, 2000, 4).win > 0.5) lo = k; else hi = k;
        }
        melee.hit *= Math.sqrt(lo); melee.maxHp *= Math.sqrt(lo);
        PvpSim.Fighter kb = copy(me);
        kb.knockback = 15;
        double w0 = PvpSim.simulate(me, melee, 20000, 5).win, w1 = PvpSim.simulate(kb, melee, 20000, 5).win;
        assertTrue(w0 + " -> " + w1, w1 > w0 + 0.05);
        // against a ranged opponent both have to step in again: no real change
        PvpSim.Fighter ranged = copy(me);
        double r0 = PvpSim.simulate(me, ranged, 20000, 6).win, r1 = PvpSim.simulate(kb, ranged, 20000, 6).win;
        assertEquals(r0, r1, 0.03);
        // a melee build pushing a ranged opponent away only slows itself down
        PvpSim.Fighter mk = copy(melee);
        mk.knockback = 15;
        assertTrue(PvpSim.simulate(mk, me, 20000, 7).win <= PvpSim.simulate(melee, me, 20000, 7).win + 0.01);
    }

    @Test
    public void knockbackInPickOneScore() {
        Build r = base();
        double s0 = Evaluator.score(r.stats(), 0);
        r.items.get(Slot.HELMET).add(Item.KNOCKBACK, 15);
        assertTrue(Evaluator.score(r.stats(), 0) > s0);                  // ranged: worth something
        Build m = base();
        m.items.put(Slot.WEAPON, Item.of("Sword", 5000, 0).weapon("melee").add(Item.DOUBLE_HIT, 100).add(Item.CRIT_CHANCE, 10));
        double m0 = Evaluator.score(m.stats(), 0);
        m.items.get(Slot.HELMET).add(Item.KNOCKBACK, 15);
        assertTrue(Evaluator.score(m.stats(), 0) < m0);                  // melee: costs
    }

    static PvpSim.Fighter copy(PvpSim.Fighter a) {
        PvpSim.Fighter f = new PvpSim.Fighter();
        f.hit = a.hit; f.maxHp = a.maxHp; f.attackSpeed = a.attackSpeed; f.doubleHit = a.doubleHit; f.lifesteal = a.lifesteal;
        f.crit = a.crit; f.critDamage = a.critDamage; f.block = a.block; f.ranged = a.ranged; f.knockback = a.knockback;
        return f;
    }
}
