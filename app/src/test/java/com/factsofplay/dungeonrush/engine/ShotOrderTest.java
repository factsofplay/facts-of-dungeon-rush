package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;
import org.junit.Test;

public class ShotOrderTest {
    @Test
    public void rarerLeftFirstLowerLeftNever() {
        assertEquals(0, ShotOrder.rank(false, false, "Artifact", "Mythic", false));
        // 2026-11-18 14:16:50: Frost Shield (Ancient) next to Wild Quiver (Artifact), kept the quiver
        assertEquals(1, ShotOrder.rank(true, false, "Artifact", "Ancient", false));
        assertEquals(" [RARER, NOT TAKEN]", ShotOrder.tag(true, "Artifact", "Ancient", false, false));
        // Sacred Spear (Artifact) next to Ice Javelin (Ancient), kept the javelin: not worth a look
        assertEquals(-1, ShotOrder.rank(true, false, "Ancient", "Artifact", false));
        assertEquals(-1, ShotOrder.rank(true, true, "Ancient", "Artifact", false));
        // moving down a rarity is worth a look
        assertEquals(3, ShotOrder.rank(true, false, "Ancient", "Artifact", true));
        assertEquals(2, ShotOrder.rank(true, true, "Artifact", "Artifact", false));
        assertEquals(3, ShotOrder.rank(true, false, "Artifact", "Ancient", true));
        assertEquals(3, ShotOrder.rank(true, false, null, "Ancient", false));
        // 14:16:13: Ice Dagger [Melee] next to Ice Javelin [Range] with the focus on ranged, kept the javelin
        assertEquals(-1, ShotOrder.rank(true, true, "Ancient", "Ancient", false, true));
        assertEquals(-1, ShotOrder.rank(true, false, "Artifact", "Ancient", false, true));
        assertEquals("", ShotOrder.tag(true, "Artifact", "Ancient", false, true));
    }
}
