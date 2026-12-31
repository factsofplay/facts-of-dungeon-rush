package com.factsofplay.dungeonrush;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.SystemClock;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.GearTrail;
import com.factsofplay.dungeonrush.engine.GearWait;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.ProfileParser;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.T;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Auto-pick waits while the stored gear lacks a line (GearWait), on the screen handlers themselves with the frames
 * recorded on 28 December 2026: 1.2.0 had stored the Undying Ring without its "+73.77% Critical Damage" (issue #48).
 * Android's clock is a stand-in (src/test/java/android/os).
 */
public class AutoPickWaitTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final Map<String, Map<String, Object>> disk = new HashMap<>();
    private App app;
    private Host host;
    private OwnProfileScreen profile;
    private OwnItemScreen popup;
    private PickScreen pick;

    final class App extends ContextWrapper {
        final Map<String, StoreTest.Prefs> prefs = new HashMap<>();

        App() { super(null); }

        @Override public Context getApplicationContext() { return this; }
        @Override public File getFilesDir() { return new File(tmp.getRoot(), "files"); }
        @Override public File getCacheDir() { return new File(tmp.getRoot(), "cache"); }
        @Override public synchronized SharedPreferences getSharedPreferences(String name, int mode) {
            return prefs.computeIfAbsent(name, n -> new StoreTest.Prefs(disk.computeIfAbsent(n, k -> new HashMap<>())));
        }
    }

    /** Keeps what is said and logged; gameOnScreen() is asked right before a tap and says no, so nothing is tapped. */
    final class Host implements ScreenHost {
        final List<String> said = new ArrayList<>(), log = new ArrayList<>();
        int taps;

        @Override public Context context() { return app; }
        @Override public void log(String m) { log.add(m); }
        @Override public void notifyUser(T.Msg m) { said.add(m.en()); }
        @Override public void tip(String id) { }
        @Override public void runOnMain(Runnable r) { }
        @Override public void runOnWorker(Runnable r, long delayMs) { r.run(); }
        @Override public boolean gameOnScreen() { taps++; return false; }
        @Override public boolean hidden() { return false; }
        @Override public String foregroundForLog() { return ""; }
        @Override public void pickFrameSeen() { }
        @Override public OverlayView overlay() { return null; }
    }

    @Before
    public void start() {
        restart();
        Store.setAutoPick(app, true);
        TapService.instance = new TapService();
    }

    @After
    public void end() {
        TapService.instance = null;
        Store.forgetForTests();
    }

    /** A new process: only what is on disk is left. */
    private void restart() {
        Store.forgetForTests();
        app = new App();
        host = new Host();
        profile = new OwnProfileScreen(host);
        popup = new OwnItemScreen(host);
        pick = new PickScreen(host);
    }

    static List<PickParser.Box> frame(String id) throws Exception {
        List<PickParser.Box> out = new ArrayList<>();
        for (String l : Files.readAllLines(new File("src/test/resources/ocr/" + id + ".tsv").toPath(), StandardCharsets.UTF_8)) {
            String[] p = l.split("\t", 5);
            out.add(new PickParser.Box(p[4], Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
        }
        return out;
    }

    /** The frame without the words of column x >= 400 whose top is in t0..t1. */
    static List<PickParser.Box> without(String id, int t0, int t1) throws Exception {
        List<PickParser.Box> out = new ArrayList<>();
        for (PickParser.Box b : frame(id)) if (b.l < 400 || b.t < t0 || b.t > t1) out.add(b);
        return out;
    }

    static Item item(String name, double dmg, double hp, String rarity, int level, Object... stats) {
        Item i = Item.of(name, dmg, hp).rarity(rarity);
        i.level = level;
        for (int k = 0; k < stats.length; k += 2) i.add((String) stats[k], (Double) stats[k + 1]);
        return i;
    }

    /** The gear of 28 December 18:45, the ring as 1.2.0 stored it or whole. */
    private void gear(boolean wholeRing) {
        Store.save(app, gearOf(wholeRing));
    }

    static Build gearOf(boolean wholeRing) {
        Build b = new Build();
        b.items.put(Slot.WEAPON, item("Void Javelin [Range]", 183400, 0, "Immortal", 108, Item.LIFESTEAL, 14.17, Item.CRIT_CHANCE, 7.70, Item.ATTACK_SPEED, 31.52));
        b.items.put(Slot.HELMET, item("[EXP] Tyrant Helmet", 0, 976500, "Immortal", 78, Item.CRIT_DAMAGE, 94.19, Item.DAMAGE, 7.52, Item.ATTACK_SPEED, 27.35, Item.MELEE_DEF, 22.93, Item.TRIPLE, 20.70));
        b.items.put(Slot.GLOVES, item("[EXP] Crimson Gloves", 73500, 0, "Immortal", 15, Item.CRIT_DAMAGE, 66.11, Item.HEALTH, 11.70, Item.CRIT_CHANCE, 5.01, Item.TRIPLE, 24.97, Item.MEGA_CRIT, 4.32));
        b.items.put(Slot.WINGS, item("Celestial", 711510, 2370000, "Immortal", 100, Item.CRIT_DAMAGE, 72.07, Item.DAMAGE, 14.36, Item.CRIT_CHANCE, 8.98, Item.DOUBLE_HIT, 35.38, Item.ATTACK_SPEED, 18.03));
        b.items.put(Slot.OFFHAND, item("[EXP] Crimson Backpack", 0, 687000, "Immortal", 86, Item.HEALTH, 7.54, Item.CRIT_CHANCE, 11.19, Item.ATTACK_SPEED, 13.45, Item.TRIPLE, 24.69, Item.MELEE_DEF, 48.52));
        b.items.put(Slot.NECKLACE, item("Undying Necklace", 0, 482000, "Immortal", 94, Item.MELEE, 33.85, Item.ATTACK_SPEED, 38.82, Item.CRIT_CHANCE, 9.48));
        Item ring = item(wholeRing ? "[EXP] Undying Ring" : "Undying Ring", 153600, 0, "Immortal", 104, Item.LIFESTEAL, 13.67, Item.HEALTH, 8.63, Item.TRIPLE, 14.90, Item.RANGED_DEF, 96.36);
        if (wholeRing) ring.add(Item.CRIT_DAMAGE, 73.77);
        b.items.put(Slot.RING, ring);
        Item cloak = item("Frozen Cloak", 0, 0, "Epic", 40, Item.DAMAGE, 44.96, Item.HEALTH, 35.60, Item.ATTACK_SPEED, 19.91);
        cloak.raw = "+35.6%damage+35.6%health+19.91%attackspeed+9.36%damage";
        b.items.put(Slot.CLOAK, cloak);
        for (Slot s : Slot.values()) b.runes.put(s, s == Slot.WINGS ? 9 : 8);
        return b;
    }

    private void openProfile() throws Exception {
        SystemClock.now += 20_000;
        ProfileParser.Profile p = ProfileParser.parseOwn(frame("own_profile_20261228"), 1272, 2772);
        assertNotNull(p);
        // the pets are not in this gear: the power is no difference here
        Build.Stats st = Store.load(app).stats();
        p.power = st.hit * st.hp;
        for (int i = 0; i < 2; i++) profile.onFrame(null);
        for (int i = 0; i < 2; i++) profile.onFrame(p);
    }

    private void openPopup(List<PickParser.Box> f) {
        for (int i = 0; i < 2; i++) popup.miss();
        for (int i = 0; i < 3; i++) popup.onFrame(f, 1272, 2772, null);
    }

    private void pickOne(String id) throws Exception {
        for (int i = 0; i < 2; i++) pick.onFrame(new ArrayList<>());
        for (int i = 0; i < 2; i++) pick.onFrame(frame(id));
    }

    private static int count(List<String> in, String start) {
        int n = 0;
        for (String s : in) if (s.startsWith(start)) n++;
        return n;
    }

    private int said(String start) { return count(host.said, start); }

    private String last() { return host.said.get(host.said.size() - 1); }

    @Test
    public void theShortRingMakesItWaitUntilTheRingIsRead() throws Exception {
        gear(false);
        openProfile();
        assertEquals("Auto-pick is paused. Missing in the stored gear: Crit Damage (profile 306.14%, stored 232.37%). On your profile, open this item: Ring", last());
        assertFalse(Store.autoPickTaps(app));

        restart();   // the service again: it still waits
        assertNull("no new start", Store.waitAtStart(app));
        assertNotNull(Store.gearWait(app));
        pickOne("pick_necklace_two_plain");
        assertEquals("not tapped", 0, host.taps);
        assertEquals("Auto-pick is paused, you choose. Missing in the stored gear: Crit Damage. On your profile, open this item: Ring", last());
        assertEquals("the verdict was made and kept", "OK", Store.lastPick(app).getString("status"));
        assertTrue(Store.lastPick(app).has("verdict"));

        openPopup(frame("own_ring_exp_lvl104_b"));
        assertEquals("Auto-pick is back. Now read: Crit Damage", last());
        assertNull(Store.gearWait(app));
        pickOne("pick_necklace_two_plain");
        assertTrue("taps again", host.taps > 0);
    }

    /** Without a look at the profile: the ring 1.2.0 left short is known at the service's start. */
    @Test
    public void aStoredItemShortOfALineMakesItWaitFromTheStart() throws Exception {
        gear(false);
        GearWait w = Store.waitAtStart(app);
        assertNotNull(w);
        assertEquals("Auto-pick is paused. Missing in the stored gear: a stat line. On your profile, open this item: Ring", w.started().en());
        assertFalse(Store.autoPickTaps(app));
        // another item read, another service start: still short
        openPopup(frame("own_backpack_exp_lvl86"));
        assertNull(Store.waitAtStart(app));
        assertNotNull(Store.gearWait(app));
        // the ring's own Pick One reads it whole: the wait ends there and that Pick One is tapped
        pickOne("pick_ring_exp_left_5subs");
        assertNull(Store.gearWait(app));
        assertEquals("Auto-pick is back. Now read: a stat line", host.said.get(host.said.size() - 1));
        assertTrue(host.taps > 0);
        assertNull(Store.waitAtStart(app));
        assertTrue(Store.autoPickTaps(app));
    }

    /** Fresh install, example gear, an empty slot, an unknown rarity, wings and cloaks, whole gear: no wait. */
    @Test
    public void nothingElseMakesItWaitFromTheStart() {
        assertNull("nothing stored yet", Store.waitAtStart(app));
        Store.save(app, Build.defaults());   // as a changed setting stores the example gear
        assertNull(Store.waitAtStart(app));
        gear(true);
        assertNull(Store.waitAtStart(app));
        Build b = Store.load(app);
        b.items.remove(Slot.HELMET);
        b.items.put(Slot.GLOVES, item("Crimson Gloves", 73500, 0, "", 15, Item.CRIT_DAMAGE, 66.11));
        b.items.put(Slot.WINGS, item("Celestial", 711510, 2370000, "Immortal", 100, Item.CRIT_DAMAGE, 72.07));
        b.items.put(Slot.CLOAK, item("Frozen Cloak", 0, 0, "Epic", 40, Item.DAMAGE, 35.6, Item.HEALTH, 35.6));
        Store.save(app, b);
        assertNull(Store.waitAtStart(app));
        assertTrue(Store.autoPickTaps(app));
    }

    /** A complete profile without a missing stat says the stored lines are all there are: also after a restart. */
    @Test
    public void theProfileHasTheLastWordOnAShortItem() throws Exception {
        gear(true);
        Build b = Store.load(app);
        // the gear as the profile has it, with the necklace's Crit Chance held by the gloves: a necklace of two lines
        b.items.get(Slot.NECKLACE).pct.remove(Item.CRIT_CHANCE);
        b.items.get(Slot.GLOVES).add(Item.CRIT_CHANCE, 9.48);
        Store.save(app, b);
        assertNotNull(Store.waitAtStart(app));
        openProfile();
        assertEquals("Auto-pick is back: the stored gear matches the profile", last());
        assertNull(Store.gearWait(app));
        assertNull("not again for the same item", Store.waitAtStart(app));
        assertTrue(Store.autoPickTaps(app));
    }

    /**
     * The ring short of +73.77% Critical Damage and a necklace stored wrong, which hides it in the sum: no stat is missing,
     * four are lower. The wait goes on until the items are read, first the necklace, then the ring.
     */
    @Test
    public void aWrongNecklaceDoesNotHideTheShortRing() throws Exception {
        gear(false);
        Build b = Store.load(app);
        b.items.put(Slot.NECKLACE, item("Undying Necklace", 0, 482000, "Immortal", 94, Item.MELEE, 34.0, Item.ATTACK_SPEED, 38.9, Item.CRIT_DAMAGE, 80.0, Item.CRIT_CHANCE, 9.6));
        Store.save(app, b);
        openProfile();   // no service start before: the short ring starts it here too
        assertNotNull(Store.gearWait(app));
        assertEquals(host.said.toString(), 1, said("Auto-pick stays paused until the stored gear matches the profile. On your profile, open your items one by one"));
        assertTrue(last(), last().startsWith("Profile check: 4 differences"));
        assertEquals(0, said("Auto-pick is back"));
        assertNull(Store.waitAtStart(app));
        openProfile();
        assertNotNull(Store.gearWait(app));

        b = Store.load(app);   // the necklace as its popup reads it
        Item wrong = b.items.put(Slot.NECKLACE, item("Undying Necklace", 0, 482000, "Immortal", 94, Item.MELEE, 33.85, Item.ATTACK_SPEED, 38.82, Item.CRIT_CHANCE, 9.48));
        assertNull(Store.saveItem(app, b, Slot.NECKLACE, wrong, "item popup over my profile"));
        openProfile();
        assertTrue(last(), last().startsWith("Auto-pick is paused. Missing in the stored gear: Crit Damage (profile 306.14%, stored 232.37%)"));
        openPopup(frame("own_ring_exp_lvl104_b"));
        assertNull(Store.gearWait(app));
        openProfile();
        assertEquals("Profile check: the stored gear matches the profile", last());
    }

    /** A profile reading with a row not read, during the wait: the differences as ever, but not the wait's start again. */
    @Test
    public void anIncompleteProfileDoesNotRepeatTheStart() throws Exception {
        gear(false);
        openProfile();
        String kept = Store.gearWait(app).json().toString();
        SystemClock.now += 20_000;
        ProfileParser.Profile p = ProfileParser.parseOwn(frame("own_profile_20261228"), 1272, 2772);
        p.stats.remove(p.statLines.remove(4)[0]);
        for (int i = 0; i < 2; i++) profile.onFrame(null);
        for (int i = 0; i < 2; i++) profile.onFrame(p);
        assertEquals(1, said("Auto-pick is paused."));
        assertTrue(last(), last().startsWith("Profile check: "));
        assertEquals(kept, Store.gearWait(app).json().toString());
        assertEquals(1, count(host.log, "Auto-pick's wait is left as it is"));
    }

    /** The other order: the ring first ends the wait, its line is read. */
    @Test
    public void theRingReadFirstEndsItToo() throws Exception {
        gear(false);
        Build b = Store.load(app);
        b.items.get(Slot.NECKLACE).add(Item.CRIT_DAMAGE, 80.0);
        Store.save(app, b);
        openProfile();
        assertNotNull(Store.gearWait(app));
        openPopup(frame("own_ring_exp_lvl104_b"));
        assertNull(Store.gearWait(app));
        assertEquals("Auto-pick is back. Now read: a stat line", last());
    }

    /** The short item given up for the advised one: the wait ends with that, and it is said. In the app too. */
    @Test
    public void theAdvisedItemTakenEndsItWithAWord() throws Exception {
        for (boolean inTheApp : new boolean[]{false, true}) {
            gear(true);
            Build b = Store.load(app);
            b.items.put(Slot.NECKLACE, item("Undying Necklace", 0, 482000, "Immortal", 94, Item.MELEE, 33.85));
            Store.save(app, b);
            assertNotNull(Store.waitAtStart(app));
            PickParser.Pick p = PickParser.parse(frame("pick_necklace_two_plain"));
            if (inTheApp) {
                Store.saveLastPick(app, Slot.NECKLACE, p.left, p.right, "OK", null);
                assertTrue(Store.applyLastPick(app, true).endsWith(" · Auto-pick is back. Now read: a stat line"));
            } else {
                PickScreen.assumeChosen(host, Slot.NECKLACE, p.right);
                assertEquals("Auto-pick is back. Now read: a stat line", last());
            }
            assertNull(Store.gearWait(app));
        }
    }

    /** With the fix the ring is stored whole, and the profile check has nothing to wait for. */
    @Test
    public void itNeverStartsWithTheWholeRing() throws Exception {
        gear(true);
        assertNull(Store.waitAtStart(app));
        for (String id : new String[]{"own_ring_exp_lvl104_a", "own_ring_exp_lvl104_b", "own_backpack_exp_lvl86", "own_cloak_frozen_damage_sub"}) openPopup(frame(id));
        assertEquals(host.said.toString(), 0, said("Ring updated") + said("Backpack updated") + said("Cape updated"));
        openProfile();
        assertNull(Store.gearWait(app));
        assertEquals("Profile check: the stored gear matches the profile", last());
    }

    /** The equipped card read again and again without its Critical Damage: each time the stored line is put back. */
    @Test
    public void aLostLineIsPutBackOnEveryFrame() throws Exception {
        gear(true);
        List<PickParser.Box> f = new ArrayList<>();
        int y = 0;
        for (PickParser.Box b : frame("pick_ring_exp_left_5subs")) if (b.text.startsWith("+73.77%")) y = b.t;
        for (PickParser.Box b : frame("pick_ring_exp_left_5subs")) if (b.cx() > 620 || b.t < y - 5 || b.t > y + 75) f.add(b);
        for (int i = 0; i < 5; i++) pick.onFrame(f);
        assertEquals("OK", Store.lastPick(app).getString("status"));
        assertEquals(1, count(host.log, "Equipped card not read completely, the stored item is used: +73.77% Crit Damage"));
        assertEquals("one verdict", 1, count(host.log, "Ring: "));
        assertEquals(73.77, Store.load(app).items.get(Slot.RING).get(Item.CRIT_DAMAGE), 1e-9);
    }

    /** Less of a stat than stored, a level or a rune: told as before, auto-pick goes on. */
    @Test
    public void otherDifferencesDoNotMakeItWait() throws Exception {
        gear(true);
        Build b = Store.load(app);
        b.items.get(Slot.NECKLACE).add(Item.BLOCK, 3.0);
        b.items.get(Slot.WINGS).level = 99;
        b.runes.put(Slot.RING, 7);
        Store.save(app, b);
        openProfile();
        assertNull(Store.gearWait(app));
        assertTrue(last(), last().startsWith("Profile check: "));
        assertTrue(Store.autoPickTaps(app));
    }

    /** With a missing stat and another difference, both are told. */
    @Test
    public void theOtherDifferencesAreToldBesideTheWait() throws Exception {
        gear(false);
        Build b = Store.load(app);
        b.items.get(Slot.WINGS).level = 99;
        Store.save(app, b);
        openProfile();
        assertEquals(host.said.toString(), 1, said("Auto-pick is paused."));
        assertEquals("Profile check: 1 difference · Wing level: profile 100, stored 99", last());
    }

    /** The player is told at the first Pick One left to them, then once a minute; the log has every one. */
    @Test
    public void toldAtTheFirstPickOneThenOnceAMinute() throws Exception {
        gear(false);
        openProfile();
        for (int i = 0; i < 4; i++) {
            pickOne("pick_necklace_two_plain");
            SystemClock.now += 5_000;
        }
        assertEquals(1, said("Auto-pick is paused, you choose"));
        SystemClock.now += 60_000;
        pickOne("pick_necklace_two_plain");
        assertEquals(2, said("Auto-pick is paused, you choose"));
        assertEquals(5, count(host.log, "Auto-pick waits, this Pick One is left to the player"));
        assertEquals(0, host.taps);
    }

    /** With auto-pick off nothing is said of it; switched on later, it waits. */
    @Test
    public void nothingIsSaidWithAutoPickOff() throws Exception {
        gear(false);
        Store.setAutoPick(app, false);
        openProfile();
        pickOne("pick_necklace_two_plain");
        assertEquals(host.said.toString(), 0, said("Auto-pick"));
        assertTrue(last(), last().startsWith("Profile check: "));
        Store.setAutoPick(app, true);
        assertFalse(Store.autoPickTaps(app));
    }

    /** The popup of an item with a line not read: said once per item opened. */
    @Test
    public void anItemNotReadCompletelyIsTold() throws Exception {
        gear(true);
        List<PickParser.Box> ring = without("own_ring_exp_lvl104_a", 1570, 1585);        // "+73.77% Critical Damage": the parser refuses it
        List<PickParser.Box> lastLine = without("own_ring_exp_lvl104_a", 1740, 1750);    // only the stored ring tells
        List<PickParser.Box> pack = without("own_backpack_exp_lvl86", 1575, 1590);
        String text = "The item was not read completely: open it again", log = "Own item popup not read: ";
        openPopup(ring);
        popup.onFrame(ring, 1272, 2772, null);
        popup.onStill();
        assertEquals(host.said.toString(), 1, said(text));
        // another item right after it, within the 15 s in which 1.2.0 logged nothing more
        for (int i = 0; i < 3; i++) popup.onFrame(pack, 1272, 2772, null);
        assertEquals(2, said(text));
        assertEquals(host.log.toString(), 1, count(host.log, log + "Undying Ring"));
        assertEquals(host.log.toString(), 1, count(host.log, log + "Crimson Backpack"));
        for (String s : new String[]{"RING", "OFFHAND"}) {
            org.json.JSONObject r = GearTrail.parse(Store.gearTrail(app)).getJSONObject(s).getJSONObject("refused");
            assertEquals("item popup over my profile", r.getString("screen"));
            assertFalse(r.getString("lack").isEmpty());
        }
        openPopup(lastLine);
        assertEquals(3, said(text));
        openPopup(frame("own_ring_exp_lvl104_a"));
        assertEquals("a popup read whole", 3, said(text));
        // one bad frame while the popup opens is no failure
        popup.miss();
        popup.miss();
        popup.onFrame(ring, 1272, 2772, null);
        for (int i = 0; i < 2; i++) popup.onFrame(frame("own_ring_exp_lvl104_a"), 1272, 2772, null);
        assertEquals(3, said(text));
    }

    /** The Wings screen with a line of the stored wing not read: said once per opening, the wing kept. */
    @Test
    public void aWingNotReadCompletelyIsTold() throws Exception {
        List<PickParser.Box> all = frame("83f8ad38"), less = new ArrayList<>(), two = new ArrayList<>();
        List<Integer> rows = new ArrayList<>();
        for (PickParser.Box b : all) if (b.text.matches("^\\+\\d+\\.\\d+%.*")) rows.add(b.cy());
        for (PickParser.Box b : all) {
            boolean last = b.l > 420 && Math.abs(b.cy() - rows.get(rows.size() - 1)) < 12, first = b.l > 420 && Math.abs(b.cy() - rows.get(0)) < 12;
            if (!last) less.add(b);
            if (!last && !first) two.add(b);
        }
        DetailScreen wings = new DetailScreen(host);
        for (int i = 0; i < 2; i++) wings.onFrame(all);
        String stored = Store.load(app).items.get(Slot.WINGS).describe(), text = "The item was not read completely: open it again";
        assertEquals("Celestial", Store.load(app).items.get(Slot.WINGS).name);
        for (int opening = 1; opening <= 2; opening++) {
            for (int i = 0; i < 2; i++) wings.onFrame(new ArrayList<>());
            for (int i = 0; i < 2; i++) wings.onFrame(less);
            for (int i = 0; i < 2; i++) wings.onFrame(two);
            assertEquals(host.said.toString(), opening, said(text));
        }
        assertEquals(stored, Store.load(app).items.get(Slot.WINGS).describe());
    }

    @Test
    public void theReportShowsTheWait() throws Exception {
        gear(false);
        openProfile();
        GearWait w = Store.gearWait(app);
        assertEquals(73.77, w.json().getJSONObject("missing").getJSONArray(Item.CRIT_DAMAGE).getDouble(0), 0.01);
        assertEquals("RING", w.json().getJSONArray("short").getString(0));
    }
}
