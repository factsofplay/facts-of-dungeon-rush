package com.factsofplay.dungeonrush.engine;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** One equipment item as shown on the "Pick One" card (values WITHOUT rune bonus). */
public class Item {
    // Percent stat keys
    public static final String DAMAGE = "damage";
    public static final String MELEE = "melee";
    public static final String RANGED = "ranged";
    public static final String ATTACK_SPEED = "attackSpeed";
    public static final String DOUBLE_HIT = "doubleHit";
    public static final String CRIT_CHANCE = "critChance";
    public static final String CRIT_DAMAGE = "critDamage";
    public static final String LIFESTEAL = "lifesteal";
    public static final String REGEN = "healthRegen";
    public static final String HEALTH = "health";
    public static final String BLOCK = "block";
    public static final String COMP_DAMAGE = "companionDamage";
    public static final String COMP_COOLDOWN = "companionCooldown";
    // Exceptional sub stats (Exceptional dungeon items, player level 80+). Names as the game shows them.
    public static final String TRIPLE = "triple";
    public static final String MEGA_CRIT = "mega";
    public static final String THORNS = "thorns";
    public static final String CRIT_TAKEN = "critTaken";
    public static final String MELEE_DEF = "meleeDef";
    public static final String RANGED_DEF = "rangedDef";
    public static final String MOVE_SPEED = "moveSpeed";
    public static final String KNOCKBACK = "knockback";

    public static boolean exceptional(String key) {
        switch (key) {
            case TRIPLE: case MEGA_CRIT: case THORNS: case CRIT_TAKEN: case MELEE_DEF: case RANGED_DEF: case MOVE_SPEED: case KNOCKBACK:
                return true;
            default:
                return false;
        }
    }

    public boolean hasExceptional() {
        for (String k : pct.keySet()) if (exceptional(k)) return true;
        return false;
    }

    public String name = "";
    public String rarity = "";
    public int level = 0;
    /** Flat main stats (e.g. Damage 4.80K -> 4800). */
    public double flatDamage = 0;
    public double flatHealth = 0;
    /** "melee", "ranged" for weapons, otherwise null. */
    public String weaponType = null;
    /** Percent stats, e.g. melee -> 25.56 */
    public final Map<String, Double> pct = new LinkedHashMap<>();
    /** OCR saw stat text it could not turn into a value (e.g. "Atack Soeed" or a missing %). */
    public int unreadable = 0;
    /** What an unreadable card lacked, for the log ("2 of 3 normal sub stats"); "" when nothing. */
    public String lack = "";
    /** Normalised OCR text of the stat area, kept for troubleshooting. */
    public String raw = "";

    /** A line of the card was not read: no verdict and no storing from it. */
    void lacks(String what) {
        unreadable++;
        if (!lack.contains(what)) lack += (lack.isEmpty() ? "" : ", ") + what;
    }

    /** A copy to change on its own (a verdict worked out on another thread). */
    public Item copy() {
        Item c = new Item();
        c.name = name;
        c.rarity = rarity;
        c.level = level;
        c.flatDamage = flatDamage;
        c.flatHealth = flatHealth;
        c.weaponType = weaponType;
        c.pct.putAll(pct);
        c.unreadable = unreadable;
        c.lack = lack;
        c.raw = raw;
        return c;
    }

    public double get(String key) {
        Double v = pct.get(key);
        return v == null ? 0 : v;
    }

    public Item add(String key, double v) {
        // Critical Damage Taken is shown with a minus ("-40.85%") and read that way; the game holds it positive and
        // takes it off the attacker's extra crit damage: (CritDamage - 1) * (1 - Taken / 100) + 1.
        // Kept here as shown, always negative, so a value read and a value rolled (DropModel) add up.
        if (CRIT_TAKEN.equals(key)) v = -Math.abs(v);
        pct.put(key, get(key) + v);
        return this;
    }

    /** Weapon tag in a normalised name/text: "[Melee]", "[Range]" (this game's spelling), "[Ranged]". */
    public static String tagType(String n) {
        if (n == null) return null;
        if (n.contains("[melee") || n.contains("melee]")) return "melee";
        if (n.contains("[range") || n.contains("range]") || n.contains("ranged]")) return "ranged";
        // OCR variants seen: "[Meleo]", "[(Range]", "(Range]", "[Rangel"
        if (n.matches(".*[\\[(]\\s*m[ae]l[ae].*") || n.matches(".*m[ae]l[ae][eo0][\\])].*")) return "melee";
        if (n.matches(".*[\\[(]\\s*\\(?rang.*") || n.matches(".*rang[eo]?[ld]?[\\])].*")) return "ranged";
        return null;
    }

    /** Weapon type for an item known to be in the WEAPON slot: its tag, else a guess from its name. */
    public String weaponKind() {
        if (weaponType != null) return weaponType;
        ItemNames.Entry known = ItemNames.find(name);
        if (known != null && known.weaponKind != null) return known.weaponKind;
        return inferWeaponType(name);
    }

    /** Fallback when the tag was not read: bows & guns shoot, blades hit. null = cannot tell. */
    public static String inferWeaponType(String name) {
        if (name == null) return null;
        String n = name.toLowerCase(java.util.Locale.US);
        // Ranged is not only bows: javelins and staffs are ranged too ("Knight Javelin [Range]").
        // Keywords of every ranged weapon name. Spears are ranged in this game.
        for (String k : new String[]{"bow", "javelin", "staff", "spear", "kunai", "crossbow", "sling", "throwing",
                "lightning", "wand", "gun", "rifle", "pistol", "blaster", "launcher"})
            if (n.contains(k)) return "ranged";
        for (String k : new String[]{"sword", "axe", "dagger", "mace", "hammer", "blade", "katana", "saber",
                "sabre", "club", "scythe", "halberd", "pitchfork", "sickle"})
            if (n.contains(k)) return "melee";
        return null;
    }

    public static Item of(String name, double dmg, double hp) {
        Item i = new Item();
        i.name = name;
        i.flatDamage = dmg;
        i.flatHealth = hp;
        return i;
    }

    public Item rarity(String r) {
        this.rarity = r;
        return this;
    }

    public Item weapon(String type) {
        this.weaponType = type;
        return this;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder(name);
        if (flatDamage > 0) sb.append(String.format(Locale.US, " | Hasar %.2fK", flatDamage / 1000));
        if (flatHealth > 0) sb.append(String.format(Locale.US, " | Can %.2fK", flatHealth / 1000));
        for (Map.Entry<String, Double> e : pct.entrySet())
            sb.append(String.format(Locale.US, " | %+.2f%% %s", e.getValue(), Labels.tr(e.getKey())));
        return sb.toString();
    }
}
