package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

/** The game's drop rules (DropModel), checked against the 234 items this account really found. */
public class DropModelTest {

    /** Equipment of 2026-11-12 with rarity and level (drop levels depend on them). */
    static Build build() {
        Build b = FormulaTest.current();
        Object[][] eq = {{Slot.WEAPON, "Mythic", 102}, {Slot.HELMET, "Mythic", 104}, {Slot.GLOVES, "Artifact", 1},
                {Slot.OFFHAND, "Legendary", 98}, {Slot.NECKLACE, "Legendary", 98}, {Slot.RING, "Legendary", 98}};
        for (Object[] e : eq) {
            Item it = b.items.get((Slot) e[0]);
            it.rarity = (String) e[1];
            it.level = (Integer) e[2];
        }
        return b;
    }

    static final Set<String> HIS_FILTER = new HashSet<>(Arrays.asList(Item.RANGED, Item.DOUBLE_HIT, Item.ATTACK_SPEED,
            Item.DAMAGE, Item.LIFESTEAL, Item.HEALTH, Item.BLOCK));

    static DropModel.Settings settings() {
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 48;
        s.maxLevel = 104;
        s.keep.addAll(HIS_FILTER);
        return s;
    }

    /** From the found items alone: forge level 48 and exactly the filter set in the game. */
    @Test
    public void settingsAreReadBackFromHistory() {
        DropModel.Settings s = DropModel.estimate(build(), StrategyTest.history());
        assertEquals(48, s.forgeLevel);
        assertEquals(HIS_FILTER, s.keep);
        assertEquals(104, s.maxLevel);
    }

    @Test
    public void forgeTableRows() {
        assertEquals(100, DropModel.RARITY_ODDS.length);
        for (double[] row : DropModel.RARITY_ODDS) {
            double sum = 0;
            for (double v : row) sum += v;
            assertEquals(100, sum, 0.05);
        }
        // level 48: Legendary 83.37, Mythic 16, Artifact 0.63
        assertEquals(83.37, DropModel.RARITY_ODDS[47][4], 1e-9);
    }

    /** Sub stat values: mean (1 + max) / 2, never outside [1, max]; weapons never roll Melee / Ranged. */
    @Test
    public void subStatRolls() {
        Random rng = new Random(1);
        double sum = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) {
            double v = DropModel.subValue(40, rng);
            assertTrue(v >= 1 && v <= 40);
            sum += v;
        }
        assertEquals(20.5, sum / n, 0.2);
        DropModel.Settings s = settings();
        s.keep.clear();
        for (Strategy.PoolItem p : DropModel.pool(build(), s, 5000, 3))
            if (p.slot == Slot.WEAPON) {
                assertFalse(p.item.pct.containsKey(Item.MELEE));
                assertFalse(p.item.pct.containsKey(Item.RANGED));
            }
    }

    /** Higher rarity than equipped drops at level 1, same rarity near the equipped level, lower at 90..max. */
    @Test
    public void dropLevels() {
        for (Strategy.PoolItem p : DropModel.pool(build(), settings(), 5000, 5)) {
            Item eq = build().items.get(p.slot);
            int t = ItemMath.tier(p.item.rarity), et = ItemMath.tier(eq.rarity);
            if (t > et) assertEquals(1, p.item.level);
            else if (t < et) assertTrue(p.item.level >= 90 && p.item.level <= 104);
            else assertTrue(Math.abs(p.item.level - Math.min(104, eq.level)) <= 4);
        }
    }

    /** Model frequencies of each sub stat vs the history (234 items, so a few % of noise). */
    @Test
    public void modelMatchesHistory() {
        List<Strategy.PoolItem> hist = StrategyTest.history();
        List<Strategy.PoolItem> model = DropModel.pool(build(), settings(), 50000, 11);
        for (String k : DropModel.SUB_KEYS) {
            double h = 0, m = 0;
            for (Strategy.PoolItem p : hist) if (p.item.pct.containsKey(k)) h++;
            for (Strategy.PoolItem p : model) if (p.item.pct.containsKey(k)) m++;
            h /= hist.size();
            m /= model.size();
            double se = Math.sqrt(m * (1 - m) / hist.size());
            assertTrue(k + " history " + h + " model " + m, Math.abs(h - m) < 3 * se);
        }
    }

    @Test
    public void filterEstimateIgnoresOneOddItem() {
        List<String[]> pairs = new ArrayList<>();
        for (Strategy.PoolItem p : StrategyTest.history())
            if (p.item.pct.size() == 2) {
                Iterator<String> k = p.item.pct.keySet().iterator();
                pairs.add(new String[]{k.next(), k.next()});
            }
        // the history has one Companion Dmg / Companion CD ring (filter changed for a moment)
        assertEquals(HIS_FILTER, DropModel.estimateFilter(pairs));
    }

    /** Legendary switched off in Auto Loot: no Legendary in the model, and the Mythic / Artifact mix kept. */
    @Test
    public void legendaryOffInAutoLoot() {
        DropModel.Settings real = settings();
        real.forgeLevel = 51;
        real.keepTiers = DropModel.range(5, 9);
        List<Strategy.PoolItem> found = DropModel.pool(build(), real, 300, 21);
        DropModel.Settings est = DropModel.estimate(build(), found);
        assertEquals(DropModel.range(5, 9), est.keepTiers);
        double art = 0, leg = 0;
        List<Strategy.PoolItem> model = DropModel.pool(build(), est, 20000, 22);
        for (Strategy.PoolItem p : model) {
            if (p.item.rarity.equals("artifact")) art++;
            if (p.item.rarity.equals("legendary")) leg++;
        }
        assertEquals(0, leg, 0);
        // forge 51: Artifact is 1.25 / (28 + 1.25 + 0.01) of what is kept = 4.3%
        assertEquals(0.043, art / model.size(), 0.02);
    }

    /**
     * Ancient switched off after 230 Pick Ones with it on (2026-11-30, the maintainer's question): the newest finds decide, so the
     * model stops counting on Ancients after 15 Immortal-only Pick Ones instead of after the 250 the history keeps.
     */
    @Test
    public void ancientSwitchedOffIsSeenFromTheNewestFinds() {
        DropModel.Settings on = settings();
        on.forgeLevel = 75;
        on.keepTiers = DropModel.range(7, 9);
        // with Ancient off only Immortals come (0.32% of the forges at level 75): the Immortals of a long run
        List<Strategy.PoolItem> found = new ArrayList<>();   // newest first
        for (Strategy.PoolItem p : DropModel.pool(build(), on, 3000, 31))
            if (found.size() < DropModel.RECENT && p.item.rarity.equals("immortal")) found.add(p);
        assertEquals(DropModel.RECENT, found.size());
        found.addAll(DropModel.pool(build(), on, 235, 32));
        assertEquals(DropModel.range(8, 9), DropModel.estimate(build(), found).keepTiers);
        // one Ancient among the newest: it is on again
        List<Strategy.PoolItem> back = new ArrayList<>(DropModel.pool(build(), on, 3, 33));
        back.addAll(found);
        assertEquals(DropModel.range(7, 9), DropModel.estimate(build(), back).keepTiers);
    }
}
