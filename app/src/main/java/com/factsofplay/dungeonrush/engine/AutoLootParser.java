package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Auto Loot popup ("Tap rarities to keep. The rest is auto-sold."): which rarities reach Pick One, read from the
 * screen instead of guessed from the history (2026-11-30, the user). Each rarity's tile shows its share of the drops
 * at the user's forge level, and "Kept: 0.32% of drops" is the sum of the ticked ones, so the ticked set is the one whose
 * shares add up to it (text only, no tick pixels). The sub stat Filter switch is read from its pixels: grey knob on a
 * grey track = off (2026-11-30), green track with a blue knob = on (an older screenshot, 7987d5f5). Which sub stats the filter keeps is
 * not read: the list under the switch scrolls; the drop model keeps estimating them from the found items.
 */
public final class AutoLootParser {
    private AutoLootParser() {}

    public static String lastFailure = "";

    public static final class Result {
        /** The ticked rarities (ItemMath tiers). */
        public final Set<Integer> keepTiers = new TreeSet<>();
        /** Each shown rarity's share of the drops, percent, by tier (-1 = not shown). */
        public final double[] shares = new double[ItemMath.TIERS.length];
        public double kept;
        /** The sub stat filter switch: TRUE on, FALSE off, null not read. */
        public Boolean filterOn;
        /** "Exceptional Items 0.76%": the share of drops that are Exceptional, percent; -1 not shown / not read. */
        public double exceptional = -1;

        public String describe() {
            StringBuilder sb = new StringBuilder("keep ");
            int i = 0;
            for (int t : keepTiers) sb.append(i++ > 0 ? ", " : "").append(name(t));
            if (keepTiers.isEmpty()) sb.append("nothing");
            sb.append(String.format(Locale.US, " (kept %.2f%% of drops)", kept));
            sb.append(" · filter ").append(filterOn == null ? "?" : filterOn ? "on" : "off");
            if (exceptional >= 0) sb.append(String.format(Locale.US, " · exceptional %.2f%%", exceptional));
            return sb.toString();
        }
    }

