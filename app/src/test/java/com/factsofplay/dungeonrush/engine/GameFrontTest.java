package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Issue #12: at 08:16:18 the tracker had the launcher in front while the game was on screen (its Enchantment screen was
 * read on that frame), and nothing set it right: up to the report, five minutes later, one frame was read every 3 s
 * (HIDDEN_INTERVAL_MS) and each pet popup's notice came that late. Only a Pick One counted as the game being in front.
 */
public class GameFrontTest {
    static final long SWITCH = 1_000_000;   // the launcher came to the front

    @Test
    public void aScreenTheHandlersReadAfterTheSwitchShowsTheGame() {
        GameFront f = new GameFront();
        assertFalse(f.onScreen(false, SWITCH));
        assertTrue(f.frame(false, FrameGate.Need.SCREEN, SWITCH + 25_000));   // a pet popup
        assertTrue(f.onScreen(false, SWITCH));
        assertFalse(f.onScreen(false, SWITCH + 30_000));                      // another switch since
    }

    @Test
    public void aPickOneShowsTheGame() {
        GameFront f = new GameFront();
        assertTrue(f.frame(true, FrameGate.Need.EVERY, SWITCH + 1));          // a line still unread
        assertTrue(f.onScreen(false, SWITCH));
    }

    @Test
    public void aFrameTakenBeforeTheSwitchDoesNotCount() {
        GameFront f = new GameFront();
        f.frame(false, FrameGate.Need.SCREEN, SWITCH - 200);
        assertFalse(f.onScreen(false, SWITCH));
        f.frame(true, FrameGate.Need.SCREEN, SWITCH - 100);
        assertFalse(f.onScreen(false, SWITCH));
    }

    /** A dialog's Cancel / Confirm (EVERY) or a screen no handler knows can be another app's. */
    @Test
    public void aScreenNoHandlerReadDoesNotShowTheGame() {
        GameFront f = new GameFront();
        assertFalse(f.frame(false, FrameGate.Need.EVERY, SWITCH + 1000));
        assertFalse(f.frame(false, FrameGate.Need.IDLE, SWITCH + 2000));
        assertFalse(f.onScreen(false, SWITCH));
        assertTrue(f.onScreen(true, SWITCH));
    }
}
