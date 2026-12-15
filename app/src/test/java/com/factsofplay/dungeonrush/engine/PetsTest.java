package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * Pets on profile popups (icons) and in the fight (abilities). An opponent (2026-11-14) had three Epic pets: Arcane Paw
 * (beam), Vital Root (heals him) and Glacier Fist (ice ball); their abilities come ~1.4 s into the fight, while the
 * fight with him took ~1.6 s.
 */
public class PetsTest {

    static List<String> read(String img, int yTop) throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/" + img + ".png");
        List<String> out = new ArrayList<>();
        for (Pets.Def d : PetMatcher.read(px, yTop, 1750)) out.add(d.name);
        return out;
    }

    /** Each screen read with the pets learned from the other screens: what was learned elsewhere is read, the rest left out. */
    @Test
    public void iconsOnProfiles() throws Exception {
        try {
            IconBank.use(IconLessons.bankWithout("pets_oppe_20261114"));
            assertEquals(java.util.Arrays.asList("Arcane Paw"), read("pets_oppe_20261114", 1450));
            IconBank.use(IconLessons.bankWithout("pets_opph_20261114"));
            assertEquals(java.util.Arrays.asList(), read("pets_opph_20261114", 1450));
            IconBank.use(IconLessons.bankWithout("pets_e42b5639_20261112"));
            assertEquals(java.util.Arrays.asList("Storm Eye"), read("pets_e42b5639_20261112", 1450));
            IconBank.use(IconLessons.bankWithout("pets_5493ac4b_20261112"));
            assertEquals(java.util.Arrays.asList("Blaze Tail", "Storm Eye"), read("pets_5493ac4b_20261112", 1450));
            // all five screens learned: each reads all its pets
            IconBank.use(IconLessons.bankWithout());
            assertEquals(java.util.Arrays.asList("Arcane Paw", "Vital Root", "Glacier Fist"), read("pets_oppe_20261114", 1450));
            assertEquals(java.util.Arrays.asList("Radiant Talon", "Celestial Mind", "Halo Hare"), read("pets_opph_20261114", 1450));
        } finally {
            IconBank.use(new IconBank());
        }
    }

    @Test
    public void gameValues() {
        Pets.Def g = Pets.byName("Glacier Fist");
        assertEquals(9000 + 450 * 20, g.damage(20), 1e-6);
        assertEquals(3000 + 150 * 20, g.ownAtk(20), 1e-6);
        Pets.Def m = Pets.byName("Celestial Mind");
        assertEquals(1.0, m.initialDelay, 1e-6);
        assertEquals(12.0, m.cooldown, 1e-6);
        assertEquals(10, Pets.byName("Storm Eye").hits);   // 2 s of lightning, a tick every 0.2 s
        // from the ability code (2026-11-16): every pet is simulated now
        for (Pets.Def d : Pets.DEFS) assertEquals(d.name, 0, d.rough);
        assertEquals(1, Pets.byName("Vital Root").healTicks);      // one heal when it starts, then +5% Block for 5 s
        assertEquals(30, Pets.byName("Life Horn").healTicks);      // a heal every 0.1 s for 3 s
        assertEquals(1, Pets.byName("Radiant Talon").healTicks);   // one heal, then the damaging ring
        assertEquals(1.0, Pets.byName("Star Feather").delay, 1e-9);   // the first meteor falls 8 / 8 s
        assertEquals(36, Pets.byName("Halo Hare").cloneHpPct(12), 1e-9);
    }

    /** Halo Hare's clone fights as a copy of its owner for 6 s: the owner gets clearly stronger. */
    @Test
    public void haloHaresCloneFights() {
        PvpSim.Fighter a = new PvpSim.Fighter(), b = new PvpSim.Fighter();
        a.hit = 100; a.maxHp = 3000; a.attackSpeed = 0;
        b.hit = 100; b.maxHp = 3000; b.attackSpeed = 0;
        PvpSim.Result even = PvpSim.simulate(a, b, 400, 1);
        a.pets.add(new Pets.Equipped(Pets.byName("Halo Hare"), 1, 0, 0));
        PvpSim.Result clone = PvpSim.simulate(a, b, 400, 1);
        assertTrue(even.win + " -> " + clone.win, clone.win > 0.95 && even.win < 0.7);
        assertTrue(even.avgTime + " -> " + clone.avgTime, clone.avgTime < even.avgTime);
    }

    /** The clone stands in front of its owner: the other side's hits go to it while it lives. */
    @Test
    public void cloneTakesTheHits() {
        PvpSim.Fighter a = new PvpSim.Fighter(), b = new PvpSim.Fighter();
        a.hit = 1; a.maxHp = 10000; a.attackSpeed = 0;    // a only lasts while b's hits land on the clone
        b.hit = 1000; b.maxHp = 1e9; b.attackSpeed = 0;
        PvpSim.Result plain = PvpSim.simulate(a, b, 200, 1);
        a.pets.add(new Pets.Equipped(Pets.byName("Halo Hare"), 40, 0, 0));   // clone with 50% of a's health
        PvpSim.Result clone = PvpSim.simulate(a, b, 200, 1);
        assertTrue(plain.avgTime + " -> " + clone.avgTime, clone.avgTime > plain.avgTime + 3);
    }

    /** Pets aim at the nearest enemy too: Arcane Paw's beam goes into the clone, Star Feather's meteors hit both. */
    @Test
    public void petsAndTheClone() {
        assertTrue(!Pets.byName("Arcane Paw").hitsBoth());
        assertTrue(Pets.byName("Star Feather").hitsBoth());
        assertTrue(Pets.byName("Storm Eye").hitsBoth());
        assertTrue(!Pets.byName("Spark Mouse").hitsBoth());
        PvpSim.Fighter a = new PvpSim.Fighter(), b = new PvpSim.Fighter();
        a.hit = 1; a.maxHp = 1e9; a.attackSpeed = 0;
        b.hit = 1; b.maxHp = 100000; b.attackSpeed = 0;
        a.pets.add(new Pets.Equipped(Pets.byName("Arcane Paw"), 1, 0, 0));
        PvpSim.Result plain = PvpSim.simulate(a, b, 100, 1);
        b.pets.add(new Pets.Equipped(Pets.byName("Halo Hare"), 140, 0, 0));   // a clone with all of b's health
        PvpSim.Result clone = PvpSim.simulate(a, b, 100, 1);
        assertTrue(plain.avgTime + " -> " + clone.avgTime, clone.avgTime > plain.avgTime);
    }

    /** Heals get the owner's Companion Damage like the damage does, in every ability. */
    @Test
    public void healsGetCompanionDamage() {
        PvpSim.Fighter a = new PvpSim.Fighter(), b = new PvpSim.Fighter();
        a.hit = 10; a.maxHp = 100000; a.attackSpeed = 0;
        b.hit = 30000; b.maxHp = 1e9; b.attackSpeed = 0;
        a.pets.add(new Pets.Equipped(Pets.byName("Vital Root"), 1, 0, 0));
        PvpSim.Result plain = PvpSim.simulate(a, b, 50, 1);
        a.pets.clear();
        a.pets.add(new Pets.Equipped(Pets.byName("Vital Root"), 1, 100, 0));
        PvpSim.Result doubled = PvpSim.simulate(a, b, 50, 1);
        assertTrue(plain.avgTime + " -> " + doubled.avgTime, doubled.avgTime >= plain.avgTime);
    }

    @Test
    public void opponentEsPetsTurnTheFight() {
        PvpSim.Fighter me = PvpUncertainTest.me();
        ProfileParser.Profile p = PvpUncertainTest.opponentE(true);
        p.pets.add(Pets.byName("Arcane Paw"));
        p.pets.add(Pets.byName("Vital Root"));
        p.pets.add(Pets.byName("Glacier Fist"));
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(3, e.fighter.pets.size());
        // fitted to his power less the share nothing explains (OpponentModel.UNEXPLAINED; before v184 all of it went
        // to the pets: Lv 10 - 40 here, and another opponent's read 10 - 11 were fitted at ~Lv 43)
        assertTrue("pet level " + e.petLevel, e.petLevel >= 0 && e.petLevel < 15);
        assertEquals("calib", OpponentModel.UNEXPLAINED, e.calib, 0.02);
        assertTrue("sigma " + e.sigma, e.sigma < 0.1);
        PvpSim.Result with = PvpSim.simulateUncertain(me, e.fighter, e.sigma, 4000, 1);
        PvpSim.Fighter noAbilities = e.fighter.copy();
        noAbilities.pets = new ArrayList<>();
        PvpSim.Result without = PvpSim.simulateUncertain(me, noAbilities, e.sigma, 4000, 1);
        assertTrue("without " + without.win, without.win > 0.4);
        assertTrue("with " + with.win, with.win < 0.25);
    }

    @Test
    public void celestialMindKeepsItsOwnerAlive() {
        PvpSim.Fighter a = new PvpSim.Fighter(), b = new PvpSim.Fighter();
        a.hit = 100; a.maxHp = 1000; a.attackSpeed = 0;
        b.hit = 400; b.maxHp = 10000; b.attackSpeed = 0;
        // b attacks from about 0.64 s (both walk in, PvpSim.startTimes), its shots land about 1.6, 2.6, 3.6 s: a dies to
        // the 3rd; Celestial Mind (from 1.4 + 1 s, for 2 s, to 4.4 s) keeps it alive through the 3rd, the 4th kills
        PvpSim.Result plain = PvpSim.simulate(a, b, 50, 1);
        a.pets.add(new Pets.Equipped(Pets.byName("Celestial Mind"), 0, 0, 0));
        PvpSim.Result immortal = PvpSim.simulate(a, b, 50, 1);
        assertEquals(0.0, plain.win, 1e-9);
        assertTrue(plain.avgTime + " -> " + immortal.avgTime, immortal.avgTime > plain.avgTime + 0.9);
    }

    @Test
    public void opponentHsDivinePetsExplainHisPower() {
        int[] rar = {9, 9, 9, 8, 9, 9, 9, 3}, lv = {5, 5, 5, 100, 4, 1, 11, 32}, rn = {9, 8, 8, 8, 8, 8, 8, 8};
        ProfileParser.Profile p = new ProfileParser.Profile();
        p.name = "opponent H";
        p.power = 163.44e12;
        p.weaponName = "Solar Greataxe";
        p.weaponRanged = false;
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = new ProfileParser.Tile();
            t.rarity = rar[i]; t.levels.add(lv[i]); t.rune = rn[i];
            p.tiles[i] = t;
        }
        String[] k = {Item.REGEN, Item.HEALTH, Item.DAMAGE, Item.DOUBLE_HIT, Item.RANGED, Item.MELEE, Item.ATTACK_SPEED,
                Item.LIFESTEAL, Item.CRIT_CHANCE, Item.CRIT_DAMAGE, Item.BLOCK, Item.THORNS, Item.CRIT_TAKEN};
        double[] v = {7.59, 30.68, 20.74, 57.27, 18.02, 60.79, 19.15, 23.75, 17.98, 45.82, 5.22, 13.45, -16.32};
        for (int i = 0; i < k.length; i++) p.stats.put(k[i], v[i]);
        OpponentModel.Estimate before = OpponentModel.estimate(p);
        assertTrue(before.notes.toString(), before.notes.toString().contains("not explained by the gear"));
        p.pets.add(Pets.byName("Radiant Talon"));
        p.pets.add(Pets.byName("Celestial Mind"));
        p.pets.add(Pets.byName("Halo Hare"));
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertTrue(e.notes.toString(), !e.notes.toString().contains("not explained by the gear"));
        assertTrue(e.petNote, !e.petNote.contains("not counted"));
    }

    /**
     * An unread pet takes the level of a read one of its rarity (12 opponents with all 3 pets read: same-rarity pets
     * within 3 levels of each other). An opponent (2026-12-01): ~Lv 43 from the power, read 11 / 11 / 10; %39 -> %86.
     */
    @Test
    public void unreadPetTakesTheLevelOfItsRarity() {
        ProfileParser.Profile p = PvpUncertainTest.opponentE(true);
        p.pets.add(Pets.byName("Arcane Paw"));
        p.pets.add(Pets.byName("Vital Root"));
        p.pets.add(Pets.byName("Glacier Fist"));
        p.petLevels.put("Vital Root", 16);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        for (Pets.Equipped q : e.fighter.pets) assertEquals(q.def.name, 16, q.level, 0.001);
        assertTrue(e.petNote, e.petNote.contains("Arcane Paw ~Lv 16 (as Vital Root)"));
        assertTrue(String.join(" | ", e.notes), String.join(" | ", e.notes).contains("pet level estimated (Arcane Paw, Glacier Fist)"));
    }

    /** A read rarer pet at Lv 1 (just got) is no ceiling for the commoner ones (an opponent: Phantom Gaze 1, the others 46 / 43). */
    @Test
    public void rarerPetIsAFloorNotTheLevel() {
        ProfileParser.Profile p = PvpUncertainTest.opponentE(true);
        p.pets.add(Pets.byName("Phantom Gaze"));
        p.pets.add(Pets.byName("Vital Root"));
        p.pets.add(Pets.byName("Arcane Paw"));
        OpponentModel.Estimate none = OpponentModel.estimate(p);
        p.petLevels.put("Phantom Gaze", 30);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        for (Pets.Equipped q : e.fighter.pets)
            if (!q.def.name.equals("Phantom Gaze")) assertTrue(q.def.name + " " + q.level, q.level >= 30);
        assertTrue(none.petLevel + "", none.petLevel < 30);
    }
}
