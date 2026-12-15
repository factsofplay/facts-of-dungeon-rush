package com.factsofplay.dungeonrush.engine;

/**
 * When the opponent list's chance tags go (PvpScreen). One frame without the list keeps them (ML Kit misses a list
 * now and then), two frames hide everything. Frames stop while the screen is still, so a closed list that left one
 * frame behind it kept its tags until the screen moved again (2026-12-15): a still screen after a frame without the
 * list hides them too.
 */
public final class ListPresence {
    private boolean showing;
    private int misses;

    /** The list's tags are on screen. */
    public boolean showing() {
        return showing;
    }

    /** A frame showed the list and its tags were drawn. */
    public void listFrame() {
        showing = true;
        misses = 0;
    }

    /** A profile frame: the profile replaces the list (its tags are cleared by the caller). */
    public void profileFrame() {
        showing = false;
        misses = 0;
    }

    /** Everything of PvP was taken off the screen. */
    public void hidden() {
        showing = false;
    }

    /**
     * A frame with neither the list nor a profile.
     *
     * @param battle the fight screen: the list's tags go at once
     * @return true when everything of PvP must go
     */
    public boolean otherFrame(boolean battle) {
        if (battle && showing) return true;
        return ++misses >= 2;
    }

    /** The screen stays still: true when the list's tags must go (the last frame did not show the list). */
    public boolean still() {
        return showing && misses >= 1;
    }
}
