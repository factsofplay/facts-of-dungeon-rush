package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Issue #52: the opponents of a Pick One are chosen around a build, and that flatters the item it does not wear. A swap
 * is weighed on opponents chosen around both builds. The gear and the necklaces are the ones of the issue, 28 December.
 */
public class SwapBothSidesTest {
    private Build gear;
    private List<Item> necklaces;

    @Before
    public void read() throws Exception {
        RefSet.stored = java.util.Collections::emptyList;
        JSONObject o = new JSONObject(String.join("\n", Fixtures.lines("pool/necklaces_20261228.json")));
        gear = build(o.getJSONObject("gear"));
        necklaces = new ArrayList<>();
        JSONArray n = o.getJSONArray("necklaces");
        for (int i = 0; i < n.length(); i++) necklaces.add(item(Slot.NECKLACE, n.getJSONObject(i)));
    }

    @After
    public void noProfiles() {
        RefSet.stored = java.util.Collections::emptyList;
    }

    private static Item item(Slot s, JSONObject o) throws Exception {
        Item it = ItemJson.from(o);
        ItemMath.refine(s, it);
        return it;
    }

    private static Build build(JSONObject o) throws Exception {
        Build b = new Build();
        b.focus = o.getString("focus");
        b.moveMastery = o.getDouble("move");
        for (Slot s : Slot.values()) {
            b.items.put(s, item(s, o.getJSONObject("items").getJSONObject(s.name())));
            b.runes.put(s, o.getJSONObject("runes").getInt(s.name()));
        }
        JSONObject pets = o.getJSONObject("pets");
        for (Iterator<String> k = pets.keys(); k.hasNext(); ) {
            String n = k.next();
            double[] v = new double[4];
            for (int i = 0; i < 4; i++) v[i] = pets.getJSONArray(n).getDouble(i);
            b.pets.put(n, v);
        }
        return b;
    }

    private static Build with(Build b, Slot s, Item it) {
        Build c = b.copy();
        c.items.put(s, it);
        return c;
    }

    private Evaluator.Result necklace(Item left, Item right) {
        return Evaluator.compare(with(gear, Slot.NECKLACE, left), Slot.NECKLACE, left, right);
    }

    /** Mean difference of the first draws of the sets around the build that wears `on`, right minus left. */
    private double around(Item on, Item left, Item right) {
        PvpSim.Fighter l = PvpSim.of(with(gear, Slot.NECKLACE, left)), r = PvpSim.of(with(gear, Slot.NECKLACE, right));
        double d = 0;
        for (int v = 0; v < 3; v++) {
            RefSet s = RefSet.aside(with(gear, Slot.NECKLACE, on), v);
            d += (s.win(r) - s.win(l)) / 3;
        }
        return d;
    }

    /** The two steps of #52 that lost most: taken on the opponents of the equipped necklace alone. */
    @Test
    public void aSwapOnlyTheEquippedBuildsOpponentsFavourIsKept() {
        for (int i = 1; i <= 2; i++) {
            Item left = necklaces.get(i), right = necklaces.get(i + 1);
            assertTrue("around the equipped one", around(left, left, right) > 0);
            assertTrue("around the new one", around(right, left, right) < 0);
            Evaluator.Result r = necklace(left, right);
            assertEquals(r.refInfo, Evaluator.Pick.LEFT, r.pick);
            assertTrue(r.winRight < r.winLeft);
            assertTrue(r.refInfo, r.refInfo.contains("draws on each side: around the equipped one ") && r.refInfo.contains(", around the new one "));
        }
    }

