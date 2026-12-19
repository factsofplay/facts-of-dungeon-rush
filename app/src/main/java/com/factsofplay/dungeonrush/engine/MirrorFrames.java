package com.factsofplay.dungeonrush.engine;

import java.util.Arrays;
import java.util.Locale;

/**
 * What the screen mirror gave the looks of a log block (issue #23, heating). Android composes the mirror (the app's
 * virtual display) each time the screen changes, as often as the display refreshes, whether the app looks or not; the
 * app takes at most one frame a look. The app cannot count the frames composed without waking up for each one, so this
 * keeps, per look, whether a new frame was there and how old it was (Image.getTimestamp: when Android queued the frame,
 * on System.nanoTime's clock). While the screen keeps changing, a look falls at a random point between two frames, so
 * the age of the frame it gets is spread evenly from 0 to one frame interval and 90% of the ages lie under 0.9 of it:
 * that estimates how many frames a second Android composes for the mirror.
 */
public final class MirrorFrames {
    /** An older frame is not from a screen that kept changing: it is left out of the estimate. */
    public static final long MOVING_NANOS = 50_000_000L;
    /** Fewer ages than this give no estimate. */
    static final int FEW = 10;
    /** An age outside 0 to this is a clock the app does not share: counted apart. */
    static final long AGE_LIMIT_NANOS = 10_000_000_000L;

    private int looks, fresh, unusable;
    private long[] moving = new long[64];
    private int n;

    public void clear() {
        looks = fresh = unusable = n = 0;
    }

    /** A look that found a new frame, this old (look time minus the frame's timestamp). */
    public void frame(long ageNanos) {
        looks++;
        fresh++;
        if (ageNanos < 0 || ageNanos > AGE_LIMIT_NANOS) {
            unusable++;
            return;
        }
        if (ageNanos >= MOVING_NANOS) return;
        if (n == moving.length) moving = Arrays.copyOf(moving, n * 2);
        moving[n++] = ageNanos;
    }

    /** A look that found no new frame: the screen had not changed since the look before. */
    public void none() {
        looks++;
    }

    /**
     * "; mirror: a new frame at 312 of 360 looks, 290 of them under 50 ms old (median 4.1 ms, 90% under 7.6 ms: about
     * 118 frames a second while the screen changes, estimated)"; empty when nothing was looked at.
     */
    public String part() {
        if (looks == 0) return "";
        StringBuilder sb = new StringBuilder("; mirror: a new frame at " + fresh + " of " + looks + " looks, " + n
                + " of them under " + MOVING_NANOS / 1_000_000 + " ms old");
        if (n >= FEW) {
            long[] a = Arrays.copyOf(moving, n);
            Arrays.sort(a);
            long mid = a[n / 2], p90 = a[Math.min(n - 1, (int) Math.ceil(n * 0.9) - 1)];
            sb.append(String.format(Locale.US, " (median %.1f ms, 90%% under %.1f ms", mid / 1e6, p90 / 1e6));
            if (p90 > 0) sb.append(String.format(Locale.US, ": about %.0f frames a second while the screen changes, estimated", 0.9e9 / p90));
            sb.append(')');
        } else if (n > 0) {
            sb.append(" (too few for an estimate)");
        }
        if (unusable > 0) sb.append(", ").append(unusable).append(" with a timestamp on another clock");
        return sb.toString();
    }
}
