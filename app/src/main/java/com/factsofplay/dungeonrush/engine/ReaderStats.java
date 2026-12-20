package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The log's "Text reader" line: what a block of frames cost. A frame is one the screen gave and the app looked at,
 * read or not; the times are those of the frames that were read. A block ends after BLOCK_MS, so its CPU time per
 * second stands next to the battery and thermal values of about the same stretch as before 1.1.2 (100 frames, all
 * read, in 72 to 79 s).
 */
public final class ReaderStats {
    public static final long BLOCK_MS = 72_000;

    private final List<long[]> reads = new ArrayList<>();
    /** How long each Pick One card read took (PickOneRead.read), whether its reading stood or the frame was read whole after it. */
    private final List<Long> cardMs = new ArrayList<>();
    /** Why each whole and part read was asked for (FrameGate.reason), counted. */
    private final java.util.Map<String, Integer> whyWhole = new java.util.HashMap<>(), whyParts = new java.util.HashMap<>();
    private int skipped, known, seenAgain, estimates;
    private long fightNanos;
    private long gateNanos, bitmapNanos, handlerNanos;
    /** How often each tile (row by row, tilesAcross in a row) kept the battle screen from being known (issue #15). */
    private final java.util.Map<Integer, Integer> homeOffTiles = new java.util.HashMap<>();
    private int tilesAcross;
    /** What the "card changed" reads on a Pick One saw. */
    public final CardChange cards = new CardChange();
    /** The Pick Ones and how their frames were read (PickOneRead). */
    public final PickOneRead.Tally picks = new PickOneRead.Tally();
    /** Whether the looks found new frames, and how old (MirrorFrames). */
    public final MirrorFrames mirror = new MirrorFrames();

    public void clear() {
        reads.clear();
        cardMs.clear();
        whyWhole.clear();
        whyParts.clear();
        skipped = known = seenAgain = estimates = 0;
        fightNanos = 0;
        gateNanos = bitmapNanos = handlerNanos = 0;
        homeOffTiles.clear();
        cards.clear();
        picks.clear();
        mirror.clear();
    }

    /** @param why the frame gate's reason; "(grew)" is added when parts were asked for and the Tracker read it whole */
    public void read(PaddleOcr.Result r, long ms, String why, boolean partsAsked) {
        if ("whole".equals(r.mode)) whyWhole.merge(why + (partsAsked ? " (grew)" : ""), 1, Integer::sum);
        else if ("parts".equals(r.mode)) whyParts.merge(why, 1, Integer::sum);
        read(r, ms);
    }

    public void read(PaddleOcr.Result r, long ms) {
        reads.add(new long[]{ms, "same".equals(r.mode) ? 0 : "parts".equals(r.mode) ? 1 : "cards".equals(r.mode) ? 3 : 2, r.lines.size(), r.cached,
                r.detPreMs + r.detRunMs + r.detPostMs, r.cropMs + r.recPreMs + r.recRunMs, r.rec2PreMs + r.rec2RunMs});
    }

    /** A Pick One's cards read alone, in ms (its frame's read() follows with the reading handed on). */
    public void cardRead(long ms) {
        cardMs.add(ms);
    }

    /** A frame looked at and not read. */
    public void skipped() {
        skipped++;
    }

    /** ... because the battle screen was back, with its lines kept from before. */
    public void known() {
        skipped++;
        known++;
    }

    /** ... because the screen seen before was back (FrameGate BACK: an opponent's profile after an item popup), its lines kept. */
    public void back() {
        skipped++;
        seenAgain++;
    }

    /**
     * A PvP estimate's fight simulations, with the CPU time of the thread that ran them (the looking thread): issue #23,
     * the profile is estimated again after each of its item popups is read.
     */
    public void fights(long nanos) {
        estimates++;
        fightNanos += nanos;
    }

    /** The looking thread's CPU time for one look (the frame's thinned copy and FrameGate). */
    public void looked(long nanos) {
        gateNanos += nanos;
    }

    /** The looking thread's CPU time for turning a frame to be read into a bitmap. */
    public void bitmap(long nanos) {
        bitmapNanos += nanos;
    }

    /** The looking thread's CPU time for handing a read frame (or its lines once more) to the screen handlers. */
    public void handled(long nanos) {
        handlerNanos += nanos;
    }

