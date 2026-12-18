package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * Which end popups are PvP results (issue #20 report, 2026-12-18 01:24 and 01:28): the PvP popup now has a "Run Away"
 * button under "Battle in Progress", and with "run" and "progress" on screen a Defeat and a Victory were taken for the
 * dungeon's end popup, so neither was recorded.
 */
public class EndScreenTest {

    @Test
    public void aPvpDefeatWithRunAwayIsAPvpResult() {
        assertNull(BattleName.otherEnd(Fixtures.boxes("pvp_end_defeat_runaway")));
    }

    @Test
    public void aPvpVictoryWithRunAwayIsAPvpResult() {
        assertNull(BattleName.otherEnd(Fixtures.boxes("pvp_end_victory_runaway")));
    }

    /** The dungeon's end popup: stage title, "Run in progress", "Run Away", "Retreating keeps your key". */
    @Test
    public void theDungeonsEndIsNotAPvpResult() {
        assertEquals("dungeon", BattleName.otherEnd(Fixtures.boxes("dungeon_end_defeat")));
        // without the retreat line too: "Run in progress" alone says dungeon
        List<PickParser.Box> boxes = new ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("dungeon_end_defeat")) if (b.t < 2500) boxes.add(b);
        assertEquals("dungeon", BattleName.otherEnd(boxes));
    }

    /**
     * Co-op's end popup with "CO-OP" on top (built from the description of 2026-12-03 08:09; no frame of it is kept):
     * not a PvP result, whatever else it says.
     */
    @Test
    public void coOpsEndIsNotAPvpResult() {
        List<PickParser.Box> boxes = new ArrayList<>();
        boxes.add(new PickParser.Box("CO-OP", 560, 195, 712, 237));
        boxes.add(new PickParser.Box("Defeat", 538, 1383, 736, 1432));
        boxes.add(new PickParser.Box("Battle", 410, 2085, 560, 2126));
        boxes.add(new PickParser.Box("in", 577, 2087, 623, 2127));
        boxes.add(new PickParser.Box("Progress", 640, 2088, 863, 2130));
        boxes.add(new PickParser.Box("Run", 493, 2350, 606, 2401));
        boxes.add(new PickParser.Box("Away", 625, 2354, 778, 2407));
        assertEquals("co-op", BattleName.otherEnd(boxes));
    }
}