    /** A better item still goes on, with the numbers of both sides. */
    @Test
    public void aSwapBothSidesFavourIsTaken() {
        Item left = necklaces.get(5), right = necklaces.get(6);
        Evaluator.Result r = necklace(left, right);
        assertEquals(r.refInfo, Evaluator.Pick.RIGHT, r.pick);
        assertTrue(r.draws + " draws", r.draws >= Evaluator.DRAWS);
        double l = 0, w = 0;
        for (Item on : Arrays.asList(left, right)) for (int v = 0; v < r.draws; v++) {
            RefSet s = RefSet.aside(with(gear, Slot.NECKLACE, on), v);
            l += s.win(PvpSim.of(with(gear, Slot.NECKLACE, left))) / (2 * r.draws);
            w += s.win(PvpSim.of(with(gear, Slot.NECKLACE, right))) / (2 * r.draws);
        }
        assertEquals("the equipped one's chance is the mean of both sides", l, r.winLeft, 1e-9);
        assertEquals("the new one's too", w, r.winRight, 1e-9);
    }

    /**
     * The first three necklaces of the issue: 1.2.1 took them there and back. Both ways see the same sets, so their
     * means are opposite; only within a tie, when one way settles after fewer draws, can both still say take (2 of the
     * 106 recorded swaps, each under a point; 25 before).
     */
    @Test
    public void aPairAndItsReverseDoNotBothSayTake() {
        List<Item> some = necklaces.subList(0, 3);
        for (int i = 0; i < some.size(); i++) for (int j = 0; j < i; j++) {
            Evaluator.Result there = necklace(some.get(i), some.get(j)), back = necklace(some.get(j), some.get(i));
            assertFalse(i + " and " + j + ": " + there.refInfo + " | " + back.refInfo, there.pick == Evaluator.Pick.RIGHT && back.pick == Evaluator.Pick.RIGHT);
        }
    }

    /** The equipped build's sets stay for its next Pick One; after a swap the new build's are the ones its verdict made. */
    @Test
    public void theNewItemsSetsTakeNoPlaceAndAreNotMadeTwice() {
        Item left = necklaces.get(5), right = necklaces.get(6);
        Build a = with(gear, Slot.NECKLACE, left), b = with(gear, Slot.NECKLACE, right);
        RefSet[] worn = new RefSet[Evaluator.MAX_DRAWS];
        for (int v = 0; v < worn.length; v++) worn[v] = RefSet.of(a, v);
        Evaluator.Result r = necklace(left, right);
        assertEquals(Evaluator.Pick.RIGHT, r.pick);
        for (int v = 0; v < worn.length; v++) assertSame("draw " + v, worn[v], RefSet.of(a, v));
        RefSet[] fresh = new RefSet[r.draws];
        for (int v = 0; v < fresh.length; v++) fresh[v] = RefSet.asides.get(v);
        for (int v = 0; v < fresh.length; v++) assertSame("draw " + v, fresh[v], RefSet.of(b, v));
        assertNotSame(worn[0], RefSet.of(b));
    }

    /** A keep costs what it did: no set around the new item, whether one draw decides or a close call. */
    @Test
    public void aKeepAsksOneSide() {
        Item worn = necklaces.get(6);
        Item worse = worn.copy(), close = worn.copy();
        worse.flatHealth *= 0.2;
        worse.pct.clear();
        close.flatHealth *= 0.95;
        close.level--;
        Map<Integer, RefSet> before = new HashMap<>(RefSet.asides);
        Evaluator.Result one = necklace(worn, worse), more = necklace(worn, close);
        assertEquals(1, one.draws);
        assertTrue(more.draws + " draws", more.draws >= Evaluator.DRAWS);
        for (Evaluator.Result r : Arrays.asList(one, more)) {
            assertNotEquals(r.refInfo, Evaluator.Pick.RIGHT, r.pick);
            assertFalse(r.refInfo, r.refInfo.contains("around the new one"));
        }
        assertEquals(before, RefSet.asides);
    }

    /** The focus decides over the fights: a weapon of the other kind is kept or replaced without a second side. */
    @Test
    public void theFocusAsksOneSide() {
        Item bow = gear.items.get(Slot.WEAPON), sword = bow.copy();
        sword.name = "Void Scythe [Melee]";
        sword.weaponType = "melee";
        sword.flatDamage *= 3;
        Map<Integer, RefSet> before = new HashMap<>(RefSet.asides);
        Evaluator.Result keep = Evaluator.compare(gear, Slot.WEAPON, bow, sword);
        assertEquals(Evaluator.Pick.LEFT, keep.pick);
        assertEquals("focus: ranged", keep.note);
        assertEquals("focus: ranged", Evaluator.compare(gear, Slot.WEAPON, sword, bow).note);
        assertEquals(Evaluator.Pick.RIGHT, Evaluator.compare(gear, Slot.WEAPON, sword, bow).pick);
        assertEquals(before, RefSet.asides);
    }

