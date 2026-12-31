package com.factsofplay.dungeonrush.engine;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Enchantment screen pixels: is there a rune badge at each slot's spot, and what colour is its chip?
 * Pure Java (pixels come through {@link Pixels}) so it is tested on real screenshots without a phone.
 */
public final class BadgeSampler {
    private BadgeSampler() {}

    /** Minimal image access: 0xRRGGBB at (x, y). */
    /**
     * A part of the frame copied out (the bitmap is recycled right after OCR): the screen's size, its pixels only
     * inside x0, y0, w, h (black elsewhere).
     */
    public static Pixels region(int[] buf, int x0, int y0, int w, int h, int screenW, int screenH) {
        return new Pixels() {
            @Override public int width() { return screenW; }
            @Override public int height() { return screenH; }
            @Override public int rgb(int x, int y) {
                int rx = x - x0, ry = y - y0;
                return rx < 0 || ry < 0 || rx >= w || ry >= h ? 0 : buf[ry * w + rx] & 0xFFFFFF;
            }
            @Override public void row(int y, int xs, int n, int[] out) {
                int ry = y - y0;
                for (int i = 0; i < n; i++) {
                    int rx = xs + i - x0;
                    out[i] = rx < 0 || ry < 0 || rx >= w || ry >= h ? 0 : buf[ry * w + rx] & 0xFFFFFF;
                }
            }
        };
    }

    public interface Pixels {
        int width();

        int height();

        int rgb(int x, int y);

        /** n pixels of row y from x0 on, as rgb (one call instead of n where the bitmap can do that). */
        default void row(int y, int x0, int n, int[] out) {
            for (int i = 0; i < n; i++) out[i] = rgb(x0 + i, y);
        }
    }

    /**
     * The owned runes' levels from their tiles' colours, highest first (EnchantParser.ownedSpots). A place counts when
     * most of its patch is one known tier colour; the dark panel and anything else is no rune.
     */
    public static List<Integer> owned(List<PickParser.Box> boxes, Pixels img) {
        List<Integer> out = new java.util.ArrayList<>();
        owned(boxes, img, out);
        return out;
    }

    /** An empty place is the dark panel: 0x10 in every channel in 1,525 empty places of the bug reports. */
    private static final int PANEL_MAX = 0x2F;

    /**
     * The same into out; returns whether that is surely the whole stock: a place is empty (the dark panel) and every
     * other one has a tier's colour. A full panel may go on below.
     */
    static boolean owned(List<PickParser.Box> boxes, Pixels img, List<Integer> out) {
        List<int[]> spots = EnchantParser.ownedSpots(boxes);
        if (spots == null) return false;
        boolean known = true;
        int w = img.width(), h = img.height();
        for (int[] s : spots) {
            Map<Integer, Integer> colours = new HashMap<>();
            int total = 0;
            for (int dx = -s[2]; dx <= s[2]; dx += 2)
                for (int dy = -s[2]; dy <= s[2]; dy += 2) {
                    int x = s[0] + dx, y = s[1] + dy;
                    if (x < 0 || y < 0 || x >= w || y >= h) continue;
                    int c = img.rgb(x, y), r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    total++;
                    colours.merge(((r / 16 * 16) << 16) | ((g / 16 * 16) << 8) | (b / 16 * 16), 1, Integer::sum);
                }
            int best = -1, bestN = 0;
            for (Map.Entry<Integer, Integer> e : colours.entrySet())
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            Integer lv = total > 0 && bestN * 2 > total ? EnchantParser.levelFromColor(best) : null;
            if (lv != null) out.add(lv);
            else known &= bestN * 2 > total && (best >> 16 & 255) <= PANEL_MAX && (best >> 8 & 255) <= PANEL_MAX && (best & 255) <= PANEL_MAX;
            Evidence.note("BadgeSampler", String.format(java.util.Locale.US, "owned (%d,%d): color %s %d/%d -> %s",
                    s[0], s[1], best < 0 ? "-" : Evidence.hex(best), bestN, total, lv));
        }
        out.sort(java.util.Collections.reverseOrder());
        return known && out.size() < spots.size();
    }

    /** null when this is not the Enchantment screen, or the frame is dimmed (popup / animation). */
    public static Map<Slot, EnchantParser.Badge> sample(String allText, List<PickParser.Box> boxes, Pixels img) {
        if (allText == null || !allText.contains("nchant")) return null;
        List<EnchantParser.Spot> spots = EnchantParser.badgeSpots(boxes);
        if (spots == null) return null;
        int w = img.width(), h = img.height();
        // A popup's dark overlay or the open/close animation dims everything: the white title shows it.
        PickParser.Box t = EnchantParser.title(boxes);
        int whitest = 0;
        for (int x = Math.max(0, t.l); x < Math.min(w, t.r); x += 2)
            for (int y = Math.max(0, t.t); y < Math.min(h, t.b); y += 2) {
                int c = img.rgb(x, y);
                whitest = Math.max(whitest, Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255)));
            }
        Evidence.note("BadgeSampler", "title whiteness " + whitest + (whitest < 215 ? " (dimmed)" : ""));
        if (whitest < 215) return null;
        EnchantParser.Badges out = new EnchantParser.Badges();
        out.owned = new java.util.ArrayList<>();
        out.ownedWhole = owned(boxes, img, out.owned);
        for (EnchantParser.Spot sp : spots) {
            int bright = 0, total = 0;
            Map<Integer, Integer> colours = new HashMap<>();
            int reach = sp.half * 7 / 4;   // the chip is wider than the presence square
            for (int dx = -reach; dx <= reach; dx += 2) {
                for (int dy = -reach; dy <= reach; dy += 2) {
                    int x = sp.x + dx, y = sp.y + dy;
                    if (x < 0 || y < 0 || x >= w || y >= h) continue;
                    int c = img.rgb(x, y);
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                    if (Math.abs(dx) <= sp.half && Math.abs(dy) <= sp.half) {
                        total++;
                        if (mx > 110) bright++;
                    }
                    if (mx < 70 || mn > 215) continue;   // outline / digit, not the chip
                    int q = ((r / 16 * 16) << 16) | ((g / 16 * 16) << 8) | (b / 16 * 16);
                    colours.merge(q, 1, Integer::sum);
                }
            }
            if (total == 0) continue;
            int best = -1, bestN = 0;
            for (Map.Entry<Integer, Integer> e : colours.entrySet())
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            // the "+N" digits with the game's font (badge scale: tile pitch about 0.17 of the screen width here)
            Integer digits = GlyphReader.readBadge(img, sp.x, sp.y, Math.round(Ui.w(0.17, w)));
            out.put(sp.slot, new EnchantParser.Badge(EnchantParser.presence(bright / (double) total), best, digits));
            Evidence.note("BadgeSampler", String.format(java.util.Locale.US, "%s (%d,%d): bright %d/%d, color %s, digit %s",
                    sp.slot, sp.x, sp.y, bright, total, best < 0 ? "-" : Evidence.hex(best), digits));
        }
        return out;
    }
}
