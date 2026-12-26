package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * An item or pet popup over an opponent's profile read by the popup alone (issue #37). In the 1.1.16 recording (PvP
 * minutes of 25.12.2026) the reads that found such a popup were whole ones, more than half of each spent on the dimmed
 * profile around it, whose lines were kept from its own read a moment before.
 *
 * - Where: PopupArea, from the frame gate's thinned copies, before any model runs. No popup found: read as before.
 * - What: detection on that part of the whole frame's detection input (the same scale and steps as a whole read, as the
 *   Tracker's parts) and the readers on the lines found there. Around it the kept profile's lines stand, those whose
 *   tiles still show the profile (PopupArea.stands): the handlers get a frame's words as before.
 * - Safety net: a reading that gives no item or pet with its values, a main value under PickOneRead.MIN_SCORE, or too
 *   little left of the profile around it: the caller reads the frame as a whole, as before (Outcome.fallback).
 * - Audit: the first popup of a run and every AUDIT_EVERY-th after it is read both ways; the whole read goes to the
 *   handlers. A difference in what the handlers take from it turns the popup read off for the rest of the run.
 *
 * One thread reads (the OCR thread).
 */
public final class PopupRead {
    /** As PickOneRead's: every this many popups one is read both ways. */
    public static final int AUDIT_EVERY = PickOneRead.AUDIT_EVERY;

    private final PaddleOcr.RecCache cache = new PaddleOcr.RecCache();
    /** Popups of the run whose reading stood or was audited. */
    private int popups;
    private volatile String offWhy;

    /** What read() did. */
    public static final class Outcome {
        /** The lines the models read (the popup's). */
        public final PaddleOcr.Result result;
        /** The frame's lines for the handlers: the profile's around the popup, then the popup's. */
        public final List<PaddleOcr.Line> lines;
        /** Why the frame must be read whole after all; null: the reading stands. */
        public final String fallback;
        /** A model ran. */
        public final boolean ran;

        Outcome(PaddleOcr.Result result, List<PaddleOcr.Line> lines, String fallback, boolean ran) {
            this.result = result;
            this.lines = lines;
            this.fallback = fallback;
            this.ran = ran;
        }
    }

    /** Why the popup read is off for the rest of the run, or null while it is on. */
    public String off() {
        return offWhy;
    }

    /** A popup read threw: off for the rest of the run. */
    public void failed(Exception e) {
        offWhy = "error: " + e;
    }

    /** The next popup is to be read both ways: the first of the run, then every AUDIT_EVERY-th. */
    public boolean auditDue() {
        return popups % AUDIT_EVERY == 0;
    }

    /** @param kept the profile's lines (Tracker.kept), or null */
    public Outcome read(PopupArea p, List<PaddleOcr.Line> kept, int[] argb, int w, int h, PaddleOcr.Config cfg, PaddleOcr.Runner det,
                        PaddleOcr.Runner rec, String[] chars, PaddleOcr.Runner rec2, String[] chars2) throws Exception {
        long t0 = System.nanoTime();
        PaddleOcr.Result r = new PaddleOcr.Result();
        r.mode = "popup";
        if (kept == null) return new Outcome(r, new ArrayList<>(), "no lines kept", false);
        List<PaddleOcr.Line> lines = around(p, kept);
        if (!ProfileParser.isProfileContext(OcrWords.boxes(lines))) return new Outcome(r, lines, "too little of the profile around it", false);
        int[] size = PaddleOcr.detSize(w, h, cfg.limitType, cfg.side), part = PickOneRead.part(p.area, w, h, size[0], size[1]);
        List<float[]> quads = new ArrayList<>();
        for (float[] q : PaddleOcr.detect(argb, w, h, cfg, det, r, part[0], part[1], part[2] - part[0], part[3] - part[1]))
            if (PickOneRead.centreIn(q, p.area)) quads.add(q);
        r.boxes = quads.size();
        PaddleOcr.readLines(argb, w, h, quads, cfg, rec, chars, rec2, chars2, cache, r);
        cache.endFrame();
        lines.addAll(r.lines);
        r.totalMs = Math.round((System.nanoTime() - t0) / 1e6);
        r.why = "popup " + Math.round(100 * p.share(w, h)) + "% of the frame";
        String why = unsure(r.lines, lines);
        if (why == null) popups++;
        return new Outcome(r, lines, why, true);
    }

