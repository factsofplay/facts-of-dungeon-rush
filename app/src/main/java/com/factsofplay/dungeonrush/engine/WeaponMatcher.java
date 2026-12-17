package com.factsofplay.dungeonrush.engine;

/**
 * Which weapon is on a profile's weapon tile, from its icon: the weapon pictures learned on this phone (IconBank) are
 * laid over the tile at the icon's place and size, and the one whose colours match best wins. Only the weapons of
 * the tile's rarity are tried. That gives the weapon kind (melee / ranged) even when the profile shows both Melee and
 * Ranged Damage. A weapon not learned yet is not guessed: with no clear fit the result is null.
 */
public final class WeaponMatcher {
    private WeaponMatcher() {}

    static final class Icon {
        String name;
        int rarity;
        boolean ranged;
        double aspect = 1;
        /** The template's frame as a fraction of the matched size (tile pitch, circle diameter); 0 = 0.50..0.66. */
        double scale;
        float[] x, y;
        int[] rgb;
    }

    public static final class Match {
        public String name;
        public boolean ranged;
        /** Mean colour distance of the best weapon, and of the best weapon of the other kind. */
        public double score, otherKind;
    }

    /**
     * Colour distance (sum of |dR|+|dG|+|dB|, mean over the icon's pixels) the right weapon stays under. Learned
     * templates on the test screens: the same item in another screen 29..48, other items 101 and more.
     */
    static final double MAX_SCORE = 90;
    /** The other kind must fit this much worse. */
    static final double KIND_MARGIN = 1.4;
    /**
     * With no learned weapon of the other kind in the tile's rarity there is nothing to compare against: the fit
     * itself must then be this close (a weapon not learned yet fits a learned one of its rarity worse than this).
     */
    static final double SURE_SCORE = 75;

    /**
     * @param cx, cy the tile's centre; s the tile pitch; rarity the tile's rarity index (null = try all)
     * @return the weapon, or null when no weapon fits clearly
     */
    public static Match match(BadgeSampler.Pixels px, int cx, int cy, int s, Integer rarity) {
        double best = Double.MAX_VALUE, bestOther = Double.MAX_VALUE;
        Icon bestIcon = null;
        double[] byKind = {Double.MAX_VALUE, Double.MAX_VALUE};   // melee, ranged
        for (Icon ic : IconBank.current().weapons()) {
            if (rarity != null && ic.rarity != rarity) continue;
            double sc = place(px, cx, cy, s, ic);
            int k = ic.ranged ? 1 : 0;
            byKind[k] = Math.min(byKind[k], sc);
            if (sc < best) { best = sc; bestIcon = ic; }
        }
        int r = (int) Math.round(0.42 * s);
        Evidence.thumb("WeaponMatcher", px, cx - r, cy - r, cx + r, cy + r, 32);
        if (bestIcon == null) return null;
        bestOther = byKind[bestIcon.ranged ? 0 : 1];
        Evidence.note("WeaponMatcher", String.format(java.util.Locale.US, "(%d,%d): %s %.1f, other kind %.1f", cx, cy, bestIcon.name, best, bestOther));
        if (best > MAX_SCORE || bestOther < KIND_MARGIN * best) return null;
        if (bestOther == Double.MAX_VALUE && best > SURE_SCORE) return null;
        Match m = new Match();
        m.name = bestIcon.name;
        m.ranged = bestIcon.ranged;
        m.score = best;
        m.otherKind = bestOther;
        return m;
    }

    /**
     * Best placement of one icon around the tile centre (size 0.50..0.66 of the pitch, shifted up to SHIFT). 0.08 was
     * too little on the maintainer's 1272 x 2772 phone (2026-12-01, an opponent's Eternal Crossbow 18 px = 0.10 of the pitch off the
     * centre worked out from the OCR boxes: 200.8 there, 110.8 in place; the weapon kind was then guessed from the
     * stats and came out melee).
     */
    static double place(BadgeSampler.Pixels px, int cx, int cy, int s, Icon ic) {
        return place(px, cx, cy, s, ic, SHIFT);
    }

    static final double SHIFT = 0.14;
    /** A learned template is tried at its frame's size and this much (fraction of s) smaller and larger. */
    static final double SCALE_SPREAD = 0.04;

    /** @param shift how far (fraction of s) the icon may sit off the centre */
    static double place(BadgeSampler.Pixels px, int cx, int cy, int s, Icon ic, double shift) {
        double best = Double.MAX_VALUE;
        int n = ic.x.length;
        if (n == 0) return best;
        double aLo = ic.scale > 0 ? ic.scale - SCALE_SPREAD : 0.50, aHi = ic.scale > 0 ? ic.scale + SCALE_SPREAD : 0.66;
        for (double a = aLo; a <= aHi + 0.001; a += 0.04) {
            double side = a * s, w = ic.aspect >= 1 ? side : side * ic.aspect, h = ic.aspect >= 1 ? side / ic.aspect : side;
            for (double dy = -shift; dy <= shift + 0.001; dy += 0.02)
                for (double dx = -shift; dx <= shift + 0.001; dx += 0.02) {
                    double x0 = cx + dx * s - w / 2, y0 = cy + dy * s - h / 2;
                    long sum = 0;
                    for (int i = 0; i < n; i++) {
                        int x = (int) (x0 + ic.x[i] * w), y = (int) (y0 + ic.y[i] * h);
                        if (x < 0 || y < 0 || x >= px.width() || y >= px.height()) { sum += 765; continue; }
                        int c = px.rgb(x, y), t = ic.rgb[i];
                        sum += Math.abs((c >> 16 & 255) - (t >> 16 & 255)) + Math.abs((c >> 8 & 255) - (t >> 8 & 255))
                                + Math.abs((c & 255) - (t & 255));
                        if (sum / (double) n >= best) break;   // already worse
                    }
                    best = Math.min(best, sum / (double) n);
                }
        }
        return best;
    }
}
