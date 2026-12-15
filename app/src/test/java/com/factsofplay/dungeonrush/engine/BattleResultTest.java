package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * A real end popup (debee2a9, a Defeat against an opponent): "Battle in Progress" and his name over his fighter are still
 * readable behind it, so the frame alone tells who the result is for (PvpScreen.logResult -> noteBattle).
 */
public class BattleResultTest {
    @Test
    public void defeatFrameNamesTheOpponent() {
        List<String> texts = new ArrayList<>();
        String hit = null;
        for (PickParser.Box b : Fixtures.boxes("debee2a9")) {
            texts.add(b.text);
            String n = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            if (n.equals("victory") || n.equals("defeat")) hit = b.text;
        }
        assertEquals("Defeat", hit);
        assertTrue(BattleName.isBattle(texts));
        // his own name in the top bar is not an opponent; only names seen lately count
        String him = Fixtures.name("oppe");
        assertEquals(him, BattleName.find(texts, Arrays.asList(him, "Rolly", "Tavro")));
        assertNull("nobody seen lately: no name", BattleName.find(texts, Arrays.asList("Rolly", "Tavro")));
    }

    /** A real Victory (8ae4b629): only my own fighter ("mloqr") over the arena, no opponent's name. */
    @Test
    public void victoryFrameHasNoOpponentName() {
        List<String> texts = new ArrayList<>();
        String hit = null;
        for (PickParser.Box b : Fixtures.boxes("8ae4b629")) {
            texts.add(b.text);
            String n = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            if (n.equals("victory") || n.equals("defeat")) hit = b.text;
        }
        assertEquals("Victory!", hit);
        assertTrue(BattleName.isBattle(texts));
        assertNull(BattleName.find(texts, Arrays.asList("riverbandito", "PEAKS", "car")));
    }
}
