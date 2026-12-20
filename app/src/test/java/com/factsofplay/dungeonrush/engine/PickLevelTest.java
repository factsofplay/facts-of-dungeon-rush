package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * A Pick One card's level against its main stat (issue #30). Every item here is one the reports up to issue #30 read:
 * its name, rarity, main stat and level as read, and the level its badge showed.
 */
public class PickLevelTest {
    static Item item(String name, String rarity, double damage, double health, int level) {
        Item it = new Item();
        it.name = name;
        it.rarity = rarity;
        it.flatDamage = damage;
        it.flatHealth = health;
        it.level = level;
        it.weaponType = Item.tagType(PickParser.normalize(name));
        return it;
    }

    static int settled(Item it) {
        ItemMath.settleLevel(it);
        return it.level;
    }

    @Test
    public void aLevelThatFitsTheMainStatStays() {
        assertTrue(ItemMath.levelFits(item("Undying Bow [Range]", "Immortal", 73150, 0, 3)));
        assertTrue(ItemMath.levelFits(item("Void Scythe [Melee]", "Immortal", 96750, 0, 5)));
        assertTrue(ItemMath.levelFits(item("Undying Mask", "Immortal", 0, 1080000, 93)));
        assertTrue(ItemMath.levelFits(item("[EXP] Scarlet Necklace", "Immortal", 0, 236000, 12)));
        assertTrue(ItemMath.levelFits(item("Holy Ring", "Divine", 192580, 0, 1)));
        // the screen's 3 digits cover two levels here: either fits
        assertTrue(ItemMath.levelFits(item("Dread Helm", "Immortal", 0, 1060000, 90)));
        assertTrue(ItemMath.levelFits(item("Dread Helm", "Immortal", 0, 1060000, 91)));
        assertEquals(3, settled(item("Undying Bow [Range]", "Immortal", 73150, 0, 3)));
        // nothing to check against: no rarity of the table, no main stat
        assertTrue(ItemMath.levelFits(item("Undying Bow [Range]", "", 73150, 0, 0)));
        assertTrue(ItemMath.levelFits(item("Undying Bow [Range]", "Immortal", 0, 0, 0)));
    }

    @Test
    public void aDigitOfTheBowsPictureAfterTheLevelIsDropped() {
        // "Lvl 3" read as 35 (the audit of 1797763525489), 5 as 55 and 57, 6 as 65, 7 as 75, 4 as 45, 3 as 33
        assertFalse(ItemMath.levelFits(item("Undying Bow [Range]", "Immortal", 73150, 0, 35)));
        assertEquals(3, settled(item("Undying Bow [Range]", "Immortal", 73150, 0, 35)));
        assertEquals(5, settled(item("Undying Bow [Range]", "Immortal", 75250, 0, 55)));
        assertEquals(5, settled(item("Undying Bow [Range]", "Immortal", 75250, 0, 57)));
        assertEquals(6, settled(item("Undying Bow [Range]", "Immortal", 76300, 0, 65)));
        assertEquals(7, settled(item("Undying Bow [Range]", "Immortal", 77350, 0, 75)));
        assertEquals(4, settled(item("Undying Bow [Range]", "Immortal", 74200, 0, 45)));
        assertEquals(3, settled(item("Undying Bow [Range]", "Immortal", 73150, 0, 33)));
        // the l read as a 1 before the level: of the two levels the value allows, the one read
        assertEquals(87, settled(item("[EXP] Dread Helm", "Immortal", 0, 1040000, 187)));
        assertEquals(88, settled(item("[EXP] Dread Helm", "Immortal", 0, 1040000, 188)));
    }

    @Test
    public void aLevelNotReadIsTheOneTheMainStatAllows() {
        assertEquals(5, settled(item("Void Scythe [Melee]", "Immortal", 96750, 0, 0)));
        assertEquals(6, settled(item("Tyrant Staff [Range]", "Immortal", 76300, 0, 0)));
        assertEquals(1, settled(item("Holy Ring", "Divine", 192580, 0, 0)));
    }