    /** A read for "home off 2-10%" or "10-35%": the tiles (FrameGate.homeOffTiles) where it was not the battle screen. */
    public void homeOff(int[] tiles, int across) {
        if (tiles == null || across <= 0) return;
        tilesAcross = across;
        for (int t : tiles) homeOffTiles.merge(t, 1, Integer::sum);
    }

    public int frames() {
        return reads.size() + skipped;
    }

    /** "Text reader, last 340 frames: ..., app CPU 0.42 s a second, 90 ms a frame (72 s)". */
    public String line(double wallS, long cpuMs) {
        int n = reads.size(), all = Math.max(1, frames());
        List<Long> ms = new ArrayList<>(), whole = new ArrayList<>(), dets = new ArrayList<>(), tiny = new ArrayList<>(), small = new ArrayList<>();
        int[] modes = new int[4];
        long lines = 0, cached = 0;
        for (long[] e : reads) {
            ms.add(e[0]);
            modes[(int) e[1]]++;
            if (e[1] == 2) {
                whole.add(e[0]);
                dets.add(e[4]);
                tiny.add(e[5]);
                small.add(e[6]);
            }
            lines += e[2];
            cached += e[3];
        }
        Collections.sort(ms);
        return "Text reader, last " + frames() + " frames: "
                + (n == 0 ? "none read" : "median " + ms.get(n / 2) + " ms"
                        + (whole.isEmpty() ? "" : " (whole reads " + mid(whole) + ": detection " + mid(dets) + ", tiny reader "
                        + mid(tiny) + ", small reader " + mid(small) + ")")
                        + (cardMs.isEmpty() ? "" : " (Pick One card reads " + mid(new ArrayList<>(cardMs)) + " ms, " + cardMs.size() + " of them)")
                        + ", slowest " + ms.get(n - 1) + " ms")
                + "; skipped " + skipped + " (battle screen known " + known + (seenAgain > 0 ? ", screen seen before " + seenAgain : "")
                + "), unchanged " + modes[0] + ", read in parts "
                + modes[1] + ", read whole " + modes[2] + (modes[3] > 0 ? ", Pick One cards alone " + modes[3] : "") + "; lines " + lines + ", taken from the frame before " + cached
                + String.format(Locale.US, "; a look %.1f ms; app CPU %.2f s a second, %d ms a frame (%.0f s)",
                gateNanos / 1e6 / all, cpuMs / 1000.0 / Math.max(wallS, 0.001), cpuMs / all, wallS)
                + (whyWhole.isEmpty() ? "" : "; whole reads for: " + tally(whyWhole))
                + (whyParts.isEmpty() ? "" : "; parts for: " + tally(whyParts))
                + offTiles()
                + cards.part()
                + picks.part(cpuMs)
                + mirror.part()
                + String.format(Locale.US, "; looking thread: looks %.1f s, bitmaps %.1f s, screen handlers %.1f s",
                gateNanos / 1e9, bitmapNanos / 1e9, handlerNanos / 1e9)
                + (estimates == 0 ? "" : String.format(Locale.US, "; PvP estimates %d, their fights %.1f s on the looking thread", estimates, fightNanos / 1e9));
    }

    /** The tiles most often off: "; battle screen off at (64 px tiles, x,y): 640,192 12, 0,2560 9" (8 at most). */
    private String offTiles() {
        if (homeOffTiles.isEmpty()) return "";
        List<java.util.Map.Entry<Integer, Integer>> l = new ArrayList<>(homeOffTiles.entrySet());
        l.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey() - b.getKey() : b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder("; battle screen off at (" + Tracker.TILE + " px tiles, x,y):");
        for (int i = 0; i < Math.min(8, l.size()); i++) {
            int t = l.get(i).getKey();
            sb.append(i > 0 ? "," : "").append(' ').append(t % tilesAcross * Tracker.TILE).append(',')
                    .append(t / tilesAcross * Tracker.TILE).append(' ').append(l.get(i).getValue());
        }
        return sb.toString();
    }

    /** "another screen 12, safety 4": the most first, then by name. */
    static String tally(java.util.Map<String, Integer> m) {
        List<java.util.Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet());
        l.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : l) sb.append(sb.length() > 0 ? ", " : "").append(e.getKey().replace("; ", " (") .concat(e.getKey().contains("; ") ? ")" : "")).append(' ').append(e.getValue());
        return sb.toString();
    }

    private static long mid(List<Long> l) {
        Collections.sort(l);
        return l.get(l.size() / 2);
    }
}
