package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Profile popup -> the opponent's fighter, with the game's formulas:
 *   item flat  = base * sqrt(10)^rarity * (1 + 0.015 * level) * (1 + rune^2 / 100)
 *                base: melee weapon 9, ranged weapon 7, gloves 6, ring 6, helmet 45, offhand 30, necklace 20
 *   wings      = damage 9 / health 30 * sqrt(10)^(rarity + 1) * (1 + 0.015 * level) * rune   (all wings alike)
 *   cloak main = Damage% and Health% = base[rarity] * (1 + 0.02 * (level - 1)) * rune; base 5/10/15/20/30/50
 *                (the profile's stat list has the cloak's sub stat, not its main stats)
 *   hit = flat damage * (1 + Damage% + Ranged% or Melee% + cloak), HP = flat health * (1 + Health% + cloak)
 * Power = hit x HP (his own: 48.20K x 141.60K = 6.83B, as shown). The profile does not show the companions'
 * own Damage / Health (they add to both), so the power on the popup calibrates the rest: both hit and HP are
 * scaled by sqrt(power / (hit x HP)). Unread levels are fitted to the power too.
 */
public final class OpponentModel {
    private OpponentModel() {}

    static final double[] SLOT_BASE = {0, 45, 6, 0, 30, 20, 6, 0};    // per TILE_SLOTS index; weapon/wings/cloak special
    static final double[] CAPE_BASE = {5, 10, 15, 20, 30, 50, 50, 50, 50, 50, 50};
    /** Companions usually add a few % to both hit and HP: target of the level fit. */
    static final double PET_SHARE = 1.06;
    /** The pet level fit stops here (the rest of the power is then scaled into hit and HP as before). */
    static final int MAX_PET_LEVEL = 400;
    /**
     * The share of his power that neither his gear nor his equipped pets explain (pets he owns and did not equip,
     * etc.): with all 8 items and all 3 pets read, power / (gear + pets) was 1.03^2 - 1.25^2, median 1.165 (12
     * opponents, 2026-11-30 .. 12-01). The unread pets' level is fitted to the power less this.
     */
    static final double UNEXPLAINED = 1.15;

    public static final class Estimate {
        public PvpSim.Fighter fighter;
        public double calib = 1;           // power / (hit x HP) before scaling
        /**
         * The weapon kind is clear only when the profile has Melee Damage or Ranged Damage, not both: an opponent (2026-11-13)
         * had +77% Melee and +37% Ranged with an Ice Javelin (ranged) and was simulated as melee.
         */
        public boolean kindSure;
        /** The weapon recognised from its icon (shown with the opponent's stats, it is no caveat). */
        public String weapon;
        /** |log| distance of the best level fit from the profile's power (smaller = the gear explains it better). */
        public double fitErr;
        /**
         * Spread (log) of how his power splits into hit and HP, for PvpSim.simulateUncertain: a share of the power the
         * gear does not explain (companions) may sit in either; unread levels / rarities add to it.
         */
        public double sigma;
        /** His equipped pets (with the fitted level) and how they are shown; empty / null when not read. */
        public final List<Pets.Equipped> pets = new ArrayList<>();
        public int petLevel;
        public String petNote;
        public final List<String> notes = new ArrayList<>();

        public String describe() {
            return (weapon == null ? "" : weapon + " · ") + fighter.summary() + (petNote == null ? "" : " · pets: " + petNote)
                    + String.format(Locale.US, " · power correction %+.0f%%", (Math.sqrt(calib) - 1) * 100)
                    + (notes.isEmpty() ? "" : " · " + String.join(", ", notes));
        }
    }

    public static Estimate estimate(ProfileParser.Profile p) {
        return estimate(p, null);
    }

