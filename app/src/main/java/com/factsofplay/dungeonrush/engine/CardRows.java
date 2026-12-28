package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Is there a stat row on a Pick One card that was not read? The sub stat count of PickParser.missing leaves one case
 * open (an exceptional item that lost one of its two exceptional lines); the card's own geometry closes it (issue #48).
 *
 * All distances are shares of the distance between the two headers, the same on every screen seen (7,353 recorded
 * readings on a 1272 px screen and 32 fixtures of 636 to 1272 px, 2026-12-28): rows follow one another at 0.095 (0.127 at
 * most, from the main stat to the first sub stat), and the lower card's last stat row is 0.400 to 0.415 above the
 * Choose buttons' text, because the popup is as high as its longer card needs. So
 *  - a wider step between two rows is a lost row between them;
 *  - more room than that over the buttons under BOTH cards is a lost last row, on one of the two;
 *  - under the shorter card the room is normal: whether a row is there is seen in the pixels (textUnder), where the
 *    card is flat down to its power row.
 */
final class CardRows {
    private CardRows() {}

    static final double PITCH = 0.095, STEP_MAX = 0.155, ROOM_MAX = 0.46;
    /** Rows nearer to the buttons than this are the power and its difference, whatever they were read as. */
    static final double POWER_ROOM = 0.35;
    /** Text columns that make a row, as a share of the header distance: "Chance" alone has about 0.2. */
    static final double TEXT_MIN = 0.06;

    /** Marks the cards of p whose rows show a lost one; keeps where each card's stat rows end (Pick.lastRow). */
    static void check(PickParser.Pick p, List<PickParser.Box> left, List<PickParser.Box> right) {
        double unit = p.rightHeader.cx() - p.leftHeader.cx();
        PickParser.Box choose = p.leftChoose != null ? p.leftChoose : p.rightChoose;
        Item[] items = {p.left, p.right};
        List<List<PickParser.Box>> cols = List.of(left, right);
        for (int i = 0; i < 2; i++) {
            List<Integer> ys = statRows(cols.get(i), items[i], choose == null ? Integer.MAX_VALUE : (int) (choose.cy() - POWER_ROOM * unit));
            if (ys.isEmpty()) continue;
            p.lastRow[i] = ys.get(ys.size() - 1);
            for (int k = 1; k < ys.size(); k++)
                if (ys.get(k) - ys.get(k - 1) > STEP_MAX * unit) {
                    items[i].lacks("a row between two stat rows was not read");
                    break;
                }
        }
        if (choose == null || p.lastRow[0] == 0 || p.lastRow[1] == 0) return;
        p.lastRowLost = choose.cy() - Math.max(p.lastRow[0], p.lastRow[1]) > ROOM_MAX * unit;
    }

    /** Words a stat's name begins with and no wrapped rest does ("Damage", "Chance", "Hit" may be a rest). */
    private static final java.util.regex.Pattern NAME_START = java.util.regex.Pattern.compile(
            "^(?:lifesteal|attack|double|critical|block|melee|ranged|companion|triple|mega|thorns|movement|knockback)[a-z]*$");

    /**
     * The middle of each stat row, the main stat's first, down to y = end. A stat's name without a value is a row half
     * read: its letters would only go to the end of the line above, and the line be lost unseen.
     */
    private static List<Integer> statRows(List<PickParser.Box> col, Item it, int end) {
        List<Integer> ys = new ArrayList<>();
        String above = "";
        for (List<PickParser.Box> row : PickParser.rows(col)) {
            StringBuilder raw = new StringBuilder();
            int t = Integer.MAX_VALUE, b = 0;
            for (PickParser.Box x : row) {
                raw.append(x.text);
                t = Math.min(t, x.t);
                b = Math.max(b, x.b);
            }
            int y = (t + b) / 2;
            if (y > end) break;
            String n = PickParser.normalize(raw.toString());
            if (!n.matches(".*([a-z]{2}|%).*")) continue;   // a number of the game's own screen behind the popup
            if (ys.isEmpty() && !PickParser.looksLikeStat(n)) continue;
            ys.add(y);
            if (NAME_START.matcher(n).matches() && above.matches(".*[a-z]")) it.lacks("the value of '" + n + "'");
            above = n;
        }
        return ys;
    }

    /** Marks a card that has text where its next stat row would be. */
    static void checkPixels(PickParser.Pick p, BadgeSampler.Pixels px) {
        PickParser.Box choose = p.leftChoose != null ? p.leftChoose : p.rightChoose;
        if (choose == null) return;
        double unit = p.rightHeader.cx() - p.leftHeader.cx();
        Item[] items = {p.left, p.right};
        int[] cx = {p.leftHeader.cx(), p.rightHeader.cx()};
        for (int i = 0; i < 2; i++) {
            // the longer card: its power row is next
            if (p.lastRow[i] == 0 || choose.cy() - p.lastRow[i] <= ROOM_MAX * unit) continue;
            int half = (int) (0.4 * unit);
            if (textUnder(px, cx[i] - half, cx[i] + half, p.lastRow[i], PITCH * unit, TEXT_MIN * unit))
                items[i].lacks("text under its last read stat row");
            else if (i == 1) p.rightClear = true;
        }
        p.judge();
    }

    /** Text in at least min columns of x0..x1 around one row pitch under y. */
    static boolean textUnder(BadgeSampler.Pixels px, int x0, int x1, int y, double pitch, double min) {
        x0 = Math.max(0, x0);
        x1 = Math.min(px.width(), x1);
        int y0 = (int) (y + 0.8 * pitch), y1 = Math.min(px.height() - 1, (int) (y + 1.2 * pitch));
        if (x1 <= x0) return false;
        boolean[] col = new boolean[x1 - x0];
        int[] buf = new int[x1 - x0];
        int n = 0;
        for (int yy = y0; yy <= y1; yy++) {
            px.row(yy, x0, buf.length, buf);
            for (int x = 0; x < buf.length; x++)
                if (!col[x] && StatReader.text(buf[x])) {
                    col[x] = true;
                    n++;
                }
        }
        return n >= min;
    }
}
