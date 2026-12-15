package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Companions (pets) of the game, with their stats per level and how their abilities behave in a fight:
 *
 *  - Own effect (the passive, from EVERY owned pet, equipped or not): Damage own attack base + scaler x level
 *    and Health own health base + scaler x level are added to the flat damage / health.
 *    The scaler is always 1/20 of the base.
 *  - Ability (only the 3 equipped pets): (damage base + damage scaler x level) x (1 + Companion Damage% / 100). In a
 *    PvP fight on my phone my own pets get level 1, the opponent's pets the levels of his PvP snapshot. My Storm Eye's
 *    lightning hit for 141 in a PvP video = 135 + 6.75 x 1.
 *    Companion Damage% is the owner's sum of it, without a cap.
 *    Pet damage goes straight to the target's health: no block, no defence, no crit.
 *  - Timing: a pet starts in its cooldown phase with its initial delay + 2 s; an ability runs for its effect
 *    duration, then the cooldown Cooldown x (1 - Companion Cooldown% / 100) starts.
 *    In PvP the pets appear with the fighters; the fighters start ~0.6 s later (two PvP videos, 2026-11-14: arena at
 *    1.0 s / 0.75 s, walking at 1.6 s / 1.375 s, the first Spark Mouse lightning at 3.0 s / 2.7 s), so the first
 *    ability comes PET_START + initial delay after the fight starts.
 *  - How each kind delivers:
 *      Lightning: one hit when the bolt arrives, then one every tick interval while the lightning lasts: Storm Eye
 *        1 + 9 = 10 hits of the full value. (Its popup's "5x" is per second: the description divides by the tick
 *        interval.)
 *      ChainHealer: heals the owner every heal tick interval for the heal duration:
 *        Life Horn 30 x (90 + 4.5 x level) over 3 s.
 *      Guardian: ONE heal of heal base + heal scaler x level when it starts, and
 *        a Block bonus for a while (Vital Root: +5% for 5 s).
 *      Blaster: a number of waves spread evenly over the fire duration, the first at
 *        once (Echo Wing 4 x 0.4375 s).
 *      Meteor: a number of bombs at a fixed delay apart, each falling for drop height / bomb speed
 *        (8 / 8 = 1 s) and hitting in a radius (Star Feather: 6 hits from 1.0 s, 0.7 s apart).
 *      HealNova: ONE heal of heal base + heal scaler x level, then a ring growing
 *        over its duration that hits each enemy once for a fixed damage (Radiant Talon).
 *      MirrorClone: a copy of the owner (same runes, items and so the same hit, speed, crit, ...)
 *        with clone health base + scaler x level % of his health, fighting for its lifetime after a short walk
 *        (Halo Hare: 30% + 0.5% x level, 6 s). It is placed a grid cell in front of its owner (the owner's
 *        cell one row toward the other side; the PvP enemy spawns 2 rows under the top row),
 *        and every attack picks the nearest living enemy anew (clones are not left out of that choice): the other
 *        side hits the clone while it lives. Pets aim at the enemy nearest to their owner as well: single
 *        target abilities hit only the clone, area and chain ones the clone and the owner (Def.hitsBoth).
 *      Every heal, like every damage, is x (1 + Companion Damage% / 100).
 *    Celestial Mind keeps the owner alive (health at least 1) for its duration base + scaler x level.
 */
public final class Pets {
    private Pets() {}

    /** Seconds from the fight start (both fighters moving) to the end of a pet's first cooldown (see above). */
    public static final double PET_START = 1.4;

    public static final class Def {
        public final String name;
        public final int type, rarity;
        public final double initialDelay, cooldown, effect, ownAtkBase, ownAtkScale, ownHpBase, ownHpScale,
                dmgBase, dmgScale;
        public final int hits;
        public final double interval, delay, healBase, healScale;
        public final int healTicks;
        public final double healInterval, immortalBase, immortalScale, blockBonus, blockDuration;
        /**
         * The three slowers: Snow Fang, Frost Claw and Glacier Fist all slow the target hit (its move speed and
         * attack speed x 0.5 for 2 s, set back when it ends; a second hit only renews the time).
         */
        public boolean slows() { return "Glacier Fist".equals(name) || "Frost Claw".equals(name) || "Snow Fang".equals(name); }

