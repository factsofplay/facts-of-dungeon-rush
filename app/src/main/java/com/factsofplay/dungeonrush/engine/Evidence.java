package com.factsofplay.dungeonrush.engine;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * What the pixel readers looked at on a frame, light enough to go into every report (2026-11-29, the user: a report
 * should let a reading be checked again without a screenshot, and it should not need a button).
 *
 * Each reader keeps exactly what it decides from:
 *  - a mask: the region it read, one bit per pixel, set where its own rule holds ("text": R > 160 and G > 110,
 *    "white", "fill"). The font readers see nothing but that bit, so {@link #pixels} gives them the same frame back
 *    and they read it the same (EvidenceTest). Deflated, about 2.5 KB for a cloak's lines, 10 - 14 KB for two cards.
 *  - a thumb: a colour picture read by likeness (a pet's icon), every step-th pixel.
 *  - a note: values a reader measured (a rune badge's colour, a tile's rarity colour, a popup's edge).
 *
 * The frame being handled is a thread's own ({@link #use}): the OCR thread reads powers and badges, the worker
 * the cards and popups of the same frame.
 */
public final class Evidence {
    private Evidence() {}

    /**
     * Everything of one frame, in the order it was taken. The masks and pictures are packed (deflate, base64) only
     * when the frame is kept (json()): most frames lead to no log line and are dropped as they are.
     */
    public static final class Frame {
        final List<java.util.function.Supplier<String>> items = new ArrayList<>();
        final Set<String> seen = new HashSet<>();

        synchronized boolean has(String key) {
            return seen.contains(key);
        }

        synchronized void add(String key, java.util.function.Supplier<String> json) {
            if (seen.add(key)) items.add(json);
        }

        public synchronized boolean isEmpty() {
            return items.isEmpty();
        }

        /** A JSON array of the items, up to MAX_CHARS. */
        public synchronized String json() {
            StringBuilder sb = new StringBuilder("[");
            int n = 0;
            for (java.util.function.Supplier<String> it : items) {
                String j = it.get();
                if (sb.length() + j.length() > MAX_CHARS) {
                    if (n > 0) sb.append(',');
                    sb.append("{\"by\":\"Evidence\",\"note\":\"frame limit reached, the rest was not kept\"}");
                    break;
                }
                if (n++ > 0) sb.append(',');
                sb.append(j);
            }
            return sb.append(']').toString();
        }
    }

    /** One frame's evidence at most (base64 text): a profile with every pet and tile stays well under it. */
    static final int MAX_CHARS = 120_000;

    private static final ThreadLocal<Frame> CURRENT = new ThreadLocal<>();

    /** A new frame, current on this thread. */
    public static Frame begin() {
        Frame f = new Frame();
        CURRENT.set(f);
        return f;
    }

    /** This thread works on f now (null: on none). */
    public static void use(Frame f) {
        if (f == null) CURRENT.remove();
        else CURRENT.set(f);
    }

    public static Frame current() {
        return CURRENT.get();
    }

    // ---------- the rules the readers use (named, so a mask says which one it holds) ----------

    public static final String TEXT = "text", WHITE = "white", FILL = "fill";

    static IntPredicate rule(String name) {
        switch (name) {
            case TEXT: return StatReader::text;
            case WHITE: return GlyphReader::white;
            case FILL: return GlyphReader::fill;
            default: throw new IllegalArgumentException(name);
        }
    }

    /** A colour the rule holds for (a set bit given back); black (0) holds for none of them. */
    static int onColour(String name) {
        return FILL.equals(name) ? 0x00FF00 : 0xFFFFFF;
    }

    /** The region x0..x1, y0..y1 (inclusive) as read with the rule, when a frame is being recorded. */
    public static void mask(String by, String ruleName, BadgeSampler.Pixels px, int x0, int y0, int x1, int y1) {
        Frame f = CURRENT.get();
        if (f == null || px == null) return;
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(px.width() - 1, x1);
        y1 = Math.min(px.height() - 1, y1);
        int w = x1 - x0 + 1, h = y1 - y0 + 1;
        if (w <= 0 || h <= 0) return;
        String key = "m|" + ruleName + "|" + x0 + "|" + y0 + "|" + w + "|" + h;
        if (f.has(key)) return;
        IntPredicate r = rule(ruleName);
        byte[] bits = new byte[(w * h + 7) / 8];
        int[] buf = new int[w];
        int i = 0;
        for (int y = 0; y < h; y++) {
            px.row(y0 + y, x0, w, buf);
            for (int x = 0; x < w; x++, i++) if (r.test(buf[x])) bits[i >> 3] |= (byte) (0x80 >>> (i & 7));
        }
        final int fx = x0, fy = y0;
        f.add(key, () -> "{\"by\":\"" + by + "\",\"rule\":\"" + ruleName + "\",\"x\":" + fx + ",\"y\":" + fy + ",\"w\":" + w
                + ",\"h\":" + h + ",\"bits\":\"" + pack(bits) + "\"}");
    }

    /** A colour picture of the region, every step-th pixel (r, g, b bytes), when a frame is being recorded. */
    public static void thumb(String by, BadgeSampler.Pixels px, int x0, int y0, int x1, int y1, int maxSide) {
        Frame f = CURRENT.get();
        if (f == null || px == null) return;
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(px.width() - 1, x1);
        y1 = Math.min(px.height() - 1, y1);
        if (x1 < x0 || y1 < y0) return;
        int step = Math.max(1, (Math.max(x1 - x0, y1 - y0) + maxSide) / maxSide);
        int w = (x1 - x0) / step + 1, h = (y1 - y0) / step + 1;
        String key = "t|" + x0 + "|" + y0 + "|" + w + "|" + h + "|" + step;
        if (f.has(key)) return;
        byte[] rgb = new byte[w * h * 3];
        int i = 0;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = px.rgb(x0 + x * step, y0 + y * step);
                rgb[i++] = (byte) (c >> 16);
                rgb[i++] = (byte) (c >> 8);
                rgb[i++] = (byte) c;
            }
        final int fx = x0, fy = y0, fs = step;
        f.add(key, () -> "{\"by\":\"" + by + "\",\"x\":" + fx + ",\"y\":" + fy + ",\"w\":" + w + ",\"h\":" + h + ",\"step\":" + fs
                + ",\"rgb\":\"" + pack(rgb) + "\"}");
    }

    /** Values a reader measured, when a frame is being recorded. */
    public static void note(String by, String text) {
        Frame f = CURRENT.get();
        if (f == null) return;
        String j = "{\"by\":\"" + by + "\",\"note\":\"" + esc(text) + "\"}";
        f.add("n|" + by + "|" + text, () -> j);
    }

    public static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20) sb.append(' ');
            else sb.append(c);
        }
        return sb.toString();
    }

    static String pack(byte[] b) {
        Deflater d = new Deflater(9);
        d.setInput(b);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length / 8 + 64);
        byte[] buf = new byte[8192];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    static byte[] unpack(String s, int size) {
        try {
            Inflater in = new Inflater();
            in.setInput(Base64.getDecoder().decode(s));
            byte[] out = new byte[size];
            int n = 0;
            while (n < size && !in.finished()) n += in.inflate(out, n, size - n);
            in.end();
            return out;
        } catch (DataFormatException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /**
     * A mask from a report given back as pixels on a screen of that size: the rule's colour where the bit was set,
     * black elsewhere. The reader that took it reads the same from these (EvidenceTest).
     */
    public static BadgeSampler.Pixels pixels(int screenW, int screenH, String ruleName, int x0, int y0, int w, int h, String bits) {
        byte[] b = unpack(bits, (w * h + 7) / 8);
        int on = onColour(ruleName);
        return new BadgeSampler.Pixels() {
            @Override public int width() { return screenW; }
            @Override public int height() { return screenH; }
            @Override public int rgb(int x, int y) {
                if (x < x0 || y < y0 || x >= x0 + w || y >= y0 + h) return 0;
                int i = (y - y0) * w + (x - x0);
                return (b[i >> 3] & (0x80 >>> (i & 7))) != 0 ? on : 0;
            }
        };
    }
}
