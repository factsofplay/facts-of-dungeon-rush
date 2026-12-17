package com.factsofplay.dungeonrush.engine;

import java.util.EnumMap;
import java.util.Map;

/**
 * Current equipment + rune levels, and the Dungeon Rush formulas (2026-11-11), checked against 7 measured hits
 * (all within 0.1%):
 *
 *   hit      = (PETS + sum(flatDamage * (1 + rune^2 %))) * (1 + Damage% + Melee%)     [Ranged% if ranged weapon]
 *              flat damage slots: weapon, gloves, ring, wings. PETS = Damage of EVERY owned companion
 *              (equipped or not): sum(base + scaler * level). Ranged has no hidden bonus.
 *   attacks  = 1/s * (1 + AttackSpeed%)
 *   double   = x (1 + DoubleHit%)            (extra hit behaves like a normal hit)
 *   crit     = x (1 + CritChance% * (0.05 + CritDamage%))   (base crit multiplier is x1.05)
 *   DPS      = hit * attacks * double * crit
 *   HP       = (PET_HEALTH + sum(flatHealth * (1 + rune^2 %))) * (1 + Health%)
 *   cloak    = its main Damage% / Health% are multiplied by the cloak slot's rune too (tiny at +1)
 *   NOTE: the Wings screen and the profile popup show the wing's value WITHOUT its rune
 *         (other items' popups include it; Pick One cards never do).
 *   heal/s   = Lifesteal% * DPS + 0.5 * HealthRegen% * HP   (regen multiplier 0.5)
 *
 * Exceptional sub stats:
 *   hits per attack = 3 * Triple + (1 - Triple) * (1 + DoubleHit)      (Triple is rolled before Double)
 *   crit factor     = Mega * 2M + (1 - Mega) * (Crit * M + 1 - Crit),  M = 1.05 + CritDamage   (Mega rolled first)
 *   incoming damage / (1 + MeleeDefence%) from melee, / (1 + RangedDefence%) from ranged attackers
 *   CritDamageTaken: an attacker's crit bonus (M - 1) on me is x (1 - CritDamageTaken%)
 *   Thorns: every hit I take (not blocked) reflects damage * Thorns% to the attacker
 *   MoveSpeed: melee walks to range faster
 *   Knockback: pushes the target out of range; helps a ranged build against melee, costs a melee build
 *              against ranged (see PvpSim and the kbSlow factor below)
 * Against whom: the PvP score is a fight with an equal opponent, so the attacker's crit / damage for
 * CritDamageTaken and Thorns is my own, and half of the opponents are taken as melee, half as ranged.
 *
 * All verified against in-game hit numbers (56.92K, 64.60K, 93.94K crit) except regen.
 */
public class Build {
    /** Sum of all owned companions' Damage (measured 1.93K on 2026-11-11; the user adjusts it as pets level). */
    public static final double DEFAULT_BASE_DAMAGE = 1930;
    /** Sum of all owned companions' Health (from the maintainer's companion screens, about 6.3K). */
    public static final double DEFAULT_BASE_HEALTH = 6300;
    public static final double BASE_CRIT_MULT = 0.05;
    /** Health Regen heals MaxHP * Regen% * 0.5 per second. */
    public static final double REGEN_FACTOR = 0.5;

    public final Map<Slot, Item> items = new EnumMap<>(Slot.class);
    public final Map<Slot, Integer> runes = new EnumMap<>(Slot.class);
    public double baseDamage = DEFAULT_BASE_DAMAGE;
    /** The Movement Speed mastery's multiplier (1.00 + 0.05 per level), read from its popup. */
    public double moveMastery = 1.0;
    /**
     * Owned companions read from their popups: name -> {damage, health, equipped (1 / 0, -1 = not known), when the
     * popup was read (ms)}. Empty = use baseDamage. Older entries have only {damage, health}.
     */
    public final java.util.TreeMap<String, double[]> pets = new java.util.TreeMap<>();

    public double petDamage() {
        if (pets.isEmpty()) return baseDamage;
        double s = 0;
        for (double[] v : pets.values()) s += v[0];
        return s;
    }

