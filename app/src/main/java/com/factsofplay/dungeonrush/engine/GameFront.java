package com.factsofplay.dungeonrush.engine;

/**
 * Whether the game is in front. The foreground tracker (Usage Access) tells which app came to the front last; a frame
 * taken after that switch that showed the game says the game is in front, whatever the tracker says. Times are
 * System.currentTimeMillis().
 *
 * A frame shows the game when a handler read its screen (ScreenNeed SCREEN: a pet popup, a profile, the Enchantment
 * screen...) or a Pick One. Not a screen that is only unfinished (EVERY: a dialog's Cancel / Confirm can be another
 * app's) and not one no handler knows. Issue #12: the tracker had the launcher in front from 08:16:18 while the game was
 * on screen, nothing set it right, and for five minutes one frame was read every 3 s.
 */
public final class GameFront {
    /** When a frame that showed the game was taken (0: none yet). */
    private volatile long gameSeenAt;

    /**
     * @param trackerSaysGame the tracker has the game in front (or cannot tell)
     * @param lastSwitchAt when the tracker last saw an app come to the front (0: never)
     */
    public boolean onScreen(boolean trackerSaysGame, long lastSwitchAt) {
        return trackerSaysGame || (gameSeenAt > 0 && lastSwitchAt < gameSeenAt);
    }

    /**
     * A frame taken at takenAt was read.
     *
     * @param pickOne it showed a Pick One
     * @param shown what its screen asks of the next frames (ScreenNeed)
     * @return true when it showed the game
     */
    public boolean frame(boolean pickOne, FrameGate.Need shown, long takenAt) {
        if (!pickOne && shown != FrameGate.Need.SCREEN) return false;
        if (takenAt > gameSeenAt) gameSeenAt = takenAt;
        return true;
    }
}
