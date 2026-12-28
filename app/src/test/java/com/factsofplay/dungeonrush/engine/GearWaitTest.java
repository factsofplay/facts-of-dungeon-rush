package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Test;

/** GearWait's rules, and the app's own texts of it on the frames the app reads (the screens: AutoPickWaitTest). */
public class GearWaitTest {
    static final int W = 1272, H = 2772;

    @After
    public void english() { T.setLang(T.EN); }

    static ProfileParser.Profile profile() {
        ProfileParser.Profile p = ProfileParser.parseOwn(Fixtures.boxes("own_profile_20261228"), W, H);
        assertNotNull(p);
        assertTrue(p.statsComplete());
        return p;
    }

    /** One item that holds everything the profile shows, short of the given amounts. */
    static Build build(Object... less) {
        Build b = Build.defaults();
        b.items.clear();
        Item it = Item.of("Undying Ring", 153600, 0).rarity("Immortal");
        it.level = 104;
        it.pct.putAll(profile().stats);
        for (int i = 0; i < less.length; i += 2) it.pct.merge((String) less[i], -(Double) less[i + 1], Double::sum);
        b.items.put(Slot.RING, it);
        return b;
    }

    static Item grown(Build b, Object... more) {
        Item it = b.items.get(Slot.RING).copy();
        for (int i = 0; i < more.length; i += 2) it.pct.merge((String) more[i], (Double) more[i + 1], Double::sum);
        return it;
    }

    static GearWait after(GearWait w, Build b, Item now) {
        Build c = b.copy();
        Item before = c.items.put(Slot.RING, now);
        return w.afterItem(before, now, c, "");
    }

    @Test
    public void onlyMoreOnTheProfileStartsIt() {
        assertNull(GearWait.afterProfile(null, build(), profile(), "", 1));
        assertNull("within the tolerance", GearWait.afterProfile(null, build(Item.DAMAGE, 0.04), profile(), "", 1));
        assertNull("less on the profile", GearWait.afterProfile(null, build(Item.DAMAGE, -9.0), profile(), "", 1));
        GearWait w = GearWait.afterProfile(null, build(Item.DAMAGE, 9.36), profile(), "", 5);
        assertEquals("Damage", w.stats().en());
        assertEquals("the same wait", 5, GearWait.afterProfile(w, build(Item.DAMAGE, 9.36), profile(), "", 9).since);
    }

    /** A stat shown with a minus: more of it is a bigger minus. */
    @Test
    public void aMinusStatCountsByItsSize() {
        ProfileParser.Profile p = profile();
        p.stats.put(Item.COMP_COOLDOWN, -5.66);
        GearWait w = GearWait.afterProfile(null, build(), p, "", 1);
        assertNotNull(w);
        assertNull(after(w, build(), grown(build(), Item.COMP_COOLDOWN, -5.66)));
        p.stats.put(Item.COMP_COOLDOWN, 0.0);
        assertNull("less of it", GearWait.afterProfile(null, build(Item.COMP_COOLDOWN, 5.66), p, "", 1));
    }

    @Test
    public void theSameItemWithTheMissingAmountEndsIt() {
        Build b = build(Item.CRIT_DAMAGE, 73.77, Item.DAMAGE, 9.36);
        GearWait w = GearWait.afterProfile(null, b, profile(), "", 1);
        assertSame("nothing grew", w, after(w, b, grown(b)));
        assertSame("more than was missing", w, after(w, b, grown(b, Item.CRIT_DAMAGE, 90.0)));
        assertSame("less of it", w, after(w, b, grown(b, Item.CRIT_DAMAGE, -5.0)));
        Item other = grown(b, Item.CRIT_DAMAGE, 73.77);
        other.level = 103;
        assertSame("another ring", w, after(w, b, other));
        GearWait one = after(w, b, grown(b, Item.CRIT_DAMAGE, 73.77));
        assertEquals("Damage", one.stats().en());
        for (int[] lv : new int[][]{{0, 104}, {104, 0}}) {   // the level badge not read on one of the two readings
            Item stored = grown(b), read = grown(b, Item.CRIT_DAMAGE, 73.77);
            stored.level = lv[0];
            read.level = lv[1];
            Build c = b.copy();
            c.items.put(Slot.RING, read);
            assertEquals("Damage", w.afterItem(stored, read, c, "").stats().en());
        }
        // in two items' lines
        GearWait half = after(one, b, grown(b, Item.DAMAGE, 5.0));
        assertTrue(half.describe(), half.describe().startsWith("Damage +4.36 (profile 31.24, stored 26.88)"));
        assertNull(after(half, b, grown(b, Item.DAMAGE, 4.36)));
    }

