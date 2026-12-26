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
    /**
     * Auto-pick (FrameGate.autoPick): the reads the battle screen did not get, by the read each stands for, with the
     * nearest and farthest the frames were off the battle screen (%); its checks.
     */
    private final java.util.Map<String, Integer> autoSkipped = new java.util.HashMap<>();
    private final java.util.Map<String, double[]> autoOff = new java.util.HashMap<>();
    private int autoChecks, autoFound;
    /** The battle screen's signature (FrameGate.signatureTiles, signatureRestarts, signatureRejects): tiles, totals since the start. */
    private int signTiles, signRestarts, signRejects;
    /** Looks the frame gate held back for issue #32's rules (FrameGate.heldBack), by rule. */
    private final java.util.Map<String, Integer> held = new java.util.HashMap<>();
    private long fightNanos;
    private long gateNanos, bitmapNanos, handlerNanos;
    /** The Pick Ones' bookkeeping (kept), and the writes of the large texts that waited (Store.flush): times, CPU time, files. */
    private int keptN, savedN, savedValues;
    private long keptNanos, savedNanos, savedWallNanos;
    /** How often each tile (row by row, tilesAcross in a row) kept the battle screen from being known (issue #15). */
    private final java.util.Map<Integer, Integer> homeOffTiles = new java.util.HashMap<>();
    private int tilesAcross;
    /** What the "card changed" reads on a Pick One saw. */
    public final CardChange cards = new CardChange();
    /** The Pick Ones and how their frames were read (PickOneRead). */
    public final PickOneRead.Tally picks = new PickOneRead.Tally();
    /** The popups over an opponent's profile and how they were read (PopupRead). */
    public final PopupRead.Tally popups = new PopupRead.Tally();
    /** Whether the looks found new frames, and how old (MirrorFrames). */
    public final MirrorFrames mirror = new MirrorFrames();

    public void clear() {
        reads.clear();
        cardMs.clear();
        whyWhole.clear();
        whyParts.clear();
        skipped = known = seenAgain = estimates = 0;
        autoSkipped.clear();
        autoOff.clear();
        autoChecks = autoFound = 0;
        held.clear();
        fightNanos = 0;
        gateNanos = bitmapNanos = handlerNanos = 0;
        keptN = savedN = savedValues = 0;
        keptNanos = savedNanos = savedWallNanos = 0;
        homeOffTiles.clear();
        cards.clear();
        picks.clear();
        popups.clear();
        mirror.clear();
    }

    /** @param why the frame gate's reason; "(grew)" is added when parts were asked for and the Tracker read it whole */
    public void read(PaddleOcr.Result r, long ms, String why, boolean partsAsked) {
        if ("whole".equals(r.mode)) whyWhole.merge(why + (partsAsked ? " (grew)" : ""), 1, Integer::sum);
        else if ("parts".equals(r.mode)) whyParts.merge(why, 1, Integer::sum);
        read(r, ms);
    }

    public void read(PaddleOcr.Result r, long ms) {
        reads.add(new long[]{ms, "same".equals(r.mode) ? 0 : "parts".equals(r.mode) ? 1 : "cards".equals(r.mode) ? 3 : "popup".equals(r.mode) ? 4 : 2, r.lines.size(), r.cached,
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

    /**
     * ... because auto-pick is on and the frame was taken for the battle screen (FrameGate.autoPickWhy).
     *
     * @param off how far it was off the battle screen, in % of its calm tiles (FrameGate.autoPickOff)
     */
    public void autoPickSkipped(String why, double off) {
        skipped++;
        autoSkipped.merge(why, 1, Integer::sum);
        double[] r = autoOff.get(why);
        if (r == null) autoOff.put(why, new double[]{off, off});
        else {
            r[0] = Math.min(r[0], off);
            r[1] = Math.max(r[1], off);
        }
    }

    /**
     * A frame the gate did not read (FrameGate SKIP, WAIT or HOME), as the gate said.
     *
     * @param home  the battle screen was back (HOME)
     * @param auto  FrameGate.autoPickWhy: the read auto-pick left out; null: none
     * @param off   FrameGate.autoPickOff
     */
    public void unread(boolean home, String auto, double off) {
        if (auto != null) autoPickSkipped(auto, off);
        else if (home) known();
        else skipped();
    }

    /** A look the gate held back (FrameGate.heldBack: "after the app's tap", "a moving screen"); null: none. */
    public void heldBack(String why) {
        if (why != null) held.merge(why, 1, Integer::sum);
    }

    /** The battle screen's signature as the gate has it now: tiles in it, restarts and rejected battle reads since the start. */
    public void signature(int tiles, int restarts, int rejects) {
        signTiles = tiles;
        signRestarts = restarts;
        signRejects = rejects;
    }

    /** The battle screen read while auto-pick is on, to find a popup taken for it (FrameGate.AUTO_CHECK): found one. */
    public void autoPickCheck(boolean found) {
        autoChecks++;
        if (found) autoFound++;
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

    /** A Pick One's bookkeeping (the build, the last Pick One, its history, the auto-pick's tap), with its CPU time. */
    public void kept(long nanos) {
        keptN++;
        keptNanos += nanos;
    }

    /**
     * The large texts that waited were written (Store.flush): how many files, the CPU time it took and the wall time
     * (with the waits for the disk, which the CPU time leaves out).
     */
    public void saved(int values, long nanos, long wallNanos) {
        savedN++;
        savedValues += values;
        savedNanos += nanos;
        savedWallNanos += wallNanos;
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
        int[] modes = new int[5];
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
                + modes[1] + ", read whole " + modes[2] + (modes[3] > 0 ? ", Pick One cards alone " + modes[3] : "")
                + (modes[4] > 0 ? ", popups alone " + modes[4] : "") + "; lines " + lines + ", taken from the frame before " + cached
                + String.format(Locale.US, "; a look %.1f ms; app CPU %.2f s a second, %d ms a frame (%.0f s)",
                gateNanos / 1e6 / all, cpuMs / 1000.0 / Math.max(wallS, 0.001), cpuMs / all, wallS)
                + (whyWhole.isEmpty() ? "" : "; whole reads for: " + tally(whyWhole))
                + (whyParts.isEmpty() ? "" : "; parts for: " + tally(whyParts))
                + autoPart()
                + (held.isEmpty() ? "" : "; looks held back, not read: " + tally(held))
                + (signTiles == 0 && signRestarts == 0 && signRejects == 0 ? "" : "; battle screen signature " + signTiles
                + " tiles, since the start restarts " + signRestarts + ", rejected learns " + signRejects)
                + offTiles()
                + cards.part()
                + picks.part(cpuMs)
                + popups.part()
                + mirror.part()
                + (keptN == 0 && savedN == 0 ? "" : String.format(Locale.US, "; Pick One bookkeeping %d ms (%d times), large texts written %d times (%d files, %d ms CPU, %d ms wall)",
                keptNanos / 1_000_000, keptN, savedN, savedValues, savedNanos / 1_000_000, savedWallNanos / 1_000_000))
                + String.format(Locale.US, "; looking thread: looks %.1f s, bitmaps %.1f s, screen handlers %.1f s",
                gateNanos / 1e9, bitmapNanos / 1e9, handlerNanos / 1e9)
                + (estimates == 0 ? "" : String.format(Locale.US, "; PvP estimates %d, their fights %.1f s on the looking thread", estimates, fightNanos / 1e9));
    }

    /**
     * "; auto-pick, battle screen not read 40 (small change (off 0.0-3.8%) 30, ...), checks 1, a screen found by them 0".
     */
    private String autoPart() {
        if (autoSkipped.isEmpty() && autoChecks == 0) return "";
        int n = 0;
        java.util.Map<String, Integer> shown = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, Integer> e : autoSkipped.entrySet()) {
            n += e.getValue();
            double[] r = autoOff.get(e.getKey());
            shown.put(e.getKey() + String.format(Locale.US, "; off %.1f-%.1f%%", r[0], r[1]), e.getValue());
        }
        return "; auto-pick, battle screen not read " + n + (shown.isEmpty() ? "" : " (" + tally(shown) + ")")
                + ", checks " + autoChecks + ", a screen found by them " + autoFound;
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
