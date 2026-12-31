package com.factsofplay.dungeonrush;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.Evaluator;
import com.factsofplay.dungeonrush.engine.GearTrail;
import com.factsofplay.dungeonrush.engine.GearWait;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.LargeTexts;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.StorageLayout;
import com.factsofplay.dungeonrush.engine.StorageMove;
import com.factsofplay.dungeonrush.engine.TextFiles;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/**
 * Persists the build, the last Pick One and the settings (main preferences, written at once), the large texts that
 * grow with every Pick One (their own files, written every PendingWrites.FLUSH_MS) and the opponent profiles (their
 * own preferences). The layout: engine/StorageLayout.
 */
public final class Store {
    private static final String PREFS = StorageLayout.MAIN_PREFS;
    private static final String KEY = "build_v1";

    private Store() {}

    /**
     * The large texts (the Pick One history, the log, the OCR behind it, the PvP results), in memory from their first
     * use and written together (engine/LargeTexts). They are written only through here: a value written to their files
     * any other way is overwritten by the next flush. LargeTexts takes no lock of Store's: a Store method may call it
     * holding the Store lock or not.
     */
    private static volatile LargeTexts large;
    private static final Object LARGE_MADE = new Object();

    private static LargeTexts large(Context c) {
        LargeTexts l = large;
        if (l != null) return l;
        synchronized (LARGE_MADE) {
            if (large == null)
                large = new LargeTexts(new TextFiles(new File(c.getApplicationContext().getFilesDir(), StorageLayout.TEXT_DIR)),
                        source(prefs(c)), HISTORY_MAX);
            return large;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static volatile boolean opponentsMoved;
    /** The opponent move was tried on a first use; after a failure only a flush tries again (retryOpponentMove). */
    private static boolean opponentsTried, opponentMoveFailureLogged;

    private static SharedPreferences oppPrefs(Context c) {
        return c.getSharedPreferences(StorageLayout.OPPONENT_PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The opponent profiles' preferences, moved out of the main preferences on first use. They are used from the
     * first try of the move on, even when it failed: Android's commit() changes the preferences in memory before it
     * writes them, so after a failed commit the opponent preferences already read the moved values and the main ones
     * no longer do. A failed move is tried again by each flush (every PendingWrites.FLUSH_MS) until the old keys are
     * gone (StorageMove keeps what the new file holds).
     */
    private static synchronized SharedPreferences opp(Context c) {
        SharedPreferences o = oppPrefs(c);
        if (!opponentsMoved && !opponentsTried) moveOpponents(c, o);
        return o;
    }

    /** A failed opponent move tried again (Store.flush). */
    private static synchronized void retryOpponentMove(Context c) {
        if (!opponentsMoved && opponentsTried) moveOpponents(c, oppPrefs(c));
    }

    /**
     * Moves the opponent profiles (StorageMove). Before the old keys go, an empty commit() writes the opponent
     * preferences to disk if a failed commit left the disk behind their memory (Android's SharedPreferencesImpl
     * writes on a commit() while its disk state is older than its memory state), and fails while they still cannot
     * be written: a value found in their memory is not yet on disk. Holds the Store lock.
     */
    private static void moveOpponents(Context c, SharedPreferences o) {
        opponentsTried = true;
        StorageMove.Source main = source(prefs(c));
        try {
            java.util.List<String> movedKeys = StorageMove.move(new StorageMove.Source() {
                @Override
                public String get(String key) {
                    return main.get(key);
                }

                @Override
                public void remove(java.util.Collection<String> keys) throws java.io.IOException {
                    if (!o.edit().commit()) throw new java.io.IOException("opponent preferences not on disk");
                    main.remove(keys);
                }
            }, new StorageMove.Target() {
                @Override
                public String get(String key) {
                    return o.getString(key, null);
                }

                @Override
                public void writeAll(Map<String, String> values) throws java.io.IOException {
                    SharedPreferences.Editor e = o.edit();
                    for (Map.Entry<String, String> x : values.entrySet()) e.putString(x.getKey(), x.getValue());
                    if (!e.commit()) throw new java.io.IOException("opponent preferences not written");
                }

                @Override
                public void delete(java.util.Collection<String> keys) throws java.io.IOException {
                    SharedPreferences.Editor e = o.edit();
                    for (String k : keys) e.remove(k);
                    if (!e.commit()) throw new java.io.IOException("opponent preferences not written");
                }
            }, StorageLayout.OPPONENT_KEYS);
            opponentsMoved = true;
            if (!movedKeys.isEmpty()) log(c, "Opponent profiles moved to their own preferences: " + String.join(", ", movedKeys));
        } catch (Exception e) {
            // the old keys stay until the opponent preferences hold them on disk; the next flush tries again
            if (!opponentMoveFailureLogged) {
                opponentMoveFailureLogged = true;
                log(c, "Opponent profiles not moved yet: " + e);
            }
        }
    }

    /** Preferences as a place values move out of (StorageMove): only text values count. */
    private static StorageMove.Source source(SharedPreferences p) {
        return new StorageMove.Source() {
            @Override
            public String get(String key) {
                try {
                    return p.getString(key, null);
                } catch (ClassCastException e) {
                    return null;
                }
            }

            @Override
            public void remove(java.util.Collection<String> keys) throws java.io.IOException {
                SharedPreferences.Editor e = p.edit();
                for (String k : keys) e.remove(k);
                if (!e.commit()) throw new java.io.IOException("preferences not written");
            }
        };
    }

    /** The first failed write was put in the log (once a process: the same failure every 45 s says nothing new). */
    private static volatile boolean writeFailureLogged;

    /**
     * Writes the large texts that wait to their files: every PendingWrites.FLUSH_MS from the service, when the game
     * leaves the front, when the service stops, before a bug report is built and when the app's screen is left.
     * Returns how many texts were written. Holds no Store lock while it writes the texts: a log line or a Pick One
     * does not wait for the disk (only a failed opponent move, tried again here, holds it). The first failed write and
     * the first file that could not be read go to the log. The service and the app's screen call it through
     * flushLater; the service's last writes on its own threads and the bug report call it directly.
     */
    public static int flush(Context c) {
        LargeTexts l = large(c);
        int n = 0;
        String failed = null;
        try {
            n = l.flush();
        } catch (Exception e) {
            // they keep waiting for the next flush
            if (!writeFailureLogged) {
                writeFailureLogged = true;
                failed = "Large texts not written: " + e;
            }
        }
        retryOpponentMove(c);
        String problem = l.takeProblem();
        if (failed != null) log(c, failed);
        if (problem != null) log(c, problem);
        return n;
    }

    /** The flush thread's name (ThreadCpu.ALWAYS lists it). */
    public static final String FLUSH_THREAD = "store-flush";
    /**
     * The thread the flushes run on, one at a time (1.1.15 wrote with apply(), on Android's own thread): the files are
     * synced to disk there, not on the looking thread or the main thread.
     */
    private static final java.util.concurrent.ExecutorService FLUSHER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, FLUSH_THREAD);
        t.setDaemon(true);
        return t;
    });

    /** A failure inside a flush task was put in the log (once a process). */
    private static volatile boolean flushTaskFailureLogged;

    /**
     * Runs a task on the flush thread, after the flushes queued before it. Nothing waits for its Future, so a failure
     * would vanish there: a RuntimeException goes to the log once, an Error goes to the thread's uncaught-exception
     * handler as it would on the thread that called before (a crash with its trace).
     */
    public static java.util.concurrent.Future<?> onFlushThread(Context c, Runnable task) {
        Context app = c.getApplicationContext();
        return FLUSHER.submit(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                if (!flushTaskFailureLogged) {
                    flushTaskFailureLogged = true;
                    try {
                        log(app, "Flush task failed: " + e);
                    } catch (RuntimeException ignored) {
                    }
                }
            } catch (Error e) {
                Thread t = Thread.currentThread();
                Thread.UncaughtExceptionHandler h = t.getUncaughtExceptionHandler();
                if (h != null) h.uncaughtException(t, e);
                throw e;
            }
        });
    }

    /** Store.flush on the flush thread. */
    public static java.util.concurrent.Future<?> flushLater(Context c) {
        Context app = c.getApplicationContext();
        return onFlushThread(app, () -> flush(app));
    }

    /** Forgets what is held in memory, like a new process (tests: StoreTest). */
    static void forgetForTests() {
        synchronized (LARGE_MADE) {
            large = null;
        }
        synchronized (Store.class) {
            journal = null;
            opponentsMoved = false;
            opponentsTried = false;
            opponentMoveFailureLogged = false;
            writeFailureLogged = false;
            opponentsRaw = opponentsText = null;
            fightersRaw = null;
            fightersCache = null;
            lastSnapshot.clear();
            dropCache = null;
            dropCacheBucket = -1;
            historyAdds = 0;
            readings = null;
        }
    }

    public static synchronized Build load(Context c) {
        String s = prefs(c).getString(KEY, null);
        if (s == null) { Build d = Build.defaults(); d.moveMastery = moveMastery(c); return d; }
        try {
            JSONObject o = new JSONObject(s);
            Build b = new Build();
            b.baseDamage = o.optDouble("baseDamage", Build.DEFAULT_BASE_DAMAGE);
            int ver = o.optInt("formulaVersion", 1);
            b.focus = o.optString("focus", "auto");
            b.moveMastery = moveMastery(c);
            JSONObject items = o.getJSONObject("items");
            JSONObject runes = o.getJSONObject("runes");
            for (Slot slot : Slot.values()) {
                if (items.has(slot.name())) {
                    Item it = itemFrom(items.getJSONObject(slot.name()));
                    // saved before the closed vocabulary (v157) as OCR read it ("lce Javelin [(Range]"): the game's name
                    it.name = com.factsofplay.dungeonrush.engine.Vocab.itemName(it.name);
                    com.factsofplay.dungeonrush.engine.ItemMath.refine(slot, it);   // exact value instead of the rounded screen value
                    b.items.put(slot, it);
                }
                b.runes.put(slot, runes.optInt(slot.name(), 0));
            }
            JSONObject pets = o.optJSONObject("pets");
            if (pets != null) {
                java.util.Iterator<String> it = pets.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    org.json.JSONArray v = pets.getJSONArray(k);
                    double[] a = new double[v.length()];
                    for (int i = 0; i < a.length; i++) a[i] = v.getDouble(i);
                    // a value read wrong before the check in CompanionParser existed (Storm Eye "600 / 2")
                    double[] fx = com.factsofplay.dungeonrush.engine.CompanionParser.repair(k, a[0], a.length > 1 ? a[1] : 0);
                    a[0] = fx[0];
                    if (a.length > 1) a[1] = fx[1];
                    b.pets.put(k, a);
                }
            }
            if (ver < 3 && b.pets.isEmpty()) {
                Build.seedPets(b);
                save(c, b);
            }
            if (ver < 2) {
                // v38: wing values are displayed WITHOUT the rune; older versions divided
                // them by it. Undo that, and replace the old fitted base (2.89K) with the pets' damage.
                Item w = b.items.get(Slot.WINGS);
                if (w != null) {
                    double m = Build.runeMult(b.rune(Slot.WINGS));
                    w.flatDamage = Math.round(w.flatDamage * m);
                    w.flatHealth = Math.round(w.flatHealth * m);
                }
                b.baseDamage = Build.DEFAULT_BASE_DAMAGE;
                save(c, b);
            }
            return b;
        } catch (Exception e) {
            return Build.defaults();
        }
    }

    public static synchronized void save(Context c, Build b) {
        try {
            JSONObject o = new JSONObject();
            o.put("baseDamage", b.baseDamage);
            o.put("formulaVersion", 3);
            JSONObject pets = new JSONObject();
            for (java.util.Map.Entry<String, double[]> e : b.pets.entrySet()) {
                org.json.JSONArray v = new org.json.JSONArray();
                for (double x : e.getValue()) v.put(x);
                pets.put(e.getKey(), v);
            }
            o.put("pets", pets);
            o.put("focus", b.focus);
            JSONObject items = new JSONObject();
            JSONObject runes = new JSONObject();
            for (Slot slot : Slot.values()) {
                Item it = b.items.get(slot);
                if (it != null) items.put(slot.name(), itemTo(it));
                runes.put(slot.name(), b.rune(slot));
            }
            o.put("items", items);
            o.put("runes", runes);
            prefs(c).edit().putString(KEY, o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /**
     * Saves the build after a screen put an item into a slot, and keeps which screen that was (GearTrail).
     * @param before the slot's item in the loaded build
     * @return the wait of auto-pick that this item ended (GearWait), or null
     */
    public static synchronized GearWait saveItem(Context c, Build b, Slot slot, Item before, String screen) {
        if (!buildStored(c)) before = null;   // the example gear
        String trail = gearTrail(c), next = GearTrail.changed(trail, slot, screen, before, b.items.get(slot), System.currentTimeMillis());
        save(c, b);
        if (!next.equals(trail)) prefs(c).edit().putString(GEAR_TRAIL, next).apply();
        GearWait wait = gearWait(c), left = wait == null ? null : wait.afterItem(before, b.items.get(slot), b, prefs(c).getString(GEAR_ACCEPTED, ""));
        if (left == wait) return null;
        setGearWait(c, left);
        log(c, "Auto-pick's wait: " + Labels.slotName(slot) + " read again by \"" + screen + "\", "
                + (left == null ? "nothing is missing: it ends" : "still missing: " + left.describe()));
        return left == null ? wait : null;
    }

    /** gearAccepted: stored items short of a line that a complete profile reading confirmed as they are (GearWait.accepted). */
    private static final String GEAR_WAIT = "gearWait", GEAR_ACCEPTED = "gearAccepted";

    /** At the service's start: a stored item short of a line makes auto-pick wait. Returns the wait when it starts now, else null. */
    public static synchronized GearWait waitAtStart(Context c) {
        if (!buildStored(c)) return null;   // nothing was read yet: load() gives the example gear
        GearWait cur = gearWait(c), w = GearWait.atStart(cur, load(c), prefs(c).getString(GEAR_ACCEPTED, ""), System.currentTimeMillis());
        setGearWait(c, w);
        if (w != null) log(c, "Auto-pick's wait " + (cur == null ? "starts" : "goes on") + ": " + w.describe());
        return cur == null ? w : null;
    }

    /** The wait after a reading of my profile, null for none; kept. A complete reading without a wait accepts the items as they are. */
    public static synchronized GearWait waitAfterProfile(Context c, Build b, com.factsofplay.dungeonrush.engine.ProfileParser.Profile p) {
        GearWait next = GearWait.afterProfile(gearWait(c), b, p, prefs(c).getString(GEAR_ACCEPTED, ""), System.currentTimeMillis());
        if (!p.statsComplete()) return next;
        setGearWait(c, next);
        if (next == null) prefs(c).edit().putString(GEAR_ACCEPTED, GearWait.accepted(b)).apply();
        return next;
    }

    /** What auto-pick waits for; null: it does not wait. */
    public static GearWait gearWait(Context c) {
        return GearWait.parse(prefs(c).getString(GEAR_WAIT, null));
    }

    private static synchronized void setGearWait(Context c, GearWait w) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (w == null) e.remove(GEAR_WAIT); else e.putString(GEAR_WAIT, w.json().toString());
        e.apply();
    }

    /** Auto-pick is on and does not wait: it taps. */
    public static boolean autoPickTaps(Context c) {
        return autoPick(c) && !prefs(c).contains(GEAR_WAIT);
    }

    /** A reading of a slot's equipped item that was not stored, and what it lacked. */
    public static synchronized void refusedItem(Context c, Slot slot, String screen, Item read, String lack) {
        prefs(c).edit().putString(GEAR_TRAIL, GearTrail.refused(gearTrail(c), slot, screen, read, lack, System.currentTimeMillis())).apply();
    }

    private static final String GEAR_TRAIL = "gearTrail";

    static String gearTrail(Context c) {
        return prefs(c).getString(GEAR_TRAIL, "{}");
    }

    /**
     * Remember the last stable Pick One screen (items, verdict, read status) for the app screen,
     * so the user can see it and confirm what they actually picked.
     * status: OK, SUSPECT (a row was unreadable), INSANE (result too extreme to trust).
     */
    public static void saveLastPick(Context c, Slot slot, Item left, Item right, String status, Evaluator.Result r) {
        try {
            JSONObject o = new JSONObject();
            o.put("slot", slot.name());
            o.put("status", status);
            o.put("pending", true);
            o.put("left", itemTo(left));
            o.put("right", itemTo(right));
            if (r != null) {
                o.put("verdict", r.pick.name());
                if (r.note != null) o.put("note", r.note);
                if (r.plan != null) o.put("note", r.plan);
                o.put("score", r.score);
                o.put("dps", r.dps);
                o.put("hp", r.hp);
                o.put("heal", r.heal);
            }
            prefs(c).edit().putString("lastPick", o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static JSONObject lastPick(Context c) {
        try {
            String s = prefs(c).getString("lastPick", null);
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    public static Item item(JSONObject o) {
        try {
            return itemFrom(o);
        } catch (Exception e) {
            return null;
        }
    }

    /** Auto-pick tapped a Choose button on the last Pick One: no manual confirmation needed for it. */
    public static void markAutoChosen(Context c, boolean rightSide) {
        try {
            JSONObject o = lastPick(c);
            if (o == null) return;
            o.put("pending", false);
            o.put("chosen", rightSide ? "R" : "L");
            o.put("auto", true);
            prefs(c).edit().putString("lastPick", o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Writes the chosen side into the build. Refuses misread screens. */
    public static String applyLastPick(Context c, boolean rightSide) {
        try {
            JSONObject o = lastPick(c);
            if (o == null) return com.factsofplay.dungeonrush.engine.T.t("save.none");
            if (!"OK".equals(o.optString("status", "OK"))) return com.factsofplay.dungeonrush.engine.T.t("save.partial");
            Slot slot = Slot.valueOf(o.getString("slot"));
            Item it = itemFrom(o.getJSONObject(rightSide ? "right" : "left"));
            Build b = load(c);
            Item before = b.items.put(slot, it);
            GearWait ended = saveItem(c, b, slot, before, "Pick One, side confirmed in the app");
            o.put("pending", false);
            o.put("chosen", rightSide ? "R" : "L");
            prefs(c).edit().putString("lastPick", o.toString()).apply();
            String saved = com.factsofplay.dungeonrush.engine.T.t("save.ok", it.name);
            return ended == null || !autoPick(c) ? saved : saved + " · " + com.factsofplay.dungeonrush.engine.T.t("own.wait.read", ended.stats());
        } catch (Exception e) {
            return com.factsofplay.dungeonrush.engine.T.t("save.fail");
        }
    }

    private static final int LOG_LINES = 250;

    private static volatile com.factsofplay.dungeonrush.engine.Journal journal;

    /**
     * The bug report's journal (files/journal): the same lines, OCR, evidence, screenshots and fights as the rolling
     * logs below, kept for 7 days. The caps below stay for the app's own panels.
     */
    public static com.factsofplay.dungeonrush.engine.Journal journal(Context c) {
        com.factsofplay.dungeonrush.engine.Journal j = journal;
        if (j != null) return j;
        synchronized (Store.class) {
            if (journal == null)
                journal = new com.factsofplay.dungeonrush.engine.Journal(new File(c.getApplicationContext().getFilesDir(), "journal"),
                        java.time.ZoneId.systemDefault(), System::currentTimeMillis);
            return journal;
        }
    }

    /** Small rolling diagnostics log shown in the app (newest first). */
    public static synchronized void log(Context c, String msg) {
        journal(c).log(msg);
        String time = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        large(c).addLine("log", LOG_LINES, time + "  " + msg);
    }

    /**
     * Every PvP result, newest first, kept apart from the log (2026-11-26: the log's 100 lines held two minutes of
     * profile reading, and of "two fights, two losses" only one was left to check).
     */
    private static final int FIGHTS_MAX = 80;

    public static synchronized void addFight(Context c, String msg) {
        journal(c).line("fight", "\"m\":" + com.factsofplay.dungeonrush.engine.Journal.quote(msg));
        String time = new java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        large(c).addLine("fights", FIGHTS_MAX, time + "  " + msg);
    }

    // ---------- Raw OCR behind every log line (for the shared report / a bug report) ----------
    private static final int OCR_FRAMES_MAX = 120, OCR_MSGS_MAX = 6;
    private static final long FRAME_FRESH_MS = 5000;
    private static volatile java.util.List<com.factsofplay.dungeonrush.engine.PickParser.Box> frame;
    private static volatile long frameAt;

    private static volatile com.factsofplay.dungeonrush.engine.Evidence.Frame frameEvidence;
    /** The ocrFrames entry this frame's log lines went to (its t), 0: none yet; and whether one of them was a failure. */
    private static volatile long frameEntryT;
    private static volatile boolean frameFailed;
    private static final java.util.regex.Pattern FAILURE = java.util.regex.Pattern.compile(
            "(?i).*(not read|unreadable|not recognized|unknown color|did not match|no match|not found|could not|suspicious|error).*");
    private static final int EVIDENCE_KEEP = 40, FAIL_SHOTS_KEEP = 5;
    private static final long FAIL_SHOT_GAP_MS = 15000;
    private static long lastFailShotAt;
    /** The OCR last written to the journal and its frame: a frame read the same is not written again. */
    private static String journalOcr;
    private static long journalOcrFrame;

    /** The frame being handled (CaptureService.handle): the log lines it leads to carry its raw OCR. */
    public static void setFrame(java.util.List<com.factsofplay.dungeonrush.engine.PickParser.Box> boxes) {
        setFrame(boxes, null);
    }

    /** ... and what the pixel readers looked at on it (Evidence), kept with them when the frame is done (endFrame). */
    public static void setFrame(java.util.List<com.factsofplay.dungeonrush.engine.PickParser.Box> boxes, com.factsofplay.dungeonrush.engine.Evidence.Frame ev) {
        frame = boxes;
        frameEvidence = ev;
        frameAt = System.currentTimeMillis();
        frameEntryT = 0;
        frameFailed = false;
    }

    static File evidenceDir(Context c) {
        File d = new File(c.getCacheDir(), "evidence");
        d.mkdirs();
        return d;
    }

    /** The frame gate's recording, one xz chunk a minute (engine/GateFiles). */
    static File gateDir(Context c) {
        return new File(c.getFilesDir(), "gate");
    }

    static File failShotDir(Context c) {
        File d = new File(c.getCacheDir(), "failshots");
        d.mkdirs();
        return d;
    }

    /**
     * The frame is done: when it led to a log line, its pixel evidence is kept next to that line's OCR (newest 40).
     * @return the entry's t when one of its lines was a failure and no failure screenshot was taken in the last 15 s
     *         (the caller saves one, saveFailShot), else 0
     */
    public static synchronized long endFrame(Context c) {
        long t = frameEntryT;
        com.factsofplay.dungeonrush.engine.Evidence.Frame ev = frameEvidence;
        if (t <= 0) return 0;
        if (ev != null && !ev.isEmpty()) {
            File f = new File(evidenceDir(c), t + ".json");
            if (!f.exists()) {
                String json = ev.json();
                try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8")) {
                    w.write(json);
                } catch (Exception ignored) {
                }
                keepNewest(evidenceDir(c), EVIDENCE_KEEP);
                journal(c).line("evidence", "\"frame\":" + frameAt + ",\"entry\":" + t + ",\"pixels\":" + json);
            }
        }
        long now = System.currentTimeMillis();
        if (!frameFailed || now - lastFailShotAt < FAIL_SHOT_GAP_MS || new File(failShotDir(c), t + ".jpg").exists()) return 0;
        lastFailShotAt = now;
        return t;
    }

    /** The screenshot of a frame whose reading failed (half size JPEG), newest 5 kept. */
    public static void saveFailShot(Context c, long t, android.graphics.Bitmap shot) {
        if (shot == null || t <= 0) return;
        java.io.ByteArrayOutputStream jpg = new java.io.ByteArrayOutputStream();
        shot.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, jpg);
        byte[] bytes = jpg.toByteArray();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(failShotDir(c), t + ".jpg"))) {
            out.write(bytes);
        } catch (Exception ignored) {
        }
        keepNewest(failShotDir(c), FAIL_SHOTS_KEEP);
        long frame = frameAt;
        journal(c).file("failshot", "shot-" + frame + ".jpg", bytes, "\"frame\":" + frame + ",\"entry\":" + t);
    }

    /**
     * A screenshot a screen handler asked for (issue #20: the opponent list's tags taken off while the list may still
     * be on screen), with why: the same half size JPEG, the same 15 s gap and the same newest-5 cache as the failure
     * screenshots, so the journal grows no faster than with them.
     */
    public static synchronized boolean saveKeptShot(Context c, android.graphics.Bitmap shot, String why) {
        long now = System.currentTimeMillis();
        if (shot == null || now - lastFailShotAt < FAIL_SHOT_GAP_MS) return false;
        lastFailShotAt = now;
        java.io.ByteArrayOutputStream jpg = new java.io.ByteArrayOutputStream();
        shot.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, jpg);
        byte[] bytes = jpg.toByteArray();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new File(failShotDir(c), now + ".jpg"))) {
            out.write(bytes);
        } catch (Exception ignored) {
        }
        keepNewest(failShotDir(c), FAIL_SHOTS_KEEP);
        journal(c).file("failshot", "shot-" + now + ".jpg", bytes,
                "\"frame\":" + now + ",\"why\":" + com.factsofplay.dungeonrush.engine.Journal.quote(why));
        return true;
    }

    /** The evidence (JSON array text) kept for an ocrFrames entry, or null. */
    public static String evidenceOf(Context c, long t) {
        File f = new File(evidenceDir(c), t + ".json");
        if (!f.exists()) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    static void keepNewest(File dir, int keep) {
        File[] all = dir.listFiles();
        if (all == null || all.length <= keep) return;
        java.util.Arrays.sort(all, (a, b) -> b.getName().compareTo(a.getName()));   // the names are the times: newest first
        for (int i = keep; i < all.length; i++) all[i].delete();
    }

    /**
     * Every log line written while a frame is fresh keeps what the OCR read on it, as one JSON line
     * {t, what: [log lines], ocr: ["text@l,t,r,b", ...]}: a frame read the same as the last one stored only adds its
     * line, and a line the newest entry already holds adds nothing. 2026-11-29: one frame of the maintainer's Orange Cloak advised
     * against it with a stat line missing, and the report could not say which one; the user wants it for every screen.
     */
    public static synchronized void ocrForLog(Context c, String msg) {
        java.util.List<com.factsofplay.dungeonrush.engine.PickParser.Box> f = frame;
        long now = System.currentTimeMillis();
        if (f == null || f.isEmpty() || now - frameAt > FRAME_FRESH_MS) return;
        try {
            org.json.JSONArray ocr = new org.json.JSONArray();
            for (com.factsofplay.dungeonrush.engine.PickParser.Box b : f) ocr.put(b.text + "@" + b.l + "," + b.t + "," + b.r + "," + b.b);
            // the journal keeps every line with its frame, the frame's OCR once while it reads the same
            String ocrText = ocr.toString();
            String jm = "\"m\":" + com.factsofplay.dungeonrush.engine.Journal.quote(msg);
            if (ocrText.equals(journalOcr)) journal(c).line("ocr", "\"frame\":" + journalOcrFrame + "," + jm);
            else {
                journalOcr = ocrText;
                journalOcrFrame = frameAt;
                journal(c).line("ocr", "\"frame\":" + frameAt + "," + jm + ",\"ocr\":" + ocrText);
            }
            com.factsofplay.dungeonrush.engine.NewestFirst frames = large(c).rolling("ocrFrames", OCR_FRAMES_MAX);
            if (frames == null) return;   // its file could not be read (LargeTexts)
            String first = frames.newest();
            if (first != null && !first.isEmpty()) {
                JSONObject top = new JSONObject(first);
                org.json.JSONArray what = top.optJSONArray("what");
                boolean same = top.optJSONArray("ocr") != null && top.optJSONArray("ocr").toString().equals(ocr.toString());
                boolean known = false;
                if (what != null) for (int i = 0; i < what.length(); i++) if (msg.equals(what.optString(i))) known = true;
                if (known) return;
                if (same && what != null) {
                    if (what.length() < OCR_MSGS_MAX) what.put(msg);
                    frames.replaceNewest(top.toString());
                    large(c).changed("ocrFrames");
                    frameEntryT = top.optLong("t");
                    if (FAILURE.matcher(msg).matches()) frameFailed = true;
                    return;
                }
            }
            JSONObject e = new JSONObject();
            e.put("t", now);
            e.put("what", new org.json.JSONArray().put(msg));
            e.put("ocr", ocr);
            large(c).addLine("ocrFrames", OCR_FRAMES_MAX, e.toString());
            frameEntryT = now;
            if (FAILURE.matcher(msg).matches()) frameFailed = true;
        } catch (Exception ignored) {
        }
    }

    public static String ocrFramesText(Context c) {
        return large(c).text("ocrFrames", OCR_FRAMES_MAX);
    }

    public static String fightsText(Context c) {
        return large(c).text("fights", FIGHTS_MAX);
    }

    public static String logText(Context c) {
        return large(c).text("log", LOG_LINES);
    }

    // ---------- Pick One history (for the shared report) ----------
    private static final int HISTORY_MAX = 250;

    /** One line per confirmed Pick One, newest first. */
    /** The saved build exactly as stored (for the report: a verdict can be replayed with the same build). */
    static String rawBuild(Context c) {
        return prefs(c).getString(KEY, "");
    }

    /** A build was stored; before that load() gives example gear. */
    static boolean buildStored(Context c) {
        return prefs(c).contains(KEY);
    }

    private static final int SNAP_BUILDS = 40, SNAP_OPPS = 12;

    static File snapDir(Context c) {
        File d = new File(c.getCacheDir(), "snap");
        d.mkdirs();
        return d;
    }

    /** The stored opponents as opponents(c) gives them, as text; made again only when they changed. */
    private static synchronized String opponentsText(Context c) {
        String raw = opp(c).getString("opponents", "{}");
        if (opponentsText == null || !raw.equals(opponentsRaw)) {
            opponentsText = opponents(c).toString();
            opponentsRaw = raw;
        }
        return opponentsText;
    }

    private static String opponentsRaw, opponentsText;
    /** The hash each kind of snapshot was last kept under: the same again needs no file work. */
    private static final Map<String, String> lastSnapshot = new java.util.HashMap<>();

    /** Keeps text once under its hash (kind_hash.txt, the newest few of a kind); returns the hash. */
    static synchronized String snapshot(Context c, String kind, String text, int keep) {
        String h = Integer.toHexString(text.hashCode());
        // the newest of its kind already: nothing to write, touch or drop
        if (h.equals(lastSnapshot.get(kind)) && new File(snapDir(c), kind + "_" + h + ".txt").exists()) return h;
        lastSnapshot.put(kind, h);
        try {
            File f = new File(snapDir(c), kind + "_" + h + ".txt");
            if (!f.exists()) {
                try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8")) {
                    w.write(text);
                }
            } else f.setLastModified(System.currentTimeMillis());
            File[] all = snapDir(c).listFiles((d, n) -> n.startsWith(kind + "_"));
            if (all != null && all.length > keep) {
                java.util.Arrays.sort(all, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
                for (int i = keep; i < all.length; i++) all[i].delete();
            }
        } catch (Exception ignored) {
        }
        return h;
    }

    /** The digit templates learned on this phone (GlyphBank): in the app's private files, never in a report. */
    static File glyphFile(Context c) {
        return new File(c.getFilesDir(), "glyphs.txt");
    }

    /** The saved digit templates as text, or null when none were saved yet. */
    public static String glyphBankText(Context c) {
        File f = glyphFile(c);
        if (!f.exists()) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** Saves the digit templates (written aside, then moved in place, so a kill mid-write keeps the old file). */
    public static void saveGlyphBank(Context c, String text) {
        File f = glyphFile(c), tmp = new File(c.getFilesDir(), "glyphs.txt.tmp");
        try {
            try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(tmp), "UTF-8")) {
                w.write(text);
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (Exception ignored) {
        }
    }

    /** The weapon and pet icons learned on this phone (IconBank): in the app's private files, never in a report. */
    static File iconFile(Context c) {
        return new File(c.getFilesDir(), "icons.txt");
    }

    /** The saved icons as text, or null when none were saved yet. */
    public static String iconBankText(Context c) {
        File f = iconFile(c);
        if (!f.exists()) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** Saves the icons (written aside, then moved in place, so a kill mid-write keeps the old file). */
    public static void saveIconBank(Context c, String text) {
        File f = iconFile(c), tmp = new File(c.getFilesDir(), "icons.txt.tmp");
        try {
            try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(tmp), "UTF-8")) {
                w.write(text);
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (Exception ignored) {
        }
    }

    /** A snapshot's text, or null when it is gone. */
    public static String snapshotText(Context c, String kind, String hash) {
        File f = new File(snapDir(c), kind + "_" + hash + ".txt");
        if (!f.exists()) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** @param read how the Pick One's frames were read (PickScreen.readHow), or null */
    public static synchronized void addHistory(Context c, Slot slot, Item left, Item right, String status, Evaluator.Result r, String shot, String read) {
        historyAdds++;
        try {
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("slot", slot.name());
            o.put("status", status);
            o.put("left", left.describe());
            o.put("right", right.describe());
            if ("OK".equals(status)) { o.put("rItem", itemTo(right)); o.put("lItem", itemTo(left)); }
            if (left.get(Item.RANGED) > 0 || right.get(Item.RANGED) > 0) o.put("ranged", true);
            if (r != null) {
                o.put("verdict", r.pick.name());
                o.put("score", r.score);
                // the simulated win chances the choice was made with (Evaluator.Result.winLeft): a verdict can be replayed
                // from the report. For a swap that was weighed on both sides, the mean of the two; the log line has each
                if (!Double.isNaN(r.winLeft)) { o.put("wl", r.winLeft); o.put("wr", r.winRight); }
                if (r.note != null) o.put("note", r.note);
                if (r.plan != null) o.put("note", r.plan);
            }
            if (!"OK".equals(status)) { o.put("rawL", left.raw); o.put("rawR", right.raw); }
            if (shot != null) o.put("shot", shot);
            if (read != null) o.put("read", read);
            // the share of the drops that reaches Pick One: the time between two of them tells a drop's by it (LootPace)
            double kept = com.factsofplay.dungeonrush.engine.LootPace.kept(dropCache);
            if (kept > 0) o.put("kept", kept);
            // what the decision was made with, to replay it exactly from the report (2026-11-29: the maintainer's Crimson Gloves
            // came out +2.3 instead of +9.2 from the build and profiles of a minute later). The Movement Speed
            // mastery is stored apart from the build and changes the walk: without it no replay matched (2026-11-30)
            o.put("b", snapshot(c, "b", rawBuild(c) + "|forge " + forgeLevel(c) + "|max " + maxItemLevel(c) + "|move " + moveMastery(c), SNAP_BUILDS));
            o.put("o", snapshot(c, "o", opponentsText(c), SNAP_OPPS));
            String entry = o.toString();
            journal(c).line("pick", "\"o\":" + entry);
            large(c).addHistory(entry);
        } catch (Exception ignored) {
        }
    }

    /** Recently found items (cleanly read Pick One right cards): what this account's forge actually produces. */
    public static synchronized java.util.List<com.factsofplay.dungeonrush.engine.Strategy.PoolItem> found(Context c) {
        return large(c).found();
    }

    /** The last reading of a value of the player's; its text is empty when the value has a key of its own. */
    static final class Reading {
        final String value;
        final long at;

        Reading(String value, long at) {
            this.value = value;
            this.at = at;
        }
    }

    private static final String READINGS = "readings";
    /** The same value again is written at most this often: the main screen shows the forge level on every frame. */
    private static final long READING_AGAIN_MS = 60_000;
    private static JSONObject readings;

    private static JSONObject readings(Context c) {
        if (readings == null) {
            try {
                readings = new JSONObject(prefs(c).getString(READINGS, "{}"));
            } catch (Exception e) {
                readings = new JSONObject();
            }
        }
        return readings;
    }

    /** A value kept under a key of its own was read now: only the time is noted. */
    static void noteReading(Context c, String what) {
        noteReading(c, what, "");
    }

    /** What was read now, for the ME tab (Facts), with the text of a value that nothing else keeps. */
    static synchronized void noteReading(Context c, String what, String value) {
        long now = System.currentTimeMillis();
        Reading had = reading(c, what);
        if (had != null && had.value.equals(value) && now - had.at < READING_AGAIN_MS) return;
        try {
            readings(c).put(what, new JSONObject().put("v", value).put("t", now));
            prefs(c).edit().putString(READINGS, readings.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** What was read last and when, for the bug report: name -> time. */
    static synchronized Map<String, Long> readingTimes(Context c) {
        Map<String, Long> out = new java.util.TreeMap<>();
        for (Iterator<String> it = readings(c).keys(); it.hasNext(); ) {
            String k = it.next();
            out.put(k, readings(c).optJSONObject(k) == null ? 0 : readings(c).optJSONObject(k).optLong("t"));
        }
        return out;
    }

    /** The last reading, null when there was none since the times are kept. */
    static synchronized Reading reading(Context c, String what) {
        JSONObject o = readings(c).optJSONObject(what);
        return o == null ? null : new Reading(o.optString("v"), o.optLong("t"));
    }

    /** The forge level read from the game's screen (main screen or the Drop Chances popup); 0 if never seen. */
    public static int forgeLevel(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("forgeLevel", 0);
    }

    public static synchronized void saveForgeLevel(Context c, int level) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("forgeLevel", level).apply();
        dropCache = null;   // the drop model's odds change with it
    }

    /** The forge level can rise unseen (the XP bar not read): older than this it no longer says which level's odds are shown. */
    private static final long FORGE_FRESH_MS = 60 * 60_000;

    /**
     * Keeps the odds the Auto Loot popup showed above the drop model's table (DropModel.learnRow), under the stored forge
     * level when that was read lately. Returns the line for the log, null when nothing was added.
     */
    public static synchronized String saveOdds(Context c, double[] shares) {
        Reading forge = reading(c, "forge");
        long age = forge == null ? -1 : System.currentTimeMillis() - forge.at;
        if (age < 0 || age > FORGE_FRESH_MS) return null;
        int level = forgeLevel(c);
        String rows = com.factsofplay.dungeonrush.engine.DropModel.learnRow(forgeOdds(c), level, shares);
        if (rows == null) return null;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("forgeOdds", rows).apply();
        dropCache = null;
        return "Drop odds of forge level " + level + " read from Auto Loot: "
                + java.util.Arrays.toString(com.factsofplay.dungeonrush.engine.DropModel.readRows(rows).get(level));
    }

    /** The odds read on this phone, as DropModel.learnRow wrote them; "" for none. */
    static String forgeOdds(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("forgeOdds", "");
    }

    /** The highest level items can drop at (100 + the Max Item Level mastery), read from its popup; 0 if never seen. */
    /** The Movement Speed mastery's multiplier (1.0 until its popup was read). */
    public static double moveMastery(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("moveMasteryPct", 100) / 100.0;
    }

    public static synchronized void saveMoveMastery(Context c, double mult) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("moveMasteryPct", (int) Math.round(mult * 100)).apply();
    }

    public static int maxItemLevel(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("maxItemLevel", 0);
    }

    public static synchronized void saveMaxItemLevel(Context c, int level) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("maxItemLevel", level).apply();
        dropCache = null;
    }

    /** Drop model settings read from the history (forge level, auto forge filter, max level). */
    public static synchronized com.factsofplay.dungeonrush.engine.DropModel.Settings dropSettings(Context c, Build build) {
        // the estimate looks at every possible filter (8192): redo it only every 25 new Pick Ones
        java.util.List<com.factsofplay.dungeonrush.engine.Strategy.PoolItem> f = found(c);
        int bucket = f.size() / 25;
        // the history stops growing at HISTORY_MAX: count the Pick Ones added since, not its size (once it was full
        // the model was never worked out again until a restart)
        if (dropCache == null || bucket != dropCacheBucket || historyAdds >= 15) {
            dropCache = com.factsofplay.dungeonrush.engine.DropModel.estimate(build, f, forgeLevel(c), maxItemLevel(c), autoLootKeep(c), autoLootFilter(c));
            double ex = autoLootExceptional(c);
            dropCache.exceptional = ex > 0 ? ex / 100 : 0;
            com.factsofplay.dungeonrush.engine.DropModel.useRead(dropCache, com.factsofplay.dungeonrush.engine.DropModel.readRows(forgeOdds(c)));
            dropCache.keptShare = com.factsofplay.dungeonrush.engine.DropModel.keptShare(build, dropCache);
            dropCacheBucket = bucket;
            historyAdds = 0;
        }
        return dropCache;
    }

    private static com.factsofplay.dungeonrush.engine.DropModel.Settings dropCache = null;
    private static int dropCacheBucket = -1;
    private static int historyAdds = 0;

    /** What the next Pick Ones may bring, from the game's drop model (see Strategy, DropModel). */
    public static java.util.List<com.factsofplay.dungeonrush.engine.Strategy.PoolItem> pool(Context c, Build build) {
        return com.factsofplay.dungeonrush.engine.DropModel.cachedPool(build, dropSettings(c, build), 1500);
    }

    /** Auto-pick tapped: note the side on the newest history entry. */
    public static synchronized void markHistoryChosen(Context c, boolean right) {
        try {
            large(c).markChosen(right);
        } catch (Exception ignored) {
        }
    }

    public static synchronized org.json.JSONArray history(Context c) {
        try {
            return new org.json.JSONArray(large(c).historyJson());
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    /** The history as stored, a JSON array, newest first. */
    static String historyText(Context c) {
        return large(c).historyJson();
    }

    /** What the last Auto Loot advice rests on (LootAdvice.Basis), "" when none was worked out. */
    static String lootBasis(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lootBasis", "");
    }

    static void saveLootBasis(Context c, String basis) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lootBasis", basis).apply();
    }

    /** How many Pick One screens offered a weapon of the focus type (reset when the focus changes). */
    public static int focusWeaponsSeen(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("focusWeapons", 0);
    }

    public static void addFocusWeaponSeen(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("focusWeapons", focusWeaponsSeen(c) + 1).apply();
    }

    public static void resetFocusWeaponsSeen(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("focusWeapons", 0).apply();
    }

    /** The app's language (T.CODES index); English until the user picks one. Also applied to T. */
    public static int lang(Context c) {
        int l = com.factsofplay.dungeonrush.engine.T.index(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", "en"));
        com.factsofplay.dungeonrush.engine.T.setLang(l);
        return l;
    }

    public static void setLang(Context c, int l) {
        com.factsofplay.dungeonrush.engine.T.setLang(l);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lang", com.factsofplay.dungeonrush.engine.T.CODES[com.factsofplay.dungeonrush.engine.T.lang()]).apply();
    }

    /** The first-run tour was finished (or skipped). */
    public static boolean tourDone(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("tourDone", false);
    }

    public static void setTourDone(Context c, boolean done) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("tourDone", done).apply();
    }

    /** A one-time tip (the first Pick One, the first PvP profile...) was shown already; marks it shown. */
    public static synchronized boolean tipOnce(Context c, String id) {
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (p.getBoolean("tip_" + id, false)) return false;
        p.edit().putBoolean("tip_" + id, true).apply();
        return true;
    }

    /**
     * The Auto Loot popup's settings: the kept rarities and the sub stat Filter switch (null: not read). Returns
     * true when they changed.
     */
    public static synchronized boolean saveAutoLoot(Context c, java.util.Set<Integer> keepTiers, Boolean filterOn) {
        return saveAutoLoot(c, keepTiers, filterOn, -1);
    }

    /** exceptional: the "Exceptional Items" share, percent (-1 not shown: the last reading stays). */
    public static synchronized boolean saveAutoLoot(Context c, java.util.Set<Integer> keepTiers, Boolean filterOn, double exceptional) {
        StringBuilder sb = new StringBuilder();
        for (int t : new java.util.TreeSet<>(keepTiers)) sb.append(sb.length() > 0 ? "," : "").append(t);
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int f = filterOn == null ? p.getInt("autoLootFilter", -1) : filterOn ? 1 : 0;   // an unread switch keeps the last reading
        float ex = exceptional < 0 ? p.getFloat("autoLootExceptional", -1f) : (float) exceptional;
        boolean changed = !sb.toString().equals(p.getString("autoLootKeep", null)) || f != p.getInt("autoLootFilter", -1)
                || ex != p.getFloat("autoLootExceptional", -1f);
        if (changed) {
            p.edit().putString("autoLootKeep", sb.toString()).putInt("autoLootFilter", f).putFloat("autoLootExceptional", ex).apply();
            dropCache = null;
        }
        return changed;
    }

    /** The "Exceptional Items" share read from the Auto Loot popup, percent; -1 never read. */
    public static double autoLootExceptional(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("autoLootExceptional", -1f);
    }

    /** The kept rarities read from the Auto Loot popup, null if it was never read. */
    public static java.util.Set<Integer> autoLootKeep(Context c) {
        String s = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("autoLootKeep", null);
        if (s == null) return null;
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        for (String x : s.split(",")) if (!x.isEmpty()) out.add(Integer.parseInt(x));
        return out;
    }

    /** The Auto Loot sub stat Filter switch: TRUE / FALSE, null never read. */
    public static Boolean autoLootFilter(Context c) {
        int f = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("autoLootFilter", -1);
        return f < 0 ? null : f == 1;
    }

    public static boolean moveMasteryKnown(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("moveMasteryPct");
    }

    public static boolean autoPick(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("autoPick", false);
    }

    public static void setAutoPick(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("autoPick", on).apply();
    }

    public static synchronized void reset(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }

    static JSONObject itemTo(Item it) throws Exception {
        return com.factsofplay.dungeonrush.engine.ItemJson.to(it);
    }

    static Item itemFrom(JSONObject o) throws Exception {
        return com.factsofplay.dungeonrush.engine.ItemJson.from(o);
    }

    // ---------- PvP opponents read from their profiles ----------
    private static final int OPPONENTS_MAX = 60;

    /** name -> {fighter fields, power, time, win}; newest kept. */
    /** My PvP results against a player at that player's power: {wins, losses}; a new power starts a new count. */
    public static synchronized int[] addOppResult(Context c, String name, double power, boolean won) {
        int[] wl = oppResults(c, name, power);
        if (won) wl[0]++; else wl[1]++;
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppResults", "{}"));
            JSONObject o = new JSONObject();
            o.put("power", power); o.put("w", wl[0]); o.put("l", wl[1]);
            all.put(keyIn(all, name, power), o);
            opp(c).edit().putString("oppResults", all.toString()).apply();
        } catch (Exception ignored) {
        }
        return wl;
    }

    public static int[] oppResults(Context c, String name, double power) {
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppResults", "{}"));
            JSONObject o = all.optJSONObject(keyIn(all, name, power));
            if (o != null && Math.abs(o.optDouble("power") / power - 1) <= 0.001) return new int[]{o.optInt("w"), o.optInt("l")};
        } catch (Exception ignored) {
        }
        return new int[]{0, 0};
    }

    /** Items of another player read from their popups, for that player's current power. */
    public static synchronized void saveOppItems(Context c, String name, double power,
                                                 java.util.Map<com.factsofplay.dungeonrush.engine.Slot, double[]> items, String weapon) {
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppItems", "{}"));
            JSONObject o = new JSONObject();
            o.put("power", power);
            if (weapon != null) o.put("weapon", weapon);
            JSONObject it = new JSONObject();
            for (java.util.Map.Entry<com.factsofplay.dungeonrush.engine.Slot, double[]> e : items.entrySet()) {
                org.json.JSONArray a = new org.json.JSONArray();
                for (double v : e.getValue()) a.put(v);
                it.put(e.getKey().name(), a);
            }
            o.put("items", it);
            String key = keyIn(all, name, power);
            keepOld(all.optJSONObject(key), o, "items", power);
            all.put(key, o);
            opp(c).edit().putString("oppItems", all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** {Map<Slot, double[]>, weapon name or null}, or null when none are saved for this power of his. */
    public static Object[] oppItems(Context c, String name, double power) {
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppItems", "{}"));
            JSONObject o = all.optJSONObject(keyIn(all, name, power));
            if (o == null || Math.abs(o.optDouble("power") / power - 1) > 0.001) return null;
            java.util.Map<com.factsofplay.dungeonrush.engine.Slot, double[]> m = new java.util.EnumMap<>(com.factsofplay.dungeonrush.engine.Slot.class);
            JSONObject it = o.getJSONObject("items");
            for (java.util.Iterator<String> k = it.keys(); k.hasNext(); ) {
                String key = k.next();
                org.json.JSONArray a = it.getJSONArray(key);
                double[] v = new double[a.length()];
                for (int j = 0; j < v.length; j++) v[j] = a.getDouble(j);
                m.put(com.factsofplay.dungeonrush.engine.Slot.valueOf(key), v);
            }
            return new Object[]{m, o.has("weapon") ? o.getString("weapon") : null};
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Pet levels of another player read from his pet popups, for his current power (name -> {power, levels}). */
    public static synchronized void saveOppPetLevels(Context c, String name, double power, java.util.Map<String, Integer> levels) {
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppPets", "{}"));
            JSONObject o = new JSONObject();
            o.put("power", power);
            JSONObject lv = new JSONObject();
            for (java.util.Map.Entry<String, Integer> e : levels.entrySet()) lv.put(e.getKey(), e.getValue());
            o.put("lv", lv);
            String key = keyIn(all, name, power);
            keepOld(all.optJSONObject(key), o, "lv", power);
            all.put(key, o);
            opp(c).edit().putString("oppPets", all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static java.util.Map<String, Integer> oppPetLevels(Context c, String name, double power) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        try {
            JSONObject all = new JSONObject(opp(c).getString("oppPets", "{}"));
            JSONObject o = all.optJSONObject(keyIn(all, name, power));
            // a different power: he may have levelled his pets since
            if (o == null || Math.abs(o.optDouble("power") / power - 1) > 0.001) return out;
            JSONObject lv = o.getJSONObject("lv");
            for (java.util.Iterator<String> it = lv.keys(); it.hasNext(); ) { String k = it.next(); out.put(k, lv.getInt(k)); }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static synchronized void saveOpponent(Context c, com.factsofplay.dungeonrush.engine.PvpSim.Fighter f, double power, double win, double sigma, String note) {
        saveOpponent(c, f, power, win, sigma, note, null);
    }

    /** @param me PvpSim.sig of my side when the win chance was computed: the list shows that same number while it holds */
    public static synchronized void saveOpponent(Context c, com.factsofplay.dungeonrush.engine.PvpSim.Fighter f, double power, double win, double sigma, String note, String me) {
        try {
            JSONObject all = new JSONObject(opp(c).getString("opponents", "{}"));
            JSONObject o = new JSONObject();
            o.put("hit", f.hit); o.put("hp", f.maxHp); o.put("as", f.attackSpeed); o.put("crit", f.crit);
            o.put("cd", f.critDamage); o.put("mega", f.mega); o.put("dh", f.doubleHit); o.put("tri", f.triple);
            o.put("blk", f.block); o.put("ls", f.lifesteal); o.put("reg", f.regen); o.put("th", f.thorns);
            o.put("md", f.meleeDef); o.put("rd", f.rangedDef); o.put("ct", f.critTaken); o.put("kb", f.knockback); o.put("ranged", f.ranged); o.put("mv", f.moveSpeed); o.put("mvm", com.factsofplay.dungeonrush.engine.PvpSim.OPP_MASTERY);
            o.put("power", power); o.put("t", System.currentTimeMillis()); o.put("win", win); o.put("sig", sigma);
            o.put("ps", f.projectileSpeed);
            if (!f.pets.isEmpty()) {
                org.json.JSONArray pa = new org.json.JSONArray();
                for (com.factsofplay.dungeonrush.engine.Pets.Equipped pe : f.pets) {
                    JSONObject x = new JSONObject();
                    x.put("n", pe.def.name); x.put("lv", pe.level); x.put("dm", pe.dmgMult); x.put("cd", pe.cdMult);
                    pa.put(x);
                }
                o.put("pets", pa);
            }
            if (note != null) o.put("note", note);
            // "|bad": the win stored is the bad case (PvpSim.cautious, v166): one saved before is not used as it is
            if (me != null) o.put("me", me + "|bad");
            String key = keyIn(all, f.name, power);   // the list says "zap", ML Kit read the profile as "ZAP"
            JSONObject had = all.optJSONObject(key);
            // no name read on this frame but he is stored at this power: his name stays
            o.put("name", com.factsofplay.dungeonrush.engine.NameMatch.unread(f.name) && had != null ? had.optString("name", f.name) : f.name);
            all.put(key, o);
            journal(c).line("opponent", "\"o\":" + o.toString());
            // keep the newest OPPONENTS_MAX
            if (all.length() > OPPONENTS_MAX) {
                String oldest = null;
                long ot = Long.MAX_VALUE;
                for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                    String k = it.next();
                    long t = all.getJSONObject(k).optLong("t");
                    if (t < ot) { ot = t; oldest = k; }
                }
                all.remove(oldest);
            }
            opp(c).edit().putString("opponents", all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** The key this player is stored under in a name -> {power, ...} map (OCR reads names a little differently). */
    static String keyIn(JSONObject all, String name, double power) {
        String key = opponentKey(name);
        java.util.Map<String, Double> powers = new java.util.HashMap<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject o = all.optJSONObject(k);
            if (o != null) powers.put(k, o.optDouble("power", 0));
        }
        String r = all.has(key) && !com.factsofplay.dungeonrush.engine.NameMatch.unread(key) ? key : com.factsofplay.dungeonrush.engine.NameMatch.resolve(key, power, powers);
        if (!com.factsofplay.dungeonrush.engine.NameMatch.unread(r)) adoptUnread(all, r, power, true);
        return r;
    }

    /**
     * What was filed under no name ("?", a frame where OCR saw no name) at exactly his power goes to his name: the
     * items / pet levels merged in (his own kept), the rest taken when he has none (2026-12-02: one player's 8 items and 3
     * pets were split between "?", his name and a misread of it). Only changes `all`; the caller saves it, or reads from it.
     */
    /**
     * What was stored for him at this same power and is not in the new save stays (his gear and pets do not change
     * while his power does not): one read filed under "?" is not lost when the next one is saved under his name.
     */
    static void keepOld(JSONObject had, JSONObject now, String part, double power) {
        try {
            if (had == null || Math.abs(had.optDouble("power") / power - 1) > 0.001) return;
            JSONObject from = had.optJSONObject(part), to = now.optJSONObject(part);
            if (from == null || to == null) return;
            for (Iterator<String> it = from.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!to.has(k)) to.put(k, from.get(k));
            }
            if (!now.has("weapon") && had.has("weapon")) now.put("weapon", had.get("weapon"));
        } catch (Exception ignored) {
        }
    }

    static void adoptUnread(JSONObject all, String key, double power, boolean aliases) {
        com.factsofplay.dungeonrush.engine.OpponentBook.adoptUnread(all, key, power, aliases);
    }

    /**
     * The name a player was stored under when this reading is the same player (same power, the name read a little
     * differently: "kite01O0" for "kite0100"), so one opening of his profile does not flip between two names.
     */
    public static String canonicalName(Context c, String name, double power) {
        JSONObject all = opponents(c);
        String k = keyIn(all, name, power);
        JSONObject o = all.optJSONObject(k);
        if (o == null || k.equals(opponentKey(name))) return name;
        String stored = o.optString("name", "");
        return stored.isEmpty() ? name : stored;
    }

    public static String opponentKey(String name) {
        return com.factsofplay.dungeonrush.engine.OpponentBook.key(name);
    }

    public static synchronized JSONObject opponents(Context c) {
        return com.factsofplay.dungeonrush.engine.OpponentBook.read(opp(c).getString("opponents", "{}"));
    }

    /** Every stored opponent profile as a fighter (RefSet mixes them into the Pick One / cloak opponents). */
    public static synchronized java.util.List<com.factsofplay.dungeonrush.engine.PvpSim.Fighter> opponentFighters(Context c) {
        // made again only when the stored profiles changed (RefSet asks on every Pick One and draw, 2026-12-21: the
        // profiles are about 50 KB of JSON); copies, so no caller can change the kept ones
        String raw = opp(c).getString("opponents", "{}");
        if (fightersCache == null || !raw.equals(fightersRaw)) {
            java.util.List<com.factsofplay.dungeonrush.engine.PvpSim.Fighter> made =
                    com.factsofplay.dungeonrush.engine.OpponentBook.fighters(opponents(c));
            fightersCache = made;
            fightersRaw = raw;
        }
        java.util.List<com.factsofplay.dungeonrush.engine.PvpSim.Fighter> out = new java.util.ArrayList<>(fightersCache.size());
        for (com.factsofplay.dungeonrush.engine.PvpSim.Fighter f : fightersCache) out.add(f.copy());
        return out;
    }

    private static String fightersRaw;
    private static java.util.List<com.factsofplay.dungeonrush.engine.PvpSim.Fighter> fightersCache;

    public static com.factsofplay.dungeonrush.engine.PvpSim.Fighter fighterFrom(String name, JSONObject o) {
        return com.factsofplay.dungeonrush.engine.OpponentBook.fighter(name, o);
    }
}
