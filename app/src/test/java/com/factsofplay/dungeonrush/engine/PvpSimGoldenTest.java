package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * The fight simulation's results, bit for bit, over 3,000 generated matchups that use every fighter field and every
 * pet (melee and ranged, knockback, thorns, regeneration, slows, clones, immortality, block bonus, timeouts). The
 * golden digests were written by the simulation before it was made allocation-free; any change to the event order
 * or to the random number stream shows here as a different block.
 */
public class PvpSimGoldenTest {
    static final int MATCHUPS = 3000, BLOCK = 100, RUNS = 25;

    static PvpSim.Fighter fighter(Random g, int i) {
        PvpSim.Fighter f = new PvpSim.Fighter();
        f.name = "f" + i;
        f.hit = 1000 * Math.exp(g.nextDouble() * 6);
        f.maxHp = f.hit * (2 + g.nextDouble() * 12);
        f.attackSpeed = g.nextDouble() * 200;
        f.crit = g.nextDouble() * 60;
        f.critDamage = g.nextDouble() * 300;
        f.mega = g.nextInt(3) == 0 ? g.nextDouble() * 20 : 0;
        f.doubleHit = g.nextDouble() * 100;
        f.triple = g.nextInt(3) == 0 ? g.nextDouble() * 40 : 0;
        f.block = g.nextDouble() * 30;
        f.lifesteal = g.nextDouble() * 80;
        f.regen = g.nextInt(4) == 0 ? g.nextDouble() * 5 : 0;
        f.thorns = g.nextInt(4) == 0 ? g.nextDouble() * 30 : 0;
        f.meleeDef = g.nextInt(3) == 0 ? g.nextDouble() * 50 : 0;
        f.rangedDef = g.nextInt(3) == 0 ? g.nextDouble() * 50 : 0;
        f.critTaken = g.nextInt(4) == 0 ? g.nextDouble() * 50 : 0;
        f.knockback = g.nextInt(3) == 0 ? g.nextDouble() * 30 : 0;
        f.ranged = g.nextBoolean();
        f.projectileSpeed = new double[]{7, 8, 10, 15, 20}[g.nextInt(5)];
        f.moveSpeed = PvpSim.walkSpeed(1 + g.nextDouble(), g.nextDouble() * 0.3);
        int pets = g.nextInt(4);
        for (int p = 0; p < pets; p++) {
            Pets.Def d = Pets.DEFS[g.nextInt(Pets.DEFS.length)];
            f.pets.add(new Pets.Equipped(d, 1 + g.nextInt(120), g.nextDouble() * 40, g.nextDouble() * 30));
        }
        return f;
    }

    /** One SHA-256 digest (hex) per BLOCK matchups over every number simulate / simulateUncertain return. */
    static List<String> digests() throws Exception {
        Random g = new Random(20261221L);
        List<String> out = new ArrayList<>();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (int i = 0; i < MATCHUPS; i++) {
            PvpSim.Fighter me = fighter(g, 2 * i), op = fighter(g, 2 * i + 1);
            if (i % 7 == 0) op.maxHp *= 50;   // long fights that reach the time limit
            PvpSim.Result r = PvpSim.simulate(me, op, RUNS, 1000L + i);
            put(md, r);
            if (i % 50 == 0) put(md, PvpSim.simulateUncertain(me, op, 0.12, 60, 77L * i, i % 3, i % 2));
            if ((i + 1) % BLOCK == 0) {
                StringBuilder sb = new StringBuilder();
                for (byte b : md.digest()) sb.append(String.format("%02x", b));
                out.add(sb.toString());
            }
        }
        return out;
    }

    static void put(MessageDigest md, PvpSim.Result r) {
        double[] v = {r.win, r.avgTime, r.theirLanded, r.myHits, r.theirHits, r.lo, r.hi, r.winWithResults, r.resultsUsed,
                r.resultsContradict ? 1 : 0, r.runs};
        for (double x : v) {
            long bits = Double.doubleToLongBits(x);
            for (int k = 0; k < 8; k++) md.update((byte) (bits >>> (8 * k)));
        }
    }

    static List<String> golden() throws Exception {
        try (InputStream in = PvpSimGoldenTest.class.getResourceAsStream("/pvpsim-golden.txt")) {
            List<String> out = new ArrayList<>();
            for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) if (!l.trim().isEmpty()) out.add(l.trim());
            return out;
        }
    }

    @Test
    public void bitEqualToTheGoldenDigests() throws Exception {
        List<String> want = golden(), got = digests();
        assertEquals(MATCHUPS / BLOCK, want.size());
        for (int i = 0; i < want.size(); i++) assertEquals("matchups " + i * BLOCK + ".." + ((i + 1) * BLOCK - 1), want.get(i), got.get(i));
    }

    /** Prints the digests (how the golden file was made, with the simulation as it was before). */
    public static void main(String[] a) throws Exception {
        for (String s : digests()) System.out.println(s);
    }
}
