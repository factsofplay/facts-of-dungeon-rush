package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;
import org.junit.Test;

/** 2026-11-18, an opponent: his two hits (501.8K) just top my HP (477.7K); 5% softer and he needs three. */
public class EdgeNoteTest {
    @Test
    public void softerEdge() {
        PvpSim.Fighter me = new PvpSim.Fighter();
        me.hit = 179100; me.maxHp = 477700; me.attackSpeed = 152; me.doubleHit = 100;
        PvpSim.Fighter op = new PvpSim.Fighter();
        op.hit = 250900; op.maxHp = 879000; op.attackSpeed = 65; op.doubleHit = 31; op.lifesteal = 25.8;
        PvpSim.Result r = new PvpSim.Result();
        r.theirHits = 2; r.lo = 0.25; r.hi = 0.64;
        assertEquals("on the edge: 2 hits from him make 501.8K, your health 477.7K; if his hit is 5% weaker he needs 3 hits (chance 25%-64%)",
                PvpSim.edgeNote(me, op, r));
        // harder edge still reported when it is the nearer one (another opponent: 203K against 219K HP, two hits)
        op.hit = 203000; me.maxHp = 219000;
        assertTrue(PvpSim.edgeNote(me, op, r).startsWith("on the edge: if his hit is 8% stronger he takes you down in 1 hit"));
    }
}
