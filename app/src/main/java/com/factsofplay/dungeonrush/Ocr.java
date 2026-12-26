package com.factsofplay.dungeonrush;

import android.content.Context;
import android.graphics.Bitmap;

import com.factsofplay.dungeonrush.engine.PaddleOcr;
import com.factsofplay.dungeonrush.engine.PickOneRead;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.Tracker;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * The app's text reader (v235, ML Kit before): PP-OCR's models (assets/ocr) on onnxruntime's CPU kernels, in the
 * setting PaddleOcr.LIVE, through a Tracker that reads again only what changed since the frame before. One thread
 * uses it at a time (CaptureService's OCR thread); the readers' lines go out to its own pool of threads.
 */
final class Ocr {
    static final String DIR = "ocr";

    private final OrtEnvironment env;
    private final OrtSession det, rec, rec2;
    private final PaddleOcr.Runner detR, recR, rec2R;
    private final String[] chars, chars2;
    private final Tracker tracker = new Tracker();
    /** Pick Ones read by their cards alone (its layouts and kept left cards); OCR thread, match() on the looking thread. */
    final PickOneRead pick = new PickOneRead();
    /** Popups over an opponent's profile read alone; OCR thread. */
    final com.factsofplay.dungeonrush.engine.PopupRead popup = new com.factsofplay.dungeonrush.engine.PopupRead();
    private int[] px;
    /** For the log: which cores the detection's extra threads were pinned to ("" if not pinned). */
    final String pinnedTo;
    /** How many lines are read side by side (threads of the readers' pool). */
    final int readers;
    private final java.util.concurrent.ExecutorService readPool;
    /** The reading's Java steps (parallel streams) run in here: outside a pool of their own they take every core. */
    private final java.util.concurrent.ForkJoinPool steps;

    /**
     * Detection: one run on cfg.threads threads (its extra threads pinned to the fastest cores). Readers: one session
     * each with one thread inside, run by cfg.workers threads side by side on different lines (onnxruntime lets
     * several threads run one session at once), so its weights are loaded once.
     */
    private Ocr(Context c) throws Exception {
        PaddleOcr.Config cfg = PaddleOcr.LIVE;
        disableTelemetry();
        env = OrtEnvironment.getEnvironment();
        List<Integer> fast = fastCores();
        pinnedTo = cfg.pinned ? affinities(fast, cfg.threads) : "";
        det = session(c, cfg.det, cfg.threads, pinnedTo);
        rec = session(c, cfg.rec, cfg.recThreads, "");
        rec2 = session(c, cfg.rec2, cfg.recThreads, "");
        chars = PaddleOcr.dict(new String(asset(c, DIR + "/" + PaddleOcr.dictOf(cfg.rec) + ".txt"), "UTF-8"));
        chars2 = PaddleOcr.dict(new String(asset(c, DIR + "/" + PaddleOcr.dictOf(cfg.rec2) + ".txt"), "UTF-8"));
        detR = runner(det);
        readers = Math.max(1, Math.min(cfg.workers, Runtime.getRuntime().availableProcessors()));
        steps = new java.util.concurrent.ForkJoinPool(cfg.threads);
        final int[] n = {0};
        readPool = java.util.concurrent.Executors.newFixedThreadPool(readers, r -> {
            Thread t = new Thread(r, "ocr-read-" + (++n[0]));
            t.setDaemon(true);
            return t;
        });
        PaddleOcr.Runner[] t = new PaddleOcr.Runner[readers], s = new PaddleOcr.Runner[readers];
        for (int i = 0; i < readers; i++) {
            t[i] = runner(rec);
            s[i] = runner(rec2);
        }
        recR = new PaddleOcr.Pool(t, cfg.batch, readPool);
        rec2R = new PaddleOcr.Pool(s, cfg.batch, readPool);
    }

    static Ocr open(Context c) throws Exception {
        return new Ocr(c.getApplicationContext());
    }

    /**
     * The bitmap's lines (frame pixels), with where the time went and what the Tracker did.
     * @param ignored the tiles FrameGate leaves out, or null
     */
    PaddleOcr.Result read(Bitmap bmp, boolean[] ignored) throws Exception {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (px == null || px.length != w * h) px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        PaddleOcr.Config cfg = PaddleOcr.LIVE;
        try {
            return steps.submit(() -> tracker.read(px, w, h, cfg, detR, recR, chars, rec2R, chars2, ignored)).get();
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }

    /**
     * A Pick One's cards alone (PickOneRead.read). The Tracker keeps the lines and picture it had, which are of an
     * older frame now: its next read leaves no tile out (Tracker.behind), so it hands on no line of that frame as this
     * screen's.
     * @param cover the cells the app's overlay covers (OverlayCover), or null
     */
    PickOneRead.Outcome readPick(Bitmap bmp, PickOneRead.Layout layout, boolean[] cover) throws Exception {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (px == null || px.length != w * h) px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        tracker.behind();
        PaddleOcr.Config cfg = PaddleOcr.LIVE;
        try {
            return steps.submit(() -> pick.read(layout, px, w, h, cfg, detR, recR, chars, rec2R, chars2, cover)).get();
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }

    /**
     * A popup over the screen seen before (an opponent's profile) alone, that screen's kept lines around it
     * (PopupRead.read). As after readPick the Tracker is behind then, unless no model ran.
     */
    com.factsofplay.dungeonrush.engine.PopupRead.Outcome readPopup(Bitmap bmp, com.factsofplay.dungeonrush.engine.PopupArea area) throws Exception {
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (px == null || px.length != w * h) px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        PaddleOcr.Config cfg = PaddleOcr.LIVE;
        List<PaddleOcr.Line> kept = tracker.kept(Tracker.SEEN, w, h);
        try {
            com.factsofplay.dungeonrush.engine.PopupRead.Outcome o =
                    steps.submit(() -> popup.read(area, kept, px, w, h, cfg, detR, recR, chars, rec2R, chars2)).get();
            if (o.ran) tracker.behind();
            return o;
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }

    /**
     * After a read, with the pixels of the frame read last (read or readPick): a Pick One teaches PickOneRead its layout
     * (lines of the whole frame) and its left card.
     */
    void learnPick(List<PaddleOcr.Line> lines, List<PickParser.Box> extra, int w, int h, boolean whole, boolean[] cover) {
        if (px == null || px.length != w * h) return;
        pick.learn(lines, extra, px, w, h, whole, cover);
    }

    /** The next frame is read as a whole (after the screen was off, the projection restarted, ...). */
    void reset() {
        tracker.reset();
    }

    /** The last frame read is the screen to come back to (Tracker.HOME: FrameGate.Act.HOME, Tracker.SEEN: BACK). */
    void keep(int slot) {
        tracker.keep(slot);
    }

    /** That screen is on again. */
    void back(int slot) {
        tracker.back(slot);
    }

    void close() {
        steps.shutdownNow();
        readPool.shutdownNow();
        for (OrtSession s : new OrtSession[]{det, rec, rec2}) {
            try {
                if (s != null) s.close();
            } catch (Exception ignored) {
            }
        }
    }

    private OrtSession session(Context c, String model, int threads, String affinities) throws Exception {
        String file = null;
        String[] files = c.getAssets().list(DIR);
        if (files != null) for (String f : files) if (f.equals(model + ".ort") || f.equals(model + ".onnx")) file = f;
        if (file == null) throw new IllegalStateException("model missing: " + model);
        OrtSession.SessionOptions so = new OrtSession.SessionOptions();
        so.setIntraOpNumThreads(threads);
        if (!PaddleOcr.LIVE.spin) so.addConfigEntry("session.intra_op.allow_spinning", "0");
        if (!affinities.isEmpty()) so.addConfigEntry("session.intra_op_thread_affinities", affinities);
        return env.createSession(asset(c, DIR + "/" + file), so);
    }

    /**
     * onnxruntime's session.intra_op_thread_affinities for a session of `threads` threads: its extra threads
     * (threads - 1; the calling thread is not pinned) each on one of the fastest cores after the very fastest (left
     * to the calling thread), processor ids counted from 1. "" when the CPU has fewer cores than threads or its
     * clocks cannot be read: then onnxruntime places them itself.
     */
    static String affinities(List<Integer> fast, int threads) {
        if (threads <= 1 || fast.size() < threads) return "";
        StringBuilder aff = new StringBuilder();
        for (int i = 0; i < threads - 1; i++) aff.append(aff.length() > 0 ? ";" : "").append(fast.get(i + 1) + 1);
        return aff.toString();
    }

    /**
     * The CPU's cores by their top clock (/sys/devices/system/cpu/cpuN/cpufreq/cpuinfo_max_freq), fastest first;
     * equal clocks: the higher id first (the order v234 measured with). Empty when the clocks cannot be read.
     */
    static List<Integer> fastCores() {
        Map<Integer, Long> f = new TreeMap<>();
        for (int i = 0; i < 64; i++) {
            File file = new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (!file.exists()) continue;
            try {
                f.put(i, Long.parseLong(new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").trim()));
            } catch (Exception ignored) {
            }
        }
        List<Integer> ids = new ArrayList<>(f.keySet());
        ids.sort((a, b) -> f.get(a).equals(f.get(b)) ? Integer.compare(b, a) : Long.compare(f.get(b), f.get(a)));
        return Collections.unmodifiableList(ids);
    }

    /** A session as a PaddleOcr.Runner; its input goes in through one direct buffer, reused (one thread runs it). */
    private PaddleOcr.Runner runner(final OrtSession s) {
        final String input = s.getInputNames().iterator().next();
        final FloatBuffer[] buf = new FloatBuffer[1];
        return (data, shape, outShape) -> {
            if (buf[0] == null || buf[0].capacity() < data.length)
                buf[0] = java.nio.ByteBuffer.allocateDirect(data.length * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
            FloatBuffer in = buf[0];
            in.clear();
            in.put(data);
            in.flip();
            try (OnnxTensor t = OnnxTensor.createTensor(env, in, shape);
                 OrtSession.Result r = s.run(Collections.singletonMap(input, t))) {
                OnnxTensor o = (OnnxTensor) r.get(0);
                long[] sh = o.getInfo().getShape();
                System.arraycopy(sh, 0, outShape, 0, Math.min(sh.length, outShape.length));
                FloatBuffer fb = o.getFloatBuffer();
                float[] a = new float[fb.remaining()];
                fb.get(a);
                return a;
            }
        };
    }

    /**
     * onnxruntime's official Android build sends telemetry by default. Its documented switch, read once when the
     * runtime starts, turns the uploader off; without the INTERNET permission nothing could leave the phone anyway.
     */
    private static void disableTelemetry() {
        try {
            android.system.Os.setenv("ORT_DISABLE_TELEMETRY", "1", true);
        } catch (android.system.ErrnoException ignored) {
        }
    }

    private static byte[] asset(Context c, String name) throws Exception {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        }
    }
}
