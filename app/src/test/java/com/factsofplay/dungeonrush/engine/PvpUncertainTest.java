package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * An opponent (2026-11-14): shown 77%, lost twice. His Block Chance line was lost by OCR (block 0 instead of 9.43%), and
 * his estimated hit (203K) was only 8% under my HP (219K): a little harder and he needs one hit instead of two.
 */
public class PvpUncertainTest {

    static PvpSim.Fighter me() {
        PvpSim.Fighter me = new PvpSim.Fighter();
        me.hit = 74750; me.maxHp = 219120; me.attackSpeed = 153.9; me.doubleHit = 91.5; me.lifesteal = 72.9;
        return me;
    }

    static ProfileParser.Profile opponentE(boolean withBlock) {
        ProfileParser.Profile p = new ProfileParser.Profile();
        p.name = "opponent E";
        p.power = 92.45e9;
        p.weaponName = "Ice Javelin";
        p.weaponRanged = true;
        int[] rar = {7, 6, 7, 6, 7, 6, 7, 1}, lv = {1, 11, 1, 32, 1, 5, 1, 25};
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = new ProfileParser.Tile();
            t.rarity = rar[i]; t.levels.add(lv[i]); t.rune = 0;
            p.tiles[i] = t;
        }
        if (withBlock) p.stats.put(Item.BLOCK, 9.43);
        p.stats.put(Item.ATTACK_SPEED, 23.54); p.stats.put(Item.MELEE, 77.06); p.stats.put(Item.DAMAGE, 13.01);
        p.stats.put(Item.CRIT_DAMAGE, 113.22); p.stats.put(Item.COMP_DAMAGE, 15.24); p.stats.put(Item.HEALTH, 8.35);
        p.stats.put(Item.RANGED, 37.49); p.stats.put(Item.COMP_COOLDOWN, -3.0); p.stats.put(Item.CRIT_CHANCE, 4.0);
        return p;
    }

    @Test
    public void opponentEIsNoLongerA77PercentFight() {
        PvpSim.Fighter me = me();
        OpponentModel.Estimate old = OpponentModel.estimate(opponentE(false));
        double before = PvpSim.simulate(me, old.fighter, 4000, 1).win;
        assertTrue("as shown then: " + before, before > 0.7);

        OpponentModel.Estimate e = OpponentModel.estimate(opponentE(true));
        assertEquals(9.43, e.fighter.block, 1e-9);
        double point = PvpSim.simulate(me, e.fighter, 4000, 1).win;
        assertTrue("block alone: " + point, point < 0.6);

        assertTrue("sigma " + e.sigma, e.sigma > 0.08 && e.sigma < 0.2);
        PvpSim.Result r = PvpSim.simulateUncertain(me, e.fighter, e.sigma, 4000, 1);
        assertTrue("with the hit / HP split uncertain: " + r.win, r.win < 0.5);
        assertTrue("range " + r.lo + ".." + r.hi, r.lo < 0.05 && r.hi > 0.75);
        String note = PvpSim.edgeNote(me, e.fighter, r);
        assertTrue(note, note != null && note.startsWith("on the edge: if his hit is 8% stronger he takes you down in 1 hit"));
    }

    @Test
    public void steadyFightHasNoSpreadNote() {
        PvpSim.Fighter me = me(), weak = new PvpSim.Fighter();
        weak.hit = 20000; weak.maxHp = 150000; weak.attackSpeed = 10;
        PvpSim.Result r = PvpSim.simulateUncertain(me, weak, 0.12, 2000, 1);
        assertEquals(1.0, r.win, 1e-9);
        assertEquals(null, PvpSim.edgeNote(me, weak, r));
    }

    /** Projectile speed of every ranged weapon. */
    @Test
    public void projectileSpeeds() {
        String[][] w = {{"Sling", "20"}, {"Throwing Stick", "20"}, {"Primitive Bow", "20"}, {"Javelin", "10"}, {"Bow", "10"},
                {"Viking Spear", "10"}, {"Viking Bow", "10"}, {"Longbow", "10"}, {"Squire Javelin", "15"}, {"Soldier Bow", "15"},
                {"Squire Crossbow", "15"}, {"Knight Javelin", "15"}, {"Knight Crossbow", "15"}, {"Flame Staff", "7"},
                {"Mystic Kunai", "8"}, {"Arcane Bow [Range]", "8"}, {"Wizard Staff", "7"}, {"Sacred Spear", "8"},
                {"Druidic Crossbow", "8"}, {"Wild Staff", "7"}, {"Ice Javelin", "8"}, {"Frost Bow", "8"}, {"Ice Staff", "7"},
                {"Undying Bow", "8"}, {"Void Javelin", "8"}, {"Tyrant Staff", "7"}, {"Celestial Lightning", "8"},
                {"Eternal Crossbow", "8"}, {"Radiant Staff", "7"}};
        for (String[] x : w) assertEquals(x[0], Double.parseDouble(x[1]), PvpSim.projectileSpeed(x[0]), 0);
        // as ML Kit read his weapon (report 2026-11-15): still the Ice Javelin, not a plain Javelin (10)
        assertEquals(8, PvpSim.projectileSpeed("lee Javelin [Range]"), 0);
        assertEquals(8, PvpSim.projectileSpeed("lce Javelin [Range]"), 0);
        assertEquals("Ice Javelin", ItemNames.find("lee Javelin [Range]").name);
    }
}
