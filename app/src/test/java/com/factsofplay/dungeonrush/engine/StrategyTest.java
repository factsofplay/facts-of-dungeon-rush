package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Look-ahead with the game's drop model (Strategy + DropModel). */
public class StrategyTest {

    /** The 234 items found 2026-11-11 23:07 - 2026-11-12 00:11 (Pick One right cards). */
    static List<Strategy.PoolItem> history() {
        List<Strategy.PoolItem> out = new ArrayList<>();
        for (String l : Fixtures.lines("pool/history_20261112.tsv")) {
            String[] t = l.split("\t");
            Item it = ItemText.parse(t[1]);
            assertNotNull(t[1], it);
            out.add(new Strategy.PoolItem(Slot.valueOf(t[0]), it));
        }
        return out;
    }

    static List<Strategy.PoolItem> model() {
        return DropModel.pool(DropModelTest.build(), DropModelTest.settings(), 1500, 42);
    }

    @Test
    public void itemTextReadsBackDescribe() {
        Item it = ItemText.parse("Royal Ring | Hasar 1.47K | +5.68% Ranged | +16.36% Lifesteal");
        assertEquals(1470, it.flatDamage, 0);
        assertEquals(5.68, it.get(Item.RANGED), 1e-9);
        assertEquals(16.36, it.get(Item.LIFESTEAL), 1e-9);
        assertEquals("ranged", ItemText.parse("Arcane Bow [Range] | Hasar 5.60K").weaponType);
    }

    /**
     * The hat with Attack Speed + Double Hit while Double Hit is at 100%. Since 2026-11-15 the simulated fights decide
     * and the look-ahead is not consulted when the DPS x EHP score disagrees with them. Until v119 the Wizard Hat
     * (Lifesteal + Ranged) won; since v122 (the walk-in of the code: a melee opponent reaches me sooner, so killing
     * faster counts more) +35% Attack Speed wins although the Double Hit is wasted. The pick follows the simulation.
     */
    @Test
    public void cappedStatHatFollowsTheSimulation() {
        Build b = DropModelTest.build();
        Item hat = Item.of("Hat X", 0, 36430).add(Item.ATTACK_SPEED, 35).add(Item.DOUBLE_HIT, 33);
        hat.rarity = "Mythic";
        hat.level = 104;
        Evaluator.Result r = Evaluator.compare(b, Slot.HELMET, b.items.get(Slot.HELMET), hat, model());
        assertNull(r.plan);
        if (r.winRight > r.winLeft + Evaluator.SIM_TIE) assertEquals(Evaluator.Pick.RIGHT, r.pick);
        else if (r.winLeft > r.winRight + Evaluator.SIM_TIE) assertEquals(Evaluator.Pick.LEFT, r.pick);
        else if (r.pick != Evaluator.Pick.TIE) assertNotNull("even in fights: another rule decided, and says which", r.note);
    }

    /** horizonValue: average of the expected best of t draws, t = 0..h. */
    @Test
    public void horizonValueMath() {
        double[] v = {1, 1, 1, 2};   // one draw in four brings 2
        assertEquals(1, Strategy.horizonValue(v, 1, 0), 1e-12);
        // t = 1: 1.25, so (1 + 1.25) / 2
        assertEquals(1.125, Strategy.horizonValue(v, 1, 1), 1e-12);
    }

    /**
     * On the real history the look-ahead changed nothing: it only acts on real combinations.
     * Speed (2026-11-24: this test alone took 21.7 s of the build): the look-ahead (Strategy.apply) can only make a
     * plan when the other option's outlook is clearly better (Strategy.overturn), and it only argues for the equipped
     * item when the greedy pick is the found one, which needs a DPS x EHP score that is not against it
     * (Evaluator.compare consults the look-ahead only when that score agrees with the simulated fights, or when there
     * are none). Both need no simulated fight; only items that pass them go through the full Evaluator.compare.
     * Checked against the full comparison on all 234: 0 plans either way, 0 items needed the full comparison.
     */
    @Test
    public void realHistoryDecisionsUnchanged() {
        List<Strategy.PoolItem> pool = model();
        Build b = DropModelTest.build();
        double h0 = "melee".equals(b.weaponType()) ? Evaluator.HEAD_START * b.stats().hp : 0;
        int full = 0;
        java.util.Map<Slot, Strategy.Outlook> keep = new java.util.EnumMap<>(Slot.class);   // the equipped item's: once per slot
        for (Strategy.PoolItem c : history()) {
            Item left = b.items.get(c.slot);
            Strategy.Outlook L = keep.computeIfAbsent(c.slot, s -> Strategy.outlook(b, s, left, h0, pool));
            Strategy.Outlook R = Strategy.outlook(b, c.slot, c.item, h0, pool);
            boolean keepPossible = R.now / L.now >= 1 / (1 + Evaluator.TIE) && Strategy.overturn(L, R);
            if (!Strategy.overturn(R, L) && !keepPossible) continue;   // no plan whatever the simulation says
            full++;
            Evaluator.Result r = Evaluator.compare(b, c.slot, left, c.item, pool);
            assertNull(c.slot + " " + c.item.describe() + " -> " + r.plan, r.plan);
        }
        assertTrue("full comparisons: " + full, full <= 23);
    }

