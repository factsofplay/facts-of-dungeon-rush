package com.factsofplay.dungeonrush.engine;

import java.util.Locale;

public enum Slot {
    WEAPON, HELMET, GLOVES, WINGS, OFFHAND, NECKLACE, RING, CLOAK;

    private static final String[][] KEYWORDS = {
        /* WEAPON  */ {"[melee", "[range", "melee]", "range]", "sword", "axe", "bow", "staff", "dagger", "mace", "hammer",
                       "spear", "wand", "blade", "scythe", "gun", "rifle", "pistol", "blaster", "laser", "katana", "saber", "club"},
        /* HELMET  */ {"helmet", "helm", "hat", "hood", "crown", "cap", "mask", "circlet", "tiara", "horns"},
        /* GLOVES  */ {"glove", "gauntlet", "bracer", "mitt", "wraps"},
        /* WINGS   */ {"wing"},
        /* OFFHAND */ {"quiver", "shield", "backpack", "pack", "buckler", "book", "tome", "orb", "grimoire", "lyre", "bundle", "bedroll"},
        /* NECKLACE*/ {"necklace", "amulet", "pendant", "choker"},
        /* RING    */ {"ring"},
        /* CLOAK   */ {"cloak", "mantle"},   // "... Cape" items are helmets in this game
    };

    /**
     * The slot of an item: from the game's item list (ItemNames), else guessed from keywords and shape.
     * Returns null if unknown.
     * Order matters: "Ring" must not catch "String"... names are short, so plain contains() is fine,
     * but weapons are checked first because their [Melee]/[Ranged] tag is unambiguous.
     */
    public static Slot guess(Item it) {
        String n = it.name == null ? "" : it.name.toLowerCase(Locale.US).replace(" ", "");
        if (it.weaponType != null) return WEAPON;
        // the game's own item list first; keywords only for names it does not know (a game update)
        ItemNames.Entry known = ItemNames.find(it.name);
        if (known != null) return known.slot;
        // Check necklace/cloak/gloves/offhand/helmet before ring & weapon keywords with short tokens
        Slot[] order = {NECKLACE, CLOAK, GLOVES, OFFHAND, HELMET, WINGS, RING, WEAPON};
        for (Slot s : order) {
            for (String k : KEYWORDS[s.ordinal()]) {
                if (n.contains(k)) return s;
            }
        }
        // Wings carry both flat Damage and flat Health
        if (it.flatDamage > 0 && it.flatHealth > 0) return WINGS;
        return null;
    }
}
