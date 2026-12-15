package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Off: no glyph data ships with the app, so read() returns no rows and the text recognizer's lines stand (PP-OCR
 * reads these lines well). It read the stat lines of a profile popup ("+9.43% Block Chance") from the pixels with a
 * font's glyphs, without ML Kit. ML Kit dropped whole lines in some profiles (2026-11-14: "+9.43% Block Chance" of one,
 * "+30.68% Health" of another), every frame, and a lost Block or Health line changes the fight.
 *
 * The lines are found as rows of text pixels (white, or orange for exceptional stats) in the middle of the screen.
 * Each row is decoded like the game draws it: the glyphs are laid out with their advances (the text renderer adds
 * 2 units of character spacing), each one allowed to move a few pixels (rounding, kerning), and compared with the pixels by
 * overlap. The number is decoded glyph by glyph (sign, digits, '.', '%'); the stat name is the one of the game's
 * 21 sub stat names (the game's labels) whose drawing covers the rest of the row best.
 */
public final class StatReader {
    private StatReader() {}

    /** Name on screen -> stat key. */
    static final String[][] LABELS = {
            {"Attack Speed", Item.ATTACK_SPEED}, {"Block Chance", Item.BLOCK}, {"Companion Cooldown", Item.COMP_COOLDOWN},
            {"Companion Damage", Item.COMP_DAMAGE}, {"Critical Chance", Item.CRIT_CHANCE}, {"Critical Damage", Item.CRIT_DAMAGE},
            {"Critical Damage Taken", Item.CRIT_TAKEN}, {"Damage", Item.DAMAGE}, {"Double Hit Chance", Item.DOUBLE_HIT},
            {"Health", Item.HEALTH}, {"Health Regen", Item.REGEN}, {"Knockback", Item.KNOCKBACK}, {"Lifesteal", Item.LIFESTEAL},
            {"Mega Crit Chance", Item.MEGA_CRIT}, {"Melee Damage", Item.MELEE}, {"Melee Defense", Item.MELEE_DEF},
            {"Movement Speed", Item.MOVE_SPEED}, {"Ranged Damage", Item.RANGED}, {"Ranged Defense", Item.RANGED_DEF},
            {"Thorns", Item.THORNS}, {"Triple Hit Chance", Item.TRIPLE},
    };
    /** Character spacing of the stat texts, in font units (fits the widths of the drawn lines). */
    static final double EXTRA = 2.0;
    /** A name is taken when its overlap reaches this and beats the next name by LEAD (Damage / Defense differ least). */
    static final double MIN_SCORE = 0.45, LEAD = 0.025;
    static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("^[+-]\\d{1,4}\\.\\d{2}%$");

    public static final class Row {
        /** Top and bottom (inclusive) of the row's text pixels. */
        public int y0, y1;
        /** null when the row could not be read. */
        public String key, label, number;
        public double value, score, second;

        public int cy() { return (y0 + y1) / 2; }

        @Override
        public String toString() {
            return key == null ? "?" + (number == null ? "" : number) + "@" + y0 : number + " " + label + String.format(java.util.Locale.US, " (%.2f/%.2f)", score, second);
        }
    }

    static final class Glyph {
        char c;
        double bx, by, adv;
        int w, h;
        boolean[] px;
    }

    /** No glyph data ships with the app: this reader is off and every caller keeps the text recognizer's reading. */
    static final Map<Character, Glyph> FONT = new HashMap<>();
    static final double CAP = 1, SPACE = 0.35;

    static boolean enabled() { return !FONT.isEmpty(); }

    /** Text pixels: the white stat text and the orange of exceptional stats; not the dark popup, blue / green UI. */
    static boolean text(int rgb) {
        return (rgb >> 16 & 255) > 160 && (rgb >> 8 & 255) > 110;
    }

    /**
     * The stat rows between yTop and yBottom.
     * @return every row of text the size of a stat line, read or not (key null)
     */
    public static List<Row> read(BadgeSampler.Pixels px, int yTop, int yBottom) {
        if (!enabled()) return new ArrayList<>();
        int W = px.width();
        double k = Ui.k(W);
        int bx0 = (int) Ui.x(0.34, W), bx1 = (int) Ui.x(0.66, W);
        yTop = Math.max(4, yTop);
        yBottom = Math.min(px.height() - 5, yBottom);
        Evidence.mask("StatReader", Evidence.TEXT, px, Math.min(bx0, (int) Ui.x(0.2, W)), yTop - 4, Math.max(bx1, (int) Ui.x(0.8, W)), yBottom + 5);
        List<Row> rows = new ArrayList<>();
        int y = yTop;
        while (y < yBottom) {
            if (!rowHasText(px, y, bx0, bx1)) { y++; continue; }
            int a = y;
            while (y < yBottom && rowHasText(px, y, bx0, bx1)) y++;
            int h = y - a;
            if (h >= 15 * k && h <= 34 * k) {
                Row r = new Row();
                r.y0 = a;
                r.y1 = y - 1;
                try { decode(px, r); } catch (RuntimeException ignored) { r.key = null; }
                rows.add(r);
            }
        }
        return rows;
    }

    static boolean rowHasText(BadgeSampler.Pixels px, int y, int x0, int x1) {
        int[] buf = new int[x1 - x0];
        px.row(y, x0, buf.length, buf);
        for (int c : buf) if (text(c)) return true;
        return false;
    }

    /** The row's pixels as a mask (4 px of margin above and below), and what the glyphs are compared with. */
    static class Mask {
        int x0, y0, W, H;
        boolean[] m;

        boolean at(int x, int y) {
            return x >= 0 && y >= 0 && x < W && y < H && m[y * W + x];
        }
    }

    static void decode(BadgeSampler.Pixels px, Row r) {
        decode(px, r, (int) Ui.x(0.2, px.width()), (int) Ui.x(0.8, px.width()));
    }

    /** decode() within the columns x0 .. x1 (a Pick One card, an item popup). */
    static void decode(BadgeSampler.Pixels px, Row r, int x0, int x1) {
        int SW = px.width();
        Mask mk = new Mask();
        mk.x0 = x0;
        mk.y0 = r.y0 - 4;
        mk.W = x1 - mk.x0;
        mk.H = r.y1 + 5 - mk.y0;
        mk.m = new boolean[mk.W * mk.H];
        int L = Integer.MAX_VALUE, R = -1;
        int[] buf = new int[mk.W];
        for (int y = 0; y < mk.H; y++) {
            px.row(mk.y0 + y, mk.x0, mk.W, buf);
            for (int x = 0; x < mk.W; x++)
                if (text(buf[x])) { mk.m[y * mk.W + x] = true; L = Math.min(L, x); R = Math.max(R, x); }
        }
        if (R < 0) return;
        // cap height from the number at the start (digits and '%' are cap high, the name has descenders)
        int win = Math.max(20, Math.round(Ui.w(0.034, SW)));
        int capTop = Integer.MAX_VALUE, capBot = -1;
        for (int y = 0; y < mk.H; y++)
            for (int x = L; x < Math.min(mk.W, L + win); x++)
                if (mk.m[y * mk.W + x]) { capTop = Math.min(capTop, y); capBot = Math.max(capBot, y); }
        int capH = capBot - capTop + 1;
        if (capH < 10) return;
        double sc = capH / CAP;
        int base = capBot + 1;
        Map<Character, Scaled> cache = new HashMap<>();

        // sign: a cross ('+') is about as high as wide, a minus is a flat bar
        int sx1 = L;
        while (sx1 + 1 < mk.W && colHas(mk, sx1 + 1)) sx1++;
        int sy0 = Integer.MAX_VALUE, sy1 = -1;
        for (int y = 0; y < mk.H; y++) for (int x = L; x <= sx1; x++) if (mk.m[y * mk.W + x]) { sy0 = Math.min(sy0, y); sy1 = Math.max(sy1, y); }
        char sign = (sy1 - sy0 + 1) >= 0.6 * (sx1 - L + 1) ? '+' : '-';
        StringBuilder num = new StringBuilder().append(sign);
        double x = L - glyph(cache, sign, sc).g.bx * sc;
        x = lay(mk, String.valueOf(sign), x, base, sc, cache, null, null);
        for (int i = 0; i < 8; i++) {
            double best = -1, bestX = x;
            char bc = 0;
            for (char c : "0123456789.%".toCharArray()) {
                if (c == '.' && num.indexOf(".") >= 0) continue;
                double[] sco = new double[1];
                double nx = lay(mk, String.valueOf(c), x, base, sc, cache, null, sco);
                if (sco[0] > best) { best = sco[0]; bc = c; bestX = nx; }
            }
            num.append(bc);
            x = bestX;
            if (bc == '%') break;
        }
        r.number = num.toString();
        if (!NUMBER.matcher(r.number).matches()) return;
        int after = (int) x;
        double best = -1, second = -1;
        String bestLabel = null, bestKey = null;
        for (String[] lab : LABELS) {
            // only names about as wide as the rest of the row (saves most of the work)
            double wid = 0;
            for (char c : (" " + lab[0]).toCharArray()) wid += (c == ' ' ? SPACE : FONT.get(c).adv) + EXTRA;
            wid *= sc;
            if (Math.abs(wid - (R + 1 - after)) > 0.2 * wid + 4) continue;
            boolean[] comp = new boolean[mk.W * mk.H];
            lay(mk, " " + lab[0], x, base, sc, cache, comp, null);
            int inter = 0, uni = 0;
            for (int yy = 0; yy < mk.H; yy++)
                for (int xx = Math.max(0, after); xx < mk.W; xx++) {
                    boolean a = comp[yy * mk.W + xx], b = mk.m[yy * mk.W + xx];
                    if (a && b) inter++;
                    if (a || b) uni++;
                }
            double s = uni == 0 ? 0 : (double) inter / uni;
            if (s > best) { second = best; best = s; bestLabel = lab[0]; bestKey = lab[1]; }
            else if (s > second) second = s;
        }
        r.score = best;
        r.second = second;
        if (best < MIN_SCORE || best - second < LEAD) return;
        r.label = bestLabel;
        r.key = bestKey;
        r.value = Double.parseDouble(r.number.substring(0, r.number.length() - 1));
    }

    static boolean colHas(Mask mk, int x) {
        for (int y = 0; y < mk.H; y++) if (mk.m[y * mk.W + x]) return true;
        return false;
    }

    /** A glyph scaled to the row (nearest pixel of the template glyph). */
    static final class Scaled {
        Glyph g;
        int w, h;
        boolean[] px;
    }

    static Scaled glyph(Map<Character, Scaled> cache, char c, double sc) {
        Scaled s = cache.get(c);
        if (s != null) return s;
        Glyph g = FONT.get(c);
        s = new Scaled();
        s.g = g;
        s.w = Math.max(1, (int) Math.round(g.w * sc));
        s.h = Math.max(1, (int) Math.round(g.h * sc));
        s.px = new boolean[s.w * s.h];
        for (int y = 0; y < s.h; y++) {
            int gy = (int) ((y + 0.5) / s.h * g.h);
            for (int x = 0; x < s.w; x++) {
                int gx = (int) ((x + 0.5) / s.w * g.w);
                s.px[y * s.w + x] = g.px[gy * g.w + gx];
            }
        }
        cache.put(c, s);
        return s;
    }

    /**
     * Lays out a string from pen position x on the baseline, each glyph moved up to 3 px to fit the pixels best.
     * @param comp the glyphs are drawn into it (may be null); score[0] gets the last glyph's fit (may be null)
     * @return the pen position after the string
     */
    static double lay(Mask mk, String s, double x, int base, double sc, Map<Character, Scaled> cache, boolean[] comp, double[] score) {
        for (char c : s.toCharArray()) {
            if (c == ' ') { x += (SPACE + EXTRA) * sc; continue; }
            Scaled g = glyph(cache, c, sc);
            int X0 = (int) Math.round(x + g.g.bx * sc), Y = (int) Math.round(base - g.g.by * sc);
            double best = -1;
            int bx = X0;
            for (int dx = -3; dx <= 3; dx++) {
                double v = cell(mk, g, X0 + dx, Y, sc, base);
                if (v > best) { best = v; bx = X0 + dx; }
            }
            if (comp != null)
                for (int yy = 0; yy < g.h; yy++)
                    for (int xx = 0; xx < g.w; xx++) {
                        int ax = bx + xx, ay = Y + yy;
                        if (g.px[yy * g.w + xx] && ax >= 0 && ay >= 0 && ax < mk.W && ay < mk.H) comp[ay * mk.W + ax] = true;
                    }
            if (score != null) score[0] = best;
            x = bx - g.g.bx * sc + (g.g.adv + EXTRA) * sc;
        }
        return x;
    }

    /** Overlap (intersection / union) of a glyph at (X, Y) with the pixels, within the glyph's cell. */
    static double cell(Mask mk, Scaled g, int X, int Y, double sc, int base) {
        int px0 = (int) Math.round(X - g.g.bx * sc), qx = (int) Math.round(px0 + g.g.adv * sc);
        int y0 = Math.max(0, (int) (base - 1.2 * CAP * sc)), y1 = Math.min(mk.H, (int) (base + 0.4 * CAP * sc));
        px0 = Math.max(0, px0);
        qx = Math.min(mk.W, Math.max(qx, X + g.w));
        if (qx <= px0 || y1 <= y0) return -1;
        int inter = 0, uni = 0;
        for (int y = y0; y < y1; y++)
            for (int x = px0; x < qx; x++) {
                int gx = x - X, gy = y - Y;
                boolean a = gx >= 0 && gy >= 0 && gx < g.w && gy < g.h && g.px[gy * g.w + gx];
                boolean b = mk.m[y * mk.W + x];
                if (a && b) inter++;
                if (a || b) uni++;
            }
        return uni == 0 ? 0 : (double) inter / uni;
    }
}
