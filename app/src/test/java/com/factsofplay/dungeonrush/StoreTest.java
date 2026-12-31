package com.factsofplay.dungeonrush;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.StorageLayout;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 1.1.16: Store's wiring of the large texts and the opponent profiles, on the desktop JVM: a Context with a folder and
 * preferences that behave like Android's (commit() changes the values in memory first and may then fail to write
 * them to disk; a new process reads what is on disk).
 */
public class StoreTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** What each preferences file holds on disk, kept across "processes". */
    private final Map<String, Map<String, Object>> disk = new HashMap<>();
    private App app;

    @Before
    public void newProcess() {
        Store.forgetForTests();
        app = new App();
    }

    @After
    public void forget() {
        Store.forgetForTests();
    }

    /** One process: its preferences read from disk once, like Android's SharedPreferencesImpl. */
    final class App extends ContextWrapper {
        final Map<String, Prefs> prefs = new HashMap<>();
        volatile Runnable onApplicationContext;

        App() {
            super(null);
        }

        @Override
        public Context getApplicationContext() {
            Runnable r = onApplicationContext;
            if (r != null) r.run();
            return this;
        }

        @Override
        public File getFilesDir() {
            return new File(tmp.getRoot(), "files");
        }

        @Override
        public File getCacheDir() {
            return new File(tmp.getRoot(), "cache");
        }

        @Override
        public synchronized SharedPreferences getSharedPreferences(String name, int mode) {
            return prefs.computeIfAbsent(name, n -> new Prefs(disk.computeIfAbsent(n, k -> new HashMap<>())));
        }
    }

    static final class Prefs implements SharedPreferences {
        final Map<String, Object> memory, disk;
        volatile boolean failCommit;

        Prefs(Map<String, Object> disk) {
            this.disk = disk;
            this.memory = new HashMap<>(disk);
        }

        @Override public synchronized Map<String, ?> getAll() { return new HashMap<>(memory); }
        @Override public synchronized String getString(String k, String d) { return memory.containsKey(k) ? (String) memory.get(k) : d; }
        @SuppressWarnings("unchecked")
        @Override public synchronized Set<String> getStringSet(String k, Set<String> d) { return memory.containsKey(k) ? (Set<String>) memory.get(k) : d; }
        @Override public synchronized int getInt(String k, int d) { return memory.containsKey(k) ? (Integer) memory.get(k) : d; }
        @Override public synchronized long getLong(String k, long d) { return memory.containsKey(k) ? (Long) memory.get(k) : d; }
        @Override public synchronized float getFloat(String k, float d) { return memory.containsKey(k) ? (Float) memory.get(k) : d; }
        @Override public synchronized boolean getBoolean(String k, boolean d) { return memory.containsKey(k) ? (Boolean) memory.get(k) : d; }
        @Override public synchronized boolean contains(String k) { return memory.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }

        @Override
        public Editor edit() {
            Map<String, Object> put = new HashMap<>();
            Set<String> removed = new java.util.HashSet<>();
            return new Editor() {
                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { put.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { put.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { removed.add(k); return this; }
                @Override public Editor clear() { throw new UnsupportedOperationException(); }

                @Override
                public boolean commit() {
                    synchronized (Prefs.this) {
                        memory.keySet().removeAll(removed);
                        memory.putAll(put);
                        if (failCommit) return false;
                        disk.clear();
                        disk.putAll(memory);
                        return true;
                    }
                }

                @Override
                public void apply() {
                    commit();
                }
            };
        }
    }

    private File textFile(String key) {
        return new File(new File(app.getFilesDir(), StorageLayout.TEXT_DIR), StorageLayout.fileName(key));
    }

    private Prefs main() {
        return (Prefs) app.getSharedPreferences(StorageLayout.MAIN_PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The worker writes a log line holding the Store lock while the screen reads the log for the first time without
     * it. Before 1.1.16's fix the screen held the log's map entry and waited for the Store lock, and the worker held
     * the Store lock and waited for the map entry: both hung for good.
     */
    @Test(timeout = 30_000)
    public void theFirstLogLineAndTheFirstLogReadDoNotDeadlock() throws Exception {
        CountDownLatch workerInLock = new CountDownLatch(1);
        Thread[] screen = new Thread[1];
        Thread worker = new Thread(() -> Store.log(app, "first line"), "worker");
        app.onApplicationContext = () -> {
            if (Thread.currentThread() != worker) return;
            app.onApplicationContext = null;
            // the worker is inside Store.log (Store lock held): let the screen start its first read, and go on once
            // it waits for a lock or is done
            workerInLock.countDown();
            long until = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < until) {
                Thread s = screen[0];
                if (s != null && (s.getState() == Thread.State.BLOCKED || s.getState() == Thread.State.TERMINATED)) break;
                Thread.onSpinWait();
            }
        };
        String[] read = new String[1];
        screen[0] = new Thread(() -> {
            try {
                workerInLock.await();
            } catch (InterruptedException e) {
                return;
            }
            read[0] = Store.logText(app);
        }, "screen");
        worker.setDaemon(true);
        screen[0].setDaemon(true);
        worker.start();
        screen[0].start();
        worker.join(10_000);
        screen[0].join(10_000);
        assertFalse("the worker hangs", worker.isAlive());
        assertFalse("the screen hangs", screen[0].isAlive());
        assertTrue(Store.logText(app), Store.logText(app).endsWith("  first line"));
    }

    /**
     * Removing the old keys failed after the texts were copied (commit() false): the text written since is not put
     * back to the old one when the next process tries the move again.
     */
    @Test
    public void aRetriedMoveDoesNotPutOldTextOverANewerFile() throws Exception {
        disk.computeIfAbsent(StorageLayout.MAIN_PREFS, k -> new HashMap<>()).put("fights", "01.12 10:00:00  old fight");
        main().failCommit = true;
        Store.addFight(app, "new fight");
        assertTrue(Store.flush(app) >= 1);
        // the next process: the old key is still on disk
        Store.forgetForTests();
        app = new App();
        assertEquals("01.12 10:00:00  old fight", main().getString("fights", null));
        String fights = Store.fightsText(app);
        assertTrue(fights, fights.contains("  new fight\n01.12 10:00:00  old fight"));
        assertFalse(main().contains("fights"));
        assertEquals(fights, new String(Files.readAllBytes(textFile("fights").toPath()), StandardCharsets.UTF_8));
    }

    /**
     * The opponent profiles were written to their own preferences but removing them from the main ones failed: the
     * next result goes to the full set in the new file, and no later try moves a smaller set over it.
     */
    /** Issue #48: the report says which screen last changed a slot's stored item, and what a refused reading lacked. */
    @Test
    public void theScreenThatChangedAnItemIsKept() throws Exception {
        Item ring = Item.of("[EXP] Undying Ring", 153600, 0).rarity("Immortal").add(Item.LIFESTEAL, 13.67).add(Item.CRIT_DAMAGE, 73.77);
        ring.level = 104;
        com.factsofplay.dungeonrush.engine.Build b = Store.load(app);
        b.items.put(Slot.RING, ring);
        Store.saveItem(app, b, Slot.RING, null, "Pick One, Equipped card");
        assertEquals(73.77, Store.load(app).items.get(Slot.RING).get(Item.CRIT_DAMAGE), 1e-9);
        Item less = ring.copy();
        less.pct.remove(Item.CRIT_DAMAGE);
        Store.refusedItem(app, Slot.RING, "item popup over my profile", less, "+73.77% Crit Damage");
        // the same item stored again: the trail keeps the time and the screen of the change
        Store.saveItem(app, Store.load(app), Slot.RING, Store.load(app).items.get(Slot.RING), "another screen");
        org.json.JSONObject t = com.factsofplay.dungeonrush.engine.GearTrail.parse(Store.gearTrail(app)).getJSONObject("RING");
        assertEquals("Pick One, Equipped card", t.getJSONObject("changed").getString("screen"));
        assertEquals("-", t.getJSONObject("changed").getString("before"));
        assertEquals("+73.77% Crit Damage", t.getJSONObject("refused").getString("lack"));
    }

    @Test
    public void aFailedOpponentRemovalKeepsTheFullSet() throws Exception {
        disk.computeIfAbsent(StorageLayout.MAIN_PREFS, k -> new HashMap<>()).put("oppResults",
                "{\"player one\":{\"power\":1500000,\"w\":2,\"l\":1},\"player two\":{\"power\":2500000,\"w\":0,\"l\":3}}");
        main().failCommit = true;
        Store.addOppResult(app, "player three", 3_500_000, true);
        main().failCommit = false;
        Store.addOppResult(app, "player three", 3_500_000, true);
        assertResults();
        Store.forgetForTests();
        app = new App();
        assertResults();
        assertFalse(main().contains("oppResults"));
    }

    private Prefs opponentPrefs() {
        return (Prefs) app.getSharedPreferences(StorageLayout.OPPONENT_PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Writing the opponent preferences failed on first use (commit() false): their memory holds the profiles, their
     * disk does not. A later try must not remove the old keys from the main preferences until the opponent disk holds
     * them; before 1.1.16's fix the second use removed them and a new process had no profiles at all.
     */
    @Test
    public void aFailedOpponentWriteKeepsTheOldKeysUntilTheNewFileHasThem() throws Exception {
        Map<String, Object> mainDisk = disk.computeIfAbsent(StorageLayout.MAIN_PREFS, k -> new HashMap<>());
        mainDisk.put("oppResults", "{\"player one\":{\"power\":1500000,\"w\":2,\"l\":1},\"player two\":{\"power\":2500000,\"w\":0,\"l\":3}}");
        opponentPrefs().failCommit = true;
        Map<String, Object> oppDisk = disk.get(StorageLayout.OPPONENT_PREFS);
        assertTwoResults();
        assertTrue(mainDisk.containsKey("oppResults"));
        assertFalse(oppDisk.containsKey("oppResults"));
        Store.flush(app);   // tried again while the opponent preferences still cannot be written
        assertTrue(mainDisk.containsKey("oppResults"));
        opponentPrefs().failCommit = false;
        assertTwoResults();
        assertTrue("the main disk keeps the profiles until the opponent disk has them",
                mainDisk.containsKey("oppResults") || oppDisk.containsKey("oppResults"));
        Store.flush(app);
        assertTrue(oppDisk.containsKey("oppResults"));
        assertFalse(mainDisk.containsKey("oppResults"));
        String log = Store.logText(app);
        assertEquals(log, 1, log.split("Opponent profiles not moved yet: ", -1).length - 1);
        Store.forgetForTests();
        app = new App();
        assertTwoResults();
    }

    private void assertTwoResults() {
        assertEquals("[2, 1]", java.util.Arrays.toString(Store.oppResults(app, "player one", 1_500_000)));
        assertEquals("[0, 3]", java.util.Arrays.toString(Store.oppResults(app, "player two", 2_500_000)));
    }

    /**
     * An old log with an unpaired surrogate (UTF-8 writes it as "?") does not read back the same from its file. The
     * old key stays the only copy until the log is written again; then the text in memory, with "?", becomes the file
     * and the old key goes. Before 1.1.16's fix the file was left at once, the next use took it for the newer value
     * and removed the old key.
     */
    @Test
    public void aTextThatDoesNotReadBackKeepsTheOldKey() throws Exception {
        String old = "10:00:00  a\uD83Db";
        Map<String, Object> mainDisk = disk.computeIfAbsent(StorageLayout.MAIN_PREFS, k -> new HashMap<>());
        mainDisk.put("log", old);
        assertEquals(old, Store.logText(app));
        assertEquals(old, Store.logText(app));
        assertTrue(mainDisk.containsKey("log"));
        assertFalse(textFile("log").exists());
        Store.flush(app);
        assertTrue(mainDisk.containsKey("log"));
        assertTrue(Store.logText(app), Store.logText(app).contains("Large texts not moved yet: java.io.IOException: log reads back different"));
        Store.forgetForTests();
        app = new App();
        assertEquals(old, Store.logText(app));
        assertTrue(mainDisk.containsKey("log"));
    }

    /** The service's and the screen's flushes run on Store's own thread, one after the other. */
    @Test(timeout = 30_000)
    public void aLaterFlushRunsOnTheFlushThread() throws Exception {
        String[] name = new String[1];
        Store.onFlushThread(app, () -> name[0] = Thread.currentThread().getName()).get();
        assertEquals("store-flush", name[0]);
        assertEquals(Store.FLUSH_THREAD, name[0]);
        assertTrue(java.util.Arrays.asList(com.factsofplay.dungeonrush.engine.ThreadCpu.ALWAYS).contains(Store.FLUSH_THREAD));
        Store.log(app, "later");
        Store.flushLater(app).get();
        assertTrue(new String(Files.readAllBytes(textFile("log").toPath()), StandardCharsets.UTF_8).endsWith("  later"));
    }

    private void assertResults() {
        assertEquals("[2, 1]", java.util.Arrays.toString(Store.oppResults(app, "player one", 1_500_000)));
        assertEquals("[0, 3]", java.util.Arrays.toString(Store.oppResults(app, "player two", 2_500_000)));
        assertEquals("[2, 0]", java.util.Arrays.toString(Store.oppResults(app, "player three", 3_500_000)));
    }

    /**
     * history.txt is there but cannot be read: the history is not taken for empty, a Pick One meanwhile does not write
     * a one-entry history over its 250 entries, and the log says why.
     */
    @Test
    public void aHistoryThatCannotBeReadKeepsItsEntries() throws Exception {
        File f = textFile("history");
        f.getParentFile().mkdirs();
        StringBuilder sb = new StringBuilder("[");
        for (int i = 250; i >= 1; i--) sb.append(i < 250 ? "," : "").append("{\"t\":").append(i).append("}");
        String stored = sb.append("]").toString();
        Files.write(f.toPath(), stored.getBytes(StandardCharsets.UTF_8));
        Assume.assumeTrue("a file mode can keep this user out", f.setReadable(false, false) && !f.canRead());
        try {
            assertTrue(Store.found(app).isEmpty());
            Item left = new Item(), right = new Item();
            Store.addHistory(app, Slot.WEAPON, left, right, "SUSPECT", null, null, null);
            Store.flush(app);
        } finally {
            f.setReadable(true, false);
        }
        assertEquals(stored, new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        assertEquals(250, Store.history(app).length());
        assertTrue(Store.logText(app), Store.logText(app).contains("history.txt not read, kept as it is: "));
    }

    /** A write that fails goes to the log once, not every 45 s. */
    @Test
    public void theFirstFailedWriteIsLoggedOnce() throws Exception {
        assertTrue(new File(app.getFilesDir(), StorageLayout.TEXT_DIR).getParentFile().mkdirs());
        assertTrue(new File(app.getFilesDir(), StorageLayout.TEXT_DIR).createNewFile());   // a file where the folder goes
        Store.log(app, "a");
        assertEquals(0, Store.flush(app));
        Store.log(app, "b");
        assertEquals(0, Store.flush(app));
        String log = Store.logText(app);
        assertEquals(log, 1, log.split("Large texts not written: ", -1).length - 1);
    }

    /** The one-time move leaves a line in the log, so a bug report shows that it ran and what it took. */
    @Test
    public void theMovesLeaveALineInTheLog() throws Exception {
        disk.computeIfAbsent(StorageLayout.MAIN_PREFS, k -> new HashMap<>()).put("fights", "an old fight");
        disk.get(StorageLayout.MAIN_PREFS).put("oppResults", "{\"player one\":{\"power\":1500000,\"w\":2,\"l\":1}}");
        assertEquals("[2, 1]", java.util.Arrays.toString(Store.oppResults(app, "player one", 1_500_000)));
        Store.flush(app);
        String log = Store.logText(app);
        assertTrue(log, log.contains("Large texts moved to their files: fights"));
        assertTrue(log, log.contains("Opponent profiles moved to their own preferences: oppResults"));
    }

    /** A task on the flush thread that fails does not vanish in its Future: the log says so. */
    @Test
    public void aFailedFlushTaskIsLogged() throws Exception {
        Store.onFlushThread(app, () -> { throw new IllegalStateException("broken"); }).get();
        String log = Store.logText(app);
        assertTrue(log, log.contains("Flush task failed: java.lang.IllegalStateException: broken"));
    }

    /** #53: a reading keeps its value and time over a restart; one that was never made is null. */
    @Test
    public void readingKeepsItsTime() {
        long before = System.currentTimeMillis();
        Store.noteReading(app, "runes", "+5 +4");
        newProcess();
        Store.Reading r = Store.reading(app, "runes");
        assertEquals("+5 +4", r.value);
        assertTrue(r.at >= before && r.at <= System.currentTimeMillis());
        assertEquals(null, Store.reading(app, "loot"));
    }
}
