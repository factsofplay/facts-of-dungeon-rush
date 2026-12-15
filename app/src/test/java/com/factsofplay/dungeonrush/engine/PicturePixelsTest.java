package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The item picture in another player's item popup, found in the pixels of a painted popup: up from its level label
 * to the popup's flat background, or, when no label was read, left of the popup's text under the rarity word.
 */
public class PicturePixelsTest {
    static final int POPUP = 0x2E2C2D;
    static final int ART = TestCanvas.rgb(200, 110, 60);

    @Before
    @After
    public void noScreenSize() {
        Ui.screen(0, 0);
    }

    @Test
    public void upFromTheLevelLabel() {
        TestCanvas c = new TestCanvas(1182, 2576, POPUP);
        c.rect(230, 1290, 370, 1447, ART);   // the picture, the label inside at its bottom
        List<PickParser.Box> boxes = Arrays.asList(new PickParser.Box("Lvl 14", 250, 1449, 350, 1489));
        assertArrayEquals(new float[]{370, 1290, 140}, OtherItemParser.pictureCorner(boxes, 1182, c.pixels()), 0.5f);
        // without pixels: the cloak popup's size right above the label
        float size = Ui.w(0.127, 1182);
        assertArrayEquals(new float[]{300 + size / 2, 1449 - 1.07f * size, size}, OtherItemParser.pictureCorner(boxes, 1182), 0.01f);
    }

    @Test
    public void leftOfTheTextWithoutALabel() {
        TestCanvas c = new TestCanvas(1182, 2576, POPUP);
        c.rect(400, 1360, 560, 1600, ART);
        List<PickParser.Box> boxes = Arrays.asList(new PickParser.Box("Legendary", 150, 1300, 350, 1340),
                new PickParser.Box("+12.00% Damage", 600, 1400, 900, 1440));
        assertArrayEquals(new float[]{560, 1360, 160}, OtherItemParser.pictureCorner(boxes, 1182, c.pixels()), 0.5f);
        // an empty popup: no picture, and without a label no guess either
        assertNull(OtherItemParser.pictureCorner(boxes, 1182, new TestCanvas(1182, 2576, POPUP).pixels()));
        assertNull(OtherItemParser.pictureCorner(boxes, 0, c.pixels()));
    }
}
