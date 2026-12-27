package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** The Mastery tab of 2026-11-21 (05840a38): its 10 tiles by place, and the suggestion. */
public class MasteryGridTest {
    static void check(List<PickParser.Box> boxes) {
        MasteryGrid.Result r = MasteryGrid.parse(boxes, 1182);
        assertNotNull(r);
        int[] want = {4, 1, 1, 2, 6, 3, 4, 1, 6, 4};   // in the grid's order, as on the screenshot
        assertEquals(10, r.tiles.size());
        for (MasteryGrid.Tile t : r.tiles) assertEquals(MasteryGrid.NAMES[t.index], want[t.index], t.level);
        // per gem: Offline Earning Rate 1.30 -> 1.35 (+3.8%, 120) beats Summon Capacity 37 -> 38 pets (+2.7%, 120),
        // Max Pickaxe 33 -> 34 (+3.0%, 160) and Max Offline Time 6.4 -> 6.8 h of 19.4 (+2.1%, 120)
        assertEquals(8, r.suggested.index);
        assertEquals(0.0385, r.gain, 0.001);
        assertEquals(120, r.cost);
    }

    @Test
    public void theGrid() {
        check(Fixtures.boxes("05840a38"));
        check(Fixtures.words("05840a38"));
    }

    /** An older screenshot scrolled to the top (80482cda): three full rows, the 10th out of sight. */
    @Test
    public void scrolledToTheTop() {
        for (List<PickParser.Box> boxes : java.util.Arrays.asList(Fixtures.boxes("80482cda"), Fixtures.words("80482cda"))) {
            MasteryGrid.Result r = MasteryGrid.parse(boxes, 1182);
            int[] want = {4, 1, 1, 1, 4, 3, 4, 1, 5};   // "Lv13" is the Max Pickaxe's "Lvl 3"
            assertEquals(9, r.tiles.size());
            for (MasteryGrid.Tile t : r.tiles) assertEquals(MasteryGrid.NAMES[t.index], want[t.index], t.level);
            // Summon Capacity Lvl 1: 36 -> 37 pets (+2.8%) for 60 gems
            assertEquals(3, r.suggested.index);
        }
    }

    /** Issue #43 (2026-12-26): at the top with Summon Capacity maxed, "MAX" in place of its "Lvl N". */
    @Test
    public void scrolledToTheTopWithOneMaxed() {
        MasteryGrid.Result r = MasteryGrid.parse(Fixtures.boxes("mastery_top_one_maxed"), 1272);
        int[] want = {7, 1, 1, 5, 8, 6, 4, 1, 13};
        assertEquals(r.note, 9, r.tiles.size());
        for (MasteryGrid.Tile t : r.tiles) assertEquals(MasteryGrid.NAMES[t.index], want[t.index], t.level);
        // the same star as at the bottom: Max Pickaxes, +5.6% for 300 gems
        assertEquals(5, r.suggested.index);
        assertEquals(0.056, r.gain, 0.001);
        assertEquals(300, r.cost);
    }

    /** The last tile alone at its max still marks the bottom row. */
    @Test
    public void theLastOneMaxed() {
        List<PickParser.Box> b = new java.util.ArrayList<>(Fixtures.boxes("05840a38"));
        PickParser.Box last = null;
        for (PickParser.Box x : b) if (x.text.startsWith("Lv") && (last == null || x.t > last.t)) last = x;
        b.set(b.indexOf(last), new PickParser.Box("MAX", last.l, last.t, last.r, last.b));
        MasteryGrid.Result r = MasteryGrid.parse(b, 1182);
        assertEquals(10, r.tiles.size());
        for (MasteryGrid.Tile t : r.tiles) if (t.index == 9) assertEquals(20, t.level);
        assertEquals(8, r.suggested.index);
    }

    /** A row in the middle not read: the rows above it are not taken for the next ones (no star on a wrong tile). */
    @Test
    public void aRowInBetweenNotRead() {
        List<PickParser.Box> b = new java.util.ArrayList<>(Fixtures.boxes("05840a38"));
        b.removeIf(x -> x.text.startsWith("Lv") && Math.abs(x.t - 1288) < 40);
        MasteryGrid.Result r = MasteryGrid.parse(b, 1182);
        assertNull(r.suggested);
        assertTrue(r.tiles.isEmpty());
    }

