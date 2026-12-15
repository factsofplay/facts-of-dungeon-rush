package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Off with StatReader (no glyph data ships with the app): read() gives an empty card and number() null, so the text
 * recognizer's reading stands. It read an item card (a Pick One card, an item popup) from the pixels with a font's
 * glyphs (StatReader's glyph fitting), without ML Kit (2026-11-28). The card's white text rows are found in its column; each
 * is one of:
 *  - the main stat, "Damage 19.26K" / "Health 456.75K": the word, then the number glyph by glyph with its unit;
 *  - a sub stat, "+25.47% Double Hit": the number glyph by glyph, then the one of the game's stat names that covers
 *    the rest best; on a narrow card the name wraps ("Double Hit" / "Chance"), so a name's first words count too and
 *    the next row is matched against the words left;
 *  - anything else (rarity, level, power, the "NEW" label): not read.
 * The card is complete when every text row of stat size was read; then it can stand in for ML Kit's reading.
 */
public final class CardReader {
    private CardReader() {}

    public static final class Card {
        /** The main stat: Damage or Health, NaN when not read. */
        public double damage = Double.NaN, health = Double.NaN;
        /** Sub stats in screen order: key -> value (percent). */
        public final Map<String, Double> subs = new LinkedHashMap<>();
        /** Rows that looked like stat lines but were not read; lines as read (for the log). */
        public int unread;
        public final List<String> lines = new ArrayList<>();

        public boolean hasMain() { return !Double.isNaN(damage) || !Double.isNaN(health); }

        @Override
        public String toString() {
            return (Double.isNaN(damage) ? "" : "Hasar " + damage + " ") + (Double.isNaN(health) ? "" : "Can " + health + " ") + subs
                    + (unread > 0 ? " (okunamayan " + unread + ")" : "");
        }
    }

    /** Text rows of the size of stat lines (the 1182 px screen: Pick One 22 - 39 px, cloak popups up to 43 px). */
    static final double MIN_H = 18, MAX_H = 48;   // cloak popups write bigger (43 px)
    static final double MIN_SCORE = 0.45, LEAD = 0.02;

    /**
     * Label variants: the full names, and their first words for a wrapped line. A first part can belong to several
     * names ("Critical" -> Chance / Damage, "Companion" -> Cooldown / Damage): then the next row decides (tails).
     */
    static final class Label {
        final String text, key;
        /** For a first part: the rest of each name it can start, and that name's key. */
        final List<String[]> tails = new ArrayList<>();
        Label(String text, String key) { this.text = text; this.key = key; }
    }

    static final List<Label> LABELS = new ArrayList<>();
    static final Map<String, Label> HEADS = new HashMap<>();

    static {
        Map<String, Label> heads = new LinkedHashMap<>();
        for (String[] l : StatReader.LABELS) {
            LABELS.add(new Label(l[0], l[1]));
            String[] w = l[0].split(" ");
            for (int i = 1; i < w.length; i++) {
                String head = String.join(" ", java.util.Arrays.copyOfRange(w, 0, i));
                String tail = String.join(" ", java.util.Arrays.copyOfRange(w, i, w.length));
                heads.computeIfAbsent(head, h -> new Label(h, null)).tails.add(new String[]{tail, l[1]});
            }
        }
        // "Health" is a name of its own and the first word of "Health Regen": the full name is the label, a
        // following "Regen" row turns it into Health Regen (HEADS)
        for (Label h : heads.values()) {
            boolean full = false;
            for (String[] l : StatReader.LABELS) if (l[0].equals(h.text)) full = true;
            if (full) HEADS.put(h.text, h);
            else LABELS.add(h);
        }
    }

    public static Card read(BadgeSampler.Pixels px, int x0, int x1, int y0, int y1) {
        if (!StatReader.enabled()) return new Card();
        Evidence.mask("CardReader", Evidence.TEXT, px, x0, y0 - 6, x1, y1 + 6);
        Card c = new Card();
        double k = Ui.k(px.width());
        x0 = Math.max(0, x0);
        x1 = Math.min(px.width(), x1);
        y0 = Math.max(4, y0);
        y1 = Math.min(px.height() - 5, y1);
        List<int[]> rows = new ArrayList<>();
        int y = y0;
        while (y < y1) {
            if (!StatReader.rowHasText(px, y, x0, x1)) { y++; continue; }
            int a = y;
            while (y < y1 && StatReader.rowHasText(px, y, x0, x1)) y++;
            int h = y - a;
            if (h >= MIN_H * k && h <= MAX_H * k) rows.add(new int[]{a, y - 1});
        }
        Label pending = null, soft = null;
        double pendingV = 0, lastV = 0;
        String softKey = null;
        for (int[] r : rows) {
            Mask mk = mask(px, r[0], r[1], x0, x1);
            if (mk == null) continue;
            if (soft != null) {
                // "+14.44% Health" read; is the next row "Regen"?
                Label h = soft;
                soft = null;
                for (String[] t : h.tails) {
                    double x = mk.L - StatReader.glyph(mk.cache, t[0].charAt(0), mk.sc).g.bx * mk.sc;
                    if (!mk.signStart && fit(mk, t[0], x, mk.base, mk.sc, true) >= MIN_SCORE + 0.1) {
                        Double v = c.subs.get(softKey);
                        if (v != null) {
                            if (Math.abs(v - lastV) < 1e-9) c.subs.remove(softKey); else c.subs.put(softKey, v - lastV);
                            c.subs.merge(t[1], lastV, Double::sum);
                        }
                        c.lines.add(t[0]);
                        mk = null;
                        break;
                    }
                }
                if (mk == null) continue;
            }
            if (pending != null) {
                // the rest of a wrapped name ("Chance" under "+25.47% Double Hit"): the tail that fits decides the stat
                double best = -1, second = -1;
                String[] bt = null;
                for (String[] t : pending.tails) {
                    double x = mk.L - StatReader.glyph(mk.cache, t[0].charAt(0), mk.sc).g.bx * mk.sc;
                    double s = fit(mk, t[0], x, mk.base, mk.sc, true);
                    if (s > best) { second = best; best = s; bt = t; }
                    else if (s > second) second = s;
                }
                Label p = pending;
                pending = null;
                if (bt != null && best >= MIN_SCORE && (p.tails.size() == 1 || best - second >= LEAD)) {
                    c.subs.merge(bt[1], pendingV, Double::sum);
                    c.lines.add(bt[0]);
                    continue;
                }
                c.unread++;   // a first part whose rest was not read
            }
            if (mk.signStart) {
                Object[] st = stat(mk);
                if (st == null) { c.unread++; continue; }
                Label lab = (Label) st[1];
                double v = (Double) st[0];
                c.lines.add(st[2] + " " + lab.text);
                if (lab.key != null) {
                    // a cloak's main stat and a sub stat of the same kind add up ("+7.90% Damage", "+8.51% Damage")
                    c.subs.merge(lab.key, v, Double::sum);
                    lastV = v;
                    if (HEADS.containsKey(lab.text)) { soft = HEADS.get(lab.text); softKey = lab.key; }
                } else {
                    pending = lab;
                    pendingV = v;
                }
            } else {
                double[] m = main(mk);
                if (m != null) {
                    if (m[0] == 0) c.damage = m[1];
                    else c.health = m[1];
                    c.lines.add((m[0] == 0 ? "Damage " : "Health ") + m[1]);
                }
            }
        }
        if (pending != null) c.unread++;
        return c;
    }

    static final class Mask extends StatReader.Mask {
        int L, R, base;
        double sc;
        boolean signStart;
        final Map<Character, StatReader.Scaled> cache = new HashMap<>();
    }

    /** The row's text pixels, its left edge, cap height (from the first glyphs) and whether it starts with + / -. */
    static Mask mask(BadgeSampler.Pixels px, int ry0, int ry1, int x0, int x1) {
        return mask(px, ry0, ry1, x0, x1, StatReader::text);
    }

    static Mask mask(BadgeSampler.Pixels px, int ry0, int ry1, int x0, int x1, java.util.function.IntPredicate isText) {
        Mask mk = new Mask();
        mk.x0 = x0;
        mk.y0 = ry0 - 4;
        mk.W = x1 - x0;
        mk.H = ry1 + 5 - mk.y0;
        mk.m = new boolean[mk.W * mk.H];
        int L = Integer.MAX_VALUE, R = -1;
        int[] buf = new int[mk.W];
        for (int y = 0; y < mk.H; y++) {
            px.row(mk.y0 + y, x0, mk.W, buf);
            for (int x = 0; x < mk.W; x++)
                if (isText.test(buf[x])) { mk.m[y * mk.W + x] = true; L = Math.min(L, x); R = Math.max(R, x); }
        }
        if (R < 0) return null;
        mk.L = L;
        mk.R = R;
        int win = Math.max(20, Math.round(Ui.w(0.034, px.width())));
        int capTop = Integer.MAX_VALUE, capBot = -1;
        for (int y = 0; y < mk.H; y++)
            for (int x = L; x < Math.min(mk.W, L + win); x++)
                if (mk.m[y * mk.W + x]) { capTop = Math.min(capTop, y); capBot = Math.max(capBot, y); }
        int capH = capBot - capTop + 1;
        if (capH < 10) return null;
        // the first glyph: a sign is a short shape in the middle of the cap height ('+' a cross, '-' a bar)
        int sx1 = L;
        while (sx1 + 1 < mk.W && StatReader.colHas(mk, sx1 + 1)) sx1++;
        int sy0 = Integer.MAX_VALUE, sy1 = -1;
        for (int y = 0; y < mk.H; y++) for (int x = L; x <= sx1; x++) if (mk.m[y * mk.W + x]) { sy0 = Math.min(sy0, y); sy1 = Math.max(sy1, y); }
        int gh = sy1 - sy0 + 1;
        mk.signStart = gh < 0.75 * capH && sy0 > capTop + 0.1 * capH;
        if (mk.signStart) {
            // the cap height comes from the digits after the sign
            capTop = Integer.MAX_VALUE;
            capBot = -1;
            for (int y = 0; y < mk.H; y++)
                for (int x = sx1 + 2; x < Math.min(mk.W, sx1 + 2 + win); x++)
                    if (mk.m[y * mk.W + x]) { capTop = Math.min(capTop, y); capBot = Math.max(capBot, y); }
            capH = capBot - capTop + 1;
            if (capH < 10) return null;
        }
        mk.sc = capH / StatReader.CAP;
        mk.base = capBot + 1;
        return mk;
    }

    /** Overlap of a string laid out from x with the row's pixels after x (whole rest of the row when toEnd). */
    static double fit(Mask mk, String s, double x, int base, double sc, boolean toEnd) {
        for (char ch : s.toCharArray()) if (ch != ' ' && !StatReader.FONT.containsKey(ch)) return -1;
        boolean[] comp = new boolean[mk.W * mk.H];
        double end = StatReader.lay(mk, s, x - (s.isEmpty() ? 0 : 0), base, sc, mk.cache, comp, null);
        int from = Math.max(0, (int) x - 2), to = toEnd ? mk.W : Math.min(mk.W, (int) end + 2);
        int inter = 0, uni = 0;
        for (int yy = 0; yy < mk.H; yy++)
            for (int xx = from; xx < to; xx++) {
                boolean a = comp[yy * mk.W + xx], b = mk.m[yy * mk.W + xx];
                if (a && b) inter++;
                if (a || b) uni++;
            }
        return uni == 0 ? 0 : (double) inter / uni;
    }

    /** "+25.47%" and the label after it: {value, Label, number text}, or null. */
    static Object[] stat(Mask mk) {
        double sc = mk.sc;
        int base = mk.base;
        int sx1 = mk.L;
        while (sx1 + 1 < mk.W && StatReader.colHas(mk, sx1 + 1)) sx1++;
        int sy0 = Integer.MAX_VALUE, sy1 = -1;
        for (int y = 0; y < mk.H; y++) for (int x = mk.L; x <= sx1; x++) if (mk.m[y * mk.W + x]) { sy0 = Math.min(sy0, y); sy1 = Math.max(sy1, y); }
        char sign = (sy1 - sy0 + 1) >= 0.6 * (sx1 - mk.L + 1) ? '+' : '-';
        StringBuilder num = new StringBuilder().append(sign);
        double x = mk.L - StatReader.glyph(mk.cache, sign, sc).g.bx * sc;
        x = StatReader.lay(mk, String.valueOf(sign), x, base, sc, mk.cache, null, null);
        for (int i = 0; i < 8; i++) {
            double best = -1, bestX = x;
            char bc = 0;
            for (char c : "0123456789.%".toCharArray()) {
                if (c == '.' && num.indexOf(".") >= 0) continue;
                double[] sco = new double[1];
                double nx = StatReader.lay(mk, String.valueOf(c), x, base, sc, mk.cache, null, sco);
                if (sco[0] > best) { best = sco[0]; bc = c; bestX = nx; }
            }
            num.append(bc);
            x = bestX;
            if (bc == '%') break;
        }
        String n = num.toString();
        // two decimals on items; one on another player's cloak ("+31.6% Health")
        if (!n.matches("^[+-]\\d{1,4}\\.\\d{1,2}%$")) return null;
        double best = -1, second = -1;
        Label bestL = null;
        int restW = mk.R + 1 - (int) x;
        for (Label lab : LABELS) {
            double wid = 0;
            for (char c : (" " + lab.text).toCharArray()) {
                StatReader.Glyph g = StatReader.FONT.get(c);
                wid += (c == ' ' ? StatReader.SPACE : g == null ? StatReader.SPACE : g.adv) + StatReader.EXTRA;
            }
            wid *= sc;
            if (Math.abs(wid - restW) > 0.2 * wid + 4) continue;
            double s = fit(mk, " " + lab.text, x, base, sc, true);
            if (s > best) { second = best; best = s; bestL = lab; }
            else if (s > second) second = s;
        }
        if (bestL == null || best < MIN_SCORE || best - second < LEAD) return null;
        return new Object[]{Double.parseDouble(n.substring(0, n.length() - 1)), bestL, n};
    }

    /** "Damage 19.26K" / "Health 456.75K": {0 damage / 1 health, value}, or null. */
    static double[] main(Mask mk) {
        double sc = mk.sc;
        int base = mk.base;
        double bestS = -1;
        int which = -1;
        String[] words = {"Damage", "Health"};
        double after = 0;
        for (int i = 0; i < 2; i++) {
            double x = mk.L - StatReader.glyph(mk.cache, words[i].charAt(0), sc).g.bx * sc;
            boolean[] comp = new boolean[mk.W * mk.H];
            double end = StatReader.lay(mk, words[i], x, base, sc, mk.cache, comp, null);
            int inter = 0, uni = 0;
            for (int yy = 0; yy < mk.H; yy++)
                for (int xx = mk.L; xx < Math.min(mk.W, (int) end); xx++) {
                    boolean a = comp[yy * mk.W + xx], b = mk.m[yy * mk.W + xx];
                    if (a && b) inter++;
                    if (a || b) uni++;
                }
            double s = uni == 0 ? 0 : (double) inter / uni;
            if (s > bestS) { bestS = s; which = i; after = end; }
        }
        if (bestS < 0.5) return null;
        double x = after + (StatReader.SPACE + StatReader.EXTRA) * sc;
        StringBuilder num = new StringBuilder();
        char unit = 0;
        for (int i = 0; i < 9; i++) {
            double best = -1, bestX = x;
            char bc = 0;
            int dot = num.indexOf(".");
            // the game writes "19.26K" / "456.75K": digits, a dot, two decimals, then the unit (an 8 is no B before)
            boolean unitNow = dot >= 0 && num.length() - dot - 1 == 2;
            for (char c : "0123456789.KMBT".toCharArray()) {
                if (unitNow != (c > '9')) continue;
                if (c == '.' && (dot >= 0 || num.length() == 0)) continue;
                double[] sco = new double[1];
                double nx = StatReader.lay(mk, String.valueOf(c), x, base, sc, mk.cache, null, sco);
                if (sco[0] > best) { best = sco[0]; bc = c; bestX = nx; }
            }
            if (best < 0.35) break;
            x = bestX;
            if (bc > '9') { unit = bc; break; }
            num.append(bc);
        }
        // below 1000 the game shows no unit and no decimals ("Damage 540"): digits alone
        if (unit == 0 && !num.toString().matches("\\d{1,3}")) return null;
        if (unit != 0 && !num.toString().matches("\\d{1,3}\\.\\d{2}")) return null;
        double v = Double.parseDouble(num.toString());
        if (unit == 'K') v *= 1e3;
        else if (unit == 'M') v *= 1e6;
        else if (unit == 'B') v *= 1e9;
        else if (unit == 'T') v *= 1e12;
        return new double[]{which, v};
    }

    /**
     * White or light grey text (all three channels high and close): not the yellow of a Divine tile or the red of an
     * Immortal one; the grey "Kept: 3.13%" too.
     */
    static boolean white(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b));
        return lo > 150 && hi - lo < 45;
    }

    /** Of the last number(): the weakest glyph's fit. */
    static double lastMinScore;

    /**
     * A white number in a box ("3.12%", "56.00%"), glyph by glyph with the game's font, the characters taken from
     * alphabet (2026-12-09: the font reader beyond item cards, so the numbers do not hang on ML Kit's reading).
     * Null when no glyph fits.
     */
    public static String number(BadgeSampler.Pixels px, int x0, int x1, int y0, int y1, String alphabet) {
        if (!StatReader.enabled()) return null;
        int pad = Math.max(4, (y1 - y0) / 4);
        x0 = Math.max(0, x0 - pad);
        x1 = Math.min(px.width() - 1, x1 + pad);
        Mask mk = mask(px, Math.max(5, y0), Math.min(px.height() - 6, y1), x0, x1, CardReader::white);
        if (mk == null) return null;
        StringBuilder out = new StringBuilder();
        double x = 0, min = 1;
        for (int i = 0; i < 12; i++) {
            double best = -1, bestX = x;
            char bc = 0;
            for (char c : alphabet.toCharArray()) {
                if (!StatReader.FONT.containsKey(c)) continue;
                if (c == '.' && (out.indexOf(".") >= 0 || out.length() == 0)) continue;
                double start = i == 0 ? mk.L - StatReader.glyph(mk.cache, c, mk.sc).g.bx * mk.sc : x;
                double[] sco = new double[1];
                double nx = StatReader.lay(mk, String.valueOf(c), start, mk.base, mk.sc, mk.cache, null, sco);
                if (sco[0] > best) { best = sco[0]; bc = c; bestX = nx; }
            }
            // a dot is small and fits less ("Kept: 3.13%", grey and small: 0.32 for its dot)
            if (best < (bc == '.' ? 0.25 : 0.35)) break;
            out.append(bc);
            min = Math.min(min, best);
            x = bestX;
            if (bc == '%' || x > mk.R) break;
        }
        lastMinScore = min;
        return out.length() == 0 ? null : out.toString();
    }
}
