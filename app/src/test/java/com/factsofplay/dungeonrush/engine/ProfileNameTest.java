package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The player's name on a profile popup, not a screen title or our own panel over it. */
public class ProfileNameTest {
    @Test
    public void names() {
        // 2026-11-16: clan war, our panel over the popup and "Clan War" above it: read as "Clan" before
        String[][] cases = {{"e344d44c", "oppt"}, {"97cab86f", "oppg"}, {"f27dcfa5", "oppa"}, {"e42b5639", "oppb"},
                {"5493ac4b", "oppf"}};
        for (String[] c : cases)
            for (boolean words : new boolean[]{false, true}) {
                ProfileParser.Profile p = ProfileParser.parse(words ? Fixtures.words(c[0]) : Fixtures.boxes(c[0]), 1182, 2576);
                assertEquals(c[0] + (words ? " words" : ""), Fixtures.name(c[1]), p.name);
            }
    }
}
