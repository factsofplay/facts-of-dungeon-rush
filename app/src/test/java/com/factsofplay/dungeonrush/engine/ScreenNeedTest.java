package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Every screen a handler reads must ask for more than the idle pace (FrameGate), or its changes would be read late. */
public class ScreenNeedTest {
    private static FrameGate.Need of(List<PickParser.Box> b) {
        int w = 0, h = 0;
        for (PickParser.Box x : b) { w = Math.max(w, x.r); h = Math.max(h, x.b); }
        int sw = w > 1182 ? 1272 : 1182, sh = sw == 1272 ? 2772 : 2576;
        Ui.screen(sw, sh);
        return ScreenNeed.of(b, sw, sh);
    }

    @Test
    public void everyScreenAHandlerReadsIsKnown() {
        List<String> idle = new ArrayList<>();
        int n = 0;
        for (String l : Fixtures.lines("ocr/expected_all.tsv")) {
            String[] p = l.split("\t");
            // an item popup cut out of a profile (no buttons) belongs to no handler; the XP bar is read on the battle screen
            if (p[1].equals("-") || p[1].startsWith("FORGE") || p[1].startsWith("HISITEM") || p[1].startsWith("HISPET")) continue;
            n++;
            if (of(Fixtures.boxes(p[0])) == FrameGate.Need.IDLE) idle.add(l);
        }
        assertTrue("screens " + n, n > 100);
        assertEquals(String.join("\n", idle), 0, idle.size());
    }

    @Test
    public void aPickOneReadInPartIsReadAgain() {
        List<PickParser.Box> b = new ArrayList<>(Fixtures.boxes("07fc5150"));
        assertEquals(FrameGate.Need.SCREEN, of(b));
        b.removeIf(x -> x.text.contains("Gloves"));
        assertNull(PickParser.parse(b));
        assertEquals(FrameGate.Need.EVERY, of(b));
    }

    @Test
    public void theCardsHoldTheirTextAndNotTheGapBetween() {
        List<PickParser.Box> b = Fixtures.boxes("07fc5150");
        int[][] c = ScreenNeed.cards(b, 1182, 2576);
        PickParser.Pick p = PickParser.parse(b);
        assertTrue(c[0][0] <= p.leftHeader.l && c[0][1] <= p.leftHeader.t && c[0][3] >= p.leftChoose.b);
        assertTrue(c[0][2] <= c[1][0]);
        assertNull(ScreenNeed.cards(new ArrayList<>(), 1182, 2576));
    }

    @Test
    public void theRarityWarningIsReadAtTheOldPace() {
        List<PickParser.Box> b = new ArrayList<>();
        b.add(new PickParser.Box("Confirm", 300, 1500, 500, 1550));
        assertEquals(FrameGate.Need.EVERY, of(b));
        assertEquals(FrameGate.Need.IDLE, of(new ArrayList<>()));
    }
}
