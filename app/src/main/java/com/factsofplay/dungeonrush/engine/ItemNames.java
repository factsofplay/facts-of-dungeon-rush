package com.factsofplay.dungeonrush.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Every item name in the game (game version 60), with its slot and, for weapons, melee / ranged.
 * Names alone are not enough to guess: "Royal Cape" is a helmet, "Celestial Lyre" an off-hand,
 * "Blessed Tiara" a helmet, "Hand Wraps" gloves. Update after a game update.
 */
public final class ItemNames {
    private ItemNames() {}

    public static final class Entry {
        public final String name;
        public final Slot slot;
        /** "melee" / "ranged" for weapons, null otherwise. */
        public final String weaponKind;

        Entry(String name, Slot slot, String weaponKind) {
            this.name = name;
            this.slot = slot;
            this.weaponKind = weaponKind;
        }
    }

    private static final Map<String, Entry> BY_KEY = new HashMap<>();

    private static void put(String name, Slot slot, String kind) {
        BY_KEY.put(key(name), new Entry(name, slot, kind));
    }

    private static final java.util.regex.Pattern NOT_LETTER = java.util.regex.Pattern.compile("[^a-z]");
    private static final java.util.regex.Pattern TAG_AT_END = java.util.regex.Pattern.compile("(rang[a-z]{0,2}|mele[a-z]{0,2})$");

    static String key(String name) {
        return name == null ? "" : NOT_LETTER.matcher(name.toLowerCase(java.util.Locale.US)).replaceAll("");
    }

    /**
     * The game item an OCR'd name stands for: exact (letters only, case and spaces ignored), else the one
     * name within one letter of it (OCR drops / swaps a letter now and then). null if none or ambiguous.
     */
    public static Entry find(String ocrName) {
        String k = key(ocrName);
        // "[Range]" / "(Melee)" tags are read into the name sometimes
        k = TAG_AT_END.matcher(k).replaceAll("");   // also misread tags: "[Rangel", "[Meleel"
        if (k.isEmpty()) return null;
        Entry e = BY_KEY.get(k);
        if (e != null || k.length() < 6) return e;
        Entry found = null;
        for (Map.Entry<String, Entry> x : BY_KEY.entrySet()) {
            if (Math.abs(x.getKey().length() - k.length()) > 1) continue;
            if (withinOne(x.getKey(), k)) {
                if (found != null && found.slot != x.getValue().slot) return null;
                found = x.getValue();
            }
        }
        if (found != null) return found;
        // letters ML Kit confuses in this font: I/l and c/e ("lee Javelin" for Ice Javelin, 2026-11-15)
        String ck = confusable(k);
        for (Map.Entry<String, Entry> x : BY_KEY.entrySet()) {
            if (!confusable(x.getKey()).equals(ck)) continue;
            if (found != null) return null;
            found = x.getValue();
        }
        return found;
    }

    static String confusable(String k) {
        return k.replace('l', 'i').replace('c', 'e');
    }

