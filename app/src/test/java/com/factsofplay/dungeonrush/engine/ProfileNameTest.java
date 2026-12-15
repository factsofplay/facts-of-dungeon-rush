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

    /**
     * A name that reads like a power without decimals ("T3K" = 3000) is still the name: the game writes a power with
     * two decimals ("53.86T"). Taken for a power, the name was skipped, nameBox stayed null and the win-chance panel
     * was drawn at the top of the screen.
     */
    @Test
    public void nameLikeAPower() {
        for (String name : new String[]{"T3K", "A1B", "K2M"}) {
            java.util.List<PickParser.Box> b = new java.util.ArrayList<>();
            b.add(new PickParser.Box("mloqr", 129, 174, 224, 207));
            b.add(new PickParser.Box("X32.16T", 153, 214, 294, 243));
            b.add(new PickParser.Box(name, 580, 545, 692, 605));
            b.add(new PickParser.Box("53.86T", 588, 1100, 795, 1162));
            b.add(new PickParser.Box("Block", 238, 2392, 354, 2435));
            b.add(new PickParser.Box("Report", 225, 2555, 382, 2598));
            b.add(new PickParser.Box("Add", 863, 2557, 943, 2589));
            b.add(new PickParser.Box("Friend", 957, 2557, 1088, 2589));
            ProfileParser.Profile p = ProfileParser.parse(b, 1272, 2772);
            assertEquals(name, name, p.name);
            org.junit.Assert.assertNotNull(name, p.nameBox);
            assertEquals(name, 53.86e12, p.power, 1e9);
        }
    }

    /**
     * An opponent's item popup over his profile puts a bare number ("39") between his name and his power, taller than
     * the name: the number was read as his name and the popup's item was stored under it (issue #5).
     */
    @Test
    public void numberUnderAPopupIsNotTheName() {
        for (boolean words : new boolean[]{false, true}) {
            String id = "oppag_celestial_lightning_b";
            ProfileParser.Profile p = ProfileParser.parse(words ? Fixtures.words(id) : Fixtures.boxes(id), 1272, 2772);
            assertEquals(id + (words ? " words" : ""), Fixtures.name("oppag"), p.name);
        }
        // a name made of digits alone is still read when nothing else is there
        java.util.List<PickParser.Box> b = new java.util.ArrayList<>();
        b.add(new PickParser.Box("mloqr", 129, 174, 224, 207));
        b.add(new PickParser.Box("X32.16T", 153, 214, 294, 243));
        b.add(new PickParser.Box("1234", 580, 545, 692, 605));
        b.add(new PickParser.Box("53.86T", 588, 1100, 795, 1162));
        b.add(new PickParser.Box("Block", 238, 2392, 354, 2435));
        b.add(new PickParser.Box("Report", 225, 2555, 382, 2598));
        b.add(new PickParser.Box("Add", 863, 2557, 943, 2589));
        b.add(new PickParser.Box("Friend", 957, 2557, 1088, 2589));
        assertEquals("1234", ProfileParser.parse(b, 1272, 2772).name);
    }
}
