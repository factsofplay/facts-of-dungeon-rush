package com.factsofplay.dungeonrush;

import android.content.Context;

/**
 * What a screen handler may ask of the capture service. All handler methods run on the capture
 * worker thread; anything that touches views goes through runOnMain.
 */
interface ScreenHost {
    Context context();

    void log(String message);

    /** Short toast plus the same line in the log. */
    /** A short message on screen (in the user's language) that also goes to the log (in English). */
    void notifyUser(com.factsofplay.dungeonrush.engine.T.Msg message);

    /** logTail: said in the log only, behind the message. */
    default void notifyUser(com.factsofplay.dungeonrush.engine.T.Msg message, String logTail) {
        notifyUser(message);
    }

    /** The same for a sentence to read: it stays on screen longer the longer it is. */
    default void adviseUser(com.factsofplay.dungeonrush.engine.T.Msg message) {
        notifyUser(message);
    }

    /** After the message on screen, not in its place. */
    default void alsoTell(com.factsofplay.dungeonrush.engine.T.Msg message) {
        notifyUser(message);
    }

    /** After Store.saveItem: tells the player that auto-pick goes on. False when it did not wait, or is off. */
    default boolean waitEnded(com.factsofplay.dungeonrush.engine.GearWait ended) {
        if (ended == null || !Store.autoPick(context())) return false;
        adviseUser(com.factsofplay.dungeonrush.engine.T.m("own.wait.read", ended.stats()));
        return true;
    }

    /** A tip shown once ever, the first time a feature shows up (T key "tip." + id). */
    void tip(String id);

    void runOnMain(Runnable r);

    void runOnWorker(Runnable r, long delayMs);

    /** The game is in front (usage stats), or a Pick One was seen in a fresh frame since the last app switch. */
    boolean gameOnScreen();

    /** The overlay is hidden because another app is in front. */
    boolean hidden();

    String foregroundForLog();

    /** A Pick One was read from a fresh frame: the game is visible right now. */
    void pickFrameSeen();

    /**
     * Where the lines being handled come from, for the log: "a read frame", "the last read frame again", "the kept
     * idle screen's lines (frame gate HOME)".
     */
    default String handedFrom() {
        return "a read frame";
    }

    /**
     * How the last read frame was read, for the journal's pick record (PickOneRead.readClass): "cards", "left known",
     * "audit", "fallback:<why>", "whole", "parts", "unchanged"; "" when not known.
     */
    default String pickRead() {
        return "";
    }

    /** Keep the screen as it is now in the report's journal (a screenshot, rate-limited), with why. */
    default void keepFrame(String why) {
    }

    /** How long the text reader took on the last frame, in ms (0 when not known). */
    default long ocrMs() {
        return 0;
    }

    /** Look at the screen again soon, out of the usual pace (a reading waits for its confirming frame). */
    default void lookSoon() {
    }

    /** A Pick One was read for the first time, its verdict shown, one of its Choose buttons tapped by the app (log). */
    default void pickSeen() {
    }

    default void pickVerdict() {
    }

    default void pickTapped() {
    }

    /**
     * A Pick One read for the first time was read once more from a read frame (not the kept lines handed on again):
     * whether the two readings differed (the log's "Text reader" line: what the second read catches).
     */
    default void pickSecondReading(boolean differed) {
    }

    /**
     * A Pick One's bookkeeping (the build, the last Pick One and its history kept, or the auto-pick's tap noted) took
     * this much CPU time of the thread (the log's "Text reader" line).
     */
    default void pickKept(long cpuNanos) {
    }

    /** A PvP estimate's fight simulations ran, taking this much CPU time of the thread (the log's "Text reader" line). */
    default void fightsRun(long cpuNanos) {
    }

    OverlayView overlay();
}
