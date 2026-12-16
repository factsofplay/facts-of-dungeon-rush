package com.factsofplay.dungeonrush.engine;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The forge level as the game shows it (2026-11-16):
 *  - main screen: "Lvl 58" right of the forge's XP bar ("333.16K/344.00K"), on the same row;
 *  - the forge popup: "Level 58" under the crown and over "Drop Chances" (the arrows there page through other
 *    levels' odds, so the titles must agree).
 * The equipment tiles below also say "Lvl 1", "Lvl 106": only the one level with the XP text counts.
 */
public final class ForgeLevelParser {
    private ForgeLevelParser() {}

    /** The XP, with what was just gained behind it for a moment: "1.00M/1.03M(+14)". */
    static final Pattern XP = Pattern.compile("^\\d+(\\.\\d+)?[kmbt]?/\\d+(\\.\\d+)?[kmbt]?(\\(?\\+\\d+(\\.\\d+)?[kmbt]?\\)?)?$");
    /** "Lvl 58", read as "LvI58", "Lv158" (the l as a 1), "Lvl58". */
    static final Pattern LVL = Pattern.compile("^lv[il1|]?(\\d{1,3})$");
    static final Pattern LEVEL = Pattern.compile("^level(\\d{1,3})(?!\\d)");

    /** The box's text and the boxes right of it on its row, normalised and joined. */
    static String rest(List<PickParser.Box> boxes, PickParser.Box b) {
        List<PickParser.Box> row = new java.util.ArrayList<>();
        for (PickParser.Box o : boxes) if (o.l >= b.l && Math.abs(o.cy() - b.cy()) <= Math.max(b.h(), o.h()) / 2) row.add(o);
        row.sort((x, y) -> Integer.compare(x.l, y.l));
        StringBuilder sb = new StringBuilder();
        for (PickParser.Box o : row) sb.append(o.norm());
        return sb.toString();
    }

    static int sane(String digits, boolean lvlPrefixDigit) {
        int v = Integer.parseInt(digits);
        if (v > 100 && lvlPrefixDigit && digits.startsWith("1")) v = Integer.parseInt(digits.substring(1));
        return v >= 1 && v <= 100 ? v : -1;
    }

    /** The last parse() read the Drop Chances popup (opened on purpose), not the main screen's XP bar. */
    public static boolean lastFromPopup;

    /** Where the last parse() read the main screen's level ("Lvl 58"): {x0, y0, x1, y1}; null when it did not. */
    private static int[] lastBox;

    /** The main screen's level label, {x0, y0, x1, y1}; null when it is not read on this screen. */
    public static int[] levelBox(List<PickParser.Box> boxes, int screenW) {
        parse(boxes, screenW);
        return lastBox;
    }

    /** -1 when no forge level is on screen. */
    public static int parse(List<PickParser.Box> boxes, int screenW) {
        lastFromPopup = false;
        lastBox = null;
        // the popup ("Level 58" and "Drop Chances" may come as one word each or as two)
        boolean drop = false;
        for (PickParser.Box b : boxes) if (rest(boxes, b).startsWith("dropchance")) drop = true;
        if (drop) {
            int lv = -1;
            for (PickParser.Box b : boxes) {
                if (!b.norm().startsWith("level")) continue;
                Matcher m = LEVEL.matcher(rest(boxes, b));
                if (!m.find()) continue;
                int v = sane(m.group(1), false);
                if (v < 0 || lv > 0 && v != lv) return -1;   // paging through another level's odds
                lv = v;
            }
            if (lv > 0) { lastFromPopup = true; return lv; }
        }
        // the main screen: the level next to the XP bar ("Lvl 58" may come as one word or as "Lv" + "I58")
        for (PickParser.Box b : boxes) {
            if (!XP.matcher(b.norm()).matches()) continue;
            List<PickParser.Box> row = new java.util.ArrayList<>();
            for (PickParser.Box o : boxes)
                if (o != b && o.l >= b.r && Math.abs(o.cy() - b.cy()) <= Math.max(b.h(), o.h())) row.add(o);
            row.sort((x, y) -> Integer.compare(x.l, y.l));
            StringBuilder n = new StringBuilder();
            int[] at = null;
            for (PickParser.Box o : row) {
                n.append(o.norm());
                at = at == null ? new int[]{o.l, o.t, o.r, o.b}
                        : new int[]{at[0], Math.min(at[1], o.t), Math.max(at[2], o.r), Math.max(at[3], o.b)};
                Matcher m = LVL.matcher(n);
                if (!m.matches()) continue;
                boolean extra = n.length() > 2 && n.charAt(2) == '1' && m.group(1).length() > 2;
                int v = sane(m.group(1), extra || m.group(1).length() == 3);
                if (v > 0) { lastBox = at; return v; }
            }
        }
        return -1;
    }

    /** "+8 > +10" (the ">" may come as another sign), or "+20" alone when the mastery is maxed. */
    static final Pattern BONUS = Pattern.compile("^\\+(\\d{1,3})(?:[^\\d+]{1,3}\\+\\d{1,3})?$");

    /** Why the last Max Item Level popup gave no bonus (for the log), "" otherwise. */
    public static String lastBonusFailure = "";

    /** "Max Item Level" as ML Kit may read it: the I as l / 1 / |. */
    static boolean maxItemTitle(String rest) {
        return rest.replaceAll("[l1|!]", "i").startsWith("maxitemievei");
    }

    /**
     * The Max Item Level mastery's popup (2026-11-16: "Max Item Level", "Lvl 4", "+8 > +10"): the bonus it gives now
     * (+8), so items can drop up to level 100 + 8. -1 when that popup is not on screen.
     */
    public static int maxItemLevelBonus(List<PickParser.Box> boxes) {
        lastBonusFailure = "";
        PickParser.Box title = null;
        for (PickParser.Box b : boxes) if (maxItemTitle(rest(boxes, b))) title = b;
        if (title == null) return -1;
        StringBuilder seen = new StringBuilder();
        for (PickParser.Box b : boxes) {
            if (b.t <= title.b) continue;
            String r = OtherItemParser.zeros(rest(boxes, b));   // "+1O": the font's 0 read as O (2026-11-17)
            Matcher m = BONUS.matcher(r);
            if (m.matches()) return Integer.parseInt(m.group(1));
            if (r.startsWith("+")) seen.append(' ').append(b.text).append('@').append(b.l).append(',').append(b.t);
        }
        lastBonusFailure = "Max Item Level popup: bonus not read |" + seen;
        return -1;
    }

    /** Why the last Movement Speed mastery popup gave no multiplier (for the log), "" otherwise. */
    public static String lastMoveFailure = "";

    /** "x1.20" (the x may come as X / × / *), or "x1.20 > x1.25" in one box. */
    static final Pattern MULT = Pattern.compile("^[x×*]\\s?([12][.,]\\d{1,2}).*");
    static final Pattern MASTERY_LVL = Pattern.compile("^lv[l1i|]?\\.?\\s?(\\d{1,2})$");

    /**
     * The Movement Speed mastery's popup (laid out like Max Item Level's: title, "Lvl N", "x1.20 > x1.25"): the
     * multiplier it gives now. Movement Speed mastery: 1.00 at level 0, +0.05 a
     * level, 2.00 at 20. The value read wins; the level alone gives 1 + 0.05 x N. -1 when that popup is not on screen.
     * A Pick One card's "+3% Movement Speed" is no title: the title box must be the words alone.
     */
    public static double moveMastery(List<PickParser.Box> boxes) {
        lastMoveFailure = "";
        // ML Kit may give the title as one box or as two words: the row from that box on, with nothing left of it
        // (a Pick One card's "+3.20% Movement Speed" has its number there)
        PickParser.Box title = null;
        for (PickParser.Box b : boxes) {
            if (!rest(boxes, b).replaceAll("[^a-z]", "").startsWith("movementspeed")) continue;
            boolean leftOfIt = false;
            for (PickParser.Box o : boxes)
                if (o != b && o.r <= b.l && Math.abs(o.cy() - b.cy()) <= Math.max(b.h(), o.h()) / 2) leftOfIt = true;
            if (!leftOfIt && !b.text.contains("%")) title = b;
        }
        if (title == null) return -1;
        // under the title (2026-11-21 popup: title at 796, "Lvl 4" at 1193, "x1.20 > x1.25" at 1361, title 50 high):
        // the value read wins over the level; a mastery list shows no title, so nothing else gets here
        double mult = -1, byLevel = -1;
        StringBuilder seen = new StringBuilder();
        for (PickParser.Box b : boxes) {
            int dy = b.t - title.t;
            if (dy <= 0 || dy > 16 * Math.max(1, title.h())) continue;
            String r = b.text.trim().toLowerCase(java.util.Locale.ROOT);
            Matcher m = MULT.matcher(r);
            if (m.matches()) {
                double x = Double.parseDouble(m.group(1).replace(',', '.'));
                if (x >= 1 && x <= 2.0001 && mult < 0) mult = x;
            } else if (r.startsWith("lv")) {
                Matcher l = MASTERY_LVL.matcher(rest(boxes, b).replace(" ", ""));
                if (l.matches() && Integer.parseInt(l.group(1)) <= 20 && byLevel < 0) byLevel = 1 + 0.05 * Integer.parseInt(l.group(1));
            }
            if (r.startsWith("x") || r.startsWith("lv")) seen.append(' ').append(b.text).append('@').append(b.l).append(',').append(b.t);
        }
        if (mult > 0) return mult;
        if (byLevel > 0) return Math.round(byLevel * 100) / 100.0;
        lastMoveFailure = "Movement Speed popup: multiplier not read |" + seen;
        return -1;
    }
}
