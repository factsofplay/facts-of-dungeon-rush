package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

/** The Movement Speed mastery popup (laid out like Max Item Level's): its multiplier, for PvP walking. */
public class MoveMasteryTest {
    static PickParser.Box b(String t, int l, int top) { return new PickParser.Box(t, l, top, l + 300, top + 50); }

    /** The popup (2026-11-21 screenshot): "Movement Speed", "LvI 4", "x1.20 >x1.25"; as lines and as ML Kit words. */
    @Test
    public void thePopup() {
        assertEquals(1.20, ForgeLevelParser.moveMastery(Fixtures.boxes("0f238afb")), 1e-9);
        assertEquals(1.20, ForgeLevelParser.moveMastery(Fixtures.words("0f238afb")), 1e-9);
    }

    /** The mastery grid behind it has only "Lvl N" tiles, no title: nothing read. */
    @Test
    public void theGridAloneIsNothing() {
        assertEquals(-1, ForgeLevelParser.moveMastery(Fixtures.boxes("05840a38")), 1e-9);
        assertEquals(-1, ForgeLevelParser.moveMastery(Fixtures.words("05840a38")), 1e-9);
    }

    @Test
    public void readsTheValue() {
        assertEquals(1.20, ForgeLevelParser.moveMastery(Arrays.asList(b("Movement Speed", 300, 900), b("Lvl 4", 450, 980),
                b("x1.20 > x1.25", 400, 1100))), 1e-9);
    }

    @Test
    public void theLevelAloneIsEnough() {
        // Movement Speed mastery: 1.00 + 0.05 a level
        assertEquals(1.20, ForgeLevelParser.moveMastery(Arrays.asList(b("Movement Speed", 300, 900), b("Lvl 4", 450, 980))), 1e-9);
        assertEquals(2.00, ForgeLevelParser.moveMastery(Arrays.asList(b("Movement Speed", 300, 900), b("Lv20", 450, 980))), 1e-9);
    }

    @Test
    public void anItemStatIsNoTitle() {
        assertEquals(-1, ForgeLevelParser.moveMastery(Arrays.asList(b("+3.20% Movement Speed", 300, 900), b("Lvl 104", 450, 980))), 1e-9);
    }
}