    /** The two reasons in one wait: a stat of the profile and an item short of a line. */
    @Test
    public void bothReasonsMustBeGone() {
        Build b = build(Item.CRIT_DAMAGE, 73.77);
        Item gloves = OwnCheckTest.it("Crimson Gloves", 73500, 0, "Immortal", 15);
        b.items.put(Slot.GLOVES, gloves);
        GearWait w = GearWait.afterProfile(null, b, profile(), "", 1);
        GearWait onlyGloves = after(w, b, grown(b, Item.CRIT_DAMAGE, 73.77));
        assertEquals("the stored Gloves is short of a line", onlyGloves.describe());
        b.items.put(Slot.GLOVES, OwnCheckTest.it("Dread Gloves", 73500, 0, "Immortal", 20, Item.BLOCK, 1.0, Item.HEALTH, 2.0, Item.DAMAGE, 3.0));
        assertNull("a whole item in the slot", onlyGloves.afterItem(gloves, b.items.get(Slot.GLOVES), b, ""));
        GearWait stat = w.afterItem(gloves, b.items.get(Slot.GLOVES), b, "");
        assertTrue(stat.describe(), stat.describe().startsWith("Crit Damage +73.77") && !stat.describe().contains("Gloves"));
    }

    @Test
    public void itIsKeptAsText() {
        GearWait w = GearWait.afterProfile(null, build(Item.CRIT_DAMAGE, 73.77), profile(), "", 1234);
        GearWait r = GearWait.parse(w.json().toString());
        assertEquals(1234, r.since);
        assertEquals(w.describe(), r.describe());
        assertEquals(w.left().en(), r.left().en());
        assertNull(GearWait.parse(null));
        assertNull(GearWait.parse("{}"));
        assertNull(GearWait.parse("broken"));
    }

    /** A lower stat may hide the missing line in the sum: it ends no wait and accepts no short item, and starts none by itself. */
    @Test
    public void aLowerStatKeepsTheWaitButStartsNone() {
        Build lower = build(Item.MELEE, -0.15);
        assertNull(GearWait.afterProfile(null, lower, profile(), "", 1));
        GearWait w = GearWait.afterProfile(null, build(Item.CRIT_DAMAGE, 73.77), profile(), "", 1);
        GearWait on = GearWait.afterProfile(w, lower, profile(), "", 2);
        assertNotNull(on);
        assertEquals(1, on.since);
        assertEquals("Auto-pick stays paused until the stored gear matches the profile. On your profile, open your items one by one", on.started().en());
        assertEquals(on.started().en(), GearWait.parse(on.json().toString()).started().en());
        assertNull("no stat differs", GearWait.afterProfile(on, build(), profile(), "", 3));
        // an item known to be short, nothing missing in the sums: starts at the profile too
        lower.items.put(Slot.GLOVES, OwnCheckTest.it("Crimson Gloves", 73500, 0, "Immortal", 15));
        GearWait s = GearWait.afterProfile(null, lower, profile(), "", 1);
        assertNotNull(s);
        assertNull("its count accepted before", GearWait.afterProfile(null, lower, profile(), GearWait.accepted(lower), 1));
    }

