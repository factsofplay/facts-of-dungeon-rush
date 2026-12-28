package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Issues #48 and #49 (2026-12-28, 1.2.0): the stored Undying Ring lost its "+73.77% Critical Damage" on the item popup over
 * the own profile, where the level badge's 104 was taken for that row's value; and the backpack was "updated" at every
 * opening. A reading that lacks a line never replaces the stored item and never gives a verdict.
 */
public class LostLineTest {
    static final int W = 1272, H = 2772;
    static final String[] RING = {"Damage 153.60K", "+13.67% Lifesteal", "+73.77% Critical/Damage", "+8.63% Health", "+14.90% Triple Hit/Chance", "+96.36% Ranged/Defense"};
    static final String[] NECKLACE4 = {"Damage 152.70K", "+15.90% Lifesteal", "+14.61% Damage", "+4.57% Critical/Chance", "+99.64% Ranged/Defense"};
    static final String[] PLAIN = {"Damage 156.30K", "+6.97% Health", "+3.24% Block Chance", "+4.14% Lifesteal"};

    @After
    public void noPixels() {
        OtherItemParser.pixels = null;
    }

    // ---- a Pick One screen drawn as the game lays it out (its distances: CardRows) ----

    static final int UNIT = 606, LEFT = 330, HEADER = 820, FIRST = HEADER + 515, STEP = 58;

    /** One card's words; the row "lost" and its wrapped rest are on the screen but not among the words. */
    static int card(List<PickParser.Box> out, TestCanvas px, int cx, String name, int level, String[] stats, int lost) {
        word(out, null, "Immortal", cx, HEADER + 60);
        word(out, null, "Lvl " + level, cx, HEADER + 280);
        word(out, null, name, cx, FIRST - 90);
        int y = FIRST, last = FIRST;
        for (int i = 0; i < stats.length; i++)
            for (String part : stats[i].split("/")) {
                word(i == lost ? null : out, px, part, cx, y);
                last = y;
                y += i == 0 ? STEP + 10 : STEP;
            }
        return last;
    }

    static void word(List<PickParser.Box> out, TestCanvas px, String text, int cx, int cy) {
        int half = 9 * text.length();
        if (out != null) out.add(new PickParser.Box(text, cx - half, cy - 17, cx + half, cy + 17));
        if (px != null) px.rect(cx - half, cy - 12, cx + half, cy + 12, 0xE0E0E0);
    }

    static PickParser.Pick pick(String leftName, String[] left, int lostLeft, String rightName, String[] right, int lostRight) {
        return pick(leftName, left, lostLeft, rightName, right, lostRight, true);
    }

    static PickParser.Pick pick(String leftName, String[] left, int lostLeft, String rightName, String[] right, int lostRight, boolean pixels) {
        List<PickParser.Box> b = new ArrayList<>();
        TestCanvas px = new TestCanvas(W, H, 0x2E2C2D);
        word(b, null, "Equipped", LEFT, HEADER);
        word(b, null, "Found", LEFT + UNIT, HEADER);
        int last = Math.max(card(b, px, LEFT, leftName, 104, left, lostLeft), card(b, px, LEFT + UNIT, rightName, 103, right, lostRight));
        for (int cx : new int[]{LEFT, LEFT + UNIT}) {
            word(b, px, "104.46T", cx, last + 72);
            word(b, null, "Choose", cx, last + 248);
        }
        PickParser.Pick p = PickParser.parse(b);
        if (p != null && pixels) PickParser.checkPixels(p, px.pixels());
        return p;
    }

    static Build with(Slot slot, Item it) {
        Build b = Build.defaults();
        b.items.put(slot, it);
        return b;
    }

    static final String EXP_RING = "[EXP] Undying Ring", PLAIN_RING = "Undying Ring";

