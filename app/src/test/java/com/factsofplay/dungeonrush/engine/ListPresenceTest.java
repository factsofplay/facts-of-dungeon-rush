package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The opponent list's chance tags after the list closes (2026-12-15: they stayed while the screen was still). */
public class ListPresenceTest {
    @Test
    public void closedListThenStillHides() {
        ListPresence p = new ListPresence();
        p.listFrame();
        assertFalse(p.otherFrame(false));   // one frame without the list keeps the tags
        assertTrue(p.still());               // then no more frames: the list is gone
    }

    @Test
    public void listStillKeeps() {
        ListPresence p = new ListPresence();
        p.listFrame();
        assertFalse(p.still());
        assertFalse(p.otherFrame(false));
        p.listFrame();                       // a missed list frame, then the list again
        assertFalse(p.still());
    }

    @Test
    public void twoMissesAndBattle() {
        ListPresence p = new ListPresence();
        p.listFrame();
        assertFalse(p.otherFrame(false));
        assertTrue(p.otherFrame(false));
        p.hidden();
        assertFalse(p.showing());
        assertFalse(p.still());              // nothing left to hide

        p.listFrame();
        assertTrue(p.otherFrame(true));      // the fight screen: at once

        ListPresence q = new ListPresence();
        assertFalse(q.otherFrame(true));     // no list shown: the fight screen counts as a miss
        q.listFrame();
        q.profileFrame();
        assertFalse(q.showing());
        assertFalse(q.still());
    }

    /** The profile's win-chance panel after the profile closes (issue #6: it stayed while the screen was still). */
    @Test
    public void closedProfileThenStillHides() {
        ListPresence p = new ListPresence();
        p.profileFrame();
        assertFalse(p.otherFrame(false));   // one frame without the profile keeps the panel
        assertTrue(p.still());               // then no more frames: the profile is gone
    }

    @Test
    public void profileStillKeeps() {
        ListPresence p = new ListPresence();
        p.profileFrame();
        assertFalse(p.still());              // the profile stays open
        // an item popup over the same profile is a profile frame (its Block / Report / Add Friend stay on screen)
        p.profileFrame();
        assertFalse(p.still());
        assertFalse(p.otherFrame(false));
        p.profileFrame();                    // a missed profile frame, then the profile again
        assertFalse(p.still());
    }

    @Test
    public void profileTwoMissesAndHidden() {
        ListPresence p = new ListPresence();
        p.profileFrame();
        assertFalse(p.otherFrame(false));
        assertTrue(p.otherFrame(false));
        p.hidden();
        assertFalse(p.still());              // nothing left to hide

        ListPresence q = new ListPresence();
        q.profileFrame();
        q.listFrame();                       // back on the list: the list's rule decides
        assertFalse(q.still());
        assertFalse(q.otherFrame(false));
        assertTrue(q.still());
    }
}
