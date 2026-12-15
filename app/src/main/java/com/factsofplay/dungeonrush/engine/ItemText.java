package com.factsofplay.dungeonrush.engine;

/** Reads back Item.describe() text ("Templar Ring | Hasar 1.48K | +34.32% Double Hit"), for old history entries. */
public final class ItemText {
    private ItemText() {}

    static final String[] KEYS = {Item.DAMAGE, Item.MELEE, Item.RANGED, Item.ATTACK_SPEED, Item.DOUBLE_HIT, Item.CRIT_CHANCE,
            Item.CRIT_DAMAGE, Item.LIFESTEAL, Item.REGEN, Item.HEALTH, Item.BLOCK, Item.COMP_DAMAGE, Item.COMP_COOLDOWN,
            Item.TRIPLE, Item.MEGA_CRIT, Item.THORNS, Item.CRIT_TAKEN, Item.MELEE_DEF, Item.RANGED_DEF, Item.MOVE_SPEED, Item.KNOCKBACK};

    public static Item parse(String d) {
        if (d == null || d.isEmpty()) return null;
        try {
            String[] p = d.split("\\s*\\|\\s*");
            Item it = new Item();
            it.name = p[0].trim();
            for (int i = 1; i < p.length; i++) {
                String s = p[i].trim();
                if (s.startsWith("Hasar ")) it.flatDamage = k(s.substring(6));
                else if (s.startsWith("Can ")) it.flatHealth = k(s.substring(4));
                else if (s.startsWith("+") || s.startsWith("-")) {
                    int pc = s.indexOf('%');
                    if (pc < 0) continue;
                    double v = Double.parseDouble(s.substring(0, pc));
                    String label = s.substring(pc + 1).trim();
                    for (String key : KEYS) if (Labels.tr(key).equals(label)) { it.add(key, v); break; }
                }
            }
            String w = Item.tagType(PickParser.normalize(it.name));
            if (w != null) it.weaponType = w;
            return it;
        } catch (Exception e) {
            return null;
        }
    }

    static double k(String s) {
        s = s.trim();
        double m = s.endsWith("K") ? 1e3 : s.endsWith("M") ? 1e6 : 1;
        return Double.parseDouble(s.replaceAll("[KM]$", "")) * m;
    }
}
