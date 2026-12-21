package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * 1.1.16: a set's win chances are kept by the fighter's exact key (RefSet.win, PvpSim.Key): the equipped build is
 * simulated once per set, not on every Pick One, and the chance is the same bits as simulated again.
 */
public class WinMemoTest {
    static RefSet set() {
        Random g = new Random(5);
        List<PvpSim.Fighter> opps = new ArrayList<>();
        for (int i = 0; i < 3; i++) opps.add(PvpSimGoldenTest.fighter(g, i));
        return RefSet.of(opps, Arrays.asList(0.5, 0.3, 0.2));
    }

    /** The chance as RefSet.win worked it out before the memo. */
    static double plain(RefSet s, PvpSim.Fighter me, int runs) {
        double w = 0;
        for (int i = 0; i < s.opps.size(); i++) w += s.weights.get(i) * PvpSim.simulate(me, s.opps.get(i), runs, 7919L * i + 1).win;
        return w;
    }

    @Test
    public void theSameFighterIsSimulatedOnce() {
        RefSet s = set();
        PvpSim.Fighter me = PvpSimGoldenTest.fighter(new Random(9), 99);
        double first = s.win(me, 40);
        assertEquals(0, s.memoHits.get());
        assertEquals(Double.doubleToLongBits(plain(s, me, 40)), Double.doubleToLongBits(first));
        // a copy is the same fighter: from the memo, the same bits
        assertEquals(Double.doubleToLongBits(first), Double.doubleToLongBits(s.win(me.copy(), 40)));
        assertEquals(1, s.memoHits.get());
        // another run count or another fighter is simulated
        assertEquals(Double.doubleToLongBits(plain(s, me, 41)), Double.doubleToLongBits(s.win(me, 41)));
        PvpSim.Fighter other = me.copy();
        other.lifesteal += 0.01;
        assertEquals(Double.doubleToLongBits(plain(s, other, 40)), Double.doubleToLongBits(s.win(other, 40)));
        assertEquals(1, s.memoHits.get());
    }

    /** Every field of a fighter is in its key, so a fighter that would fight differently never takes another's chance. */
    @Test
    public void everyFighterFieldIsInTheKey() throws Exception {
        PvpSim.Fighter base = PvpSimGoldenTest.fighter(new Random(3), 1);
        base.pets.clear();
        base.pets.add(new Pets.Equipped(Pets.DEFS[0], 10, 5, 5));
        PvpSim.Key k0 = PvpSim.key(base, 300);
        assertEquals(k0, PvpSim.key(base.copy(), 300));
        assertEquals(k0.hashCode(), PvpSim.key(base.copy(), 300).hashCode());
        assertNotEquals(k0, PvpSim.key(base, 301));
        int fields = 0;
        for (Field f : PvpSim.Fighter.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            fields++;
            PvpSim.Fighter c = base.copy();
            Class<?> t = f.getType();
            if (t == double.class) f.setDouble(c, f.getDouble(c) + 0.001);
            else if (t == boolean.class) f.setBoolean(c, !f.getBoolean(c));
            else if (t == String.class) f.set(c, f.get(c) + "x");
            else if (t == List.class) {
                List<Pets.Equipped> changed = new ArrayList<>(base.pets);
                changed.add(new Pets.Equipped(Pets.DEFS[1], 10, 5, 5));
                f.set(c, changed);
            } else throw new AssertionError("a field the key test does not know: " + f);
            assertNotEquals(f.getName(), k0, PvpSim.key(c, 300));
        }
        assertTrue(fields >= 20);
        // each of a pet's parts
        PvpSim.Fighter c = base.copy();
        c.pets.set(0, new Pets.Equipped(Pets.DEFS[1], 10, 5, 5));
        assertNotEquals(k0, PvpSim.key(c, 300));
        c.pets.set(0, new Pets.Equipped(Pets.DEFS[0], 11, 5, 5));
        assertNotEquals(k0, PvpSim.key(c, 300));
        c.pets.set(0, new Pets.Equipped(Pets.DEFS[0], 10, 6, 5));
        assertNotEquals(k0, PvpSim.key(c, 300));
        c.pets.set(0, new Pets.Equipped(Pets.DEFS[0], 10, 5, 6));
        assertNotEquals(k0, PvpSim.key(c, 300));
    }

    /** The verdict says how long getting its sets took (the log's "sets ... ms" next to the fights). */
    @Test
    public void theVerdictTimesItsSets() {
        Build b = RarityTieTest.now();
        b.baseDamage += 7;   // a build no other test made the sets for
        Item ring = OwnCheckTest.it("Crystal Ring", 1930, 0, "Mythic", 1, Item.RANGED, 8.78, Item.HEALTH, 7.00);
        long t0 = System.nanoTime();
        Evaluator.Result r = Evaluator.compare(b, Slot.RING, b.items.get(Slot.RING), ring);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(r.setsMs + " ms of " + ms, r.setsMs > 0);
        if (r.draws == 1) assertTrue(r.setsMs + " ms of " + ms, r.setsMs <= ms);
    }
}
