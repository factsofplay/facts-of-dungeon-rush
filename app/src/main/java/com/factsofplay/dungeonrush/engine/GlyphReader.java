package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads digits from the pixels with glyph templates the app learned on the phone from the player's own screens
 * (GlyphLearner, GlyphBank; nothing is shipped): the "+N" of rune badges and the "Lvl N" of profile tiles. Until the
 * templates are learned every reader returns null and the text recognizer's reading stands.
 *
 * readPower reads a green power number ("16.18T", "9.40B") the same way, to settle what ML Kit got wrong in it: "O"
 * for a zero ("9.4OB"), "l" for a one, and the case of the suffix, which the game uses for different units (q = 1e15,
 * Q = 1e18, s = 1e21, S = 1e24). Suffix letters are not learned, so it gives null and fixPowers changes nothing.
 *
 * The text's green fill is cut into glyphs by empty columns. Each glyph is compared with the templates by shape (a
 * GW x GH grid), by its height and top against the digits' cap line (q and s are x-height, Q has a tail below) and by
 * its width / height (0 is narrower than O).
 */
public final class GlyphReader {
    private GlyphReader() {}

    static final class Tpl {
        char c;
        double relH, top, aspect;
        boolean[] bits;
    }

    /** The template grid: GW x GH cells. */
    static final int GW = 10, GH = 14;

    static final String DIGITS = "0123456789";
    /** Of the last readPower: the digits' cap height in pixels and the smallest score lead of a digit over the next one. */
    static double lastCapHeight, lastDigitMargin;
    /** Of the last readPower: per glyph, the best score of each character tried (null for the dot). */
    static List<java.util.Map<Character, Double>> lastScores = new ArrayList<>();
    /** A digit ML Kit read is replaced only when the font fits the other digit this much better. */
    static final double DIGIT_LEAD = 0.10;
    static final Pattern VALID = Pattern.compile("^\\d+(\\.\\d+)?[" + ProfileParser.SUFFIXES + "]$");

    /** The green fill of power numbers (profile, opponent list). */
    static boolean fill(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return g > 120 && g > r + 40 && g > b + 40;
    }

    static final class Blob {
        int x0, x1, y0 = Integer.MAX_VALUE, y1 = -1, area;

        int w() { return x1 - x0 + 1; }
        int h() { return y1 - y0 + 1; }
    }

    /** The power in this box read from the pixels ("16.18T"), or null when it cannot be read with confidence. */
    public static String readPower(PickParser.Box box, BadgeSampler.Pixels px) {
        return readPower(box, px, ProfileParser.SUFFIXES);
    }

