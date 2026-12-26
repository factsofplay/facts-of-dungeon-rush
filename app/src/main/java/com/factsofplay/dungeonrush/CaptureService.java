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
import com.factsofplay.dungeonrush.engine.ForgeLevelParser;
import com.factsofplay.dungeonrush.engine.FrameGate;
import com.factsofplay.dungeonrush.engine.OverlayCover;
import com.factsofplay.dungeonrush.engine.BadgeSampler;
import com.factsofplay.dungeonrush.engine.GlyphBank;
import com.factsofplay.dungeonrush.engine.GlyphLearner;
import com.factsofplay.dungeonrush.engine.IconBank;
import com.factsofplay.dungeonrush.engine.IconLearner;
import com.factsofplay.dungeonrush.engine.OcrWords;
import com.factsofplay.dungeonrush.engine.PaddleOcr;
import com.factsofplay.dungeonrush.engine.PickOneRead;
import com.factsofplay.dungeonrush.engine.PopupArea;
import com.factsofplay.dungeonrush.engine.PopupRead;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.ProfileParser;
import com.factsofplay.dungeonrush.engine.ReaderStats;
import com.factsofplay.dungeonrush.engine.ScreenNeed;
import com.factsofplay.dungeonrush.engine.Slot;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Foreground service: looks at the screen 5x per second, reads the frames that may show something new with OCR
 * (FrameGate decides) and hands each to the screen handlers (Pick One, item detail, Enchantment, Companion). Owns
 * capture, threads, the overlay window and its visibility; what happens on each screen lives in the *Screen classes.
 */
public class CaptureService extends Service implements ScreenHost {
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";
    public static final String ACTION_STOP = "stop";
    public static volatile boolean running = false;

