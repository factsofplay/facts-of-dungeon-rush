package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/** Issue #41: what a Pick One of each rarity brings. */
public class LootGainTest {
    private static final List<Integer> SHOWN = Arrays.asList(7, 8, 9);

    static Item item(Slot slot, String rarity, int level, Object... stats) {
        Item it = new Item();
        it.name = slot == Slot.WEAPON ? "Void Javelin [Range]" : "x";
        it.rarity = rarity;
        it.level = level;
        if (slot == Slot.WEAPON) it.weaponType = "ranged";
        double v = ItemMath.exactAt(slot, it, level);
        if (slot == Slot.WEAPON || slot == Slot.GLOVES || slot == Slot.RING) it.flatDamage = v;
        else it.flatHealth = v;
        for (int i = 0; i < stats.length; i += 2) it.add((String) stats[i], ((Number) stats[i + 1]).doubleValue());
        return it;
    }

    /** Good Immortal gear, as a player has at forge 97. */
    static Build build() {
        Build b = Build.defaults();
        b.items.put(Slot.WEAPON, item(Slot.WEAPON, "Immortal", 80, Item.ATTACK_SPEED, 30, Item.CRIT_DAMAGE, 70, Item.LIFESTEAL, 12));
        b.items.put(Slot.HELMET, item(Slot.HELMET, "Immortal", 60, Item.ATTACK_SPEED, 27, Item.CRIT_DAMAGE, 80, Item.DAMAGE, 8));
        b.items.put(Slot.OFFHAND, item(Slot.OFFHAND, "Immortal", 75, Item.CRIT_CHANCE, 8, Item.ATTACK_SPEED, 24, Item.HEALTH, 8));
        b.items.put(Slot.GLOVES, item(Slot.GLOVES, "Immortal", 45, Item.CRIT_DAMAGE, 66, Item.DOUBLE_HIT, 28, Item.HEALTH, 10));
        b.items.put(Slot.NECKLACE, item(Slot.NECKLACE, "Immortal", 50, Item.CRIT_CHANCE, 7, Item.DOUBLE_HIT, 30, Item.LIFESTEAL, 14));
        b.items.put(Slot.RING, item(Slot.RING, "Immortal", 85, Item.CRIT_DAMAGE, 74, Item.DOUBLE_HIT, 27, Item.ATTACK_SPEED, 22));
        return b;
    }

    static DropModel.Settings settings() {
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 97;
        s.maxLevel = 108;
        s.exceptional = 0.0754;
        return s;
    }

    private static double[] gains(RefSet set, long seed) {
        return LootGain.perPickOne(build(), settings(), SHOWN, set, () -> false, seed);
    }

    @Test
    public void theSameInputsGiveTheSameNumbersAndOtherDrawsTheSameAdvice() {
        RefSet set = RefSet.apart(build());
        double[] first = gains(set, 0);
        assertArrayEquals(first, LootGain.perPickOne(build(), settings(), SHOWN, set, () -> false), 0);
        double[] shares = LootAdvice.shares(new double[]{-1, -1, -1, -1, -1, -1, -1, 67.5, 32, 0.5, -1}, 97, java.util.Map.of());
        for (long seed = 0; seed < 3; seed++) {
            double[] g = gains(set, seed);
            assertTrue(Arrays.toString(g), g[7] < g[8] && g[8] < g[9] && g[7] > 0);
            assertTrue("not worked out", Double.isNaN(g[6]));
            LootAdvice a = new LootAdvice(new LootAdvice.Basis("", 97, g, LootPace.builtIn(), ""), shares, Collections.emptySet());
            assertEquals("[8, 9]", a.recommended.toString());
        }
    }

    private static Item exact(String rarity, double damage, double health, int level, Object... stats) {
        Item it = Item.of("x", damage, health).rarity(rarity);
        it.level = level;
        for (int i = 0; i < stats.length; i += 2) it.add((String) stats[i], ((Number) stats[i + 1]).doubleValue());
        return it;
    }

    /** Issue #46: very strong gear, on which hardly any drop is an upgrade. */
    private static Build strong() {
        Build b = Build.defaults();
        Item weapon = exact("Immortal", 178150, 0, 103, Item.CRIT_DAMAGE, 75.65, Item.LIFESTEAL, 14.18, Item.ATTACK_SPEED, 35.90).weapon("ranged");
        weapon.name = "Void Javelin [Range]";
        b.items.put(Slot.WEAPON, weapon);
        b.items.put(Slot.HELMET, exact("Immortal", 0, 976500, 78, Item.CRIT_DAMAGE, 94.19, Item.DAMAGE, 7.52, Item.ATTACK_SPEED, 27.35,
                Item.MELEE_DEF, 22.93, Item.TRIPLE, 20.70));
        b.items.put(Slot.GLOVES, exact("Immortal", 73500, 0, 15, Item.CRIT_DAMAGE, 66.11, Item.HEALTH, 11.70, Item.CRIT_CHANCE, 5.01,
                Item.TRIPLE, 24.97, Item.MEGA_CRIT, 4.32));
        b.items.put(Slot.WINGS, exact("Immortal", 711510, 2370000, 100, Item.CRIT_DAMAGE, 72.07, Item.DAMAGE, 14.36, Item.CRIT_CHANCE, 8.98,
                Item.DOUBLE_HIT, 35.38, Item.ATTACK_SPEED, 18.03));
        b.items.put(Slot.OFFHAND, exact("Immortal", 0, 687000, 86, Item.HEALTH, 7.54, Item.CRIT_CHANCE, 11.19, Item.ATTACK_SPEED, 13.45,
                Item.TRIPLE, 24.69, Item.MELEE_DEF, 48.52));
        b.items.put(Slot.NECKLACE, exact("Immortal", 0, 377000, 59, Item.DAMAGE, 9.42, Item.BLOCK, 2.42, Item.ATTACK_SPEED, 28.14, Item.MEGA_CRIT, 7.00));
        b.items.put(Slot.RING, exact("Immortal", 153600, 0, 104, Item.LIFESTEAL, 13.67, Item.CRIT_DAMAGE, 73.77, Item.HEALTH, 8.63,
                Item.TRIPLE, 14.90, Item.RANGED_DEF, 96.36));
        b.items.put(Slot.CLOAK, exact("Epic", 0, 0, 35, Item.DAMAGE, 33.60, Item.HEALTH, 33.60, Item.CRIT_DAMAGE, 66.91, Item.BLOCK, 3.45));
        for (Slot s : Slot.values()) b.runes.put(s, 8);
        b.pets.put("Halo Hare", new double[]{574432, 1948068, 1, 3});
        b.moveMastery = 1.3;
        return b;
    }