    /** The geometric-series horizon average is the same as summing E[max of t draws] for every t. */
    @Test
    public void horizonValueClosedFormMatchesTheSum() {
        java.util.Random rng = new java.util.Random(3);
        for (int h : new int[]{1, 4, 16, 120, 516}) {
            double[] each = new double[300];
            for (int i = 0; i < each.length; i++) each[i] = 1 + rng.nextDouble();
            double now = 1, sum = now;
            double[] v = each.clone();
            java.util.Arrays.sort(v);
            for (int t = 1; t <= h; t++) {
                double e = 0, prev = 0;
                for (int k = 1; k <= v.length; k++) { double f = Math.pow((double) k / v.length, t); e += v[k - 1] * (f - prev); prev = f; }
                sum += e;
            }
            org.junit.Assert.assertEquals(sum / (h + 1), Strategy.horizonValue(each, now, h), 1e-9);
        }
    }

    /** 5,000 drops: 516 Pick Ones with Ancient + Immortal kept at forge 75, 16 with Immortal only, capped at 520. */
    @Test
    public void horizonFollowsTheKeptShare() {
        Strategy.setKeptShare(0.1032);
        org.junit.Assert.assertEquals(516, Strategy.horizon());
        Strategy.setKeptShare(0.0032);
        org.junit.Assert.assertEquals(16, Strategy.horizon());
        Strategy.setKeptShare(1.0);
        org.junit.Assert.assertEquals(Strategy.MAX_PICK_ONES, Strategy.horizon());
        Strategy.setKeptShare(-1);
        org.junit.Assert.assertEquals(Strategy.HORIZON, Strategy.horizon());
    }

    /** Forge 87, Immortal and Divine kept, max level 108, filter off (the maintainer's Auto Loot and mastery, 2026-12-12). */
    static DropModel.Settings settings20261212() {
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 87;
        s.maxLevel = 108;
        s.keepTiers = new java.util.HashSet<>(java.util.Arrays.asList(ItemMath.tier("Immortal"), ItemMath.tier("Divine")));
        return s;
    }

    static Build withOffhand(String rarity, int level) {
        Build b = DropModelTest.build();
        Item it = b.items.get(Slot.OFFHAND).copy();
        it.rarity = rarity;
        it.level = level;
        b.items.put(Slot.OFFHAND, it);
        return b;
    }

    /**
     * Each path's pool follows its own equipped item (2026-12-12, the maintainer's Divine Radiant Shield Lvl 2 against an Infernal
     * Tome Lvl 95): with the Divine one on, Immortal backpacks come at 90 .. max; with the Immortal Lvl 95 on, at
     * 93 .. 99, and Divine ones at Lvl 1.
     */
    @Test
    public void eachPathHasItsOwnDropLevels() {
        DropModel.Settings s = settings20261212();
        List<Strategy.PoolItem> keep = DropModel.pool(withOffhand("Divine", 2), s, 3000, 7);
        List<Strategy.PoolItem> take = DropModel.pool(withOffhand("Immortal", 95), s, 3000, 7);
        int n = 0;
        for (Strategy.PoolItem p : keep)
            if (p.slot == Slot.OFFHAND && p.item.rarity.equalsIgnoreCase("Immortal")) {
                assertTrue(p.item.level + "", p.item.level >= 90 && p.item.level <= 108);
                n++;
            }
        assertTrue(n > 0);
        n = 0;
        for (Strategy.PoolItem p : take)
            if (p.slot == Slot.OFFHAND) {
                if (p.item.rarity.equalsIgnoreCase("Immortal")) assertTrue(p.item.level + "", p.item.level >= 93 && p.item.level <= 99);
                else assertEquals(1, p.item.level);
                n++;
            }
        assertTrue(n > 0);
    }

    /** The look-ahead with a pool for each path: values from each path's own pool, the partner one of its items. */
    @Test
    public void simulationLookAheadWithTwoPools() {
        DropModel.Settings s = settings20261212();
        Build b = withOffhand("Divine", 2);
        Item left = b.items.get(Slot.OFFHAND);
        Item right = left.copy();
        right.rarity = "Immortal";
        right.level = 95;
        right.pct.clear();
        right.add(Item.CRIT_DAMAGE, 77.86).add(Item.ATTACK_SPEED, 18.6).add(Item.LIFESTEAL, 9.45);
        List<Strategy.PoolItem> poolL = DropModel.pool(b, s, 1500, 7), poolR = DropModel.pool(withOffhand("Immortal", 95), s, 1500, 7);
        Strategy.setKeptShare(0.0502);
        Strategy.Outlook L = Strategy.outlook(b, Slot.OFFHAND, left, 0, poolL), R = Strategy.outlook(b, Slot.OFFHAND, right, 0, poolR);
        Strategy.SimOutlook[] so = Strategy.simOutlooks(b, Slot.OFFHAND, left, right, L, R, poolL, poolR, 0.30, 0.31, null);
        assertNotNull(so);
        assertTrue(so[0].value >= 0.30 && so[0].value <= 1);
        assertTrue(so[1].value >= 0.31 && so[1].value <= 1);
        assertTrue(so[0].partner < poolL.size() && so[1].partner < poolR.size());
    }

