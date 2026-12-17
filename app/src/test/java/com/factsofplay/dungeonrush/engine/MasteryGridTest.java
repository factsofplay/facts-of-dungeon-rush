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
