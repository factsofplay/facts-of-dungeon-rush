package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * An opponent's gear from her eight item popups (OtherItemTest.IDS): all eight read, and seven of them. Apart from
 * OtherItemTest because these are its slow cases (glyph templates, simulated fights), so they run in another test JVM.
 */
public class OpponentGearTest {

    /** On the maintainer's phone (2026-11-16) seven of the eight were read, not the cloak: her tiles are clear, so the gear stands. */
    @Test
    public void sevenOfEight() throws Exception {
        // her tile levels from templates learned on the other screenshots
        GlyphReaderTest.learnExcept("img/profile_oppa_20261115.png");
        ProfileParser.Profile p;
        try {
            p = OtherPetTest.opponentA();
        } finally {
            GlyphReaderTest.forget();
        }
        for (int i = 0; i < 7; i++) {
            OtherItemParser.OtherItem o = OtherItemParser.parse(Fixtures.words(OtherItemTest.IDS[i]));
            p.knownItems.put(o.slot, o.values());
        }
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(289.1e3, e.fighter.hit, 3e3);
        assertTrue(e.notes.toString(), e.notes.toString().contains("7/8 read from item popups (missing: Cape); the profile power"));
        // the cloak's lines as ML Kit may give them: no "+", a split percent sign
        java.util.List<PickParser.Box> b = new java.util.ArrayList<>();
        for (PickParser.Box x : Fixtures.words("882accce")) b.add(new PickParser.Box(x.text.replace("+33.6%", "33.6%"), x.l, x.t, x.r, x.b));
        assertEquals(33.6, OtherItemParser.parse(b).capePct, 1e-9);
    }

    @Test
    public void opponentAFromHerItems() throws Exception {
        ProfileParser.Profile p = OtherPetTest.opponentA();
        for (String id : OtherItemTest.IDS) {
            OtherItemParser.OtherItem o = OtherItemParser.parse(Fixtures.words(id));
            p.knownItems.put(o.slot, o.values());
            if (o.slot == Slot.WEAPON) p.knownWeapon = o.name;
        }
        p.petLevels.put("Arcane Paw", 1); p.petLevels.put("Blaze Tail", 33); p.petLevels.put("Storm Eye", 31);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        assertEquals(289.1e3, e.fighter.hit, 2e3);
        assertEquals(930.3e3, e.fighter.maxHp, 6e3);
        assertTrue(e.notes.toString(), e.notes.toString().contains("the items were used"));
        assertEquals("Blizzard Greatsword", e.weapon);
        assertTrue(e.sigma < 0.1);
        PvpSim.Fighter me = PvpSim.of(RarityTieTest.now());
        assertTrue(PvpSim.simulateUncertain(me, e.fighter, e.sigma, 2000, 1).win < 0.1);
    }
}