    /** The look-ahead's items are fought on both sides as the pair is: their chances are the means. */
    @Test
    public void theLookAheadFightsItsItemsOnBothSides() {
        Item left = necklaces.get(5), right = necklaces.get(6);
        Item bare = gear.items.get(Slot.HELMET).copy();   // a slot most finds improve
        bare.flatHealth *= 0.2;
        bare.pct.clear();
        Build a = with(with(gear, Slot.HELMET, bare), Slot.NECKLACE, left), b = with(a, Slot.NECKLACE, right);
        DropModel.Settings d = DropModel.estimate(a, new ArrayList<>(), 99, 108, new TreeSet<>(Arrays.asList(8, 9)), Boolean.FALSE);
        List<Strategy.PoolItem> poolL = DropModel.pool(a, d, 500, 1), poolR = DropModel.pool(b, d, 500, 2);
        Strategy.Outlook l = Strategy.outlook(a, Slot.NECKLACE, left, 0, poolL), r = Strategy.outlook(a, Slot.NECKLACE, right, 0, poolR);
        double[][] v = new double[3][];
        RefSet[] fresh = {null, RefSet.of(a), RefSet.aside(b, 0)};
        for (int i = 0; i < 3; i++) {
            Strategy.SimOutlook[] s = Strategy.simOutlooks(a, Slot.NECKLACE, left, right, l, r, poolL, poolR, 0.1, 0.1, fresh[i]);
            v[i] = new double[]{s[0].value, s[1].value};
        }
        assertTrue("some item helps", v[0][0] > 0.1 && v[0][1] > 0.1);
        assertEquals("the same set twice is that set", v[0][0], v[1][0], 1e-12);
        assertEquals("the same set twice is that set", v[0][1], v[1][1], 1e-12);
        assertTrue("another set moves it", Math.abs(v[2][0] - v[0][0]) > 1e-6 && Math.abs(v[2][1] - v[0][1]) > 1e-6);
    }

    /**
     * The seven swaps of #52 (weapon, then the six necklaces) against the profiles the phone had stored (private,
     * skipped without them). Up to 1.2.1 all seven were taken.
     */
    @Test
    public void theSwapsOfTheIssue() throws Exception {
        JSONObject o = new JSONObject(String.join("\n", Fixtures.lines("img/swaps_20261228.json")));
        Evaluator.Pick keep = Evaluator.Pick.LEFT, take = Evaluator.Pick.RIGHT;
        Evaluator.Pick[] want = {keep, take, keep, keep, take, take, take};
        JSONArray p = o.getJSONArray("picks");
        assertEquals(want.length, p.length());
        int before = Strategy.horizon();
        try {
            for (int i = 0; i < want.length; i++) {
                JSONObject x = p.getJSONObject(i), g = x.getJSONObject("gear");
                List<PvpSim.Fighter> st = OpponentBook.fighters(o.getJSONObject("opponents").getJSONObject(x.getString("opponents")));
                RefSet.stored = () -> st;
                Slot s = Slot.valueOf(x.getString("slot"));
                Item left = item(s, x.getJSONObject("left")), right = item(s, x.getJSONObject("right"));
                Build b = with(build(g), s, left);
                DropModel.Settings d = DropModel.estimate(b, new ArrayList<>(), g.getInt("forge"), g.getInt("max"), new TreeSet<>(Arrays.asList(8, 9)), Boolean.FALSE);
                d.exceptional = (double) (float) x.getDouble("exceptional") / 100;
                Strategy.setKeptShare(DropModel.keptShare(b, d));
                Evaluator.Result r = Evaluator.compare(b, s, left, right, DropModel.cachedPool(b, d, 1500), DropModel.cachedPool(with(b, s, right), d, 1500));
                assertEquals(right.describe() + ": " + r.headline() + " · " + r.refInfo, want[i], r.pick);
            }
        } finally {
            Strategy.horizon = before;
        }
    }

