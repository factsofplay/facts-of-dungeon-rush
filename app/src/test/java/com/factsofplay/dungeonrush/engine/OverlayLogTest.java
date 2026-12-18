package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The journal's lines for what the overlay shows and for the frame gate's classes (issue #20). */
public class OverlayLogTest {

    @Test
    public void drawnChangedAndRemovedEachWriteOneLine() {
        OverlayLog o = new OverlayLog();
        assertEquals("Overlay: PvP list drawn: 5 tags: 1 %, 4 ?", o.set("PvP list", OverlayLog.tags(1, 4), null, 1000));
        assertEquals(1000, o.drawnAt("PvP list"));
        assertEquals("Overlay: PvP list changed: 5 tags: 2 %, 3 ?", o.set("PvP list", OverlayLog.tags(2, 3), null, 2000));
        assertEquals("drawn, not changed, sets the time", 1000, o.drawnAt("PvP list"));
        assertEquals("Overlay: PvP list removed (the fight screen)", o.set("PvP list", null, "the fight screen", 3000));
        assertEquals("Overlay: Pick One removed", pickOneShownThenGone(o));
    }

    private static String pickOneShownThenGone(OverlayLog o) {
        o.set("Pick One", "verdict", null, 0);
        return o.set("Pick One", null, null, 1);
    }

    @Test
    public void aSteadyOverlayWritesNothing() {
        OverlayLog o = new OverlayLog();
        o.set("PvP list", OverlayLog.tags(0, 5), null, 0);
        for (int i = 1; i < 50; i++) assertNull(o.set("PvP list", OverlayLog.tags(0, 5), null, i));
        assertNull("nothing shown, nothing removed", o.set("PvP profile", null, "a profile opened", 60));
        assertNull(OverlayLog.tags(0, 0));
        assertEquals("1 tag: 1 %, 0 ?", OverlayLog.tags(1, 0));
        assertEquals(-1, o.drawnAt("Mastery star"));
    }

    @Test
    public void theFrameClassIsWrittenWhenItChanges() {
        OverlayLog o = new OverlayLog();
        assertEquals("Frame gate: read, idle (another screen)", o.frame("read, idle", "another screen"));
        assertNull(o.frame("read, idle", "safety"));
        assertEquals("Frame gate: read, idle -> read, screen (small popup)", o.frame("read, screen", "small popup"));
        assertEquals("Frame gate: read, screen -> kept idle screen (frame gate HOME)", o.frame("kept idle screen", "frame gate HOME"));
        assertEquals("Frame gate: kept idle screen -> read, every", o.frame("read, every", ""));
    }

    @Test
    public void whyTheListsTagsWent() {
        assertEquals("the fight screen", OverlayLog.listGone(true, "a read frame", false));
        assertEquals("2 frames without the list, the last one the kept idle screen's lines (frame gate HOME): the list's title read, no row",
                OverlayLog.listGone(false, "the kept idle screen's lines (frame gate HOME)", true));
        assertEquals("2 frames without the list, the last one a read frame", OverlayLog.listGone(false, "a read frame", false));
    }

    @Test
    public void theFrameIsKeptWhenTheListMayStillBeOnScreen() {
        // its title still read: kept, whatever the source
        assertTrue(OverlayLog.keepFrame(true, false, -1, 50_000));
        // the kept idle screen took the tags off soon after they were drawn
        assertTrue(OverlayLog.keepFrame(false, true, 40_000, 40_000 + OverlayLog.SHOT_AFTER_DRAW_MS));
        assertFalse(OverlayLog.keepFrame(false, true, 40_000, 40_001 + OverlayLog.SHOT_AFTER_DRAW_MS));
        // a read frame of another screen: the list closed, nothing to keep
        assertFalse(OverlayLog.keepFrame(false, false, 40_000, 41_000));
        assertFalse(OverlayLog.keepFrame(false, true, -1, 41_000));
    }
}
