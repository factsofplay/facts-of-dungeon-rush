package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/**
 * My own profile (2026-11-14 23:16, 22.54B) against the stored gear (report 23:13): the wing had been rerolled from
 * +5.15% Ranged to +56.72% Crit Damage without the app seeing it (expected hit 106.66K, real 102.77K).
 */
public class OwnCheckTest {

    static Item it(String name, double dmg, double hp, String rarity, int level, Object... stats) {
        Item i = Item.of(name, dmg, hp).rarity(rarity);
        i.level = level;
        for (int k = 0; k < stats.length; k += 2) i.add((String) stats[k], (Double) stats[k + 1]);
        return i;
    }

    static Build build(boolean wingUpdated) {
        Build b = Build.defaults();
        b.items.clear();
        b.items.put(Slot.WEAPON, it("Ice Javelin [Range]", 22470, 0, "Ancient", 1, Item.ATTACK_SPEED, 12.66, Item.CRIT_DAMAGE, 73.78).weapon("ranged"));
        b.items.put(Slot.HELMET, it("Wizard Hat", 0, 36430, "Mythic", 104, Item.LIFESTEAL, 15.48, Item.RANGED, 12.24));
        b.items.put(Slot.GLOVES, it("Crystal Gloves", 4770, 0, "Mythic", 101, Item.LIFESTEAL, 11.95, Item.ATTACK_SPEED, 39.61));
        b.items.put(Slot.WINGS, wingUpdated
                ? it("Green Dragon", 29310, 97710, "Artifact", 2, Item.LIFESTEAL, 13.14, Item.DOUBLE_HIT, 22.41, Item.CRIT_DAMAGE, 56.72, Item.ATTACK_SPEED, 19.38)
                : it("Green Dragon", 29310, 97710, "Artifact", 2, Item.LIFESTEAL, 13.14, Item.DOUBLE_HIT, 22.41, Item.RANGED, 5.15, Item.ATTACK_SPEED, 19.38));
        b.items.put(Slot.OFFHAND, it("Arcane Backpack", 0, 9630, "Mythic", 1, Item.LIFESTEAL, 15.83, Item.ATTACK_SPEED, 39.65));
        b.items.put(Slot.NECKLACE, it("Crystal Necklace", 0, 6510, "Mythic", 2, Item.DAMAGE, 13.30, Item.DOUBLE_HIT, 35.92));
        b.items.put(Slot.RING, it("Templar Ring", 1480, 0, "Legendary", 98, Item.DOUBLE_HIT, 34.32, Item.ATTACK_SPEED, 24.50));
        b.items.put(Slot.CLOAK, it("Leather Cloak", 0, 0, "Common", 33, Item.DAMAGE, 8.20, Item.HEALTH, 8.20, Item.ATTACK_SPEED, 21.57));
        int[] runes = {5, 5, 3, 6, 3, 2, 1, 1};
        for (int i = 0; i < 8; i++) b.runes.put(ProfileParser.TILE_SLOTS[i], runes[i]);
        return b;
    }

    static ProfileParser.Profile profile() {
        ProfileParser.Profile p = new ProfileParser.Profile();
        p.name = "mloqr";
        p.own = true;
        p.power = 22.54e9;
        int[] rar = {7, 5, 5, 6, 5, 5, 4, 0}, lv = {1, 104, 101, 2, 1, 2, 98, 33}, rn = {5, 5, 3, 6, 3, 2, 1, 1};
        for (int i = 0; i < 8; i++) {
            ProfileParser.Tile t = new ProfileParser.Tile();
            t.rarity = rar[i]; t.levels.add(lv[i]); t.rune = rn[i];
            p.tiles[i] = t;
        }
        p.stats.put(Item.ATTACK_SPEED, 157.37); p.stats.put(Item.CRIT_DAMAGE, 130.50); p.stats.put(Item.LIFESTEAL, 56.40);
        p.stats.put(Item.RANGED, 12.24); p.stats.put(Item.DAMAGE, 13.30); p.stats.put(Item.DOUBLE_HIT, 92.65);
        return p;
    }

    @Test
    public void staleWingIsFound() {
        List<T.Msg> d = OwnCheck.compare(build(false), profile());
        StringBuilder sb = new StringBuilder();
        for (T.Msg m : d) sb.append(m.en()).append('\n');
        String all = sb.toString();
        assertTrue(all, all.contains("Ranged: profile 12.24%, stored gear 17.39% (open the Wing screen)"));
        assertTrue(all, all.contains("Crit Damage: profile 130.50%, stored gear 73.78%"));
        assertTrue(all, all.startsWith("Power: 22.54B on the profile"));
        // the same lines in Turkish, as the user sees them on screen
        StringBuilder tr = new StringBuilder();
        for (T.Msg m : d) tr.append(m.in(T.TR)).append('\n');
        assertTrue(tr.toString(), tr.toString().contains("Ranged: profilde %12.24, kayıtlı ekipmanda %17.39 (kanat ekranını aç)"));
    }

    @Test
    public void updatedWingMatches() {
        List<T.Msg> d = OwnCheck.compare(build(true), profile());
        assertEquals(d.toString(), 0, d.size());
    }
}
