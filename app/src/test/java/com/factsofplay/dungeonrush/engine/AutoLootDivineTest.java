package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.junit.Test;

/**
 * Report 1834 (2026-12-09): Immortal and Divine ticked, "Kept: 3.13%" = 3.12 + 0.01, which Immortal alone (3.12) fits
 * too; the "Immortal" name not read on its swirls. Never read until the ticks were looked at.
 */
public class AutoLootDivineTest {

    @Test
    public void ticksTellImmortalAndDivine() throws Exception {
        List<PickParser.Box> bs = Fixtures.boxes("autoloot_divine_no_immortal");
        assertNull("the shares alone cannot tell", AutoLootParser.parse(bs, null));
        BadgeSampler.Pixels img = TestImage.load("img/autoloot_divine_20261209.png");
        AutoLootParser.Result r = AutoLootParser.parse(bs, img);
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(new TreeSet<>(Arrays.asList(ItemMath.tier("Immortal"), ItemMath.tier("Divine"))), r.keepTiers);
        assertEquals(3.12, r.shares[ItemMath.tier("Immortal")], 1e-9);
        assertEquals(Boolean.FALSE, r.filterOn);
        assertEquals(3.93, r.exceptional, 1e-9);
    }
}
