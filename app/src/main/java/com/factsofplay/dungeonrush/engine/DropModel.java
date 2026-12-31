package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * How the game makes the item of a Pick One (Forge):
 *
 *  - slot:    uniform among 6 -> Weapon, Helmet, Backpack, Gloves, Necklace, Ring (1/6 each)
 *  - rarity:  the forge level's row of the rarity table (100 levels x 10 rarities); above 100 the rows read from the
 *             game (KNOWN_ABOVE, and the Auto Loot popup on this device), else the nearest known row below
 *  - item:    uniform among that slot's items of that rarity (weapons: 3 melee + 3 ranged per rarity)
 *  - level:   relative to the EQUIPPED item of that slot:
 *               slot empty or higher rarity than equipped -> 1
 *               lower rarity -> uniform 90 .. max level
 *               same rarity -> equipped level + offset, offset weighted (
 *               -2:5 -1:10 0:15 +1:20 +2:25 +3:15 +4:10; Common/Uncommon/Rare have bigger steps), clamped to 1..max
 *             max level = 100 + mastery bonus
 *  - sub stats: count by rarity (Rare/Epic 1, Legendary..Ancient 2,
 *               Immortal/Divine 3), types weighted (all weights 100 = uniform) without repeats, weapons never
 *               get Melee / Ranged Damage; value = normal(mean (1+max)/2, sd 0.25*(max-1)) redrawn until inside
 *               [1, max], rounded to 0.01
 *  - auto forge filter: an item is sold unless its rarity is kept and, with the sub stat
 *               filter on, at least one of its sub stats is a kept one.
 * Exceptional items: one extra sub stat of their own (EXC_KEYS), at the share Auto Loot shows ("Exceptional Items
 * 0.76%"). Not modelled: their level headroom of 5 (its effect is not known).
 */
public final class DropModel {
    private DropModel() {}

    /** Forge level -> probability (%) of Common .. Divine. */
    static final String FORGE_TABLE =
            ""
            + "100,0,0,0,0,0,0,0,0,0|98,2,0,0,0,0,0,0,0,0|95.9,4,0.1,0,0,0,0,0,0,0|91.5,8,0.5,0,0,0,0,0,0,0|"
            + "87.36,12,0.63,0.01,0,0,0,0,0,0|83.21,16,0.78,0.01,0,0,0,0,0,0|78.98,20,1,0.02,0,0,0,0,0,0|"
            + "74.72,24,1.25,0.03,0,0,0,0,0,0|70.39,28,1.56,0.05,0,0,0,0,0,0|65.92,32,2,0.07,0.01,0,0,0,0,0|"
            + "57.39,40,2.5,0.1,0.01,0,0,0,0,0|48.73,48,3.12,0.13,0.02,0,0,0,0,0|39.81,56,4,0.16,0.03,0,0,0,0,0|"
            + "30.7,64,5,0.25,0.05,0,0,0,0,0|0,93.36,6.25,0.32,0.07,0,0,0,0,0|0,91.5,8,0.4,0.1,0,0,0,0,0|"
            + "0,89.37,10,0.5,0.13,0,0,0,0,0|0,87.21,12,0.63,0.16,0,0,0,0,0|0,84.97,14,0.78,0.25,0,0,0,0,0|"
            + "0,82.67,16,1,0.32,0.01,0,0,0,0|0,78.34,20,1.25,0.4,0.01,0,0,0,0|0,73.92,24,1.56,0.5,0.02,0,0,0,0|"
            + "0,69.34,28,2,0.63,0.03,0,0,0,0|0,64.67,32,2.5,0.78,0.05,0,0,0,0|0,55.81,40,3.12,1,0.07,0,0,0,0|"
            + "0,46.65,48,4,1.25,0.1,0,0,0,0|0,37.31,56,5,1.56,0.13,0,0,0,0|0,27.59,64,6.25,2,0.16,0,0,0,0|"
            + "0,0,89.25,8,2.5,0.25,0,0,0,0|0,0,86.56,10,3.12,0.32,0,0,0,0|0,0,83.6,12,4,0.4,0,0,0,0|"
            + "0,0,80.5,14,5,0.5,0,0,0,0|0,0,77.12,16,6.25,0.63,0,0,0,0|0,0,71.22,20,8,0.78,0,0,0,0|"
            + "0,0,64.99,24,10,1,0.01,0,0,0|0,0,58.74,28,12,1.25,0.01,0,0,0|0,0,52.42,32,14,1.56,0.02,0,0,0|"
            + "0,0,41.97,40,16,2,0.03,0,0,0|0,0,29.45,48,20,2.5,0.05,0,0,0|0,0,0,72.81,24,3.12,0.07,0,0,0|"
            + "0,0,0,67.9,28,4,0.1,0,0,0|0,0,0,62.87,32,5,0.13,0,0,0|0,0,0,53.59,40,6.25,0.16,0,0,0|"
            + "0,0,0,43.75,48,8,0.25,0,0,0|0,0,0,33.68,56,10,0.32,0,0,0|0,0,0,0,87.6,12,0.4,0,0,0|"
            + "0,0,0,0,85.5,14,0.5,0,0,0|0,0,0,0,83.37,16,0.63,0,0,0|0,0,0,0,79.22,20,0.78,0,0,0|"
            + "0,0,0,0,74.99,24,1,0.01,0,0|0,0,0,0,70.74,28,1.25,0.01,0,0|0,0,0,0,66.42,32,1.56,0.02,0,0|"
            + "0,0,0,0,57.97,40,2,0.03,0,0|0,0,0,0,49.45,48,2.5,0.05,0,0|0,0,0,0,40.81,56,3.12,0.07,0,0|"
            + "0,0,0,0,31.9,64,4,0.1,0,0|0,0,0,0,0,94.87,5,0.13,0,0|0,0,0,0,0,93.59,6.25,0.16,0,0|"
            + "0,0,0,0,0,91.75,8,0.25,0,0|0,0,0,0,0,89.68,10,0.32,0,0|0,0,0,0,0,87.6,12,0.4,0,0|"
            + "0,0,0,0,0,85.5,14,0.5,0,0|0,0,0,0,0,83.37,16,0.63,0,0|0,0,0,0,0,79.22,20,0.78,0,0|"
            + "0,0,0,0,0,74.99,24,1,0.01,0|0,0,0,0,0,70.74,28,1.25,0.01,0|0,0,0,0,0,66.42,32,1.56,0.02,0|"
            + "0,0,0,0,0,57.97,40,2,0.03,0|0,0,0,0,0,49.45,48,2.5,0.05,0|0,0,0,0,0,40.81,56,3.12,0.07,0|"
            + "0,0,0,0,0,31.9,64,4,0.1,0|0,0,0,0,0,0,94.87,5,0.13,0|0,0,0,0,0,0,93.59,6.25,0.16,0|"
            + "0,0,0,0,0,0,91.75,8,0.25,0|0,0,0,0,0,0,89.68,10,0.32,0|0,0,0,0,0,0,87.6,12,0.4,0|"
            + "0,0,0,0,0,0,85.5,14,0.5,0|0,0,0,0,0,0,83.37,16,0.63,0|0,0,0,0,0,0,79.22,20,0.78,0|"
            + "0,0,0,0,0,0,75,24,1,0|0,0,0,0,0,0,70.75,28,1.25,0|0,0,0,0,0,0,66.44,32,1.56,0|0,0,0,0,0,0,58,40,2,0|"
            + "0,0,0,0,0,0,49.5,48,2.5,0|0,0,0,0,0,0,40.87,56,3.12,0.01|0,0,0,0,0,0,31.99,64,4,0.01|"
            + "0,0,0,0,0,0,0,94.98,5,0.02|0,0,0,0,0,0,0,93.72,6.25,0.03|0,0,0,0,0,0,0,91.95,8,0.05|"
            + "0,0,0,0,0,0,0,89.93,10,0.07|0,0,0,0,0,0,0,87.9,12,0.1|0,0,0,0,0,0,0,85.87,14,0.13|"
            + "0,0,0,0,0,0,0,83.84,16,0.16|0,0,0,0,0,0,0,79.75,20,0.25|0,0,0,0,0,0,0,75.68,24,0.32|"
            + "0,0,0,0,0,0,0,71.6,28,0.4|0,0,0,0,0,0,0,67.5,32,0.5|0,0,0,0,0,0,0,59.37,40,0.63|"
            + "0,0,0,0,0,0,0,51.22,48,0.78|0,0,0,0,0,0,0,43,56,1";

    static final double[][] RARITY_ODDS = parse(FORGE_TABLE);

    /**
     * Rows above the table as the game showed them. 101: the Auto Loot popup, 2026-12-30 (issue #53): Ancient 42.91,
     * Immortal 56.00, Divine 1.09.
     */
    static final Map<Integer, double[]> KNOWN_ABOVE = java.util.Collections.singletonMap(101,
            new double[]{0, 0, 0, 0, 0, 0, 0, 42.91, 56, 1.09});

    /** The level whose row stands for this one: itself up to the table's end, above it the nearest one read below it. */
    static int rowLevel(int forgeLevel, Map<Integer, double[]> read) {
        int top = RARITY_ODDS.length;
        if (forgeLevel <= top) return Math.max(1, forgeLevel);
        int best = top;
        for (Map<Integer, double[]> rows : java.util.Arrays.asList(KNOWN_ABOVE, read))
            for (int lv : rows.keySet()) if (lv <= forgeLevel && lv > best) best = lv;
        return best;
    }

    /** The row of a level; what this device read stands before what is built in. */
    static double[] odds(int forgeLevel, Map<Integer, double[]> read) {
        int lv = rowLevel(forgeLevel, read);
        if (lv <= RARITY_ODDS.length) return RARITY_ODDS[lv - 1];
        double[] r = read.get(lv);
        return r != null ? r : KNOWN_ABOVE.get(lv);
    }

    static double[] odds(int forgeLevel) {
        return odds(forgeLevel, java.util.Collections.<Integer, double[]>emptyMap());
    }

    /** Points the settings at the rows read on this device (readRows); only levels above the table use them. */
    public static void useRead(Settings s, Map<Integer, double[]> read) {
        s.odds = null;
        s.oddsLevel = 0;
        if (s.forgeLevel <= RARITY_ODDS.length) return;
        s.oddsLevel = rowLevel(s.forgeLevel, read);
        s.odds = odds(s.forgeLevel, read);
    }

    static double[] row(Settings s) {
        return s.odds != null ? s.odds : odds(s.forgeLevel);
    }

    /**
     * The saved rows with what the Auto Loot popup showed at this forge level added; null when there is nothing to
     * add: a level of the table, or shares that are not a whole row (a tile not read).
     */
    public static String learnRow(String saved, int forgeLevel, double[] shown) {
        if (forgeLevel <= RARITY_ODDS.length) return null;
        double[] row = new double[ItemMath.TIERS.length];
        double sum = 0;
        for (int t = 0; t < row.length; t++) {
            row[t] = t < shown.length && shown[t] > 0 ? shown[t] : 0;
            sum += row[t];
        }
        if (Math.abs(sum - 100) > 0.02) return null;
        Map<Integer, double[]> rows = readRows(saved);
        if (java.util.Arrays.equals(rows.get(forgeLevel), row)) return null;
        rows.put(forgeLevel, row);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, double[]> e : rows.entrySet()) {
            sb.append(sb.length() > 0 ? "|" : "").append(e.getKey()).append(':');
            for (int t = 0; t < e.getValue().length; t++) sb.append(t > 0 ? "," : "").append(e.getValue()[t]);
        }
        return sb.toString();
    }

    /** level -> row, from what learnRow saved. */
    public static Map<Integer, double[]> readRows(String saved) {
        Map<Integer, double[]> out = new java.util.TreeMap<>();
        if (saved == null || saved.isEmpty()) return out;
        for (String l : saved.split("\\|")) {
            String[] p = l.split(":");
            out.put(Integer.parseInt(p[0]), parse(p[1])[0]);
        }
        return out;
    }

    static double[][] parse(String t) {
        String[] rows = t.split("\\|");
        double[][] out = new double[rows.length][];
        for (int i = 0; i < rows.length; i++) {
            String[] v = rows[i].split(",");
            out[i] = new double[v.length];
            for (int j = 0; j < v.length; j++) out[i][j] = Double.parseDouble(v[j]);
        }
        return out;
    }

    /** Sub stat order, with its max value; Companion CD is shown negative. */
    static final String[] SUB_KEYS = {Item.ATTACK_SPEED, Item.BLOCK, Item.CRIT_CHANCE, Item.CRIT_DAMAGE, Item.DAMAGE,
            Item.DOUBLE_HIT, Item.HEALTH, Item.REGEN, Item.LIFESTEAL, Item.MELEE, Item.RANGED, Item.COMP_COOLDOWN, Item.COMP_DAMAGE};
    static final double[] SUB_MAX = {40, 5, 12, 100, 15, 40, 15, 6, 20, 50, 15, 7, 30};
    static final double SPREAD = 0.25;

    static final Slot[] FORGE_SLOTS = {Slot.WEAPON, Slot.HELMET, Slot.OFFHAND, Slot.GLOVES, Slot.NECKLACE, Slot.RING};

    static final int MIN_LEVEL = 1, BASE_MAX_LEVEL = 100, LOWER_RARITY_MIN_LEVEL = 90;
    static final int[][] DEFAULT_OFFSETS = {{-2, 5}, {-1, 10}, {0, 15}, {1, 20}, {2, 25}, {3, 15}, {4, 10}};
    static final int[][][] RARITY_OFFSETS = {
            {{3, 10}, {6, 30}, {9, 40}, {12, 15}, {15, 5}},   // Common
            {{2, 10}, {4, 30}, {6, 40}, {8, 15}, {10, 5}},    // Uncommon
            {{1, 10}, {2, 30}, {3, 40}, {4, 15}, {5, 5}},     // Rare
    };

    static int subCount(int tier) {
        if (tier <= 1) return 0;
        if (tier <= 3) return 1;
        if (tier <= 7) return 2;
        return 3;
    }

    /**
     * The lowest rarity seen at least twice among the newest finds (the lowest at all when none is): one stray find
     * does not move it (2026-11-30: one Artifact Pick One with Artifact unticked made the model take every drop for
     * a Pick One, 96.78% instead of 0.32%).
     */
    static int floor(List<Integer> recent) {
        java.util.TreeMap<Integer, Integer> n = new java.util.TreeMap<>();
        for (int t : recent) n.merge(t, 1, Integer::sum);
        for (java.util.Map.Entry<Integer, Integer> e : n.entrySet()) if (e.getValue() >= 2) return e.getKey();
        return n.firstKey();
    }

    /** How many of the newest finds tell which rarities Auto Loot lets through now. */
    static final int RECENT = 15;

    public static final class Settings {
        /** 1 and up; the table ends at 100 (rowLevel). */
        public int forgeLevel = 48;
        /** Above the table: the row that stands for forgeLevel and its level (useRead); else null and 0. */
        public double[] odds;
        public int oddsLevel;
        public int maxLevel = BASE_MAX_LEVEL;
        /** Kept sub stats (Item keys); empty = filter off. */
        public Set<String> keep = new java.util.HashSet<>();
        /** Kept rarities (tiers); null = all. Auto Loot sells the others before Pick One. */
        public Set<Integer> keepTiers = null;
        /** forgeLevel was read from the game's screen, not estimated. */
        public boolean forgeKnown;
        /** maxLevel was read from the Max Item Level mastery, not taken from the highest level seen. */
        public boolean maxKnown;
        /** The share of all drops that reach Pick One (keptShare), -1 until worked out. */
        public double keptShare = -1;
        /** keepTiers / the Filter switch were read from the Auto Loot popup. */
        public boolean keepKnown, filterKnownOff;
        /** The share of drops that are Exceptional (Auto Loot's "Exceptional Items": 0.0076 for 0.76%); 0 none. */
        public double exceptional = 0;
    }

    /** One Pick One "found" item, or null when the auto forge filter sells it. */
    public static Strategy.PoolItem sample(Build build, Settings s, Random rng) {
        return sample(build, s, rng, false);
    }

    /**
     * keptOnly: the rarity is drawn among the kept ones only (the same odds, renormalised). Pick Ones as they come
     * with Auto Loot set to Immortal only: 0.32% of the drops at forge 75, which drawing every drop and dropping the
     * rest could not fill a pool with (2026-11-30: 240 of 1500 after the 75,000 draws allowed, and the look-ahead,
     * which needs 500, never ran).
     */
    static Strategy.PoolItem sample(Build build, Settings s, Random rng, boolean keptOnly) {
        Slot slot = FORGE_SLOTS[rng.nextInt(6)];
        int tier = keptOnly && s.keepTiers != null ? rollRarity(row(s), rng, s.keepTiers) : rollRarity(row(s), rng);
        return tier < 0 ? null : roll(build, s, rng, slot, tier);
    }

    /** One item of the given rarity, whatever the forge level and the filter (LootGain). */
    static Strategy.PoolItem sampleOf(Build build, Settings s, Random rng, int tier) {
        return roll(build, s, rng, FORGE_SLOTS[rng.nextInt(6)], tier);
    }

    /** The item's level, main stat and sub stats; null when the filter sells it. */
    private static Strategy.PoolItem roll(Build build, Settings s, Random rng, Slot slot, int tier) {
        Item eq = build.items.get(slot);
        int eqTier = eq == null ? -1 : ItemMath.tier(eq.rarity);
        int eqLevel = eq == null ? 0 : eq.level;
        int level;
        if (eq == null || eqTier < 0 || eqLevel <= 0 || tier > eqTier) level = MIN_LEVEL;
        else if (tier < eqTier) level = LOWER_RARITY_MIN_LEVEL + rng.nextInt(Math.max(1, s.maxLevel - LOWER_RARITY_MIN_LEVEL + 1));
        else level = Math.max(MIN_LEVEL, Math.min(s.maxLevel, eqLevel + offset(tier, rng)));

        Item it = new Item();
        it.name = "?";
        it.rarity = ItemMath.TIERS[tier];
        it.level = level;
        if (slot == Slot.WEAPON) it.weaponType = rng.nextBoolean() ? "ranged" : "melee";
        double flat = ItemMath.exactAt(slot, it, level);
        if (slot == Slot.WEAPON || slot == Slot.GLOVES || slot == Slot.RING) it.flatDamage = flat;
        else it.flatHealth = flat;

        List<Integer> types = new ArrayList<>();
        for (int i = 0; i < SUB_KEYS.length; i++)
            if (slot != Slot.WEAPON || (i != 9 && i != 10)) types.add(i);
        if (s.keepTiers != null && !s.keepTiers.contains(tier)) return null;
        boolean kept = s.keep.isEmpty();
        for (int n = subCount(tier); n > 0 && !types.isEmpty(); n--) {
            int t = types.remove(rng.nextInt(types.size()));
            double v = subValue(SUB_MAX[t], rng);
            it.add(SUB_KEYS[t], t == 11 ? -v : v);
            if (s.keep.contains(SUB_KEYS[t])) kept = true;
        }
        // Exceptional: one more sub stat from its own list (two at EXC_DOUBLE); no rng drawn when there are none, so
        // the pools without them stay as they were
        if (s.exceptional > 0 && rng.nextDouble() < s.exceptional) {
            List<Integer> ex = new ArrayList<>();
            for (int i = 0; i < EXC_KEYS.length; i++) ex.add(i);
            for (int n = rng.nextDouble() < EXC_DOUBLE ? 2 : 1; n > 0; n--) {
                int t = ex.remove(rng.nextInt(ex.size()));
                it.add(EXC_KEYS[t], subValue(EXC_MAX[t], rng));
            }
        }
        return kept ? new Strategy.PoolItem(slot, it) : null;
    }

    /**
     * Exceptional sub stats: eight types, each weight
     * 100, max Triple 30, Melee Defence 100, Ranged Defence 100, Mega Crit 10, Thorns 15, Crit Damage Taken 66,
     * Movement Speed 20, Knockback 15. The value rolls like the other sub stats (subValue).
     */
    static final String[] EXC_KEYS = {Item.TRIPLE, Item.MELEE_DEF, Item.RANGED_DEF, Item.MEGA_CRIT, Item.THORNS, Item.CRIT_TAKEN, Item.MOVE_SPEED, Item.KNOCKBACK};
    static final double[] EXC_MAX = {30, 100, 100, 10, 15, 66, 20, 15};
    /** Chance of a second exceptional line: 10, taken as percent (where it is rolled is not known). */
    static final double EXC_DOUBLE = 0.10;

    /** A rarity among the allowed ones, with their odds; -1 when none of them drops at this forge level. */
    static int rollRarity(double[] odds, Random rng, Set<Integer> allowed) {
        double total = 0;
        for (int i = 0; i < odds.length; i++) if (allowed.contains(i)) total += odds[i];
        if (total <= 0) return -1;
        double r = rng.nextDouble() * total, acc = 0;
        int last = -1;
        for (int i = 0; i < odds.length; i++) {
            if (!allowed.contains(i) || odds[i] <= 0) continue;
            acc += odds[i];
            last = i;
            if (r < acc) return i;
        }
        return last;
    }

    /**
     * The share of all drops that reach Pick One: the kept rarities' odds times the share of those the sub stat
     * filter lets through (sampled).
     */
    public static double keptShare(Build build, Settings s) {
        double[] odds = row(s);
        double rar = 0;
        for (int i = 0; i < odds.length; i++) if (s.keepTiers == null || s.keepTiers.contains(i)) rar += odds[i];
        rar /= 100;
        if (s.keep.isEmpty() || rar <= 0) return rar;
        Random rng = new Random(7);
        int pass = 0, n = 4000;
        for (int i = 0; i < n; i++) if (sample(build, s, rng, true) != null) pass++;
        return rar * pass / n;
    }

    static int rollRarity(double[] odds, Random rng) {
        double r = rng.nextDouble() * 100, acc = 0;
        for (int i = 0; i < odds.length; i++) {
            acc += odds[i];
            if (r < acc) return i;
        }
        for (int i = odds.length - 1; i >= 0; i--) if (odds[i] > 0) return i;
        return 0;
    }

    static int offset(int tier, Random rng) {
        int[][] t = tier < RARITY_OFFSETS.length ? RARITY_OFFSETS[tier] : DEFAULT_OFFSETS;
        int total = 0;
        for (int[] o : t) total += o[1];
        int r = rng.nextInt(total);
        for (int[] o : t) {
            r -= o[1];
            if (r < 0) return o[0];
        }
        return 0;
    }

    static double subValue(double max, Random rng) {
        double min = 1, mean = (min + max) / 2, sd = (max - min) * SPREAD, v;
        do v = mean + sd * rng.nextGaussian(); while (v < min || v > max);
        return Math.round(v * 100) / 100.0;
    }

    /** A pool of n kept (not auto-sold) items. */
    public static List<Strategy.PoolItem> pool(Build build, Settings s, int n, long seed) {
        Random rng = new Random(seed);
        List<Strategy.PoolItem> out = new ArrayList<>(n);
        int guard = 0;
        while (out.size() < n && guard++ < n * 50) {
            Strategy.PoolItem p = sample(build, s, rng, true);
            if (p != null) out.add(p);
        }
        return out;
    }

    // ---- reading the settings back from what was actually found ----

    /**
     * Forge level, auto forge filter and max level of this account, read from the items it found (the Pick One
     * "found" cards): the most likely forge level for their rarities, the most likely filter for their sub stat
     * pairs, and the highest level seen. Defaults when there are too few.
     */
    public static Settings estimate(Build build, List<Strategy.PoolItem> found) {
        return estimate(build, found, 0, 0);
    }

    /** knownForgeLevel: read from the game's screen (0 = not known): then only the filter and levels are estimated. */
    public static Settings estimate(Build build, List<Strategy.PoolItem> found, int knownForgeLevel, int knownMaxLevel) {
        return estimate(build, found, knownForgeLevel, knownMaxLevel, null, null);
    }

    /**
     * Same, with what the Auto Loot popup showed when it was read (AutoLootParser): the kept rarities, and its sub
     * stat Filter switch (FALSE = off: no sub stat filter whatever the history suggests). null = not read.
     */
    public static Settings estimate(Build build, List<Strategy.PoolItem> found, int knownForgeLevel, int knownMaxLevel,
                                    Set<Integer> knownKeepTiers, Boolean filterOn) {
        Settings s = new Settings();
        List<Integer> tiers = new ArrayList<>();
        List<String[]> pairs = new ArrayList<>();
        int maxLevel = BASE_MAX_LEVEL;
        for (Strategy.PoolItem p : found) {
            int t = tierOf(p.slot, p.item);
            if (t >= 0) tiers.add(t);
            if (p.item.pct.size() == 2) {
                java.util.Iterator<String> k = p.item.pct.keySet().iterator();
                pairs.add(new String[]{k.next(), k.next()});
            }
            if (p.item.level > 0 && p.item.level <= ItemMath.MAX_LEVEL) maxLevel = Math.max(maxLevel, p.item.level);
        }
        for (Item it : build.items.values())
            if (it.level > 0 && it.level <= ItemMath.MAX_LEVEL) maxLevel = Math.max(maxLevel, it.level);
        s.maxLevel = maxLevel;
        if (tiers.size() >= 30) {
            // Rarities below the lowest one seen may be switched off in Auto Loot (sold before Pick One):
            // read the forge level from the share of the rarities that do come. (With Legendary off, forge
            // level ~51 and ~57 look almost alike, but they give the same mix of what reaches Pick One.)
            // the floor from the newest RECENT finds only (found is newest first): when the user switches a rarity off
            // (2026-11-30: Ancient, after the maintainer's slots went Immortal) the older finds keep it in the history for
            // hundreds of Pick Ones. With Ancient on, 15 finds in a row without one: about 0.05^15, i.e. never.
            int lo = floor(tiers.subList(0, Math.min(RECENT, tiers.size())));
            s.keepTiers = range(lo, 9);
            List<Integer> kept = new ArrayList<>();
            for (int t : tiers) if (t >= lo) kept.add(t);
            s.forgeLevel = estimateForgeLevel(kept, s.keepTiers);
        }
        if (knownForgeLevel > 0) { s.forgeLevel = knownForgeLevel; s.forgeKnown = true; }
        if (knownMaxLevel > 0) { s.maxLevel = knownMaxLevel; s.maxKnown = true; }
        if (knownKeepTiers != null && !knownKeepTiers.isEmpty()) { s.keepTiers = new java.util.TreeSet<>(knownKeepTiers); s.keepKnown = true; }
        if (pairs.size() >= 30 && !Boolean.FALSE.equals(filterOn)) s.keep = estimateFilter(pairs);
        s.filterKnownOff = Boolean.FALSE.equals(filterOn);
        return s;
    }

    /** Rarity of an item: as read, else the one whose formula gives a plausible level for the shown value. */
    static int tierOf(Slot slot, Item it) {
        int t = ItemMath.tier(it.rarity);
        if (t >= 0) return t;
        double shown = (slot == Slot.WEAPON || slot == Slot.GLOVES || slot == Slot.RING) ? it.flatDamage : it.flatHealth;
        double base = ItemMath.base(slot, it);
        if (shown <= 0 || Double.isNaN(base)) return -1;
        // the level must be a real item level (max 100 + mastery) and give the shown value exactly
        for (int tier = 0; tier < ItemMath.TIERS.length; tier++) {
            int lv = (int) Math.round((shown / (base * Math.pow(Math.sqrt(10), tier)) - 1) / 0.015);
            if (lv < 1 || lv > BASE_MAX_LEVEL + 10) continue;
            double ex = ItemMath.exactAt(slot, withRarity(it, tier), lv);
            if (Math.abs(ex - shown) <= Math.max(0.006 * ex, 6)) return tier;
        }
        return -1;
    }

    private static Item withRarity(Item it, int tier) {
        Item c = Item.of(it.name, it.flatDamage, it.flatHealth);
        c.weaponType = it.weaponType;
        c.rarity = ItemMath.TIERS[tier];
        return c;
    }

    /** The newest pools by their key (a Pick One wants two: the equipped item kept, and the new one on). */
    private static final java.util.Map<String, List<Strategy.PoolItem>> POOLS = new java.util.LinkedHashMap<String, List<Strategy.PoolItem>>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, List<Strategy.PoolItem>> e) { return size() > 6; }
    };

    /** Model pool for this build and settings, cached (the levels of drops depend on what is equipped). */
    public static synchronized List<Strategy.PoolItem> cachedPool(Build build, Settings s, int n) {
        StringBuilder k = new StringBuilder().append(s.forgeLevel).append('|').append(s.maxLevel).append('|')
                .append(new java.util.TreeSet<>(s.keep)).append('|').append(s.keepTiers).append('|').append(build.weaponType());
        for (Slot sl : FORGE_SLOTS) {
            Item it = build.items.get(sl);
            k.append('|').append(it == null ? "-" : ItemMath.tier(it.rarity) + ":" + it.level);
        }
        k.append('|').append(n).append('|').append(s.exceptional);
        // only above the table: the key seeds the pool, and the ones below stay as they were
        if (s.forgeLevel > RARITY_ODDS.length) k.append('|').append(java.util.Arrays.toString(row(s)));
        String key = k.toString();
        List<Strategy.PoolItem> p = POOLS.get(key);
        if (p == null) {
            p = pool(build, s, n, key.hashCode());
            POOLS.put(key, p);
        }
        return p;
    }

    static String tierNames(Set<Integer> tiers) {
        StringBuilder b = new StringBuilder();
        for (int t : tiers) {
            if (t >= ItemMath.TIERS.length) continue;
            String n = ItemMath.TIERS[t];
            b.append(b.length() > 0 ? ", " : "").append(Character.toUpperCase(n.charAt(0))).append(n.substring(1));
        }
        return b.toString();
    }

    public static String describe(Settings s) {
        StringBuilder sb = new StringBuilder("forge level ").append(s.forgeLevel).append(s.forgeKnown ? " (read from the game)" : " (estimate)");
        int used = s.forgeLevel > RARITY_ODDS.length ? s.oddsLevel > 0 ? s.oddsLevel : rowLevel(s.forgeLevel, java.util.Collections.<Integer, double[]>emptyMap()) : s.forgeLevel;
        if (used != s.forgeLevel) sb.append(" · odds of level ").append(used).append(" used (not read for ").append(s.forgeLevel).append(')');
        sb.append(" · max level ").append(s.maxLevel).append(s.maxKnown ? " (read from mastery)" : " (from what was seen)")
                .append(" · ");
        if (s.keepTiers != null && !s.keepTiers.isEmpty()) {
            int lo = java.util.Collections.min(s.keepTiers);
            if (s.keepKnown) sb.append("kept ").append(tierNames(s.keepTiers)).append(" (read from Auto Loot) · ");
            else if (lo < ItemMath.TIERS.length) sb.append(tierNames(java.util.Collections.singleton(lo))).append(" and up drop · ");
        }
        if (s.keptShare >= 0) sb.append(String.format(java.util.Locale.US, "%.2f%% of drops reach Pick One, look-ahead %d drops = %d Pick Ones · ",
                s.keptShare * 100, Strategy.HORIZON_DROPS, Math.max(1, Math.min(Strategy.MAX_PICK_ONES, Math.round(Strategy.HORIZON_DROPS * s.keptShare)))));
        sb.append("filter: ");
        if (s.filterKnownOff) return sb.append("off (read from Auto Loot)").toString();
        if (s.keep.isEmpty()) return sb.append("off").toString();
        int i = 0;
        for (String k : SUB_KEYS) if (s.keep.contains(k)) sb.append(i++ > 0 ? ", " : "").append(Labels.tr(k));
        return sb.toString();
    }

    /** Most likely forge level for the rarities of recently found items (Common = 0 ...). */
    public static int estimateForgeLevel(Collection<Integer> tiers) {
        return estimateForgeLevel(tiers, null);
    }

    /** Same, when only the rarities in keepTiers reach Pick One (the others are auto-sold). */
    public static int estimateForgeLevel(Collection<Integer> tiers, Set<Integer> keepTiers) {
        int best = 1;
        double bestLl = Double.NEGATIVE_INFINITY;
        for (int lv = 1; lv <= RARITY_ODDS.length; lv++) {
            double[] odds = RARITY_ODDS[lv - 1];
            double kept = 0;
            for (int t = 0; t < odds.length; t++) if (keepTiers == null || keepTiers.contains(t)) kept += odds[t];
            if (kept <= 0) continue;
            double ll = 0;
            for (int t : tiers) {
                double o = odds[Math.min(t, 9)];
                ll += Math.log(o > 0 ? o / kept : 1e-6);   // a rarity this level never rolls: (almost) impossible
            }
            if (ll > bestLl) { bestLl = ll; best = lv; }
        }
        return best;
    }

    /**
     * Most likely auto forge sub stat filter for the sub stat pairs of recently found items: the kept set F
     * maximises  prod P(pair | F),  P(pair | F) = (pair hits F) / (pairs hitting F), with a little slack
     * for items found while the filter was different. Empty set = filter off.
     */
    public static Set<String> estimateFilter(List<String[]> pairs) {
        int n = SUB_KEYS.length;
        double bestLl = Double.NEGATIVE_INFINITY;
        int bestMask = 0;
        double slack = 0.01;
        double allPairs = n * (n - 1) / 2.0;
        // equal pairs are looked at once: a Pick One's verdict can wait for this (90 ms and more for 250 finds before, on a desktop)
        Map<Integer, Integer> kinds = new java.util.HashMap<>();
        for (String[] p : pairs) kinds.merge(bit(p[0]) | bit(p[1]), 1, Integer::sum);
        int[] kind = new int[kinds.size()], count = new int[kinds.size()];
        int at = 0;
        for (Map.Entry<Integer, Integer> e : kinds.entrySet()) {
            kind[at] = e.getKey();
            count[at++] = e.getValue();
        }
        for (int mask = 0; mask < (1 << n); mask++) {
            int k = Integer.bitCount(mask);
            double hit = allPairs - (n - k) * (n - k - 1) / 2.0;
            if (hit <= 0) continue;
            int inside = 0;
            for (int i = 0; i < kind.length; i++) if ((mask & kind[i]) != 0) inside += count[i];
            double ll = inside * Math.log((1 - slack) / hit + slack / allPairs) + (pairs.size() - inside) * Math.log(slack / allPairs);
            if (ll > bestLl) { bestLl = ll; bestMask = mask; }
        }
        Set<String> out = new java.util.HashSet<>();
        if (bestMask == (1 << n) - 1) return out;
        for (int i = 0; i < n; i++) if ((bestMask & (1 << i)) != 0) out.add(SUB_KEYS[i]);
        return out;
    }

    static Set<Integer> range(int from, int to) {
        Set<Integer> r = new java.util.TreeSet<>();
        for (int i = from; i <= to; i++) r.add(i);
        return r;
    }

    /** The sub stat's bit in a filter's mask, 0 for one the filter does not list. */
    static int bit(String key) {
        for (int i = 0; i < SUB_KEYS.length; i++) if (SUB_KEYS[i].equals(key)) return 1 << i;
        return 0;
    }
}
