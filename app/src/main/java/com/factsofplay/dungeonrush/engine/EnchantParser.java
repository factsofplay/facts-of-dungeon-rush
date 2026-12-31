package com.factsofplay.dungeonrush.engine;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the rune badges ("+6", "+4", ...) on the Enchantment screen.
 *
 *            Enchantment
 *   [+6]       [+4]                  [+4]
 *   weapon     helmet    gloves     wings
 *   [+1]                            [+1]
 *   offhand    ring      necklace   cloak
 *
 * Positions are measured relative to the centred title and the screen width (2 x title centre):
 * badge rows sit 0.118 and 0.288 widths below the title, badge columns at 0.092 / 0.305 / 0.52 / 0.738.
 * The "Lvl N" labels under the tiles are elsewhere (0.21 / 0.43 ... across, 0.255 / 0.425 down).
 *
 * OCR misses these small badges often, so OCR alone cannot tell "no rune" from "not read". The capture
 * service therefore also samples the pixels at each badge spot (see {@link #badgeSpots}): a badge is a bright
 * coloured chip (60-75% bright pixels), an empty spot is the dark panel (0%). {@link #combine} merges both:
 * read number -> that level; no badge -> 0 (a rune was moved away); badge but unread -> unknown (left out).
 */
public final class EnchantParser {
    private EnchantParser() {}

    private static final double[] ROW_Y = {0.118, 0.288};
    private static final double[] COL_X = {0.092, 0.305, 0.52, 0.738};
    private static final Slot[][] GRID = {
            {Slot.WEAPON, Slot.HELMET, Slot.GLOVES, Slot.WINGS},
            {Slot.OFFHAND, Slot.RING, Slot.NECKLACE, Slot.CLOAK},
    };
    private static final Pattern PLUS = Pattern.compile("^\\+\\s?(\\d{1,2})$");
    private static final Pattern BARE = Pattern.compile("^(\\d{1,2})$");

    public static PickParser.Box title(List<PickParser.Box> boxes) {
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.equals("enchantment") || n.equals("enchantrnent") || n.equals("enchantmen")) return b;
        }
        return null;
    }

    /** A spot to sample: slot, centre x/y in screen pixels, half size of the square. */
    public static class Spot {
        public final Slot slot;
        public final int x, y, half;
        Spot(Slot slot, int x, int y, int half) { this.slot = slot; this.x = x; this.y = y; this.half = half; }
    }

    /** Badge centres on this screen, or null if it is not the Enchantment screen. */
    public static List<Spot> badgeSpots(List<PickParser.Box> boxes) {
        PickParser.Box title = title(boxes);
        if (title == null) return null;
        int w = Ui.width(2 * title.cx());
        List<Spot> out = new java.util.ArrayList<>();
        // the UI scales with the screen's height and sits centred (Ui): fractions of the reference screen's width
        for (int r = 0; r < 2; r++)
            for (int c = 0; c < 4; c++)
                out.add(new Spot(GRID[r][c], Math.round(Ui.x(COL_X[c], w)), (int) Math.round(title.cy() + Ui.w(ROW_Y[r], w)),
                        Math.max(2, Math.round(Ui.w(0.008, w)))));
        return out;
    }

    /** The badges by slot, and the owned runes' levels read from their tiles' colours (null: not sampled). */
    public static class Badges extends EnumMap<Slot, Badge> {
        public List<Integer> owned;
        /** owned is surely all of them (BadgeSampler.owned): the game shows 15 at once, the lowest first. */
        public boolean ownedWhole;

        public Badges() {
            super(Slot.class);
        }
    }

    /**
     * The owned runes' tiles (the panel under the slots): 5 columns, 3 rows in view, in widths from the screen's
     * centre / below the title. A tile is coloured by its tier like the badges (2026-12-06 screenshot: Lvl 1 (192,192,192),
     * Lvl 2 (208,192,144), Lvl 3 (176,224,80), Lvl 8 (48,64,192)); an empty place is the dark panel.
     * ML Kit read one "Lvl" label of five on the maintainer's phone (report 1250), so the colours decide.
     */
    static final double[] INV_COL = {0.160, 0.330, 0.5, 0.670, 0.840};
    static final double INV_ROW0 = 0.616, INV_ROW_STEP = 0.169;
    static final int INV_ROWS = 3;

    /** Sample spots per tile: x, y in screen pixels (a patch left of the rune's picture, above its label). */
    public static List<int[]> ownedSpots(List<PickParser.Box> boxes) {
        PickParser.Box title = title(boxes);
        if (title == null) return null;
        int sw = Ui.width(2 * title.cx());
        if (sw <= 0) return null;
        double u = Ui.w(1.0, sw);
        List<int[]> out = new java.util.ArrayList<>();
        for (int r = 0; r < INV_ROWS; r++)
            for (double c : INV_COL)
                out.add(new int[]{(int) Math.round(sw / 2.0 + (c - 0.5 - 0.050) * u), (int) Math.round(title.cy() + (INV_ROW0 + r * INV_ROW_STEP - 0.030) * u),
                        Math.max(2, (int) Math.round(0.010 * u))});
        return out;
    }

    /** What the pixels at one badge spot show. */
    public static class Badge {
        public final Boolean present;   // TRUE chip, FALSE empty panel, null unclear
        public final int rgb;           // dominant chip colour (0xRRGGBB), -1 if none
        public final Integer digits;    // the "+N" read with the game's font (GlyphReader), null if not readable
        public Badge(Boolean present, int rgb) { this(present, rgb, null); }
        public Badge(Boolean present, int rgb, Integer digits) { this.present = present; this.rgb = rgb; this.digits = digits; }
    }

    /**
     * Badge chip colour per rune tier, as the game draws it,
     * quantised to steps of 16 like the sampled pixels. Tier n is entry n-1.
     */
    private static final int[][] COLORS = {
            {1, 192, 192, 192},   // gray, game (202, 202, 202)
            {2, 224, 192, 144},   // tan, game (224, 198, 157)
            {3, 176, 224, 80},   // lime, game (181, 224, 92)
            {4, 64, 192, 240},   // light blue, game (69, 196, 255)
            {5, 240, 208, 96},   // yellow, game (255, 221, 97)
            {6, 160, 128, 240},   // purple, game (162, 136, 242)
            {7, 64, 160, 112},   // green, game (73, 168, 114)
            {8, 48, 64, 192},   // dark blue, game (60, 74, 194)
            {9, 224, 96, 96},   // red, game (230, 97, 97)
            {10, 240, 176, 48},  // orange, game (255, 178, 54)
            {11, 96, 64, 160},  // dark purple, game (100, 76, 173)
    };

    /** null if the colour is none of the known ones. */
    public static Integer levelFromColor(int rgb) {
        if (rgb < 0) return null;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        Integer best = null;
        double bestD = 32;   // the nearest tier wins; farther than this is not a badge colour (tiers are >= 53 apart)
        for (int[] c : COLORS) {
            double d = Math.sqrt(Math.pow(r - c[1], 2) + Math.pow(g - c[2], 2) + Math.pow(b - c[3], 2));
            if (d < bestD) { bestD = d; best = c[0]; }
        }
        return best;
    }

    /** Share of bright pixels at a spot -> TRUE badge, FALSE empty, null cannot tell. */
    public static Boolean presence(double brightShare) {
        if (brightShare >= 0.4) return Boolean.TRUE;
        if (brightShare <= 0.12) return Boolean.FALSE;
        return null;
    }

    /**
     * OCR numbers + pixels -> slot levels we are sure of (0 = no rune).
     * Empty spot -> 0; known chip colour -> its level (more reliable than OCR on these small badges);
     * unknown colour -> the digits read with the game's font, else the OCR number; otherwise left out (unknown).
     */
    public static Map<Slot, Integer> combine(Map<Slot, Integer> ocr, Map<Slot, Badge> badges) {
        Map<Slot, Integer> out = new EnumMap<>(Slot.class);
        for (Slot s : Slot.values()) {
            Badge bd = badges == null ? null : badges.get(s);
            Integer v = ocr == null ? null : ocr.get(s);
            Integer byDigits = bd == null ? null : bd.digits;
            if (bd != null && Boolean.FALSE.equals(bd.present) && byDigits == null) { out.put(s, 0); continue; }
            Integer byColor = bd != null && Boolean.TRUE.equals(bd.present) ? levelFromColor(bd.rgb) : null;
            if (byColor != null) out.put(s, byColor);
            else if (byDigits != null) out.put(s, byDigits);   // the digits, read with the game's font
            else if (v != null) out.put(s, v);
        }
        return out;
    }

    /** Slots with a badge we could not turn into a level, with its colour (for the log). */
    public static List<String> unread(Map<Slot, Integer> ocr, Map<Slot, Badge> badges) {
        List<String> out = new java.util.ArrayList<>();
        if (badges == null) return out;
        Map<Slot, Integer> got = combine(ocr, badges);
        for (Map.Entry<Slot, Badge> e : badges.entrySet())
            if (Boolean.TRUE.equals(e.getValue().present) && !got.containsKey(e.getKey()))
                out.add(Labels.slotName(e.getKey()) + String.format(" (color #%06X)", e.getValue().rgb & 0xFFFFFF));
        return out;
    }

    private static final Pattern LVL = Pattern.compile("^l\\s?[vu]\\s?[l1i|]\\s*\\.?\\s*(\\d{1,2})$");
    private static final Pattern LVL_ONLY = Pattern.compile("^l\\s?[vu]\\s?[l1i|]\\.?$");
    /** The owned runes' panel under the slots, in widths below the title (2026-12-06 screenshot: labels at 0.66, 0.83). */
    static final double INV_FROM = 0.55, INV_TO = 1.2;

    /**
     * The runes owned but not on (the panel under the slots): each tile's "Lvl N", highest first. null if it is not
     * the Enchantment screen. Only what is in view: a long list scrolls.
     * (2026-12-06: with every rune taken off the advice said "already the best": it only knew the ones on.)
     */
    public static List<Integer> owned(List<PickParser.Box> boxes) {
        PickParser.Box title = title(boxes);
        if (title == null) return null;
        int sw = Ui.width(2 * title.cx());
        if (sw <= 0) return null;
        double u = Ui.w(1.0, sw);
        List<Integer> out = new java.util.ArrayList<>();
        List<PickParser.Box> lvl = new java.util.ArrayList<>(), num = new java.util.ArrayList<>();
        for (PickParser.Box b : boxes) {
            double dy = (b.cy() - title.cy()) / u;
            if (dy < INV_FROM || dy > INV_TO) continue;
            String t = b.text.trim().toLowerCase(java.util.Locale.US);
            Matcher m = LVL.matcher(t);
            if (m.find()) {
                int v = Integer.parseInt(m.group(1));
                if (v >= 1 && v <= 11) out.add(v);
            } else if (LVL_ONLY.matcher(t).find()) lvl.add(b);
            else if (BARE.matcher(t).find()) num.add(b);
        }
        // "Lvl" and its number read as two boxes: the number just right of it on the same line
        for (PickParser.Box l : lvl)
            for (PickParser.Box n : num) {
                if (Math.abs(n.cy() - l.cy()) > 0.02 * u || n.cx() < l.cx() || n.cx() - l.cx() > 0.1 * u) continue;
                int v = Integer.parseInt(n.text.trim());
                if (v >= 1 && v <= 11) out.add(v);
                break;
            }
        out.sort(java.util.Collections.reverseOrder());
        return out;
    }

    /** null = not the Enchantment screen. Otherwise slot -> rune level for every badge that was read. */
    public static Map<Slot, Integer> parse(List<PickParser.Box> boxes) {
        PickParser.Box title = title(boxes);
        if (title == null) return null;
        int sw = Ui.width(2 * title.cx());
        if (sw <= 0) return null;
        // the page is centred and top-anchored (title 69 units below the top, equipment area at 321.6 units,
        // 4 x 150 cells with 40 between): fractions of the reference screen's width in canvas units, so other
        // screen shapes read the same
        double u = Ui.w(1.0, sw);

        Map<Slot, Integer> out = new EnumMap<>(Slot.class);
        for (PickParser.Box b : boxes) {
            String t = b.text.trim().replace('＋', '+');
            Matcher pm = PLUS.matcher(t), bm = BARE.matcher(t);
            boolean plus = pm.find();
            if (!plus && !bm.find()) continue;
            int level = Integer.parseInt(plus ? pm.group(1) : bm.group(1));
            if (level < 1 || level > 30) continue;
            double dy = (b.cy() - title.cy()) / u, x = 0.5 + (b.cx() - sw / 2.0) / u;
            // A "+N" may sit a little off; a bare number must be right on a badge (Lvl numbers are close by)
            double tolY = plus ? 0.04 : 0.02, tolX = plus ? 0.07 : 0.05;
            for (int r = 0; r < 2; r++) {
                if (Math.abs(dy - ROW_Y[r]) > tolY) continue;
                for (int c = 0; c < 4; c++) {
                    if (Math.abs(x - COL_X[c]) > tolX) continue;
                    Slot s = GRID[r][c];
                    if (!out.containsKey(s) || plus) out.put(s, level);
                }
            }
        }
        return out;
    }
}
