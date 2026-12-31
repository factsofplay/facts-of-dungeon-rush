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

import com.factsofplay.dungeonrush.engine.AutoLootParser;
import com.factsofplay.dungeonrush.engine.BadgeSampler;
import com.factsofplay.dungeonrush.engine.EnchantParser;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.MasteryGrid;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.RecordedImage;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.T;

import java.io.File;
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
 * Issue #53: every value on the ME tab keeps the time of its last reading. The screen handlers themselves read
 * recorded screens; what they leave in Store is read back in a new process, as the ME tab does (Facts).
 */
public class ReadingsTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final Map<String, Map<String, Object>> disk = new HashMap<>();
    private App app;
    private Host host;
    private long start;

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

    final class Host implements ScreenHost {
        final List<String> said = java.util.Collections.synchronizedList(new ArrayList<>()), log = java.util.Collections.synchronizedList(new ArrayList<>());

        @Override public Context context() { return app; }
        @Override public void log(String m) { log.add(m); }
        @Override public void notifyUser(T.Msg m) { said.add(m.en()); }
        @Override public void tip(String id) { }
        @Override public void runOnMain(Runnable r) { }
        @Override public void runOnWorker(Runnable r, long delayMs) { }
        @Override public boolean gameOnScreen() { return false; }
        @Override public boolean hidden() { return false; }
        @Override public String foregroundForLog() { return ""; }
        @Override public void pickFrameSeen() { }
        @Override public OverlayView overlay() { return null; }
    }

    @Before
    public void newProcess() {
        Store.forgetForTests();
        app = new App();
        host = new Host();
        start = System.currentTimeMillis();
    }

    @After
    public void end() {
        Store.forgetForTests();
    }

    private static List<PickParser.Box> frame(String id) throws Exception { return AutoPickWaitTest.frame(id); }

    private Facts facts() { return new Facts(app); }

    /** What a new process reads: the text, with a time between the test's start and now. */
    private String kept(String what) {
        Store.forgetForTests();
        app = new App();
        Store.Reading r = Store.reading(app, what);
        assertNotNull(what + " has no reading; log " + host.log, r);
        assertTrue(what, r.at >= start && r.at <= System.currentTimeMillis());
        return r.value;
    }

    @Test
    public void mainScreenKeepsTheForgeLevelsTime() throws Exception {
        new SettingsScreen(host).onFrame(frame("162643b2"), 1182);
        kept("forge");
        Facts f = facts();
        assertEquals("58", f.forge.value);
        assertTrue(f.forge.at >= start);
        assertNull(f.maxLevel.value);
    }

    /** A level the judge holds back (58 read against 90) is no reading of the stored one: it gets no time. */
    @Test
    public void aLevelHeldBackGetsNoTime() throws Exception {
        Store.saveForgeLevel(app, 90);
        SettingsScreen s = new SettingsScreen(host);
        s.onFrame(frame("162643b2"), 1182);
        assertNull(Store.reading(app, "forge"));
        assertEquals("90", facts().forge.value);
        assertEquals("known, its time is not", 0, facts().forge.at);
        s.onFrame(frame("162643b2"), 1182);
        assertNull("the same screen again", Store.reading(app, "forge"));
        SystemClock.now += 30_000;
        s.onFrame(frame("162643b2"), 1182);
        kept("forge");
        assertEquals("58", facts().forge.value);
    }

    /** "Lv158" with 58 stored may be 158: the level stays, and it is no reading of it. */
    @Test
    public void aTextWithTwoMeaningsGetsNoTime() throws Exception {
        Store.saveForgeLevel(app, 58);
        List<PickParser.Box> f = new ArrayList<>();
        int changed = 0;
        for (PickParser.Box b : frame("162643b2")) {
            boolean level = b.text.replace(" ", "").matches("(?i)lv.?58");
            if (level) changed++;
            f.add(level ? new PickParser.Box("Lv158", b.l, b.t, b.r, b.b) : b);
        }
        assertEquals("the recorded screen shows the level once", 1, changed);
        SettingsScreen s = new SettingsScreen(host);
        for (int i = 0; i < 3; i++) s.onFrame(f, 1182);
        assertNull(Store.reading(app, "forge"));
        assertEquals(58, Store.forgeLevel(app));
        assertEquals(host.log.toString(), 1, host.log.stream().filter(l -> l.startsWith("Forge level not told: 58 or 158")).count());
    }

    /** The Auto Loot popup's row is filed under the forge level only while that was read lately; the report tells both. */
    @Test
    public void oddsWantARecentForgeLevel() throws Exception {
        AutoLootParser.Result r = AutoLootParser.parse(frame("55ee5826"), null);
        Store.saveForgeLevel(app, 102);
        LootScreen loot = new LootScreen(host);
        loot.onFrame(r, null);
        assertEquals("the level was never read since the times are kept", "", Store.forgeOdds(app));
        for (long age : new long[]{61, -5, 59}) {   // minutes; -5: the phone's clock was set back
            app.getSharedPreferences("factsofplay", 0).edit().putString("readings",
                    "{\"forge\":{\"v\":\"\",\"t\":" + (System.currentTimeMillis() - age * 60_000) + "}}").apply();
            Store.forgetForTests();
            loot.onFrame(r, null);
            assertEquals(age + " min", age == 59, !Store.forgeOdds(app).isEmpty());
        }
        loot.stop();
        assertTrue(host.log.toString(), host.log.contains("Drop odds of forge level 102 read from Auto Loot: [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 42.91, 56.0, 1.09"
                + ", 0.0".repeat(com.factsofplay.dungeonrush.engine.DropModel.readRows(Store.forgeOdds(app)).get(102).length - 10) + "]"));
        org.json.JSONObject game = Share.reportJson(app, new org.json.JSONArray()).getJSONObject("game");
        assertTrue(game.toString(), game.getString("forgeOdds").startsWith("102:"));
        assertTrue(game.getJSONObject("read").has("forge") && game.getJSONObject("read").has("loot"));
    }

    @Test
    public void maxItemLevelPopupKeepsItsTime() throws Exception {
        new SettingsScreen(host).onFrame(frame("742a782a"), 1182);
        kept("maxLevel");
        Facts f = facts();
        assertEquals("108", f.maxLevel.value);
        assertTrue(f.maxLevel.at >= start);
    }

    /** Level 0 multiplies by 1.00, the value a mastery never read has too: until 1.2.1 it was never stored. */
    @Test
    public void movementSpeedAtLevelZeroIsStored() throws Exception {
        List<PickParser.Box> zero = new ArrayList<>();
        int changed = 0;
        for (PickParser.Box b : frame("0f238afb")) {
            String t = b.text.trim();
            if (t.startsWith("x1.20") || t.startsWith("X1.20")) { t = "x1.00 > x1.05"; changed++; }
            zero.add(new PickParser.Box(t, b.l, b.t, b.r, b.b));
        }
        assertEquals("the recorded popup shows x1.20 once", 1, changed);
        assertFalse(Store.moveMasteryKnown(app));
        SettingsScreen s = new SettingsScreen(host);
        s.onFrame(zero, 1182);
        s.onFrame(zero, 1182);
        app = new App();
        assertTrue(Store.moveMasteryKnown(app));
        assertEquals(1.0, Store.moveMastery(app), 0);
        assertEquals("said once: " + host.said, 1, host.said.size());
    }

    @Test
    public void masteryScreenKeepsEveryLevel() throws Exception {
        assertTrue(new MasteryScreen(host).onFrame(frame("05840a38"), 1182));
        kept("mastery");
        Facts f = facts();
        assertEquals("{Auto-Loot Speed=4, EXP Boost Multiplier=1, Offer Gem Chance=1, Summon Capacity=2, Max Offline Time=6, Max Pickaxes=3, "
                + "Max Item Level=4, Extended EXP Boost=1, Offline Earning Rate=6, Movement Speed=4}", f.masteries.toString());
        assertTrue(f.mastery.at >= start);
    }

    /** A frame that lacks a row renews the levels it shows; the age told is the oldest level's. */
    @Test
    public void theMasteriesAgeIsTheOldestLevels() throws Exception {
        MasteryGrid.Result all = MasteryGrid.parse(frame("05840a38"), 1182), nine = new MasteryGrid.Result();
        for (MasteryGrid.Tile t : all.tiles) if (t.index != 9) nine.tiles.add(t);
        String then = Facts.mastery(null, all, 1_000_000);
        assertEquals("seen again within a minute: nothing to write", then, Facts.mastery(then, all, 1_059_000));
        String now = Facts.mastery(then, nine, 9_000_000);
        Store.noteReading(app, "mastery", now);
        assertEquals(10, facts().masteries.size());
        assertEquals("Movement Speed was last seen then", 1_000_000, facts().mastery.at);
        Store.noteReading(app, "mastery", Facts.mastery(now, all, 9_100_000));
        assertEquals(9_000_000 + 100_000, facts().mastery.at);
    }

    @Test
    public void autoLootPopupKeepsItsTime() throws Exception {
        AutoLootParser.Result r = AutoLootParser.parse(frame("7987d5f5"), null);
        assertNotNull(AutoLootParser.lastFailure, r);
        LootScreen loot = new LootScreen(host);
        loot.onFrame(r, null);
        loot.stop();
        kept("loot");
        Facts f = facts();
        assertEquals("Mythic, Artifact", f.kept.value);
        assertTrue(f.kept.at >= start);
    }

    @Test
    public void enchantmentScreenKeepsTheRunesNotOn() throws Exception {
        List<PickParser.Box> boxes = frame("f780f915");
        Map<Slot, EnchantParser.Badge> badges = BadgeSampler.sample("Enchantment", boxes, RecordedImage.load("img/enchant_20261112.png"));
        Store.save(app, AutoPickWaitTest.gearOf(true));
        EnchantScreen e = new EnchantScreen(host);
        assertTrue(e.onFrame(boxes, badges));
        assertNull("not before the reading held", Store.reading(app, "runes"));
        Thread.sleep(950);   // EnchantScreen.STABLE_MS
        assertTrue(e.onFrame(boxes, badges));
        assertTrue(host.said.toString(), host.said.get(0).startsWith("Runes updated: "));
        assertTrue("the recorded panel is not full and every tile is known", ((EnchantParser.Badges) badges).ownedWhole);
        assertEquals(Facts.runes(((EnchantParser.Badges) badges).owned, true), kept("runes"));
        assertNotNull(facts().runes.value);
        assertTrue(facts().runesOn);
        assertEquals(6, Store.load(app).rune(Slot.WINGS));
        e.hide();
    }

    /** Without the pixels most runes not on are missed: that is no reading, and never "none". */
    @Test
    public void runesWithoutTheirColoursAreNoReading() throws Exception {
        Store.save(app, AutoPickWaitTest.gearOf(true));
        EnchantScreen e = new EnchantScreen(host);
        e.onFrame(frame("f780f915"), null);
        Thread.sleep(950);
        e.onFrame(frame("f780f915"), null);
        assertTrue("the slots' runes were taken: " + host.said, host.said.get(0).startsWith("Runes updated: "));
        assertNull(facts().runes.value);
        e.hide();
    }

    /** The Enchantment screen with these colours at the 15 places of the runes not on. */
    private String runesShown(int... colours) throws Exception {
        List<PickParser.Box> boxes = frame("f780f915");
        List<int[]> places = EnchantParser.ownedSpots(boxes);
        BadgeSampler.Pixels px = new BadgeSampler.Pixels() {
            @Override public int width() { return 1182; }
            @Override public int height() { return 2576; }
            @Override public int rgb(int x, int y) {
                for (int i = 0; i < places.size(); i++)
                    if (Math.abs(x - places.get(i)[0]) < 60 && Math.abs(y - places.get(i)[1]) < 60) return i < colours.length ? colours[i] : 0x181818;
                return 0xFFFFFF;   // the title: not dimmed
            }
        };
        Store.save(app, AutoPickWaitTest.gearOf(true));
        EnchantScreen e = new EnchantScreen(host);
        Map<Slot, EnchantParser.Badge> badges = BadgeSampler.sample("Enchantment", boxes, px);
        e.onFrame(boxes, badges);
        Thread.sleep(1900);   // twice EnchantScreen.STABLE_MS: here no slot has a rune
        e.onFrame(boxes, badges);
        e.hide();
        return facts().runes.value;
    }

    /**
     * The game shows 15 runes at once, the lowest first: a full panel is not told as the whole stock, nor one with a tile
     * whose colour is no tier's. An empty place is the dark panel (every one in the bug reports).
     */
    @Test
    public void aPanelNotSurelyWholeIsNotToldAsTheStock() throws Exception {
        T.setLang(T.EN);
        int one = 0xC8C8C8, two = 0xE0C69D, odd = 0x20C0A0;
        int[] full = new int[15];
        java.util.Arrays.fill(full, one);
        assertEquals("+1 x15, maybe more", runesShown(full));
        assertEquals("+1 x14", runesShown(java.util.Arrays.copyOf(full, 14)));
        assertEquals("+2, +1 x2, maybe more", runesShown(one, one, two, odd));
        assertEquals("+2, +1 x2", runesShown(one, one, two));
        assertEquals("nothing told: the last reading stays", "+2, +1 x2", runesShown(odd));
        assertEquals("none", runesShown());
    }

    /** Equal runes are told once with their number; one alone without. */
    @Test
    public void equalRunesAreGrouped() {
        T.setLang(T.EN);
        assertEquals("+5 x3, +4 x2, +1", Facts.grouped(Facts.runes(List.of(4, 5, 1, 5, 4, 5), true)));
        assertEquals("+7", Facts.grouped("+7"));
        Store.noteReading(app, "runes", Facts.runes(List.of(5, 5, 5, 4), true));
        assertEquals("+5 x3, +4", facts().runes.value);
        Store.noteReading(app, "runes", Facts.runes(new ArrayList<>(), true));
        assertEquals("none", facts().runes.value);
    }

    /** Right to left: signs and slashes keep their place inside the isolates, the words around them stay outside. */
    @Test
    public void numbersKeepTheirOrderInArabic() {
        try {
            T.setLang(T.AR);
            assertEquals("\u2066+5, +4\u2069", Facts.grouped("+5 +4"));
            assertTrue(Facts.grouped("+5 +4 ?").startsWith("\u2066+5, +4\u2069"));
            assertEquals("\u2066?/15\u2069", Facts.ltr("?/15"));
            Store.save(app, AutoPickWaitTest.gearOf(true));
            for (String[] t : facts().totals) assertTrue(t[1], t[1].startsWith("\u2066") && t[1].endsWith("\u2069"));
        } finally {
            T.setLang(T.EN);
        }
        assertEquals("+5, +4", Facts.grouped("+5 +4"));
    }

    /** A new install: load() gives the example gear, which is not the player's. */
    @Test
    public void nothingReadYet() {
        Facts f = facts();
        for (Facts.Fact x : new Facts.Fact[]{f.forge, f.maxLevel, f.kept, f.mastery, f.runes}) assertNull(x.label, x.value);
        assertEquals(0, f.gearRead);
        assertTrue(f.totals.isEmpty());
        assertFalse(f.runesOn);
        for (Slot s : Slot.values()) assertTrue(f.example(s));
    }

    /** The first Pick One stores its item beside seven example ones: only what was read is counted and summed. */
    @Test
    public void theExampleGearIsNotCounted() throws Exception {
        PickScreen pick = new PickScreen(host);
        for (int i = 0; i < 2; i++) pick.onFrame(frame("pick_necklace_two_plain"));
        Facts f = facts();
        assertEquals(1, f.gearRead);
        assertFalse(f.example(Slot.NECKLACE));
        assertTrue(f.example(Slot.WEAPON));
        List<String> want = new ArrayList<>(), got = new ArrayList<>();
        for (Map.Entry<String, Double> e : Store.load(app).items.get(Slot.NECKLACE).pct.entrySet())
            want.add(Labels.tr(e.getKey()) + " " + T.pct(T.lang(), e.getValue() / 100, 1, false));
        for (String[] t : f.totals) got.add(t[0] + " " + t[1]);
        java.util.Collections.sort(want);
        java.util.Collections.sort(got);
        assertEquals(want, got);
        assertFalse("the example's runes are not the player's", f.runesOn);
    }
}
