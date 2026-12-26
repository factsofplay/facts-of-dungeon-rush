package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * PP-OCR on a stream of frames, doing only the work a frame needs (detection alone costs about 270 ms a frame on the maintainer's
 * phone, v223, however many lines a cache spares from reading):
 *
 * - nothing changed since the lines were read (every 64 x 64 tile within FrameDiff.TOL of the frame they were read
 *   on): the lines are kept, no model runs;
 * - some tiles changed: detection runs on those parts only, each with MARGIN detection pixels of context around it
 *   (cut on 32 pixel steps, so the input there is the whole input's, detInputRegion); lines found on a changed tile or
 *   inside a part (off its context band) replace the old ones there, the rest of the old lines stay; lines whose crop
 *   is unchanged are not read again (RecCache);
 * - the changed parts cover more than WHOLE_SHARE of the input, or a new line reaches a part's edge (its text may run
 *   on beyond it): the whole frame is read anew.
 *
 * Desktop, the 40 frames of 2026-12-10, setting t1600_reread98_c8 (fp32): each frame read, then read again with a
 * rectangle of another frame pasted in (at the same place, at random): tracker / whole read of the changed frame,
 * median ms: unchanged 5 / 485, 160 x 60 pasted 42 / 522, 300 x 120 58 / 511, 500 x 400 123 / 508, 900 x 900
 * 230 / 505. Labelled lines away from the paste read as right as on the unchanged frame (97.6 to 98.3%; the whole
 * read of the changed frame 96.8 to 97.8%: recognition batches lines of similar width together, so a line's padding
 * and with it its reading can change when other lines change); labelled lines inside the paste (from the other
 * frame's labels) 95.5% (67 lines) and 97.1% (277) against 94.0% and 94.2% for the whole read. 2 of the 160 pasted
 * frames were read as a whole for a line still reaching a part's edge.
 *
 * The maintainer's phone, v228, 40 bench frames each with the frame captured after it (0.3 to 1.4 s later): 2 unchanged (8 ms),
 * 12 read in parts (17 to 362 ms), 26 as a whole (changed parts over half the frame); median 517 ms against 840 for
 * whole reads; against the whole read 5 lines missing, 6 extra of 1406. The game animates nearly everywhere (glows
 * around item icons, damage numbers, the fight behind the popups): of 300 captured pairs 16 were unchanged, and the
 * changed tiles lie scattered, so their parts (with their margins) often cover over half the frame. A larger change
 * tolerance (40, 64) or smaller tiles and margins did not change that much on those pairs (desktop).
 *
 * The frame the lines stand for is kept tile by tile: a changed tile is copied in when its part is read, an unchanged
 * one keeps its old pixels, so a slow change (a fade) adds up until its tile counts as changed.
 *
 * Which frames come here at all is FrameGate's decision; it may name tiles whose changes are to be left out (the fight
 * behind a popup): they keep their old lines and pixels until a frame is read without leaving them out. keep() and
 * back() hold the state of two screens (FrameGate's HOME and BACK), so that returning to one needs no reading.
 */
public final class Tracker {
    /** Detection input pixels of context on each side of a changed part (about 110 frame pixels at 1600). */
    static final int MARGIN = 64;
    /** Side of the tiles compared (frame pixels). */
    static final int TILE = FrameDiff.TILE;
    /**
     * Two overlapping parts become one only if the rectangle around both is at most this much bigger than the two.
     * On the maintainer's frame pairs (v228) keeping them apart did not pay: smaller parts more often cut a line and grew, 32 pixel
     * tiles and a 32 or 16 pixel margin did not either (desktop, 13 pairs): so overlapping parts always merge.
     */
    static final double MERGE_SLACK = Double.MAX_VALUE;
    /** Changed parts covering more of the detection input than this: the whole frame is read anew. */
    static final double WHOLE_SHARE = 0.5;
    /** A new line closer than this (detection pixels) to a part's inner edge may be cut there. */
    static final int EDGE = 2;
    /** How many times parts may grow around lines reaching their edges before the whole frame is read. */
    static final int GROW = 2;

    private int[] base;
    private int bw, bh;
    private PaddleOcr.Config cfg;
    private List<PaddleOcr.Line> lines = new ArrayList<>();
    private List<PaddleOcr.Crop> crops = new ArrayList<>();
    private final PaddleOcr.RecCache cache = new PaddleOcr.RecCache();
    /**
     * A frame was handed to the handlers without this Tracker (a Pick One read by its cards, PickOneRead): its lines
     * and picture are of an older frame. Tiles left out (ignored) would hand those old lines on as this frame's, so
     * the next read leaves none out until a read or back() brings lines and picture of the screen on.
     */
    private boolean behind;

    /** A frame was read without this Tracker: see behind. */
    public void behind() {
        behind = true;
    }

    public void reset() {
        behind = false;
        base = null;
        java.util.Arrays.fill(keptBase, null);
        lines = new ArrayList<>();
        crops = new ArrayList<>();
        cache.clear();
    }

    /** The slots of keep() and back(): the idle screen (FrameGate HOME) and the screen seen before (BACK). */
    public static final int HOME = 0, SEEN = 1;

    private final int[][] keptBase = new int[2][];
    private final List<?>[] keptLines = new List<?>[2], keptCrops = new List<?>[2];

    public void keep() {
        keep(HOME);
    }

    /**
     * Keeps the last frame's state for back(slot), in place of what the slot held. Its pixels are not copied here: a
     * whole read takes new ones, and a read in parts copies them before it changes any (issue #20: a read in parts of
     * the next screen wrote into the kept picture, back() then paired that screen's picture with the kept screen's
     * lines, and the next frames looked unchanged and kept those lines).
     */
    public void keep(int slot) {
        if (behind) {
            // the lines are not the screen's on: nothing to come back to
            keptBase[slot] = null;
            keptLines[slot] = keptCrops[slot] = null;
            return;
        }
        keptBase[slot] = base;
        keptLines[slot] = lines;
        keptCrops[slot] = crops;
    }

    public void back() {
        back(HOME);
    }

    /** The screen kept in the slot is on again: the next frame is compared with it. */
    @SuppressWarnings("unchecked")
    public void back(int slot) {
        int[] b = keptBase[slot];
        if (b == null || b.length != bw * bh) return;
        behind = false;
        base = b;
        lines = (List<PaddleOcr.Line>) keptLines[slot];
        crops = (List<PaddleOcr.Crop>) keptCrops[slot];
    }

    /** The lines of the screen kept in the slot, of a frame this size; null: none. */
    @SuppressWarnings("unchecked")
    public List<PaddleOcr.Line> kept(int slot, int w, int h) {
        return keptBase[slot] == null || bw != w || bh != h ? null : (List<PaddleOcr.Line>) keptLines[slot];
    }

    private boolean kept(int[] b) {
        for (int[] k : keptBase) if (k == b) return true;
        return false;
    }

    public PaddleOcr.Result read(int[] argb, int w, int h, PaddleOcr.Config cfg, PaddleOcr.Runner det,
                                 PaddleOcr.Runner rec, String[] chars, PaddleOcr.Runner rec2, String[] chars2) throws Exception {
        return read(argb, w, h, cfg, det, rec, chars, rec2, chars2, null);
    }

    /** @param ignored tiles (TILE, row by row) whose changes do not count in this frame, or null */
    public PaddleOcr.Result read(int[] argb, int w, int h, PaddleOcr.Config cfg, PaddleOcr.Runner det,
                                 PaddleOcr.Runner rec, String[] chars, PaddleOcr.Runner rec2, String[] chars2,
                                 boolean[] ignored) throws Exception {
        long t0 = System.nanoTime();
        if (behind) ignored = null;
        behind = false;
        PaddleOcr.Result r = new PaddleOcr.Result();
        int[] size = PaddleOcr.detSize(w, h, cfg.limitType, cfg.side);
        int dw = size[0], dh = size[1], f = cfg.chroma;
        if (base == null || bw != w || bh != h || this.cfg != cfg) return whole(argb, w, h, cfg, det, rec, chars, rec2, chars2, r, t0, "first frame");
        if (f <= 1 || PaddleOcr.bgr || dw % f != 0 || dh % f != 0 || 32 % f != 0)
            return whole(argb, w, h, cfg, det, rec, chars, rec2, chars2, r, t0, "colour blocks off the 32 pixel steps");
        boolean[] changed = FrameDiff.changedTiles(base, argb, w, h, TILE);
        int tx = (w + TILE - 1) / TILE, ty = (h + TILE - 1) / TILE;
        if (ignored != null && ignored.length == changed.length)
            for (int i = 0; i < changed.length; i++) if (ignored[i]) changed[i] = false;
        int n = 0;
        for (boolean b : changed) if (b) n++;
        r.changedTiles = n;
        if (n == 0) {
            r.mode = "same";
            r.lines.addAll(lines);
            r.boxes = lines.size();
            r.cached = lines.size();
            r.totalMs = Math.round((System.nanoTime() - t0) / 1e6);
            return r;
        }
        // the parts: changed tiles grouped (touching, corners too), each grown by MARGIN detection pixels and cut on
        // 32 pixel steps; overlapping parts merged
        List<int[]> parts = new ArrayList<>();
        for (int[] g : groups(changed, tx, ty)) {
            int x0 = g[0] * TILE, y0 = g[1] * TILE;
            int x1 = Math.min(w, (g[2] + 1) * TILE), y1 = Math.min(h, (g[3] + 1) * TILE);
            int rx0 = Math.max(0, floor32((int) Math.floor(x0 * (double) dw / w) - MARGIN));
            int ry0 = Math.max(0, floor32((int) Math.floor(y0 * (double) dh / h) - MARGIN));
            int rx1 = Math.min(dw, ceil32((int) Math.ceil(x1 * (double) dw / w) + MARGIN));
            int ry1 = Math.min(dh, ceil32((int) Math.ceil(y1 * (double) dh / h) + MARGIN));
            parts.add(new int[]{rx0, ry0, rx1, ry1});
        }
        merge(parts);
        // detection on each part; new lines kept where they belong to the part. A kept line reaching a part's edge
        // (its text may run on beyond it): that part grows around it and the parts are read again (GROW times at most)
        List<float[]> fresh = new ArrayList<>();
        long area = 0;
        for (int round = 0; ; round++) {
            area = 0;
            for (int[] p : parts) area += (long) (p[2] - p[0]) * (p[3] - p[1]);
            if (area > WHOLE_SHARE * dw * dh)
                return whole(argb, w, h, cfg, det, rec, chars, rec2, chars2, r, t0, "changed parts " + Math.round(100.0 * area / dw / dh) + "% of the frame");
            fresh.clear();
            int[] grow = null;
            parts:
            for (int[] p : parts) {
                List<float[]> qs = PaddleOcr.detect(argb, w, h, cfg, det, r, p[0], p[1], p[2] - p[0], p[3] - p[1]);
                // the part's inner area (in frame pixels): off a MARGIN wide band on the sides not on the frame's edge
                double sx = w / (double) dw, sy = h / (double) dh;
                double ix0 = (p[0] == 0 ? 0 : p[0] + MARGIN) * sx, iy0 = (p[1] == 0 ? 0 : p[1] + MARGIN) * sy;
                double ix1 = (p[2] == dw ? dw : p[2] - MARGIN) * sx, iy1 = (p[3] == dh ? dh : p[3] - MARGIN) * sy;
                double ex0 = p[0] == 0 ? -1 : (p[0] + EDGE) * sx, ey0 = p[1] == 0 ? -1 : (p[1] + EDGE) * sy;
                double ex1 = p[2] == dw ? w + 1 : (p[2] - EDGE) * sx, ey1 = p[3] == dh ? h + 1 : (p[3] - EDGE) * sy;
                for (float[] q : qs) {
                    double[] b = bounds(q);
                    double cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2;
                    boolean mine = onChanged(changed, tx, ty, b) || (cx >= ix0 && cx < ix1 && cy >= iy0 && cy < iy1);
                    if (!mine) continue;
                    if (b[0] <= ex0 || b[1] <= ey0 || b[2] >= ex1 || b[3] >= ey1) {
                        grow = new int[]{
                                Math.min(p[0], Math.max(0, floor32((int) Math.floor(b[0] / sx) - MARGIN))),
                                Math.min(p[1], Math.max(0, floor32((int) Math.floor(b[1] / sy) - MARGIN))),
                                Math.max(p[2], Math.min(dw, ceil32((int) Math.ceil(b[2] / sx) + MARGIN))),
                                Math.max(p[3], Math.min(dh, ceil32((int) Math.ceil(b[3] / sy) + MARGIN)))};
                        parts.remove(p);
                        break parts;
                    }
                    // parts may overlap: a line found by two of them is kept once
                    if (!underANew(b, fresh)) fresh.add(q);
                }
            }
            if (grow == null) break;
            if (round == GROW)
                return whole(argb, w, h, cfg, det, rec, chars, rec2, chars2, r, t0, "a new line still reaches a part's edge after growing it " + GROW + " times");
            parts.add(grow);
            merge(parts);
            r.grown++;
        }
        // old lines stay unless they sit on a changed tile, inside a part, or under a new line
        List<PaddleOcr.Line> oldLines = new ArrayList<>();
        List<PaddleOcr.Crop> oldCrops = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PaddleOcr.Line l = lines.get(i);
            double[] b = bounds(l.quad);
            if (onChanged(changed, tx, ty, b) || insideAPart(b, parts, w, h, dw, dh) || underANew(b, fresh)) continue;
            oldLines.add(l);
            oldCrops.add(crops.get(i));
        }
        r.mode = "parts";
        r.parts = parts.size();
        r.why = parts.size() + " part" + (parts.size() == 1 ? "" : "s") + ", " + Math.round(100.0 * area / dw / dh) + "% of the frame";
        PaddleOcr.Result fr = new PaddleOcr.Result();
        PaddleOcr.Crop[] freshCrops = PaddleOcr.readLines(argb, w, h, fresh, cfg, rec, chars, rec2, chars2, cache, fr);
        for (int i = 0; i < oldLines.size(); i++) cache.put(oldCrops.get(i), oldLines.get(i));
        cache.endFrame();
        r.cached = fr.cached + oldLines.size();
        r.reread = fr.reread;
        r.rec2PreMs = fr.rec2PreMs;
        r.rec2RunMs = fr.rec2RunMs;
        r.cropMs = fr.cropMs;
        r.recPreMs = fr.recPreMs;
        r.recRunMs = fr.recRunMs;
        // all lines in reading order (as PaddleOcr.boxes sorts them)
        List<Object[]> all = new ArrayList<>();
        for (int i = 0; i < oldLines.size(); i++) all.add(new Object[]{oldLines.get(i), oldCrops.get(i)});
        for (int i = 0; i < fresh.size(); i++) all.add(new Object[]{fr.lines.get(i), freshCrops[i]});
        order(all);
        lines = new ArrayList<>();
        crops = new ArrayList<>();
        for (Object[] e : all) {
            lines.add((PaddleOcr.Line) e[0]);
            crops.add((PaddleOcr.Crop) e[1]);
        }
        r.lines.addAll(lines);
        r.boxes = lines.size();
        // the changed tiles now stand for this frame; the kept screen's picture stays as it was
        if (kept(base)) base = base.clone();
        for (int j = 0; j < ty; j++)
            for (int i = 0; i < tx; i++) {
                if (!changed[j * tx + i]) continue;
                int x0 = i * TILE, x1 = Math.min(w, x0 + TILE);
                for (int y = j * TILE; y < Math.min(h, (j + 1) * TILE); y++)
                    System.arraycopy(argb, y * w + x0, base, y * w + x0, x1 - x0);
            }
        r.totalMs = Math.round((System.nanoTime() - t0) / 1e6);
        return r;
    }

    private PaddleOcr.Result whole(int[] argb, int w, int h, PaddleOcr.Config cfg, PaddleOcr.Runner det,
                                   PaddleOcr.Runner rec, String[] chars, PaddleOcr.Runner rec2, String[] chars2,
                                   PaddleOcr.Result r, long t0, String why) throws Exception {
        // a fresh result: times of a part read before falling back are not this frame's reading
        PaddleOcr.Result o = new PaddleOcr.Result();
        o.changedTiles = r.changedTiles;
        o.mode = "whole";
        o.why = why;
        int[] size = PaddleOcr.detSize(w, h, cfg.limitType, cfg.side);
        List<float[]> quads = PaddleOcr.detect(argb, w, h, cfg, det, o, 0, 0, size[0], size[1]);
        o.boxes = quads.size();
        PaddleOcr.Crop[] cs = PaddleOcr.readLines(argb, w, h, quads, cfg, rec, chars, rec2, chars2, cache, o);
        cache.endFrame();
        lines = new ArrayList<>(o.lines);
        crops = new ArrayList<>(java.util.Arrays.asList(cs));
        base = argb.clone();
        bw = w;
        bh = h;
        this.cfg = cfg;
        o.totalMs = Math.round((System.nanoTime() - t0) / 1e6);
        return o;
    }

    private static int floor32(int v) {
        return Math.floorDiv(v, 32) * 32;
    }

    private static int ceil32(int v) {
        return -Math.floorDiv(-v, 32) * 32;
    }

    /** Groups of changed tiles touching each other (8 neighbours): {i0, j0, i1, j1} each, inclusive. */
    static List<int[]> groups(boolean[] changed, int tx, int ty) {
        int[] label = new int[changed.length];
        java.util.Arrays.fill(label, -1);
        List<int[]> out = new ArrayList<>();
        int[] stack = new int[changed.length];
        for (int s = 0; s < changed.length; s++) {
            if (!changed[s] || label[s] >= 0) continue;
            int[] g = {s % tx, s / tx, s % tx, s / tx};
            int sp = 0;
            stack[sp++] = s;
            label[s] = out.size();
            while (sp > 0) {
                int p = stack[--sp], i = p % tx, j = p / tx;
                g[0] = Math.min(g[0], i);
                g[1] = Math.min(g[1], j);
                g[2] = Math.max(g[2], i);
                g[3] = Math.max(g[3], j);
                for (int dj = -1; dj <= 1; dj++)
                    for (int di = -1; di <= 1; di++) {
                        int ni = i + di, nj = j + dj;
                        if (ni < 0 || nj < 0 || ni >= tx || nj >= ty) continue;
                        int q = nj * tx + ni;
                        if (changed[q] && label[q] < 0) {
                            label[q] = out.size();
                            stack[sp++] = q;
                        }
                    }
            }
            out.add(g);
        }
        return out;
    }

    /**
     * Merges overlapping rectangles {x0, y0, x1, y1} (in place) until none overlap, except where the rectangle around
     * two would be more than MERGE_SLACK times their two areas (those stay two, overlapping).
     */
    static void merge(List<int[]> rs) {
        boolean again = true;
        while (again) {
            again = false;
            outer:
            for (int a = 0; a < rs.size(); a++)
                for (int b = a + 1; b < rs.size(); b++) {
                    int[] p = rs.get(a), q = rs.get(b);
                    if (p[0] < q[2] && q[0] < p[2] && p[1] < q[3] && q[1] < p[3]) {
                        int[] u = {Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.max(p[2], q[2]), Math.max(p[3], q[3])};
                        if (area(u) > MERGE_SLACK * (area(p) + area(q))) continue;
                        rs.set(a, u);
                        rs.remove(b);
                        again = true;
                        break outer;
                    }
                }
        }
    }

    private static long area(int[] r) {
        return (long) (r[2] - r[0]) * (r[3] - r[1]);
    }

    static double[] bounds(float[] q) {
        double x0 = Math.min(Math.min(q[0], q[2]), Math.min(q[4], q[6])), x1 = Math.max(Math.max(q[0], q[2]), Math.max(q[4], q[6]));
        double y0 = Math.min(Math.min(q[1], q[3]), Math.min(q[5], q[7])), y1 = Math.max(Math.max(q[1], q[3]), Math.max(q[5], q[7]));
        return new double[]{x0, y0, x1, y1};
    }

    private static boolean onChanged(boolean[] changed, int tx, int ty, double[] b) {
        int i0 = Math.max(0, (int) (b[0] / TILE)), i1 = Math.min(tx - 1, (int) (b[2] / TILE));
        int j0 = Math.max(0, (int) (b[1] / TILE)), j1 = Math.min(ty - 1, (int) (b[3] / TILE));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) if (changed[j * tx + i]) return true;
        return false;
    }

    private static boolean insideAPart(double[] b, List<int[]> parts, int w, int h, int dw, int dh) {
        double cx = (b[0] + b[2]) / 2 * dw / w, cy = (b[1] + b[3]) / 2 * dh / h;
        for (int[] p : parts) {
            double ix0 = p[0] == 0 ? 0 : p[0] + MARGIN, iy0 = p[1] == 0 ? 0 : p[1] + MARGIN;
            double ix1 = p[2] == dw ? dw : p[2] - MARGIN, iy1 = p[3] == dh ? dh : p[3] - MARGIN;
            if (cx >= ix0 && cx < ix1 && cy >= iy0 && cy < iy1) return true;
        }
        return false;
    }

    /** Overlaps a new line by more than a third of the smaller of the two. */
    private static boolean underANew(double[] b, List<float[]> fresh) {
        for (float[] q : fresh) {
            double[] c = bounds(q);
            double ix = Math.min(b[2], c[2]) - Math.max(b[0], c[0]), iy = Math.min(b[3], c[3]) - Math.max(b[1], c[1]);
            if (ix <= 0 || iy <= 0) continue;
            double small = Math.min((b[2] - b[0]) * (b[3] - b[1]), (c[2] - c[0]) * (c[3] - c[1]));
            if (ix * iy > small / 3) return true;
        }
        return false;
    }

    /** PaddleOcr.boxes' order: by top left y then x, then one pass swapping neighbours on the same line. */
    private static void order(List<Object[]> all) {
        all.sort((a, b) -> {
            float[] p = ((PaddleOcr.Line) a[0]).quad, q = ((PaddleOcr.Line) b[0]).quad;
            return p[1] != q[1] ? Float.compare(p[1], q[1]) : Float.compare(p[0], q[0]);
        });
        for (int i = 0; i < all.size() - 1; i++) {
            float[] a = ((PaddleOcr.Line) all.get(i)[0]).quad, b = ((PaddleOcr.Line) all.get(i + 1)[0]).quad;
            if (Math.abs(b[1] - a[1]) < 10 && b[0] < a[0]) {
                Object[] t = all.get(i);
                all.set(i, all.get(i + 1));
                all.set(i + 1, t);
            }
        }
    }
}
