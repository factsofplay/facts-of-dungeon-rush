package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Learns the game's digit, "Lvl" and "+" glyphs from the player's own frames, for GlyphReader (GlyphBank keeps them).
 *
 * A line is a teacher only when the text recognizer is sure of it (score at least MIN_SCORE) and its text has one of
 * three shapes: a tile's level label ("Lvl 24"), a rune badge ("+5") or a stat line's number ("+9.43% Block Chance").
 * Its white text is cut into glyphs the way GlyphReader cuts it (runs of columns); the line teaches only when the cut
 * gives one glyph per character and every glyph has the size its character must have (digits cap high, "v" lower, a
 * dot small and low). Then each glyph is stored under the character the recognizer read.
 */
public final class GlyphLearner {
    private GlyphLearner() {}

    /** A line of text as the recognizer read it: its text, its confidence (0..1) and its box in the frame. */
    public static final class Seen {
        final String text;
        final double score;
        final int l, t, r, b;

        public Seen(String text, double score, int l, int t, int r, int b) {
            this.text = text; this.score = score; this.l = l; this.t = t; this.r = r; this.b = b;
        }
    }

    /** Lines the recognizer is less sure of do not teach. */
    static final double MIN_SCORE = 0.90;

    static final Pattern LEVEL = Pattern.compile("^Lvl ?(\\d{1,3})$");
    static final Pattern BADGE = Pattern.compile("^\\+(\\d{1,2})$");
    static final Pattern STAT = Pattern.compile("^([+-]\\d{1,4}\\.\\d{1,2}%) ?[A-Z][A-Za-z ]+$");