    /** The kept lines beyond the popup that are still on the frame. */
    static List<PaddleOcr.Line> around(PopupArea p, List<PaddleOcr.Line> kept) {
        List<PaddleOcr.Line> out = new ArrayList<>();
        for (PaddleOcr.Line l : kept) {
            double[] b = Tracker.bounds(l.quad);
            if (p.stands(b[0], b[1], b[2], b[3])) out.add(l);
        }
        return out;
    }

    /** Why a popup reading cannot stand, or null. */
    static String unsure(List<PaddleOcr.Line> popup, List<PaddleOcr.Line> all) {
        for (PaddleOcr.Line x : popup)
            if (x.score >= OcrWords.MIN_SCORE && x.score < PickOneRead.MIN_SCORE && value(x.text)) return "low score";
        return found(OcrWords.boxes(all)) == null ? "no item or pet read" : null;
    }

    /** A number on its own that may be a main value read apart from its "Damage" / "Health" (not a level: "96"). */
    private static final Pattern NUMBER = Pattern.compile("^\\d+(?:\\.\\d+[kmb]?|[kmb])$");

    /**
     * A line the handlers take a value from: the flat Damage / Health, also without its K or M (a dropped "K" is a
     * value a thousand times too small), or a cloak's percent. The other sub stats of a popup are not used, so a weak
     * one asks for no whole read.
     */
    static boolean value(String text) {
        String n = PickParser.normalize(text);
        return OtherItemParser.FLAT.matcher(n).matches() || OtherItemParser.CAPE.matcher(n).matches() || NUMBER.matcher(n).matches();
    }

    /** What the handlers take from a popup (PvpScreen): the pet and its level, or the item and its values; null: neither. */
    static String found(List<PickParser.Box> boxes) {
        CompanionParser.OtherPet pet = CompanionParser.parseOtherPet(boxes);
        if (pet != null) return pet.def.name + " Lv " + pet.level;
        OtherItemParser.OtherItem i = OtherItemParser.parse(boxes);
        return i == null ? null : i.slot + " " + i.name + " " + Arrays.toString(i.values());
    }

    /**
     * An audit's result: any difference turns the popup read off for the rest of the run. A whole read that finds no
     * item or pet where the popup's own reading did is not the popup read's error.
     *
     * @return the difference ("popup read / whole read"), "" when none
     */
    public String audit(List<PaddleOcr.Line> popup, List<PaddleOcr.Line> whole) {
        String a = found(OcrWords.boxes(popup)), b = found(OcrWords.boxes(whole));
        if (b == null || b.equals(a)) return "";
        offWhy = a + " / " + b;
        return offWhy;
    }

    /** What the log's "Text reader" line says of the popups over a profile. */
    public static final class Tally {
        private int read, audits, auditDiffs;
        private final List<Long> ms = new ArrayList<>();
        private final Map<String, Integer> fallbacks = new TreeMap<>();

        /** @param took the popup read's time in ms */
        public void read(Outcome o, long took) {
            if (o.ran) ms.add(took);
            if (o.fallback != null) fallbacks.merge(o.fallback, 1, Integer::sum);
            else read++;
        }

        public void audit(String diff) {
            audits++;
            if (!diff.isEmpty()) auditDiffs++;
        }

        public void clear() {
            read = audits = auditDiffs = 0;
            ms.clear();
            fallbacks.clear();
        }

        /** "; popups over a profile read alone 25 (median 190 ms), read whole after all 1 (low score 1); popup audits 3 (differences 0)" or "". */
        public String part() {
            if (read == 0 && fallbacks.isEmpty()) return "";
            StringBuilder sb = new StringBuilder("; popups over a profile read alone ").append(read);
            if (!ms.isEmpty()) {
                List<Long> l = new ArrayList<>(ms);
                java.util.Collections.sort(l);
                sb.append(" (median ").append(l.get(l.size() / 2)).append(" ms)");
            }
            int fell = 0;
            for (int v : fallbacks.values()) fell += v;
            if (fell > 0) sb.append(", read whole after all ").append(fell).append(" (").append(ReaderStats.tally(fallbacks)).append(')');
            if (audits > 0) sb.append("; popup audits ").append(audits).append(" (differences ").append(auditDiffs).append(')');
            return sb.toString();
        }
    }
}
