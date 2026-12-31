package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PP-OCR style text reading (detection + recognition), pure Java so it runs in tests too; the models run through a
 * {@link Runner} (onnxruntime on the phone). The app's text reader since v235 (ML Kit before): the setting is LIVE,
 * chosen after the desktop benchmark (55 screenshots, 855 items) and the phone measurements of v214 to v234 below.
 *
 * Modified copy (Apache License 2.0, section 4(b)): parts of rapidocr_onnxruntime 1.2.3 and of the PaddleOCR code in it,
 * ported from Python to Java and changed; see NOTICE.
 *
 * Every step copies rapidocr_onnxruntime 1.2.3, which the desktop benchmark used: detection input resized by
 * limit_type / limit_side_len to a multiple of 32, ImageNet mean/std, DB post-processing (thresh 0.3, box_thresh 0.5,
 * unclip 1.6, 2x2 dilation, "fast" box score), boxes sorted top to bottom, perspective crops, recognition input 48 high
 * in batches of 6 sorted by width, CTC decoding with a blank at 0 and a space at the end. The image goes in as RGB, as
 * the benchmark's JPEG screenshots did (PIL, no BGR swap).
 *
 * One known difference: rapidocr's line score is sum / (n + 1) (it adds 1e-50 to the list it averages), so a one
 * character line can never reach 0.5 and is dropped. Both scores are kept here (Line.score is the true mean, rapid()
 * gives rapidocr's) so the benchmark's numbers can be reproduced and the effect of that quirk measured.
 * The angle classifier is not run (it only turns upside down lines; the game draws none).
 */
public final class PaddleOcr {
    private PaddleOcr() {}

    /** One model: input data with its shape in, output data out; outShape gets the output's shape. */
    public interface Runner {
        float[] run(float[] data, long[] shape, long[] outShape) throws Exception;
    }

    /** One of the settings compared: which detection / recognition model, how the detection input is sized. */
    public static final class Config {
        public final String id, det, rec;
        /** "min" (rapidocr's default: only small images grow) or "max" (the longer side at most side). */
        public final String limitType;
        public final int side;
        /**
         * 0: off. Otherwise the detection input's colour (Cb, Cr) is averaged over blocks of chroma x chroma pixels
         * and spread back, its brightness (Y) left as is (see chroma()).
         */
        public final int chroma;
        /**
         * null: rec reads every line. Otherwise rec reads every line first and rec2 reads again the lines whose true
         * mean score is below reread (rec2's reading replaces rec's).
         */
        public final String rec2;
        public final double reread;
        /** Run the detection / the recognition models on onnxruntime's XNNPACK execution provider. */
        public final boolean xnnDet, xnnRec;
        /** onnxruntime threads per model run. */
        public final int threads;
        /** Bench only: read the frame a second time with the lines of the first in the cache (RecCache). */
        public final boolean warm;
        /** Bench only: record where the models spend their time (onnxruntime's profiler), once per install. */
        public final boolean profile;
        /** Bench only: read the next captured frame through a Tracker (only what changed) and as a whole, compared. */
        public final boolean tracked;
        /** Readers: how many sessions read batches at the same time, each with recThreads threads; lines a batch. */
        public final int workers, recThreads, batch;
        /** Detection in detSplit horizontal bands at the same time (1: whole), detThreads threads each. */
        public int detSplit = 1, detThreads = DEFAULT_THREADS;
        /** onnxruntime's threads spin waiting for work (its default); off: they sleep (sessions side by side). */
        public boolean spin = true;
        /** Extra threads of the (single) sessions pinned to the fastest cores (session.intra_op_thread_affinities). */
        public boolean pinned = false;

        Config(String id, String det, String rec, String limitType, int side) {
            this(id, det, rec, limitType, side, 0);
        }

        Config(String id, String det, String rec, String limitType, int side, int chroma) {
            this(id, det, rec, limitType, side, chroma, null, 0, false, false);
        }

        Config(String id, String det, String rec, String limitType, int side, int chroma, String rec2, double reread,
               boolean xnnDet, boolean xnnRec) {
            this(id, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, DEFAULT_THREADS, false, false, false,
                    1, DEFAULT_THREADS, 6);
        }

        private Config(String id, String det, String rec, String limitType, int side, int chroma, String rec2,
                       double reread, boolean xnnDet, boolean xnnRec, int threads, boolean warm, boolean profile,
                       boolean tracked, int workers, int recThreads, int batch) {
            this.id = id; this.det = det; this.rec = rec; this.limitType = limitType; this.side = side; this.chroma = chroma;
            this.rec2 = rec2; this.reread = reread; this.xnnDet = xnnDet; this.xnnRec = xnnRec;
            this.threads = threads; this.warm = warm; this.profile = profile; this.tracked = tracked;
            this.workers = workers; this.recThreads = recThreads; this.batch = batch;
        }

        private Config with(String id, String det, String rec, String rec2, int threads, boolean warm, boolean profile,
                            boolean tracked, int workers, int recThreads, int batch) {
            return new Config(id, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, threads, warm, profile,
                    tracked, workers, recThreads, batch).extras(this);
        }

        private Config extras(Config o) {
            detSplit = o.detSplit;
            detThreads = o.detThreads;
            spin = o.spin;
            pinned = o.pinned;
            return this;
        }

        private Config copy(String newId) {
            return with(newId, det, rec, rec2, threads, warm, profile, tracked, workers, recThreads, batch);
        }

        /** Detection in n bands at the same time, `threads` threads each. */
        Config split(int n, int threads) {
            Config c = copy(id + "_d" + n + "x" + threads);
            c.detSplit = n;
            c.detThreads = threads;
            return c;
        }

        Config noSpin() {
            Config c = copy(id + "_ns");
            c.spin = false;
            return c;
        }

        Config pin() {
            Config c = copy(id + "_pin");
            c.pinned = true;
            return c;
        }

        /** The same setting at another detection size (limit side). */
        Config side(int side) {
            return new Config(id.replace("t" + this.side + "_", "t" + side + "_"), det, rec, limitType, side, chroma, rec2,
                    reread, xnnDet, xnnRec, threads, warm, profile, tracked, workers, recThreads, batch).extras(this);
        }

        /** Readers in `workers` sessions of `threads` threads each, reading batches at the same time. */
        Config par(int workers, int threads) {
            return with(id + "_p" + workers + "x" + threads, det, rec, rec2, this.threads, warm, profile, tracked, workers,
                    threads, batch);
        }

        /** Readers taking `n` lines a batch (6 otherwise). */
        Config batch(int n) {
            return with(id + "_b" + n, det, rec, rec2, threads, warm, profile, tracked, workers, recThreads, n);
        }

        /** The same setting with its models' files suffixed (v6t_det -> v6t_det_f16), under another id. */
        Config models(String suffix) {
            return new Config(id + "_" + suffix, det + "_" + suffix, rec + "_" + suffix, limitType, side, chroma,
                    rec2 == null ? null : rec2 + "_" + suffix, reread, xnnDet, xnnRec, threads, warm, profile, false, workers,
                    recThreads, batch).extras(this);
        }

        /** The same setting with its recognition models' files suffixed (detection unchanged), under another id. */
        Config recModels(String suffix) {
            return new Config(id + "_r" + suffix, det, rec + "_" + suffix, limitType, side, chroma,
                    rec2 == null ? null : rec2 + "_" + suffix, reread, xnnDet, xnnRec, threads, warm, profile, false, workers,
                    recThreads, batch).extras(this);
        }

        Config threads(int n) {
            return new Config(id + "_t" + n, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, n, warm, profile,
                    false, workers, n, batch).extras(this);
        }

        Config warm() {
            return new Config(id, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, threads, true, profile, tracked, workers, recThreads, batch).extras(this);
        }

        Config profiled() {
            return new Config(id, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, threads, warm, true, tracked, workers, recThreads, batch).extras(this);
        }

        Config tracked() {
            return new Config(id, det, rec, limitType, side, chroma, rec2, reread, xnnDet, xnnRec, threads, warm, profile, true, workers, recThreads, batch).extras(this);
        }

        @Override
        public String toString() {
            return id;
        }
    }

    /**
     * The settings measured on the phone (2026-12-10): PP-OCRv6 tiny with the detection input's longer side at 960
     * and at 1280. Of the 13 desktop survivors only these two run their models about as fast as ML Kit on the maintainer's phone
     * (220 / 270 ms against ML Kit's 260 ms in the first phone test); the others could not catch up whatever the
     * Java around them does. Model names are the asset names without extension.
     *
     * Recognition inputs padded to 320 wide were dropped (v214): on 99 phone frames they added 0.6-1.4 points for
     * 100-125 ms more per frame. 960 was dropped too (v215): it saw nothing at 11.8% of the lines (ML Kit 6.2%, 1280
     * 6.5%).
     *
     * Added in v215 to measure on the phone what the desktop showed on the same 99 frames: tiny at 1600 (fewer lines
     * missed, 4.3% against 6.2%, for about 26% more time) and the next model up, PP-OCRv6 small, at 1280 (93.2%
     * against tiny's 86.5%, about 2.2 times the time, 31 MB of models against 6.4 MB).
     *
     * v217: the same three with the detection input's colour averaged over 8 x 8 blocks (chroma()). On the 40 PNG
     * frames of 2026-12-10 (1312 lines; ML Kit 84.8% right, 3.9% not seen): tiny 1280 from 82.5% to 88.1% (not seen
     * 3.0% to 0.9%), tiny 1600 from 79.5% to 90.6% (5.3% to 0.8%), small 1280 from 91.9% to 96.2% (3.0% to 1.8%). 4 x 4
     * blocks were close (85.9 / 89.4 / 96.0%), 2, 16 and 64 worse.
     *
     * v218: small's score comes from its recognition model, not its detection: tiny finding the lines at 1600 and
     * small reading them gave 97.9% (0.8% not seen) on the same frames, more than small alone. Small's reading is
     * 550 of its 855 ms on the maintainer's phone, so v218 measures how much of it can go: tiny reads every line and small reads
     * again only the lines tiny is unsure of (true mean score below 0.98: 53% of the lines, 97.3%; below 0.90: 31%,
     * 94.3%).
     *
     * v220: with the XNNPACK setting (v218) the app died, with nothing in its log, each time the bench first ran.
     * The bench now runs in a process of its own (BenchService); a setting that kills it is skipped from then on.
     *
     * v222: the crash records (Android's tombstones, 6 of them) all stop inside OrtSession.run with SIGSEGV
     * SEGV_ACCERR, reading at the end of a 178 MB malloc region; the crashing code's registers hold -inf (a running
     * maximum) and a negative count of about -98 million: a kernel reading far past a buffer, not the 16 bytes
     * XNNPACK documents (padding the input, v221, did not stop it). To find which model does it, XNNPACK is now
     * switched on per model, one setting each: tiny's detection, small's recognition, tiny's recognition.
     *
     * v224: XNNPACK dropped, on the phone's numbers (v223, 26 frames, medians). Only small's recognition model crashes
     * on it (7 of 7 crashes at the same code address, libonnxruntime.so +0x9b67a4). The two models that run on it run
     * slower than on onnxruntime's own CPU kernels: tiny's detection 261 ms against 153, tiny's recognition 304 ms
     * against about 180. So small's recognition, even if its crash were worked around, is not likely to get faster
     * there.
     *
     * v225, looking for speed (the target: about 350 ms a frame). The official ONNX files of the three models
     * (huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx, _tiny_rec_onnx, _small_rec_onnx) were turned into two more
     * versions each: half precision (fp16, onnxconverter-common, inputs and outputs left float) and 8-bit integers
     * (onnxruntime.quantization quantize_static, QDQ, int8 weights per channel and int8 activations, MinMax over the
     * model inputs of 20 of the 40 frames). On the desktop, same 40 frames: fp16 reads as float does (tiny 90.6%,
     * reread98 97.6%, small 97.7% against 97.9%); int8 loses some (tiny's reader alone 90.6% to 84.6%, the reread98
     * setting with all three in int8 96.4%). Which of them runs faster on the maintainer's phone is measured here: its CPU
     * (Dimensity 9500) has SME2 (MediaTek's specification), and onnxruntime 1.32's Android package is built with
     * KleidiAI (its AAR build settings do not pass --no_kleidiai, so build.py turns it on), whose SME2 kernels MLAS
     * takes for float and half precision convolutions when the CPU reports SME2, but not for int8 ones. So int8 may
     * well be slower here than float; the bench logs the CPU's feature list (v226) to confirm SME2 is reported. Also measured: 8 threads instead of
     * 4 (the chip has 8 big cores), and what a frame costs when its lines were all read on the frame before (warm).
     *
     * v228 on the maintainer's phone (40 frames, medians, ms): reread98 855 (detection input 74, detection 156, boxes 20, crops 32,
     * tiny reader 490 with small's 312 for 16 of 39 lines); with 8 threads 1389 (detection 240, reading 946: the
     * four extra threads land on the chip's four slower cores and the others wait for them); int8 817 (reading 458,
     * detection 149: hardly faster, less accurate: dropped); srec 1123. The fp16 models did not load: onnxruntime
     * turns half precision MaxPool into its NHWC form, whose kernel starts at opset 12, and small's (and tiny's)
     * recognition models were opset 11. v229: those two converted to opset 17 first (onnx version_converter), then
     * to fp16 (desktop: reread98 97.6%, srec 97.6% / 98.0% on the held-out half, as fp32). The CPU's feature list
     * (/proc/cpuinfo) has sme2 (and sme, smef16f32, i8mm, bf16). Also v229: 2 and 3 threads instead of 8.
     *
     * v229 on the maintainer's phone (15 frames): 4 threads stay best (reread98 920; 3 threads 1059, 2 threads 1099). fp16 loaded
     * but its detection found one box over the whole frame on every frame (detection 272 ms, slower than float's
     * 156): broken, cause not found (no activation of the three models leaves fp16's range on desktop: largest
     * 1709, in small's Pow). Its profiles show where half precision lost time: GELU, written in the models as
     * x * 0.5 * (1 + erf(x / sqrt 2)), stays five separate operators in fp16 (onnxruntime fuses it for float only),
     * which took most of the time (det: Add 18%, Mul 18%, Erf 8%, Div 6% against convolutions 35%). v230: the
     * models converted to opset 20 and each such GELU replaced by ONNX's Gelu (opset 20, which onnxruntime runs in
     * half precision on the CPU), then to fp16 ("g16"; desktop: reread98 97.6%, srec with g16 readers 97.8% /
     * 98.2%, as float). Settings: float detection with g16 readers (r16), and all three in g16. Each variant's
     * lines are compared with its float setting's on the same frame (bench: vsBase), and detection-only probes
     * look for the operator breaking half precision detection (BenchService.PROBES). The CPU-side steps are timed
     * apart (Result.detPass1Ms / detPass2Ms / recInMs / recDecodeMs); decoding now runs the batch's lines in
     * parallel, and the detection input's resized pixels reuse one buffer per thread.
     *
     * v231 on the maintainer's phone (20 frames): the g16 readers did not load: onnxruntime has no half precision NHWC kernel
     * for AveragePool 19 (opset 20, taken for Gelu). The detection probes found the operator breaking half
     * precision detection: with MaxPool / GlobalAveragePool / ReduceMean kept in float it found 228 of 229 of
     * float's boxes, every other probe 0; but it ran 186 ms against float's 153, so detection stays float. The
     * CPU side took about 220 of 875 ms (detection input 79: passes 38 + 41; crops 40; readers' input 34; decoding
     * 51); the APK is a debug build, whose Java runs with ART's optimisations off: v232 builds it non-debuggable
     * (build.gradle). Decoding: the readers' output is every step's probability for each of 18 thousand classes
     * (small; 6 lines x 80 steps of it is 35 MB a batch) copied out of onnxruntime for Java to pick the best; v232's
     * "am" readers end in ArgMax / ReduceMax and hand out just (class, probability) per step (desktop: the same
     * reads, file for file; srec 558 ms against about 750). g16am: the g16 readers with the pooling operators kept
     * in float, ending the same way (desktop reread98 97.6%, srec 97.8%).
     *
     * v232 on the maintainer's phone (15 frames, not debuggable now): reread98 840 ms, its Java steps much faster (detection
     * input 28 against 79, crops 18 against 40, readers' input 14 against 34); with "am" readers 693 (decoding 47
     * to 0, readers' run 547 to 457; every line read as with float); g16am 749 (no faster, 13 of 551 lines read
     * otherwise: dropped). Readers are now most of the time (tiny's about 145, small's 313 for 16 of 39 lines), and
     * onnxruntime scaled poorly over threads (v229: 2 threads only 16% slower than 4): v233 runs the readers' batches
     * in several sessions at once (Pool: 2 x 2, 4 x 1, 2 x 4 threads), one line a batch (no padding), and tries
     * the phone's accelerator through NNAPI on fixed shapes (BenchService.PROBES).
     *
     * v234, the last measuring build (one round with everything, as the maintainer asked): also onnxruntime's threads not
     * spinning (sessions side by side take each other's cores while spinning, onnxruntime's threading page), the
     * extra threads pinned to the fastest cores (session.intra_op_thread_affinities, ids from 1, threads - 1 of
     * them), detection in two bands at once (detectSplit; desktop, 40 frames: 98.3% and 0.1% missed against 97.6%
     * and 0.8% for the whole frame; 3 bands 97.0%, 4 bands 97.6%, 6 bands 96.7%, all missing fewer lines: the
     * detection model's global pooling makes its result depend on the whole input), and detection at 1280
     * (desktop 96.6%, 1440 97.0%).
     */
    public static final int DEFAULT_THREADS = 4;
    private static final Config REREAD98 = new Config("t1600_reread98_c8", "v6t_det", "v6t_rec", "max", 1600, 8, "v6s_rec", 0.98, false, false);

    /**
     * The app's setting (v235, chosen on the v234 measurements above): tiny's detection at 1600 with the colour
     * averaged over 8 x 8 blocks, tiny's reader ending in ArgMax ("am") for every line and small's for the lines tiny
     * is less than 0.98 sure of, one line a batch (no padding: 363 ms a frame against 471 for batches of 6, desktop
     * 97.5% against 97.6%), 4 threads with the extra ones pinned to the fastest cores (447 against 471 ms, the same
     * reads). On a stream of frames it runs through a Tracker (only what changed is read again).
     * v240: the readers run on 4 threads side by side, a line each, one thread inside the session (par(4, 1)), in
     * place of 4 threads inside one run. v239 on the maintainer's phone (2026-12-13, 22 minutes of dungeon and Pick Ones, 100 frames
     * a block): the app took 1.6 to 1.9 s of CPU a whole frame (about 4.5 cores during a 390 ms read), the same with
     * its threads spinning or sleeping, pinned or not; sleeping made a whole read 650 ms instead of 390. On the
     * desktop (2 cores, 15 frames) two reader threads on one 1-thread session against one 2-thread session: 745
     * against 903 ms of CPU a frame, 397 against 466 ms, the same lines.
     * v1.1.2: two threads for everything (detection, readers, the Java steps: Ocr.read), and detection's second one
     * sleeps instead of spinning. The phone heated up (issue #8), and weaker phones have fewer fast cores. On the
     * desktop (6 screens, 261 lines, each setting in its own process, two rounds of three): 0.86 to 1.03 s of CPU a
     * whole read against 2.0 to 2.4 with four, 473 to 559 ms against 356 to 436, the same lines. One thread: 0.77 to
     * 1.35 s of CPU, 761 to 1262 ms.
     */
    public static final Config LIVE = REREAD98.recModels("am").pin().batch(1).threads(2).par(2, 1).noSpin();

    /** A model's dictionary: the model's name without a variant suffix (v6s_rec_f16 reads with v6s_rec's). */
    public static String dictOf(String model) {
        int i = model.indexOf("_rec");
        return i < 0 ? model : model.substring(0, i + 4);
    }

    /** A read line: text, its true mean character probability, the character count, the box (4 corners) and its bounds. */
    public static final class Line {
        public final String text;
        public final float score;
        public final int chars;
        public final float[] quad;   // x0,y0 (top left), x1,y1 (top right), x2,y2 (bottom right), x3,y3 (bottom left)

        /**
         * Where each character of text sits along the line: the centre of the reader's output step that gave it, as
         * a share (0..1) of the crop's width, i.e. of the quad's top edge from its left end; null if not known
         * (decoded without positions, or a crop turned upright). For splitting the line into words (OcrWords).
         */
        public float[] at;
        /** Step indices of the characters while decoding (turned into `at` by readBatch). */
        int[] steps;

        public Line(String text, float score, int chars, float[] quad) {
            this.text = text; this.score = score; this.chars = chars; this.quad = quad;
        }

        /** The same reading at another place (a cached line found again). */
        public Line at(float[] q) {
            Line l = new Line(text, score, chars, q);
            l.at = at;
            return l;
        }

        /** rapidocr's score: the mean with one extra zero (sum / (n + 1)); it drops lines below 0.5. */
        public float rapid() {
            return chars == 0 ? 0 : score * chars / (chars + 1f);
        }

        public int left() { return (int) Math.min(quad[0], quad[6]); }
        public int top() { return (int) Math.min(quad[1], quad[3]); }
        public int right() { return (int) Math.max(quad[2], quad[4]); }
        public int bottom() { return (int) Math.max(quad[5], quad[7]); }
    }

    /** Everything one setting read on one frame, with where the time went (ms). */
    public static final class Result {
        public final List<Line> lines = new ArrayList<>();
        public int detW, detH, boxes;
        public long detPreMs, detRunMs, detPostMs, cropMs, recPreMs, recRunMs, totalMs;
        /** With rec2: how many lines it read again, and its prepare / run time (also inside recPreMs / recRunMs). */
        public int reread;
        public long rec2PreMs, rec2RunMs;
        /** With a cache: how many lines were taken from the frame before instead of read. */
        public int cached;
        /** Detection input pixels the model ran on (the whole input, or only the changed parts: Tracker). */
        public long detArea;
        /** Tracker: "whole" (read anew), "same" (nothing changed), "parts" (detection on the changed parts). */
        public String mode = "whole";
        /** Tracker: why the whole frame was read anew, or how many parts; tiles changed since the lines were read. */
        public String why = "";
        public int parts, changedTiles;
        /** Tracker: how many times a part grew around a new line reaching its edge (and the parts were read again). */
        public int grown;
        /** Parts of recPreMs: the readers' input (crops resized, batched) and decoding their output. */
        public long recInMs, recDecodeMs;
        /** Parts of detPreMs (detInputRegion): first pass (resize, colour sums), second (colour, normalising). */
        public long detPass1Ms, detPass2Ms;
    }

    /**
     * The lines of the frame before, by their crop. The game redraws the screen all the time, but text that did not
     * change is drawn with the same pixels; its crop then matches the cached one pixel for pixel (every channel within
     * TOL, for a slightly moving background behind it) and the line is not read again. The crop must have the same
     * size: a box found one pixel off gives another crop and is read again, so a changed text is never taken from the
     * cache (one changed character changes far more than TOL on many pixels). Only the frame just before is kept.
     */
    public static final class RecCache {
        static final int TOL = 16;
        private Map<Long, List<Object[]>> last = new HashMap<>(), next = new HashMap<>();

        private static long key(Crop c) {
            return ((long) c.w << 32) | c.h;
        }

        Line find(Crop c) {
            List<Object[]> l = last.get(key(c));
            if (l == null) return null;
            for (Object[] e : l) if (same((Crop) e[0], c)) return (Line) e[1];
            return null;
        }

        void put(Crop c, Line line) {
            next.computeIfAbsent(key(c), k -> new ArrayList<>()).add(new Object[]{c, line});
        }

        void endFrame() {
            last = next;
            next = new HashMap<>();
        }

        public void clear() {
            last.clear();
            next.clear();
        }

        static boolean same(Crop a, Crop b) {
            if (a.w != b.w || a.h != b.h) return false;
            int[] p = a.rgb, q = b.rgb;
            for (int i = 0; i < p.length; i++) {
                int x = p[i], y = q[i];
                if (x == y) continue;
                if (Math.abs(((x >> 16) & 255) - ((y >> 16) & 255)) > TOL || Math.abs(((x >> 8) & 255) - ((y >> 8) & 255)) > TOL
                        || Math.abs((x & 255) - (y & 255)) > TOL) return false;
            }
            return true;
        }
    }

    /** Channel order fed to the models: false RGB (as the benchmark), true BGR (as PaddleOCR trains). */
    public static boolean bgr = false;

    public static Result read(int[] argb, int w, int h, Config cfg, Runner det, Runner rec, String[] chars) throws Exception {
        return read(argb, w, h, cfg, det, rec, chars, null, null);
    }

    /** As above; with cfg.rec2, rec2 / chars2 read again the lines rec is unsure of. */
    public static Result read(int[] argb, int w, int h, Config cfg, Runner det, Runner rec, String[] chars, Runner rec2,
                              String[] chars2) throws Exception {
        return read(argb, w, h, cfg, det, rec, chars, rec2, chars2, null);
    }

    /**
     * As above; with a cache, a line whose crop has the same pixels as a line of the frame before is not read again
     * (see RecCache), and this frame's lines become the cache's.
     */
    public static Result read(int[] argb, int w, int h, Config cfg, Runner det, Runner rec, String[] chars, Runner rec2,
                              String[] chars2, RecCache cache) throws Exception {
        long t0 = System.nanoTime();
        Result r = new Result();
        int[] size = detSize(w, h, cfg.limitType, cfg.side);
        List<float[]> quads = det instanceof Pool && ((Pool) det).parts.length > 1 && cfg.chroma > 1 && !bgr
                ? detectSplit(argb, w, h, cfg, (Pool) det, r) : detect(argb, w, h, cfg, det, r, 0, 0, size[0], size[1]);
        r.boxes = quads.size();
        readLines(argb, w, h, quads, cfg, rec, chars, rec2, chars2, cache, r);
        if (cache != null) cache.endFrame();
        r.totalMs = ms(System.nanoTime() - t0);
        return r;
    }

    /**
     * Detection on the part [rx0, rx0 + rw) x [ry0, ry0 + rh) of the detection input (the whole input, or a part on
     * block edges: detInputRegion); boxes in the frame's coordinates. Adds to r's detection times and area.
     */
    public static List<float[]> detect(int[] argb, int w, int h, Config cfg, Runner det, Result r, int rx0, int ry0, int rw,
                                int rh) throws Exception {
        long t0 = System.nanoTime();
        int[] size = detSize(w, h, cfg.limitType, cfg.side);
        int dw = size[0], dh = size[1];
        r.detW = dw;
        r.detH = dh;
        boolean whole = rx0 == 0 && ry0 == 0 && rw == dw && rh == dh;
        float[] in = whole ? detInput(argb, w, h, dw, dh, cfg.chroma)
                : detInputRegion(argb, w, h, dw, dh, cfg.chroma, rx0, ry0, rw, rh);
        long t1 = System.nanoTime();
        if (whole ? cfg.chroma > 1 && !bgr : true) {
            r.detPass1Ms += ms(PASSES.get()[0]);
            r.detPass2Ms += ms(PASSES.get()[1]);
        }
        long[] outShape = new long[4];
        float[] pred = det.run(in, new long[]{1, 3, rh, rw}, outShape);
        long t2 = System.nanoTime();
        int ph = (int) outShape[2], pw = (int) outShape[3];
        List<float[]> quads = whole ? boxes(pred, pw, ph, w, h) : boxes(pred, pw, ph, w, h, rx0, ry0, dw, dh);
        long t3 = System.nanoTime();
        r.detPreMs += ms(t1 - t0);
        r.detRunMs += ms(t2 - t1);
        r.detPostMs += ms(t3 - t2);
        r.detArea += (long) rw * rh;
        return quads;
    }

    /**
     * Detection in horizontal bands at the same time, one per runner of the pool (own sessions, own threads): each
     * band SPLIT_MARGIN detection pixels taller than its share, on 32 pixel steps (so its input is the whole input's,
     * detInputRegion); a box belongs to the band holding its centre. The boxes in PaddleOcr.boxes' order. Times:
     * detRunMs is the bands' wall time, detPreMs / detPostMs the longest band's.
     */
    static final int SPLIT_MARGIN = 64;

    static List<float[]> detectSplit(int[] argb, int w, int h, Config cfg, Pool det, Result r) throws Exception {
        int[] size = detSize(w, h, cfg.limitType, cfg.side);
        int dw = size[0], dh = size[1], n = det.parts.length;
        int[] cut = new int[n + 1];
        for (int i = 0; i <= n; i++) cut[i] = i == n ? dh : (int) ((long) dh * i / n / 32 * 32);
        List<java.util.concurrent.Future<List<float[]>>> fs = new ArrayList<>();
        Result[] rs = new Result[n];
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            final int k = i;
            final int y0 = Math.max(0, cut[i] - SPLIT_MARGIN), y1 = Math.min(dh, cut[i + 1] + SPLIT_MARGIN);
            rs[k] = new Result();
            fs.add(det.exec.submit(() -> {
                List<float[]> qs = detect(argb, w, h, cfg, det.parts[k], rs[k], 0, y0, dw, y1 - y0);
                List<float[]> mine = new ArrayList<>();
                for (float[] q : qs) {
                    double cy = (Math.min(Math.min(q[1], q[3]), Math.min(q[5], q[7])) + Math.max(Math.max(q[1], q[3]), Math.max(q[5], q[7]))) / 2 * dh / h;
                    if (cy >= cut[k] && (cy < cut[k + 1] || k == n - 1)) mine.add(q);
                }
                return mine;
            }));
        }
        List<float[]> out = new ArrayList<>();
        for (java.util.concurrent.Future<List<float[]>> f : fs) out.addAll(f.get());
        long t1 = System.nanoTime();
        r.detW = dw;
        r.detH = dh;
        for (Result x : rs) {
            r.detPreMs = Math.max(r.detPreMs, x.detPreMs);
            r.detPostMs = Math.max(r.detPostMs, x.detPostMs);
            r.detPass1Ms = Math.max(r.detPass1Ms, x.detPass1Ms);
            r.detPass2Ms = Math.max(r.detPass2Ms, x.detPass2Ms);
            r.detArea += x.detArea;
        }
        r.detRunMs = Math.max(0, ms(t1 - t0) - r.detPreMs - r.detPostMs);
        // PaddleOcr.boxes' order
        out.sort((a, b) -> a[1] != b[1] ? Float.compare(a[1], b[1]) : Float.compare(a[0], b[0]));
        for (int i = 0; i < out.size() - 1; i++) {
            float[] a = out.get(i), b = out.get(i + 1);
            if (Math.abs(b[1] - a[1]) < 10 && b[0] < a[0]) {
                out.set(i, b);
                out.set(i + 1, a);
            }
        }
        return out;
    }

    /**
     * Crops and reads the lines at quads into r.lines (in the quads' order), through the cache when there is one
     * (and puts them into it for the next frame); returns the crops. Sets r's crop / recognition times.
     */
    static Crop[] readLines(int[] argb, int w, int h, List<float[]> quads, Config cfg, Runner rec, String[] chars,
                            Runner rec2, String[] chars2, RecCache cache, Result r) throws Exception {
        long t3 = System.nanoTime();
        // ---- crops ----
        Crop[] cropArr = new Crop[quads.size()];
        java.util.stream.IntStream.range(0, cropArr.length).parallel().forEach(i -> cropArr[i] = crop(argb, w, h, quads.get(i)));
        List<Crop> crops = Arrays.asList(cropArr);
        long t4 = System.nanoTime();
        // ---- recognition ----
        Line[] out = new Line[crops.size()];
        List<Integer> todoList = new ArrayList<>();
        for (int i = 0; i < out.length; i++) {
            Line known = cache == null ? null : cache.find(crops.get(i));
            if (known != null) out[i] = known.at(quads.get(i));
            else todoList.add(i);
        }
        int[] todo = new int[todoList.size()];
        for (int i = 0; i < todo.length; i++) todo[i] = todoList.get(i);
        r.cached += out.length - todo.length;
        long[] times = new long[3];
        recognize(crops, todo, rec, chars, quads, out, times);
        if (cfg.rec2 != null && rec2 != null) {
            List<Integer> unsure = new ArrayList<>();
            for (int i : todo) if (out[i].score < cfg.reread) unsure.add(i);
            int[] idx = new int[unsure.size()];
            for (int i = 0; i < idx.length; i++) idx[i] = unsure.get(i);
            long[] t2nd = new long[3];
            recognize(crops, idx, rec2, chars2, quads, out, t2nd);
            r.reread += idx.length;
            r.rec2PreMs += ms(t2nd[0]);
            r.rec2RunMs += ms(t2nd[1]);
            times[0] += t2nd[0];
            times[1] += t2nd[1];
            times[2] += t2nd[2];
        }
        r.lines.addAll(Arrays.asList(out));
        if (cache != null) for (int i = 0; i < out.length; i++) cache.put(crops.get(i), out[i]);
        long t5 = System.nanoTime();
        r.cropMs += ms(t4 - t3);
        r.recRunMs += ms(times[1]);
        r.recPreMs += ms(t5 - t4 - times[1]);
        r.recInMs += ms(times[0]);
        r.recDecodeMs += ms(times[2]);
        return cropArr;
    }

    /**
     * Reads the crops at idx in batches of 6 sorted by width / height, writing out[idx]; times[0] += preparing,
     * times[1] += running the model, times[2] (if there) += decoding (ns).
     */
    static void recognize(List<Crop> crops, int[] idx, Runner rec, String[] chars, List<float[]> quads, Line[] out,
                          long[] times) throws Exception {
        Integer[] order = new Integer[idx.length];
        for (int i = 0; i < order.length; i++) order[i] = idx[i];
        Arrays.sort(order, Comparator.comparingDouble(i -> crops.get(i).w / (double) crops.get(i).h));
        Pool pool = rec instanceof Pool ? (Pool) rec : null;
        int size = pool == null ? 6 : pool.batch;
        int batches = (order.length + size - 1) / size;
        if (pool == null || pool.parts.length == 1) {
            Runner r = pool == null ? rec : pool.parts[0];
            for (int bi = 0; bi < batches; bi++) readBatch(crops, order, bi * size, size, r, chars, quads, out, times);
            return;
        }
        // batches spread over the pool's runners (own sessions, own threads), the same batches as one after another
        long w0 = System.nanoTime();
        List<java.util.concurrent.Future<?>> fs = new ArrayList<>();
        for (int wi = 0; wi < pool.parts.length; wi++) {
            final int worker = wi;
            fs.add(pool.exec.submit(() -> {
                long[] t = new long[3];
                for (int bi = worker; bi < batches; bi += pool.parts.length)
                    readBatch(crops, order, bi * size, size, pool.parts[worker], chars, quads, out, t);
                return null;
            }));
        }
        for (java.util.concurrent.Future<?> f : fs) f.get();
        // in parallel, the wall time counts as running
        times[1] += System.nanoTime() - w0;
    }

    /** One batch: lines order[b .. b + size) (fewer at the end) resized, run, decoded into out. */
    private static void readBatch(List<Crop> crops, Integer[] order, int b, int size, Runner rec, String[] chars,
                                  List<float[]> quads, Line[] out, long[] times) throws Exception {
        long s0 = System.nanoTime();
        int n = Math.min(size, order.length - b);
        double maxRatio = 0;
        for (int k = 0; k < n; k++) {
            Crop c = crops.get(order[b + k]);
            maxRatio = Math.max(maxRatio, c.w / (double) c.h);
        }
        int iw = (int) (48 * maxRatio);
        float[] batch = new float[n * 3 * 48 * iw];
        final int base = b, width = iw;
        java.util.stream.IntStream.range(0, n).parallel()
                .forEach(k -> recInput(crops.get(order[base + k]), width, batch, k * 3 * 48 * width));
        long s1 = System.nanoTime();
        long[] os = new long[3];
        float[] probs = rec.run(batch, new long[]{n, 3, 48, iw}, os);
        long s2 = System.nanoTime();
        int steps = (int) os[1], classes = (int) os[2];
        // CTC decoding: the best of `classes` (18 thousand for small's dictionary) at each step, per line
        if (classes == 2 && chars.length > 1) {
            // a model ending in ArgMax / ReduceMax ("am" models): per step (best class, its probability)
            for (int k = 0; k < n; k++) {
                int i = order[base + k];
                out[i] = decodeBest(probs, k * steps * 2, steps, chars, quads.get(i));
            }
        } else {
            java.util.stream.IntStream.range(0, n).parallel().forEach(k -> {
                int i = order[base + k];
                out[i] = decode(probs, k * steps * classes, steps, classes, chars, quads.get(i));
            });
        }
        // each character's place along its crop: step t of `steps` covers input x [t, t + 1) * iw / steps, and the
        // crop filled ceil(48 * ratio) (at most iw) of the input's width
        for (int k = 0; k < n; k++) {
            int i = order[base + k];
            Crop c = crops.get(i);
            Line l = out[i];
            if (l == null || l.steps == null || c.turned) continue;
            int rw = Math.max(1, Math.min(iw, (int) Math.ceil(48.0 * c.w / c.h)));
            float[] at = new float[l.steps.length];
            for (int j = 0; j < at.length; j++) at[j] = (float) Math.min(1, (l.steps[j] + 0.5) * iw / steps / rw);
            l.at = at;
            l.steps = null;
        }
        long s3 = System.nanoTime();
        times[0] += s1 - s0;
        times[1] += s2 - s1;
        if (times.length > 2) times[2] += s3 - s2;
    }

    /**
     * Several runners of one reader model (each its own session with its own threads) reading batches at the same
     * time, and / or another batch size than 6. Pass it as the reader: recognize() spreads the batches over parts.
     */
    public static final class Pool implements Runner {
        final Runner[] parts;
        final int batch;
        final java.util.concurrent.ExecutorService exec;

        public Pool(Runner[] parts, int batch, java.util.concurrent.ExecutorService exec) {
            this.parts = parts;
            this.batch = batch;
            this.exec = exec;
        }

        @Override
        public float[] run(float[] data, long[] shape, long[] outShape) throws Exception {
            return parts[0].run(data, shape, outShape);
        }
    }

    private static long ms(long ns) {
        return Math.round(ns / 1e6);
    }

    // ------------------------------------------------------------------ detection input

    /** rapidocr DetResizeForTest type 0: limit the side, then round both to a multiple of 32. {w, h} */
    public static int[] detSize(int w, int h, String limitType, int side) {
        double ratio;
        if ("max".equals(limitType)) {
            ratio = Math.max(h, w) > side ? (h > w ? side / (double) h : side / (double) w) : 1.0;
        } else {
            ratio = Math.min(h, w) < side ? (h < w ? side / (double) h : side / (double) w) : 1.0;
        }
        int rh = (int) (h * ratio), rw = (int) (w * ratio);
        // Python's round() rounds halves to even, as Math.rint
        rh = (int) (Math.rint(rh / 32.0) * 32);
        rw = (int) (Math.rint(rw / 32.0) * 32);
        return new int[]{Math.max(32, rw), Math.max(32, rh)};
    }

    private static final float[] MEAN = {0.485f, 0.456f, 0.406f}, STD = {0.229f, 0.224f, 0.225f};

    /** Resized (bilinear, as cv2.INTER_LINEAR, rounded to bytes) and normalised, CHW, RGB. */
    static float[] detInput(int[] argb, int w, int h, int dw, int dh) {
        return detInput(argb, w, h, dw, dh, 0);
    }

    /** As above, with the colour first coarsened over chroma x chroma blocks when chroma > 1 (see chroma()). */
    static float[] detInput(int[] argb, int w, int h, int dw, int dh, int chroma) {
        if (chroma > 1 && !bgr) return detInputChroma(argb, w, h, dw, dh, chroma);
        return detInputSteps(argb, w, h, dw, dh, chroma);
    }

    /** The resized pixels of detInputRegion, kept per thread between frames (4.7 MB at 1600 x 736). */
    private static final ThreadLocal<int[]> RGB_BUF = ThreadLocal.withInitial(() -> new int[0]);
    /** detInputRegion's last two passes' times on this thread (ns). */
    static final ThreadLocal<long[]> PASSES = ThreadLocal.withInitial(() -> new long[2]);

    /** (x / 255 - mean) / std for each byte value and channel (R, G, B), as detInputSteps computes it. */
    private static final float[][] NORM = new float[3][256];

    static {
        for (int c = 0; c < 3; c++) for (int v = 0; v < 256; v++) NORM[c][v] = (v / 255f - MEAN[c]) / STD[c];
    }

    /**
     * detInputSteps with chroma, the same numbers in two passes over the image instead of four: the first resizes a
     * band of rows (one block high) and sums its blocks' colour at once, the second spreads the colour back and
     * writes the normalised floats straight away (the phone spent about 70 ms on the four, v223).
     */
    static float[] detInputChroma(int[] argb, int w, int h, int dw, int dh, int f) {
        return detInputRegion(argb, w, h, dw, dh, f, 0, 0, dw, dh);
    }

    /**
     * The part [rx0, rx0 + rw) x [ry0, ry0 + rh) of detInputChroma(argb, w, h, dw, dh, f), computed on that part only:
     * the same numbers, except that the colour next to the part's edges is spread from the part's own blocks (the
     * whole input would also use the blocks beyond them). The part's edges must lie on block edges (multiples of f,
     * f dividing dw and dh) unless it is the whole input.
     */
    static float[] detInputRegion(int[] argb, int w, int h, int dw, int dh, int f, int rx0, int ry0, int rw, int rh) {
        int cw = Math.max(1, dw / f), ch = Math.max(1, dh / f);
        double sx = dw / (double) cw, sy = dh / (double) ch;
        boolean whole = rx0 == 0 && ry0 == 0 && rw == dw && rh == dh;
        if (!whole && (dw % f != 0 || dh % f != 0 || rx0 % f != 0 || ry0 % f != 0 || rw % f != 0 || rh % f != 0))
            throw new IllegalArgumentException("region off the blocks");
        int rx1 = rx0 + rw, ry1 = ry0 + rh;
        int bx0 = whole ? 0 : rx0 / f, bx1 = whole ? cw : rx1 / f, by0 = whole ? 0 : ry0 / f, by1 = whole ? ch : ry1 / f;
        long p0 = System.nanoTime();
        int rcw = bx1 - bx0;
        float[] cb = new float[rcw * (by1 - by0)], cr = new float[rcw * (by1 - by0)];
        int[] rgb = RGB_BUF.get();
        if (rgb.length < rw * rh) RGB_BUF.set(rgb = new int[rw * rh]);
        final int[] rgbF = rgb;
        Lin xs = lin(w, dw), ys = lin(h, dh);
        int[] xa = new int[cw], xb = new int[cw];
        for (int bx = 0; bx < cw; bx++) {
            xa[bx] = (int) Math.floor(bx * sx);
            xb[bx] = Math.max(xa[bx] + 1, (int) Math.floor((bx + 1) * sx));
        }
        java.util.stream.IntStream.range(by0, by1).parallel().forEach(by -> {
            int ya = (int) Math.floor(by * sy), yb = Math.max(ya + 1, (int) Math.floor((by + 1) * sy));
            // rows ya .. yb - 1 of the resized image (as resize())
            int end = Math.min(yb, ry1);
            if (by == by1 - 1) end = ry1;   // rows below the last whole block: resized here too, in no block's sum
            for (int y = ya; y < end; y++) {
                int y0 = ys.i0[y], y1 = ys.i1[y];
                float fy = ys.f[y];
                int row = (y - ry0) * rw - rx0;
                for (int x = rx0; x < rx1; x++) {
                    int x0 = xs.i0[x], x1 = xs.i1[x];
                    float fx = xs.f[x];
                    int p00 = argb[y0 * w + x0], p01 = argb[y0 * w + x1], p10 = argb[y1 * w + x0], p11 = argb[y1 * w + x1];
                    int v = 0;
                    for (int sh = 16; sh >= 0; sh -= 8)
                        v |= Math.round(bil((p00 >> sh) & 255, (p01 >> sh) & 255, (p10 >> sh) & 255, (p11 >> sh) & 255, fx, fy)) << sh;
                    rgbF[row + x] = v;
                }
            }
            // the band's block sums (as chroma())
            for (int bx = bx0; bx < bx1; bx++) {
                double sb = 0, sr = 0;
                int n = 0;
                for (int y = ya; y < yb && y < dh; y++)
                    for (int x = xa[bx]; x < xb[bx] && x < dw; x++) {
                        int p = rgbF[(y - ry0) * rw + x - rx0], r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                        sb += -0.168736 * r - 0.331264 * g + 0.5 * b;
                        sr += 0.5 * r - 0.418688 * g - 0.081312 * b;
                        n++;
                    }
                cb[(by - by0) * rcw + bx - bx0] = (float) (sb / Math.max(1, n));
                cr[(by - by0) * rcw + bx - bx0] = (float) (sr / Math.max(1, n));
            }
        });
        long p1 = System.nanoTime();
        float[] out = new float[3 * rw * rh];
        int plane = rw * rh;
        Lin cxs = lin(cw, dw), cys = lin(ch, dh);
        java.util.stream.IntStream.range(ry0, ry1).parallel().forEach(y -> {
            int y0 = Math.min(by1 - 1, Math.max(by0, cys.i0[y])) - by0, y1 = Math.min(by1 - 1, Math.max(by0, cys.i1[y])) - by0;
            float fy = cys.f[y];
            for (int x = rx0; x < rx1; x++) {
                int x0 = Math.min(bx1 - 1, Math.max(bx0, cxs.i0[x])) - bx0, x1 = Math.min(bx1 - 1, Math.max(bx0, cxs.i1[x])) - bx0;
                float fx = cxs.f[x];
                float b = bilf(cb[y0 * rcw + x0], cb[y0 * rcw + x1], cb[y1 * rcw + x0], cb[y1 * rcw + x1], fx, fy);
                float r = bilf(cr[y0 * rcw + x0], cr[y0 * rcw + x1], cr[y1 * rcw + x0], cr[y1 * rcw + x1], fx, fy);
                int o = (y - ry0) * rw + x - rx0, p = rgbF[o];
                double lum = 0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255);
                out[o] = NORM[0][clamp(lum + 1.402 * r)];
                out[plane + o] = NORM[1][clamp(lum - 0.344136 * b - 0.714136 * r)];
                out[2 * plane + o] = NORM[2][clamp(lum + 1.772 * b)];
            }
        });
        PASSES.get()[0] = p1 - p0;
        PASSES.get()[1] = System.nanoTime() - p1;
        return out;
    }

    /** The detection input step by step: resize(), chroma() when chroma > 1, normalised. */
    static float[] detInputSteps(int[] argb, int w, int h, int dw, int dh, int chroma) {
        int[] rgb = resize(argb, w, h, dw, dh);
        if (chroma > 1) rgb = chroma(rgb, dw, dh, chroma);
        float[] out = new float[3 * dw * dh];
        int plane = dw * dh;
        final int[] px = rgb;
        java.util.stream.IntStream.range(0, dh).parallel().forEach(y -> {
            for (int x = 0; x < dw; x++) {
                int o = y * dw + x, p = px[o];
                for (int c = 0; c < 3; c++) {
                    int sh = bgr ? 8 * c : 16 - 8 * c;   // R, G, B (or B, G, R)
                    out[c * plane + o] = (((p >> sh) & 255) / 255f - MEAN[c]) / STD[c];
                }
            }
        });
        return out;
    }

    /** Bilinear resize (as cv2.INTER_LINEAR), each channel rounded to a byte; 0xRRGGBB per pixel. */
    static int[] resize(int[] argb, int w, int h, int dw, int dh) {
        int[] out = new int[dw * dh];
        Lin xs = lin(w, dw), ys = lin(h, dh);
        // rows in parallel (the phone has 8 cores)
        java.util.stream.IntStream.range(0, dh).parallel().forEach(y -> {
            int y0 = ys.i0[y], y1 = ys.i1[y];
            float fy = ys.f[y];
            for (int x = 0; x < dw; x++) {
                int x0 = xs.i0[x], x1 = xs.i1[x];
                float fx = xs.f[x];
                int p00 = argb[y0 * w + x0], p01 = argb[y0 * w + x1], p10 = argb[y1 * w + x0], p11 = argb[y1 * w + x1];
                int v = 0;
                for (int sh = 16; sh >= 0; sh -= 8)
                    v |= Math.round(bil((p00 >> sh) & 255, (p01 >> sh) & 255, (p10 >> sh) & 255, (p11 >> sh) & 255, fx, fy)) << sh;
                out[y * dw + x] = v;
            }
        });
        return out;
    }

    /**
     * Keeps the brightness of every pixel but averages the colour (JPEG's Cb / Cr, BT.601 full range) over f x f
     * blocks and spreads it back bilinearly (half-pixel centres, edges clamped), as JPEG's 4:2:0 subsampling does
     * with f = 2. On the maintainer's screens the sharp coloured outlines of the Lvl badges split or hide them from the detection
     * model; with the colour coarsened they are found (40 frames of 2026-12-10: tiny at 1600 found all but 6 of 207 Lvl
     * badges against 52 missed, PP-OCRv6 small read 92.8% of them right against 66.2%; 8 x 8 blocks).
     */
    static int[] chroma(int[] rgb, int w, int h, int f) {
        int cw = Math.max(1, w / f), ch = Math.max(1, h / f);
        float[] cb = new float[cw * ch], cr = new float[cw * ch];
        double sx = w / (double) cw, sy = h / (double) ch;
        java.util.stream.IntStream.range(0, ch).parallel().forEach(by -> {
            int ya = (int) Math.floor(by * sy), yb = Math.max(ya + 1, (int) Math.floor((by + 1) * sy));
            for (int bx = 0; bx < cw; bx++) {
                int xa = (int) Math.floor(bx * sx), xb = Math.max(xa + 1, (int) Math.floor((bx + 1) * sx));
                double sb = 0, sr = 0;
                int n = 0;
                for (int y = ya; y < yb && y < h; y++)
                    for (int x = xa; x < xb && x < w; x++) {
                        int p = rgb[y * w + x], r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                        sb += -0.168736 * r - 0.331264 * g + 0.5 * b;
                        sr += 0.5 * r - 0.418688 * g - 0.081312 * b;
                        n++;
                    }
                cb[by * cw + bx] = (float) (sb / Math.max(1, n));
                cr[by * cw + bx] = (float) (sr / Math.max(1, n));
            }
        });
        Lin xs = lin(cw, w), ys = lin(ch, h);
        int[] out = new int[w * h];
        java.util.stream.IntStream.range(0, h).parallel().forEach(y -> {
            int y0 = ys.i0[y], y1 = ys.i1[y];
            float fy = ys.f[y];
            for (int x = 0; x < w; x++) {
                int x0 = xs.i0[x], x1 = xs.i1[x];
                float fx = xs.f[x];
                float b = bilf(cb[y0 * cw + x0], cb[y0 * cw + x1], cb[y1 * cw + x0], cb[y1 * cw + x1], fx, fy);
                float r = bilf(cr[y0 * cw + x0], cr[y0 * cw + x1], cr[y1 * cw + x0], cr[y1 * cw + x1], fx, fy);
                int p = rgb[y * w + x];
                double lum = 0.299 * ((p >> 16) & 255) + 0.587 * ((p >> 8) & 255) + 0.114 * (p & 255);
                int nr = clamp(lum + 1.402 * r), ng = clamp(lum - 0.344136 * b - 0.714136 * r), nb = clamp(lum + 1.772 * b);
                out[y * w + x] = (nr << 16) | (ng << 8) | nb;
            }
        });
        return out;
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    private static float bilf(float a, float b, float c, float d, float fx, float fy) {
        float top = a + (b - a) * fx, bot = c + (d - c) * fx;
        return top + (bot - top) * fy;
    }

    private static float bil(int a, int b, int c, int d, float fx, float fy) {
        float top = a + (b - a) * fx, bot = c + (d - c) * fx;
        return top + (bot - top) * fy;
    }

    /** cv2 INTER_LINEAR sampling positions (half pixel centres, edges clamped). */
    static final class Lin {
        final int[] i0, i1;
        final float[] f;

        Lin(int n) {
            i0 = new int[n]; i1 = new int[n]; f = new float[n];
        }
    }

    static Lin lin(int src, int dst) {
        Lin l = new Lin(dst);
        double scale = src / (double) dst;
        for (int d = 0; d < dst; d++) {
            double fx = (d + 0.5) * scale - 0.5;
            int sx = (int) Math.floor(fx);
            fx -= sx;
            if (sx < 0) { sx = 0; fx = 0; }
            if (sx >= src - 1) { sx = src - 1; fx = 0; }
            l.i0[d] = sx;
            l.i1[d] = Math.min(src - 1, sx + 1);
            l.f[d] = (float) fx;
        }
        return l;
    }

    // ------------------------------------------------------------------ DB post-processing

    /**
     * Boxes from the probability map (pw x ph), in the frame's coordinates (w x h), ordered as rapidocr: 4 corners
     * each (top left, top right, bottom right, bottom left), sorted top to bottom, then left to right on a line.
     */
    static List<float[]> boxes(float[] pred, int pw, int ph, int w, int h) {
        return boxes(pred, pw, ph, w, h, 0, 0, pw, ph);
    }

    /**
     * As above for a map of part of the detection input: the map's (0, 0) is (offX, offY) of the whole input, which
     * is fullW x fullH (the frame being w x h).
     */
    static List<float[]> boxes(float[] pred, int pw, int ph, int w, int h, int offX, int offY, int fullW, int fullH) {
        int n = pw * ph;
        boolean[] bit = new boolean[n];
        for (int i = 0; i < n; i++) bit[i] = pred[i] > 0.3f;
        // 2x2 dilation, anchor at (1,1): a pixel is set when it or its left, upper or upper left neighbour is
        boolean[] dil = new boolean[n];
        for (int y = 0; y < ph; y++)
            for (int x = 0; x < pw; x++) {
                int i = y * pw + x;
                dil[i] = bit[i] || (x > 0 && bit[i - 1]) || (y > 0 && bit[i - pw]) || (x > 0 && y > 0 && bit[i - pw - 1]);
            }
        // 8-connected components; per component the leftmost / rightmost pixel of each row (enough for its hull)
        int[] label = new int[n];
        Arrays.fill(label, -1);
        int[] stack = new int[n];
        List<float[]> out = new ArrayList<>();
        int comps = 0;
        for (int start = 0; start < n && comps < 1000; start++) {
            if (!dil[start] || label[start] >= 0) continue;
            int sp = 0;
            stack[sp++] = start;
            label[start] = comps;
            int minY = ph, maxY = -1;
            List<int[]> pix = new ArrayList<>();
            while (sp > 0) {
                int p = stack[--sp];
                int px = p % pw, py = p / pw;
                pix.add(new int[]{px, py});
                for (int dy = -1; dy <= 1; dy++) {
                    int ny = py + dy;
                    if (ny < 0 || ny >= ph) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = px + dx;
                        if (nx < 0 || nx >= pw || (dx == 0 && dy == 0)) continue;
                        int q = ny * pw + nx;
                        if (dil[q] && label[q] < 0) {
                            label[q] = comps;
                            stack[sp++] = q;
                        }
                    }
                }
            }
            comps++;
            for (int[] q : pix) { minY = Math.min(minY, q[1]); maxY = Math.max(maxY, q[1]); }
            int rows = maxY - minY + 1;
            int[] lo = new int[rows], hi = new int[rows];
            Arrays.fill(lo, Integer.MAX_VALUE);
            Arrays.fill(hi, Integer.MIN_VALUE);
            for (int[] q : pix) {
                int r = q[1] - minY;
                lo[r] = Math.min(lo[r], q[0]);
                hi[r] = Math.max(hi[r], q[0]);
            }
            List<double[]> pts = new ArrayList<>();
            for (int r = 0; r < rows; r++) {
                if (lo[r] == Integer.MAX_VALUE) continue;
                pts.add(new double[]{lo[r], r + minY});
                if (hi[r] != lo[r]) pts.add(new double[]{hi[r], r + minY});
            }
            Rect rect = minAreaRect(pts);
            if (rect == null || Math.min(rect.w, rect.h) < 3) continue;
            double[][] box = miniBox(rect);
            double score = scoreFast(pred, pw, ph, box);
            if (score < 0.5) continue;
            // unclip: offset by area * 1.6 / perimeter; the offset's minimum area rectangle is the box grown by
            // that distance on every side
            double area = Math.abs(shoelace(box)), per = perimeter(box);
            double d = area * 1.6 / per;
            Rect grown = new Rect(rect.cx, rect.cy, rect.w + 2 * d, rect.h + 2 * d, rect.angle);
            if (Math.min(grown.w, grown.h) < 5) continue;
            double[][] g = miniBox(grown);
            float[] q = new float[8];
            for (int k = 0; k < 4; k++) {
                // np.round, clip to [0, dest], then int16 (truncation)
                double x = Math.min(w, Math.max(0, Math.rint((g[k][0] + offX) / fullW * w)));
                double y = Math.min(h, Math.max(0, Math.rint((g[k][1] + offY) / fullH * h)));
                q[2 * k] = (short) x;
                q[2 * k + 1] = (short) y;
            }
            float[] o = orderClockwise(q);
            for (int k = 0; k < 4; k++) {
                o[2 * k] = (int) Math.min(Math.max(o[2 * k], 0), w - 1);
                o[2 * k + 1] = (int) Math.min(Math.max(o[2 * k + 1], 0), h - 1);
            }
            int rw = (int) Math.hypot(o[0] - o[2], o[1] - o[3]);
            int rh = (int) Math.hypot(o[0] - o[6], o[1] - o[7]);
            if (rw <= 3 || rh <= 3) continue;
            out.add(o);
        }
        // sorted by (top left y, top left x), then one pass swapping neighbours on the same line (|dy| < 10)
        out.sort((a, b) -> a[1] != b[1] ? Float.compare(a[1], b[1]) : Float.compare(a[0], b[0]));
        for (int i = 0; i < out.size() - 1; i++) {
            float[] a = out.get(i), b = out.get(i + 1);
            if (Math.abs(b[1] - a[1]) < 10 && b[0] < a[0]) {
                out.set(i, b);
                out.set(i + 1, a);
            }
        }
        return out;
    }

    static final class Rect {
        final double cx, cy, w, h, angle;   // angle in radians, of the side w

        Rect(double cx, double cy, double w, double h, double angle) {
            this.cx = cx; this.cy = cy; this.w = w; this.h = h; this.angle = angle;
        }

        double[][] corners() {
            double c = Math.cos(angle), s = Math.sin(angle);
            double ax = c * w / 2, ay = s * w / 2, bx = -s * h / 2, by = c * h / 2;
            return new double[][]{
                    {cx - ax - bx, cy - ay - by}, {cx + ax - bx, cy + ay - by},
                    {cx + ax + bx, cy + ay + by}, {cx - ax + bx, cy - ay + by}};
        }
    }

    /** The smallest rotated rectangle around the points (rotating calipers over the convex hull), null if flat. */
    static Rect minAreaRect(List<double[]> pts) {
        List<double[]> hull = hull(pts);
        if (hull.size() < 3) {
            // a line or a point: a zero width rectangle along it
            if (hull.isEmpty()) return null;
            double[] a = hull.get(0), b = hull.get(hull.size() - 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            return new Rect((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, len, 0, Math.atan2(b[1] - a[1], b[0] - a[0]));
        }
        Rect best = null;
        int m = hull.size();
        for (int i = 0; i < m; i++) {
            double[] a = hull.get(i), b = hull.get((i + 1) % m);
            double ex = b[0] - a[0], ey = b[1] - a[1], len = Math.hypot(ex, ey);
            if (len == 0) continue;
            ex /= len;
            ey /= len;
            double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE, minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
            for (double[] p : hull) {
                double u = p[0] * ex + p[1] * ey, v = -p[0] * ey + p[1] * ex;
                minU = Math.min(minU, u); maxU = Math.max(maxU, u);
                minV = Math.min(minV, v); maxV = Math.max(maxV, v);
            }
            double rw = maxU - minU, rh = maxV - minV;
            if (best == null || rw * rh < best.w * best.h - 1e-9) {
                double cu = (minU + maxU) / 2, cv = (minV + maxV) / 2;
                best = new Rect(cu * ex - cv * ey, cu * ey + cv * ex, rw, rh, Math.atan2(ey, ex));
            }
        }
        return best;
    }

    /** Andrew's monotone chain, counter-clockwise, no collinear points. */
    static List<double[]> hull(List<double[]> pts) {
        List<double[]> p = new ArrayList<>(pts);
        p.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        int n = p.size();
        if (n < 3) return p;
        double[][] h = new double[2 * n][];
        int k = 0;
        for (int i = 0; i < n; i++) {
            while (k >= 2 && cross(h[k - 2], h[k - 1], p.get(i)) <= 0) k--;
            h[k++] = p.get(i);
        }
        for (int i = n - 2, t = k + 1; i >= 0; i--) {
            while (k >= t && cross(h[k - 2], h[k - 1], p.get(i)) <= 0) k--;
            h[k++] = p.get(i);
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < k - 1; i++) out.add(h[i]);
        return out;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** rapidocr get_mini_boxes: the corners sorted by x, then the left pair and the right pair by y. */
    static double[][] miniBox(Rect r) {
        double[][] p = r.corners();
        Arrays.sort(p, Comparator.comparingDouble(a -> a[0]));
        int i1, i2, i3, i4;
        if (p[1][1] > p[0][1]) { i1 = 0; i4 = 1; } else { i1 = 1; i4 = 0; }
        if (p[3][1] > p[2][1]) { i2 = 2; i3 = 3; } else { i2 = 3; i3 = 2; }
        return new double[][]{p[i1], p[i2], p[i3], p[i4]};
    }

    /** Mean probability inside the box (its pixels, as cv2.fillPoly with the corners truncated to ints). */
    static double scoreFast(float[] pred, int pw, int ph, double[][] box) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] p : box) {
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
        }
        int x0 = clamp((int) Math.floor(minX), 0, pw - 1), x1 = clamp((int) Math.ceil(maxX), 0, pw - 1);
        int y0 = clamp((int) Math.floor(minY), 0, ph - 1), y1 = clamp((int) Math.ceil(maxY), 0, ph - 1);
        double[][] poly = new double[4][2];
        for (int k = 0; k < 4; k++) {
            poly[k][0] = (int) (box[k][0] - x0);
            poly[k][1] = (int) (box[k][1] - y0);
        }
        double sum = 0;
        int cnt = 0;
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++)
                if (inside(poly, x - x0, y - y0)) {
                    sum += pred[y * pw + x];
                    cnt++;
                }
        return cnt == 0 ? 0 : sum / cnt;
    }

    /** Point in (or on the edge of) a convex quadrilateral. */
    static boolean inside(double[][] q, double x, double y) {
        boolean pos = false, neg = false;
        for (int k = 0; k < 4; k++) {
            double[] a = q[k], b = q[(k + 1) % 4];
            double c = (b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0]);
            if (c > 1e-9) pos = true;
            else if (c < -1e-9) neg = true;
            if (pos && neg) return false;
        }
        return true;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static double shoelace(double[][] p) {
        double s = 0;
        for (int k = 0; k < p.length; k++) {
            double[] a = p[k], b = p[(k + 1) % p.length];
            s += a[0] * b[1] - b[0] * a[1];
        }
        return s / 2;
    }

    static double perimeter(double[][] p) {
        double s = 0;
        for (int k = 0; k < p.length; k++) {
            double[] a = p[k], b = p[(k + 1) % p.length];
            s += Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        return s;
    }

    /** imutils order_points: the two leftmost by y (top left, bottom left), the two rightmost by y; tl, tr, br, bl. */
    static float[] orderClockwise(float[] q) {
        Integer[] idx = {0, 1, 2, 3};
        Arrays.sort(idx, Comparator.comparingDouble(i -> q[2 * i]));
        int l0 = idx[0], l1 = idx[1], r0 = idx[2], r1 = idx[3];
        int tl = q[2 * l0 + 1] <= q[2 * l1 + 1] ? l0 : l1, bl = tl == l0 ? l1 : l0;
        int tr = q[2 * r0 + 1] <= q[2 * r1 + 1] ? r0 : r1, br = tr == r0 ? r1 : r0;
        return new float[]{q[2 * tl], q[2 * tl + 1], q[2 * tr], q[2 * tr + 1], q[2 * br], q[2 * br + 1], q[2 * bl], q[2 * bl + 1]};
    }

    // ------------------------------------------------------------------ crops and recognition

    static final class Crop {
        final int w, h;
        final int[] rgb;   // packed 0xRRGGBB
        /** Turned upright (a quad much taller than wide): its x is not along the quad's top edge. */
        boolean turned;

        Crop(int w, int h, int[] rgb) {
            this.w = w; this.h = h; this.rgb = rgb;
        }
    }

    /** rapidocr get_rotate_crop_image: perspective crop (bicubic, edges replicated), turned when much taller than wide. */
    static Crop crop(int[] argb, int w, int h, float[] q) {
        int cw = (int) Math.max(Math.hypot(q[0] - q[2], q[1] - q[3]), Math.hypot(q[4] - q[6], q[5] - q[7]));
        int ch = (int) Math.max(Math.hypot(q[0] - q[6], q[1] - q[7]), Math.hypot(q[2] - q[4], q[3] - q[5]));
        cw = Math.max(1, cw);
        ch = Math.max(1, ch);
        if (q[1] == q[3] && q[0] == q[6] && q[2] == q[4] && q[5] == q[7] && q[2] - q[0] == cw && q[7] - q[1] == ch) {
            // a straight box (nearly all of them): the transform is a whole pixel shift, where bicubic sampling gives
            // the pixel itself, so a copy (edges replicated) is the same result
            int[] px = new int[cw * ch];
            int x0 = (int) q[0], y0 = (int) q[1];
            for (int y = 0; y < ch; y++) {
                int sy = clamp(y0 + y, 0, h - 1);
                for (int x = 0; x < cw; x++) px[y * cw + x] = argb[sy * w + clamp(x0 + x, 0, w - 1)] & 0xffffff;
            }
            Crop c = new Crop(cw, ch, px);
            return ch / (double) cw >= 1.5 ? rot90(c) : c;
        }
        return warp(argb, w, h, q, cw, ch);
    }

    /** The general crop: perspective transform, bicubic. */
    static Crop warp(int[] argb, int w, int h, float[] q, int cw, int ch) {
        double[] m = homography(new double[]{0, 0, cw, 0, cw, ch, 0, ch},
                new double[]{q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7]});
        int[] px = new int[cw * ch];
        for (int y = 0; y < ch; y++)
            for (int x = 0; x < cw; x++) {
                double den = m[6] * x + m[7] * y + 1;
                double sx = (m[0] * x + m[1] * y + m[2]) / den, sy = (m[3] * x + m[4] * y + m[5]) / den;
                px[y * cw + x] = cubic(argb, w, h, sx, sy);
            }
        Crop c = new Crop(cw, ch, px);
        return ch / (double) cw >= 1.5 ? rot90(c) : c;
    }

    /** np.rot90: counter-clockwise. */
    static Crop rot90(Crop c) {
        int cw = c.w, ch = c.h;
        int[] r = new int[cw * ch];
        for (int y = 0; y < cw; y++)
            for (int x = 0; x < ch; x++) r[y * ch + x] = c.rgb[x * cw + (cw - 1 - y)];
        Crop t = new Crop(ch, cw, r);
        t.turned = true;
        return t;
    }

    /** The perspective transform taking the 4 points src to dst (8 coefficients, the 9th is 1). */
    static double[] homography(double[] src, double[] dst) {
        double[][] a = new double[8][9];
        for (int i = 0; i < 4; i++) {
            double x = src[2 * i], y = src[2 * i + 1], u = dst[2 * i], v = dst[2 * i + 1];
            a[2 * i] = new double[]{x, y, 1, 0, 0, 0, -x * u, -y * u, u};
            a[2 * i + 1] = new double[]{0, 0, 0, x, y, 1, -x * v, -y * v, v};
        }
        for (int c = 0; c < 8; c++) {
            int piv = c;
            for (int r = c + 1; r < 8; r++) if (Math.abs(a[r][c]) > Math.abs(a[piv][c])) piv = r;
            double[] t = a[c]; a[c] = a[piv]; a[piv] = t;
            for (int r = 0; r < 8; r++) {
                if (r == c || a[c][c] == 0) continue;
                double f = a[r][c] / a[c][c];
                for (int k = c; k < 9; k++) a[r][k] -= f * a[c][k];
            }
        }
        double[] m = new double[8];
        for (int i = 0; i < 8; i++) m[i] = a[i][8] / a[i][i];
        return m;
    }

    /** cv2 INTER_CUBIC (a = -0.75) with BORDER_REPLICATE; result packed RGB rounded to bytes. */
    static int cubic(int[] argb, int w, int h, double sx, double sy) {
        int ix = (int) Math.floor(sx), iy = (int) Math.floor(sy);
        double fx = sx - ix, fy = sy - iy;
        double[] wx = cw(fx), wy = cw(fy);
        double r = 0, g = 0, b = 0;
        for (int j = 0; j < 4; j++) {
            int yy = clamp(iy - 1 + j, 0, h - 1);
            for (int i = 0; i < 4; i++) {
                int xx = clamp(ix - 1 + i, 0, w - 1);
                int p = argb[yy * w + xx];
                double k = wx[i] * wy[j];
                r += k * ((p >> 16) & 255);
                g += k * ((p >> 8) & 255);
                b += k * (p & 255);
            }
        }
        return (sat(r) << 16) | (sat(g) << 8) | sat(b);
    }

    private static double[] cw(double t) {
        final double a = -0.75;
        double x0 = 1 + t, x1 = t, x2 = 1 - t, x3 = 2 - t;
        return new double[]{
                ((a * x0 - 5 * a) * x0 + 8 * a) * x0 - 4 * a,
                ((a + 2) * x1 - (a + 3)) * x1 * x1 + 1,
                ((a + 2) * x2 - (a + 3)) * x2 * x2 + 1,
                ((a * x3 - 5 * a) * x3 + 8 * a) * x3 - 4 * a};
    }

    private static int sat(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /** rapidocr resize_norm_img: 48 high keeping the ratio (at most iw wide), (x / 255 - 0.5) / 0.5, zero padded. */
    static void recInput(Crop c, int iw, float[] out, int off) {
        double ratio = c.w / (double) c.h;
        int rw = (int) Math.ceil(48 * ratio) > iw ? iw : (int) Math.ceil(48 * ratio);
        rw = Math.max(1, rw);
        Lin xs = lin(c.w, rw), ys = lin(c.h, 48);
        int plane = 48 * iw;
        for (int y = 0; y < 48; y++) {
            int y0 = ys.i0[y], y1 = ys.i1[y];
            float fy = ys.f[y];
            for (int x = 0; x < rw; x++) {
                int x0 = xs.i0[x], x1 = xs.i1[x];
                float fx = xs.f[x];
                int p00 = c.rgb[y0 * c.w + x0], p01 = c.rgb[y0 * c.w + x1], p10 = c.rgb[y1 * c.w + x0], p11 = c.rgb[y1 * c.w + x1];
                for (int ch = 0; ch < 3; ch++) {
                    int sh = bgr ? 8 * ch : 16 - 8 * ch;
                    float v = bil((p00 >> sh) & 255, (p01 >> sh) & 255, (p10 >> sh) & 255, (p11 >> sh) & 255, fx, fy);
                    out[off + ch * plane + y * iw + x] = (Math.round(v) / 255f - 0.5f) / 0.5f;
                }
            }
        }
    }

    /** CTC: best class per step, repeats and blanks (0) dropped; chars[k - 1] for class k, the last class a space. */
    /**
     * decode() for a model that already picked each step's best class: p holds (class, probability) per step. The
     * same result as decode() on the full output (ArgMax takes the first of equal maxima, as decode's loop does).
     */
    static Line decodeBest(float[] p, int off, int steps, String[] chars, float[] quad) {
        StringBuilder sb = new StringBuilder();
        int[] at = new int[steps * 2];
        double sum = 0;
        int n = 0, prev = -1;
        for (int t = 0; t < steps; t++) {
            int best = Math.round(p[off + 2 * t]);
            float bp = p[off + 2 * t + 1];
            if (best != 0 && best != prev) {
                String c = best - 1 < chars.length ? chars[best - 1] : " ";
                for (int k = 0; k < c.length() && sb.length() < at.length; k++) at[sb.length() + k] = t;
                sb.append(c);
                sum += bp;
                n++;
            }
            prev = best;
        }
        Line l = new Line(sb.toString(), n == 0 ? 0 : (float) (sum / n), n, quad);
        l.steps = Arrays.copyOf(at, Math.min(at.length, sb.length()));
        return l;
    }

    static Line decode(float[] p, int off, int steps, int classes, String[] chars, float[] quad) {
        StringBuilder sb = new StringBuilder();
        int[] at = new int[steps * 2];
        double sum = 0;
        int n = 0, prev = -1;
        for (int t = 0; t < steps; t++) {
            int best = 0;
            float bp = p[off + t * classes];
            for (int k = 1; k < classes; k++) {
                float v = p[off + t * classes + k];
                if (v > bp) { bp = v; best = k; }
            }
            if (best != 0 && best != prev) {
                String c = best - 1 < chars.length ? chars[best - 1] : " ";
                for (int k = 0; k < c.length() && sb.length() < at.length; k++) at[sb.length() + k] = t;
                sb.append(c);
                sum += bp;
                n++;
            }
            prev = best;
        }
        Line l = new Line(sb.toString(), n == 0 ? 0 : (float) (sum / n), n, quad);
        l.steps = Arrays.copyOf(at, Math.min(at.length, sb.length()));
        return l;
    }

    /**
     * For the OCR comparison: a stage fight (PvE) with nothing on it the app reads. "Overkill" is on screen during
     * a fight, and ML Kit reads it "OverkilI" or "Overkil" too, so only the start of the word is matched. The Pick One,
     * Auto Loot and item popups open over the fight with "Overkill Stage" still showing behind them (8 of the 70
     * measured frames of v210 / v211): those are kept, recognised the way the app recognises them.
     */
    public static boolean stageFightOnly(List<PickParser.Box> boxes) {
        boolean fight = false;
        for (PickParser.Box b : boxes) if (STAGE_FIGHT.matcher(b.text).find()) { fight = true; break; }
        if (!fight) return false;
        try {
            return PickParser.parse(boxes) == null && !AutoLootParser.looksLike(boxes)
                    && !DetailParser.looksLikeDetail(boxes) && !OtherItemParser.popupShown(boxes) && !pickWords(boxes);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static final java.util.regex.Pattern STAGE_FIGHT = java.util.regex.Pattern.compile("(?i)\\bover\\s?ki[l1i|]");

    /**
     * A popup's own words, for one the parsers do not take (read badly): Pick One ("The other item will be sold",
     * "Pick One"), Auto Loot ("Tap rarities"), a player's profile (its "Report" button).
     */
    private static boolean pickWords(List<PickParser.Box> boxes) {
        for (PickParser.Box b : boxes) {
            String t = b.text.toLowerCase(java.util.Locale.US).trim();
            if (t.contains("other item") || t.contains("pick one") || t.contains("tap rarities") || t.equals("report")) return true;
        }
        return false;
    }

    /** A dictionary file's lines as rapidocr reads them (only the line break removed, spaces kept). */
    public static String[] dict(String text) {
        List<String> l = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        if (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) l.remove(l.size() - 1);
        for (int i = 0; i < l.size(); i++) if (l.get(i).endsWith("\r")) l.set(i, l.get(i).substring(0, l.get(i).length() - 1));
        return l.toArray(new String[0]);
    }
}