    /** With 8,000 items rated, each of these draws advised to tick Ancient, two of them to untick Immortal. */
    @Test
    public void fewUpgradesLeftAndTheAdviceStillDoesNotHangOnTheDraw() {
        Build b = strong();
        RefSet set = RefSet.apart(b);
        DropModel.Settings s = settings();
        s.exceptional = 0.05;
        double[] shares = LootAdvice.shares(new double[]{-1, -1, -1, -1, -1, -1, -1, 67.5, 32, 0.5, -1}, 97, java.util.Map.of());
        for (long seed : new long[]{7, 24, 56}) {
            double[] g = LootGain.perPickOne(b, s, SHOWN, set, () -> false, seed);
            LootAdvice a = new LootAdvice(new LootAdvice.Basis("", 97, g, LootPace.builtIn(), ""), shares, new java.util.TreeSet<>(Arrays.asList(8, 9)));
            assertEquals("draw " + seed + " " + Arrays.toString(g), "[8, 9]", a.recommended.toString());
        }
    }

    /** Every item fought (few fights each, two halves) against the fitted chance: the same average gain. */
    @Test
    public void agreesWithFightingEveryItem() {
        Build b = build();
        // a weak slot, so many items are upgrades and a small sample tells
        b.items.put(Slot.RING, item(Slot.RING, "Ancient", 20, Item.REGEN, 2));
        RefSet set = RefSet.apart(b);
        double fitted = LootGain.perPickOne(b, settings(), Collections.singleton(8), set, () -> false)[8];
        DropModel.Settings s = settings();
        Random rng = new Random(12);
        PvpSim.Fighter me = PvpSim.of(b);
        double base = set.win(me, 1200, 5), sum = 0;
        int n = 1500;
        for (int i = 0; i < n; i++) {
            Strategy.PoolItem p = DropModel.sampleOf(b, s, rng, 8);
            if (!Strategy.usable(p, "ranged")) continue;
            sum += Math.max(0, set.win(PvpSim.of(Strategy.with(b, p)), 40, 1000 + i) - base);
        }
        assertEquals(sum / n, fitted, 0.25 * sum / n);
    }

    @Test
    public void stopsWhenAsked() {
        assertNull(LootGain.perPickOne(build(), settings(), SHOWN, RefSet.apart(build()), () -> true));
        int[] asked = {0};
        assertNull("in the middle of the fights", LootGain.perPickOne(build(), settings(), SHOWN, RefSet.apart(build()), () -> ++asked[0] > 150));
        assertTrue(Double.isNaN(LootGain.perPickOne(build(), settings(), Collections.emptyList(), null, () -> false)[8]));
    }

    @Test
    public void theSetInUseIsTakenAndAnotherIsNotKept() {
        Build b = build();
        b.items.put(Slot.RING, item(Slot.RING, "Immortal", 33, Item.BLOCK, 4));
        RefSet apart = RefSet.apart(b), used = RefSet.of(b);
        assertTrue(apart != used);
        assertEquals(used.describe(), apart.describe());
        assertEquals(used.win(PvpSim.of(b), 20, 1), apart.win(PvpSim.of(b), 20, 1), 0);
        assertTrue(RefSet.apart(b) == used);
    }

    @Test
    public void fitFindsTheWeights() {
        LootGain.Fit f = new LootGain.Fit();
        Random r = new Random(1);
        for (int i = 0; i < 200; i++) {
            double a = r.nextGaussian(), b = r.nextGaussian();
            f.add(new double[]{1, a, b}, 0.5 + 2 * a - 3 * b, 1);
        }
        assertArrayEquals(new double[]{0.5, 2, -3}, f.solve(1e-6), 1e-4);
        assertEquals(0.5, LootGain.normal(0), 1e-6);
        assertEquals(0.975, LootGain.normal(1.96), 1e-4);
        assertEquals(0.05, LootGain.gain(0.05), 1e-5);
        assertEquals(0, LootGain.gain(-0.05), 1e-5);
        // never under 0, which a kept advice reads as "not worked out" and works out again
        for (int i = 0; i <= 1000; i++) assertTrue(LootGain.gain(-i / 1000.0) >= 0);
    }
}