    @Test
    public void completeCardsAreRead() {
        for (String[] l : new String[][]{RING, NECKLACE4, PLAIN})
            for (String[] r : new String[][]{RING, NECKLACE4, PLAIN}) {
                PickParser.Pick p = pick(l == PLAIN ? PLAIN_RING : EXP_RING, l, -1, r == PLAIN ? PLAIN_RING : EXP_RING, r, -1);
                assertNotNull(PickParser.lastFailure, p);
                assertFalse(p.left.lack + " / " + p.right.lack, p.suspect);
                assertEquals(l.length - 1, p.left.pct.size());
                assertEquals(r.length - 1, p.right.pct.size());
            }
    }

    /** Each line of a found item with 4 and 5 lines lost in turn, beside a longer, an equal and a shorter card. */
    @Test
    public void aLostLineOnTheFoundCardGivesNoVerdict() {
        for (String[] r : new String[][]{RING, NECKLACE4, PLAIN})
            for (String[] l : new String[][]{RING, NECKLACE4, PLAIN})
                for (int lost = 0; lost < r.length; lost++) {
                    PickParser.Pick p = pick(l == PLAIN ? PLAIN_RING : EXP_RING, l, -1, r == PLAIN ? PLAIN_RING : EXP_RING, r, lost);
                    if (p == null) continue;   // refused as a whole: no verdict either
                    assertTrue(r[lost] + " beside " + l.length, p.right.unreadable > 0);
                    assertTrue(p.suspect);
                    StoredItem.complete(with(Slot.RING, p.left.copy()), p);
                    assertTrue("the equipped card's repair does not clear the found one", p.suspect);
                }
    }

    /** Each line of the equipped item lost in turn: the stored item stands, and with another one stored no verdict. */
    @Test
    public void aLostLineOnTheEquippedCardKeepsTheStoredItem() {
        for (String[] l : new String[][]{RING, NECKLACE4}) {
            Item stored = pick(EXP_RING, l, -1, PLAIN_RING, PLAIN, -1).left.copy();
            for (int lost = 1; lost < l.length; lost++) {
                PickParser.Pick p = pick(EXP_RING, l, lost, PLAIN_RING, PLAIN, -1);
                assertNotNull(PickParser.lastFailure, p);
                assertTrue(l[lost], p.left.unreadable > 0);
                assertNull(StoredItem.complete(Build.defaults(), p));
                assertTrue(p.suspect);
                assertNotNull(l[lost], StoredItem.complete(with(Slot.RING, stored), p));
                assertEquals(stored.pct, p.left.pct);
                assertEquals(0, p.left.unreadable);
                assertFalse(l[lost] + ": the verdict is made", p.suspect);
            }
        }
    }

