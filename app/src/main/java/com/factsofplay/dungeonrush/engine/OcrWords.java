package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * PP-OCR's lines as the app's parsers take them: words (PickParser.Box), as ML Kit's elements were, and the text
 * the parsers search (ML Kit's Text.getText(): lines one under another).
 *
 * A line splits at its spaces (and at brackets: see words). A word's box runs along the line between its characters' places (Line.at: where the
 * reader put each character), widened by half the line's usual gap between neighbouring characters on each side.
 * Its top and bottom are the line's, drawn in by SHRINK of the line's height on each side: the detector's box
 * stands out around the letters (it grows each found shape by a margin, rapidocr's unclip ratio 1.5), ML Kit's
 * boxes hug them (measured on the maintainer's frames: OcrWordsCalibration in the desktop tools).
 */
public final class OcrWords {
    /** Share of a line's height taken off at the top and at the bottom of its words. */
    static final double SHRINK_TOP = 0.20, SHRINK_BOTTOM = 0.17;
    /** Share of the usual character gap added on the left and the right of a word. */
    static final double PAD_LEFT = 0.55, PAD_RIGHT = 0.25;
    /**
     * Lines read with a lower mean score are left out: on the maintainer's 255 frames they were the reader's guesses at icons and
     * pictures (single CJK signs, "3" on a pet, "Imml" on a bar), which ML Kit did not give at all and which took
     * the place of a player's name. PaddleOCR's own pipeline drops below 0.5 too (drop_score).
     */
    static final float MIN_SCORE = 0.5f;

    private OcrWords() {
    }

    /** The lines' text, one line under another (as ML Kit's getText()). */
    public static String text(List<PaddleOcr.Line> lines) {
        StringBuilder sb = new StringBuilder();
        for (PaddleOcr.Line l : lines) {
            if (l.text.trim().isEmpty() || l.score < MIN_SCORE) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(l.text.trim());
        }
        return sb.toString();
    }

    /** The lines' words with their boxes, line by line, left to right. */
    public static List<PickParser.Box> boxes(List<PaddleOcr.Line> lines) {
        List<PickParser.Box> out = new ArrayList<>();
        for (PaddleOcr.Line l : lines) if (l.score >= MIN_SCORE) words(l, out);
        return out;
    }

    /** A level badge's "Lvl" read with a one or an I for the l ("Lv1 24"), its number a word of its own. */
    private static final java.util.regex.Pattern LV = java.util.regex.Pattern.compile("[Ll][Vv][1Il|!]");
    /**
     * A level badge read as one word: "Lv" (v or V, sometimes U), then maybe the l (read l, 1, I, i, |, ! or /),
     * maybe a dash or dot, then the level.
     */
    private static final java.util.regex.Pattern BADGE = java.util.regex.Pattern.compile("([Ll][VvUu0Oo])((?:[l1Ii|!/][|!/]?)?)([-.:]?)(\\d{1,3})");
    /**
     * The l of "Lvl" follows the v at about the line's usual character gap (0.7 to 1.0 of it on the maintainer's frames); a
     * level whose l was not read at all starts a space further on (1.65: "LV96").
     */
    static final double L_GAP = 1.25;
    /** "Lvl13" for Lvl 3: the l read twice, as l and as 1, the 1 much nearer the l than a character's width. */
    static final double DUP_GAP = 0.75;

    static void words(PaddleOcr.Line l, List<PickParser.Box> out) {
        String t = l.text;
        float[] q = l.quad;
        int n = t.length();
        if (t.trim().isEmpty()) return;
        if (l.at == null || l.at.length != n) {
            // places not known: the line as one word
            out.add(box(t.trim(), q, 0, 1));
            return;
        }
        double gap = gap(l.at, t);
        int from = out.size();
        int i = 0;
        while (i < n) {
            while (i < n && t.charAt(i) == ' ') i++;
            if (i >= n) break;
            int j = i;
            // a word ends at a space, after a "]" and before a "[": PP-OCR leaves out the space ML Kit split at
            // ("[Immortal]Celestial", 2026-12-11: the popup's rarity word, and so the popup, was not found)
            while (j + 1 < n && t.charAt(j + 1) != ' ' && t.charAt(j) != ']' && t.charAt(j + 1) != '[') j++;
            if (markBeforeBadge(t, i, j)) i++;
            if (!badge(t, l.at, i, j, gap, q, out)) out.add(word(t.substring(i, j + 1), l.at, i, j, gap, q));
            i = j + 1;
        }
        // neighbouring words do not overlap (ML Kit's never did): the padding around a narrow gap made "Lvl" end past
        // the start of its "3", and a parser that joins a word with the one starting at its end lost the level
        // (MasteryGrid, 2026-12-11: "rows did not match")
        for (int k = from; k + 1 < out.size(); k++) {
            PickParser.Box b = out.get(k), nx = out.get(k + 1);
            if (nx.l > b.r) continue;
            int mid = (b.r + nx.l) / 2;
            out.set(k, new PickParser.Box(b.text, b.l, b.t, Math.max(b.l, mid), b.b));
            out.set(k + 1, new PickParser.Box(nx.text, Math.min(nx.r, mid + 1), nx.t, nx.r, nx.b));
        }
        // "Lv1" before a number, or ending the line: the parsers join a badge's "Lvl" with the number after it, and took this one's 1
        // for a digit of the level (24 became 124; ML Kit read the l as l, I or O, never as 1)
        // The same "Lv1" with nothing after it is a badge whose number the detector left out ("Lvl 9" on an opponent's
        // profile, 2026-12-11): as "Lvl" the parsers read its number from the pixels, as "Lv1" they took level 1. A
        // "Lvl 1" is read with its 1 ("Lv11", "Lvl1", "LvI 1").
        for (int k = from; k < out.size(); k++) {
            PickParser.Box b = out.get(k), nx = k + 1 < out.size() ? out.get(k + 1) : null;
            if (LV.matcher(b.text).matches() && (nx == null || nx.text.isEmpty() || Character.isDigit(nx.text.charAt(0))))
                out.set(k, new PickParser.Box("Lvl", b.l, b.t, b.r, b.b));
        }
    }

    /**
     * The word t[i..j] is a level badge with one sign before it ("-Lv15", "\"Lv1" before its "6"): a part of the item's
     * picture next to the badge, taken into the detected box (the reports up to issue #30: a dash before 32 of the
     * level badges in 1626 Pick One readings, 24 of them on one javelin's). As it was, the parsers found no level at all.
     */
    static boolean markBeforeBadge(String t, int i, int j) {
        if (j - i < 2 || Character.isLetterOrDigit(t.charAt(i))) return false;
        String rest = t.substring(i + 1, j + 1);
        return BADGE.matcher(rest).matches() || LV.matcher(rest).matches();
    }

    private static PickParser.Box word(String text, float[] at, int i, int j, double gap, float[] q) {
        return box(text, q, Math.max(0, at[i] - PAD_LEFT * gap), Math.min(1, at[j] + PAD_RIGHT * gap));
    }

    /**
     * A level badge read as one word ("Lvl13" for Lvl 3, "Lv13", "LV96", "Lv1-91"): as ML Kit gave it, "Lvl" and
     * the level as two words. The character after the v is the badge's l when it sits close after it (L_GAP), read
     * as whatever it was read as (the reader often adds a 1 after it too: "Lvl13" for Lvl 3, the 1 then just as
     * close after the l); otherwise it is the level's first digit.
     */
    static boolean badge(String t, float[] at, int i, int j, double gap, float[] q, List<PickParser.Box> out) {
        // "Lv1" alone is "Lvl" with its l read as a one when a number follows (the rule after the split)
        if (j - i + 1 <= 3) return false;
        java.util.regex.Matcher m = BADGE.matcher(t.substring(i, j + 1));
        if (!m.matches()) return false;
        int lv = i + 1;                       // the v
        int k = i + m.end(1);                 // after "Lv"
        // a dash or dot after it makes it the l too: a level has none inside ("Lv1-37" is Lvl 37)
        boolean ell = m.group(2).length() > 0 && (!m.group(3).isEmpty() || at[k] - at[lv] < L_GAP * gap);
        int digits = i + m.start(4);
        int numFrom = digits;
        if (m.group(2).length() > 0 && !ell) numFrom = k;   // that character was the level's first digit
        // "Lvl13": l then a 1 just as close after it, both one glyph read twice
        int lEnd = ell ? i + m.end(2) - 1 : lv;
        if (ell && t.charAt(lEnd) == 'l' && t.charAt(numFrom) == '1' && m.group(3).isEmpty()
                && at[numFrom] - at[lEnd] < DUP_GAP * gap && numFrom < j)
            numFrom++;
        out.add(box("Lvl", q, Math.max(0, at[i] - PAD_LEFT * gap), Math.min(1, at[lEnd] + PAD_RIGHT * gap)));
        String num = t.substring(numFrom, j + 1).replaceAll("[^0-9]", "");
        if (num.isEmpty()) return true;
        out.add(box(num, q, Math.max(0, at[numFrom] - PAD_LEFT * gap), Math.min(1, at[j] + PAD_RIGHT * gap)));
        return true;
    }

    /** The usual gap between neighbouring characters' places (median over neighbours that are not spaces). */
    static double gap(float[] at, String t) {
        List<Double> g = new ArrayList<>();
        for (int i = 1; i < at.length; i++)
            if (t.charAt(i) != ' ' && t.charAt(i - 1) != ' ' && at[i] > at[i - 1]) g.add((double) (at[i] - at[i - 1]));
        if (g.isEmpty()) return 1.0 / Math.max(1, t.trim().length());
        java.util.Collections.sort(g);
        return g.get(g.size() / 2);
    }

    /** The box of the part [u0, u1] (shares of the top edge) of the quad, its height drawn in by SHRINK. */
    static PickParser.Box box(String text, float[] q, double u0, double u1) {
        // points along the top edge (q0 -> q1) and the bottom edge (q3 -> q2)
        double tx0 = q[0] + u0 * (q[2] - q[0]), ty0 = q[1] + u0 * (q[3] - q[1]);
        double tx1 = q[0] + u1 * (q[2] - q[0]), ty1 = q[1] + u1 * (q[3] - q[1]);
        double bx0 = q[6] + u0 * (q[4] - q[6]), by0 = q[7] + u0 * (q[5] - q[7]);
        double bx1 = q[6] + u1 * (q[4] - q[6]), by1 = q[7] + u1 * (q[5] - q[7]);
        double left = Math.min(tx0, bx0), right = Math.max(tx1, bx1);
        double top = Math.min(ty0, ty1), bottom = Math.max(by0, by1);
        double hh = bottom - top;
        return new PickParser.Box(text, (int) Math.round(left), (int) Math.round(top + SHRINK_TOP * hh),
                (int) Math.round(right), (int) Math.round(bottom - SHRINK_BOTTOM * hh));
    }
}
