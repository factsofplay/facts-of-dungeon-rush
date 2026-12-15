package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The Auto Loot popup's pixels on a painted screen: the Filter switch's colour, and the tick in a rarity tile's circle
 * where the shares alone fit two sets of ticked rarities. The OCR text of real popups places them.
 */
public class AutoLootPixelsTest {
    static final int DARK = TestCanvas.rgb(20, 20, 24);

    @Before
    @After
    public void noScreenSize() {
        Ui.screen(0, 0);
    }

    static PickParser.Box find(List<PickParser.Box> boxes, String text) {
        for (PickParser.Box b : boxes) if (b.text.equals(text)) return b;
        throw new AssertionError("no box " + text);
    }

    /** The Filter switch: green track = on. */
    static void paintSwitch(TestCanvas c, List<PickParser.Box> boxes, int colour) {
        PickParser.Box f = find(boxes, "Filter");
        int h = f.b - f.t;
        c.rect(f.r + h, f.t, f.r + 8 * h, f.b, colour);
    }

    @Test
    public void filterSwitchOnAndOff() {
        List<PickParser.Box> boxes = Fixtures.boxes("autoloot_exceptional_20261204");
        TestCanvas on = new TestCanvas(1272, 2772, DARK);
        paintSwitch(on, boxes, TestCanvas.rgb(30, 210, 40));
        AutoLootParser.Result r = AutoLootParser.parse(boxes, on.pixels());
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals("keep Immortal (kept 1.00% of drops) · filter on · exceptional 0.76%", r.describe());

        TestCanvas off = new TestCanvas(1272, 2772, DARK);
        paintSwitch(off, boxes, TestCanvas.rgb(150, 150, 150));
        assertEquals(Boolean.FALSE, AutoLootParser.parse(boxes, off.pixels()).filterOn);
        // neither green nor grey: not read
        TestCanvas other = new TestCanvas(1272, 2772, DARK);
        paintSwitch(other, boxes, TestCanvas.rgb(200, 40, 40));
        assertNull(AutoLootParser.parse(boxes, other.pixels()).filterOn);
        assertNull(AutoLootParser.parse(boxes, null).filterOn);
    }

    /**
     * Immortal and Ancient both at 0.32% with 0.32% kept: either could be the ticked one. The white tick in the
     * Immortal tile's circle decides; without a tick anywhere the popup is not read.
     */
    @Test
    public void tickDecidesBetweenEqualShares() {
        List<PickParser.Box> boxes = new ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("autoloot_mlkit_o32"))
            boxes.add(b.text.equals("10.00%") ? new PickParser.Box("0.32%", b.l, b.t, b.r, b.b) : b);
        int w = 1272;
        PickParser.Box immortalShare = find(boxes, "O.32%");
        TestCanvas c = new TestCanvas(w, 2772, DARK);
        int x0 = immortalShare.cx() - (int) (0.141 * w), y0 = immortalShare.cy() - (int) (0.047 * w);
        c.ring(x0, y0, 0, 0.006 * w, 0xFFFFFF);
        AutoLootParser.Result r = AutoLootParser.parse(boxes, c.pixels());
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(java.util.Collections.singleton(ItemMath.tier("Immortal")), r.keepTiers);
        assertEquals("keep Immortal (kept 0.32% of drops) · filter ?", r.describe());

        assertNull(AutoLootParser.parse(boxes, new TestCanvas(w, 2772, DARK).pixels()));
        assertEquals(true, AutoLootParser.lastFailure.startsWith("kept 0.32% matches 2 sets"));
    }
}