    /**
     * @param force weapon kind to use (true = ranged), null = from the stats / power.
     * When the power's suffix may have been read in the wrong case (q/Q, s/S: 1000x apart), the gear decides: the
     * candidate it explains best becomes the profile's power.
     */
    public static Estimate estimate(ProfileParser.Profile p, Boolean force) {
        if (p.powerAlts.length < 2) return fit(p, force);
        double read = p.power, chosen = read;
        Estimate best = null;
        for (double a : p.powerAlts) {
            p.power = a;
            Estimate e = fit(p, force);
            if (best == null || e.fitErr < best.fitErr) { best = e; chosen = a; }
        }
        p.power = chosen;
        if (chosen != read) best.notes.add("power unit corrected by the gear: " + PvpSim.k(chosen));
        return best;
    }

    static Estimate fit(ProfileParser.Profile p, Boolean force) {
        Estimate e = new Estimate();
        double rangedPct = p.stats.getOrDefault(Item.RANGED, 0.0), meleePct = p.stats.getOrDefault(Item.MELEE, 0.0);
        Boolean ranged = force != null ? force
                : rangedPct > meleePct ? Boolean.TRUE : meleePct > rangedPct ? Boolean.FALSE : null;
        e.kindSure = force != null || (rangedPct > 0) != (meleePct > 0);
        if (force == null && p.knownWeapon != null) {
            ItemNames.Entry w = ItemNames.find(p.knownWeapon);
            if (w != null && w.weaponKind != null) { p.weaponName = w.name; p.weaponRanged = w.weaponKind.equals("ranged"); }
        }
        if (force == null && p.weaponRanged != null) {
            // the weapon itself, recognised from its icon: no need to guess from the stats
            ranged = p.weaponRanged;
            e.kindSure = true;
            e.weapon = p.weaponName;
        }

        // fill unknown rarities with the most common one (a tile hidden under something)
        int[] count = new int[ProfileParser.RARITY_RGB.length];
        for (ProfileParser.Tile t : p.tiles) if (t.rarity != null) count[t.rarity]++;
        int common = 0;
        for (int i = 0; i < count.length; i++) if (count[i] > count[common]) common = i;
        List<Integer> unknownLevel = new ArrayList<>();
        List<Integer> ambiguous = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = p.tiles[i];
            if (t.rarity == null && !p.knownItems.containsKey(ProfileParser.TILE_SLOTS[i]))
                e.notes.add(Labels.slotName(ProfileParser.TILE_SLOTS[i]) + " rarity not read, the most common rarity was used");
            if (p.knownItems.containsKey(ProfileParser.TILE_SLOTS[i])) continue;   // its popup gave the exact values
            if (t.levels.isEmpty()) unknownLevel.add(i);
            else if (t.levels.size() > 1) ambiguous.add(i);
        }

