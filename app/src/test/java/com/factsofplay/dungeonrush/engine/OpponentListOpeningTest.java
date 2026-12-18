package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Issue #20: after a won fight the game shows a new "Choose an Opponent" list and its chance tags stayed away. A list
 * frame read before its rows were readable counted as an idle screen; read twice it became the screen to come back to
 * (FrameGate HOME), whose lines, without the rows, then took the tags off the list still on screen.
 */
public class OpponentListOpeningTest {

    /** The popup's title and ticket line, the rows not read yet (they come in with the popup). */
    static List<PickParser.Box> listWithoutRows() {
        List<PickParser.Box> all = Fixtures.boxes("challenge_oppm_3_01g"), out = new ArrayList<>();
        int titleB = 0;
        for (PickParser.Box b : all) if (b.norm().contains("opponent")) titleB = b.b;
        for (PickParser.Box b : all) if (b.t <= titleB + 120) out.add(b);
        return out;
    }

    @Test
    public void aListWhoseRowsAreNotReadYetIsReadAgain() {
        List<PickParser.Box> boxes = listWithoutRows();
        assertTrue(ChallengeParser.isChallengeScreen(boxes));
        assertTrue(ChallengeParser.parse(boxes, 1272).isEmpty());
        // not an idle screen: an idle screen read twice becomes the one to come back to
        assertEquals(FrameGate.Need.EVERY, ScreenNeed.of(boxes, 1272, 2772));
    }

    /** The one-time tip under the list says "opponent" too: the rows are still between the title and it. */
    @Test
    public void theTipUnderTheListLeavesTheRows() {
        List<PickParser.Box> boxes = new ArrayList<>(Fixtures.boxes("challenge_oppm_3_01g"));
        int y = 2230, x = 165;
        for (String w : "Tip: your chance against each opponent; the star".split(" ")) {
            boxes.add(new PickParser.Box(w, x, y, x + 20 * w.length(), y + 33));
            x += 20 * w.length() + 12;
        }
        List<ChallengeParser.Row> rows = ChallengeParser.parse(boxes, 1272);
        assertNotNull(rows);
        assertEquals(4, rows.size());
        StringBuilder st = new StringBuilder();
        for (ChallengeParser.Row r : rows) st.append(r.stars);
        assertEquals("4321", st.toString());
    }

    static List<String> words(PaddleOcr.Result r) {
        List<String> t = new ArrayList<>();
        for (PaddleOcr.Line l : r.lines) t.add(l.text);
        return t;
    }

    /**
     * The screen kept for coming back to (keep / back) keeps its own picture: a read in parts of another screen after
     * keep() must not change it, or back() pairs that screen's picture with the kept screen's lines and the next frame
     * is taken as unchanged (the list's lines never came back).
     */
    @Test
    public void theKeptScreenKeepsItsPicture() throws Exception {
        int[][] home = {{50, 100, 250, 140, TrackerTest.RED}};
        int[][] list = {{50, 100, 250, 140, TrackerTest.RED}, {300, 600, 500, 640, TrackerTest.GREEN}};
        int[] runs = new int[1], read = new int[1];
        long[] area = new long[1];
        Tracker t = new Tracker();
        t.read(TrackerTest.frame(home), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        t.keep();
        PaddleOcr.Result r = t.read(TrackerTest.frame(list), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        assertEquals("parts", r.mode);
        assertEquals(Arrays.asList("a", "b"), words(r));

        t.back();
        r = t.read(TrackerTest.frame(list), TrackerTest.W, TrackerTest.H, TrackerTest.CFG, TrackerTest.det(runs, area), TrackerTest.rec(read), TrackerTest.CHARS, null, null);
        assertEquals(Arrays.asList("a", "b"), words(r));
    }
}
