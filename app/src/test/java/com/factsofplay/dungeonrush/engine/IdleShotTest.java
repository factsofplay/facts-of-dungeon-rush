package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Issue #32: a whole read in auto-pick that found an idle screen keeps its frame, one in 5 minutes at most. */
public class IdleShotTest {
    @Test
    public void oneIdleFrameInFiveMinutesWithAutoPick() {
        IdleShot s = new IdleShot();
        assertNull("auto-pick off", s.why(0, false, FrameGate.Need.IDLE, true, "another screen"));
        assertNull("a screen the app reads", s.why(0, true, FrameGate.Need.SCREEN, true, "another screen"));
        assertNull("read in parts", s.why(0, true, FrameGate.Need.IDLE, false, "small change"));
        String why = s.why(1000, true, FrameGate.Need.IDLE, true, "another screen; home off >35%");
        assertNotNull(why);
        assertTrue(why, why.contains("another screen; home off >35%"));
        assertNull(s.why(1000 + IdleShot.GAP_MS - 1, true, FrameGate.Need.IDLE, true, "another screen"));
        assertNotNull(s.why(1000 + IdleShot.GAP_MS, true, FrameGate.Need.IDLE, true, "another screen"));
    }
}
