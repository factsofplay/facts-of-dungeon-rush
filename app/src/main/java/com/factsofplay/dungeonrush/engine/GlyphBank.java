package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Glyph templates learned on the phone from the player's own screens (GlyphLearner), for GlyphReader. Nothing is
 * shipped: the bank starts empty and fills from text the recognizer reads with high confidence. Each character is
 * kept per kind of text it was seen in (a tile's "Lvl" label, a rune badge, a stat line), like the weights of a
 * font, as running sums of the grid's cell fill and of the glyph's height, top and width / height.
 *
 * The bank is saved in the app's private storage (save / load). Only counts leave it (summary): the templates never
 * go into a report.
 */
public final class GlyphBank {
    /** The characters learned: what rune badges ("+5") and tile levels ("Lvl 24") need. */
    public static final String CHARS = "0123456789Lvl+";
    static final String DIGITS = "0123456789";
    /** Samples a character needs (each from another line or frame) before the readers use it. */
    static final int READY = 3;
    /** Samples kept per character and kind: further ones are not needed (and cost time). */
    static final int FULL = 40;
    static final int CELLS = GlyphReader.GW * GlyphReader.GH;

    static final class Entry {
        final char c;
        final String kind;
        int n;
        double relH, top, aspect;
        final double[] fill = new double[CELLS];

        Entry(char c, String kind) { this.c = c; this.kind = kind; }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private int frames;
    private volatile GlyphReader.Tpl[] templates = new GlyphReader.Tpl[0];
    private boolean changed;

    /** The bank the app reads with. */
    private static volatile GlyphBank current = new GlyphBank();

    public static GlyphBank current() { return current; }

    public static void use(GlyphBank b) { current = b; }

    synchronized boolean full(char c, String kind) {
        Entry e = entries.get(c + kind);
        return e != null && e.n >= FULL;
    }

    /** Whether every character of the set has a ready template (of any kind). */
    synchronized boolean ready(String chars) {
        for (char c : chars.toCharArray()) if (count(c) < READY) return false;
        return true;
    }

    /** All samples of a character over its kinds. */
    synchronized int count(char c) {
        int n = 0;
        for (Entry e : entries.values()) if (e.c == c) n += e.n;
        return n;
    }

    synchronized void add(char c, String kind, double[] fill, double relH, double top, double aspect) {
        Entry e = entries.computeIfAbsent(c + kind, k -> new Entry(c, kind));
        if (e.n >= FULL) return;
        e.n++;
        e.relH += relH;
        e.top += top;
        e.aspect += aspect;
        for (int i = 0; i < CELLS; i++) e.fill[i] += fill[i];
        changed = true;
        rebuild();
    }

    synchronized void frameLearned() {
        frames++;
        changed = true;
    }

    /** The ready templates, for GlyphReader (a new array after each change). */
    GlyphReader.Tpl[] templates() {
        return templates;
    }

    private void rebuild() {
        List<GlyphReader.Tpl> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (e.n == 0 || count(e.c) < READY) continue;
            GlyphReader.Tpl t = new GlyphReader.Tpl();
            t.c = e.c;
            t.relH = e.relH / e.n;
            t.top = e.top / e.n;
            t.aspect = e.aspect / e.n;
            t.bits = new boolean[CELLS];
            for (int i = 0; i < CELLS; i++) t.bits[i] = e.fill[i] / e.n >= 0.5;
            out.add(t);
        }
        templates = out.toArray(new GlyphReader.Tpl[0]);
    }

    /** Whether something was learned since the last call (for saving). */
    public synchronized boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    /** Counts only, for the log and the report: no template data. */
    public synchronized String summary() {
        int ready = 0, samples = 0;
        for (char c : CHARS.toCharArray()) if (count(c) >= READY) ready++;
        StringBuilder missing = new StringBuilder();
        for (Entry e : entries.values()) samples += e.n;
        for (char c : CHARS.toCharArray()) if (count(c) < READY) missing.append(' ').append(c);
        return String.format(Locale.US, "%d/%d characters learned (%d samples from %d frames); badge digits %s, tile levels %s%s",
                ready, CHARS.length(), samples, frames, ready(DIGITS) ? "on" : "off", ready(DIGITS + "Lvl") ? "on" : "off",
                missing.length() == 0 ? "" : "; still to learn:" + missing);
    }

    /** The counts as numbers: {characters ready, characters in all, samples, frames}. */
    public synchronized int[] counts() {
        int ready = 0, samples = 0;
        for (char c : CHARS.toCharArray()) if (count(c) >= READY) ready++;
        for (Entry e : entries.values()) samples += e.n;
        return new int[]{ready, CHARS.length(), samples, frames};
    }

    /** The bank as text, for the app's private storage only. */
    public synchronized String save() {
        StringBuilder sb = new StringBuilder("glyphs 1\nframes\t").append(frames).append('\n');
        for (Entry e : entries.values()) {
            sb.append(e.c).append('\t').append(e.kind).append('\t').append(e.n).append('\t')
                    .append(num(e.relH)).append('\t').append(num(e.top)).append('\t').append(num(e.aspect)).append('\t');
            for (int i = 0; i < CELLS; i++) sb.append(i > 0 ? "," : "").append(num(e.fill[i]));
            sb.append('\n');
        }
        return sb.toString();
    }

    /** A bank saved before; an empty one when the text is missing or not readable. */
    public static GlyphBank load(String text) {
        GlyphBank b = new GlyphBank();
        if (text == null || !text.startsWith("glyphs 1\n")) return b;
        try {
            for (String line : text.split("\n")) {
                String[] f = line.split("\t");
                if (f.length == 2 && f[0].equals("frames")) { b.frames = Integer.parseInt(f[1]); continue; }
                if (f.length != 7 || f[0].length() != 1 || CHARS.indexOf(f[0].charAt(0)) < 0) continue;
                Entry e = new Entry(f[0].charAt(0), f[1]);
                e.n = Integer.parseInt(f[2]);
                e.relH = Double.parseDouble(f[3]);
                e.top = Double.parseDouble(f[4]);
                e.aspect = Double.parseDouble(f[5]);
                String[] cells = f[6].split(",");
                if (cells.length != CELLS) continue;
                for (int i = 0; i < CELLS; i++) e.fill[i] = Double.parseDouble(cells[i]);
                b.entries.put(e.c + e.kind, e);
            }
        } catch (RuntimeException ex) {
            return new GlyphBank();
        }
        synchronized (b) { b.rebuild(); }
        return b;
    }

    private static String num(double v) {
        return String.format(Locale.US, "%.4f", v);
    }
}