    /** Levenshtein distance <= 1. */
    static boolean withinOne(String a, String b) {
        if (a.equals(b)) return true;
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        int i = 0, j = 0, edits = 0;
        while (i < la && j < lb) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++edits > 1) return false;
            if (la > lb) i++;
            else if (lb > la) j++;
            else { i++; j++; }
        }
        return edits + (la - i) + (lb - j) <= 1;
    }

    static {
        put("Divine Cloak", Slot.CLOAK, null);
        put("Druid Cloak", Slot.CLOAK, null);
        put("Fiend Cloak", Slot.CLOAK, null);
        put("Frozen Cloak", Slot.CLOAK, null);
        put("Green Cloak", Slot.CLOAK, null);
        put("Holy Cloak", Slot.CLOAK, null);
        put("Knight Cloak", Slot.CLOAK, null);
        put("Leather Cloak", Slot.CLOAK, null);
        put("Orange Cloak", Slot.CLOAK, null);
        put("Peasant Cloak", Slot.CLOAK, null);
        put("Royal Cloak", Slot.CLOAK, null);
        put("Vampire Cloak", Slot.CLOAK, null);
        put("Arcane Gloves", Slot.GLOVES, null);
        put("Archer Gloves", Slot.GLOVES, null);
        put("Archer Mittens", Slot.GLOVES, null);
        put("Blood Gloves", Slot.GLOVES, null);
        put("Celestial Gloves", Slot.GLOVES, null);
        put("Chill Gloves", Slot.GLOVES, null);
        put("Crimson Gauntlets", Slot.GLOVES, null);
        put("Crimson Gloves", Slot.GLOVES, null);
        put("Crystal Gloves", Slot.GLOVES, null);
        put("Divine Gloves", Slot.GLOVES, null);
        put("Dread Gloves", Slot.GLOVES, null);
        put("Druidic Gloves", Slot.GLOVES, null);
        put("Exceptional Gloves", Slot.GLOVES, null);
        put("Farm Gloves", Slot.GLOVES, null);
        put("Frost Gloves", Slot.GLOVES, null);
        put("Hand Wraps", Slot.GLOVES, null);
        put("Heavy Gauntlets", Slot.GLOVES, null);
        put("Heavy Gloves", Slot.GLOVES, null);
        put("Hide Bracers", Slot.GLOVES, null);
        put("Hide Gloves", Slot.GLOVES, null);
        put("Holy Gloves", Slot.GLOVES, null);
        put("Ice Gloves", Slot.GLOVES, null);
        put("Iron Gauntlets", Slot.GLOVES, null);
        put("Iron Gloves", Slot.GLOVES, null);
        put("Knight Gloves", Slot.GLOVES, null);
        put("Leather Gloves", Slot.GLOVES, null);
        put("Mage Gloves", Slot.GLOVES, null);
        put("Mystic Gloves", Slot.GLOVES, null);
        put("Orange Gloves", Slot.GLOVES, null);
        put("Orange Mittens", Slot.GLOVES, null);
        put("Radiant Gloves", Slot.GLOVES, null);
        put("Rider Gloves", Slot.GLOVES, null);
        put("Sacred Gloves", Slot.GLOVES, null);
        put("Steel Gloves", Slot.GLOVES, null);
        put("Templar Gloves", Slot.GLOVES, null);
        put("Tyrant Gloves", Slot.GLOVES, null);
        put("Vagabond Gloves", Slot.GLOVES, null);
        put("Verdant Gloves", Slot.GLOVES, null);
        put("Wild Gloves", Slot.GLOVES, null);
        put("Winter Gloves", Slot.GLOVES, null);
        put("Zombie Gloves", Slot.GLOVES, null);
        put("Arcane Helmet", Slot.HELMET, null);
        put("Archer Cape", Slot.HELMET, null);
        put("Archer Hat", Slot.HELMET, null);
        put("Blessed Tiara", Slot.HELMET, null);
        put("Celestial Helmet", Slot.HELMET, null);
        put("Chill Cape", Slot.HELMET, null);
        put("Cultist Helmet", Slot.HELMET, null);
        put("Dread Helm", Slot.HELMET, null);
        put("Druid Hat", Slot.HELMET, null);
        put("Druidic Cape", Slot.HELMET, null);
        put("Elven Helmet", Slot.HELMET, null);
        put("Eternal Cape", Slot.HELMET, null);
        put("Exceptional Helmet", Slot.HELMET, null);
        put("Frost Helmet", Slot.HELMET, null);
        put("Glacial Tiara", Slot.HELMET, null);
        put("Ice Helmet", Slot.HELMET, null);
        put("Infernal Cape", Slot.HELMET, null);
        put("Knight Helmet", Slot.HELMET, null);
        put("Leather Cape", Slot.HELMET, null);
        put("Mage Hat", Slot.HELMET, null);
        put("Marksman Hat", Slot.HELMET, null);
        put("Peasant Cap", Slot.HELMET, null);
        put("Peasant Cape", Slot.HELMET, null);
        put("Peasant Hat", Slot.HELMET, null);
        put("Round Helmet", Slot.HELMET, null);
        put("Royal Cape", Slot.HELMET, null);
        put("Simple Helmet", Slot.HELMET, null);
        put("Solar Helmet", Slot.HELMET, null);
        put("Soldier Helmet", Slot.HELMET, null);
        put("Sorcerer Cape", Slot.HELMET, null);
        put("Squire Helmet", Slot.HELMET, null);
        put("Straw Hat", Slot.HELMET, null);
        put("Templar Helmet", Slot.HELMET, null);
        put("Tyrant Helmet", Slot.HELMET, null);
        put("Undying Mask", Slot.HELMET, null);
        put("Verdant Helmet", Slot.HELMET, null);
        put("Viking Cape", Slot.HELMET, null);
        put("Viking Hat", Slot.HELMET, null);
        put("Viking Helmet", Slot.HELMET, null);
        put("Viking Horns", Slot.HELMET, null);
        put("Wizard Hat", Slot.HELMET, null);
        put("Zombie Helmet", Slot.HELMET, null);
        put("Arcane Necklace", Slot.NECKLACE, null);
        put("Archer Necklace", Slot.NECKLACE, null);
        put("Arrow Necklace", Slot.NECKLACE, null);
        put("Celestial Necklace", Slot.NECKLACE, null);
        put("Chill Necklace", Slot.NECKLACE, null);
        put("Crystal Necklace", Slot.NECKLACE, null);
        put("Cursed Necklace", Slot.NECKLACE, null);
        put("Dread Necklace", Slot.NECKLACE, null);
        put("Druidic Necklace", Slot.NECKLACE, null);
        put("Feather Necklace", Slot.NECKLACE, null);
        put("Frost Necklace", Slot.NECKLACE, null);
        put("Green Necklace", Slot.NECKLACE, null);
        put("Hawk Necklace", Slot.NECKLACE, null);
        put("Holy Necklace", Slot.NECKLACE, null);
        put("Ice Necklace", Slot.NECKLACE, null);
        put("Iron Necklace", Slot.NECKLACE, null);
        put("Knight Necklace", Slot.NECKLACE, null);
        put("Mystic Necklace", Slot.NECKLACE, null);
        put("Primitive Necklace", Slot.NECKLACE, null);
        put("Royal Necklace", Slot.NECKLACE, null);
        put("Rune Necklace", Slot.NECKLACE, null);
        put("Sacred Necklace", Slot.NECKLACE, null);
        put("Scarlet Necklace", Slot.NECKLACE, null);
        put("Solar Necklace", Slot.NECKLACE, null);
        put("Squire Necklace", Slot.NECKLACE, null);
        put("Templar Necklace", Slot.NECKLACE, null);
        put("Tooth Necklace", Slot.NECKLACE, null);
        put("Undying Necklace", Slot.NECKLACE, null);
        put("Wild Necklace", Slot.NECKLACE, null);
        put("Wooden Necklace", Slot.NECKLACE, null);
        put("Arcane Backpack", Slot.OFFHAND, null);
        put("Archer Quiver", Slot.OFFHAND, null);
        put("Arrow Bundle", Slot.OFFHAND, null);
        put("Bed Roll", Slot.OFFHAND, null);
        put("Celestial Lyre", Slot.OFFHAND, null);
        put("Crimson Backpack", Slot.OFFHAND, null);
        put("Frost Shield", Slot.OFFHAND, null);
        put("Hide Backpack", Slot.OFFHAND, null);
        put("Ice Shield", Slot.OFFHAND, null);
        put("Infernal Tome", Slot.OFFHAND, null);
        put("Kite Shield", Slot.OFFHAND, null);
        put("Knight Shield", Slot.OFFHAND, null);
        put("Mystic Shield", Slot.OFFHAND, null);
        put("Quiver", Slot.OFFHAND, null);
        put("Radiant Shield", Slot.OFFHAND, null);
        put("Round Shield", Slot.OFFHAND, null);
        put("Sacred Book", Slot.OFFHAND, null);
        put("Templar Shield", Slot.OFFHAND, null);
        put("Travel Pack", Slot.OFFHAND, null);
        put("Wild Quiver", Slot.OFFHAND, null);
        put("Arcane Ring", Slot.RING, null);
        put("Archer Ring", Slot.RING, null);
        put("Birch Ring", Slot.RING, null);
        put("Celestial Ring", Slot.RING, null);
        put("Chill Ring", Slot.RING, null);
        put("Crystal Ring", Slot.RING, null);
        put("Cursed Ring", Slot.RING, null);
        put("Dark Ring", Slot.RING, null);
        put("Druidic Ring", Slot.RING, null);
        put("Frost Ring", Slot.RING, null);
        put("Green Ring", Slot.RING, null);
        put("Holy Ring", Slot.RING, null);
        put("Ice Ring", Slot.RING, null);
        put("Iron Ring", Slot.RING, null);
        put("Knight Ring", Slot.RING, null);
        put("Mystic Ring", Slot.RING, null);
        put("Oak Ring", Slot.RING, null);
        put("Royal Ring", Slot.RING, null);
        put("Sacred Ring", Slot.RING, null);
        put("Scarlet Ring", Slot.RING, null);
        put("Solar Ring", Slot.RING, null);
        put("Squire Ring", Slot.RING, null);
        put("Steel Ring", Slot.RING, null);
        put("Templar Ring", Slot.RING, null);
        put("Thief Ring", Slot.RING, null);
        put("Undying Ring", Slot.RING, null);
        put("Viking Ring", Slot.RING, null);
        put("Void Ring", Slot.RING, null);
        put("Wild Ring", Slot.RING, null);
        put("Wooden Ring", Slot.RING, null);
        put("Arcane Bow", Slot.WEAPON, "ranged");
        put("Arcane Dagger", Slot.WEAPON, "melee");
        put("Battle Axe", Slot.WEAPON, "melee");
        put("Blizzard Greatsword", Slot.WEAPON, "melee");
        put("Bow", Slot.WEAPON, "ranged");
        put("Celestial Lightning", Slot.WEAPON, "ranged");
        put("Crude Dagger", Slot.WEAPON, "melee");
        put("Divine Mace", Slot.WEAPON, "melee");
        put("Dread Dagger", Slot.WEAPON, "melee");
        put("Druidic Crossbow", Slot.WEAPON, "ranged");
        put("Druidic Sword", Slot.WEAPON, "melee");
        put("Eternal Crossbow", Slot.WEAPON, "ranged");
        put("Flame Staff", Slot.WEAPON, "ranged");
        put("Frost Bow", Slot.WEAPON, "ranged");
        put("Frost Greataxe", Slot.WEAPON, "melee");
        put("Glimmer Axe", Slot.WEAPON, "melee");
        put("Great Axe", Slot.WEAPON, "melee");
        put("Holy Greatsword", Slot.WEAPON, "melee");
        put("Ice Dagger", Slot.WEAPON, "melee");
        put("Ice Javelin", Slot.WEAPON, "ranged");
        put("Ice Staff", Slot.WEAPON, "ranged");
        put("Infernal Greatsword", Slot.WEAPON, "melee");
        put("Iron Sword", Slot.WEAPON, "melee");
        put("Javelin", Slot.WEAPON, "ranged");
        put("Knight Crossbow", Slot.WEAPON, "ranged");
        put("Knight Javelin", Slot.WEAPON, "ranged");
        put("Knight Sword", Slot.WEAPON, "melee");
        put("Longbow", Slot.WEAPON, "ranged");
        put("Mace", Slot.WEAPON, "melee");
        put("Mystic Kunai", Slot.WEAPON, "ranged");
        put("Mystic Sword", Slot.WEAPON, "melee");
        put("Pitchfork", Slot.WEAPON, "melee");
        put("Primitive Bow", Slot.WEAPON, "ranged");
        put("Radiant Staff", Slot.WEAPON, "ranged");
        put("Royal Sword", Slot.WEAPON, "melee");
        put("Sacred Spear", Slot.WEAPON, "ranged");
        put("Sacred Sword", Slot.WEAPON, "melee");
        put("Sickle", Slot.WEAPON, "melee");
        put("Sling", Slot.WEAPON, "ranged");
        put("Solar Greataxe", Slot.WEAPON, "melee");
        put("Soldier Bow", Slot.WEAPON, "ranged");
        put("Soldier Daggers", Slot.WEAPON, "melee");
        put("Soldier Sword", Slot.WEAPON, "melee");
        put("Squire Crossbow", Slot.WEAPON, "ranged");
        put("Squire Javelin", Slot.WEAPON, "ranged");
        put("Squire Sword", Slot.WEAPON, "melee");
        put("Throwing Stick", Slot.WEAPON, "ranged");
        put("Twin Dagger", Slot.WEAPON, "melee");
        put("Tyrant Staff", Slot.WEAPON, "ranged");
        put("Undying Bow", Slot.WEAPON, "ranged");
        put("Viking Bow", Slot.WEAPON, "ranged");
        put("Viking Spear", Slot.WEAPON, "ranged");
        put("Void Javelin", Slot.WEAPON, "ranged");
        put("Void Scythe", Slot.WEAPON, "melee");
        put("Wild Axe", Slot.WEAPON, "melee");
        put("Wild Staff", Slot.WEAPON, "ranged");
        put("Wizard Staff", Slot.WEAPON, "ranged");
        put("Wood Axe", Slot.WEAPON, "melee");
        put("Wooden Sword", Slot.WEAPON, "melee");
        put("Blaze", Slot.WINGS, null);
        put("Celestial", Slot.WINGS, null);
        put("Dove", Slot.WINGS, null);
        put("Eternal", Slot.WINGS, null);
        put("Fiend", Slot.WINGS, null);
        put("Fledgling", Slot.WINGS, null);
        put("Green Dragon", Slot.WINGS, null);
        put("Hawk", Slot.WINGS, null);
        put("Onyx", Slot.WINGS, null);
        put("Wyrmling", Slot.WINGS, null);
    }
}