    /**
     * 2026-12-26, 19:40: the popup of Extended EXP Boost opening, its words read one by one and the grid's lower rows
     * gone. It "extends" and does not "increase", and its "Lvl 1" was taken for the last tile: a star on a wrong one.
     */
    @Test
    public void notUnderAPopupThatExtends() {
        assertNull(MasteryGrid.parse(Fixtures.boxes("mastery_popup_extends"), 1272));
    }

    @Test
    public void notUnderAPopup() {
        assertNull(MasteryGrid.parse(Fixtures.boxes("0f238afb"), 1182));
        assertNull(MasteryGrid.parse(Fixtures.words("0f238afb"), 1182));
    }

    @Test
    public void nextInLineWhenTheFirstIsMaxed() {
        List<PickParser.Box> b = new java.util.ArrayList<>(Fixtures.boxes("05840a38"));
        // Offline Earning Rate at its max (19): Summon Capacity is next; that one maxed too: Max Pickaxe (+3.0% / 160
        // beats Max Offline Time +2.1% / 120)
        for (int i = 0; i < b.size(); i++) {
            PickParser.Box x = b.get(i);
            if (x.t == 1288 && x.l > 800) b.set(i, new PickParser.Box("Lvl 19", x.l, x.t, x.r, x.b));
        }
        assertEquals(3, MasteryGrid.parse(b, 1182).suggested.index);
        for (int i = 0; i < b.size(); i++) {
            PickParser.Box x = b.get(i);
            if (x.t == 879 && x.l < 300) b.set(i, new PickParser.Box("Lvl 5", x.l, x.t, x.r, x.b));
        }
        assertEquals(5, MasteryGrid.parse(b, 1182).suggested.index);
    }

    /**
     * The maintainer's tab and every mastery's popup of 2026-11-29 (528314c0 the grid at the bottom, 79a9e30a at the top): the
     * popups show "value now > next" and the gem cost, which must be what the tables hold at those levels.
     */
    @Test
    public void tablesMatchThePopupsOf20261129() {
        int[] want = {5, 1, 1, 3, 6, 3, 4, 1, 9, 4};
        for (String id : new String[]{"528314c0", "79a9e30a"}) {
            MasteryGrid.Result r = MasteryGrid.parse(Fixtures.boxes(id), 1182);
            assertNotNull(id, r);
            assertEquals(id, id.equals("528314c0") ? 10 : 9, r.tiles.size());
            for (MasteryGrid.Tile t : r.tiles) assertEquals(MasteryGrid.NAMES[t.index], want[t.index], t.level);
            assertEquals(8, r.suggested.index);   // Offline Earning Rate x1.50 > x1.60 for 250
            assertEquals(250, r.cost);
        }
        // Summon Capacity +3 > +4 (160), Max Offline Time x1.60 > x1.70 (120), Max Pickaxes +3 > +4 (160),
        // Offline Earning Rate x1.50 > x1.60 (250)
        assertEquals(3, MasteryGrid.value(MasteryGrid.SUMMON, 3, 0), 0);
        assertEquals(4, MasteryGrid.value(MasteryGrid.SUMMON, 4, 0), 0);
        assertEquals(160, MasteryGrid.next(3, 3)[1], 0);
        assertEquals(1.6, MasteryGrid.value(MasteryGrid.OFFLINE_TIME, 6, 1), 1e-9);
        assertEquals(1.7, MasteryGrid.value(MasteryGrid.OFFLINE_TIME, 7, 1), 1e-9);
        assertEquals(120, MasteryGrid.next(4, 6)[1], 0);
        assertEquals(3, MasteryGrid.value(MasteryGrid.PICKAXE, 3, 0), 0);
        assertEquals(4, MasteryGrid.value(MasteryGrid.PICKAXE, 4, 0), 0);
        assertEquals(160, MasteryGrid.next(5, 3)[1], 0);
        assertEquals(1.5, MasteryGrid.value(MasteryGrid.OFFLINE_RATE, 9, 1), 1e-9);
        assertEquals(1.6, MasteryGrid.value(MasteryGrid.OFFLINE_RATE, 10, 1), 1e-9);
        assertEquals(250, MasteryGrid.next(8, 9)[1], 0);
        // no star under a popup, the movement one over the scrolled grid included
        for (String id : new String[]{"1839dceb", "fa4f3720", "f183c4f4", "f88940b7", "1dff92c6", "7514a673", "187f0c00",
                "64e67598", "92d61b8d", "12b31f12"})
            assertNull(id, MasteryGrid.parse(Fixtures.boxes(id), 1182));
    }
}