    /** "Immortal": a rarity as the game writes it. */
    public static String name(int t) {
        String n = ItemMath.TIERS[t];
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private static final Pattern PCT = Pattern.compile("^(\\d{1,3}(?:[.,]\\d{1,2})?)%$");
    /**
     * A tile's share as ML Kit garbles it (report 0805, 2026-12-10, a third of the frames while the user ticked rarities):
     * "40.87" (no %), "56.00l%", "40.87lo" (the % read as l / lo). The game writes shares with two decimals, so two
     * decimals and at most such a tail are a share; the font reads it again where it can.
     */
    private static final Pattern SHARE = Pattern.compile("^(\\d{1,3}[.,]\\d{2})(?:%|[lI|]%?|[lI|]?[o0]|)$");

    /** A tile's share as text, garbled or not; null when it is not one. */
    static Double share(String text) {
        String t = num(text);
        Matcher m = PCT.matcher(t);
        if (m.matches()) return Double.parseDouble(m.group(1).replace(',', '.'));
        m = SHARE.matcher(t);
        return m.matches() ? Double.parseDouble(m.group(1).replace(',', '.')) : null;
    }
    private static final Pattern KEPT = Pattern.compile("kept:?(\\d{1,3}(?:[.,]\\d{1,2})?)%");

    /**
     * A share as text, with the letter O ML Kit reads for a zero next to digits ("O.32%", 2026-11-30 on the maintainer's
     * Immortal tile: its swirls behind the 0).
     */
    static String num(String s) {
        return s.replace(" ", "").replaceAll("(?<=^|[0-9.,:])[Oo](?=[0-9.,%Oo])|(?<=[0-9.,])[Oo]", "0");
    }

    /** The popup is on screen (its hint line). */
    public static boolean looksLike(List<PickParser.Box> boxes) {
        StringBuilder sb = new StringBuilder();
        for (PickParser.Box b : boxes) sb.append(b.norm().replaceAll("[^a-z]", ""));
        String all = sb.toString();
        return all.contains("taprarities") || (all.contains("autoloot") && all.contains("autosold"));
    }

    /** @return null when this is not the popup or its rarities could not be told apart. */
    public static Result parse(List<PickParser.Box> boxes, BadgeSampler.Pixels px) {
        lastFailure = "";
        if (!looksLike(boxes)) return null;
        Result r = new Result();
        java.util.Arrays.fill(r.shares, -1);
        // rarity tiles: the name, its share right under it
        PickParser.Box[] shareBox = new PickParser.Box[ItemMath.TIERS.length];
        for (PickParser.Box n : boxes) {
            int tier = ItemMath.tier(n.text.trim());
            if (tier < 0 || !n.text.trim().matches("(?i)[a-z]+")) continue;
            int h = Math.max(1, n.b - n.t);
            PickParser.Box best = null;
            for (PickParser.Box p : boxes) {
                if (share(p.text) == null) continue;
                int dy = p.cy() - n.cy();
                if (dy <= 0 || dy > 3 * h || Math.abs(p.cx() - n.cx()) > Math.max(2 * h, (n.r - n.l))) continue;
                if (best == null || dy < best.cy() - n.cy()) best = p;
            }
            if (best == null) continue;
            r.shares[tier] = share(best.text);
            shareBox[tier] = best;
        }
        unnamedTiles(boxes, r, shareBox);
        // the shares read again with the game's font (2026-12-09: 16 of 16 right on the maintainer's four Auto Loot screenshots,
        // Divine's "0.01%" too, which ML Kit and Tesseract misread): where it reads a share, it stands
        if (px != null)
            for (int t = 0; t < shareBox.length; t++) {
                Double f = fontPct(px, widened(shareBox[t]));
                if (f != null && f != r.shares[t]) {
                    Evidence.note("AutoLootParser.font", name(t) + " " + shareBox[t].text + " -> " + f + "%");
                    r.shares[t] = f;
                }
            }
        // "Kept: 0.32% of drops": one line, or words on one row (ML Kit)
        PickParser.Box keptBox = null;
        for (PickParser.Box b : boxes) if (b.norm().replaceAll("[^a-z]", "").startsWith("kept")) { keptBox = b; break; }
        if (keptBox == null) { lastFailure = "no Kept line"; return null; }
        List<PickParser.Box> row = new ArrayList<>();
        int kh = Math.max(1, keptBox.b - keptBox.t);
        for (PickParser.Box b : boxes) if (Math.abs(b.cy() - keptBox.cy()) < kh * 0.6 && b.l >= keptBox.l) row.add(b);
        row.sort((a, b) -> Integer.compare(a.l, b.l));
        StringBuilder line = new StringBuilder();
        for (PickParser.Box b : row) line.append(b.text);
        Matcher km = KEPT.matcher(num(line.toString().toLowerCase(Locale.US)));
        if (!km.find()) { lastFailure = "Kept share not read: " + line; return null; }
        r.kept = Double.parseDouble(km.group(1).replace(',', '.'));
        for (PickParser.Box b : row) {
            if (!b.text.contains("%")) continue;
            Double f = fontPct(px, b);
            if (f != null && f != r.kept) {
                Evidence.note("AutoLootParser.font", "Kept " + b.text + " -> " + f + "%");
                r.kept = f;
            }
        }
        // the ticked set: the shares that add up to the kept share (each shown to 0.01)
        List<Integer> shown = new ArrayList<>();
        for (int t = 0; t < r.shares.length; t++) if (r.shares[t] > 0) shown.add(t);
        if (shown.isEmpty()) { lastFailure = "no rarity tiles"; return null; }
        Set<Set<Integer>> fits = new java.util.HashSet<>();
        for (int mask = 0; mask < (1 << shown.size()); mask++) {
            double sum = 0;
            Set<Integer> set = new TreeSet<>();
            for (int i = 0; i < shown.size(); i++) if ((mask & (1 << i)) != 0) { sum += r.shares[shown.get(i)]; set.add(shown.get(i)); }
            if (Math.abs(sum - r.kept) <= 0.006 * (set.size() + 1)) fits.add(set);
        }
        if (fits.size() != 1 && px != null) {
            // the shares alone do not tell (2026-12-09, report 1834: Immortal 3.12% + Divine 0.01% = Kept 3.13%,
            // Immortal alone 3.12% too): the tick in each tile's circle does
            Set<Integer> ticked = new TreeSet<>();
            boolean all = true;
            double sum = 0;
            for (int t : shown) {
                Boolean on = ticked(shareBox[t], px);
                if (on == null) { all = false; break; }
                if (on) { ticked.add(t); sum += r.shares[t]; }
            }
            if (all && (fits.contains(ticked) || fits.isEmpty() && Math.abs(sum - r.kept) <= 0.006 * (ticked.size() + 1))) {
                fits.clear();
                fits.add(ticked);
            }
        }
        if (fits.size() != 1) {
            lastFailure = String.format(Locale.US, "kept %.2f%% matches %d sets of the shares %s", r.kept, fits.size(), shown);
            return null;
        }
        r.keepTiers.addAll(fits.iterator().next());
        r.filterOn = filterSwitch(boxes, px);
        r.exceptional = exceptional(boxes);
        return r;
    }

    /**
     * A tile's share box half its height wider on each side for the font. When ML Kit garbles a share it draws the
     * box short too (report 0805: "40.87" at x 359-440 where the share runs from 346 to 470, the 4 cut in half, which
     * the font then read "10.87%"); the tile around a share is empty, so the wider box only takes in background.
     */
    static PickParser.Box widened(PickParser.Box b) {
        if (b == null) return null;
        int e = Math.max(1, (b.b - b.t) / 2);
        return new PickParser.Box(b.text, b.l - e, b.t, b.r + e, b.b);
    }

    /** A share read with the game's font ("3.12%"), null when it does not read as one. */
    static Double fontPct(BadgeSampler.Pixels px, PickParser.Box b) {
        if (px == null || b == null) return null;
        String f;
        try {
            f = CardReader.number(px, b.l, b.r, b.t, b.b, "0123456789.%");
        } catch (RuntimeException e) {
            return null;
        }
        if (f == null) return null;
        Matcher m = PCT.matcher(f);
        return m.matches() && f.contains(".") ? Double.parseDouble(m.group(1)) : null;
    }

    /**
     * A tile's share whose rarity name was not read (report 1834: "Immortal" on its swirls, every frame): the tiles
     * stand two to a row, rarer to the right and below, so a read neighbour gives its rarity. Only shares above the
     * Filter / Exceptional / Kept lines.
     */
    static void unnamedTiles(List<PickParser.Box> boxes, Result r, PickParser.Box[] shareBox) {
        int limit = Integer.MAX_VALUE;
        for (PickParser.Box b : boxes) {
            String t = b.norm().replaceAll("[^a-z]", "");
            if (t.equals("filter") || t.startsWith("exceptional") || t.startsWith("kept")) limit = Math.min(limit, b.t);
        }
        for (PickParser.Box u : boxes) {
            if (u.b >= limit || share(u.text) == null) continue;
            boolean known = false;
            for (PickParser.Box k : shareBox) if (k == u) known = true;
            if (known) continue;
            int h = Math.max(1, u.b - u.t), tier = -1;
            for (int t = 0; t < shareBox.length && tier < 0; t++) {
                PickParser.Box a = shareBox[t];
                if (a == null) continue;
                boolean row = Math.abs(a.cy() - u.cy()) < h, col = Math.abs(a.cx() - u.cx()) < 3 * h;
                if (row && !col) tier = t + (u.cx() > a.cx() ? 1 : -1);
                else if (col && !row) tier = t + (u.cy() > a.cy() ? 2 : -2);
            }
            if (tier < 0 || tier >= shareBox.length || shareBox[tier] != null) continue;
            r.shares[tier] = share(u.text);
            shareBox[tier] = u;
        }
    }

    /**
     * The tick in a tile's circle, up-left of its share (report 1834, the maintainer's screen: 41 - 43% white with the tick, none
     * without, the rest the circle's black). Null when the spot is not such a circle.
     */
    static Boolean ticked(PickParser.Box share, BadgeSampler.Pixels px) {
        if (share == null || px == null) return null;
        int w = px.width();
        int x0 = share.cx() - (int) (0.141 * w), y0 = share.cy() - (int) (0.047 * w), rad = Math.max(3, (int) (0.010 * w));
        int n = 0, white = 0, dark = 0;
        for (int dx = -rad; dx <= rad; dx++)
            for (int dy = -rad; dy <= rad; dy++) {
                if (dx * dx + dy * dy > rad * rad) continue;
                int x = x0 + dx, y = y0 + dy;
                if (x < 0 || y < 0 || x >= w || y >= px.height()) return null;
                int c = px.rgb(x, y), rr = c >> 16 & 255, g = c >> 8 & 255, bb = c & 255;
                n++;
                if (Math.min(rr, Math.min(g, bb)) > 215) white++;
                else if (Math.max(rr, Math.max(g, bb)) < 80) dark++;
            }
        Evidence.note("AutoLootParser.tick", String.format(Locale.US, "at %d,%d: white %d, dark %d of %d", x0, y0, white, dark, n));
        if (n == 0 || white + dark < 0.8 * n) return null;
        if (white >= 0.15 * n) return true;
        if (white < 0.03 * n) return false;
        return null;
    }

    /**
     * "Exceptional Items" with its share right of it on the row (2026-12-04, the popup at player level 80+:
     * "Exceptional Items 0.76%"); -1 when the row is not there.
     */
    static double exceptional(List<PickParser.Box> boxes) {
        for (PickParser.Box b : boxes) {
            String t = b.norm().replaceAll("[^a-z]", "");
            if (!t.startsWith("exceptional") || t.contains("keep") || t.contains("only")) continue;
            int h = Math.max(1, b.b - b.t);
            PickParser.Box best = null;
            for (PickParser.Box p : boxes) {
                if (p.l <= b.l || Math.abs(p.cy() - b.cy()) > h * 0.6 || !PCT.matcher(num(p.text)).matches()) continue;
                if (best == null || p.l < best.l) best = p;
            }
            if (best == null) continue;
            Matcher m = PCT.matcher(num(best.text));
            m.matches();
            return Double.parseDouble(m.group(1).replace(',', '.'));
        }
        return -1;
    }

    /** The Filter switch right of its word: TRUE green, FALSE grey knob on a grey track, null otherwise. */
    static Boolean filterSwitch(List<PickParser.Box> boxes, BadgeSampler.Pixels px) {
        if (px == null) return null;
        PickParser.Box f = null;
        for (PickParser.Box b : boxes) if (b.norm().replaceAll("[^a-z]", "").equals("filter")) { f = b; break; }
        if (f == null) return null;
        int h = Math.max(1, f.b - f.t);
        int y = f.cy(), x0 = f.r + (int) (1.2 * h), x1 = Math.min(px.width() - 1, f.r + 7 * h);
        int n = 0, green = 0, grey = 0;
        for (int x = x0; x <= x1; x++) {
            int c = px.rgb(x, y), rr = c >> 16 & 255, g = c >> 8 & 255, bb = c & 255;
            n++;
            if (g > 150 && g > rr + 80 && g > bb + 80) green++;
            else if (Math.max(rr, Math.max(g, bb)) - Math.min(rr, Math.min(g, bb)) < 20 && rr >= 90 && rr <= 210) grey++;
        }
        Evidence.note("AutoLootParser.filter", String.format(Locale.US, "x %d..%d y %d: green %d, grey %d of %d", x0, x1, y, green, grey, n));
        if (n == 0) return null;
        if (green >= 0.15 * n) return true;
        if (grey >= 0.5 * n && green == 0) return false;
        return null;
    }
}
