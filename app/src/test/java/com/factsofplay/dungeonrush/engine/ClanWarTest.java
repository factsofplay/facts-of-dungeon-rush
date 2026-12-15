package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/**
 * Clan war (2026-11-15): the Battle tab's enemy cards (a name, "1.49q", "50 pts") and a target's profile, which has
 * only Block and Add Friend (no Report).
 */
public class ClanWarTest {

    static String rows(List<ChallengeParser.Row> rows) {
        StringBuilder sb = new StringBuilder();
        for (ChallengeParser.Row r : rows) sb.append(r.name).append(' ').append(PvpSim.k(r.power)).append(' ').append(r.stars).append("; ");
        return sb.toString();
    }

    static String cards() {
        return String.format("%s 1.49q 50; %s 357.58T 50; %s 344.17T 50; ", Fixtures.name("oppg"), Fixtures.name("oppac"),
                Fixtures.name("oppad"));
    }

    @Test
    public void enemyCards() {
        for (boolean words : new boolean[]{false, true}) {
            List<PickParser.Box> b = words ? Fixtures.words("50171345") : Fixtures.boxes("50171345");
            assertNull(ChallengeParser.parse(b, 1182));
            List<ChallengeParser.Row> rows = ChallengeParser.parseClanWar(b, 1182);
            // the fourth card is cut by the buttons at the bottom: no power read, left out
            assertEquals("words " + words, cards(), rows(rows));
            assertTrue(rows.get(0).clan);
            assertTrue(rows.get(0).starsRead);
            assertFalse(ProfileParser.isProfileContext(b));
        }
        // scrolled: "Ends in" off screen, the top bar's own name and power must not become a card
        java.util.List<PickParser.Box> scrolled = new java.util.ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("50171345")) if (!b.text.startsWith("Ends")) scrolled.add(b);
        assertEquals(cards(), rows(ChallengeParser.parseClanWar(scrolled, 1182)));
        // the league's opponent list is not a clan war
        assertNull(ChallengeParser.parseClanWar(Fixtures.words("63f65b15"), 1182));
    }

    @Test
    public void targetProfileWithoutReport() {
        for (boolean words : new boolean[]{false, true}) {
            List<PickParser.Box> b = words ? Fixtures.words("97cab86f") : Fixtures.boxes("97cab86f");
            assertTrue(ProfileParser.isProfileContext(b));
            ProfileParser.Profile p = ProfileParser.parse(b, 1182, 2576);
            assertNotNull(p);
            assertEquals(Fixtures.name("oppg"), p.name);
            assertEquals(1.49e15, p.power, 1e12);
            assertEquals(12, p.stats.size());
            assertEquals(241.11, p.stats.get(Item.CRIT_DAMAGE), 1e-9);
            assertEquals(2.67, p.stats.get(Item.BLOCK), 1e-9);
            // the Block button, not the "+2.67% Block Chance" line, ends the stat area
            assertEquals(2326, p.buttonsTop);
        }
    }

    /** Tiles, runes and pets from the pixels, then the usual estimate: the same fight as the league's. */
    @Test
    public void targetIsSimulated() throws Exception {
        ProfileParser.Profile p = ProfileParser.parse(Fixtures.words("97cab86f"), 1182, 2576);
        BadgeSampler.Pixels px = EnchantScreenTest.image("img/profile_oppg_clanwar_20261115.png");
        assertFalse(ProfileParser.dimmed(p, px));
        ProfileParser.samplePixels(p, px);
        StringBuilder t = new StringBuilder();
        for (ProfileParser.Tile x : p.tiles) t.append(x).append("; ");
        System.out.println("opponent G: " + t + " pets " + p.pets.size());
        for (ProfileParser.Tile x : p.tiles) assertNotNull(t.toString(), x.rarity);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        PvpSim.Fighter me = PvpSim.of(OwnCheckTest.build(true));
        PvpSim.Result r = PvpSim.simulateUncertain(me, e.fighter, e.sigma, 500, 1);
        System.out.println("opponent G: " + e.describe() + " -> win " + r.win);
        assertTrue(r.win >= 0 && r.win <= 1);
    }

    /** "Block Chance" in a stat line is no Block button: a profile needs its buttons. */
    @Test
    public void blockStatIsNoButton() {
        List<PickParser.Box> b = new java.util.ArrayList<>();
        for (PickParser.Box x : Fixtures.words("97cab86f")) if (!(x.text.equals("Block") && x.t > 2300)) b.add(x);
        assertFalse(ProfileParser.isProfileContext(b));
    }
}