        // try weapon kinds x level choices; keep the one whose hit x HP is closest to power / PET_SHARE
        Boolean[] kinds = ranged != null ? new Boolean[]{ranged} : new Boolean[]{Boolean.TRUE, Boolean.FALSE};
        double bestErr = Double.MAX_VALUE;
        double[] best = null;
        boolean bestRanged = true;
        double[] bestParts = null;
        int bestLevel = 0;
        int combos = 1 << ambiguous.size();
        for (Boolean kind : kinds) {
            for (int mask = 0; mask < combos; mask++) {
                int[] lv = new int[8];
                for (int i = 0; i < 8; i++) {
                    ProfileParser.Tile t = p.tiles[i];
                    if (t.levels.isEmpty()) continue;
                    int a = ambiguous.indexOf(i);
                    lv[i] = a >= 0 && (mask >> a & 1) == 1 ? t.levels.get(1) : t.levels.get(0);
                }
                int[] tryLevels = unknownLevel.isEmpty() ? new int[]{0} : range(1, 150);
                for (int ul : tryLevels) {
                    for (int i : unknownLevel) lv[i] = ul;
                    double[] hh = hitHp(p, lv, kind, common);
                    double err = Math.abs(Math.log(p.power / (hh[0] * hh[1]) / PET_SHARE));
                    if (err < bestErr) { bestErr = err; best = hh; bestRanged = kind; bestLevel = ul; bestParts = parts(p, lv, kind, common); }
                }
            }
        }
        e.fitErr = bestErr;
        // his equipped pets (read from their icons): their own Damage / Health is what the gear leaves of the power;
        // one level for all three is fitted so that hit x HP = power (Pets: own value = base x (1 + level / 20))
        double petF = 0;
        if (!p.pets.isEmpty() && p.power > 0) {
            double A = 0, B = 0;
            double dF = bestParts[0], hF = bestParts[1], dm = bestParts[2], hm = bestParts[3];
            // an unread pet of the same rarity as a read one: that level. Every opponent whose 3 pets were all read had
            // the pets of one rarity within 3 levels of each other (12 of 12, 2026-11-30 .. 12-01); the power fit put
            // them 1.6x - 15x too high (one opponent: ~Lv 43 / 57 / 99, read 11 / 11 / 10, and %39 -> %86 as they were read)
            Map<String, Double> lv = new java.util.HashMap<>();
            Map<String, String> from = new java.util.HashMap<>();
            for (Pets.Def d : p.pets) {
                Integer known = p.petLevels.get(d.name);
                if (known != null) { lv.put(d.name, (double) known); continue; }
                for (Pets.Def k : p.pets) {
                    Integer kl = p.petLevels.get(k.name);
                    if (kl != null && k.rarity == d.rarity && (!lv.containsKey(d.name) || kl > lv.get(d.name))) { lv.put(d.name, (double) kl); from.put(d.name, k.name); }
                }
            }
            for (Pets.Def d : p.pets) {
                Double l = lv.get(d.name);
                if (l != null) { dF += d.ownAtk(l); hF += d.ownHp(l); }
                else { A += d.ownAtkBase; B += d.ownHpBase; }
            }
            // the rest: one level fitted to what the gear leaves of the power, less the part neither explains. With every
            // pet read, power / (gear + pets) was 1.06 - 1.56, median 1.165 (12 opponents): fitting the pets to all of it
            // gave that part to them
            double Q = p.power / UNEXPLAINED / (dm * hm);
            // (dF + f A)(hF + f B) = Q
            double qa = A * B, qb = dF * B + hF * A, qc = dF * hF - Q;
            double fsol = qa > 0 ? (-qb + Math.sqrt(Math.max(0, qb * qb - 4 * qa * qc))) / (2 * qa) : 0;
            petF = A == 0 ? 1 : Math.max(1, Math.min(1 + MAX_PET_LEVEL / 20.0, fsol));
            e.petLevel = (int) Math.round(20 * (petF - 1));
            // a read pet of a higher rarity is levelled no further than the lower ones (two opponents: the newest,
            // rarer pet Lv 1, the others 28 - 46): at least its level for a lower one, at most for a higher one
            for (Pets.Def d : p.pets) {
                if (lv.containsKey(d.name)) continue;
                double l = e.petLevel, lo = 0, hi = MAX_PET_LEVEL;
                for (Pets.Def k : p.pets) {
                    Integer kl = p.petLevels.get(k.name);
                    if (kl == null) continue;
                    if (k.rarity > d.rarity) lo = Math.max(lo, kl);
                    if (k.rarity < d.rarity) hi = Math.min(hi, kl);
                }
                lv.put(d.name, Math.min(hi, Math.max(lo, l)));
            }
            double da = bestParts[0], ha = bestParts[1];
            for (Pets.Def d : p.pets) { da += d.ownAtk(lv.get(d.name)); ha += d.ownHp(lv.get(d.name)); }
            best = new double[]{da * dm, ha * hm};
            List<String> names = new ArrayList<>(), fitted = new ArrayList<>();
            for (Pets.Def d : p.pets) {
                Integer known = p.petLevels.get(d.name);
                double l = lv.get(d.name);
                e.pets.add(new Pets.Equipped(d, l, p.stats.getOrDefault(Item.COMP_DAMAGE, 0.0), p.stats.getOrDefault(Item.COMP_COOLDOWN, 0.0)));
                String rough = d.rough >= 2 ? " (its skill not counted)" : "";
                if (known != null) names.add(d.name + " Lv " + known + rough);
                else if (from.containsKey(d.name)) names.add(d.name + " ~Lv " + Math.round(l) + " (as " + from.get(d.name) + ")" + rough);
                else if (Math.round(l) != e.petLevel) names.add(d.name + " ~Lv " + Math.round(l) + rough);
                else fitted.add(d.name + rough);
            }
            List<String> notRead = new ArrayList<>();
            for (Pets.Def d : p.pets) if (!p.petLevels.containsKey(d.name)) notRead.add(d.name);
            if (!fitted.isEmpty()) names.add(String.join(", ", fitted) + " ~Lv " + e.petLevel);
            if (!notRead.isEmpty()) {
                // the fit is only what his gear leaves of the power: an unread pet can be far stronger (2026-11-15:
                // an opponent's pets fitted at Lv 0, and they killed him before she hit once)
                e.notes.add("pet level estimated (" + String.join(", ", notRead) + "): tap his pet to open its popup, its level is read");
            }
            e.petNote = String.join(", ", names);
        }
        double c = p.power > 0 ? p.power / (best[0] * best[1]) : 1;
        e.calib = c;
        double sc = Math.sqrt(c);
        // the gear is known well enough to stand on its own: every item from its popup, or most of them and the rest
        // read clearly from their tiles (rarity, level, rune)
        boolean tilesClear = unknownLevel.isEmpty();
        for (int i = 0; i < 8; i++)
            if (!p.knownItems.containsKey(ProfileParser.TILE_SLOTS[i]) && (p.tiles[i].rarity == null || p.tiles[i].levels.size() != 1)) tilesClear = false;
        boolean allKnown = p.knownItems.size() >= 8 || p.knownItems.size() >= 6 && tilesClear;
        if (allKnown && c < 1) {
            // every item read from its popup: his gear is what he fights with (the fight's code applies all runes); a
            // lower profile power does not make him weaker (2026-11-15: an opponent 187.85B on her profile, her items
            // give 269B, and she killed him with one hit)
            sc = 1;
            e.notes.add(String.format(Locale.US, "%d/8 read from item popups%s; the profile power is lower than the items (x%.2f), the items were used", p.knownItems.size(), missingItems(p), c));
        } else if (!p.knownItems.isEmpty()) {
            e.notes.add(p.knownItems.size() + "/8 read from item popups" + missingItems(p));
        }
        if (!unknownLevel.isEmpty()) {
            // which tiles' "Lvl N" OCR missed, and the level that makes his gear match his power
            List<String> slots = new ArrayList<>();
            for (int i : unknownLevel) slots.add(Labels.slotName(ProfileParser.TILE_SLOTS[i]));
            e.notes.add(String.join(", ", slots) + " level not read, ~Lv " + bestLevel + " used from the power");
        }
        if (!allKnown && (c < 0.7 || c > 1.6))
            e.notes.add(c > 1
                    ? String.format(Locale.US, "x%.2f of the profile power is not explained by the gear (pets etc.), the hit/health split is uncertain", c)
                    : String.format(Locale.US, "the power worked out from the gear is higher than the profile's (x%.2f), a level/rarity may be misread", 1 / c));
        if (p.unreadStats() > 0) e.notes.add(p.unreadStats() + " stat lines not read, the estimate may be incomplete");
        // the split's spread: an unexplained factor u shared in an unknown proportion (uniform) -> sd ln(u)/sqrt(12),
        // plus the model's own error, plus guessed levels / rarities
        int guessed = unknownLevel.size();
        for (int i = 0; i < 8; i++)
            if (p.tiles[i].rarity == null && !p.knownItems.containsKey(ProfileParser.TILE_SLOTS[i])) guessed++;
        double lu = allKnown && c < 1 ? 0 : Math.log(c);
        // with his pets known the split follows their Damage / Health; the pets he owns but did not equip add to the
        // power too, in an unknown mix (0.06)
        boolean petsKnown = !p.pets.isEmpty();
        for (Pets.Def d : p.pets) if (!p.petLevels.containsKey(d.name)) petsKnown = false;
        double petSd = petF > 0 && !petsKnown ? 0.06 : 0;
        // every item and every pet read from its popup, and the power agrees with them: the gear gives hit and HP
        // themselves, and whatever is not counted (pets he did not equip) is the factor c, already spread above by lu.
        // A split that is off while the product matches would need a hit-only and an HP-only error that cancel, so
        // only a small error is left (2026-11-18: an opponent, all 8 items and 3 pets read, power within 2%, and the
        // fixed 0.05 + 0.06 put his hit anywhere in 230K - 270K: "depends a lot on the estimate", 29% - 69%).
        double model = allKnown && petsKnown && Math.abs(Math.log(c)) < 0.1 ? 0.03 : 0.05;
        e.sigma = Math.min(0.3, Math.sqrt(lu * lu / 12 + model * model + petSd * petSd) + 0.03 * guessed);

