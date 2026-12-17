package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/**
 * Issue #11 (2026-12-17 08:11): the maintainer's Celestial wing went from Lvl 78 to 79 on the Wings screen. 9bd14d12 is the
 * popup before Upgrade (Lvl 78, Health 2.06M, Damage 617.59K, 12/10 stones); d04f853f the frame after it, stats already
 * 2.07M / 621.86K but the label read "78" (2/10 stones), stored as Lvl 78; 83f8ad38 the popup opened again, Lvl 79 with
 * the same stats, which the app called "no change". 9afd1556 is the user's own profile in between: Wing Lvl 79.
 */
public class WingLevelTest {
    static final String BEFORE = "9bd14d12", UPGRADED_OLD_LABEL = "d04f853f", REOPENED = "83f8ad38", PROFILE = "9afd1556";

    static DetailParser.Detail read(String id) {
        DetailParser.Detail d = DetailParser.parse(Fixtures.boxes(id));
        assertNotNull(id + " " + DetailParser.lastFailure, d);
        assertEquals(Slot.WINGS, d.slot);
        assertTrue(d.equipped);
        assertEquals("Celestial", d.item.name);
        assertEquals("Immortal", d.item.rarity);
        return d;
    }

    @Test
    public void framesReadAsTheyShow() {
        DetailParser.Detail a = read(BEFORE), b = read(UPGRADED_OLD_LABEL), c = read(REOPENED);
        assertEquals(78, a.item.level);
        assertEquals(617590, a.item.flatDamage, 1);
        assertEquals(78, b.item.level);
        assertEquals(621860, b.item.flatDamage, 1);
        assertEquals(79, c.item.level);
        assertEquals(b.item.describe(), c.item.describe());   // only the level tells them apart
    }

    /** The reading with the new level is stored, though its stats equal the stored ones. */
    @Test
    public void newLevelWithSameStatsIsStored() {
        Build build = Build.defaults();
        build.items.put(Slot.WINGS, read(BEFORE).item);
        assertTrue(DetailParser.apply(build, read(UPGRADED_OLD_LABEL)));
        assertEquals(78, build.items.get(Slot.WINGS).level);
        assertTrue("Lvl 79 with the stats already stored", DetailParser.apply(build, read(REOPENED)));
        assertEquals(79, build.items.get(Slot.WINGS).level);
        assertFalse(DetailParser.apply(build, read(REOPENED)));   // opened again: no change now
    }

    /** In one opening, the label turning from 78 to 79 a frame after the stats is a new reading for the 2-frame rule. */
    @Test
    public void levelIsPartOfTheReading() {
        assertNotEquals(read(UPGRADED_OLD_LABEL).sig(), read(REOPENED).sig());
        assertEquals(read(REOPENED).sig(), read(REOPENED).sig());
    }

    /** A frame where the level label was not read (0) or the rarity was not read says nothing about them. */
    @Test
    public void unreadLevelOrRarityIsNoChange() {
        Build build = Build.defaults();
        build.items.put(Slot.WINGS, read(REOPENED).item);
        DetailParser.Detail d = read(REOPENED);
        d.item.level = 0;
        assertFalse(DetailParser.apply(build, d));
        d.item.rarity = "";
        assertFalse(DetailParser.apply(build, d));
        assertEquals(79, build.items.get(Slot.WINGS).level);
        DetailParser.Detail other = read(REOPENED);
        other.item.rarity = "Divine";
        assertTrue(DetailParser.apply(build, other));
    }

    /** After the reopened popup, the user's own profile finds no wing level difference. */
    @Test
    public void profileAgreesAfterward() {
        ProfileParser.Profile p = ProfileParser.parseOwn(Fixtures.boxes(PROFILE), 1272, 2772);
        assertNotNull(p);
        Build build = Build.defaults();
        build.items.put(Slot.WINGS, read(UPGRADED_OLD_LABEL).item);
        String level = T.m("own.level", T.m("slot." + Slot.WINGS.name()), 79, 78).en();
        assertTrue(texts(OwnCheck.compare(build, p)).contains(level));
        DetailParser.apply(build, read(REOPENED));
        assertFalse(texts(OwnCheck.compare(build, p)).contains("Wing level"));
    }

    static String texts(List<T.Msg> l) {
        StringBuilder sb = new StringBuilder();
        for (T.Msg m : l) sb.append(m.en()).append('\n');
        return sb.toString();
    }
}