    /** Each row of the profile's list lost in turn: not a complete reading, so nothing moves. */
    @Test
    public void aReadingShortOfARowMovesNothing() {
        List<Object[]> rows = new ArrayList<>(profile().statLines);
        assertEquals(12, rows.size());
        GearWait w = GearWait.afterProfile(null, build(Item.CRIT_DAMAGE, 73.77), profile(), "", 1);
        for (Object[] row : rows) {
            List<PickParser.Box> less = new ArrayList<>();
            for (PickParser.Box b : Fixtures.boxes("own_profile_20261228")) if (Math.abs(b.cy() - (Integer) row[2]) > 12) less.add(b);
            ProfileParser.Profile p = ProfileParser.parseOwn(less, W, H);
            assertNotNull(p);
            assertFalse((String) row[0], p.statsComplete());
            assertSame(w, GearWait.afterProfile(w, build(), p, "", 2));
            assertNull(GearWait.afterProfile(null, build(Item.CRIT_DAMAGE, 73.77), p, "", 2));
        }
    }

    /**
     * An opponent's Druid Cloak of report 36: +35.6% / +35.6%, then +9.02% Health and +9.22% Damage. Such a cloak on me
     * gives no difference: its main stat is the popup's first line.
     */
    @Test
    public void aCloakWithADamageAndAHealthSubStat() {
        List<PickParser.Box> col = new ArrayList<>();
        int y = 100;
        for (String s : new String[]{"Epic", "Druid Cloak", "+35.6% Damage", "+35.6% Health", "+9.02% Health", "+9.22% Damage"})
            col.add(new PickParser.Box(s, 0, y += 60, 300, y + 36));
        Item cloak = PickParser.parseColumn(col);
        assertEquals(44.82, cloak.get(Item.DAMAGE), 1e-6);
        assertEquals(44.62, cloak.get(Item.HEALTH), 1e-6);
        Build b = build(Item.DAMAGE, 9.22, Item.HEALTH, 9.02);
        b.items.put(Slot.CLOAK, cloak);
        assertNull(GearWait.afterProfile(null, b, profile(), "", 1));
        java.util.Map<String, Double> on = OwnCheck.expectedStats(b);
        assertEquals(profile().stats.get(Item.DAMAGE), on.get(Item.DAMAGE), 1e-6);
        assertEquals(profile().stats.get(Item.HEALTH), on.get(Item.HEALTH), 1e-6);
        // stored without its text: what of its Damage and Health is on the profile is not known, so they start nothing
        cloak.raw = "";
        assertNull(GearWait.afterProfile(null, b, profile(), "", 1));
        b.items.get(Slot.RING).pct.remove(Item.CRIT_DAMAGE);
        assertEquals("Crit Damage", GearWait.afterProfile(null, b, profile(), "", 1).stats().en());
    }

    @Test
    public void whatItSays() {
        GearWait w = GearWait.afterProfile(null, build(Item.CRIT_DAMAGE, 73.77, Item.DAMAGE, 9.36, Item.HEALTH, 8.63), profile(), "", 1);
        String en = w.left().en();
        assertTrue(en, en.endsWith(", +1. On your profile, open your items one by one"));
        T.Msg level = T.m("own.level", T.m("slot.WINGS"), 79, 78), power = T.m("own.power", "1", "2"), dmg = T.m("own.stat", "Damage", T.p2(1), T.p2(1));
        assertEquals("the ones it does not tell itself", List.of(level), w.others(Arrays.asList(power, dmg, level)));
        assertTrue(w.left().in(T.TR), w.left().in(T.TR).startsWith("Oto seç durdu, seçim sende. Kayıtlı ekipmanda eksik: "));
    }

    // ---- the captured frames show the app's own notice ----

