package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Learns weapon and pet icons from the player's own screens, for WeaponMatcher and PetMatcher (IconBank keeps them).
 *
 * A weapon is learned where its picture shows next to its name: an item popup over a profile (name, rarity word,
 * "[Melee]" / "[Range]") and the Pick One cards (the same, on each card). The picture is an item tile like the
 * profile's: a square of the rarity colour with the art, the "Lvl N" label at its bottom. The template keeps the art
 * only (cutTile), in the tile's own frame, so it is laid over a profile tile at the tile's size.
 *
 * A pet is learned from an opponent's pet popup (its name) and his pet circles: the popup's picture picks which of
 * the three circles it is, and that circle becomes the template (cutCircle), the pet as the profile draws it.
 */
public final class IconLearner {
    private IconLearner() {}

    /** A profile tile's frame (its square, outline included) as a fraction of the tile pitch. */
    static final double TILE_FRAME = 0.853;
    /** Cells of the template grid across a frame. */
    static final int GRID = 24;
    /** A template needs this many art pixels (a picture that is mostly background is no lesson). */
    static final int MIN_PIXELS = 40;
    /** Background: within this colour distance (|dR|+|dG|+|dB|) of a colour that fills the frame's inner ring. */
    static final int BG_DIST = 60;

    /**
     * The art of an item picture (popup, Pick One card or profile tile) as a template in the picture's frame. Cut out:
     * the outline and corners (outer 10%), the "Lvl N" label (lower third), the rune badge corner (top left) and the
     * background (the colours that fill the frame's inner ring: a rarity colour and its pattern).
     *
     * @param cx, cy the picture's centre; side its width, outline included
     */
    static WeaponMatcher.Icon cutTile(BadgeSampler.Pixels px, double cx, double cy, double side) {
        double x0 = cx - side / 2, y0 = cy - side / 2;
        List<int[]> bg = ringColours(px, x0, y0, side, false);
        List<Float> xs = new ArrayList<>(), ys = new ArrayList<>();
        List<Integer> cs = new ArrayList<>();
        for (int gy = 0; gy < GRID; gy++)
            for (int gx = 0; gx < GRID; gx++) {
                float u = (gx + 0.5f) / GRID, v = (gy + 0.5f) / GRID;
                if (u < 0.10 || u > 0.90 || v < 0.10 || v > 0.64) continue;   // outline, corners, level label
                if (u < 0.30 && v < 0.30) continue;                            // rune badge
                int c = at(px, x0 + u * side, y0 + v * side);
                if (c < 0 || background(c, bg)) continue;
                xs.add(u); ys.add(v); cs.add(c);
            }
        return icon(xs, ys, cs, 0);
    }

    /** The pet in a profile's circle as a template in the circle's frame: inside the outline, without its fill. */
    static WeaponMatcher.Icon cutCircle(BadgeSampler.Pixels px, double cx, double cy, double d) {
        double x0 = cx - d / 2, y0 = cy - d / 2;
        List<int[]> bg = ringColours(px, x0, y0, d, true);
        List<Float> xs = new ArrayList<>(), ys = new ArrayList<>();
        List<Integer> cs = new ArrayList<>();
        for (int gy = 0; gy < GRID; gy++)
            for (int gx = 0; gx < GRID; gx++) {
                float u = (gx + 0.5f) / GRID, v = (gy + 0.5f) / GRID;
                if (Math.hypot(u - 0.5, v - 0.5) > 0.38) continue;   // the outline
                int c = at(px, x0 + u * d, y0 + v * d);
                if (c < 0 || background(c, bg)) continue;
                xs.add(u); ys.add(v); cs.add(c);
            }
        return icon(xs, ys, cs, 1.0);
    }

    static WeaponMatcher.Icon icon(List<Float> xs, List<Float> ys, List<Integer> cs, double scale) {
        WeaponMatcher.Icon ic = new WeaponMatcher.Icon();
        int n = cs.size() >= MIN_PIXELS ? cs.size() : 0;
        ic.aspect = 1;
        ic.scale = scale;
        ic.x = new float[n];
        ic.y = new float[n];
        ic.rgb = new int[n];
        for (int i = 0; i < n; i++) { ic.x[i] = xs.get(i); ic.y[i] = ys.get(i); ic.rgb[i] = cs.get(i); }
        return ic;
    }