        /** 0 = modelled exactly, 1 = rough timing, 2 = not simulated. */
        public final int rough;

        Def(String name, int type, int rarity, double initialDelay, double cooldown, double effect, double ownAtkBase,
            double ownAtkScale, double ownHpBase, double ownHpScale, double dmgBase, double dmgScale, int hits,
            double interval, double delay, double healBase, double healScale, int healTicks, double healInterval,
            double immortalBase, double immortalScale, double blockBonus, double blockDuration, int rough) {
            this.name = name; this.type = type; this.rarity = rarity; this.initialDelay = initialDelay;
            this.cooldown = cooldown; this.effect = effect; this.ownAtkBase = ownAtkBase; this.ownAtkScale = ownAtkScale;
            this.ownHpBase = ownHpBase; this.ownHpScale = ownHpScale; this.dmgBase = dmgBase; this.dmgScale = dmgScale;
            this.hits = hits; this.interval = interval; this.delay = delay; this.healBase = healBase;
            this.healScale = healScale; this.healTicks = healTicks; this.healInterval = healInterval;
            this.immortalBase = immortalBase; this.immortalScale = immortalScale; this.blockBonus = blockBonus;
            this.blockDuration = blockDuration; this.rough = rough;
        }

        /** MirrorClone (Halo Hare): the clone's health in % of the owner's (base + scaler x level, at most 100), its
         *  lifetime and the walk before it fights; 0 = no clone. */
        public double cloneBase, cloneScale, cloneLife, cloneWalk;

        Def mirror(double base, double scale, double life, double walk) {
            cloneBase = base; cloneScale = scale; cloneLife = life; cloneWalk = walk;
            return this;
        }

        /**
         * Whether the ability also hits the one standing a grid cell (1.0 unit) behind the
         * nearest enemy, i.e. the owner behind his Halo Hare clone. Single target abilities aim at the enemy nearest to
         * the pet's owner: Ember Fist, Snow Fang, Spark Mouse, Arcane Paw, Phantom Gaze. The rest
         * reach both: Storm Eye's lightning chains to 2, Frost Claw's slow to 2,
         * bombs, ice balls and meteors explode in radius 2 (meteors take the enemies in turn), Echo Wing's cone points
         * at the nearest one with the other right behind it, and Radiant
         * Talon's ring grows to radius 5.
         */
        public boolean hitsBoth() {
            switch (type) {
                case 5: case 6: case 9: case 10: case 11: case 13: return true;
                case 3: return name.equals("Storm Eye");
                default: return false;
            }
        }

        public double cloneHpPct(double level) { return Math.min(100, cloneBase + cloneScale * level); }

        public double ownAtk(double level) { return ownAtkBase + ownAtkScale * level; }
        public double ownHp(double level) { return ownHpBase + ownHpScale * level; }
        public double damage(double level) { return dmgBase + dmgScale * level; }
        public double heal(double level) { return healBase + healScale * level; }
    }