    static List<T.Msg> texts() {
        List<T.Msg> out = new ArrayList<>();
        Build many = build(Item.CRIT_DAMAGE, 73.77, Item.CRIT_CHANCE, 9.48, Item.DOUBLE_HIT, 35.38), ring = build();
        Item it = ring.items.get(Slot.RING);
        it.pct.clear();
        it.add(Item.LIFESTEAL, 13.67).add(Item.HEALTH, 8.63);
        for (GearWait w : new GearWait[]{GearWait.afterProfile(null, many, profile(), "", 1), GearWait.atStart(null, ring, "", 1), GearWait.afterProfile(null, ring, profile(), "", 1)}) {
            out.add(w.started());
            out.add(w.left());
            out.add(T.m("own.wait.read", w.stats()));
        }
        out.add(T.m("own.wait.differs", T.m("own.wait.items")));
        out.add(T.m("own.wait.ok"));
        out.add(T.m("own.wait.other", T.m("own.level", T.m("slot.WINGS"), 79, 78)));
        out.add(T.m("note.item.partly"));
        return out;
    }

    /** OverlayView.drawNotice's place on the maintainer's phone (3.5 px a dp): lines of 17 dp up from 118 dp over the bottom. */
    static List<PickParser.Box> withNotice(List<PickParser.Box> frame, String text, boolean asLines) {
        List<String> rows = new ArrayList<>();
        boolean spaced = !text.matches(".*[\\u3040-\\u30ff].*");
        StringBuilder row = new StringBuilder();
        int most = spaced ? 46 : 24;
        for (String w : spaced ? text.split(" ") : text.split("(?<=\\G.{8})")) {
            if (row.length() + w.length() > most) { rows.add(row.toString().trim()); row.setLength(0); }
            row.append(w).append(spaced ? " " : "");
        }
        rows.add(row.toString().trim());
        assertTrue(rows.size() + " lines: " + text, rows.size() <= 4);
        int bottom = H - 413, top = bottom - rows.size() * 60 - 56;
        List<PickParser.Box> out = new ArrayList<>();
        for (PickParser.Box b : frame) if (b.cy() < top || b.cy() > bottom) out.add(b);   // the notice covers the game there
        int y = top + 32;
        for (String r : rows) {
            int x = 640 - 11 * r.length();
            if (asLines) out.add(new PickParser.Box(r, x, y, x + 22 * r.length(), y + 40));
            else for (String w : r.split(" ")) {
                out.add(new PickParser.Box(w, x, y, x + 20 * w.length(), y + 40));
                x += 22 * (w.length() + 1);
            }
            y += 60;
        }
        return out;
    }

    @Test
    public void theAppsOwnTextIsNotReadAsTheGames() {
        PickParser.Pick want = PickParser.parse(Fixtures.boxes("pick_ring_exp_left_5subs"));
        String popup = OwnItemParser.parse(Fixtures.boxes("own_ring_exp_lvl104_a"), W, H).describe();
        for (int l = 0; l < T.CODES.length; l++) {
            T.setLang(l);
            for (T.Msg m : texts())
                for (boolean lines : new boolean[]{true, false}) {
                    String at = T.CODES[l] + " " + lines + " " + m.loc();
                    PickParser.Pick p = PickParser.parse(withNotice(Fixtures.boxes("pick_ring_exp_left_5subs"), m.loc(), lines));
                    assertNotNull(at + " " + PickParser.lastFailure, p);
                    assertFalse(at + " " + p.left.lack + "/" + p.right.lack + "/" + p.lastRowLost + " " + p.leftChoose, p.suspect);
                    assertEquals(at, want.left.describe() + want.right.describe(), p.left.describe() + p.right.describe());
                    OwnItemParser.OwnItem o = OwnItemParser.parse(withNotice(Fixtures.boxes("own_ring_exp_lvl104_a"), m.loc(), lines), W, H);
                    assertNotNull(at + " " + OwnItemParser.lastFailure, o);
                    assertEquals(at, popup, o.describe());
                    // on the profile the notice hides the list's lower rows: whatever is read there is no complete reading
                    ProfileParser.Profile q = ProfileParser.parseOwn(withNotice(Fixtures.boxes("own_profile_20261228"), m.loc(), lines), W, H);
                    if (q != null && q.statsComplete()) assertEquals(at, profile().stats, q.stats);
                }
        }
    }
}
