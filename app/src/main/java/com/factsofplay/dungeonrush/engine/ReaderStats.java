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
    /** Why each whole and part read was asked for (FrameGate.reason), counted. */
    private final java.util.Map<String, Integer> whyWhole = new java.util.HashMap<>(), whyParts = new java.util.HashMap<>();
    private int skipped, known;
    private long gateNanos;

    public void clear() {
        reads.clear();
        whyWhole.clear();
        whyParts.clear();
        skipped = known = 0;
        gateNanos = 0;
    }

    /** @param why the frame gate's reason; "(grew)" is added when parts were asked for and the Tracker read it whole */
    public void read(PaddleOcr.Result r, long ms, String why, boolean partsAsked) {
        if ("whole".equals(r.mode)) whyWhole.merge(why + (partsAsked ? " (grew)" : ""), 1, Integer::sum);
        else if ("parts".equals(r.mode)) whyParts.merge(why, 1, Integer::sum);
        read(r, ms);
    }

    public void read(PaddleOcr.Result r, long ms) {
        reads.add(new long[]{ms, "same".equals(r.mode) ? 0 : "parts".equals(r.mode) ? 1 : 2, r.lines.size(), r.cached,
                r.detPreMs + r.detRunMs + r.detPostMs, r.cropMs + r.recPreMs + r.recRunMs, r.rec2PreMs + r.rec2RunMs});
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

    /** The looking thread's CPU time for one look (the frame's thinned copy and FrameGate). */
    public void looked(long nanos) {
        gateNanos += nanos;
    }

    public int frames() {
        return reads.size() + skipped;
    }

    /** "Text reader, last 340 frames: ..., app CPU 0.42 s a second, 90 ms a frame (72 s)". */
    public String line(double wallS, long cpuMs) {
        int n = reads.size(), all = Math.max(1, frames());
        List<Long> ms = new ArrayList<>(), whole = new ArrayList<>(), dets = new ArrayList<>(), tiny = new ArrayList<>(), small = new ArrayList<>();
        int[] modes = new int[3];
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
                        + ", slowest " + ms.get(n - 1) + " ms")
                + "; skipped " + skipped + " (battle screen known " + known + "), unchanged " + modes[0] + ", read in parts "
                + modes[1] + ", read whole " + modes[2] + "; lines " + lines + ", taken from the frame before " + cached
                + String.format(Locale.US, "; a look %.1f ms; app CPU %.2f s a second, %d ms a frame (%.0f s)",
                gateNanos / 1e6 / all, cpuMs / 1000.0 / Math.max(wallS, 0.001), cpuMs / all, wallS)
                + (whyWhole.isEmpty() ? "" : "; whole reads for: " + tally(whyWhole))
                + (whyParts.isEmpty() ? "" : "; parts for: " + tally(whyParts));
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
