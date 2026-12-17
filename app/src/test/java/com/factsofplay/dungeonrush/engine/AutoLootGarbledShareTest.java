package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.junit.Test;

/**
 * Report 0805 (2026-12-10): while the user ticked rarities on and off, a third of the frames were not read. ML Kit had
 * garbled a tile's share ("40.87" without its %, "56.00l%", "40.87lo"), so the tile was skipped and the kept share
 * matched no set of the others.
 */
public class AutoLootGarbledShareTest {

    @Test
    public void garbledSharesAreShares() {
        assertEquals(40.87, AutoLootParser.share("40.87"), 1e-9);
        assertEquals(56.00, AutoLootParser.share("56.00l%"), 1e-9);
        assertEquals(40.87, AutoLootParser.share("40.87lo"), 1e-9);
        assertEquals(0.01, AutoLootParser.share("O.01%"), 1e-9);
        assertEquals(3.12, AutoLootParser.share("3.12%"), 1e-9);
        // not shares: the power, the gold, a level
        assertNull(AutoLootParser.share("63.00K"));
        assertNull(AutoLootParser.share("20.0OT"));
        assertNull(AutoLootParser.share("85"));
    }

    @Test
    public void artifactWithoutItsPercentIsRead() throws Exception {
        // the frame at 08:04:15: Artifact and Divine ticked, "Kept: 4O.88%" = 40.87 + 0.01 (Artifact alone, 40.87,
        // fits too: the ticks tell)
        List<PickParser.Box> bs = Fixtures.boxes("autoloot_mlkit_no_pct_0805");
        AutoLootParser.Result r = AutoLootParser.parse(bs, TestImage.load("img/autoloot_artifact_divine_0805.png"));
        assertNotNull(AutoLootParser.lastFailure, r);
        assertEquals(new TreeSet<>(Arrays.asList(ItemMath.tier("Artifact"), ItemMath.tier("Divine"))), r.keepTiers);
        assertEquals(40.87, r.shares[ItemMath.tier("Artifact")], 1e-9);
        assertEquals(40.88, r.kept, 1e-9);
    }
}
