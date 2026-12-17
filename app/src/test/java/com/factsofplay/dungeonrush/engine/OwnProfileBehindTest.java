package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * Issue #12: my profile popup gave another check result with the Companions page behind it than with the battle
 * behind it. The page behind shows at the popup's sides, and its words on the rows of Double Hit ("Lvl 7:") and Mega
 * Crit ("Sun") went in front of those stat lines: both were read as 0.00% and reported as differences.
 * e43ea367: Companions page behind; d024b9dd: the battle behind (2026-12-17, 1272 x 2772).
 */
public class OwnProfileBehindTest {
    static Map<String, Double> stats(List<PickParser.Box> boxes) {
        ProfileParser.Profile p = ProfileParser.parseOwn(boxes, 1272, 2772);
        assertNotNull(p);
        assertEquals("mloqr", p.name);
        return p.stats;
    }

    @Test
    public void thePageBehindThePopupDoesNotChangeItsStats() {
        for (boolean words : new boolean[]{false, true}) {
            Map<String, Double> battle = stats(words ? Fixtures.words("d024b9dd") : Fixtures.boxes("d024b9dd"));
            Map<String, Double> companions = stats(words ? Fixtures.words("e43ea367") : Fixtures.boxes("e43ea367"));
            assertEquals(11, battle.size());
            assertEquals(100.15, companions.getOrDefault(Item.DOUBLE_HIT, 0.0), 1e-6);
            assertEquals(8.01, companions.getOrDefault(Item.MEGA_CRIT, 0.0), 1e-6);
            assertEquals(battle, companions);
        }
    }

    @Test
    public void wordsBesideThePopupAreNotItsText() {
        // a stat row with a word of the screen behind at each side
        List<PickParser.Box> boxes = Fixtures.boxes("d024b9dd");
        boxes.addAll(Arrays.asList(new PickParser.Box("Lvl", 26, 2054, 100, 2091), new PickParser.Box("7:", 106, 2054, 157, 2091),
                new PickParser.Box("x39", 1124, 2242, 1209, 2285)));
        assertEquals(stats(Fixtures.boxes("d024b9dd")), stats(boxes));
    }
}
