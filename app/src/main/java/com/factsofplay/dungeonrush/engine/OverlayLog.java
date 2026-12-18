package com.factsofplay.dungeonrush.engine;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Log lines for what the overlay shows and what the frame gate made of the frames (issue #20: the report could not
 * tell whether the opponent list's tags were drawn at all, nor why they went, and the user had to be asked). One line
 * when a part of the overlay is drawn, changes kind or count, or is removed (with the reason the caller gives); one
 * line when the class of the handled frames changes. A screen that stays as it is writes nothing.
 */
public final class OverlayLog {
    /** The opponent list's tags: drawn this recently and taken off by the kept idle screen, the frame is kept. */
    public static final long SHOT_AFTER_DRAW_MS = 10_000;

    private final Map<String, String> parts = new HashMap<>();
    private final Map<String, Long> drawnAt = new HashMap<>();
    private String frameClass;

    /**
     * A part of the overlay ("PvP list", "PvP profile", "Pick One", ...) now shows {@code what}; null: nothing.
     *
     * @param why why it was removed (null: not said)
     * @return the line to log, or null when the part shows what it showed
     */
    public synchronized String set(String part, String what, String why, long now) {
        String old = parts.get(part);
        if (Objects.equals(old, what)) return null;
        if (what == null) {
            parts.remove(part);
            return "Overlay: " + part + " removed" + (why == null || why.isEmpty() ? "" : " (" + why + ")");
        }
        parts.put(part, what);
        if (old == null) drawnAt.put(part, now);
        return "Overlay: " + part + (old == null ? " drawn: " : " changed: ") + what;
    }

    /** When the part was last drawn after showing nothing, or -1. */
    public synchronized long drawnAt(String part) {
        Long t = drawnAt.get(part);
        return t == null ? -1 : t;
    }

    /** "5 tags: 1 %, 4 ?" for the opponent list's chance tags; null for none. */
    public static String tags(int values, int unknown) {
        int n = values + unknown;
        if (n == 0) return null;
        return n + (n == 1 ? " tag: " : " tags: ") + values + " %, " + unknown + " ?";
    }

    /**
     * The class of the frame just handed to the screen handlers: what the frame gate made of it ("read, idle",
     * "read, screen", "read, unfinished", "kept idle screen") and why ("another screen", "safety"...).
     *
     * @return the line to log when the class changed, else null
     */
    public synchronized String frame(String cls, String why) {
        if (cls.equals(frameClass)) return null;
        String old = frameClass;
        frameClass = cls;
        return "Frame gate: " + (old == null ? "" : old + " -> ") + cls + (why == null || why.isEmpty() ? "" : " (" + why + ")");
    }

    /**
     * Why the opponent list's tags went after frames without the list (ListPresence.otherFrame).
     *
     * @param battle the frame was the fight screen
     * @param handedFrom where the last frame's lines came from (ScreenHost.handedFrom)
     * @param titleRead that frame still has the list's title (its rows were not read)
     */
    public static String listGone(boolean battle, String handedFrom, boolean titleRead) {
        if (battle) return "the fight screen";
        return "2 frames without the list, the last one " + handedFrom + (titleRead ? ": the list's title read, no row" : "");
    }

    /**
     * Whether the frame that took the tags off is to be kept as a screenshot: the list was still expected on it (its
     * title read) or the kept idle screen took them off soon after they were drawn.
     *
     * @param titleRead the frame handed to the handlers still has the list's title
     * @param keptScreen the frame handed was the kept idle screen's lines (FrameGate HOME), not a read
     */
    public static boolean keepFrame(boolean titleRead, boolean keptScreen, long drawnAt, long now) {
        if (titleRead) return true;
        return keptScreen && drawnAt >= 0 && now - drawnAt <= SHOT_AFTER_DRAW_MS;
    }
}