    public double petHealth() {
        if (pets.isEmpty()) return DEFAULT_BASE_HEALTH;
        double s = 0;
        for (double[] v : pets.values()) s += v[1];
        return s;
    }

    /**
     * The pets I fight with (see Pets): the ones whose popup last showed "Unequip", the three read most recently.
     * My own pets fight at level 1 whatever their level (the opponent's
     * come from his PvP snapshot with their levels). Seen in a PvP video: my Storm Eye's
     * lightning hit for 141 = 135 + 6.75 x 1, while its popup showed level ~14.
     */
    public java.util.List<Pets.Equipped> equippedPets() {
        java.util.List<java.util.Map.Entry<String, double[]>> eq = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, double[]> e : pets.entrySet())
            if (e.getValue().length >= 4 && e.getValue()[2] == 1) eq.add(e);
        eq.sort((x, y) -> Double.compare(y.getValue()[3], x.getValue()[3]));
        java.util.List<Pets.Equipped> out = new java.util.ArrayList<>();
        double cd = sum(Item.COMP_DAMAGE), cc = sum(Item.COMP_COOLDOWN);
        for (java.util.Map.Entry<String, double[]> e : eq) {
            if (out.size() == 3) break;
            Pets.Def d = Pets.byName(e.getKey());
            if (d == null || d.ownAtkScale <= 0) continue;
            out.add(new Pets.Equipped(d, 1, cd, cc));
        }
        return out;
    }

    /** The maintainer's pets as read from the maintainer's screenshots on 2026-11-11. Opening a pet's popup updates its entry. */
    public static void seedPets(Build b) {
        Object[][] seed = {{"Ember Fist", 28, 84}, {"Magic Wool", 13, 135}, {"Spark Mouse", 39, 53},
                {"Flame Wing", 110, 147}, {"Life Horn", 38, 382}, {"Snow Fang", 75, 225},
                {"Blaze Tail", 787, 1050}, {"Frost Claw", 270, 2700}, {"Storm Eye", 510, 1530}};
        for (Object[] s : seed)
            b.pets.put((String) s[0], new double[]{((Integer) s[1]), ((Integer) s[2])});
    }
    /** Build focus: "auto" (follow the equipped weapon), "melee" or "ranged". */
    public String focus = "auto";

    public boolean explicitFocus() {
        return "melee".equals(focus) || "ranged".equals(focus);
    }

    public Build copy() {
        Build b = new Build();
        b.items.putAll(items);
        b.runes.putAll(runes);
        b.baseDamage = baseDamage;
        b.pets.putAll(pets);
        b.focus = focus;
        b.moveMastery = moveMastery;
        return b;
    }

    public int rune(Slot s) {
        Integer r = runes.get(s);
        return r == null ? 0 : r;
    }

    public static double runeMult(int level) {
        return 1 + level * level / 100.0;
    }

    /**
     * Which slot does this Pick One screen belong to? First by matching the equipped (left) item's
     * name against what we store, then by name keywords / item shape.
     */
    /**
     * Which slot does this Pick One screen belong to? Both cards are always the same slot, and the
     * equipped (left) card is the truth: names can mislead ("Royal Cape" is a helmet in this game).
     * 1) the left item is one we already store -> its slot
     * 2) the left item's name keywords / shape
     * 3) the right item's name keywords
     */
    public Slot findSlot(Item left, Item right) {
        String ln = key(left.name);
        if (!ln.isEmpty()) {
            for (Map.Entry<Slot, Item> e : items.entrySet())
                if (key(e.getValue().name).equals(ln)) return e.getKey();
        }
        Slot gl = Slot.guess(left);
        if (gl != null) return gl;
        return Slot.guess(right);
    }

    private static String key(String name) {
        return name == null ? "" : name.toLowerCase(java.util.Locale.US).replaceAll("[^a-z]", "");
    }

    public String weaponType() {
        if (explicitFocus()) return focus;
        Item w = items.get(Slot.WEAPON);
        return (w != null && "ranged".equals(w.weaponKind())) ? "ranged" : "melee";
    }

    public double sum(String key) {
        double s = 0;
        for (Item it : items.values()) s += it.get(key);
        return s;
    }

    /**
     * The cloak slot's rune also multiplies the cloak's two main stats (equal Damage% and Health%, e.g. +8.0% / +8.0%).
     * Sub stats on the same cloak are not multiplied. The main value is the smaller of the two, since a sub stat
     * of the same kind is merged into one of them. Returns the extra percentage points for both Damage% and Health%.
     */
    double capeRuneBonus() {
        Item c = items.get(Slot.CLOAK);
        int r = rune(Slot.CLOAK);
        if (c == null || r <= 0) return 0;
        double d = c.get(Item.DAMAGE), h = c.get(Item.HEALTH);
        if (d <= 0 || h <= 0) return 0;
        return Math.min(d, h) * (runeMult(r) - 1);
    }

    public static class Stats {
        public double flatDamage, flatHealth, pool, attackSpeed, doubleHit, critChance, critDamage,
                      lifesteal, regen, block, hit, critHit, dps, hp, heal;
        /** Exceptional stats as fractions. */
        public double triple, mega, thorns, critTaken, meleeDef, rangedDef, moveSpeed, knockback;
        /** Damage reflected by Thorns per second (equal opponent), and how much less damage I take (>= 1). */
        public double thornsDps, defenceMult = 1;
        /**
         * Staffs shoot slower projectiles (speed 7 instead of 8 for every other ranged weapon of
         * Mythic and up): each hit lands a little later. In PvpSim against a spread of opponents that cost about 4% (v119),
         * since v122 (projectiles hit at the target's collider, CONTACT, so the flights are shorter) about 2%: the PvP
         * score counts a staff's DPS x 0.98. (The faster
         * projectiles, 10-20, only come on Common-Legendary weapons, a rarity or more below: x3.16 damage per rarity
         * outweighs them, so they are left at 1.)
         */
        public double shotFactor = 1;
    }

    /** See Stats.shotFactor. */
    public static final double STAFF_FACTOR = 0.98;

    public Stats stats() {
        Stats s = new Stats();
        for (Map.Entry<Slot, Item> e : items.entrySet()) {
            double m = runeMult(rune(e.getKey()));
            s.flatDamage += e.getValue().flatDamage * m;
            s.flatHealth += e.getValue().flatHealth * m;
        }
        boolean ranged = "ranged".equals(weaponType());
        Item weapon = items.get(Slot.WEAPON);
        if (ranged && weapon != null && PvpSim.projectileSpeed(weapon.name) < 8) s.shotFactor = STAFF_FACTOR;
        double capeBonus = capeRuneBonus();
        s.pool = 1 + (sum(Item.DAMAGE) + capeBonus + (ranged ? sum(Item.RANGED) : sum(Item.MELEE))) / 100.0;
        s.attackSpeed = sum(Item.ATTACK_SPEED) / 100.0;
        s.doubleHit = Math.min(1, sum(Item.DOUBLE_HIT) / 100.0);
        s.critChance = Math.min(1, sum(Item.CRIT_CHANCE) / 100.0);
        s.critDamage = sum(Item.CRIT_DAMAGE) / 100.0;
        s.lifesteal = sum(Item.LIFESTEAL) / 100.0;
        s.regen = sum(Item.REGEN) / 100.0;
        s.block = Math.min(1, sum(Item.BLOCK) / 100.0);   // no cap: block succeeds when Random(0,100) <= Block%

        s.triple = Math.min(1, sum(Item.TRIPLE) / 100.0);
        s.mega = Math.min(1, sum(Item.MEGA_CRIT) / 100.0);
        s.thorns = sum(Item.THORNS) / 100.0;
        s.critTaken = Math.min(1, Math.abs(sum(Item.CRIT_TAKEN)) / 100.0);   // the reduction, positive (Item.add)
        s.meleeDef = sum(Item.MELEE_DEF) / 100.0;
        s.rangedDef = sum(Item.RANGED_DEF) / 100.0;
        s.moveSpeed = sum(Item.MOVE_SPEED) / 100.0;
        s.knockback = sum(Item.KNOCKBACK) / 100.0;

        s.hit = (petDamage() + s.flatDamage) * s.pool;
        double m = 1 + BASE_CRIT_MULT + s.critDamage;
        s.critHit = s.hit * m;
        double hits = 3 * s.triple + (1 - s.triple) * (1 + s.doubleHit);
        double crit = s.mega * 2 * m + (1 - s.mega) * (s.critChance * m + 1 - s.critChance);
        s.dps = s.hit * (1 + s.attackSpeed) * hits * crit;
        // Knockback (see PvpSim): a pushed fighter loses ~0.3 s per attack cycle once it is out of its range.
        // Ranged me vs a melee opponent: he is pushed out of his 1.5 range, I am not -> his attacks slow down.
        // Melee me vs a ranged opponent: I push him out of MY range -> my attacks slow down.
        // Same weapon kind: both walk the gap again -> about even, not counted. Half of the opponents are melee.
        double cycle = 1 / (1 + s.attackSpeed);
        double kbShare = Math.min(1, (1 + s.attackSpeed) * hits * s.knockback * cycle);
        double kbSlow = cycle / (cycle + PvpSim.KB_ENGAGED * kbShare);
        if (!ranged) s.dps *= 0.5 * kbSlow + 0.5;
        s.hp = (petHealth() + s.flatHealth) * (1 + (sum(Item.HEALTH) + capeBonus) / 100.0);
        s.heal = s.lifesteal * s.dps + REGEN_FACTOR * s.regen * s.hp;
        // equal opponent: my own crit profile hits me, half melee / half ranged
        double incomingCrit = 1 + s.critChance * (m - 1) * (1 - s.critTaken);
        double incomingCritRaw = 1 + s.critChance * (m - 1);
        double defence = 1 / (0.5 / (1 + s.meleeDef) + 0.5 / (1 + s.rangedDef));
        s.defenceMult = defence * incomingCritRaw / incomingCrit;
        if (ranged) s.defenceMult /= 0.5 * kbSlow + 0.5;
        s.thornsDps = s.thorns * s.dps * (1 - s.block) / s.defenceMult;
        return s;
    }

    /** Default = the maintainer's gear and rune layout on 2026-11-10 13:10 (Templar Ring taken). */
    public static Build defaults() {
        Build b = new Build();
        b.items.put(Slot.WEAPON, Item.of("Sacred Sword [Melee]", 9140, 0).rarity("Artifact").weapon("melee")
                .add(Item.ATTACK_SPEED, 30.04).add(Item.HEALTH, 5.03));
        b.items.put(Slot.HELMET, Item.of("Wizard Hat", 0, 29170).rarity("Mythic")
                .add(Item.DAMAGE, 9.26).add(Item.COMP_COOLDOWN, -4.24));
        b.items.put(Slot.GLOVES, Item.of("Crystal Gloves", 4800, 0).rarity("Mythic")
                .add(Item.MELEE, 33.74).add(Item.LIFESTEAL, 15.50));
        b.items.put(Slot.WINGS, Item.of("Onyx", 11477, 38257).rarity("Mythic")
                .add(Item.LIFESTEAL, 5.12).add(Item.DAMAGE, 9.84).add(Item.MELEE, 24.78));
        b.items.put(Slot.OFFHAND, Item.of("Mystic Shield", 0, 24000).rarity("Mythic")
                .add(Item.MELEE, 25.56).add(Item.ATTACK_SPEED, 20.72));
        b.items.put(Slot.NECKLACE, Item.of("Templar Necklace", 0, 4790).rarity("Legendary")
                .add(Item.COMP_COOLDOWN, -3.94).add(Item.DOUBLE_HIT, 29.97));
        b.items.put(Slot.RING, Item.of("Templar Ring", 1460, 0).rarity("Legendary")
                .add(Item.HEALTH, 6.02).add(Item.DOUBLE_HIT, 23.57));
        b.items.put(Slot.CLOAK, Item.of("Leather Cloak", 0, 0).rarity("Common")
                .add(Item.DAMAGE, 7.9 + 8.51).add(Item.HEALTH, 7.9));
        b.runes.put(Slot.WEAPON, 6);
        b.runes.put(Slot.HELMET, 1);
        b.runes.put(Slot.WINGS, 3);
        b.runes.put(Slot.OFFHAND, 3);
        b.runes.put(Slot.NECKLACE, 1);
        return b;
    }
}
