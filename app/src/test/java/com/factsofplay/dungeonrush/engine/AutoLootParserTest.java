package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.junit.Test;

/** The maintainer's Auto Loot popup on 2026-11-30 at forge 75: Artifact 89.68%, Ancient 10.00%, Immortal 0.32% ticked, Filter off. */
public class AutoLootParserTest {
    static final int IMMORTAL = ItemMath.tier("immortal"), ANCIENT = ItemMath.tier("ancient"), ARTIFACT = ItemMath.tier("artifact");

    @Test
    public void onlyImmortalKeptFilterOff() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/autoloot_filter_off_20261130.png");
        for (List<PickParser.Box> b : Arrays.asList(Fixtures.boxes("autoloot_ancient_off"), Fixtures.words("autoloot_ancient_off"))) {
            AutoLootParser.Result r = AutoLootParser.parse(b, px);
            assertNotNull(AutoLootParser.lastFailure, r);
            assertEquals(new TreeSet<>(Arrays.asList(IMMORTAL)), r.keepTiers);
            assertEquals(0.32, r.kept, 1e-9);
            assertEquals(89.68, r.shares[ARTIFACT], 1e-9);
            assertEquals(10.00, r.shares[ANCIENT], 1e-9);
            assertEquals(Boolean.FALSE, r.filterOn);
        }
    }

    /** The same tiles with another sum: the ticked set follows "Kept". */
    @Test
    public void ancientAndImmortalKept() {
        List<PickParser.Box> b = new ArrayList<>();
        for (PickParser.Box x : Fixtures.boxes("autoloot_ancient_off"))
            b.add(x.text.startsWith("Kept") ? new PickParser.Box("Kept: 10.32% of drops", x.l, x.t, x.r, x.b) : x);
        AutoLootParser.Result r = AutoLootParser.parse(b, null);
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(new TreeSet<>(Arrays.asList(ANCIENT, IMMORTAL)), r.keepTiers);
        assertNull("no pixels: the switch is not guessed", r.filterOn);
    }

    /** An older screenshot (forge 47): Legendary off, Mythic + Artifact kept (14.50%), Filter on (green track, blue knob). */
    @Test
    public void olderPopupWithFilterOn() throws Exception {
        BadgeSampler.Pixels px = TestImage.load("img/autoloot_filter_on_7987d5f5.png");
        for (List<PickParser.Box> b : Arrays.asList(Fixtures.boxes("7987d5f5"), Fixtures.words("7987d5f5"))) {
            AutoLootParser.Result r = AutoLootParser.parse(b, px);
            assertNotNull(AutoLootParser.lastFailure, r);
            assertEquals(new TreeSet<>(Arrays.asList(ItemMath.tier("mythic"), ARTIFACT)), r.keepTiers);
            assertEquals(Boolean.TRUE, r.filterOn);
        }
    }

    /** ML Kit on the maintainer's new phone (1272x2772) read the Immortal share as "O.32%": it is still 0.32. */
    @Test
    public void letterOForZero() {
        AutoLootParser.Result r = AutoLootParser.parse(Fixtures.boxes("autoloot_mlkit_o32"), null);
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(new TreeSet<>(Arrays.asList(IMMORTAL)), r.keepTiers);
        assertEquals(0.32, r.shares[IMMORTAL], 1e-9);
        assertEquals("0.32%", AutoLootParser.num("O.32%"));
        assertEquals("kept:0.32%ofdrops", AutoLootParser.num("kept:o.32%ofdrops"));
    }

    /** One stray Artifact among Immortals (08:47 that day): the floor stays Immortal. */
    @Test
    public void oneStrayFindDoesNotMoveTheFloor() {
        assertEquals(IMMORTAL, DropModel.floor(Arrays.asList(ARTIFACT, IMMORTAL, IMMORTAL, IMMORTAL)));
        assertEquals(ANCIENT, DropModel.floor(Arrays.asList(IMMORTAL, ANCIENT, ANCIENT, ARTIFACT)));
        assertEquals(ARTIFACT, DropModel.floor(Arrays.asList(ARTIFACT, IMMORTAL)));
    }

    @Test
    public void otherScreensAreNotIt() {
        assertFalse(AutoLootParser.looksLike(Fixtures.boxes("1ddaa984")));
        assertNull(AutoLootParser.parse(Fixtures.boxes("1ddaa984"), null));
    }

    /** Read from the popup, the drop model keeps only Immortals and no sub stat filter, whatever the history says. */
    @Test
    public void dropModelTakesWhatThePopupShows() {
        DropModel.Settings on = DropModelTest.settings();
        on.forgeLevel = 75;
        on.keepTiers = DropModel.range(ANCIENT, 9);
        List<Strategy.PoolItem> history = DropModel.pool(DropModelTest.build(), on, 250, 5);
        DropModel.Settings s = DropModel.estimate(DropModelTest.build(), history, 75, 108, new TreeSet<>(Arrays.asList(IMMORTAL)), Boolean.FALSE);
        assertEquals(new TreeSet<>(Arrays.asList(IMMORTAL)), s.keepTiers);
        assertTrue(s.keep.isEmpty());
        assertTrue(DropModel.describe(s), DropModel.describe(s).contains("kept Immortal (read from Auto Loot)"));
        for (Strategy.PoolItem p : DropModel.pool(DropModelTest.build(), s, 50, 6)) assertEquals("immortal", p.item.rarity);
        assertEquals(0.0032, DropModel.keptShare(DropModelTest.build(), s), 1e-9);   // the popup's "Kept: 0.32% of drops"
        assertEquals(1500, DropModel.pool(DropModelTest.build(), s, 1500, 7).size());   // a full pool even at 0.32%
    }

    /**
     * The popup at player level 80+ has an "Exceptional Items 0.76%" row with Keep / Only switches under it
     * (2026-12-04 screenshot; boxes placed where the words are on it, the ML Kit frames of it not seen yet).
     */
    @Test
    public void exceptionalRow() {
        List<PickParser.Box> b = new java.util.ArrayList<>(Fixtures.boxes("autoloot_ancient_off"));
        assertEquals(-1, AutoLootParser.parse(b, null).exceptional, 0);
        b.add(new PickParser.Box("Exceptional Items", 193, 1262, 525, 1304));
        b.add(new PickParser.Box("0.76%", 840, 1264, 985, 1308));
        b.add(new PickParser.Box("Keep Exceptional", 290, 1345, 545, 1382));
        b.add(new PickParser.Box("Only Exceptional", 290, 1428, 540, 1465));
        AutoLootParser.Result r = AutoLootParser.parse(b, null);
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(0.76, r.exceptional, 1e-9);
        // ML Kit's words, "O.76%" with a letter O
        List<PickParser.Box> w = new java.util.ArrayList<>(Fixtures.boxes("autoloot_ancient_off"));
        w.add(new PickParser.Box("Exceptional", 193, 1262, 395, 1304));
        w.add(new PickParser.Box("Items", 410, 1262, 525, 1304));
        w.add(new PickParser.Box("O.76%", 840, 1264, 985, 1308));
        assertEquals(0.76, AutoLootParser.parse(w, null).exceptional, 1e-9);
    }

    /** An Exceptional share puts its own sub stats on that share of the drawn items, none without it. */
    @Test
    public void exceptionalInThePool() {
        Build b = new Build();
        DropModel.Settings s = new DropModel.Settings();
        s.forgeLevel = 77;
        s.keepTiers = new java.util.HashSet<>(java.util.Collections.singleton(ItemMath.tier("Immortal")));
        java.util.Random rng = new java.util.Random(5);
        int n = 0, ex = 0;
        for (int i = 0; i < 20000; i++) {
            Strategy.PoolItem p = DropModel.sample(b, s, rng, true);
            if (p == null) continue;
            n++;
            if (p.item.hasExceptional()) ex++;
        }
        assertEquals(0, ex);
        s.exceptional = 0.05;
        rng = new java.util.Random(5);
        n = 0; ex = 0;
        for (int i = 0; i < 20000; i++) {
            Strategy.PoolItem p = DropModel.sample(b, s, rng, true);
            if (p == null) continue;
            n++;
            if (p.item.hasExceptional()) ex++;
        }
        assertEquals(0.05, ex / (double) n, 0.006);
    }

    /** An ML Kit frame of the popup with the Exceptional row (2026-12-04 14:42, v188 read it: 0.76%). */
    @Test
    public void exceptionalRowRealFrame() {
        AutoLootParser.Result r = AutoLootParser.parse(Fixtures.boxes("autoloot_exceptional_20261204"), null);
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(0.76, r.exceptional, 1e-9);
        assertEquals(1.00, r.kept, 1e-9);
        assertEquals(java.util.Collections.singleton(ItemMath.tier("Immortal")), r.keepTiers);
    }
}
