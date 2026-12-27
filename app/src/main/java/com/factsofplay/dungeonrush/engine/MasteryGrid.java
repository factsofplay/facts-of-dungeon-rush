package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Mastery tab's grid (2026-11-21 screenshot): 10 tiles in 3 columns, each with an icon and "Lvl N", no names.
 * The tiles come in a fixed order (NAMES), so a tile is known by its
 * place: the last row holds the 10th alone. Max levels: the number of levels of each mastery; a tile at its max
 * says "MAX" instead of "Lvl N".
 *
 * The suggestion is the first one not maxed of a fixed order for a player who watches no ads (2026-11-21). What
 * each one is used for:
 *  - EXP Boost Multiplier (3) / Extended EXP Boost (2): the ad speed boost's game speed and length
 *  - Offer Gem Chance (1): the rewarded chest, opened by watching an ad
 *  - Summon Capacity (7): pets per bone summon (the 100-bone button gives 15 + level, the
 *    200-bone one 35 + level, times the summon multiplier) and the ad summons too. More pets: more
 *    pet levels, and every owned pet's own damage / health counts (Pets).
 *  - Auto-Loot Speed (8): how many hammers one auto-forge step may use: speed only, no more items
 *  - Max Pickaxe (11): mining (ores, the wings' material); Offline Earning Rate (5) / Max Offline Time (4):
 *    the offline earnings (an ad only doubles them)
 *  - Max Item Level (10): the drop level cap (low value, DropModel); Movement Speed (6): walking (no PvP value, PvpSim)
 * Offline (14400 s = 4 h x the Max Offline Time multiplier; the earnings x the Offline
 * Earning Rate): for 10 h of sleep and a visit every 4 h by day (2026-11-21) only the
 * night is cut off, so +0.1 Max Offline Time adds 0.4 h of about 19 offline hours a day (+2%), while the rate's
 * +0.05 on x1.30 adds 3.8% to all of them for the same 120 gems.
 * Max Pickaxe: the pickaxe cap (30 + bought offer tiers + the mastery; the regeneration, 1 per 5 min, stops
 * at the cap): with a visit every 4 h and 10 h of
 * sleep the cap is hit about 5 times a day, so +1 is about +5 pickaxes a day (+3% at a cap of 33), 160 gems.
 * The star goes to the one of these four whose next level adds the most per gem (gain), each counted on what it
 * multiplies: Summon Capacity the pets of a 200-bone summon (35 + level), Offline Earning Rate and Max Offline Time the
 * offline hours of a day (night min(10, 4 x multiplier) + DAY_OFFLINE), Max Pickaxe the pickaxes a day (cap hit at
 * night and in 3.5 four-hour gaps, 12 an hour). Values and gem costs per level: the tables below (the cost listed
 * with level L is the price of L -> L+1; checked on the Movement Speed and Max Item Level popups). The rest is not
 * starred (ads, speed only, or no value found).
 */
public final class MasteryGrid {
    private MasteryGrid() {}

    public static final String[] NAMES = {"Auto-Loot Speed", "EXP Boost Multiplier", "Offer Gem Chance", "Summon Capacity",
            "Max Offline Time", "Max Pickaxes", "Max Item Level", "Extended EXP Boost", "Offline Earning Rate", "Movement Speed"};
    public static final int[] MAX = {15, 20, 13, 5, 10, 10, 10, 10, 19, 20};
    static final int[] CANDIDATES = {3, 8, 4, 5};
    /** From one row of tiles to the next, as a share of the canvas width. */
    private static final double ROW_PITCH = 0.346;
    /** The player's day (2026-11-21): 10 h of sleep, a visit every 4 h while awake (about 1 h in the game a day). */
    static final double SLEEP_H = 10, DAY_OFFLINE_H = 13, DAY_GAPS = 3.5, GAP_H = 4;
    /** {gem cost of L -> L+1, value at L} for L = 1.. (level 0: base value, below). */
    static final double[][] SUMMON = {{60, 1}, {120, 2}, {160, 3}, {200, 4}, {250, 5}};
    static final double[][] OFFLINE_RATE = {{10, 1.05}, {20, 1.1}, {40, 1.15}, {60, 1.2}, {90, 1.25}, {120, 1.3}, {160, 1.35},
            {200, 1.4}, {250, 1.5}, {300, 1.6}, {360, 1.7}, {420, 1.8}, {490, 1.9}, {560, 2.0}, {640, 2.1}, {720, 2.2},
            {810, 2.3}, {900, 2.4}, {1000, 2.5}};
    static final double[][] OFFLINE_TIME = {{10, 1.1}, {20, 1.2}, {40, 1.3}, {60, 1.4}, {90, 1.5}, {120, 1.6}, {160, 1.7},
            {200, 1.8}, {250, 1.9}, {300, 2.0}};
    static final double[][] PICKAXE = {{60, 1}, {120, 2}, {160, 3}, {200, 4}, {250, 5}, {300, 6}, {350, 8}, {400, 10},
            {500, 12}, {600, 15}};
    /** Offline base 4 h; pickaxe cap 30, 1 pickaxe per 5 min. */
    static final double OFFLINE_BASE_H = 4, PICKAXE_BASE = 30, PICKAXE_PER_H = 12;

    static double value(double[][] t, int level, double base) { return level <= 0 ? base : t[Math.min(level, t.length) - 1][1]; }

    static double offlineHours(double mult) { return Math.min(SLEEP_H, OFFLINE_BASE_H * mult) + DAY_OFFLINE_H; }

    static double pickaxesADay(double cap) {
        return Math.min(SLEEP_H * PICKAXE_PER_H, cap) + DAY_GAPS * Math.min(GAP_H * PICKAXE_PER_H, cap);
    }

    /** {relative gain of the next level, its gem cost}; null at the max level. */
    static double[] next(int index, int level) {
        double[][] t;
        double now, then;
        switch (index) {
            case 3: t = SUMMON; if (level >= t.length) return null;
                now = 35 + value(t, level, 0); then = 35 + value(t, level + 1, 0); break;
            case 8: t = OFFLINE_RATE; if (level >= t.length) return null;
                now = value(t, level, 1); then = value(t, level + 1, 1); break;
            case 4: t = OFFLINE_TIME; if (level >= t.length) return null;
                now = offlineHours(value(t, level, 1)); then = offlineHours(value(t, level + 1, 1)); break;
            case 5: t = PICKAXE; if (level >= t.length) return null;
                now = pickaxesADay(PICKAXE_BASE + value(t, level, 0)); then = pickaxesADay(PICKAXE_BASE + value(t, level + 1, 0)); break;
            default: return null;
        }
        double cost = t[Math.max(0, level - 1)][0];
        return new double[]{then / now - 1, cost};
    }

    public static final class Tile {
        public final int index, level;
        public final PickParser.Box box;
        Tile(int index, int level, PickParser.Box box) { this.index = index; this.level = level; this.box = box; }
    }

    public static final class Result {
        public final List<Tile> tiles = new ArrayList<>();
        /** null when every ranked one is maxed, or its tile was not read. */
        public Tile suggested;
        /** The suggested one's next level: what it adds (0.038 = +3.8%) and its gem cost. */
        public double gain;
        public int cost;
        public String note = "";
    }

    static final Pattern ONE = Pattern.compile("^lv[l1i|]?\\.?\\s?(\\d{1,2})$");

    /** The words a mastery's popup describes it with ("Increases the ...", "Extends the active duration ..."). */
    static final java.util.Set<String> POPUP_VERBS = new java.util.HashSet<>(java.util.Arrays.asList("increases", "extends"));
    /** Stands for "MAX" until the tile's place says which mastery it is. */
    private static final int AT_MAX = -1;

    static String letters(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""); }

    /** The grid with its tiles, or null when this frame is not the Mastery tab (or a mastery's popup is open). */
    public static Result parse(List<PickParser.Box> boxes, int screenW) {
        if (boxes == null || boxes.isEmpty()) return null;
        // levels: "Lvl 4" as one box (lines) or "Lvl" + "4" (ML Kit words)
        List<PickParser.Box> lv = new ArrayList<>();
        List<Integer> lvl = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            // a maxed tile counts too: without it its row had two tiles and the grid scrolled to the top was not
            // known (issue #43: Summon Capacity at its max)
            if (b.text.trim().equalsIgnoreCase("max")) {
                lv.add(b);
                lvl.add(AT_MAX);
                continue;
            }
            if (!b.text.trim().toLowerCase(Locale.ROOT).startsWith("lv")) continue;
            // the word and up to two more right after it on the same line ("Lvl" "4", "Lv" "I1", "Lv" "I" "5")
            PickParser.Box cur = b;
            StringBuilder t = new StringBuilder(b.text.trim());
            int right = b.r;
            for (int k = 0; k <= 2; k++) {
                Matcher m = ONE.matcher(t.toString().toLowerCase(Locale.ROOT).replace(" ", ""));
                if (m.matches()) {
                    lv.add(new PickParser.Box(t.toString(), b.l, b.t, right, b.b));
                    lvl.add(Integer.parseInt(m.group(1)));
                    break;
                }
                PickParser.Box next = null;
                for (PickParser.Box o : boxes)
                    if (o != cur && o.l >= cur.r - 2 && o.l - cur.r < 1.5 * b.h() && Math.abs(o.cy() - b.cy()) < b.h() / 2
                            && (next == null || o.l < next.l)) next = o;
                if (next == null || t.length() > 8) break;
                t.append(next.text.trim());
                right = next.r;
                cur = next;
            }
        }
        if (lv.size() < 4) return null;
        int topLv = Integer.MAX_VALUE;
        for (PickParser.Box b : lv) topLv = Math.min(topLv, b.t);
        boolean title = false, tab = false;
        for (PickParser.Box b : boxes) {
            String l = letters(b.text);
            if (l.equals("mastery") && b.b <= topLv) title = true;
            if (l.equals("companions")) tab = true;
            // a mastery's popup over the grid: no star under it
            if (POPUP_VERBS.contains(l)) return null;
            String line = letters(PickParser.joinLine(b, boxes, o -> true).text);
            for (String n : NAMES) if (line.equals(letters(n))) return null;
        }
        if (!title || !tab) return null;
        // rows (bottom up) and columns
        float rowTol = Ui.w(0.04, screenW), pitch = Ui.w(0.27, screenW);   // canvas units (Ui)
        int minCx = Integer.MAX_VALUE;
        for (PickParser.Box b : lv) minCx = Math.min(minCx, b.cx());
        List<Integer> rowsY = new ArrayList<>();
        for (PickParser.Box b : lv) {
            boolean found = false;
            for (int y : rowsY) if (Math.abs(y - b.cy()) <= rowTol) found = true;
            if (!found) rowsY.add(b.cy());
        }
        rowsY.sort((a, c) -> Integer.compare(c, a));   // bottom first
        Result r = new Result();
        // rows one tile pitch apart: with a row in between not read, the places would be counted wrong
        for (int k = 1; k < rowsY.size(); k++)
            if (Math.abs(rowsY.get(k - 1) - rowsY.get(k) - Ui.w(ROW_PITCH, screenW)) > rowTol) {
                r.note = "a row was not read";
                return r;
            }
        int bottomCount = 0;
        for (PickParser.Box b : lv) if (Math.abs(b.cy() - rowsY.get(0)) <= rowTol) bottomCount++;
        // the last row (the 10th alone) at the bottom; or scrolled to the top: the three full rows, the first on top
        boolean fromTop = false;
        if (bottomCount != 1) {
            boolean threeFull = rowsY.size() == 3;
            for (int y : rowsY) {
                int n = 0;
                for (PickParser.Box b : lv) if (Math.abs(b.cy() - y) <= rowTol) n++;
                if (n != 3) threeFull = false;
            }
            if (!threeFull) {
                r.note = "rows did not match (scroll a little)";
                return r;
            }
            fromTop = true;
        }
        for (int i = 0; i < lv.size(); i++) {
            PickParser.Box b = lv.get(i);
            int row = -1;
            for (int k = 0; k < rowsY.size(); k++) if (Math.abs(rowsY.get(k) - b.cy()) <= rowTol) { row = k; break; }
            int col = Math.round((b.cx() - minCx) / pitch);
            int index;
            if (fromTop) index = 3 * (rowsY.size() - 1 - row) + col;
            else {
                if (row == 0 && col != 0) return null;
                index = row == 0 ? 9 : 9 - 3 * row + col;
            }
            if (row < 0 || col < 0 || col > 2 || index < 0 || index > 9) continue;
            int level = lvl.get(i) == AT_MAX ? MAX[index] : lvl.get(i);
            if (level > MAX[index]) continue;
            r.tiles.add(new Tile(index, level, b));
        }
        double best = 0;
        for (int p : CANDIDATES) {
            Tile t = null;
            for (Tile x : r.tiles) if (x.index == p) t = x;
            if (t == null) continue;
            double[] n = next(p, t.level);
            if (n == null || n[0] <= 0) continue;
            if (n[0] / n[1] > best) { best = n[0] / n[1]; r.suggested = t; r.gain = n[0]; r.cost = (int) n[1]; }
        }
        if (r.suggested != null) return r;
        r.note = "all four maxed or not read";
        return r;
    }
}