    @Test
    public void aLevelTheMainStatCannotSettleStaysAndDoesNotFit() {
        // 1.06M is level 90 or 91 of this helmet: not sure which
        Item helm = item("Dread Helm", "Immortal", 0, 1060000, 0);
        assertEquals(0, settled(helm));
        assertFalse(ItemMath.levelFits(helm));
        // the mask of issue #30 as the screen shows it: 1.08M is level 93 or 94, so an unread level stays unread
        Item mask = item("Undying Mask", "Immortal", 0, 1080000, 0);
        assertEquals(0, settled(mask));
        assertFalse(ItemMath.levelFits(mask));
        // 97 has no digits of 90 or 91 in it
        assertEquals(97, settled(item("Dread Helm", "Immortal", 0, 1060000, 97)));
        // no slot from the name: checked against every slot with that main stat, never settled
        Item unnamed = item("Qwfp Zxcv", "Immortal", 73150, 0, 35);
        assertFalse(ItemMath.levelFits(unnamed));
        assertEquals(35, settled(unnamed));
        assertTrue("a ring's or gloves' value", ItemMath.levelFits(item("Qwfp Zxcv", "Immortal", 62700, 0, 3)));
        // a name of a slot without that main stat (a helmet's name over a damage line): as without a slot
        Item odd = item("Dread Helm", "Immortal", 62700, 0, 35);
        assertTrue(ItemMath.levelFits(item("Dread Helm", "Immortal", 62700, 0, 3)));
        assertEquals(35, settled(odd));
    }

    static List<PickParser.Box> card(int x, String... rows) {
        List<PickParser.Box> out = new ArrayList<>();
        int y = 940;
        for (String r : rows) {
            out.add(new PickParser.Box(r, x - 100, y, x + 100, y + 36));
            y += 60;
        }
        return out;
    }

    /** A Pick One as its words: the headers, each card's rows, the Choose buttons. */
    static List<PickParser.Box> pick(String rightLevel) {
        List<PickParser.Box> b = new ArrayList<>();
        b.add(new PickParser.Box("Equipped", 240, 860, 420, 895));
        b.add(new PickParser.Box("Found", 870, 860, 1000, 895));
        b.addAll(card(330, "Immortal", "Lvl 4", "Void Javelin [Range]", "Damage 74.20K", "+9.04% Critical Chance",
                "+25.63% Attack Speed", "+83.48% Critical Damage"));
        b.addAll(card(935, "Immortal", rightLevel, "Undying Bow [Range]", "Damage 73.15K", "+3.29% Health Regen",
                "+11.65% Lifesteal", "-2.34% Companion Cooldown"));
        b.add(new PickParser.Box("Choose", 240, 1880, 440, 1930));
        b.add(new PickParser.Box("Choose", 845, 1880, 1035, 1930));
        return b;
    }

    @Test
    public void thePickOneParserSettlesTheLevelForEveryReading() {
        assertEquals(3, PickParser.parse(pick("Lvl 3")).right.level);
        assertEquals(3, PickParser.parse(pick("Lvl 35")).right.level);
        assertEquals(3, PickParser.parse(pick("Lvl")).right.level);
        assertEquals(4, PickParser.parse(pick("Lvl 35")).left.level);
        // the two readings of the audit of 1797763525489 agree now
        assertEquals("", PickOneRead.compare(pick("Lvl 35"), pick("Lvl 3")));
    }

    @Test
    public void aCardReadWhoseLevelCannotBeSettledFallsBack() {
        List<PaddleOcr.Line> lines = new ArrayList<>();
        for (PickParser.Box b : pick("Lvl 3"))
            lines.add(new PaddleOcr.Line(b.text, 0.99f, b.text.length(), new float[]{b.l, b.t, b.r, b.t, b.r, b.b, b.l, b.b}));
        assertNull(PickOneRead.unsure(OcrWords.boxes(lines), lines));
        // a main stat no level of the bow gives (73.70K, between level 3 and 4): no level of 34's digits settles it
        List<PaddleOcr.Line> two = new ArrayList<>(lines);
        for (int i = 0; i < two.size(); i++) {
            PaddleOcr.Line l = two.get(i);
            if (l.text.equals("Lvl 3")) two.set(i, new PaddleOcr.Line("Lvl 34", 0.99f, 6, l.quad));
            if (l.text.equals("Damage 73.15K") && l.quad[0] > 600) two.set(i, new PaddleOcr.Line("Damage 73.70K", 0.99f, 13, l.quad));
        }
        assertEquals("right card level does not fit the main stat", PickOneRead.unsure(OcrWords.boxes(two), two));
    }
}