    // name, type, rarity, initial delay, cooldown, effect duration, own attack base/scale, own health
    // base/scale, damage base/scale, hits, interval, delay, heal base/scale, heal ticks, heal interval,
    // immortality base/scale, block bonus / duration, rough
    public static final Def[] DEFS = {
            new Def("Ember Fist", 0, 0, 0f, 2.9f, 0.1f, 10f, 0.5f, 30f, 1.5f, 90f, 4.5f, 1, 0f, 0.3f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Magic Wool", 1, 0, 0f, 1.9f, 0.1f, 5f, 0.25f, 50f, 2.5f, 0f, 0f, 0, 0f, 0f, 60f, 3f, 1, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Spark Mouse", 3, 0, 0f, 3f, 1f, 15f, 0.75f, 20f, 1f, 12f, 0.6f, 5, 0.2f, 0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Flame Wing", 5, 1, 0f, 7.9f, 0.1f, 45f, 2.25f, 60f, 3f, 240f, 12f, 1, 0f, 1.25f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Life Horn", 4, 1, 1f, 4.9f, 0.1f, 15f, 0.75f, 150f, 7.5f, 0f, 0f, 0, 0f, 0.1f, 90f, 4.5f, 30, 0.1f, 0f, 0f, 0f, 0f, 0),
            new Def("Snow Fang", 2, 1, 0f, 2f, 2f, 30f, 1.5f, 90f, 4.5f, 900f, 45f, 1, 0f, 0.3f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Blaze Tail", 5, 2, 0f, 7.9f, 0.1f, 450f, 22.5f, 600f, 30f, 1800f, 90f, 1, 0f, 1.25f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Storm Eye", 3, 2, 0f, 5f, 2f, 300f, 15f, 900f, 45f, 135f, 6.75f, 10, 0.2f, 0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Frost Claw", 6, 2, 0f, 9.9f, 0.1f, 150f, 7.5f, 1500f, 75f, 1000f, 50f, 1, 0f, 0.3f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Arcane Paw", 7, 3, 0f, 5.9f, 0.1f, 4500f, 225f, 6000f, 300f, 4500f, 225f, 6, 0.25f, 0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Vital Root", 8, 3, 0f, 4f, 5f, 1500f, 75f, 15000f, 750f, 0f, 0f, 0, 0f, 0f, 18000f, 900f, 1, 1f, 0f, 0f, 5f, 5f, 0),
            new Def("Glacier Fist", 9, 3, 0f, 3f, 4f, 3000f, 150f, 9000f, 450f, 9000f, 450f, 1, 0f, 0.3f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Echo Wing", 10, 4, 0f, 5f, 2f, 45000f, 2250f, 60000f, 3000f, 52500f, 2625f, 4, 0.4375f, 0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Phantom Gaze", 12, 4, 0f, 5.9f, 0.1f, 30000f, 1500f, 90000f, 4500f, 270000f, 13500f, 1, 0f, 0.3f, 202500f, 10125f, 1, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Star Feather", 11, 4, 0f, 6f, 4f, 15000f, 750f, 150000f, 7500f, 60000f, 3000f, 6, 0.7f, 1.0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Halo Hare", 14, 5, 0f, 6f, 3f, 90000f, 4500f, 270000f, 13500f, 0f, 0f, 0, 0f, 0f, 0f, 0f, 0, 1f, 0f, 0f, 0f, 0f, 0).mirror(30f, 0.5f, 6f, 0.6f),
            new Def("Radiant Talon", 13, 5, 0f, 3f, 1f, 45000f, 2250f, 450000f, 22500f, 270000f, 13500f, 1, 0f, 0.3f, 607500f, 30375f, 1, 1f, 0f, 0f, 0f, 0f, 0),
            new Def("Celestial Mind", 15, 5, 1f, 12f, 5f, 135000f, 6750f, 180000f, 9000f, 0f, 0f, 0, 0f, 0f, 0f, 0f, 0, 1f, 2f, 0.02f, 0f, 0f, 0),
    };

    public static Def byName(String name) {
        if (name == null) return null;
        for (Def d : DEFS) if (d.name.equalsIgnoreCase(name.trim())) return d;
        return null;
    }

    /** A pet in a fight: its kind, level and the owner's Companion Damage / Cooldown stats. */
    public static final class Equipped {
        public final Def def;
        public final double level;
        /** 1 + Companion Damage% / 100, and 1 - Companion Cooldown% / 100 of the owner. */
        public final double dmgMult, cdMult;

        public Equipped(Def def, double level, double compDamagePct, double compCooldownPct) {
            this.def = def;
            this.level = level;
            this.dmgMult = 1 + compDamagePct / 100;
            this.cdMult = Math.max(0.1, 1 - Math.abs(compCooldownPct) / 100);
        }
    }

    public static List<String> names(List<Equipped> pets) {
        List<String> out = new ArrayList<>();
        for (Equipped e : pets) out.add(e.def.name);
        return out;
    }
}
