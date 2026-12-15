package com.factsofplay.dungeonrush.engine;

public final class Labels {
    private Labels() {}

    public static String tr(String key) {
        switch (key) {
            case Item.DAMAGE: return "Damage";
            case Item.MELEE: return "Melee";
            case Item.RANGED: return "Ranged";
            case Item.ATTACK_SPEED: return "Attack Speed";
            case Item.DOUBLE_HIT: return "Double Hit";
            case Item.CRIT_CHANCE: return "Crit Chance";
            case Item.CRIT_DAMAGE: return "Crit Damage";
            case Item.LIFESTEAL: return "Lifesteal";
            case Item.REGEN: return "Health Regen";
            case Item.HEALTH: return "Health";
            case Item.BLOCK: return "Block";
            case Item.COMP_DAMAGE: return "Companion Dmg";
            case Item.COMP_COOLDOWN: return "Companion CD";
            case Item.TRIPLE: return "Triple Hit";
            case Item.MEGA_CRIT: return "Mega Crit";
            case Item.THORNS: return "Thorns";
            case Item.CRIT_TAKEN: return "Crit Dmg Taken";
            case Item.MELEE_DEF: return "Melee Defence";
            case Item.RANGED_DEF: return "Ranged Defence";
            case Item.MOVE_SPEED: return "Move Speed";
            case Item.KNOCKBACK: return "Knockback";
            default: return key;
        }
    }

    public static String slotName(Slot s) {
        switch (s) {
            case WEAPON: return "Weapon";
            case HELMET: return "Helmet";
            case GLOVES: return "Gloves";
            case WINGS: return "Wing";
            case OFFHAND: return "Backpack";
            case NECKLACE: return "Necklace";
            case RING: return "Ring";
            case CLOAK: return "Cape";
            default: return s.name();
        }
    }
}