    /** Lines taught lately (text and place): a screen that stays the same does not teach the same line again. */
    private static final Map<String, Boolean> RECENT = new LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > 300; }
    };

    /** Learns from one frame's lines; returns how many lines taught. Call while the frame's pixels are alive. */
    public static int learn(GlyphBank bank, List<Seen> lines, BadgeSampler.Pixels px) {
        int taught = 0;
        for (Seen s : lines) {
            if (s.score < MIN_SCORE) continue;
            String text = s.text.trim();
            String glyphs, kind;
            boolean prefix = false;
            Matcher m;
            if ((m = LEVEL.matcher(text)).matches()) { glyphs = "Lvl" + m.group(1); kind = "level"; }
            else if ((m = BADGE.matcher(text)).matches()) { glyphs = "+" + m.group(1); kind = "badge"; }
            else if ((m = STAT.matcher(text)).matches()) { glyphs = m.group(1); kind = "stat"; prefix = true; }
            else continue;
            if (!useful(bank, glyphs, kind)) continue;
            String key = text + "@" + s.l / 16 + "," + s.t / 16;
            synchronized (RECENT) {
                if (RECENT.containsKey(key)) continue;
            }
            try {
                if (teach(bank, s, glyphs, kind, prefix, px)) {
                    taught++;
                    synchronized (RECENT) { RECENT.put(key, Boolean.TRUE); }
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (taught > 0) bank.frameLearned();
        return taught;
    }

    /** Forgets which lines were taught (tests: the same fixture read twice). */
    static void forgetRecent() {
        synchronized (RECENT) { RECENT.clear(); }
    }

    /** Whether one of the line's characters still wants samples of this kind. */
    static boolean useful(GlyphBank bank, String glyphs, String kind) {
        for (char c : glyphs.toCharArray()) if (GlyphBank.CHARS.indexOf(c) >= 0 && !bank.full(c, kind)) return true;
        return false;
    }

    static boolean teach(GlyphBank bank, Seen s, String glyphs, String kind, boolean prefix, BadgeSampler.Pixels px) {
        int h = s.b - s.t;
        if (h < 8) return false;
        int x0 = Math.max(0, s.l - h / 3), x1 = Math.min(px.width() - 1, s.r + h / 3);
        int y0 = Math.max(0, s.t - h / 4), y1 = Math.min(px.height() - 1, s.b + h / 4);
        int W = x1 - x0 + 1, H = y1 - y0 + 1;
        if (W < 8 || H < 8) return false;
        boolean[] mask = new boolean[W * H];
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                int c = px.rgb(x0 + x, y0 + y);
                // stat lines are drawn off-white: their own text colour (as StatReader takes it)
                mask[y * W + x] = kind.equals("stat") ? StatReader.text(c) : GlyphReader.white(c);
            }
        List<GlyphReader.Blob> blobs = GlyphReader.blobs(mask, W, H);
        final int fw = W;
        blobs.removeIf(b -> b.area < 4 || b.x0 == 0 || b.x1 == fw - 1);
        int n = glyphs.length();
        if (prefix ? blobs.size() <= n : blobs.size() != n) return false;
        List<GlyphReader.Blob> g = new ArrayList<>(blobs.subList(0, n));
        if (prefix && !spaceAfter(blobs, n)) return false;
        // the cap line from the cap-high glyphs: digits, "L", "l"
        List<Integer> hs = new ArrayList<>(), tops = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            char c = glyphs.charAt(i);
            if (Character.isDigit(c) || c == 'L' || c == 'l') { hs.add(g.get(i).h()); tops.add(g.get(i).y0); }
        }
        if (hs.isEmpty()) return false;
        double capH = GlyphReader.median(hs), capTop = GlyphReader.median(tops);
        if (capH < 8) return false;
        for (int i = 0; i < n; i++) if (!fits(glyphs.charAt(i), g.get(i), capH, capTop)) return false;
        for (int i = 0; i < n; i++) {
            char c = glyphs.charAt(i);
            if (GlyphBank.CHARS.indexOf(c) < 0) continue;
            GlyphReader.Blob b = g.get(i);
            bank.add(c, kind, cells(b, mask, W), b.h() / capH, (b.y0 - capTop) / capH, (double) b.w() / b.h());
        }
        return true;
    }

    /** After a stat line's number comes its name, a space further: the gap after the "%" is wider than inside it. */
    static boolean spaceAfter(List<GlyphReader.Blob> blobs, int n) {
        List<Integer> gaps = new ArrayList<>();
        for (int i = 1; i < n; i++) gaps.add(blobs.get(i).x0 - blobs.get(i - 1).x1);
        double inside = gaps.isEmpty() ? 0 : GlyphReader.median(gaps);
        return blobs.get(n).x0 - blobs.get(n - 1).x1 > 1.6 * inside + 2;
    }

    /** The glyph's size and place against the cap line, as its character must have them. */
    static boolean fits(char c, GlyphReader.Blob b, double capH, double capTop) {
        double relH = b.h() / capH, top = (b.y0 - capTop) / capH;
        if (Character.isDigit(c) || c == 'L' || c == 'l') return relH >= 0.85 && relH <= 1.15 && Math.abs(top) <= 0.15;
        if (c == 'v') return relH >= 0.5 && relH <= 0.85 && top >= 0.15;
        if (c == '+') return relH >= 0.45 && relH <= 0.95 && Math.abs((double) b.w() / b.h() - 1) <= 0.4;
        if (c == '-') return relH <= 0.3;
        if (c == '.') return relH <= 0.4 && top >= 0.55;
        if (c == '%') return relH >= 0.85 && relH <= 1.2;
        return false;
    }

    /** The share of fill in each cell of the glyph's GW x GH grid (as GlyphReader.score cuts it). */
    static double[] cells(GlyphReader.Blob b, boolean[] m, int W) {
        double[] out = new double[GlyphBank.CELLS];
        for (int gy = 0; gy < GlyphReader.GH; gy++)
            for (int gx = 0; gx < GlyphReader.GW; gx++) {
                int cx0 = b.x0 + gx * b.w() / GlyphReader.GW, cx1 = b.x0 + (gx + 1) * b.w() / GlyphReader.GW;
                int cy0 = b.y0 + gy * b.h() / GlyphReader.GH, cy1 = b.y0 + (gy + 1) * b.h() / GlyphReader.GH;
                if (cx1 <= cx0) cx1 = cx0 + 1;
                if (cy1 <= cy0) cy1 = cy0 + 1;
                int f = 0, a = 0;
                for (int y = cy0; y < cy1; y++)
                    for (int x = cx0; x < cx1; x++) { a++; if (m[y * W + x]) f++; }
                out[gy * GlyphReader.GW + gx] = (double) f / a;
            }
        return out;
    }
}