    private static final String TAG = "FactsOfPlay";
    private static final String CHANNEL = "capture";
    /** A look is cheap (FrameGate: no model, no full copy of the frame); a popup is found sooner than at the old 650 ms. */
    private static final long LOOK_MS = 200;
    /** While a popup is still opening. */
    private static final long LOOK_SOON_MS = 80;
    /** Asking Android which app is in front costs calls into the system: not on every look. */
    private static final long VISIBILITY_MS = 650;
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
    /** The frames of the current block, for a summary line in the log. Worker thread. */
    private final ReaderStats stats = new ReaderStats();
    /** Whether a frame is read at all. Worker thread. */
    private final FrameGate gate = new FrameGate();
    /** What the gate saw and decided (engine/GateRecorder); its chunks are written on GATE_IO. */
    private com.factsofplay.dungeonrush.engine.GateRecorder gateRecorder;
    private com.factsofplay.dungeonrush.engine.GateFiles gateFiles;
    /** The service while it captures: a bug report asks it for the gate's open chunk (flushGate). */
    private static volatile CaptureService live;
    private static final java.util.concurrent.ExecutorService GATE_IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gate-record");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** The size of the frame last looked at. Worker thread. */
    private int lookW, lookH;
    /** Auto-pick: a whole read that found an idle screen keeps its frame now and then (issue #32). */
    private final com.factsofplay.dungeonrush.engine.IdleShot idleShot = new com.factsofplay.dungeonrush.engine.IdleShot();
    /** A frame to be read if no newer one comes (FrameGate.Act.WAIT); its buffer stays open until then. */
    private Image held;
    private int[] rowBuf;
    /**
     * The last read frame for the handlers, to hand out again (FrameGate.Repeat.AGAIN), the idle screen's (HOME) and
     * the screen seen before's (BACK).
     */
    private Runnable lastFrame, homeFrame, seenFrame;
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
    /** The tracker corrected by the frames that show the game. */
    private final com.factsofplay.dungeonrush.engine.GameFront front = new com.factsofplay.dungeonrush.engine.GameFront();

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
        Store.lang(this);   // a service started in a fresh process: the user's language for the overlay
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
        // the frame gate's input, the newest GateFiles.KEEP minutes, for the bug report (issue #32)
        gateFiles = new com.factsofplay.dungeonrush.engine.GateFiles(Store.gateDir(this), GATE_IO);
        gateRecorder = new com.factsofplay.dungeonrush.engine.GateRecorder(gateFiles, System::currentTimeMillis, Share.appVersion(this));
        gate.record(gateRecorder);
        live = this;
        // issue #32: a frame that shows a Pick One of a learned layout is read at once, even while it still moves
        gate.pickOnes(() -> {
            Ocr o = ocr;
            return o != null && lookW > 0 && o.pick.match(thinView, lookW, lookH) != null;
        });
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

        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);   // one may be held
        display = projection.createVirtualDisplay("factsofplay", width, height, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, worker);
        ocrThread = new HandlerThread("ocr");
        ocrThread.start();
        ocrHandler = new Handler(ocrThread.getLooper());
        final Context ctx = this;
        ocrHandler.post(this::openOcr);

        watchThermal();
        fgTracker = new ForegroundTracker(this);
        ExitLog.logNew(this);
        ExitLog.dropBenchFiles(this);
        Store.log(this, "Service started (" + width + "x" + height + ")");
        addOverlay();
        running = true;
        worker.postDelayed(tick, 800);
        worker.postDelayed(flushTick, com.factsofplay.dungeonrush.engine.PendingWrites.FLUSH_MS);
        return START_NOT_STICKY;
    }

    /** The phone hot (thermal status ThermalBrake.THRESHOLD or higher): fewer looks and reads, said on the overlay. Worker thread. */
    private final com.factsofplay.dungeonrush.engine.ThermalBrake brake = new com.factsofplay.dungeonrush.engine.ThermalBrake();
    private Object thermalListener;

    /** Android tells the thermal status at once and on each change (API 29+); older phones have no brake. */
    private void watchThermal() {
        if (Build.VERSION.SDK_INT < 29) return;
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null) return;
        android.os.PowerManager.OnThermalStatusChangedListener l = s -> worker.post(() -> onThermal(s));
        thermalListener = l;
        pm.addThermalStatusListener(l);
    }

    private void onThermal(int status) {
        Boolean on = brake.status(status, android.os.SystemClock.elapsedRealtime());
        if (on != null) brakeChanged(on);
        worker.removeCallbacks(brakeCheck);
        long in = brake.offIn(android.os.SystemClock.elapsedRealtime());
        if (in >= 0) worker.postDelayed(brakeCheck, in);
    }

    /** The status stayed below the threshold long enough (ThermalBrake.OFF_AFTER_MS): the brake goes off. */
    private final Runnable brakeCheck = () -> {
        Boolean on = brake.check(android.os.SystemClock.elapsedRealtime());
        if (on != null) brakeChanged(on);
    };

    private void brakeChanged(boolean on) {
        gate.brake(brake.readGapMs());
        Store.log(this, brake.line(LOOK_MS));
        notifyUser(com.factsofplay.dungeonrush.engine.T.m(on ? "note.thermal.slow" : "note.thermal.normal"));
    }

    private void startAsForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, com.factsofplay.dungeonrush.engine.T.t("notif.channel"), NotificationManager.IMPORTANCE_LOW));
        }
        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent pStop = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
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
            overlay.logSink = this::journalLog;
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
            worker.postDelayed(this, brake.lookMs(LOOK_MS));
        }
    };

    /**
     * While another app is in front, a frame is read only this often (2026-12-12, the phone heating up: v235 read
     * WhatsApp every 650 ms). Not never: the game seen on a frame (a Pick One) shows it again when the foreground
     * tracker is wrong (gameOnScreen).
     */
    private static final long HIDDEN_INTERVAL_MS = 3000;
    private long hiddenReadAt;

    private long visibilityAt;

    private void captureOnce() {
        Image img = null;
        try {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - visibilityAt >= VISIBILITY_MS) {
                visibilityAt = now;
                updateVisibility();
            }
            img = reader.acquireLatestImage();
            if (img != null) stats.mirror.frame(System.nanoTime() - img.getTimestamp());
            else stats.mirror.none();
            if (img != null && hiddenStale) {
                if (now - hiddenReadAt < HIDDEN_INTERVAL_MS) return;   // the frame is let go (closed below)
                hiddenReadAt = now;
            }
            if (img == null) {
                long quiet = System.currentTimeMillis() - lastFrameAt;
                // the change that was still going on (or waiting for its turn) ended with the frame held
                if (held != null && quiet >= LOOK_SOON_MS) {
                    FrameGate.Act act = gate.settled(now);
                    img = held;
                    held = null;
                    if (act == FrameGate.Act.READ) read(img);
                    else unread(act, now, img);   // auto-pick: taken for the battle screen (issue #26)
                    return;
                }
                // Screen is still: the last frame we saw is final.
                if (quiet > SETTLE_MS) still();
                return;
            }
            lastFrameAt = System.currentTimeMillis();
            release();
            if (ocr == null) return;   // the text reader is still loading
            long cpu = android.os.Debug.threadCpuTimeNanos();
            thin(img);
            OverlayView drawn = overlay;
            boolean[] covered = drawn == null ? null : drawn.cover.at(now);
            // another size: the screen turned, the overlay is not drawn anew yet
            lookCover = covered != null && covered.length == OverlayCover.cells(img.getWidth()) * OverlayCover.cells(img.getHeight()) ? covered : null;
            gate.cover(lookCover);
            // issue #26: while auto-pick taps the Pick Ones, the battle screen is not read (the owner's choice, 20.12.2026)
            gate.autoPick(Store.autoPick(this) && TapService.instance != null);
            // the recording keeps no picture of another app's screen
            gateRecorder.foreign(hiddenStale);
            // behind another app a look comes only every HIDDEN_INTERVAL_MS: nothing to wait for
            FrameGate.Act act = gate.look(now, eager || hiddenStale, pvp.fightExpected());
            stats.looked(android.os.Debug.threadCpuTimeNanos() - cpu);
            stats.heldBack(gate.heldBack());
            if (gate.picturesLeftUnread()) stats.cards.leftUnread(now);
            eager = false;
            switch (act) {
                case READ:
                    read(img);
                    break;
                case BACK:
                    stats.back();
                    forgePopupSeen = maxItemSeen = pickUp = false;
                    lastFrame = seenFrame;
                    ocrHandler.post(() -> { Ocr o = ocr; if (o != null) o.back(com.factsofplay.dungeonrush.engine.Tracker.SEEN); });
                    handedKept = KEPT_SEEN;
                    journalLog(shownLog.frame("kept screen seen before", "frame gate BACK"));
                    again(now, img);
                    break;
                case WAIT:
                    held = img;
                    img = null;
                    // while the thermal brake is on the next regular look takes it
                    if (gate.moving() && brake.quickLook()) {
                        worker.removeCallbacks(soon);
                        worker.postDelayed(soon, LOOK_SOON_MS);
                    }
                    // fall through: an idle screen's lines still count
                default:
                    unread(act, now, img != null ? img : held);
            }
            noteBlock();
        } catch (Exception e) {
            busy = false;
            gate.reset();
            Log.w(TAG, "capture", e);
        } finally {
            if (img != null) img.close();
        }
    }

    /** A frame looked at and not read (SKIP, WAIT, HOME): the kept lines stand for it. */
    private void unread(FrameGate.Act act, long now, Image live) {
        stats.unread(act == FrameGate.Act.HOME, gate.autoPickWhy(), gate.autoPickOff());
        if (act == FrameGate.Act.HOME) {
            String auto = gate.autoPickSkipped();
            forgePopupSeen = maxItemSeen = pickUp = false;
            lastFrame = homeFrame;
            ocrHandler.post(() -> { Ocr o = ocr; if (o != null) o.back(com.factsofplay.dungeonrush.engine.Tracker.HOME); });
            handedKept = KEPT_HOME;
            journalLog(shownLog.frame("kept idle screen", auto == null ? "frame gate HOME" : "frame gate HOME, auto-pick: " + auto));
        }
        again(now, live);
    }

    private void release() {
        if (held != null) held.close();
        held = null;
    }

    /** Every few rows of the frame into the gate, straight from the image's buffer. */
    private void thin(Image img) {
        Image.Plane plane = img.getPlanes()[0];
        int w = img.getWidth(), h = img.getHeight(), stride = plane.getRowStride() / 4;
        java.nio.IntBuffer px = plane.getBuffer().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
        if (rowBuf == null || rowBuf.length < w) rowBuf = new int[w];
        lookW = w;
        lookH = h;
        gate.size(w, h);
        for (int y = 0; y < h; y += FrameGate.rowStep()) {
            px.position(y * stride);
            px.get(rowBuf, 0, w);
            gate.row(y, rowBuf, 0);
        }
    }

    /**
     * A frame that was not read: what the handlers get for it (FrameGate.repeat).
     * @param live the frame looked at (still open), for a screenshot a handler asks for (keepFrame); may be null
     */
    private void again(long now, Image live) {
        switch (gate.repeat(now)) {
            case AGAIN:
                if (lastFrame != null) {
                    long cpu = android.os.Debug.threadCpuTimeNanos();
                    handedFrom = handedKept != null ? handedKept : "the last read frame again";
                    try {
                        lastFrame.run();
                    } finally {
                        handedFrom = READ_FRAME;
                    }
                    stats.handled(android.os.Debug.threadCpuTimeNanos() - cpu);
                    if (keepWhy != null && live != null) keepLive(live);
                }
                break;
            case STILL:
                // the tracker of the foreground app is corrected by a Pick One on a fresh frame (pickFrameSeen)
                if (pickUp) pickFrameSeen();
                still();
                break;
            default:
        }
    }

    /**
     * The frame gate's thinned copy of the frame about to be read, as ARGB (the image's buffer holds RGBA bytes, read
     * as native-order ints: R in the low byte), and what the overlay covered on that look; for PickOneRead.match.
     */
    private final PickOneRead.Thin thinView = new PickOneRead.Thin() {
        @Override
        public int argb(int x, int y) {
            int v = gate.thinned(x, y);
            return (v & 0xFF00FF00) | (v & 0xFF) << 16 | (v >> 16 & 0xFF);
        }

        @Override
        public boolean covered(int x, int y) {
            boolean[] c = lookCover;
            if (c == null) return false;
            int i = OverlayCover.cell(x, y, width);
            return i >= 0 && i < c.length && c[i];
        }
    };

    /** What each tile of the last Pick One read covers (CardChange.areas), for the log. Worker thread. */
    private int[] cardAreas;

    /** The last frame read shows a Pick One. */
    private boolean pickUp;

    private void still() {
        pick.onStill();
        detail.onStill();
        enchant.onStill();
        pet.onStill();
        pvp.onStill();
        own.onStill();
        ownItem.onStill();
    }

    /** Reads the frame on the OCR thread; onText hands it to the handlers and ends with readDone. */
    private void read(Image img) {
        final long takenAt = System.currentTimeMillis();
        long cpu = android.os.Debug.threadCpuTimeNanos();
        Bitmap bmp = toBitmap(img);
        stats.bitmap(android.os.Debug.threadCpuTimeNanos() - cpu);
        boolean[] ignored = gate.ignored();
        final String why = gate.reason();
        readWhy = why;
        if (why.startsWith("card changed")) {
            long up = android.os.SystemClock.uptimeMillis();
            stats.cards.read(up, cardAreas, gate.changedTiles());
            // issue #23: a card change after the verdict, before the app's tap: the frame and its changed tiles, now and then
            String shot = stats.cards.shotWhy(up, cardAreas, gate.changedTiles(), lookCover, com.factsofplay.dungeonrush.engine.FrameDiff.TILE, bmp.getWidth());
            if (shot != null && keepShot(bmp, shot)) stats.cards.shotKept(up);
        }
        stats.homeOff(gate.homeOffTiles(), gate.tilesAcross());
        // a Pick One of a learned layout: its cards alone are read (issue #26); every AUDIT_EVERY-th both ways
        Ocr ready = ocr;
        final PickOneRead.Layout layout = ready == null ? null : ready.pick.match(thinView, bmp.getWidth(), bmp.getHeight());
        final boolean fresh = !pickUp;
        final boolean auditDue = layout != null && stats.picks.auditDue(fresh);
        final boolean[] cover = lookCover;
        // an item or pet popup over an opponent's profile just read: the popup alone is read (issue #37); the safety
        // read stays whole
        final PopupArea popupArea = layout != null || ready == null || ready.popup.off() != null || why.startsWith("safety") ? null
                : gate.popupOverSeen();
        busy = true;
        boolean posted = ocrHandler.post(() -> {
            boolean handed = false;
            try {
                Ocr o = ocr;
                if (o == null) return;   // still loading, or failed to load (logged)
                final long ocrStart = android.os.SystemClock.uptimeMillis();
                PaddleOcr.Result r;
                PickOneRead.Outcome po = null;
                PopupRead.Outcome pu = null;
                boolean popupAudit = false;
                long cardsDone = ocrStart;
                try {
                    if (layout != null) {
                        po = o.readPick(bmp, layout, cover);
                        cardsDone = android.os.SystemClock.uptimeMillis();
                    } else if (popupArea != null) {
                        popupAudit = o.popup.auditDue();
                        try {
                            pu = o.readPopup(bmp, popupArea);
                        } catch (Exception e) {
                            // not tried again on every popup: this frame and the run's other popups are read whole
                            o.popup.failed(e);
                            Store.log(this, "Popup read off for the rest of this run: " + e);
                        }
                        cardsDone = android.os.SystemClock.uptimeMillis();
                    }
                    // after a card read the frame is read as a whole, not in the frame gate's parts: the Tracker's
                    // lines beyond the cards are of a frame before this one
                    if (pu != null && pu.fallback == null && !popupAudit) r = pu.result;
                    else if (popupArea != null && (pu == null || pu.ran)) r = o.read(bmp, null);
                    else if (po == null) r = o.read(bmp, ignored);
                    else if (po.fallback == null && !auditDue) r = po.result;
                    else r = o.read(bmp, null);
                } catch (Throwable e) {
                    Log.w(TAG, "ocr", e);
                    o.reset();   // the next frame is read as a whole
                    logOnceAMinute("Text reader failed on a frame: " + e);
                    return;
                }
                final long end = android.os.SystemClock.uptimeMillis();
                lastOcrMs = end - ocrStart;
                final boolean cardsOnly = po != null && r == po.result;
                final boolean audited = auditDue && po != null && po.fallback == null;
                final boolean popupOnly = pu != null && r == pu.result;
                // the frame's lines for the handlers
                final List<PaddleOcr.Line> lines = popupOnly ? pu.lines : r.lines;
                List<PickParser.Box> boxes = cardsOnly ? po.boxes : OcrWords.boxes(lines);
                if (cardsOnly) {
                    if (!po.leftKnown) o.learnPick(r.lines, po.kept, bmp.getWidth(), bmp.getHeight(), false, cover);
                } else if (!popupOnly) o.learnPick(r.lines, null, bmp.getWidth(), bmp.getHeight(), true, cover);
                if (pu != null) notePopup(o, pu, popupAudit && pu.fallback == null ? r : null, bmp, cardsDone - ocrStart);
                String diff = null;
                boolean shotKept = false;
                if (audited) {
                    diff = o.pick.audit(po.boxes, boxes);
                    if (!diff.isEmpty()) shotKept = keepShot(bmp, "Pick One audit: cards read alone / whole read differ: " + diff);
                }
                pickReadClass = PickOneRead.readClass(po, audited, r);
                final PickOneRead.Outcome read = po;
                final String auditDiff = diff;
                final String cardReadOff = audited ? o.pick.off() : null;
                final boolean auditShot = shotKept;
                // the reading handed on, and the card read before it, each with its own time
                final long readMs = cardsOnly || popupOnly ? end - ocrStart : end - cardsDone, cardMs = cardsDone - ocrStart;
                final boolean partsAsked = po == null && (popupArea == null || pu != null && !pu.ran) && ignored != null;
                worker.post(() -> {
                    noteOcr(r, readMs, why, partsAsked);
                    if (read != null) {
                        stats.cardRead(cardMs);
                        stats.picks.read(read);
                        stats.picks.spent(fresh, read);
                    }
                    if (auditDiff != null) {
                        stats.picks.audit(auditDiff);
                        Store.log(this, "Pick One audit: " + (auditDiff.isEmpty() ? "the cards read alone agree with the whole read"
                                : "the cards read alone differ from the whole read (card read / whole read): " + auditDiff)
                                + (read.leftKnown ? " (left card known, not read)" : " (both cards read)")
                                + (auditDiff.isEmpty() ? "" : auditShot ? "; the frame is kept in the journal" : "; the frame is not kept (kept frames are rate-limited)"));
                        if (!auditDiff.isEmpty() && PickOneRead.AUDIT_EVERY > 1) {
                            String off = cardReadOff;
                            Store.log(this, off != null ? "Pick One card read off for the rest of this run (" + off + "): the learned layouts and"
                                    + " left cards are forgotten, every Pick One is read whole until the service starts again"
                                    : "Pick One card read stays on: the levels differ, but the card read's levels fit their main stats");
                        }
                    }
                });
                learnGlyphs(r, bmp);
                onText(cardsOnly ? po.text() : OcrWords.text(lines), boxes, bmp, takenAt);
                handed = true;
            } catch (Throwable e) {
                Log.w(TAG, "frame", e);
                logOnceAMinute("A frame could not be handled: " + e);
            } finally {
                bmp.recycle();
                if (!handed) worker.post(() -> {
                    gate.reset();   // nothing is known of this frame: the next one is read whole
                    busy = false;
                });
            }
        });
        if (!posted) busy = false;
    }

    /**
     * A popup read (OCR thread), for the "Text reader" line; an audited one is compared with the frame's whole read.
     *
     * @param whole the frame's whole read when both stand to be compared; null: no audit
     */
    private void notePopup(Ocr o, PopupRead.Outcome pu, PaddleOcr.Result whole, Bitmap bmp, long ms) {
        final String diff = whole == null ? null : o.popup.audit(pu.lines, whole.lines);
        if (diff != null && !diff.isEmpty()) {
            boolean shot = keepShot(bmp, "Popup audit: the popup read alone / whole read differ: " + diff);
            Store.log(this, "Popup read off for the rest of this run: the popup read alone differs from the whole read (popup read / whole read): " + diff
                    + (shot ? "; the frame is kept in the journal" : "; the frame is not kept (kept frames are rate-limited)"));
        }
        worker.post(() -> {
            stats.popups.read(pu, ms);
            if (diff != null) stats.popups.audit(diff);
        });
    }

    /** The handlers had the frame just read (worker thread). */
    /**
     * @param remember the handlers make the same of these lines again (FrameGate.done)
     * @param forgetSeen the frame was no opponent's profile nor a popup over one (FrameGate.forgetSeen)
     * @param shot the frame at half size, kept in the journal with a popup auto-pick missed; null: none
     */
    private void readDone(FrameGate.Need need, int[][] focus, int[] level, boolean remember, boolean forgetSeen, boolean[] pictures,
                          Bitmap shot, Runnable frame) {
        lastFrame = frame;
        handedKept = null;
        journalLog(shownLog.frame("read, " + need.name().toLowerCase(java.util.Locale.US), readWhy));
        if (FrameGate.AUTO_CHECK.equals(readWhy)) stats.autoPickCheck(need != FrameGate.Need.IDLE);
        // a screen the app reads where the battle screen was expected: a popup taken for it (issue #26), with its frame
        String miss = gate.autoPickMiss(need, pickUp);
        if (miss != null) {
            log(miss);
            if (shot != null) Store.saveKeptShot(this, shot, miss);
        }
        // issue #32: what the whole reads that found an idle screen in auto-pick were, one frame in 5 minutes at most
        String idle = shot == null || miss != null ? null : idleShot.why(android.os.SystemClock.uptimeMillis(),
                Store.autoPick(this) && TapService.instance != null, need, gate.ignored() == null, readWhy);
        if (idle != null) Store.saveKeptShot(this, shot, idle);
        boolean home = gate.done(need, focus, level, remember, pictures);
        if (forgetSeen) gate.forgetSeen();
        if (home) {
            homeFrame = frame;
            ocrHandler.post(() -> { Ocr o = ocr; if (o != null) o.keep(com.factsofplay.dungeonrush.engine.Tracker.HOME); });
        }
        if (gate.seenKept()) {
            seenFrame = frame;
            ocrHandler.post(() -> { Ocr o = ocr; if (o != null) o.keep(com.factsofplay.dungeonrush.engine.Tracker.SEEN); });
        }
        busy = false;
        // a Pick One seen once: the next frame now (lookSoon)
        if (wantNext) worker.post(soonNow);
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
            worker.post(this::startBlock);
            logThermalSetup();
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

    // the current block of frames: from when, the app's CPU time then, battery current samples
    private long blockWall, blockCpu, currentSum;
    private int currentN;

    private void startBlock() {
        stats.clear();
        temperaturesAsked = false;
        blockWall = android.os.SystemClock.elapsedRealtime();
        blockCpu = android.os.Process.getElapsedCpuTime();
        currentSum = 0;
        currentN = 0;
        currentAt = 0;
    }

    private long failLoggedAt;

    /** Failures on the OCR thread: logged at most once a minute (the next frame is tried as usual). */
    private void logOnceAMinute(String line) {
        long now = System.currentTimeMillis();
        if (now - failLoggedAt < 60_000) return;
        failLoggedAt = now;
        Store.log(this, line);
    }

    private long currentAt;

    private void noteOcr(PaddleOcr.Result r, long ms, String why, boolean partsAsked) {
        stats.read(r, ms, why, partsAsked);
        noteBlock();
    }

    /**
     * Every ReaderStats.BLOCK_MS a log line: the frames skipped and read, the reading times, the app's CPU time (all
     * its threads) and the battery. While the screen stands still no frame comes and the block goes on.
     */
    private void noteBlock() {
        if (blockWall == 0) return;   // the text reader is not loaded yet
        android.os.BatteryManager bm = (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
        long now = android.os.SystemClock.elapsedRealtime();
        if (bm != null && now - currentAt >= 700) {   // as often as before: once a frame, then 650 ms apart
            currentAt = now;
            long ua = bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (ua != Long.MIN_VALUE && ua != Integer.MIN_VALUE) {
                currentSum += ua;
                currentN++;
            }
        }
        if (now - blockWall >= ReaderStats.BLOCK_MS - TEMPERATURES_AHEAD_MS && !temperaturesAsked) {
            temperaturesAsked = true;
            askTemperatures();
        }
        if (now - blockWall < ReaderStats.BLOCK_MS) return;
        long cpuMs = android.os.Process.getElapsedCpuTime() - blockCpu;
        String t = temperatures;
        temperatures = null;
        stats.signature(gate.signatureTiles(), gate.signatureRestarts(), gate.signatureRejects());
        Store.log(this, stats.line((now - blockWall) / 1000.0, cpuMs) + brake.part(now, now - blockWall) + battery(bm) + (t == null ? "" : "; temperatures: " + t) + threads());
        startBlock();
    }

    // ---- the temperatures of dumpsys thermalservice, when DUMP was granted over adb (issue #23) ----
    /** Asked this long before a block ends, so that the dump (taken off this thread) is there for its line. */
    private static final long TEMPERATURES_AHEAD_MS = 5000;
    /** A dumpsys that takes longer is stopped: the line goes without temperatures. */
    private static final long DUMPSYS_TIMEOUT_MS = 2000;
    private boolean temperaturesAsked;
    /** The last dump's temperatures for the next line ("CPU 52.1 °C ..., dumpsys 80 ms"), null: none. */
    private volatile String temperatures;
    private volatile boolean dumpRunning;
    /** Why there were none was logged (once a run of the service). */
    private volatile boolean temperaturesWhyLogged;

    private boolean dumpGranted() {
        return checkSelfPermission(android.Manifest.permission.DUMP) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** At the service's start: whether the temperatures can be read, and this phone's thermal headroom thresholds. */
    private void logThermalSetup() {
        if (!dumpGranted()) Store.log(this, "Temperatures: DUMP not granted");
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) Store.log(this, "Thermal headroom thresholds (headroom where each thermal status begins): "
                        + com.factsofplay.dungeonrush.engine.ThermalDump.thresholds(pm.getThermalHeadroomThresholds()));
            } catch (Exception e) {
                Store.log(this, "Thermal headroom thresholds: " + e);
            }
        }
    }

    /** Runs dumpsys thermalservice on its own thread; its temperatures go into the next "Text reader" line. */
    private void askTemperatures() {
        if (dumpRunning || !dumpGranted()) return;
        dumpRunning = true;
        new Thread(() -> {
            try {
                java.io.File out = new java.io.File(getCacheDir(), "thermalservice.txt");
                long t0 = android.os.SystemClock.elapsedRealtime();
                // to a file: a pipe that fills up would stop dumpsys before the timeout could tell
                Process p = new ProcessBuilder("dumpsys", "thermalservice").redirectErrorStream(true).redirectOutput(out).start();
                if (!p.waitFor(DUMPSYS_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    p.destroy();
                    noTemperatures("dumpsys thermalservice took over " + DUMPSYS_TIMEOUT_MS + " ms");
                    return;
                }
                long ms = android.os.SystemClock.elapsedRealtime() - t0;
                String dump = new String(java.nio.file.Files.readAllBytes(out.toPath()), java.nio.charset.StandardCharsets.UTF_8);
                out.delete();
                String t = com.factsofplay.dungeonrush.engine.ThermalDump.temperatures(dump);
                if (t == null) noTemperatures(com.factsofplay.dungeonrush.engine.ThermalDump.whyNone(dump));
                else temperatures = t + ", dumpsys " + ms + " ms";
            } catch (Exception e) {
                noTemperatures("dumpsys thermalservice failed: " + e);
            } finally {
                dumpRunning = false;
            }
        }, "thermal-dump").start();
    }

    private void noTemperatures(String why) {
        if (temperaturesWhyLogged) return;
        temperaturesWhyLogged = true;
        Store.log(this, "Temperatures: none, " + why);
    }

    private final com.factsofplay.dungeonrush.engine.ThreadCpu threadCpu = new com.factsofplay.dungeonrush.engine.ThreadCpu();

    /** "; CPU by thread: ocr-read 21.3 s, ocr 10.2 s, ..." since the last block (issue #13), "" when /proc cannot be read. */
    private String threads() {
        try {
            java.util.Map<Integer, String> stats = new java.util.HashMap<>();
            java.io.File[] tasks = new java.io.File("/proc/self/task").listFiles();
            if (tasks == null) return "";
            for (java.io.File t : tasks) {
                try {
                    byte[] b = java.nio.file.Files.readAllBytes(new java.io.File(t, "stat").toPath());
                    stats.put(Integer.parseInt(t.getName()), new String(b, java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                    // the thread ended meanwhile
                }
            }
            long hz = android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK);
            // the top 8, and the gate recorder, the preferences writer, the drawing thread and main however little they took
            String mainStat = stats.get(android.os.Process.myPid());
            String[] always = java.util.Arrays.copyOf(com.factsofplay.dungeonrush.engine.ThreadCpu.ALWAYS, com.factsofplay.dungeonrush.engine.ThreadCpu.ALWAYS.length + 1);
            always[always.length - 1] = mainStat == null ? null : com.factsofplay.dungeonrush.engine.ThreadCpu.groupOf(mainStat);
            String s = threadCpu.since(stats, hz > 0 ? hz : 100, 8, always);
            return s.isEmpty() ? "" : "; CPU by thread: " + s;
        } catch (Exception e) {
            return "";
        }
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
        return b.toString();
    }

    /** One frame's text: the parsers' words and the pixel readers, then the screen handlers on the worker thread. */
    private void onText(String text, List<PickParser.Box> words, Bitmap bmp, long takenAt) {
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
        // half size, saved only if a reading of this frame fails, now or when it is handed out again (Store.endFrame)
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
        final int screenH = bmp.getHeight();
        worker.post(() -> {
            long cpu = android.os.Debug.threadCpuTimeNanos();
            FrameGate.Need need = FrameGate.Need.IDLE;
            int[][] focus = null;
            int[] level = null;
            boolean[] pictures = null;
            boolean remember = false, forgetSeen = true;
            try {
                toHandlers(boxes, ev, cards, popup, profFail, autoLoot, autoLootFail, badges, profile, screenW, pic, frameShot, false);
                need = needOf(boxes, popup, autoLoot == null && !autoLootFail.isEmpty(), screenW, screenH);
                // an opponent's profile without a popup: the same lines give the same panel again (issue #23)
                remember = need == FrameGate.Need.SCREEN && pvp.bareProfile(boxes);
                // anything but that profile or a popup over it (the list, the next opponent's profile): it may not come back
                forgetSeen = !pvp.onProfile(boxes);
                // a game screen on this frame: the game is in front, whatever the tracker says (issue #12)
                if (front.frame(pickUp, need, takenAt) && hiddenStale) updateVisibility();
                if (pickUp) {
                    focus = ScreenNeed.cards(boxes, screenW, screenH);
                    cardAreas = com.factsofplay.dungeonrush.engine.CardChange.areas(boxes, focus, screenW, screenH, com.factsofplay.dungeonrush.engine.FrameDiff.TILE);
                    // issue #26: after the verdict a change in the item icons alone asks for no read
                    pictures = com.factsofplay.dungeonrush.engine.CardChange.pictures(cardAreas);
                }
                else if (need == FrameGate.Need.IDLE) level = ForgeLevelParser.levelBox(boxes, screenW);
            } finally {
                readDone(need, focus, level, remember, forgetSeen, pictures, frameShot, () -> toHandlers(boxes, ev, cards, popup, profFail, autoLoot, autoLootFail, badges, profile,
                        screenW, pic, frameShot, true));
                stats.handled(android.os.Debug.threadCpuTimeNanos() - cpu);
            }
        });
    }

    /** What the screen just handled asks of the next frames. */
    private FrameGate.Need needOf(List<PickParser.Box> boxes, BadgeSampler.Pixels popup, boolean autoLootUnread, int screenW, int screenH) {
        pickUp = PickParser.parse(boxes) != null;
        if (autoLootUnread || (pickUp ? pick.wantsFrames() : pvp.wantsFrames())) return FrameGate.Need.EVERY;
        com.factsofplay.dungeonrush.engine.DetailParser.pixels = popup;
        try {
            return ScreenNeed.of(boxes, screenW, screenH);
        } finally {
            com.factsofplay.dungeonrush.engine.DetailParser.pixels = null;
        }
    }

    /**
     * A read frame to the screen handlers (worker thread).
     * @param again the same frame once more, for one that looked the same and was not read
     */
    private void toHandlers(List<PickParser.Box> boxes, com.factsofplay.dungeonrush.engine.Evidence.Frame ev, BadgeSampler.Pixels cards,
                            BadgeSampler.Pixels popup, String profFail, com.factsofplay.dungeonrush.engine.AutoLootParser.Result autoLoot,
                            String autoLootFail, Map<Slot, EnchantParser.Badge> badges, ProfileParser.Profile profile, int screenW,
                            float[] pic, Bitmap frameShot, boolean again) {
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
                // a copy: PvpScreen fills the profile it gets from earlier frames
                handle(boxes, badges, profile == null ? null : profile.copy(), screenW, pic, again);
            }
            long failed = Store.endFrame(this);
            if (failed > 0) Store.saveFailShot(this, failed, frameShot);
            // a handler asked for this frame (keepFrame); a frame handed out again is kept from the live one (again)
            if (keepWhy != null && !again) {
                Store.saveKeptShot(this, frameShot, keepWhy);
                keepWhy = null;
            }
        } finally {
            com.factsofplay.dungeonrush.engine.DetailParser.pixels = null;
            com.factsofplay.dungeonrush.engine.OtherItemParser.pixels = null;
            com.factsofplay.dungeonrush.engine.Evidence.use(null);
        }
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
                        ProfileParser.Profile profile, int screenW, float[] picture, boolean again) {
        enchantSeen = false;
        try {
            handleScreens(boxes, badges, profile, screenW, picture, again);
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

    /** The forge level and the popups whose values go into the settings. */
    private void forgeAndMasteryPopups(List<PickParser.Box> boxes, int screenW) {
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
    }

    private void handleScreens(List<PickParser.Box> boxes, Map<Slot, EnchantParser.Badge> badges,
                               ProfileParser.Profile profile, int screenW, float[] picture, boolean again) {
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
            // not from lines handed out again: the battle screen's, kept from before a popup, may show the forge level
            // of before it
            if (!again) forgeAndMasteryPopups(boxes, screenW);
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
    /** The Auto Loot popup was on the last frame (one notice per opening, and again when the kept rarities change). */
    private boolean autoLootOpen, autoLootNoticed;
    private boolean autoLootFailPending;
    /** What the last notice of this opening said (kept rarities and Filter). */
    private String autoLootNoticedState = "";

    /**
     * The Auto Loot popup: the rarities the user keeps (and the sub stat Filter switch) go to the drop model, so the
     * look-ahead knows what can still come to Pick One. One notice each time the popup opens, read or not
     * (2026-11-30, the user: the popup was opened and nothing said whether it was read), and a new one each time what the user
     * keeps changes while it is open (2026-12-10, report 0805: the user ticked rarities on and off, each change was read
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
            // written now, not up to PendingWrites.FLUSH_MS later: an update or the system may stop the app while
            // the game is not in front, without onDestroy
            if (running) flushCounted();
            pick.hide();
            pvp.hide("the game left the front: " + fgTracker.foregroundForLog());
            detail.hide();
            mastery.hide();
            enchant.hide();
        } else if (visible && hiddenStale) {
            hiddenStale = false;
            gate.reset();   // the handlers let go of everything when it was hidden: the next frame is read whole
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
     * A Pick One read once waits for a second frame or a still screen (SETTLE_MS without one): this looks once right
     * after the settle time (2026-12-07, "Pick Ones take me too much time"). Also the quick look while a popup opens.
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
    /** The next look is for that second frame: no waiting in the gate. Worker thread. */
    private boolean eager;
    private final Runnable soonNow = () -> {
        if (running && !busy && wantNext) {
            wantNext = false;
            eager = true;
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
        return fgTracker == null || front.onScreen(fgTracker.gameVisible(), fgTracker.lastChangeAt());
    }

    @Override
    public boolean hidden() {
        return hiddenStale;
    }

    @Override
    public String handedFrom() {
        return handedFrom;
    }

    @Override
    public void keepFrame(String why) {
        keepWhy = why;
    }

    // ---- what the overlay shows and what the frame gate made of the frames, for the journal (issue #20) ----
    static final String READ_FRAME = "a read frame";
    /** Worker thread: where the lines being handled come from (ScreenHost.handedFrom). */
    private String handedFrom = READ_FRAME;
    static final String KEPT_HOME = "the kept idle screen's lines (frame gate HOME)",
            KEPT_SEEN = "the kept screen's lines, seen before (frame gate BACK)";
    /** Where the last frames handed out came from until the next read: KEPT_HOME, KEPT_SEEN, or null (a read frame). */
    private String handedKept;
    /** What the overlay covered on the last look (FrameGate.cover), for the log. Worker thread. */
    private boolean[] lookCover;
    /** How the last read frame was read (PickOneRead.readClass), for the journal's pick record. */
    private volatile String pickReadClass = "";

    @Override
    public String pickRead() {
        return pickReadClass;
    }

    /** The frame gate's reason for the read in progress. */
    private String readWhy = "";
    /** A screenshot a handler asked for (keepFrame), taken after its frame; null: none. */
    private volatile String keepWhy;
    private final com.factsofplay.dungeonrush.engine.OverlayLog shownLog = new com.factsofplay.dungeonrush.engine.OverlayLog();

    /** A line for the report's journal only (the app's log panel keeps its short cap). */
    void journalLog(String line) {
        if (line != null) Store.journal(this).log(line);
    }

    /** A frame about to be read, half size, into the journal with why; false when the journal's limits left it out. */
    private boolean keepShot(Bitmap bmp, String why) {
        try {
            Bitmap half = Bitmap.createScaledBitmap(bmp, bmp.getWidth() / 2, bmp.getHeight() / 2, true);
            boolean kept = Store.saveKeptShot(this, half, why);
            half.recycle();
            return kept;
        } catch (Exception e) {
            Log.w(TAG, "keep shot", e);
            return false;
        }
    }

    @Override
    public void fightsRun(long cpuNanos) {
        stats.fights(cpuNanos);
    }

    @Override
    public void pickKept(long cpuNanos) {
        stats.kept(cpuNanos);
    }

    /** The large texts that wait (Store.flush) are written every PendingWrites.FLUSH_MS. Worker thread. */
    private final Runnable flushTick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            flushCounted();
            worker.postDelayed(this, com.factsofplay.dungeonrush.engine.PendingWrites.FLUSH_MS);
        }
    };

    /**
     * Store.flush on Store's flush thread, with its CPU and wall time there in the stats (a slow sync to disk shows in
     * the wall time); the stats are updated on the worker thread, which keeps them.
     */
    private void flushCounted() {
        Handler w = worker;
        android.content.Context app = getApplicationContext();
        Store.onFlushThread(this, () -> {
            long cpu = android.os.Debug.threadCpuTimeNanos(), wall = System.nanoTime();
            int n = Store.flush(app);
            long cpuNanos = android.os.Debug.threadCpuTimeNanos() - cpu, wallNanos = System.nanoTime() - wall;
            if (n > 0 && w != null) w.post(() -> stats.saved(n, cpuNanos, wallNanos));
        });
    }

    /** The frame looked at, half size, for keepFrame. */
    private void keepLive(Image live) {
        String why = keepWhy;
        keepWhy = null;
        try {
            Bitmap full = toBitmap(live);
            Bitmap half = Bitmap.createScaledBitmap(full, full.getWidth() / 2, full.getHeight() / 2, true);
            full.recycle();
            Store.saveKeptShot(this, half, why);
            half.recycle();
        } catch (Exception e) {
            Log.w(TAG, "keep frame", e);
        }
    }

    @Override
    public String foregroundForLog() {
        return fgTracker == null ? "?" : fgTracker.foregroundForLog();
    }

    @Override
    public void pickSeen() {
        stats.cards.seen(android.os.SystemClock.uptimeMillis());
        stats.picks.pick();
        gate.verdict(false);
    }

    @Override
    public void pickVerdict() {
        stats.cards.verdict(android.os.SystemClock.uptimeMillis());
        gate.verdict(true);
    }

    @Override
    public void pickSecondReading(boolean differed) {
        stats.picks.second(differed);
    }

    /**
     * The gate's open chunk written now, for a bug report made while the service runs (any thread but the worker's);
     * false when it is not running or the write took longer than timeoutMs.
     */
    static boolean flushGate(long timeoutMs) {
        CaptureService s = live;
        if (s == null || s.worker == null || s.gateFiles == null || s.gateRecorder == null) return false;
        Handler w = s.worker;
        return s.gateFiles.flush(s.gateRecorder, r -> { if (!w.post(r)) throw new java.util.concurrent.RejectedExecutionException(); }, timeoutMs);
    }

    @Override
    public void pickTapped() {
        long now = android.os.SystemClock.uptimeMillis();
        stats.cards.tapped(now);
        // issue #32: the Pick One's changes after the app's own tap are not read
        gate.tapped(now);
    }

    @Override
    public void pickFrameSeen() {
        // A Pick One in a FRESH frame means the game is on screen right now, whatever the tracker says.
        front.frame(true, FrameGate.Need.SCREEN, System.currentTimeMillis());
        if (hiddenStale) updateVisibility();
    }

    @Override
    public OverlayView overlay() {
        return overlay;
    }

    @Override
    public void onDestroy() {
        if (running) Store.log(this, "Service stopped");
        // what waited to be written (the last Pick Ones, the log): on the flush thread when the worker or the OCR thread
        // writes again below after its last work; at once when capture never started and nothing else would
        if (thread != null || ocrHandler != null) Store.flushLater(this);
        else Store.flush(this);
        running = false;
        if (live == this) live = null;
        if (thermalListener != null && Build.VERSION.SDK_INT >= 29) {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) pm.removeThermalStatusListener((android.os.PowerManager.OnThermalStatusChangedListener) thermalListener);
        }
        if (worker != null) worker.removeCallbacksAndMessages(null);
        // the last minute of the gate's recording and what the worker's last task kept: posted on the worker's own
        // thread is gone with the callbacks
        com.factsofplay.dungeonrush.engine.GateRecorder rec = gateRecorder;
        if (thread != null) {
            Handler last = new Handler(thread.getLooper());
            com.factsofplay.dungeonrush.engine.FinalWrites.queue(last::post, () -> { if (rec != null) rec.flush(); }, () -> Store.flush(this));
        }
        if (display != null) display.release();
        release();
        if (reader != null) reader.close();
        if (projection != null) projection.stop();
        if (ocrHandler != null) {
            ocrHandler.removeCallbacksAndMessages(null);
            // after the frame being read: a Pick One it hands on is kept, then written
            com.factsofplay.dungeonrush.engine.FinalWrites.queue(ocrHandler::post, () -> {
                Ocr o = ocr;
                ocr = null;
                if (o != null) o.close();
                GlyphBank bank = GlyphBank.current();
                if (bank.takeChanged()) Store.saveGlyphBank(this, bank.save());
                IconBank icons = IconBank.current();
                if (icons.takeChanged()) Store.saveIconBank(this, icons.save());
            }, () -> Store.flush(this));
        }
        if (ocrThread != null) ocrThread.quitSafely();
        if (overlay != null) {
            try { wm.removeView(overlay); } catch (Exception ignored) { }
        }
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }
}
