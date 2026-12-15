package com.factsofplay.dungeonrush;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

import com.factsofplay.dungeonrush.engine.EnchantParser;
import com.factsofplay.dungeonrush.engine.BadgeSampler;
import com.factsofplay.dungeonrush.engine.GlyphBank;
import com.factsofplay.dungeonrush.engine.GlyphLearner;
import com.factsofplay.dungeonrush.engine.IconBank;
import com.factsofplay.dungeonrush.engine.IconLearner;
import com.factsofplay.dungeonrush.engine.OcrWords;
import com.factsofplay.dungeonrush.engine.PaddleOcr;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.ProfileParser;
import com.factsofplay.dungeonrush.engine.Slot;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Foreground service: captures the screen ~1.5x per second, OCRs it and hands each frame to the
 * screen handlers (Pick One, item detail, Enchantment, Companion). Owns capture, threads, the overlay
 * window and its visibility; what happens on each screen lives in the *Screen classes.
 */
public class CaptureService extends Service implements ScreenHost {
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";
    public static final String ACTION_STOP = "stop";
    public static volatile boolean running = false;

    private static final String TAG = "FactsOfPlay";
    private static final String CHANNEL = "capture";
    private static final long INTERVAL_MS = 650;
    // Android sends no frames while the screen does not change (the game pauses on Pick One).
    // After this long without a new frame, the last frame is final.
    private static final long SETTLE_MS = 400;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The text reader (PP-OCR) and the thread it runs on; null while loading or if it failed to load. */
    private volatile Ocr ocr;
    private HandlerThread ocrThread;
    private Handler ocrHandler;
    /** Reading times of the last frames, for a summary line in the log every STATS_EVERY frames. */
    private final List<long[]> ocrStats = new ArrayList<>();
    private static final int STATS_EVERY = 100;
    private WindowManager wm;
    private OverlayView overlay;
    private int width, height;
    private volatile boolean busy = false;
    private volatile long lastFrameAt = 0;
    /** How long the text reader took on the last frame (logged with popup reads to see why some are slow). */
    static volatile long lastOcrMs;
    // Overlay visibility follows the foreground app (Usage Access), not frame timing.
    private ForegroundTracker fgTracker;
    private volatile boolean hiddenStale = false;
    private volatile long lastPickFrameAt = 0;

    private final PickScreen pick = new PickScreen(this);
    private final DetailScreen detail = new DetailScreen(this);
    private final MasteryScreen mastery = new MasteryScreen(this);
    private final EnchantScreen enchant = new EnchantScreen(this);
    /** The Drop Chances / Max Item Level popup was read in the previous frame (one notice per opening). */
    private boolean forgePopupSeen, maxItemSeen;
    private long bonusFailLoggedAt;
    private final PetScreen pet = new PetScreen(this);
    private final PvpScreen pvp = new PvpScreen(this);
    private final OwnProfileScreen own = new OwnProfileScreen(this);
    private final OwnItemScreen ownItem = new OwnItemScreen(this);

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        final android.content.Context app = getApplicationContext();
        com.factsofplay.dungeonrush.engine.RefSet.stored = () -> Store.opponentFighters(app);
        Store.lang(this);   // a service started in a fresh process: his language for the overlay
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();
        checkGameVersion();
        if (projection != null || intent == null) return START_NOT_STICKY;

