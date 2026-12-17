package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * The runes owned but not on (2026-12-06 12:08, every rune taken off: the advice said "already the best" because it
 * only knew the ones on). Positions as on the maintainer's screenshot (1182 wide): the owned panel's tiles "Lvl 1, Lvl 1, Lvl 2,
 * Lvl 3, Lvl 3" and "Lvl 8, Lvl 8"; the slots' own labels and the summon level are not owned runes.
 */
public class EnchantOwnedTest {

    static PickParser.Box box(String t, int cx, int cy) {
        return new PickParser.Box(t, cx - 60, cy - 22, cx + 60, cy + 22);
    }

    static List<PickParser.Box> screen() {
        List<PickParser.Box> b = new ArrayList<>();
        b.add(box("Enchantment", 594, 362));
        b.add(box("LvI 6", 210, 663));          // a slot's label, not owned
        b.add(box("Lvl 1", 189, 1138));
        b.add(box("LvI1", 390, 1138));
        b.add(box("Lvl 2", 591, 1138));
        b.add(box("Lvl", 775, 1138));           // read as two boxes
        b.add(box("3", 835, 1138));
        b.add(box("Lvl 3", 993, 1138));
        b.add(box("Lvl 8", 189, 1338));
        b.add(box("LvI 8", 390, 1338));
        b.add(box("Lvl 9", 92, 2039));          // the summon level
        b.add(box("Quick Equip", 323, 1792));
        return b;
    }

    @Test
    public void ownedRunesAreRead() {
        assertEquals("[8, 8, 3, 3, 2, 1, 1]", EnchantParser.owned(screen()).toString());
    }

    /** The same screen's pixels: ML Kit read one "Lvl" label of five on the maintainer's phone, the tiles' colours read all. */
    @Test
    public void ownedRunesFromTheirColours() throws Exception {
        List<PickParser.Box> b = new ArrayList<>();
        b.add(box("Enchantment", 594, 362));
        BadgeSampler.Pixels img = TestImage.load("img/enchant_owned_20261206.png");
        assertEquals("[8, 8, 3, 3, 2, 1, 1]", BadgeSampler.owned(b, img).toString());
    }

    @Test
    public void allOffIsNotTheBest() {
        RefSet.stored = java.util.Collections::emptyList;
        Build b = OwnCheckTest.build(true);
        Map<Slot, Integer> off = new EnumMap<>(Slot.class);
        for (Slot s : Slot.values()) {
            off.put(s, 0);
            b.runes.put(s, 0);
        }
        RuneAdvice.Result r = RuneAdvice.best(b, off, EnchantParser.owned(screen()), 1, null);
        assertTrue(r.describe(), r.change());
        List<Integer> on = new ArrayList<>(r.best.values());
        on.sort(java.util.Collections.reverseOrder());
        assertEquals("seven owned runes and one empty slot", "[8, 8, 3, 3, 2, 1, 1, 0]", on.toString());
    }
}