    /**
     * When the score and the fights disagree on the pair, the look-ahead may only decide by the simulation: without
     * simulated fights it changes nothing (the score's own look-ahead would argue for the score's side).
     */
    @Test
    public void simOnlyNeverUsesTheScoresLookAhead() {
        List<Strategy.PoolItem> pool = model();
        Build b = DropModelTest.build();
        for (Strategy.PoolItem c : history()) {
            Evaluator.Result r = new Evaluator.Result();
            r.pick = Evaluator.Pick.TIE;
            Strategy.apply(r, b, c.slot, b.items.get(c.slot), c.item, 0, pool, pool, true, null);
            assertNull(r.plan);
            assertEquals(Evaluator.Pick.TIE, r.pick);
        }
    }

    /**
     * Issue #38 (2026-12-25): the simulation put the found helmet 7.6 points behind, the DPS x EHP score 2.1%, and the
     * score's look-ahead took it. A loss over SIM_MAX_LOSS in simulated fights is never taken now, on either side; the
     * same pools overturn the verdict when there are no simulated fights to ask.
     */
    @Test
    public void aLossTheFightsPutOverTheLimitIsNeverTaken() {
        Build b = DropModelTest.build();
        Item left = b.items.get(Slot.HELMET), right = left.copy();
        right.flatHealth *= 0.97;
        List<Strategy.PoolItem> none = ringPool(b, 0.5), strong = ringPool(b, 20);
        assertEquals(Evaluator.Pick.RIGHT, ahead(b, left, right, none, strong, Evaluator.Pick.LEFT, Double.NaN, Double.NaN).pick);
        Evaluator.Result r = ahead(b, left, right, none, strong, Evaluator.Pick.LEFT, 0.363, 0.287);
        assertEquals(Evaluator.Pick.LEFT, r.pick);
        assertNull(r.plan);
        // the other way round: a found item clearly better in fights is not left for a later gain
        assertEquals(Evaluator.Pick.LEFT, ahead(b, right, left, strong, none, Evaluator.Pick.RIGHT, Double.NaN, Double.NaN).pick);
        r = ahead(b, right, left, strong, none, Evaluator.Pick.RIGHT, 0.287, 0.363);
        assertEquals(Evaluator.Pick.RIGHT, r.pick);
        assertNull(r.plan);
    }

    /**
     * A look-ahead simulation that runs out of time leaves the verdict of the fights, with a loss inside the limit too:
     * the score's look-ahead, which would overturn it here, must not decide by how fast the phone is.
     */
    @Test
    public void outOfTimeTheVerdictOfTheFightsStands() {
        Build b = DropModelTest.build();
        Item left = b.items.get(Slot.HELMET), right = left.copy();
        right.flatHealth *= 0.97;
        List<Strategy.PoolItem> none = ringPool(b, 0.5), strong = ringPool(b, 20);
        Strategy.simBudgetMs = 0;
        try {
            Evaluator.Result r = ahead(b, left, right, none, strong, Evaluator.Pick.LEFT, 0.36, 0.33);
            assertEquals(Evaluator.Pick.LEFT, r.pick);
            assertNull(r.plan);
            r = ahead(b, right, left, strong, none, Evaluator.Pick.RIGHT, 0.33, 0.36);
            assertEquals(Evaluator.Pick.RIGHT, r.pick);
            assertNull(r.plan);
        } finally {
            Strategy.simBudgetMs = Strategy.SIM_BUDGET_MS;
        }
        // in time, the simulated look-ahead decides as before
        Evaluator.Result r = ahead(b, left, right, none, strong, Evaluator.Pick.LEFT, 0.36, 0.33);
        assertEquals(Evaluator.Pick.RIGHT, r.pick);
        assertNotNull(r.plan);
    }

    private static Evaluator.Result ahead(Build b, Item left, Item right, List<Strategy.PoolItem> poolL, List<Strategy.PoolItem> poolR,
                                          Evaluator.Pick greedy, double winL, double winR) {
        Evaluator.Result r = new Evaluator.Result();
        r.pick = greedy;
        r.winLeft = winL;
        r.winRight = winR;
        Strategy.apply(r, b, Slot.HELMET, left, right, 0, poolL, poolR, false, null);
        return r;
    }

    /** A pool of the equipped ring with its damage times k. */
    private static List<Strategy.PoolItem> ringPool(Build b, double k) {
        Item ring = b.items.get(Slot.RING).copy();
        ring.flatDamage *= k;
        return java.util.Collections.nCopies(Strategy.MIN_POOL, new Strategy.PoolItem(Slot.RING, ring));
    }
}