        int code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED);
        Intent data = intent.getParcelableExtra(EXTRA_DATA);
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection = mpm.getMediaProjection(code, data);
        if (projection == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        thread = new HandlerThread("capture");
        thread.start();
        worker = new Handler(thread.getLooper());
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, main);

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        Point size = new Point();
        wm.getDefaultDisplay().getRealSize(size);
        wm.getDefaultDisplay().getRealMetrics(dm);
        width = size.x;
        height = size.y;

        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        display = projection.createVirtualDisplay("factsofplay", width, height, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, worker);
        ocrThread = new HandlerThread("ocr");
        ocrThread.start();
        ocrHandler = new Handler(ocrThread.getLooper());
        final Context ctx = this;
        ocrHandler.post(this::openOcr);

        fgTracker = new ForegroundTracker(this);
        ExitLog.logNew(this);
        ExitLog.dropBenchFiles(this);
        Store.log(this, "Service started (" + width + "x" + height + ")");
        addOverlay();
        running = true;
        worker.postDelayed(tick, 800);
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, com.factsofplay.dungeonrush.engine.T.t("notif.channel"), NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent pStop = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.btn_star_big_on)
                .setContentTitle(com.factsofplay.dungeonrush.engine.T.t("notif.title"))
                .setContentText(com.factsofplay.dungeonrush.engine.T.t("notif.text"))
                .addAction(new Notification.Action.Builder(null, com.factsofplay.dungeonrush.engine.T.t("notif.stop"), pStop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(7, n);
        }
    }

    private void addOverlay() {
        overlay = new OverlayView(this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(overlay, lp);
        } catch (Exception e) {
            Log.e(TAG, "no overlay permission", e);
            overlay = null;
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (!busy) captureOnce();
            worker.postDelayed(this, INTERVAL_MS);
        }
    };

    /**
     * While another app is in front, a frame is read only this often (2026-12-12, the phone heating up: v235 read
     * WhatsApp every 650 ms). Not never: the game seen on a frame (a Pick One) shows it again when the foreground
     * tracker is wrong (gameOnScreen).
     */
    private static final long HIDDEN_INTERVAL_MS = 3000;
    private long hiddenReadAt;

    private void captureOnce() {
        Image img = null;
        try {
            updateVisibility();
            img = reader.acquireLatestImage();
            if (img != null && hiddenStale) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - hiddenReadAt < HIDDEN_INTERVAL_MS) return;   // the frame is let go (closed below)
                hiddenReadAt = now;
            }
            if (img == null) {
                // Screen is still: the last frame we saw is final.
                if (System.currentTimeMillis() - lastFrameAt > SETTLE_MS) {
                    pick.onStill();
                    detail.onStill();
                    enchant.onStill();
                    pet.onStill();
                    pvp.onStill();
                    own.onStill();
                    ownItem.onStill();
                }
                return;
            }
            lastFrameAt = System.currentTimeMillis();
            Bitmap bmp = toBitmap(img);
            busy = true;
            ocrHandler.post(() -> {
                try {
                    Ocr o = ocr;
                    if (o == null) return;   // still loading, or failed to load (logged)
                    final long ocrStart = android.os.SystemClock.uptimeMillis();
                    PaddleOcr.Result r;
                    try {
                        r = o.read(bmp);
                    } catch (Throwable e) {
                        Log.w(TAG, "ocr", e);
                        o.reset();   // the next frame is read as a whole
                        logOnceAMinute("Text reader failed on a frame: " + e);
                        return;
                    }
                    lastOcrMs = android.os.SystemClock.uptimeMillis() - ocrStart;
                    noteOcr(r);
                    learnGlyphs(r, bmp);
                    onText(OcrWords.text(r.lines), OcrWords.boxes(r.lines), bmp);
                } catch (Throwable e) {
                    Log.w(TAG, "frame", e);
                    logOnceAMinute("A frame could not be handled: " + e);
                } finally {
                    busy = false;
                    bmp.recycle();
                    // a Pick One seen once: the next frame now (lookSoon)
                    if (wantNext) worker.post(soonNow);
                }
            });
        } catch (Exception e) {
            busy = false;
            Log.w(TAG, "capture", e);
        } finally {
            if (img != null) img.close();
        }
    }

    /** The text reader (on the OCR thread). */
    private void openOcr() {
        GlyphBank.use(GlyphBank.load(Store.glyphBankText(this)));
        glyphReady = GlyphBank.current().counts()[0];
        Store.log(this, "Digit templates: " + GlyphBank.current().summary());
        IconBank.use(IconBank.load(Store.iconBankText(this)));
        Store.log(this, "Icons: " + IconBank.current().summary());
        long t0 = android.os.SystemClock.uptimeMillis();
        try {
            Ocr o = Ocr.open(this);
            ocr = o;
            startBlock();
            Store.log(this, "Text reader ready: PP-OCR " + PaddleOcr.LIVE.id + ", loaded in "
                    + (android.os.SystemClock.uptimeMillis() - t0) + " ms; " + o.readers + " lines read side by side"
                    + (o.pinnedTo.isEmpty() ? "" : "; detection's extra threads on cores " + o.pinnedTo + " (ids from 1)"));
        } catch (Throwable t) {
            Log.e(TAG, "text reader", t);
            Store.log(this, "Text reader failed to start: " + t);
        }
    }

    /** Characters ready at the last log line, and when the digit templates were last saved. */
    private int glyphReady;
    private long glyphSavedAt;

    /**
     * The digit templates learn from this frame's sure lines (GlyphLearner) while its bitmap is alive. A log line each
     * time another character is ready; the templates are saved at most every 30 s (and when the service stops).
     */
    private void learnGlyphs(PaddleOcr.Result r, Bitmap bmp) {
        GlyphBank bank = GlyphBank.current();
        List<GlyphLearner.Seen> seen = new ArrayList<>();
        for (PaddleOcr.Line l : r.lines)
            seen.add(new GlyphLearner.Seen(l.text, l.score, l.left(), l.top(), l.right(), l.bottom()));
        try {
            GlyphLearner.learn(bank, seen, pixels(bmp));
        } catch (RuntimeException e) {
            logOnceAMinute("Digit templates: learning failed on a frame: " + e);
            return;
        }
        int ready = bank.counts()[0];
        if (ready != glyphReady) {
            glyphReady = ready;
            Store.log(this, "Digit templates: " + bank.summary());
        }
        long now = System.currentTimeMillis();
        if (now - glyphSavedAt >= 30_000 && bank.takeChanged()) {
            glyphSavedAt = now;
            Store.saveGlyphBank(this, bank.save());
        }
    }

    /** When the learned icons were last saved. */
    private long iconsSavedAt;

    /**
     * Weapon and pet icons learn from this frame (IconLearner: item and pet popups, Pick One cards) while its bitmap
     * is alive. A log line for each lesson, counts only; saved at most every 30 s (and when the service stops).
     */
    private void learnIcons(List<PickParser.Box> boxes, Bitmap bmp, ProfileParser.Profile undimmed) {
        IconBank bank = IconBank.current();
        String taught;
        try {
            taught = IconLearner.learn(bank, boxes, pixels(bmp), bmp.getWidth(), undimmed);
        } catch (RuntimeException e) {
            logOnceAMinute("Icons: learning failed on a frame: " + e);
            return;
        }
        if (taught != null) Store.log(this, "Icons: learned " + taught + "; " + bank.summary());
        long now = System.currentTimeMillis();
        if (now - iconsSavedAt >= 30_000 && bank.takeChanged()) {
            iconsSavedAt = now;
            Store.saveIconBank(this, bank.save());
        }
    }

    // the current block of STATS_EVERY frames: from when, the app's CPU time then, battery current samples
    private long blockWall, blockCpu, currentSum;
    private int currentN;

    private void startBlock() {
        ocrStats.clear();
        blockWall = android.os.SystemClock.elapsedRealtime();
        blockCpu = android.os.Process.getElapsedCpuTime();
        currentSum = 0;
        currentN = 0;
    }

    private long failLoggedAt;

    /** Failures on the OCR thread: logged at most once a minute (the next frame is tried as usual). */
    private void logOnceAMinute(String line) {
        long now = System.currentTimeMillis();
        if (now - failLoggedAt < 60_000) return;
        failLoggedAt = now;
        Store.log(this, line);
    }

    /**
     * Every STATS_EVERY frames a log line: the reading times (a whole read's detection and readers), how the Tracker
     * read the frames, the app's CPU time (all its threads) and the battery.
     */
    private void noteOcr(PaddleOcr.Result r) {
        ocrStats.add(new long[]{lastOcrMs, "same".equals(r.mode) ? 0 : "parts".equals(r.mode) ? 1 : 2, r.lines.size(), r.cached,
                r.detPreMs + r.detRunMs + r.detPostMs, r.cropMs + r.recPreMs + r.recRunMs, r.rec2PreMs + r.rec2RunMs});
        android.os.BatteryManager bm = (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
        if (bm != null) {
            long ua = bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua != Long.MIN_VALUE && ua != Integer.MIN_VALUE) {
                currentSum += ua;
                currentN++;
            }
        }
        if (ocrStats.size() < STATS_EVERY) return;
        long[] ms = new long[ocrStats.size()];
        List<Long> whole = new ArrayList<>(), dets = new ArrayList<>(), reads = new ArrayList<>(), rereads = new ArrayList<>();
        int[] modes = new int[3];
        long lines = 0, cached = 0;
        for (int i = 0; i < ms.length; i++) {
            long[] e = ocrStats.get(i);
            ms[i] = e[0];
            modes[(int) e[1]]++;
            if (e[1] == 2) {
                whole.add(e[0]);
                dets.add(e[4]);
                reads.add(e[5]);
                rereads.add(e[6]);
            }
            lines += e[2];
            cached += e[3];
        }
        java.util.Arrays.sort(ms);
        java.util.Collections.sort(whole);
        java.util.Collections.sort(dets);
        java.util.Collections.sort(reads);
        java.util.Collections.sort(rereads);
        double wallS = (android.os.SystemClock.elapsedRealtime() - blockWall) / 1000.0;
        long cpuMs = android.os.Process.getElapsedCpuTime() - blockCpu;
        StringBuilder line = new StringBuilder("Text reader, last " + ms.length + " frames: median "
                + ms[ms.length / 2] + " ms" + (whole.isEmpty() ? "" : " (whole reads " + whole.get(whole.size() / 2)
                + ": detection " + dets.get(dets.size() / 2) + ", tiny reader " + reads.get(reads.size() / 2)
                + ", small reader " + rereads.get(rereads.size() / 2) + ")")
                + ", slowest " + ms[ms.length - 1] + " ms; unchanged " + modes[0] + ", read in parts " + modes[1]
                + ", read whole " + modes[2] + "; lines " + lines + ", taken from the frame before " + cached);
        line.append(String.format(java.util.Locale.US, "; app CPU %.2f s a second, %d ms a frame (%.0f s)",
                cpuMs / 1000.0 / Math.max(wallS, 0.001), cpuMs / ms.length, wallS));
        line.append(battery(bm));
        Store.log(this, line.toString());
        ocrStats.clear();
    }

    /** "; battery 36.5 °C, battery current -812345 on average, not charging; thermal status 0, headroom 0.61". */
    private String battery(android.os.BatteryManager bm) {
        StringBuilder b = new StringBuilder();
        try {
            android.content.Intent i = registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            int t = i == null ? Integer.MIN_VALUE : i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            if (t != Integer.MIN_VALUE) b.append(String.format(java.util.Locale.US, "; battery %.1f °C", t / 10.0));
            // Android documents microamperes; some phones give milliamperes, and the sign differs (v239 gave "1 mA")
            if (currentN > 0) b.append(String.format(java.util.Locale.US, ", battery current %d on average (as the phone gives it)",
                    Math.round(currentSum / (double) currentN)));
            if (bm != null) b.append(bm.isCharging() ? ", charging" : ", not charging");
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && Build.VERSION.SDK_INT >= 29) {
                b.append("; thermal status ").append(pm.getCurrentThermalStatus());
                if (Build.VERSION.SDK_INT >= 30) {
                    float h = pm.getThermalHeadroom(0);
                    if (!Float.isNaN(h)) b.append(String.format(java.util.Locale.US, ", headroom %.2f", h));
                }
            }
        } catch (Exception ignored) {
        }
        currentSum = 0;
        currentN = 0;
        blockWall = android.os.SystemClock.elapsedRealtime();
        blockCpu = android.os.Process.getElapsedCpuTime();
        return b.toString();
    }

    /** One frame's text: the parsers' words and the pixel readers, then the screen handlers on the worker thread. */
    private void onText(String text, List<PickParser.Box> words, Bitmap bmp) {
        // the game scales its UI by the screen's height (Ui): the parsers need both sides
        com.factsofplay.dungeonrush.engine.Ui.screen(bmp.getWidth(), bmp.getHeight());
        // the bitmap is recycled right after this method: take what we need from it now
        String all = text;
        // what the pixel readers look at on this frame, for the report (Evidence; the worker goes on)
        final com.factsofplay.dungeonrush.engine.Evidence.Frame ev = com.factsofplay.dungeonrush.engine.Evidence.begin();
        // power numbers re-read with the game's font: suffix case (q/Q, s/S), "O" for a zero
        List<PickParser.Box> boxes = fixPowers(words, bmp);
        Map<Slot, EnchantParser.Badge> badges = EnchantScreen.badges(all, boxes, bmp);
        ProfileParser.Profile profile = profileOf(all, boxes, bmp);
        final String profFail = profileFail;
        int screenW = bmp.getWidth();
        // an item / pet popup's picture, for the "read" tick (only where a level label is on screen)
        float[] picture = null;
        try {
            picture = com.factsofplay.dungeonrush.engine.OtherItemParser.pictureCorner(boxes, screenW, pixels(bmp));
        } catch (Exception ignored) {
        }
        final float[] pic = picture;
        learnIcons(boxes, bmp, profile);
        // the Auto Loot popup: its Filter switch is read from pixels, so here while the bitmap lives
        com.factsofplay.dungeonrush.engine.AutoLootParser.Result loot = null;
        String lootFail = "";
        try {
            if (com.factsofplay.dungeonrush.engine.AutoLootParser.looksLike(boxes)) {
                loot = com.factsofplay.dungeonrush.engine.AutoLootParser.parse(boxes, pixels(bmp));
                lootFail = loot == null ? com.factsofplay.dungeonrush.engine.AutoLootParser.lastFailure : "";
            }
        } catch (Exception e) {
            lootFail = "error: " + e;
        }
        final com.factsofplay.dungeonrush.engine.AutoLootParser.Result autoLoot = loot;
        final String autoLootFail = lootFail;
        // half size, kept only if a reading of this frame fails (Store.endFrame)
        Bitmap shot = null;
        try {
            shot = Bitmap.createScaledBitmap(bmp, bmp.getWidth() / 2, bmp.getHeight() / 2, true);
        } catch (Exception ignored) {
        }
        final Bitmap frameShot = shot;
        // the Pick One cards' pixels, for reading them again with the game's font (PickFont)
        BadgeSampler.Pixels cardPx = null;
        try {
            if (all != null && all.contains("Choose")) {
                PickParser.Pick pp = PickParser.parse(boxes);
                if (pp != null) {
                    int[] rg = com.factsofplay.dungeonrush.engine.PickFont.region(pp, bmp.getWidth(), bmp.getHeight());
                    int x0 = Math.max(0, rg[0]), y0 = Math.max(0, rg[1]);
                    int w = Math.min(bmp.getWidth(), rg[2]) - x0, h = Math.min(bmp.getHeight(), rg[3]) - y0;
                    if (w > 0 && h > 0) {
                        int[] buf = new int[w * h];
                        bmp.getPixels(buf, 0, w, x0, y0, w, h);
                        cardPx = BadgeSampler.region(buf, x0, y0, w, h, bmp.getWidth(), bmp.getHeight());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        final BadgeSampler.Pixels cards = cardPx;
        // an item popup (his items on a profile, my wings / cloaks): its middle, for lines OCR misses
        BadgeSampler.Pixels popPx = null;
        try {
            if (cardPx == null && (com.factsofplay.dungeonrush.engine.DetailParser.looksLikeDetail(boxes)
                    || com.factsofplay.dungeonrush.engine.OtherItemParser.popupShown(boxes))) {
                int x0 = (int) (0.04 * bmp.getWidth()), y0 = (int) (0.12 * bmp.getHeight());
                int w = (int) (0.92 * bmp.getWidth()), h = (int) (0.76 * bmp.getHeight());
                int[] buf = new int[w * h];
                bmp.getPixels(buf, 0, w, x0, y0, w, h);
                popPx = BadgeSampler.region(buf, x0, y0, w, h, bmp.getWidth(), bmp.getHeight());
            }
        } catch (Exception ignored) {
        }
        final BadgeSampler.Pixels popup = popPx;
        com.factsofplay.dungeonrush.engine.Evidence.use(null);
        worker.post(() -> {
            com.factsofplay.dungeonrush.engine.Evidence.use(ev);
            pick.setCards(cards);
            com.factsofplay.dungeonrush.engine.DetailParser.pixels = popup;
            com.factsofplay.dungeonrush.engine.OtherItemParser.pixels = popup;
            try {
                Store.setFrame(boxes, ev);   // the log lines this frame leads to keep its raw OCR and pixels
                pvp.profileFail = profFail;
                if (autoLoot != null || !autoLootFail.isEmpty()) onAutoLoot(autoLoot, autoLootFail);
                else {
                    autoLootOpen = false;
                    handle(boxes, badges, profile, screenW, pic);
                }
                long failed = Store.endFrame(this);
                if (failed > 0) Store.saveFailShot(this, failed, frameShot);
            } finally {
                com.factsofplay.dungeonrush.engine.DetailParser.pixels = null;
                com.factsofplay.dungeonrush.engine.OtherItemParser.pixels = null;
                com.factsofplay.dungeonrush.engine.Evidence.use(null);
                if (frameShot != null) frameShot.recycle();
            }
        });
    }

    private Bitmap toBitmap(Image img) {
        Image.Plane plane = img.getPlanes()[0];
        ByteBuffer buf = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int w = img.getWidth(), h = img.getHeight();
        int padded = rowStride / pixelStride;
        Bitmap full = Bitmap.createBitmap(padded, h, Bitmap.Config.ARGB_8888);
        full.copyPixelsFromBuffer(buf);
        if (padded == w) return full;
        Bitmap crop = Bitmap.createBitmap(full, 0, 0, w, h);
        full.recycle();
        return crop;
    }

    private long ownFailLoggedAt;
    /** Why profileOf gave nothing for a popup with Report on it (for the log), "" otherwise. */
    private static volatile String profileFail = "";

    /** Another player's profile popup with its tile colours, read while the bitmap is alive; null otherwise. */
    private static ProfileParser.Profile profileOf(String all, List<PickParser.Box> boxes, Bitmap bmp) {
        profileFail = "";
        try {
            // a clan war target's profile has no Report button, only Block and Add Friend
            // after a friend request "Add Friend" reads "Sent"
            if (all == null || !(all.contains("Report") || all.contains("Friend") || all.contains("Sent"))) return null;
            ProfileParser.Profile p = ProfileParser.parse(boxes, bmp.getWidth(), bmp.getHeight());
            if (p == null) p = ProfileParser.parseOwn(boxes, bmp.getWidth(), bmp.getHeight());
            if (p == null) { profileFail = "name / power / the top bar's name did not match"; return null; }
            final int w = bmp.getWidth(), h = bmp.getHeight();
            BadgeSampler.Pixels px = new BadgeSampler.Pixels() {
                @Override public int width() { return w; }
                @Override public int height() { return h; }
                // outside the picture: black (Bitmap.getPixel throws there, and the whole reading was lost)
                @Override public int rgb(int x, int y) { return x < 0 || y < 0 || x >= w || y >= h ? 0 : bmp.getPixel(x, y) & 0xFFFFFF; }
                @Override public void row(int y, int x0, int n, int[] out) {
                    if (y < 0 || y >= h || x0 < 0 || x0 + n > w) { for (int i = 0; i < n; i++) out[i] = rgb(x0 + i, y); return; }
                    bmp.getPixels(out, 0, n, x0, y, n, 1);
                }
            };
            if (ProfileParser.dimmed(p, px)) { profileFail = "profile dimmed (a popup over it)"; return null; }
            ProfileParser.samplePixels(p, px);
            return p;
        } catch (Exception e) {
            profileFail = "error: " + e;
            return null;
        }
    }

    private static List<PickParser.Box> fixPowers(List<PickParser.Box> boxes, Bitmap bmp) {
        try {
            return com.factsofplay.dungeonrush.engine.GlyphReader.fixPowers(boxes, pixels(bmp));
        } catch (Exception e) {
            return boxes;
        }
    }

    static com.factsofplay.dungeonrush.engine.BadgeSampler.Pixels pixels(Bitmap bmp) {
        return new com.factsofplay.dungeonrush.engine.BadgeSampler.Pixels() {
            @Override public int width() { return bmp.getWidth(); }
            @Override public int height() { return bmp.getHeight(); }
            @Override public int rgb(int x, int y) { return bmp.getPixel(x, y) & 0xFFFFFF; }
        };
    }

    /** Runs on the worker thread. Each screen handler gets the frame in turn until one recognises it. */
    private void handle(List<PickParser.Box> boxes, Map<Slot, EnchantParser.Badge> badges,
                        ProfileParser.Profile profile, int screenW, float[] picture) {
        enchantSeen = false;
        try {
            handleScreens(boxes, badges, profile, screenW, picture);
        } finally {
            // another screen took the frame: the rune layout on the Enchantment screen goes
            if (!enchantSeen) enchant.miss();
        }
    }

    private boolean enchantSeen;

    /** A game update since the last start: said once in the log (the item names, drop odds and sub stats may have changed). */
    private void checkGameVersion() {
        String v = Share.gameVersion(this);
        if (v.isEmpty()) return;
        android.content.SharedPreferences p = getSharedPreferences("factsofplay", MODE_PRIVATE);
        String old = p.getString("gameVersion", "");
        if (v.equals(old)) return;
        p.edit().putString("gameVersion", v).apply();
        log(old.isEmpty() ? "Game version " + v
                : "Game updated: " + old + " -> " + v + " (item names, drop odds and sub stats may have changed)");
    }

    private void handleScreens(List<PickParser.Box> boxes, Map<Slot, EnchantParser.Badge> badges,
                               ProfileParser.Profile profile, int screenW, float[] picture) {
        try {
            if (pick.maybeConfirm(boxes)) return;
            if (pick.onFrame(boxes)) return;
            // my own profile: checked against the stored gear
            if (profile != null && profile.own) { own.onFrame(profile); ownItem.miss(); return; }
            if (ProfileParser.isOwnProfileContext(boxes, 0)) {
                // one of my items' popup over it: that item goes into the stored gear (issue #1)
                if (ownItem.onFrame(boxes, screenW, com.factsofplay.dungeonrush.engine.Ui.screenH(), picture)) {
                    own.onFrame(null);
                    return;
                }
                // my profile on screen but not read: say why, once in a while (2026-11-22: nothing was said at all)
                if (System.currentTimeMillis() - ownFailLoggedAt > 30000) {
                    ownFailLoggedAt = System.currentTimeMillis();
                    log("Own profile not read: " + (profileFail.isEmpty() ? "profile not found" : profileFail));
                }
                own.onFrame(null);
                return;
            }
            own.onFrame(null);
            ownItem.miss();
            // another player's profile: never my own gear. Not while the game is behind another app (no panel over it)
            if (!hiddenStale && pvp.onFrame(boxes, profile, screenW, picture)) return;
            // forge level: saved silently from the main screen's XP bar; a notice when it changes, and whenever the
            // Drop Chances / Max Item Level popup is opened (so it is seen that the app read it)
            int forge = com.factsofplay.dungeonrush.engine.ForgeLevelParser.parse(boxes, screenW);
            boolean forgePopup = forge > 0 && com.factsofplay.dungeonrush.engine.ForgeLevelParser.lastFromPopup;
            if (forge > 0) {
                int old = Store.forgeLevel(this);
                if (forge != old) {
                    Store.saveForgeLevel(this, forge);
                    notifyUser(old > 0 ? com.factsofplay.dungeonrush.engine.T.m("note.forge.changed", old, forge) : com.factsofplay.dungeonrush.engine.T.m("note.forge", forge));
                } else if (forgePopup && !forgePopupSeen) {
                    notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.forge.same", forge));
                }
            }
            forgePopupSeen = forgePopup;
            int bonus = com.factsofplay.dungeonrush.engine.ForgeLevelParser.maxItemLevelBonus(boxes);
            if (bonus >= 0) {
                int old = Store.maxItemLevel(this);
                if (100 + bonus != old) {
                    Store.saveMaxItemLevel(this, 100 + bonus);
                    notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.maxlevel", 100 + bonus, bonus));
                } else if (!maxItemSeen) {
                    notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.maxlevel.same", 100 + bonus));
                }
            } else if (!com.factsofplay.dungeonrush.engine.ForgeLevelParser.lastBonusFailure.isEmpty()
                    && System.currentTimeMillis() - bonusFailLoggedAt > 30000) {
                bonusFailLoggedAt = System.currentTimeMillis();
                log(com.factsofplay.dungeonrush.engine.ForgeLevelParser.lastBonusFailure);
            }
            maxItemSeen = bonus >= 0;
            double move = com.factsofplay.dungeonrush.engine.ForgeLevelParser.moveMastery(boxes);
            if (move > 0) {
                double oldMove = Store.moveMastery(this);
                if (Math.abs(move - oldMove) > 1e-3) {
                    Store.saveMoveMastery(this, move);
                    notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.move", String.format(java.util.Locale.US, "x%.2f", move)));
                }
            } else if (!com.factsofplay.dungeonrush.engine.ForgeLevelParser.lastMoveFailure.isEmpty()
                    && System.currentTimeMillis() - bonusFailLoggedAt > 30000) {
                bonusFailLoggedAt = System.currentTimeMillis();
                log(com.factsofplay.dungeonrush.engine.ForgeLevelParser.lastMoveFailure);
            }
            if (mastery.onFrame(boxes, screenW)) return;
            if (detail.onFrame(boxes)) return;
            enchantSeen = true;
            if (enchant.onFrame(boxes, badges)) return;
            pet.onFrame(boxes);
        } catch (Throwable t) {
            Log.e(TAG, "handle", t);
            Store.log(this, "ERROR: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private String autoLootLogged = "";
    private long autoLootLoggedAt;
    /** The Auto Loot popup was on the last frame (one notice per opening, and again when what he keeps changes). */
    private boolean autoLootOpen, autoLootNoticed;
    private boolean autoLootFailPending;
    /** What the last notice of this opening said (kept rarities and Filter). */
    private String autoLootNoticedState = "";

    /**
     * The Auto Loot popup: the rarities he keeps (and the sub stat Filter switch) go to the drop model, so the
     * look-ahead knows what can still come to Pick One. One notice each time the popup opens, read or not
     * (2026-11-30, the user: he opened it and nothing said whether it was read), and a new one each time what he
     * keeps changes while it is open (2026-12-10, report 0805: he ticked rarities on and off, each change was read
     * and stored but nothing on screen said so, so it looked unread).
     */
    private void onAutoLoot(com.factsofplay.dungeonrush.engine.AutoLootParser.Result r, String fail) {
        if (!autoLootOpen) { autoLootOpen = true; autoLootNoticed = false; autoLootNoticedState = ""; }
        long now = System.currentTimeMillis();
        String sig = r == null ? "fail " + fail : r.describe();
        if (!sig.equals(autoLootLogged) || now - autoLootLoggedAt > 60000) {
            autoLootLogged = sig;
            autoLootLoggedAt = now;
            log(r == null ? "Auto Loot not read: " + fail : "Auto Loot: " + r.describe());
        }
        if (r == null) {
            // the popup opens with an animation: "not read" only if no frame of this opening reads within 1.5 s
            // (frames stop while the screen is still, so the check is a timer, not the next frame)
            if (!autoLootNoticed && !autoLootFailPending) {
                autoLootFailPending = true;
                runOnWorker(() -> {
                    autoLootFailPending = false;
                    if (autoLootOpen && !autoLootNoticed) {
                        autoLootNoticed = true;
                        notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.autoloot.fail"));
                    }
                }, 1500);
            }
            return;
        }
        Store.saveAutoLoot(this, r.keepTiers, r.filterOn, r.exceptional);
        String state = r.keepTiers + " " + r.filterOn;
        if (!autoLootNoticed || !state.equals(autoLootNoticedState)) {
            autoLootNoticed = true;
            autoLootNoticedState = state;
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int t : r.keepTiers) names.add(com.factsofplay.dungeonrush.engine.AutoLootParser.name(t));
            Object kept = names.isEmpty() ? com.factsofplay.dungeonrush.engine.T.m("autoloot.none") : com.factsofplay.dungeonrush.engine.T.list(names);
            notifyUser(com.factsofplay.dungeonrush.engine.T.m(r.filterOn == null ? "note.autoloot" : r.filterOn ? "note.autoloot.on" : "note.autoloot.off", kept));
        }
    }

    private void updateVisibility() {
        boolean visible = gameOnScreen();
        if (!visible && !hiddenStale) {
            hiddenStale = true;
            log("Hidden: app in front " + fgTracker.foregroundForLog());
            pick.hide();
            pvp.hide();
            detail.hide();
            mastery.hide();
            enchant.hide();
        } else if (visible && hiddenStale) {
            hiddenStale = false;
            log("Shown again (game in front)");
            pick.reshow();
        }
    }

    // ---- ScreenHost ----

    @Override
    public Context context() {
        return this;
    }

    @Override
    public void log(String m) {
        Store.log(this, m);
        Store.ocrForLog(this, m);
    }

    /**
     * One toast at a time: Android queues at most a few toasts per app and silently drops the rest, so when
     * several pets / items were read in a row the later ones never showed (2026-11-12). The newest replaces
     * the one on screen instead.
     */
    private android.widget.Toast lastToast;

    @Override
    public void notifyUser(com.factsofplay.dungeonrush.engine.T.Msg msg) {
        log(msg.en());
        final String m = msg.loc();
        main.post(() -> {
            // drawn on the overlay: Android 12+ silently drops Toasts after 3 in 20 s (see OverlayView.notice)
            if (overlay != null) { overlay.status(m); return; }
            if (lastToast != null) lastToast.cancel();
            lastToast = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT);
            lastToast.show();
        });
    }

    @Override
    public void tip(String id) {
        if (!Store.tipOnce(this, id)) return;
        final String m = com.factsofplay.dungeonrush.engine.T.t("tip." + id);
        main.post(() -> { if (overlay != null) overlay.notice(m); });
    }

    @Override
    public void runOnMain(Runnable r) {
        main.post(r);
    }

    @Override
    public void runOnWorker(Runnable r, long delayMs) {
        worker.postDelayed(r, delayMs);
    }

    /**
     * A Pick One read once waits for a second frame or a still screen (SETTLE_MS without one). The usual pace
     * (INTERVAL_MS) looks again only after 650 ms: this looks once right after the settle time instead
     * (2026-12-07, "Pick Ones take me too much time").
     */
    private final Runnable soon = () -> {
        if (running && !busy) captureOnce();
    };

    @Override
    public long ocrMs() {
        return lastOcrMs;
    }

    /**
     * A Pick One seen once is read again from the next frame as soon as the text reader is free (v236: the usual
     * pace waited for the next tick, 650 ms after the last; PP-OCR's ~400 ms a frame made "seen ... ago" 1.46 s
     * against ML Kit's 1.07 s, 2026-12-11).
     */
    private volatile boolean wantNext;
    private final Runnable soonNow = () -> {
        if (running && !busy && wantNext) {
            wantNext = false;
            captureOnce();
        }
    };

    @Override
    public void lookSoon() {
        wantNext = true;
        worker.post(soonNow);
        worker.removeCallbacks(soon);
        worker.postDelayed(soon, SETTLE_MS + 40);
    }

    /** Game in front per the tracker, or a Pick One was seen in a fresh frame since the last app switch. */
    @Override
    public boolean gameOnScreen() {
        return fgTracker == null || fgTracker.gameVisible()
                || (lastPickFrameAt > 0 && fgTracker.lastChangeAt() < lastPickFrameAt);
    }

    @Override
    public boolean hidden() {
        return hiddenStale;
    }

    @Override
    public String foregroundForLog() {
        return fgTracker == null ? "?" : fgTracker.foregroundForLog();
    }

    @Override
    public void pickFrameSeen() {
        // A Pick One in a FRESH frame means the game is on screen right now, whatever the tracker says.
        lastPickFrameAt = System.currentTimeMillis();
        if (hiddenStale) updateVisibility();
    }

    @Override
    public OverlayView overlay() {
        return overlay;
    }

    @Override
    public void onDestroy() {
        if (running) Store.log(this, "Service stopped");
        running = false;
        if (worker != null) worker.removeCallbacksAndMessages(null);
        if (display != null) display.release();
        if (reader != null) reader.close();
        if (projection != null) projection.stop();
        if (ocrHandler != null) {
            ocrHandler.removeCallbacksAndMessages(null);
            ocrHandler.post(() -> {
                Ocr o = ocr;
                ocr = null;
                if (o != null) o.close();
                GlyphBank bank = GlyphBank.current();
                if (bank.takeChanged()) Store.saveGlyphBank(this, bank.save());
                IconBank icons = IconBank.current();
                if (icons.takeChanged()) Store.saveIconBank(this, icons.save());
            });
        }
        if (ocrThread != null) ocrThread.quitSafely();
        if (overlay != null) {
            try { wm.removeView(overlay); } catch (Exception ignored) { }
        }
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }
}