    static int at(BadgeSampler.Pixels px, double x, double y) {
        int xi = (int) x, yi = (int) y;
        if (xi < 0 || yi < 0 || xi >= px.width() || yi >= px.height()) return -1;
        return px.rgb(xi, yi) & 0xffffff;
    }

    /**
     * The colours that fill the frame's inner ring (each at least 12% of it): the background. A tile's ring is the band
     * 10..17% inside its edges, a circle's the band at 0.32..0.38 of its diameter from the centre.
     */
    static List<int[]> ringColours(BadgeSampler.Pixels px, double x0, double y0, double side, boolean circle) {
        Map<Integer, long[]> bins = new HashMap<>();
        int total = 0;
        int steps = 64;
        for (int i = 0; i < steps; i++)
            for (int j = 0; j < 4; j++) {
                double u, v;
                if (circle) {
                    double a = 2 * Math.PI * i / steps, r = 0.32 + 0.02 * j;
                    u = 0.5 + r * Math.cos(a);
                    v = 0.5 + r * Math.sin(a);
                } else {
                    double t = (i + 0.5) / steps, in = 0.10 + 0.02 * j;
                    int edge = i % 4;
                    u = edge == 0 ? in : edge == 1 ? 1 - in : t;
                    v = edge == 2 ? in : edge == 3 ? 1 - in : t;
                    if (v > 0.64 || (u < 0.30 && v < 0.30)) continue;   // the label and the badge are no background
                }
                int c = at(px, x0 + u * side, y0 + v * side);
                if (c < 0) continue;
                int k = (c >> 20 & 15) << 8 | (c >> 12 & 15) << 4 | (c >> 4 & 15);
                long[] s = bins.computeIfAbsent(k, q -> new long[4]);
                s[0]++; s[1] += c >> 16 & 255; s[2] += c >> 8 & 255; s[3] += c & 255;
                total++;
            }
        List<int[]> out = new ArrayList<>();
        for (long[] s : bins.values())
            if (s[0] >= 0.12 * total) out.add(new int[]{(int) (s[1] / s[0]), (int) (s[2] / s[0]), (int) (s[3] / s[0])});
        return out;
    }

