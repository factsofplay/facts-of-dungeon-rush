package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** The fight screen's opponent name (PvP video 2026-11-21, OCR of its frames). */
public class BattleNameTest {
    static final List<String> LIST = Arrays.asList("riverbandito", "NorthWinds", "Rolly", "roverta6", "Tavro");

    @Test
    public void readsTheNameOverHisFighter() {
        // 13.10 s: both walking in, OCR read "Rollya" and "mioqr"
        List<String> t = Arrays.asList("mloqr", "PvP", "54", "669.52B", "Rollya", "mioqr", "Battle in Progress", "Exit");
        assertEquals("Rolly", BattleName.find(t, LIST));
    }

    /** ML Kit words: "Battle" "in" "Progress" come as three boxes (2026-11-22: four fights went unrecognised). */
    @Test
    public void theFightScreenInWords() {
        List<String> t = Arrays.asList("mloqr", "riverbandito", "mloqr", "Battle", "in", "Progress", "Exit");
        assertEquals("riverbandito", BattleName.find(t, Arrays.asList("roverta6", "riverbandito", "NorthWinds", "Ola")));
    }

    @Test
    public void nothingWithoutTheFightScreen() {
        // 11.65 s: the intro card "mloqr ✕ Rolly" before "Battle in Progress" shows; the list itself has the names too
        assertNull(BattleName.find(Arrays.asList("mloqr", "Rolly", "%42"), LIST));
        // 12.50 s: only my own name read
        assertNull(BattleName.find(Arrays.asList("mloqr", "PvP", "669.52B", "mloqr", "%42", "Battle in Progress", "Exit"), LIST));
    }

    @Test
    public void twoListedNamesOnTheFightScreenIsNoAnswer() {
        assertNull(BattleName.find(Arrays.asList("Rolly", "Tavro", "Battle in Progress"), LIST));
    }

    @Test
    public void shortNamesMustBeExact() {
        List<String> names = Arrays.asList("Qqq", "Ola");
        assertNull(BattleName.find(Arrays.asList("Ole", "Battle in Progress"), names));
        assertEquals("Ola", BattleName.find(Arrays.asList("mloqr ✕ Ola", "Battle in Progress"), names));
    }
}
