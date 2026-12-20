package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The phone hot: fewer looks and reads from ThermalBrake.THRESHOLD on, the usual pace once it stayed below for a while. */
public class ThermalBrakeTest {
    @Test
    public void onFromTheThresholdOffOnlyAfterStayingBelow() {
        ThermalBrake b = new ThermalBrake();
        assertEquals("one constant, moderate for now", ThermalBrake.MODERATE, ThermalBrake.THRESHOLD);
        assertNull("none: no change", b.status(0, 0));
        assertNull(b.status(ThermalBrake.THRESHOLD - 1, 1000));
        assertEquals(200, b.lookMs(200));
        assertTrue(b.quickLook());
        assertEquals(0, b.readGapMs());
        assertEquals(Boolean.TRUE, b.status(ThermalBrake.THRESHOLD, 2000));
        assertTrue(b.on());
        assertEquals(ThermalBrake.SLOW_LOOK_MS, b.lookMs(200));
        assertFalse(b.quickLook());
        assertEquals(ThermalBrake.READ_GAP_MS, b.readGapMs());
        assertEquals(-1, b.offIn(2000));
        assertNull("higher: still on", b.status(3, 3000));
        // below the threshold: still on until it stayed there OFF_AFTER_MS
        assertNull(b.status(1, 10_000));
        assertTrue(b.on());
        assertEquals(ThermalBrake.OFF_AFTER_MS, b.offIn(10_000));
        assertNull(b.check(10_000 + ThermalBrake.OFF_AFTER_MS - 1));
        // back up for a moment: the wait starts again
        assertNull(b.status(2, 20_000));
        assertEquals(-1, b.offIn(20_000));
        assertNull(b.check(10_000 + ThermalBrake.OFF_AFTER_MS));
        assertTrue(b.on());
        assertNull(b.status(0, 30_000));
        assertNull("a second status below does not restart the wait", b.status(1, 40_000));
        assertEquals(ThermalBrake.OFF_AFTER_MS - 10_000, b.offIn(40_000));
        assertEquals(Boolean.FALSE, b.check(30_000 + ThermalBrake.OFF_AFTER_MS));
        assertFalse(b.on());
        assertNull(b.check(200_000));
        assertEquals(200, b.lookMs(200));
        assertTrue(b.quickLook());
        assertEquals(0, b.readGapMs());
        assertEquals(-1, b.offIn(200_000));
    }

    @Test
    public void theLogSaysWhatTheBrakeDoes() {
        ThermalBrake b = new ThermalBrake();
        b.status(2, 0);
        assertEquals("Thermal brake on: thermal status 2 (from 2 on): a look every 600 ms instead of 200, no quick look while the"
                + " screen changes, at least 1300 ms between reads of small changes (a new screen, a Pick One's first frames and"
                + " its cards before the verdict are read at once); off after 60 s below 2", b.line(200));
        b.status(1, 1000);
        b.check(1000 + ThermalBrake.OFF_AFTER_MS);
        assertEquals("Thermal brake off: thermal status 1, below 2 for 60 s: a look every 200 ms, reads at the usual pace again", b.line(200));
    }

    /** Each block line says how long the brake was on in that block. */
    @Test
    public void theBlockLineSaysHowLongTheBrakeWasOn() {
        ThermalBrake b = new ThermalBrake();
        assertEquals("no status told yet", "", b.part(72_000, 72_000));
        b.status(0, 72_000);
        assertEquals("; thermal brake off (status 0)", b.part(144_000, 72_000));
        b.status(2, 180_000);
        assertEquals("; thermal brake on 36 of 72 s (status 2)", b.part(216_000, 72_000));
        assertEquals("; thermal brake on 72 of 72 s (status 2)", b.part(288_000, 72_000));
        b.status(1, 290_000);
        b.check(290_000 + ThermalBrake.OFF_AFTER_MS);
        assertEquals("; thermal brake on 62 of 72 s (status 1)", b.part(360_000, 72_000));
        assertEquals("; thermal brake off (status 1)", b.part(432_000, 72_000));
    }

    @Test
    public void bothTextsAreThereInEveryLanguage() {
        for (int l = 0; l < T.CODES.length; l++) {
            assertFalse(T.in(l, "note.thermal.slow").isEmpty());
            assertFalse(T.in(l, "note.thermal.normal").isEmpty());
        }
    }
}