    static boolean background(int c, List<int[]> bg) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        for (int[] k : bg) if (Math.abs(r - k[0]) + Math.abs(g - k[1]) + Math.abs(b - k[2]) <= BG_DIST) return true;
        return false;
    }

    // ---- what the screens tell ----

    /** The rarity index of a rarity word ("Immortal", "[Rare]"), or -1. */
    static int rarityIndex(String word) {
        String r = Vocab.rarity(word);
        if (r == null) return -1;
        for (int i = 0; i < ProfileParser.RARITY_NAMES.length; i++)
            if (ProfileParser.RARITY_NAMES[i].equalsIgnoreCase(r)) return i;
        return -1;
    }

    /** A weapon's name without its tags: "[EXP] Void Scythe [Melee]" -> "Void Scythe". */
    static String bareName(String name) {
        return name.replaceAll("\\s*[\\[(][^\\])]*[\\])]\\s*", " ").replaceFirst("^\\+\\d+\\s*", "").trim();
    }

    /**
     * An item popup with a weapon (OtherItemParser): learns its picture. The kind is the popup's own "[Melee]" /
     * "[Range]" text. Returns the weapon's name when it taught, else null.
     */
    static String learnItemPopup(IconBank bank, List<PickParser.Box> boxes, BadgeSampler.Pixels px, int screenW, String profileKey) {
        OtherItemParser.OtherItem oi = OtherItemParser.parse(boxes);
        if (oi == null || oi.slot != Slot.WEAPON) return null;
        String kind = null;
        int rarity = -1;
        for (PickParser.Box b : boxes) {
            String t = PickParser.normalize(b.text);
            String k = Item.tagType(t);
            if (k != null) kind = k;
            if (rarity < 0) rarity = rarityIndex(b.text);
        }
        if (kind == null || rarity < 0 || bank.full(true, oi.name, rarity)) return null;
        boolean ranged = kind.equals("ranged"), taught = false;
        // the popup's own picture
        float[] pic = OtherItemParser.pictureCorner(boxes, screenW, px);
        if (pic != null) {
            double side = pic[2];
            WeaponMatcher.Icon ic = cutTile(px, pic[0] - side / 2, pic[1] + side / 2, side);
            if (ic.x.length > 0) {
                ic.scale = TILE_FRAME;
                bank.addWeapon(oi.name, rarity, ranged, ic);
                taught = true;
            }
        }
        // and his weapon tile as the profile drew it just before, when it has the popup's rarity
        Seen s = seen(profileKey);
        if (s != null && s.weaponPx != null && s.weaponRarity != null && s.weaponRarity == rarity && !bank.full(true, oi.name, rarity)) {
            WeaponMatcher.Icon ic = cutTile(s.weaponPx, s.weaponX, s.weaponY, TILE_FRAME * s.pitch);
            if (ic.x.length > 0) {
                ic.scale = TILE_FRAME;
                bank.addWeapon(oi.name, rarity, ranged, ic);
                taught = true;
            }
        }
        return taught ? oi.name : null;
    }

    /** The Pick One cards: each weapon card's picture next to its name. Returns how many weapons taught. */
    static int learnPickOne(IconBank bank, List<PickParser.Box> boxes, BadgeSampler.Pixels px, int screenW) {
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null) return 0;
        int taught = 0;
        Item[] items = {p.left, p.right};
        PickParser.Box[] heads = {p.leftHeader, p.rightHeader}, chooses = {p.leftChoose, p.rightChoose};
        for (int i = 0; i < 2; i++) {
            Item it = items[i];
            if (it == null || it.weaponType == null || it.name == null || it.name.isEmpty()) continue;
            int rarity = rarityIndex(it.rarity);
            String name = bareName(it.name);
            if (rarity < 0 || name.isEmpty() || bank.full(true, name, rarity)) continue;
            int yEnd = chooses[i] != null ? chooses[i].t : px.height() - 1;
            double[] sq = cardPicture(px, heads[i].cx(), heads[i].b, yEnd, screenW);
            if (sq == null) continue;
            WeaponMatcher.Icon ic = cutTile(px, sq[0], sq[1], sq[2]);
            if (ic.x.length == 0) continue;
            ic.scale = TILE_FRAME;
            bank.addWeapon(name, rarity, it.weaponType.equals("ranged"), ic);
            taught++;
        }
        return taught;
    }

    /**
     * A Pick One card's picture: below its header, the first block of the column under the header's centre that is
     * not the card's background and is picture-sized (the rarity word above it is shorter). {centre x, centre y, side}.
     */
    static double[] cardPicture(BadgeSampler.Pixels px, int x, int yStart, int yEnd, int screenW) {
        if (x < 0 || x >= px.width()) return null;
        int minH = Math.round(Ui.w(0.08, screenW)), maxH = Math.round(Ui.w(0.30, screenW)), gap = Math.max(3, screenW / 300);
        int y = Math.max(0, yStart), runStart = -1, bgRun = 0;
        for (; y < Math.min(px.height(), yEnd); y++) {
            boolean bg = OtherItemParser.popupBackground(px.rgb(x, y));
            if (!bg) {
                if (runStart < 0) runStart = y;
                bgRun = 0;
                continue;
            }
            if (runStart < 0) continue;
            if (++bgRun < gap) continue;
            int top = runStart, bottom = y - bgRun;
            runStart = -1;
            bgRun = 0;
            if (bottom - top < minH || bottom - top > maxH) continue;
            int mid = (top + bottom) / 2, l = x, r = x;
            for (int run = 0; l > 0 && run < gap; l--) run = OtherItemParser.popupBackground(px.rgb(l, mid)) ? run + 1 : 0;
            for (int run = 0; r < px.width() - 1 && run < gap; r++) run = OtherItemParser.popupBackground(px.rgb(r, mid)) ? run + 1 : 0;
            l += gap;
            r -= gap;
            double side = Math.max(bottom - top, r - l);
            if (r - l < minH || Math.abs((r - l) - (bottom - top)) > 0.15 * side) continue;
            return new double[]{(l + r) / 2.0, (top + bottom) / 2.0, side};
        }
        return null;
    }

    // ---- the last profile seen: his weapon tile and pet circles, named by a popup over it ----

    /** The weapon tile and pet circles of the last undimmed profile frame: their pixels (copies) and places. */
    static final class Seen {
        String key;
        long at;
        int pitch;
        BadgeSampler.Pixels weaponPx;
        int weaponX, weaponY;
        Integer weaponRarity;
        BadgeSampler.Pixels petPx;
        int y, d;
        int[] xs;
    }

    private static Seen lastSeen;
    /** A popup names what a profile seen this recently showed. */
    static final long SEEN_MS = 120_000;

    /** The profile seen last, if recent and (when the popup frame tells whose it is) his. */
    static Seen seen(String profileKey) {
        Seen s;
        synchronized (IconLearner.class) { s = lastSeen; }
        if (s == null || System.currentTimeMillis() - s.at > SEEN_MS) return null;
        if (profileKey != null && !profileKey.equals(s.key)) return null;
        return s;
    }

    /** A copy of a screen region (it outlives the frame's bitmap). */
    static BadgeSampler.Pixels copy(BadgeSampler.Pixels px, int x0, int y0, int x1, int y1) {
        x0 = Math.max(0, x0); y0 = Math.max(0, y0);
        x1 = Math.min(px.width(), x1); y1 = Math.min(px.height(), y1);
        if (x1 <= x0 || y1 <= y0) return null;
        int w = x1 - x0;
        int[] buf = new int[w * (y1 - y0)], line = new int[w];
        for (int y = y0; y < y1; y++) {
            px.row(y, x0, w, line);
            System.arraycopy(line, 0, buf, (y - y0) * w, w);
        }
        return BadgeSampler.region(buf, x0, y0, w, y1 - y0, px.width(), px.height());
    }

    /** Keeps the weapon tile and pet circles of an undimmed profile frame (call while its pixels are alive). */
    static void remember(ProfileParser.Profile p, BadgeSampler.Pixels px) {
        if (p == null || p.tiles[0] == null || p.tiles[4] == null || p.pitch <= 0) return;
        int s = p.pitch;
        Seen c = new Seen();
        c.key = p.name + "|" + p.power;
        c.at = System.currentTimeMillis();
        c.pitch = s;
        ProfileParser.Tile w = p.tiles[0];
        c.weaponX = w.cx;
        c.weaponY = w.cy;
        c.weaponRarity = w.rarity;
        c.weaponPx = copy(px, w.cx - s / 2, w.cy - s / 2, w.cx + s / 2 + 1, w.cy + s / 2 + 1);
        int yTop = p.tiles[4].cy + Math.round(0.5f * s);
        int[] row = PetMatcher.findRow(px, yTop, yTop + 2 * s);
        if (row != null) {
            int W = px.width(), d = row[1];
            c.petPx = copy(px, (int) (W / 2.0 - Ui.w(PetMatcher.SPACING, W) - d), row[0] - d,
                    (int) (W / 2.0 + Ui.w(PetMatcher.SPACING, W) + d), row[0] + d);
            c.y = row[0];
            c.d = d;
            c.xs = new int[3];
            for (int k = -1; k <= 1; k++) c.xs[k + 1] = (int) Math.round(W / 2.0 + Ui.w(k * PetMatcher.SPACING, W));
        }
        synchronized (IconLearner.class) { lastSeen = c; }
    }

    /** Forgets the profile seen (tests). */
    static void forgetSeen() {
        synchronized (IconLearner.class) { lastSeen = null; }
    }

    /** How much better the popup's picture must fit its circle than the next circle. */
    static final double CIRCLE_MARGIN = 1.15;

    /**
     * An opponent's pet popup: the popup's picture picks the circle of the profile seen just before, which is then
     * learned under the popup's pet name. Circles a learned pet already fits clearly are not candidates. Returns the
     * pet's name when it taught, else null.
     */
    static String learnPetPopup(IconBank bank, List<PickParser.Box> boxes, BadgeSampler.Pixels px, int screenW, String profileKey) {
        CompanionParser.OtherPet op = CompanionParser.parseOtherPet(boxes);
        if (op == null || op.def == null || bank.full(false, op.def.name, -1)) return null;
        Seen c = seen(profileKey);
        if (c == null || c.petPx == null) return null;
        float[] pic = OtherItemParser.pictureCorner(boxes, screenW, px);
        if (pic == null) return null;
        double side = pic[2];
        WeaponMatcher.Icon art = cutTile(px, pic[0] - side / 2, pic[1] + side / 2, side);
        if (art.x.length == 0) return null;
        int k = pickCircle(c, art, op.def.name);
        if (k < 0) return null;
        WeaponMatcher.Icon ic = cutCircle(c.petPx, c.xs[k], c.y, c.d);
        if (ic.x.length == 0) return null;
        bank.addPet(op.def.name, ic);
        return op.def.name;
    }

    /** The circle the popup's art fits clearly best, among those no other learned pet already claims; -1 if unclear. */
    static int pickCircle(Seen c, WeaponMatcher.Icon art, String name) {
        double[] sc = new double[3];
        for (int k = 0; k < 3; k++) {
            PetMatcher.Match m = PetMatcher.match(c.petPx, c.xs[k], c.y, c.d);
            if (m != null && m.def != null && !m.def.name.equals(name)) { sc[k] = Double.MAX_VALUE; continue; }
            sc[k] = Double.MAX_VALUE;
            // the popup's picture is drawn larger than the circle's art, by a factor this phone's screens decide
            for (double a = 0.65; a <= 1.16; a += 0.1) {
                art.scale = a;
                sc[k] = Math.min(sc[k], WeaponMatcher.place(c.petPx, c.xs[k], c.y, c.d, art, PetMatcher.SHIFT));
            }
        }
        int best = -1;
        for (int k = 0; k < 3; k++) if (sc[k] < Double.MAX_VALUE && (best < 0 || sc[k] < sc[best])) best = k;
        if (best < 0) return -1;
        for (int k = 0; k < 3; k++) if (k != best && sc[k] < CIRCLE_MARGIN * sc[best]) return -1;
        return best;
    }

    /**
     * One frame: remembers a profile's pet circles, learns from an item popup, a pet popup or the Pick One cards.
     * Call while the frame's pixels are alive. Returns what it taught (for the log), or null.
     */
    public static String learn(IconBank bank, List<PickParser.Box> boxes, BadgeSampler.Pixels px, int screenW, ProfileParser.Profile undimmed) {
        if (undimmed != null) remember(undimmed, px);
        // only a popup (its rarity word) or the Pick One cards teach
        boolean choose = false;
        for (PickParser.Box b : boxes) if (b.norm().contains("choose")) { choose = true; break; }
        if (!choose && !OtherItemParser.popupShown(boxes)) return null;
        String key = null;
        try {
            ProfileParser.Profile p = ProfileParser.parse(boxes, px.width(), px.height());
            if (p != null) key = p.name + "|" + p.power;
        } catch (RuntimeException ignored) {
        }
        String w = learnItemPopup(bank, boxes, px, screenW, key);
        if (w != null) return "weapon " + w;
        String pet = learnPetPopup(bank, boxes, px, screenW, key);
        if (pet != null) return "pet " + pet;
        int n = learnPickOne(bank, boxes, px, screenW);
        return n > 0 ? String.format(Locale.US, "%d weapon(s) from Pick One", n) : null;
    }
}