    /**
     * The longer, equipped card without its last row: the room over the buttons says that one of the cards lost it. The
     * stored item completes the left one; that the right one is whole only the pixels under it can tell.
     */
    @Test
    public void theLastRowOfTheLongerEquippedCard() {
        Item stored = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1).left.copy();
        PickParser.Pick p = pick(EXP_RING, RING, RING.length - 1, PLAIN_RING, PLAIN, -1);
        assertTrue(p.lastRowLost);
        assertEquals("the found card is not blamed", 0, p.right.unreadable);
        assertNotNull(StoredItem.complete(with(Slot.RING, stored), p));
        assertFalse(p.suspect);
        // without the pixels: no advice
        PickParser.Pick blind = pick(EXP_RING, RING, RING.length - 1, PLAIN_RING, PLAIN, -1, false);
        assertNotNull(StoredItem.complete(with(Slot.RING, stored), blind));
        assertTrue(blind.suspect);
        // the found card lost its last row too: no advice
        PickParser.Pick both = pick(EXP_RING, RING, RING.length - 1, PLAIN_RING, PLAIN, PLAIN.length - 1);
        assertNotNull(StoredItem.complete(with(Slot.RING, stored), both));
        assertTrue(both.suspect);
        assertTrue(both.right.unreadable > 0);
    }

    /** Also when nothing on the card shows it: read as a complete 4 line item, one of two exceptional lines short. */
    @Test
    public void theStoredItemStandsAgainstAPlausibleShorterReading() {
        PickParser.Pick p = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1);
        Build b = with(Slot.RING, p.left.copy());
        p.left.pct.remove(Item.RANGED_DEF);
        assertEquals("+96.36% Ranged Defence", StoredItem.complete(b, p));
        assertEquals(5, p.left.pct.size());
        assertNull("nothing to put back", StoredItem.complete(b, p));
    }

    /** 1.2.0 stored the ring without its Critical Damage: that item completes no card, and the complete card replaces it. */
    @Test
    public void aStoredItemShortOfALineCompletesNothing() {
        Item whole = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1).left, stored = whole.copy();
        stored.name = PLAIN_RING;
        stored.pct.remove(Item.CRIT_DAMAGE);
        for (int lost = 1; lost < RING.length; lost++) {
            PickParser.Pick p = pick(EXP_RING, RING, lost, PLAIN_RING, PLAIN, -1);
            assertNull(RING[lost], StoredItem.complete(with(Slot.RING, stored), p));
            assertTrue(RING[lost], p.suspect);
        }
        assertFalse(StoredItem.incomplete(stored, whole));
        assertFalse(StoredItem.same(stored, whole));
    }

    @Test
    public void aNewItemWithFewerLinesIsStored() {
        PickParser.Pick p = pick(PLAIN_RING, PLAIN, -1, EXP_RING, RING, -1);
        Item old = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1).left;
        assertNull(StoredItem.complete(with(Slot.RING, old), p));
        assertFalse(p.suspect);
        assertEquals(3, p.left.pct.size());
        // the same name, level and main stat with other values, or another level
        Item near = old.copy();
        near.pct.remove(Item.TRIPLE);
        near.pct.put(Item.HEALTH, 8.64);
        assertFalse(StoredItem.incomplete(old, near));
        Item level = old.copy();
        level.pct.remove(Item.TRIPLE);
        level.level = 103;
        assertFalse(StoredItem.incomplete(old, level));
    }

    // ---- the recorded frames ----

    /** The ring beside "Lvl 104": in b (14:57:37) the badge sits two pixels lower than in a, two seconds before. */
    @Test
    public void theLevelBadgeIsNoRowsValue() {
        for (String id : new String[]{"own_ring_exp_lvl104_a", "own_ring_exp_lvl104_b"}) {
            OwnItemParser.OwnItem o = OwnItemParser.parse(Fixtures.boxes(id), W, H);
            assertNotNull(id + OwnItemParser.lastFailure, o);
            assertEquals(id, 5, o.shown.pct.size());
            assertEquals(73.77, o.shown.get(Item.CRIT_DAMAGE), 1e-9);
            assertEquals(104, o.shown.level);
            assertEquals("[EXP] Undying Ring", o.shown.name);
        }
    }

    /** Each line of the popup lost in turn never changes the stored ring, whatever the parser says of it. */
    @Test
    public void aLostPopupLineChangesNothing() {
        List<PickParser.Box> all = Fixtures.boxes("own_ring_exp_lvl104_a");
        Build b = Build.defaults();
        assertTrue(OwnItemParser.apply(b, OwnItemParser.parse(all, W, H)));
        String stored = b.items.get(Slot.RING).describe();
        int refused = 0;
        for (String value : new String[]{"+13.67%", "+73.77%", "+8.63%", "+14.90%", "+96.36%"}) {
            PickParser.Box v = null;
            for (PickParser.Box x : all) if (v == null && x.text.equals(value)) v = x;
            List<PickParser.Box> less = new ArrayList<>();
            for (PickParser.Box x : all) if (x.l < 400 || Math.abs(x.cy() - v.cy()) > 12) less.add(x);
            OwnItemParser.OwnItem o = OwnItemParser.parse(less, W, H);
            if (o == null) { refused++; continue; }
            assertNotNull(value, OwnItemParser.lost(b, o));
            assertFalse(value, OwnItemParser.apply(b, o));
        }
        assertEquals("all but the last line, which nothing on the words shows", 4, refused);
        assertEquals(stored, b.items.get(Slot.RING).describe());
    }

    /** With the frame's pixels the lost last line is seen, so another ring than the stored one is not taken either. */
    @Test
    public void textUnderThePopupsLastRow() {
        List<PickParser.Box> less = new ArrayList<>();
        for (PickParser.Box x : Fixtures.boxes("own_ring_exp_lvl104_a")) if (x.t < 1740 || x.t > 1760) less.add(x);
        OtherItemParser.pixels = new TestCanvas(W, H, 0x2E2C2D).pixels();
        assertNotNull(OwnItemParser.parse(less, W, H));
        OtherItemParser.pixels = new TestCanvas(W, H, 0x2E2C2D).rect(438, 1750, 950, 1778, 0xFFB040).pixels();
        assertNull(OwnItemParser.parse(less, W, H));
        assertTrue(OwnItemParser.lastFailure, OwnItemParser.lastFailure.contains("text under the last read stat row"));
    }

    /** #49: the popup's "1.13M" with its rune is the stored 687.00K, and its name has the card's [EXP]. */
    @Test
    public void theSameBackpackIsNoUpdate() {
        OwnItemParser.OwnItem o = OwnItemParser.parse(Fixtures.boxes("own_backpack_exp_lvl86"), W, H);
        assertNotNull(OwnItemParser.lastFailure, o);
        assertEquals("[EXP] Crimson Backpack", o.shown.name);
        for (String name : new String[]{"[EXP] Crimson Backpack", "Crimson Backpack"}) {   // 1.2.0 stored it without the tag
            Item stored = o.shown.copy();
            stored.name = name;
            stored.flatHealth = 687000;
            Build b = with(Slot.OFFHAND, stored);
            b.runes.put(Slot.OFFHAND, 8);
            assertFalse(name, OwnItemParser.apply(b, o));
        }
        Build other = Build.defaults();
        assertTrue(OwnItemParser.apply(other, o));
        ItemMath.refine(Slot.OFFHAND, other.items.get(Slot.OFFHAND));   // as Store.load does
        assertEquals(687000, other.items.get(Slot.OFFHAND).flatHealth, 0);
        assertFalse("read again", OwnItemParser.apply(other, o));
    }

    // ---- stat names that go on in a second row of the popup (two opponents' cloaks, 26 and 27 December) ----

    static final String[] FIEND = {"475 1271 627 1313 Fiend", "646 1271 798 1313 Cloak", "169 1328 412 1368 [Legendary]", "436 1380 615 1421 +60.0%",
            "650 1384 829 1425 Damage", "437 1442 613 1481 +60.0%", "649 1442 795 1481 Health", "438 1516 618 1549 +30.52%", "641 1516 777 1549 Double",
            "800 1516 856 1549 Hit", "228 1558 303 1591 Lvl", "309 1558 357 1591 51", "443 1573 581 1607 Chance", "442 1630 601 1663 +11.32%", "629 1632 745 1664 Health"};
    static final String[] VAMPIRE = {"450 1270 663 1316 Vampire", "692 1270 820 1316 Cloak", "170 1328 410 1368 [Legendary]", "436 1381 606 1420 +48.6%",
            "640 1385 830 1423 Damage", "437 1442 614 1481 +48.6%", "651 1442 798 1481 Health", "437 1514 620 1550 +24.08%", "644 1516 874 1552 Companion",
            "225 1558 299 1591 Lvl", "304 1558 351 1591 32", "436 1576 600 1611 Damage", "437 1630 590 1663 +2.05%", "613 1630 721 1663 Block", "744 1630 887 1663 Chance"};

    /** The popup's words read, those of the texts without left out; null when it is refused. */
    static Item popup(String[] words, String... without) {
        List<PickParser.Box> b = new ArrayList<>();
        for (String w : words) {
            String[] p = w.split(" ", 5);
            if (!java.util.Arrays.asList(without).contains(p[4]))
                b.add(new PickParser.Box(p[4], Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
        }
        OtherItemParser.OtherItem o = OtherItemParser.parse(b);
        assertNotNull(OtherItemParser.lastFailure, o);
        OwnItemParser.OwnItem r = OwnItemParser.read(b, o);
        return r == null ? null : r.shown;
    }

    @Test
    public void aStatNameInTwoRowsIsOneLine() {
        Item fiend = popup(FIEND), vampire = popup(VAMPIRE);
        assertNotNull(OwnItemParser.lastFailure, fiend);
        assertEquals(30.52, fiend.get(Item.DOUBLE_HIT), 1e-9);
        assertEquals(71.32, fiend.get(Item.HEALTH), 1e-9);
        assertEquals(51, fiend.level);
        assertNotNull(OwnItemParser.lastFailure, vampire);
        assertEquals(24.08, vampire.get(Item.COMP_DAMAGE), 1e-9);
        assertEquals(48.6, vampire.get(Item.DAMAGE), 1e-9);
        assertEquals(2.05, vampire.get(Item.BLOCK), 1e-9);
        assertNull("the wrapped row's value lost", popup(FIEND, "+30.52%"));
        assertNull("the wrapped row's line lost", popup(VAMPIRE, "+24.08%", "Companion"));
    }

    /** The last line in two rows: its second row is no line of its own under it; where that row was not read, it is seen. */
    @Test
    public void theLastLineInTwoRows() {
        String[] words = {"475 1271 627 1313 Fiend", "646 1271 798 1313 Cloak", "169 1328 412 1368 [Legendary]", "436 1380 615 1421 +60.0%", "650 1384 829 1425 Damage",
                "437 1442 613 1481 +60.0%", "649 1442 795 1481 Health", "442 1516 601 1549 +11.32%", "629 1516 745 1549 Health", "438 1573 618 1607 +24.08%",
                "641 1573 877 1607 Companion", "436 1630 600 1664 Damage"};
        OtherItemParser.pixels = new TestCanvas(W, H, 0x2E2C2D).rect(436, 1634, 600, 1660, 0xE0E0E0).pixels();
        assertNotNull(OwnItemParser.lastFailure, popup(words));
        words[7] = "442 1516 601 1549 +30.52%";
        words[8] = "629 1516 865 1549 Lifesteal";
        words[10] = "641 1573 877 1607 Health";   // "Health" / "Regen", the second row not read
        words[11] = "436 1630 600 1664 #";
        assertNull(popup(words));
        assertTrue(OwnItemParser.lastFailure, OwnItemParser.lastFailure.contains("text under the last read stat row"));
    }

    /** A stat's name whose value was not read is a lost line, not the rest of the line above. */
    @Test
    public void aNameWithoutItsValueIsALostLine() {
        String[] half = RING.clone();
        half[4] = "Triple Hit/Chance";
        PickParser.Pick p = pick(EXP_RING, half, -1, PLAIN_RING, PLAIN, -1);
        assertTrue(p.left.lack, p.left.lack.contains("the value of 'triplehit'"));
        assertTrue(p.suspect);
    }

    /** "EXP] Undying Ring", "[EXP Undying Ring": the tag with a bracket lost or misread is no part of the name. */
    @Test
    public void theTagDoesNotMakeAnotherItem() {
        Item stored = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1).left.copy();
        for (String name : new String[]{"EXP] Undying Ring", "[EXP Undying Ring", "(EXP) Undying Ring", "EXP Undying Ring", "[E×P] Undying Ring", "Undying Ring"}) {
            stored.name = name;
            PickParser.Pick p = pick(EXP_RING, RING, 2, PLAIN_RING, PLAIN, -1);
            assertNotNull(name, StoredItem.complete(with(Slot.RING, stored), p));
            assertFalse(name, p.suspect);
        }
    }

    /** The Frozen Cloak's sub stat "+9.36% Damage" beside its main 35.6%: on the profile, so no difference. */
    @Test
    public void theCloaksOwnDamageCountsOnTheProfile() {
        OwnItemParser.OwnItem cloak = OwnItemParser.parse(Fixtures.boxes("own_cloak_frozen_damage_sub"), W, H);
        assertNotNull(OwnItemParser.lastFailure, cloak);
        Build b = Build.defaults();
        b.items.clear();
        OwnItemParser.apply(b, cloak);
        assertEquals(9.36, OwnCheck.expectedStats(b).get(Item.DAMAGE), 1e-6);
        assertNull(OwnCheck.expectedStats(b).get(Item.HEALTH));
        assertEquals(19.91, OwnCheck.expectedStats(b).get(Item.ATTACK_SPEED), 1e-9);
    }

    /** The owner's whole gear of 28 December against the profile of 18:45: "2 differences" in 1.2.0, none now. */
    @Test
    public void theProfileCheckAgrees() {
        Build b = Build.defaults();
        b.items.clear();
        b.items.put(Slot.WEAPON, OwnCheckTest.it("Void Javelin [Range]", 183400, 0, "Immortal", 108, Item.LIFESTEAL, 14.17, Item.CRIT_CHANCE, 7.70, Item.ATTACK_SPEED, 31.52));
        b.items.put(Slot.HELMET, OwnCheckTest.it("[EXP] Tyrant Helmet", 0, 976500, "Immortal", 78, Item.CRIT_DAMAGE, 94.19, Item.DAMAGE, 7.52, Item.ATTACK_SPEED, 27.35, Item.MELEE_DEF, 22.93, Item.TRIPLE, 20.70));
        b.items.put(Slot.GLOVES, OwnCheckTest.it("[EXP] Crimson Gloves", 73500, 0, "Immortal", 15, Item.CRIT_DAMAGE, 66.11, Item.HEALTH, 11.70, Item.CRIT_CHANCE, 5.01, Item.TRIPLE, 24.97, Item.MEGA_CRIT, 4.32));
        b.items.put(Slot.WINGS, OwnCheckTest.it("Celestial", 711510, 2370000, "Immortal", 100, Item.CRIT_DAMAGE, 72.07, Item.DAMAGE, 14.36, Item.CRIT_CHANCE, 8.98, Item.DOUBLE_HIT, 35.38, Item.ATTACK_SPEED, 18.03));
        b.items.put(Slot.NECKLACE, OwnCheckTest.it("Undying Necklace", 0, 482000, "Immortal", 94, Item.MELEE, 33.85, Item.ATTACK_SPEED, 38.82, Item.CRIT_CHANCE, 9.48));
        for (Slot s : Slot.values()) b.runes.put(s, s == Slot.WINGS ? 9 : 8);
        for (String id : new String[]{"own_backpack_exp_lvl86", "own_ring_exp_lvl104_b", "own_cloak_frozen_damage_sub"})
            assertTrue(id, OwnItemParser.apply(b, OwnItemParser.parse(Fixtures.boxes(id), W, H)));
        ProfileParser.Profile p = ProfileParser.parseOwn(Fixtures.boxes("own_profile_20261228"), W, H);
        assertNotNull(p);
        for (T.Msg m : OwnCheck.compare(b, p)) assertFalse(m.en(), m.en().contains("Damage"));
    }

    /** The recorded ring Pick One (28 December 14:58:57), its Critical Damage row lost: the stored ring is used. */
    @Test
    public void theRecordedRingPickOne() {
        List<PickParser.Box> all = Fixtures.boxes("pick_ring_exp_left_5subs"), less = new ArrayList<>();
        PickParser.Pick whole = PickParser.parse(all);
        assertNotNull(PickParser.lastFailure, whole);
        assertFalse(whole.suspect);
        assertEquals(5, whole.left.pct.size());
        PickParser.Box v = null;
        for (PickParser.Box x : all) if (x.text.startsWith("+73.77%")) v = x;
        for (PickParser.Box x : all) if (x.cx() > 620 || x.cy() < v.cy() - 12 || x.cy() > v.cy() + 80) less.add(x);
        PickParser.Pick p = PickParser.parse(less);
        assertNotNull(PickParser.lastFailure, p);
        assertTrue(p.suspect);
        assertNotNull(StoredItem.complete(with(Slot.RING, whole.left.copy()), p));
        assertFalse(p.suspect);
        assertEquals(whole.left.describe().length(), p.left.describe().length());
        assertEquals(whole.left.pct, p.left.pct);
    }

    /** A wing's upgrade raises its level and main stats; its lines stay. */
    @Test
    public void aWingLineLostOnAnUpgrade() {
        Item wing = OwnCheckTest.it("Celestial", 707240, 2360000, "Immortal", 99, Item.CRIT_DAMAGE, 72.07, Item.DAMAGE, 14.36, Item.CRIT_CHANCE, 8.98, Item.DOUBLE_HIT, 35.38, Item.ATTACK_SPEED, 18.03);
        DetailParser.Detail d = new DetailParser.Detail();
        d.slot = Slot.WINGS;
        d.item = wing.copy();
        d.item.level = 100;
        d.item.flatDamage = 711510;
        Build b = with(Slot.WINGS, wing);
        Item full = d.item.copy();
        d.item.pct.remove(Item.DOUBLE_HIT);
        assertEquals("+35.38% Double Hit", DetailParser.lost(b, d));
        assertFalse(DetailParser.apply(b, d));
        assertEquals(99, b.items.get(Slot.WINGS).level);
        d.item = full;
        assertNull(DetailParser.lost(b, d));
        assertTrue(DetailParser.apply(b, d));
        assertEquals(100, b.items.get(Slot.WINGS).level);
    }

    /** What the bug report keeps of a slot. */
    @Test
    public void theTrailNamesTheScreen() throws Exception {
        Item a = pick(EXP_RING, RING, -1, PLAIN_RING, PLAIN, -1).left, c = a.copy();
        c.pct.remove(Item.CRIT_DAMAGE);
        String t = GearTrail.changed("{}", Slot.RING, "Pick One", null, a, 1000);
        assertEquals("no change, no entry", t, GearTrail.changed(t, Slot.RING, "popup", a, a.copy(), 2000));
        t = GearTrail.refused(t, Slot.RING, "popup", c, StoredItem.lost(a, c), 3000);
        JSONObject ring = GearTrail.parse(t).getJSONObject("RING");
        assertEquals("Pick One", ring.getJSONObject("changed").getString("screen"));
        assertEquals("-", ring.getJSONObject("changed").getString("before"));
        assertEquals("+73.77% Crit Damage", ring.getJSONObject("refused").getString("lack"));
        assertEquals(3000, ring.getJSONObject("refused").getLong("t"));
        assertEquals(0, GearTrail.parse("broken").length());
    }

    /** The font's reading of an exceptional item: with all its lines it puts a lost one back, without them it does not. */
    @Test
    public void theFontCorrectsAnExceptionalItem() {
        Item it = OwnCheckTest.it("[EXP] Undying Ring", 153600, 0, "Immortal", 104, Item.LIFESTEAL, 13.67, Item.HEALTH, 8.63, Item.TRIPLE, 14.90);
        it.lacks("2 of 3 normal sub stats");
        CardReader.Card c = PickFontTest.card(153600, Double.NaN, Item.LIFESTEAL, 13.67, Item.CRIT_DAMAGE, 73.77, Item.HEALTH, 8.63);
        assertNull("no exceptional line", PickFont.fix(it, c));
        c.subs.put(Item.RANGED_DEF, 96.36);
        assertNull("the font lost a line OCR has", PickFont.fix(it, c));
        c.subs.put(Item.TRIPLE, 14.90);
        c.unread = 1;
        assertNull("a row the font did not read", PickFont.fix(it, c));
        c.unread = 0;
        assertNotNull(PickFont.fix(it, c));
        assertEquals(5, it.pct.size());
        assertEquals("", it.lack);
    }
}
