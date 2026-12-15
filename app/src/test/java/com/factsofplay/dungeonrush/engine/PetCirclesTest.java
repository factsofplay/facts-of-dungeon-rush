package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Counting a profile's pet circles without recognising the pets in them (the "0/3" badge before any pet is learned). */
public class PetCirclesTest {

    static final int W = 1182, H = 900, BACKGROUND = 46 << 16 | 44 << 8 | 45, ROW_Y = 500;

    /** A profile popup's background with a filled disc for every circle marked true, left to right. */
    static BadgeSampler.Pixels profile(boolean... filled) {
        int[] px = new int[W * H];
        java.util.Arrays.fill(px, BACKGROUND);
        int d = Math.round(Ui.w(PetMatcher.DIAMETER, W));
        for (int k = -1; k <= 1; k++) {
            if (!filled[k + 1]) continue;
            int cx = (int) Math.round(W / 2.0 + Ui.w(k * PetMatcher.SPACING, W));
            for (int y = ROW_Y - d / 2; y <= ROW_Y + d / 2; y++)
                for (int x = cx - d / 2; x <= cx + d / 2; x++) {
                    int dx = x - cx, dy = y - ROW_Y;
                    if (dx * dx + dy * dy <= d * d / 4) px[y * W + x] = 0x8a5a2b;
                }
        }
        return new BadgeSampler.Pixels() {
            @Override public int width() { return W; }
            @Override public int height() { return H; }
            @Override public int rgb(int x, int y) { return px[y * W + x]; }
        };
    }

    @Test
    public void threeFilledCirclesCountThree() {
        assertEquals(3, PetMatcher.circles(profile(true, true, true), 300, 700));
    }

    @Test
    public void anEmptySlotIsNotCounted() {
        assertEquals(2, PetMatcher.circles(profile(true, true, false), 300, 700));
    }

    @Test
    public void noRowGivesZero() {
        assertEquals(0, PetMatcher.circles(profile(false, false, false), 300, 700));
    }
}