        PvpSim.Fighter f = new PvpSim.Fighter();
        f.name = p.name;
        f.hit = best[0] * sc;
        f.maxHp = best[1] * sc;
        f.ranged = bestRanged;
        f.projectileSpeed = PvpSim.projectileSpeed(e.weapon);
        f.pets = e.pets;
        f.attackSpeed = p.stats.getOrDefault(Item.ATTACK_SPEED, 0.0);
        f.crit = p.stats.getOrDefault(Item.CRIT_CHANCE, 0.0);
        f.critDamage = p.stats.getOrDefault(Item.CRIT_DAMAGE, 0.0);
        f.doubleHit = p.stats.getOrDefault(Item.DOUBLE_HIT, 0.0);
        f.block = p.stats.getOrDefault(Item.BLOCK, 0.0);
        f.lifesteal = p.stats.getOrDefault(Item.LIFESTEAL, 0.0);
        f.regen = p.stats.getOrDefault(Item.REGEN, 0.0);
        f.triple = p.stats.getOrDefault(Item.TRIPLE, 0.0);
        f.mega = p.stats.getOrDefault(Item.MEGA_CRIT, 0.0);
        f.thorns = p.stats.getOrDefault(Item.THORNS, 0.0);
        f.critTaken = Math.abs(p.stats.getOrDefault(Item.CRIT_TAKEN, 0.0));   // read "-40.85%": a reduction of 40.85
        f.meleeDef = p.stats.getOrDefault(Item.MELEE_DEF, 0.0);
        f.rangedDef = p.stats.getOrDefault(Item.RANGED_DEF, 0.0);
        f.knockback = p.stats.getOrDefault(Item.KNOCKBACK, 0.0);
        // his Movement Speed mastery is not on the profile: PvpSim.OPP_MASTERY
        f.moveSpeed = PvpSim.walkSpeed(PvpSim.OPP_MASTERY, p.stats.getOrDefault(Item.MOVE_SPEED, 0.0) / 100);
        if (ranged == null && force == null)
            e.notes.add("no Melee/Ranged stat on his weapon, taken as " + (bestRanged ? "ranged" : "melee") + " from the power");
        e.fighter = f;
        return e;
    }

    static int[] range(int a, int b) {
        int[] r = new int[b - a + 1];
        for (int i = 0; i < r.length; i++) r[i] = a + i;
        return r;
    }

    static double rune(Integer r) {
        return Build.runeMult(r == null ? 0 : r);
    }

    static double tier(int rarity) {
        return Math.pow(10, rarity / 2.0);
    }

    /** {hit, HP} before companions. */
    static double[] hitHp(ProfileParser.Profile p, int[] lv, boolean ranged, int fallbackRarity) {
        double[] q = parts(p, lv, ranged, fallbackRarity);
        return new double[]{q[0] * q[2], q[1] * q[3]};
    }

    /** {flat damage, flat health, damage multiplier, health multiplier} of the gear, before companions. */
    static double[] parts(ProfileParser.Profile p, int[] lv, boolean ranged, int fallbackRarity) {
        double dmg = 0, hp = 0;
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = p.tiles[i];
            int rar = t.rarity == null ? fallbackRarity : t.rarity;
            double lvl = 1 + 0.015 * Math.max(1, lv[i]);
            double r = rune(t.rune);
            Slot s = ProfileParser.TILE_SLOTS[i];
            double[] known = p.knownItems.get(s);
            if (known != null && s != Slot.CLOAK) {
                // from its popup: forge items with their rune already, the wing without (its rune applies in a fight)
                double k = s == Slot.WINGS ? r : 1;
                dmg += known[0] * k;
                hp += known[1] * k;
                continue;
            }
            switch (s) {
                case WEAPON: dmg += (ranged ? 7 : 9) * tier(rar) * lvl * r; break;
                case GLOVES: case RING: dmg += SLOT_BASE[i] * tier(rar) * lvl * r; break;
                case HELMET: case OFFHAND: case NECKLACE: hp += SLOT_BASE[i] * tier(rar) * lvl * r; break;
                case WINGS:
                    dmg += 9 * tier(rar + 1) * lvl * r;
                    hp += 30 * tier(rar + 1) * lvl * r;
                    break;
                default: break;
            }
        }
        ProfileParser.Tile cape = p.tiles[7];
        double capeMain = 0;
        double[] knownCape = p.knownItems.get(Slot.CLOAK);
        if (knownCape != null) capeMain = knownCape[2] * rune(cape.rune);   // cloak main % x its rune
        else if (cape.rarity != null) {
            int cl = Math.max(1, lv[7]);
            capeMain = CAPE_BASE[Math.min(cape.rarity, CAPE_BASE.length - 1)] * (1 + 0.02 * (cl - 1)) * rune(cape.rune);
        }
        double dPct = p.stats.getOrDefault(Item.DAMAGE, 0.0) + capeMain
                + (ranged ? p.stats.getOrDefault(Item.RANGED, 0.0) : p.stats.getOrDefault(Item.MELEE, 0.0));
        double hPct = p.stats.getOrDefault(Item.HEALTH, 0.0) + capeMain;
        return new double[]{dmg, hp, 1 + dPct / 100, 1 + hPct / 100};
    }

    /** Only the power is known (opponent list): my own build scaled to that power. Rough. */
    public static PvpSim.Fighter fromPower(PvpSim.Fighter me, double myPower, double power) {
        PvpSim.Fighter f = new PvpSim.Fighter();
        double k = Math.sqrt(power / myPower);
        f.hit = me.hit * k;
        f.maxHp = me.maxHp * k;
        f.attackSpeed = me.attackSpeed;
        f.crit = me.crit;
        f.critDamage = me.critDamage;
        f.doubleHit = me.doubleHit;
        f.block = me.block;
        f.lifesteal = me.lifesteal;
        f.regen = me.regen;
        f.ranged = me.ranged;
        return f;
    }

    /** " (eksik: Kolye, Pelerin)": which item popups are still to be opened; "" when all eight are read. */
    static String missingItems(ProfileParser.Profile p) {
        if (p.knownItems.isEmpty() || p.knownItems.size() >= 8) return "";
        StringBuilder sb = new StringBuilder();
        for (Slot s : ProfileParser.TILE_SLOTS)
            if (!p.knownItems.containsKey(s)) sb.append(sb.length() > 0 ? ", " : "").append(Labels.slotName(s));
        return " (missing: " + sb + ")";
    }
}
