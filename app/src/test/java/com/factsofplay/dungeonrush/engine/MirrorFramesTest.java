package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Issue #23: how often Android composes the screen mirror, estimated from the ages of the frames the looks took. */
public class MirrorFramesTest {
    @Test
    public void saysNothingWithoutLooks() {
        assertEquals("", new MirrorFrames().part());
    }

    @Test
    public void aStillScreenGivesNoNewFrames() {
        MirrorFrames m = new MirrorFrames();
        for (int i = 0; i < 5; i++) m.none();
        assertEquals("; mirror: a new frame at 0 of 5 looks, 0 of them under 50 ms old", m.part());
    }

    /** At 60 frames a second the ages spread to 16.7 ms; at 120, to 8.3 ms. */
    @Test
    public void estimatesTheFramesASecondFromTheAges() {
        MirrorFrames m = new MirrorFrames();
        for (int i = 0; i < 100; i++) m.frame(i * 166_667L);   // 0 to 16.5 ms, as at 60 frames a second
        assertEquals("; mirror: a new frame at 100 of 100 looks, 100 of them under 50 ms old (median 8.3 ms, 90% under 14.8 ms: "
                + "about 61 frames a second while the screen changes, estimated)", m.part());
    }

    @Test
    public void leavesOutOldFramesAndOtherClocks() {
        MirrorFrames m = new MirrorFrames();
        m.frame(3_000_000L);
        m.frame(MirrorFrames.MOVING_NANOS);
        m.frame(-1);
        m.frame(MirrorFrames.AGE_LIMIT_NANOS + 1);
        assertEquals("; mirror: a new frame at 4 of 4 looks, 1 of them under 50 ms old (too few for an estimate), 2 with a "
                + "timestamp on another clock", m.part());
        m.clear();
        assertEquals("", m.part());
    }

    @Test
    public void givesNoRateWhenEveryAgeIsZero() {
        MirrorFrames m = new MirrorFrames();
        for (int i = 0; i < MirrorFrames.FEW; i++) m.frame(0);
        assertEquals("; mirror: a new frame at 10 of 10 looks, 10 of them under 50 ms old (median 0.0 ms, 90% under 0.0 ms)", m.part());
    }
}
