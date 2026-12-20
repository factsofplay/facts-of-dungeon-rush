package com.factsofplay.dungeonrush.engine;

/**
 * Issue #32: with auto-pick on, 180 whole reads in 20 minutes found an idle screen (the battle screen, mostly) and the
 * log could not show what those frames were. The frame of such a read is kept in the journal, half size, at most one
 * in GAP_MS.
 */
public final class IdleShot {
    public static final long GAP_MS = 5 * 60_000;
    private long at;
    private boolean any;

    /**
     * The text to keep the frame of a read with, or null.
     *
     * @param whole the frame was read whole (no tiles left out)
     * @param reason the frame gate's reason for the read
     */
    public String why(long now, boolean autoPick, FrameGate.Need shown, boolean whole, String reason) {
        if (!autoPick || shown != FrameGate.Need.IDLE || !whole) return null;
        if (any && now - at < GAP_MS) return null;
        any = true;
        at = now;
        return "Auto-pick: a whole read found no screen the app reads (" + reason + "); its frame, one in 5 minutes at most";
    }
}