    /** Two items that differ only in an exceptional stat are two builds: each has its own opponents. */
    @Test
    public void anExceptionalStatAloneMakesOtherOpponents() {
        Item left = necklaces.get(0), right = left.copy();
        assertTrue(left.get(Item.RANGED_DEF) > 0);
        right.pct.remove(Item.RANGED_DEF);
        right.pct.put(Item.THORNS, 50.0);
        assertEquals("what the shown stats say", PvpSim.sig(PvpSim.of(with(gear, Slot.NECKLACE, left))), PvpSim.sig(PvpSim.of(with(gear, Slot.NECKLACE, right))));
        RefSet.of(with(gear, Slot.NECKLACE, left));
        assertTrue("around the equipped one", around(left, left, right) > 0);
        assertTrue("around the new one", around(right, left, right) < 0);
    }

    /** No swap rests on one draw: a first draw that shows a big gain is followed by more. */
    @Test
    public void aBigGainOnTheFirstDrawIsDrawnAgain() {
        int seen = 0;
        for (Item left : necklaces) for (Item right : necklaces) {
            if (left == right) continue;
            RefSet first = RefSet.of(with(gear, Slot.NECKLACE, left));
            double gain = first.win(PvpSim.of(with(gear, Slot.NECKLACE, right))) - first.win(PvpSim.of(with(gear, Slot.NECKLACE, left)));
            if (gain < Evaluator.CLOSE) continue;
            seen++;
            assertTrue(necklace(left, right).draws >= Evaluator.DRAWS);
        }
        assertTrue("pairs with a big first gain: " + seen, seen >= 5);
    }

    /** compare() gives its last look-ahead the new build's set, and says so when there was no time for one. */
    @Test
    public void compareLooksAheadOnBothSides() {
        Item left = necklaces.get(5), right = necklaces.get(6);
        Build a = with(gear, Slot.NECKLACE, left), b = with(gear, Slot.NECKLACE, right);
        DropModel.Settings d = DropModel.estimate(a, new ArrayList<>(), 99, 108, new TreeSet<>(Arrays.asList(8, 9)), Boolean.FALSE);
        List<Strategy.PoolItem> poolL = DropModel.pool(a, d, 500, 1), poolR = DropModel.pool(b, d, 500, 2);
        Strategy.simBudgetMs = 60_000;
        try {
            Evaluator.Result r = Evaluator.compare(a, Slot.NECKLACE, left, right, poolL, poolR);
            assertTrue(r.refInfo, r.refInfo.contains("on each side") && r.refInfo.contains("strategy simulation: keep"));
            Strategy.Outlook l = Strategy.outlook(a, Slot.NECKLACE, left, r.h0, poolL), o = Strategy.outlook(a, Slot.NECKLACE, right, r.h0, poolR);
            Strategy.SimOutlook[] both = Strategy.simOutlooks(a, Slot.NECKLACE, left, right, l, o, poolL, poolR, r.winLeft, r.winRight, RefSet.aside(b, 0));
            Strategy.SimOutlook[] one = Strategy.simOutlooks(a, Slot.NECKLACE, left, right, l, o, poolL, poolR, r.winLeft, r.winRight, null);
            assertEquals(both[0].value, r.simReachL, 1e-12);
            assertEquals(both[1].value, r.simReachR, 1e-12);
            assertTrue("the equipped side alone says otherwise", Math.abs(one[0].value - r.simReachL) + Math.abs(one[1].value - r.simReachR) > 1e-6);
            Strategy.simBudgetMs = 0;
            assertTrue(Evaluator.compare(a, Slot.NECKLACE, left, right, poolL, poolR).refInfo.contains("strategy simulation: out of time"));
        } finally {
            Strategy.simBudgetMs = Strategy.SIM_BUDGET_MS;
        }
    }
}
