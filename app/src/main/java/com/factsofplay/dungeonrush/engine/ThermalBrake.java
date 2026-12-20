package com.factsofplay.dungeonrush.engine;

import java.util.Locale;

/**
 * The phone hot: the app looks at the screen and reads it less often (2026-12-20, the maintainer's choice: "slow down
 * and say so"; how a frame is read stays the same, so the advice does too). On from Android's thermal status THRESHOLD,
 * off once the status has stayed below it for OFF_AFTER_MS. The log gets each change with its time, and every block
 * line how long the brake was on (part()).
 *
 * While on:
 * - the regular look comes every SLOW_LOOK_MS instead of every 200 ms (lookMs);
 * - no extra quick look while a screen is still changing (quickLook): the next regular look takes it;
 * - reads of small changes keep at least READ_GAP_MS apart (FrameGate.brake). Not delayed: a changed screen (a popup
 *   opening, a Pick One's first frame), the frame a Pick One asks for to confirm its reading (eager), and a Pick One's
 *   cards before its verdict, so a verdict comes at most one look interval later.
 */
public final class ThermalBrake {
    /** PowerManager.THERMAL_STATUS_LIGHT and THERMAL_STATUS_MODERATE. */
    public static final int LIGHT = 1, MODERATE = 2;
    /** The thermal status from which the brake is on: the one value to change for an earlier or later brake. */
    public static final int THRESHOLD = MODERATE;
    /**
     * The look interval while braking. Three times the usual 200 ms: a Pick One is found up to 0.4 s later, and while
     * the screen keeps changing about a third of the looks remain (a guess, to be checked against the log's CPU and
     * brake times).
     */
    public static final long SLOW_LOOK_MS = 600;
    /**
     * Least time between two reads of small changes while braking: twice FrameGate.GAP_MS (650 ms, the usual pace of
     * such reads). A guess, to be checked against the block lines' reads and CPU with the brake on.
     */
    public static final long READ_GAP_MS = 1300;
    /**
     * How long the status must stay below THRESHOLD before the brake goes off. In the 1.1.12 report (issue #26) the
     * status, sampled once a 72 s block, stayed at 2 for 10 blocks in a row and never went back and forth between two
     * blocks; Android's own thermal hysteresis is set per phone and may be none. One minute keeps a status that drops
     * for a moment and comes back from switching the pace (and the overlay's notice) twice, and costs at most a minute
     * of slower looks after the phone cooled down.
     */
    public static final long OFF_AFTER_MS = 60_000;

    private boolean on;
    private int status = -1;
    /** Since when the status has been below THRESHOLD while on; -1: it is not. */
    private long belowSince = -1;
    /** Time on in the current block: closed stretches, and since when it is on now. */
    private long onMs, onAt;

    /**
     * Android's thermal status changed (at the time now, ms). The brake goes on at once from THRESHOLD; below it, off
     * only through check() once it stayed there OFF_AFTER_MS.
     *
     * @return true when the brake went on, null when it stays as it is
     */
    public Boolean status(int s, long now) {
        status = s;
        if (s >= THRESHOLD) {
            belowSince = -1;
            if (on) return null;
            on = true;
            onAt = now;
            return true;
        }
        if (on && belowSince < 0) belowSince = now;
        return null;
    }

    /**
     * Ms from now until check() may turn the brake off, or -1 when it is not waiting to.
     */
    public long offIn(long now) {
        if (!on || belowSince < 0) return -1;
        return Math.max(0, belowSince + OFF_AFTER_MS - now);
    }

    /** @return false when the brake went off now (the status stayed below THRESHOLD OFF_AFTER_MS), else null */
    public Boolean check(long now) {
        if (!on || belowSince < 0 || now - belowSince < OFF_AFTER_MS) return null;
        on = false;
        onMs += now - onAt;
        belowSince = -1;
        return false;
    }

    public boolean on() {
        return on;
    }

    /** The look interval for the usual one. */
    public long lookMs(long usual) {
        return on ? Math.max(usual, SLOW_LOOK_MS) : usual;
    }

    /** Whether the extra quick look while a screen is still changing is made. */
    public boolean quickLook() {
        return !on;
    }

    /** The least gap between reads of small changes for FrameGate.brake: 0 while off. */
    public long readGapMs() {
        return on ? READ_GAP_MS : 0;
    }

    /** The log line for a change. */
    public String line(long usual) {
        return on ? String.format(Locale.US, "Thermal brake on: thermal status %d (from %d on): a look every %d ms instead of %d, no quick look"
                        + " while the screen changes, at least %d ms between reads of small changes (a new screen, a Pick One's"
                        + " first frames and its cards before the verdict are read at once); off after %d s below %d",
                status, THRESHOLD, lookMs(usual), usual, READ_GAP_MS, OFF_AFTER_MS / 1000, THRESHOLD)
                : String.format(Locale.US, "Thermal brake off: thermal status %d, below %d for %d s: a look every %d ms, reads at the usual pace again",
                status, THRESHOLD, OFF_AFTER_MS / 1000, usual);
    }

    /**
     * For a block's log line, then starts the next block: "; thermal brake on 34 of 72 s (status 2)", or "; thermal
     * brake off (status 1)"; "" before Android told any status.
     *
     * @param now the block's end, ms
     * @param blockMs the block's length, ms
     */
    public String part(long now, long blockMs) {
        long ms = onMs + (on ? now - onAt : 0);
        onMs = 0;
        if (on) onAt = now;
        if (status < 0) return "";
        if (ms <= 0) return "; thermal brake off (status " + status + ")";
        return String.format(Locale.US, "; thermal brake on %d of %d s (status %d)", Math.round(ms / 1000.0), Math.round(blockMs / 1000.0), status);
    }
}
