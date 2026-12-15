package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * The equipped pets on a profile popup: the three circles under the item tiles, each with a pet's icon. Every pet
 * learned on this phone (IconBank: its circle, named by its popup) is laid over a circle at the icon's place and
 * size, the best match wins. A pet not learned yet is not guessed: its circle is left out.
 *
 * The circles (measured on six profiles, 2026-11-11..14, 1182 px wide screens): centres at the screen centre and
 * +-0.1015 W, diameter ~0.0855 W, in a row between the tiles and the stat lines.
 */
public final class PetMatcher {
    private PetMatcher() {}

    static final double SPACING = 0.1015, DIAMETER = 0.0855;
    /** The circle's centre is known to a few pixels: the icon is searched only this far around it (fraction of d). */
    static final double SHIFT = 0.04;
    /**
     * Mean colour distance the right pet stays under, and how much worse the next pet must fit. Learned circles on the
     * test screens: the same pet on another profile 59..62, another pet 117 and more.
     */
    static final double MAX_SCORE = 100, MARGIN = 1.25;
    /** With only one pet learned there is no next pet to compare: the fit itself must be this close. */
    static final double SURE_SCORE = 90;

    public static final class Match {
        public Pets.Def def;
        public double score, second;
    }

    /** The pet in the circle centred at (cx, cy) of diameter d, or null. */
    public static Match match(BadgeSampler.Pixels px, int cx, int cy, int d) {
        // the best fit of each learned pet (a pet may have several templates); the second is another pet's
        java.util.Map<String, Double> byPet = new java.util.HashMap<>();
        for (WeaponMatcher.Icon ic : IconBank.current().pets()) {
            double sc = WeaponMatcher.place(px, cx, cy, d, ic, SHIFT);
            byPet.merge(ic.name, sc, Math::min);
        }
        double best = Double.MAX_VALUE, second = Double.MAX_VALUE;
        String bestName = null;
        for (java.util.Map.Entry<String, Double> e : byPet.entrySet()) {
            double sc = e.getValue();
            if (sc < best) { second = best; best = sc; bestName = e.getKey(); }
            else if (sc < second) second = sc;
        }
        Pets.Def bestDef = bestName == null ? null : Pets.byName(bestName);
        int bi = bestName == null ? -1 : 0;
        int r = (int) Math.round(d * (0.5 + SHIFT));
        Evidence.thumb("PetMatcher", px, cx - r, cy - r, cx + r, cy + r, 32);
        Evidence.note("PetMatcher", String.format(java.util.Locale.US, "(%d,%d) d=%d: %s %.1f, second %.1f%s", cx, cy, d,
                bi < 0 ? "-" : bestDef == null ? "?" : bestDef.name, best, second,
                bi < 0 || best > MAX_SCORE || second < MARGIN * best ? " (no match)" : ""));
        if (bi < 0 || best > MAX_SCORE || second < MARGIN * best) return null;
        if (second == Double.MAX_VALUE && best > SURE_SCORE) return null;
        Match m = new Match();
        m.def = bestDef;
        m.score = best;
        m.second = second;
        return m;
    }

    /** Background of the profile popup. */
    static boolean background(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return Math.abs(r - 46) + Math.abs(g - 44) + Math.abs(b - 45) <= 60;
    }

    /**
     * The row of pet circles between yTop and yBottom: the band of non-background pixels at the screen centre about
     * as high as a circle. Returns {centre y, diameter} or null.
     */
    public static int[] findRow(BadgeSampler.Pixels px, int yTop, int yBottom) {
        int W = px.width();
        int x0 = (int) (W / 2.0 - Ui.w(0.04, W)), x1 = (int) (W / 2.0 + Ui.w(0.04, W));   // the UI scales with the height (Ui)
        int dExp = Math.round(Ui.w(DIAMETER, W));
        int[] buf = new int[x1 - x0];
        int y = Math.max(0, yTop), runStart = -1;
        int[] best = null;
        for (; y <= Math.min(px.height() - 1, yBottom); y++) {
            px.row(y, x0, buf.length, buf);
            int n = 0;
            for (int c : buf) if (!background(c)) n++;
            boolean on = n > 0.3 * buf.length;
            if (on && runStart < 0) runStart = y;
            if ((!on || y == yBottom) && runStart >= 0) {
                int h = y - runStart;
                // a run cut by the search start is the tile row above, not a circle
                if (h >= 0.8 * dExp && h <= 1.25 * dExp && best == null && runStart > Math.max(0, yTop)) best = new int[]{(runStart + y) / 2, h};
                runStart = -1;
            }
        }
        return best;
    }

    /**
     * How many of the three pet circles hold a pet, recognised or not: a circle counts when most of the square inside
     * it is not popup background. 0 when the row is not found.
     */
    public static int circles(BadgeSampler.Pixels px, int yTop, int yBottom) {
        int[] row = findRow(px, yTop, yBottom);
        if (row == null) return 0;
        int W = px.width(), half = Math.max(1, row[1] / 4), n = 0;
        int[] buf = new int[2 * half];
        for (int k = -1; k <= 1; k++) {
            int cx = (int) Math.round(W / 2.0 + Ui.w(k * SPACING, W)), x0 = cx - half;
            if (x0 < 0 || x0 + buf.length > W) continue;
            int filled = 0, all = 0;
            for (int y = Math.max(0, row[0] - half); y < Math.min(px.height(), row[0] + half); y++) {
                px.row(y, x0, buf.length, buf);
                for (int c : buf) { all++; if (!background(c)) filled++; }
            }
            if (all > 0 && filled > 0.5 * all) n++;
        }
        return n;
    }

    /** The equipped pets, left to right; a circle that fits no pet clearly is left out. */
    public static List<Pets.Def> read(BadgeSampler.Pixels px, int yTop, int yBottom) {
        return read(px, yTop, yBottom, null);
    }

    /** Also gives where they are: the x of each pet read, then the row's centre y as the last entry (for the overlay). */
    public static List<Pets.Def> read(BadgeSampler.Pixels px, int yTop, int yBottom, List<Integer> where) {
        List<Pets.Def> out = new ArrayList<>();
        int[] row = findRow(px, yTop, yBottom);
        Evidence.note("PetMatcher.row", row == null ? "pet row not found (" + yTop + ".." + yBottom + ")" : "y=" + row[0] + " d=" + row[1]);
        if (row == null) return out;
        int W = px.width();
        for (int k = -1; k <= 1; k++) {
            int x = (int) Math.round(W / 2.0 + Ui.w(k * SPACING, W));
            Match m = match(px, x, row[0], row[1]);
            if (m != null && m.def != null) {
                out.add(m.def);
                if (where != null) where.add(x);
            }
        }
        if (where != null && !out.isEmpty()) where.add(row[0]);   // findRow: {centre y, height}
        return out;
    }
}