    /** @param suffixes the letters the last glyph may be (e.g. "qQ" when ML Kit read a q or a Q) */
    public static String readPower(PickParser.Box box, BadgeSampler.Pixels px, String suffixes) {
        int h = box.h();
        int x0 = Math.max(0, box.l - h / 2), x1 = Math.min(px.width() - 1, box.r + h / 2);
        int y0 = Math.max(0, box.t - h / 3), y1 = Math.min(px.height() - 1, box.b + h / 3);
        int W = x1 - x0 + 1, H = y1 - y0 + 1;
        if (W < 8 || H < 8) return null;
        Evidence.mask("GlyphReader.power", Evidence.FILL, px, x0, y0, x1, y1);
        boolean[] m = new boolean[W * H];
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) m[y * W + x] = fill(px.rgb(x0 + x, y0 + y));
        // glyphs: runs of columns with fill
        List<Blob> blobs = blobs(m, W, H);
        blobs.removeIf(b -> b.area < 3);
        if (blobs.size() < 2) return null;
        int maxH = 0;
        for (Blob b : blobs) maxH = Math.max(maxH, b.h());
        if (maxH < 8) return null;   // too small to tell shapes apart
        // cap line from the digits (all but the suffix, without the dot)
        List<Integer> hs = new ArrayList<>(), tops = new ArrayList<>();
        for (int i = 0; i < blobs.size() - 1; i++) {
            Blob b = blobs.get(i);
            if (b.h() >= 0.6 * maxH) { hs.add(b.h()); tops.add(b.y0); }
        }
        if (hs.isEmpty()) return null;
        Tpl[] tpl = GlyphBank.current().templates();
        double capH = median(hs), capTop = median(tops);
        double minMargin = Double.MAX_VALUE;
        List<java.util.Map<Character, Double>> scores = new ArrayList<>();
        lastScores = scores;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < blobs.size(); i++) {
            Blob b = blobs.get(i);
            boolean last = i == blobs.size() - 1;
            if (!last && b.h() < 0.45 * capH && b.y0 > capTop + 0.5 * capH) { sb.append('.'); scores.add(null); continue; }
            String set = last ? suffixes : DIGITS;
            char best = 0;
            double bestScore = -1e9;
            java.util.Map<Character, Double> perChar = new java.util.HashMap<>();
            for (Tpl t : tpl) {
                if (set.indexOf(t.c) < 0) continue;
                double s = score(b, m, W, t, capH, capTop);
                perChar.merge(t.c, s, Math::max);
                if (s > bestScore) { bestScore = s; best = t.c; }
            }
            if (best == 0 || bestScore < 0.35) return null;
            scores.add(perChar);
            if (!last) {
                double second = -1e9;
                for (java.util.Map.Entry<Character, Double> e : perChar.entrySet()) if (e.getKey() != best) second = Math.max(second, e.getValue());
                minMargin = Math.min(minMargin, bestScore - second);
            }
            sb.append(best);
        }
        lastCapHeight = capH;
        lastDigitMargin = minMargin;
        String s = sb.toString();
        return VALID.matcher(s).matches() ? s : null;
    }

    /**
     * Glyphs: runs of columns with fill, each trimmed to its longest run of rows with fill (a stray pixel above or
     * below, e.g. a chip border, does not stretch it). Sparse runs (a 1 px line) are dropped.
     */
    static List<Blob> blobs(boolean[] m, int W, int H) {
        List<Blob> out = new ArrayList<>();
        int x = 0;
        while (x < W) {
            int a = x;
            while (a < W && !colHas(m, W, H, a)) a++;
            if (a >= W) break;
            int b = a;
            while (b + 1 < W && colHas(m, W, H, b + 1)) b++;
            x = b + 1;
            int bestY0 = -1, bestY1 = -2, y = 0;
            while (y < H) {
                int y0 = y;
                while (y0 < H && !rowHas(m, W, a, b, y0)) y0++;
                if (y0 >= H) break;
                int y1 = y0;
                while (y1 + 1 < H && rowHas(m, W, a, b, y1 + 1)) y1++;
                if (y1 - y0 > bestY1 - bestY0) { bestY0 = y0; bestY1 = y1; }
                y = y1 + 1;
            }
            // columns only by the pixels inside those rows (a stray pixel above must not widen the glyph)
            int ax = b, bx = a;
            for (int yy = bestY0; yy <= bestY1; yy++)
                for (int xx = a; xx <= b; xx++) if (m[yy * W + xx]) { ax = Math.min(ax, xx); bx = Math.max(bx, xx); }
            if (bx < ax) continue;
            Blob bl = new Blob();
            bl.x0 = ax; bl.x1 = bx; bl.y0 = bestY0; bl.y1 = bestY1;
            for (int yy = bestY0; yy <= bestY1; yy++) for (int xx = a; xx <= b; xx++) if (m[yy * W + xx]) bl.area++;
            if (bl.area >= 0.25 * bl.w() * bl.h() || bl.area >= 12) out.add(bl);
        }
        return out;
    }

    /** Clears every set pixel 8-connected to the mask's top row. */
    static void clearFromTop(boolean[] m, int W, int H) {
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (int x = 0; x < W; x++) if (m[x]) { m[x] = false; q.add(x); }
        while (!q.isEmpty()) {
            int i = q.poll(), x = i % W, y = i / W;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
                    int j = ny * W + nx;
                    if (m[j]) { m[j] = false; q.add(j); }
                }
        }
    }

    static boolean colHas(boolean[] m, int W, int H, int x) {
        for (int y = 0; y < H; y++) if (m[y * W + x]) return true;
        return false;
    }

    static boolean rowHas(boolean[] m, int W, int a, int b, int y) {
        for (int x = a; x <= b; x++) if (m[y * W + x]) return true;
        return false;
    }

    static double score(Blob b, boolean[] m, int W, Tpl t, double capH, double capTop) {
        int ok = 0, n = GW * GH;
        for (int gy = 0; gy < GH; gy++)
            for (int gx = 0; gx < GW; gx++) {
                // fraction of fill in this cell of the glyph's box
                int cx0 = b.x0 + gx * b.w() / GW, cx1 = b.x0 + (gx + 1) * b.w() / GW;
                int cy0 = b.y0 + gy * b.h() / GH, cy1 = b.y0 + (gy + 1) * b.h() / GH;
                if (cx1 <= cx0) cx1 = cx0 + 1;
                if (cy1 <= cy0) cy1 = cy0 + 1;
                int f = 0, a = 0;
                for (int y = cy0; y < cy1; y++)
                    for (int x = cx0; x < cx1; x++) { a++; if (m[y * W + x]) f++; }
                boolean on = f * 2 >= a;
                if (on == t.bits[gy * GW + gx]) ok++;
            }
        double shape = (double) ok / n;
        double relH = b.h() / capH, top = (b.y0 - capTop) / capH, aspect = (double) b.w() / b.h();
        return shape - 2 * Math.abs(relH - t.relH) - 2 * Math.abs(top - t.top) - 0.5 * Math.abs(aspect - t.aspect);
    }

    static double median(List<Integer> v) {
        Integer[] a = v.toArray(new Integer[0]);
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : (a[a.length / 2 - 1] + a[a.length / 2]) / 2.0;
    }

    /** The white digits of rune badges ("+5"): white fill, dark outline, on a coloured chip. */
    static boolean white(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return Math.min(r, Math.min(g, b)) > 225;
    }

    /**
     * The number on a rune badge ("+5" -> 5) centred near (cx, cy), read with the learned templates; null when
     * it is not readable (no badge, too small, a shape that fits no digit well).
     * @param s the tile pitch in pixels (the badge is about 0.25 s wide)
     */
    public static Integer readBadge(BadgeSampler.Pixels px, int cx, int cy, int s) {
        GlyphBank bank = GlyphBank.current();
        if (!bank.ready(DIGITS)) return null;
        Tpl[] tpl = bank.templates();
        int rx = Math.round(0.15f * s), ry = Math.round(0.12f * s);
        int x0 = Math.max(0, cx - rx), x1 = Math.min(px.width() - 1, cx + rx);
        int y0 = Math.max(0, cy - ry), y1 = Math.min(px.height() - 1, cy + ry);
        int W = x1 - x0 + 1, H = y1 - y0 + 1;
        if (W < 8 || H < 8) return null;
        Evidence.mask("GlyphReader.badge", Evidence.WHITE, px, x0, y0, x1, y1);
        boolean[] m = new boolean[W * H];
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) m[y * W + x] = white(px.rgb(x0 + x, y0 + y));
        List<Blob> blobs = blobs(m, W, H);
        // white chip borders / tile edges: touching the search box's side or as tall as it
        final int fw = W, fh = H;
        blobs.removeIf(b -> b.area < 4 || b.x0 == 0 || b.x1 == fw - 1 || b.h() > 0.75 * fh);
        if (blobs.size() < 2) return null;
        // the "+" first: a cross, as wide as high, shorter than the digits
        Blob plus = blobs.get(0);
        int capH = 0;
        for (int i = 1; i < blobs.size(); i++) capH = Math.max(capH, blobs.get(i).h());
        if (capH < 8 || plus.h() > capH || Math.abs(plus.w() - plus.h()) > 0.4 * plus.h()) return null;
        int capTop = Integer.MAX_VALUE;
        for (int i = 1; i < blobs.size(); i++) if (blobs.get(i).h() >= 0.8 * capH) capTop = Math.min(capTop, blobs.get(i).y0);
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < blobs.size(); i++) {
            Blob b = blobs.get(i);
            if (b.h() < 0.6 * capH) return null;   // not a digit
            char best = 0;
            double bestScore = -1e9;
            for (Tpl t : tpl) {
                if (DIGITS.indexOf(t.c) < 0) continue;
                double sc = score(b, m, W, t, capH, capTop);
                if (sc > bestScore) { bestScore = sc; best = t.c; }
            }
            if (bestScore < 0.5) return null;
            sb.append(best);
        }
        if (sb.length() == 0 || sb.length() > 2) return null;
        int v = Integer.parseInt(sb.toString());
        return v >= 1 && v <= 11 ? v : null;   // eleven rune tiers
    }

    /**
     * The level on a profile tile ("Lvl 24" -> 24), white text at the tile's bottom, read with the learned
     * templates; null when it is not readable. The three letters "Lvl" must be there (a wrong region gives no number).
     * @param cx, cy the tile's centre; s the tile size reference (ProfileParser pitch)
     */
    public static Integer readLevel(BadgeSampler.Pixels px, int cx, int cy, int s) {
        GlyphBank bank = GlyphBank.current();
        if (!bank.ready(DIGITS + "Lvl")) return null;
        Tpl[] tpl = bank.templates();
        int x0 = Math.max(0, cx - Math.round(0.42f * s)), x1 = Math.min(px.width() - 1, cx + Math.round(0.42f * s));
        int y0 = Math.max(0, cy + Math.round(0.13f * s)), y1 = Math.min(px.height() - 1, cy + Math.round(0.39f * s));
        int W = x1 - x0 + 1, H = y1 - y0 + 1;
        if (W < 10 || H < 8) return null;
        Evidence.mask("GlyphReader.level", Evidence.WHITE, px, x0, y0, x1, y1);
        boolean[] m = new boolean[W * H];
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) m[y * W + x] = white(px.rgb(x0 + x, y0 + y));
        // white icon art hanging down from above (2026-11-15: an opponent's Ancient necklace, its chain ends beside the
        // "v" and the column split took both as one glyph): what touches the top edge is not text
        clearFromTop(m, W, H);
        List<Blob> blobs = blobs(m, W, H);
        blobs.removeIf(b -> b.area < 4);
        if (blobs.size() < 4 || blobs.size() > 6) return null;
        // the cap height from "L" and "l"
        Blob L = blobs.get(0), l = blobs.get(2);
        double capH = (L.h() + l.h()) / 2.0, capTop = Math.min(L.y0, l.y0);
        if (capH < 8 || Math.abs(L.h() - l.h()) > 0.2 * capH) return null;
        String want = "Lvl";
        for (int i = 0; i < blobs.size(); i++) {
            Blob b = blobs.get(i);
            String set = i < 3 ? want.substring(i, i + 1) : DIGITS;
            char best = 0;
            double bestScore = -1e9;
            for (Tpl t : tpl) {
                if (set.indexOf(t.c) < 0) continue;
                double sc = score(b, m, W, t, capH, capTop);
                if (sc > bestScore) { bestScore = sc; best = t.c; }
            }
            if (bestScore < 0.5) return null;
            if (i >= 3) {
                if (Math.abs(b.h() - capH) > 0.2 * capH) return null;
                want += best;
            }
        }
        if (want.length() < 4) return null;
        int v = Integer.parseInt(want.substring(3));
        return v >= 1 && v <= 200 ? v : null;
    }

    /** Letters ML Kit puts for a digit inside a number. */
    static final String DIGIT_LOOKALIKES = "oOlIi|";

    /**
     * Boxes with their power words corrected from the pixels. ML Kit's digits and its suffix letter are kept; the font
     * reading only decides what ML Kit is bad at: the case of the suffix (q/Q, s/S, o/O) and a letter where a digit
     * belongs ("9.4OB"). When the glyph count differs from ML Kit's text (a merged or split glyph), nothing changes.
     * Call while the frame's bitmap is alive.
     */
    public static List<PickParser.Box> fixPowers(List<PickParser.Box> boxes, BadgeSampler.Pixels px) {
        List<PickParser.Box> out = new ArrayList<>(boxes.size());
        for (PickParser.Box b : boxes) {
            String fixed = null;
            try { fixed = fixPower(b, px); } catch (RuntimeException ignored) { }
            out.add(fixed == null || fixed.equals(b.text) ? b : new PickParser.Box(fixed, b.l, b.t, b.r, b.b));
        }
        return out;
    }

    static String fixPower(PickParser.Box b, BadgeSampler.Pixels px) {
        String raw = b.text.replaceAll("\\s+", "").replace(',', '.');
        if (raw.length() < 2) return null;
        char suf = raw.charAt(raw.length() - 1);
        String lo = String.valueOf(suf).toLowerCase(java.util.Locale.ROOT), up = lo.toUpperCase(java.util.Locale.ROOT);
        String allowed = "";
        if (ProfileParser.SUFFIXES.contains(lo)) allowed += lo;
        if (ProfileParser.SUFFIXES.contains(up)) allowed += up;
        if (allowed.isEmpty()) return null;
        // always checked: the case of the suffix, a letter in a digit's place, and a misread digit
        String read = readPower(b, px, allowed);
        if (read == null) return null;
        // the swords icon in front comes out as 0-2 letters ("A", "Al"): drop as many as leave the font's glyph count
        String ml = null;
        for (int k = 0; k <= 2 && k < raw.length(); k++) {
            String cand = raw.substring(k);
            if (k > 0 && Character.isDigit(raw.charAt(k - 1))) break;
            // the dot lost ("A139T" for 7.39T, 2026-11-29: the list took an opponent for 139T and showed %0): a power
            // with a suffix always has two decimals, and the font found the dot there
            if (cand.matches("^[0-9oOlIi|]{3,}[A-Za-z]$") && read.matches("^.*\\.[0-9]{2}[A-Za-z]$") && cand.length() + 1 == read.length())
                cand = cand.substring(0, cand.length() - 3) + "." + cand.substring(cand.length() - 3);
            if (cand.length() == read.length() && cand.matches("^[0-9oOlIi|]+(\\.[0-9oOlIi|]+)?[A-Za-z]$")) { ml = cand; break; }
        }
        if (ml == null) {
            // ML Kit's punctuation garbled ("259.,10T" for 259.10T, 2026-12-09, report 1330: an opponent's row went): the
            // font's reading, when its digits are ML Kit's digits (O and l taken as 0 and 1)
            String d1 = raw.replaceAll("[oO]", "0").replaceAll("[lIi|]", "1").replaceAll("[^0-9]", ""), d2 = read.replaceAll("[^0-9]", "");
            if (VALID.matcher(read).matches() && !d2.isEmpty() && d1.endsWith(d2) && d1.length() - d2.length() <= 2) return read;
            return null;
        }
        List<java.util.Map<Character, Double>> sc = lastScores;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ml.length(); i++) {
            char c = ml.charAt(i), r = read.charAt(i);
            if (c == '.' || !Character.isDigit(c)) { sb.append(c == '.' ? c : r); continue; }
            // ML Kit's digit stays unless the font clearly fits another one ("73.86B" read as "13.86B", 2026-11-14)
            java.util.Map<Character, Double> m = i < sc.size() ? sc.get(i) : null;
            boolean other = c != r && m != null && m.containsKey(c) && m.get(r) - m.get(c) >= DIGIT_LEAD;
            sb.append(other ? r : c);
        }
        return sb.toString();
    }
}
