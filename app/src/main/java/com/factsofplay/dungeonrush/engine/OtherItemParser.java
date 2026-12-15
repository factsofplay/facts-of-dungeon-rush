package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The popup of an item tapped on another player's profile (2026-11-15):
 *
 *   Ancient                         Artifact                       Vampire Cloak
 *   +8 Blizzard Greatsword [Melee]  Green Dragon                   [Legendary]  +33.6% Damage
 *   (icon) Damage 49.48K            (icon) Damage 41.27K           (icon)       +33.6% Health
 *   Lvl 4  +9.37% Critical Chance   Lvl 30 Health 137.56K          Lvl 7        +5.33% Lifesteal ...
 *
 * What the popup shows (checked against the item formula on all eight of hers): the flat Damage / Health of the six
 * forge items INCLUDES the slot's rune (+8 = x1.64 exactly), the wing's does NOT, and the cloak's main % does NOT.
 * In a fight the wing value and the cloak's main % get their slot's rune too, which OpponentModel applies.
 */
public final class OtherItemParser {
    private OtherItemParser() {}

    public static final class OtherItem {
        public Slot slot;
        public String name;
        /** As shown: the six forge items with their rune, wings without. */
        public double damage, health;
        /** Cloak: its main Damage% (= Health%) without the rune. */
        public double capePct;
        /** "melee" / "ranged" for a weapon. */
        public String weaponKind;
        /** The word of the name row the name was found from (the "+8" before the name, or the name's first word). */
        public PickParser.Box nameBox;

        public double[] values() {
            return new double[]{damage, health, capePct};
        }
    }

    static final Pattern BUTTON = Pattern.compile("^(add)?friend$|^block$|^battle$|^report$|^challenge$|^(un)?equip$|^upgrade$");
    static final Pattern FLAT = Pattern.compile("^(damage|health)(\\d+(?:\\.\\d+)?)([km]?)$");
    /** "+33.6% Damage"; ML Kit may drop the "+" or read the "%" as another sign. */
    static final Pattern CAPE = Pattern.compile("^\\+?(\\d+(?:\\.\\d+)?)[%°o0]?(damage|health)$");

    /** The frame's pixels around the popup (PvpScreen sets them for one parse): main values ML Kit missed (CardReader). */
    public static volatile BadgeSampler.Pixels pixels;

    /** Why the last frame with an item name in it did not give an item (for the app log), "" otherwise. */
    public static String lastFailure = "";

    static List<PickParser.Box> row(List<PickParser.Box> boxes, PickParser.Box ref) {
        List<PickParser.Box> r = new ArrayList<>();
        for (PickParser.Box b : boxes) if (Math.abs(b.cy() - ref.cy()) <= ref.h() / 2) r.add(b);
        r.sort((x, y) -> Integer.compare(x.l, y.l));
        return r;
    }

    static String rowText(List<PickParser.Box> boxes, PickParser.Box ref, boolean fromRef) {
        StringBuilder sb = new StringBuilder();
        int lastR = -1;
        for (PickParser.Box b : row(boxes, ref)) {
            if (fromRef && b.l < ref.l) continue;
            // from the ref: only the words that follow on, not what shows at the screen's edge behind the popup
            // (2026-11-27, clan war: the list's "Points" behind an opponent's cloak, read "ts", made "+31.6% Health ts")
            if (fromRef && lastR >= 0 && b.l - lastR > 2 * ref.h()) break;
            sb.append(sb.length() > 0 ? " " : "").append(b.text.trim());
            lastR = Math.max(lastR, b.r);
        }
        return sb.toString();
    }

    /** "[Rare]", "(Rare]", "Immortal" read as "lmmortal" (ML Kit reads "Ice" as "lce" too). */
    static final Pattern RARITY_WORD = Pattern.compile("^[\\[({]?(common|uncommon|rare|epic|legendary|mythic|artifact|ancient|[il1|]mmortal|divine)[\\])}]?$");
    /** "Lvl 7", "LvI7", "LVI 4", "Lvl-1", "Lv. 9", "1vl 3". */
    static final Pattern LEVEL_WORD = Pattern.compile("^[l1i|]v[l1i|.]?[^a-z0-9]{0,2}\\d{0,3}$");

    /**
     * An item or pet popup is open over the profile: its rarity word ("Ancient", "[Rare]", "Legendary") is on screen,
     * whatever the name gave. The level label used to be needed too, but it sits over the picture's art and is read
     * as "Lyl", "L0 14", "CLvI8" or not at all (an opponent's popups 2026-11-25), so popups were missed and their timing
     * started only at the frame that read them. In the test screens every profile frame with a rarity word was a popup.
     */
    public static boolean popupShown(List<PickParser.Box> boxes) {
        for (PickParser.Box b : boxes)
            if (RARITY_WORD.matcher(b.text.trim().toLowerCase(java.util.Locale.ROOT)).matches()) return true;
        return false;
    }

    /** The level label ("Lvl 14") of a popup's picture: the lowest one on screen, with its number when that is a separate word. */
    static PickParser.Box levelBox(List<PickParser.Box> boxes) {
        PickParser.Box lv = null;
        for (PickParser.Box b : boxes)
            if (LEVEL_WORD.matcher(b.text.trim().toLowerCase(java.util.Locale.ROOT)).matches() && (lv == null || b.t > lv.t)) lv = b;
        if (lv == null) return null;
        int right = lv.r;
        for (PickParser.Box b : boxes)
            if (b != lv && Math.abs(b.cy() - lv.cy()) <= lv.h() / 2 && b.l >= lv.l && b.l <= right + lv.h() && b.text.trim().matches("[-lIi1|]?\\d{1,3}"))
                right = Math.max(right, b.r);
        return new PickParser.Box(lv.text, lv.l, lv.t, right, lv.b);
    }

    /**
     * Top-right corner of the item / pet picture in its popup and the picture's width: {x, y, width} in screen
     * pixels, null without a level label.
     *
     * The label is inside the picture at its bottom (an opponent's Crimson Backpack and pets, 2026-11-25) or under it
     * (another's Knight Cloak, 2026-11-12), so the picture is found in the pixels: from the label straight up to
     * where the popup's flat background (#2E2C2D) starts, then from the label's centre to the right the same way.
     * Without pixels, or when that finds no picture-sized block, the size the cloak popup had (12.7% of the screen
     * width, right above the label) is taken.
     */
    public static float[] pictureCorner(List<PickParser.Box> boxes, int screenW, BadgeSampler.Pixels px) {
        if (screenW <= 0) return null;
        PickParser.Box lv = levelBox(boxes);
        if (px != null) {
            float[] found = lv == null ? null : scanPicture(lv, screenW, px);
            // the label over the picture's art is often misread ("Lyl", "L0 14", "CLvI8", nothing at all:
            // an opponent's popups 2026-11-25): then the picture is found left of the popup's text
            if (found == null) found = scanLeftOfText(boxes, screenW, px);
            if (lv != null || found != null)
                Evidence.note("OtherItemParser.picture", found == null ? "picture not found"
                        : String.format(java.util.Locale.US, "top right (%.0f,%.0f), size %.0f", found[0], found[1], found[2]));
            if (found != null) return found;
        }
        if (lv == null) return null;
        float cx = (lv.l + lv.r) / 2f;
        float size = Ui.w(0.127, screenW);
        return new float[]{cx + size / 2, lv.t - 1.07f * size, size};
    }

    /**
     * The picture without its level label: below the popup's rarity word ("Immortal", "Legendary", "[Rare]"), left
     * of the popup's text column. Row by row from just left of the text, leftwards: past a box border, across the
     * popup's background, then the first block 8..30% of the screen wide is the picture; its top is the first row
     * from which the block goes on for 4% of the screen width.
     */
    static float[] scanLeftOfText(List<PickParser.Box> boxes, int screenW, BadgeSampler.Pixels px) {
        PickParser.Box rar = null;
        for (PickParser.Box b : boxes)
            if (RARITY_WORD.matcher(b.text.trim().toLowerCase(java.util.Locale.ROOT)).matches() && (rar == null || b.t > rar.t)) rar = b;
        if (rar == null) return null;
        int y0 = rar.b + 2, y1 = Math.round(rar.b + Ui.w(0.35, screenW));
        int textL = Integer.MAX_VALUE;
        for (PickParser.Box b : boxes)
            if (b.t >= y0 - rar.h() && b.t <= y1 && b.l > Ui.x(0.25, screenW) && b != rar) textL = Math.min(textL, b.l);
        if (textL == Integer.MAX_VALUE) return null;
        int w = px.width(), h = px.height();
        int xs = Math.min(w - 1, textL - Math.max(4, screenW / 100));
        int gap = Math.max(4, screenW / 200), step = Math.max(1, screenW / 300);
        int n = (Math.min(h - 1, y1) - y0) / step + 1;
        if (n <= 0) return null;
        int[] right = new int[n], width = new int[n];
        for (int i = 0; i < n; i++) {
            int y = y0 + i * step, x = xs;
            right[i] = -1;
            // past a border / box fill right of the gap
            while (x > xs - Ui.w(0.04, screenW) && x > 0 && !popupBackground(px.rgb(x, y))) x--;
            int bg = 0;
            while (x > 0 && popupBackground(px.rgb(x, y)) && xs - x < Ui.w(0.2, screenW)) { x--; bg++; }
            if (bg < gap || xs - x >= Ui.w(0.2, screenW) || x <= 0) continue;
            int r = x, run = 0, left = x;
            for (; x > 0 && r - x < Ui.w(0.32, screenW); x--) {
                if (popupBackground(px.rgb(x, y))) { if (++run >= gap) break; }
                else { run = 0; left = x; }
            }
            int wd = r - left;
            if (wd >= Ui.w(0.08, screenW) && wd <= Ui.w(0.3, screenW)) { right[i] = r; width[i] = wd; }
        }
        int need = Math.max(3, Math.round(Ui.w(0.04, screenW) / step));
        for (int i = 0; i + need <= n; i++) {
            if (right[i] < 0) continue;
            int ok = 0;
            for (int k = i; k < i + need; k++) if (right[k] >= 0) ok++;
            if (ok < need - 1) continue;
            // the right edge: the most common one over the picture's upper part (its corner rows are shorter)
            java.util.List<Integer> rs = new java.util.ArrayList<>(), ws = new java.util.ArrayList<>();
            for (int k = i; k < Math.min(n, i + 3 * need); k++) if (right[k] >= 0) { rs.add(right[k]); ws.add(width[k]); }
            java.util.Collections.sort(rs);
            java.util.Collections.sort(ws);
            return new float[]{rs.get(rs.size() / 2), y0 + i * step, ws.get(ws.size() / 2)};
        }
        return null;
    }

    public static float[] pictureCorner(List<PickParser.Box> boxes, int screenW) {
        return pictureCorner(boxes, screenW, null);
    }

    static boolean popupBackground(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return Math.abs(r - 0x2E) <= 12 && Math.abs(g - 0x2C) <= 12 && Math.abs(b - 0x2D) <= 12;
    }

    static float[] scanPicture(PickParser.Box lv, int screenW, BadgeSampler.Pixels px) {
        int w = px.width(), h = px.height();
        int x = Math.round((lv.l + lv.r) / 2f);
        if (x < 0 || x >= w) return null;
        int gap = Math.max(4, screenW / 200);            // this much background ends the picture
        int skip = Math.round(Ui.w(0.05, screenW));          // background allowed between label and picture
        // up from the label's top
        int y = Math.min(h - 1, lv.t - 2), bgRun = 0, top = -1, start = -1;
        for (; y >= 0 && lv.t - y < Ui.w(0.4, screenW); y--) {
            boolean bg = popupBackground(px.rgb(x, y));
            if (start < 0) {
                if (!bg) start = y;
                else if (lv.t - y > skip) return null;
                continue;
            }
            if (bg) { if (++bgRun >= gap) break; }
            else { bgRun = 0; top = y; }
        }
        if (top < 0 || start - top < Ui.w(0.06, screenW)) return null;
        // right from the label's centre, a little under the picture's top
        int row = top + Math.round(Ui.w(0.04, screenW)), right = -1;
        if (row >= h) return null;
        bgRun = 0;
        for (int xx = x; xx < w && xx - x < Ui.w(0.3, screenW); xx++) {
            if (popupBackground(px.rgb(xx, row))) { if (++bgRun >= gap) break; }
            else { bgRun = 0; right = xx; }
        }
        float width = 2 * (right - (lv.l + lv.r) / 2f);
        if (right < 0 || width < Ui.w(0.08, screenW) || width > Ui.w(0.3, screenW)) return null;
        return new float[]{right, top, width};
    }

    /**
     * The first word of the line right under this one, starting where it starts (a wrapped name), or null. The gap
     * between the two lines may be half a line high: "[EXP] +11 Celestial" read 1390..1433, "Lightning" at 1456
     * (issue #2, 2026-12-15). The row after that ("Damage" at 1527) starts more than a line height under the name.
     */
    static PickParser.Box nextLine(List<PickParser.Box> boxes, PickParser.Box b) {
        PickParser.Box best = null;
        int h = b.h();
        for (PickParser.Box n : boxes) {
            if (n == b || n.t <= b.t + h / 2 || n.t > b.b + h || Math.abs(n.l - b.l) > h) continue;
            if (best == null || n.l < best.l) best = n;
        }
        return best;
    }

    /** Null when no item popup is on screen. */
    public static OtherItem parse(List<PickParser.Box> boxes) {
        lastFailure = "";
        PickParser.Box nameBox = null;
        ItemNames.Entry entry = null;
        for (PickParser.Box b : boxes) {
            // "[EXP] +7Infernal Cape": a tag before the level (2026-11-29, two of his popups returned nothing)
            String raw = rowText(boxes, b, true).replaceFirst("^[\\[(][A-Za-z]{2,5}[\\])|lI1]\\s*", "")
                    .replaceFirst("^\\+\\s*\\d{1,2}\\s*", "");
            if (raw.matches(".*\\d.*%.*") || raw.length() < 4) continue;
            // the profile's buttons: "Add Friend" is one letter from the wing "Fiend" (2026-11-16: every profile
            // frame logged "Fiend: Damage/Health satırı okunamadı" and pushed the useful lines out of the log)
            if (BUTTON.matcher(PickParser.normalize(raw)).find()) continue;
            ItemNames.Entry e = ItemNames.find(raw);
            // a long name wraps: "[EXP] +9 Celestial" / "Lightning [Range]" is the weapon Celestial Lightning, not the
            // wing Celestial (2026-12-03, an opponent: "Celestial: Damage/Health line not read" on every frame)
            PickParser.Box next = nextLine(boxes, b);
            if (next != null) {
                ItemNames.Entry two = ItemNames.find(raw + " " + rowText(boxes, next, true));
                if (two != null && (e == null || two.name.length() > e.name.length())) e = two;
            }
            if (e == null) continue;
            // the top line; on it, a longer reading of the same name ("Celestial Lightning" over "Celestial")
            boolean longer = nameBox != null && Math.abs(b.t - nameBox.t) < nameBox.h() / 2 && e.name.length() > entry.name.length() && e.name.startsWith(entry.name);
            if (nameBox == null || b.t < nameBox.t && !(Math.abs(b.t - nameBox.t) < nameBox.h() / 2 && entry.name.length() > e.name.length() && entry.name.startsWith(e.name)) || longer) { nameBox = b; entry = e; }
        }
        if (entry == null) return null;
        OtherItem o = new OtherItem();
        o.slot = entry.slot;
        o.name = entry.name;
        o.weaponKind = entry.weaponKind;
        o.nameBox = nameBox;
        int maxBelow = nameBox.b + 8 * nameBox.h();
        // cloak % lines by height: OCR's box order is not always top-down (a sub stat "+12.02% Health" listed
        // before the main "+15.0% Health" failed the cloak on the phone)
        List<double[]> capeD = new ArrayList<>(), capeH = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            if (b.t < nameBox.t || b.t > maxBelow) continue;
            String n = zeros(PickParser.normalize(rowText(boxes, b, true)));
            Matcher m = FLAT.matcher(n);
            if (m.matches()) {
                double v = Double.parseDouble(m.group(2)) * ("k".equals(m.group(3)) ? 1e3 : "m".equals(m.group(3)) ? 1e6 : 1);
                if (m.group(1).equals("damage")) o.damage = v; else o.health = v;
                continue;
            }
            m = CAPE.matcher(n);
            if (m.matches() && o.slot == Slot.CLOAK)
                (m.group(2).equals("damage") ? capeD : capeH).add(new double[]{b.t, Double.parseDouble(m.group(1))});
        }
        BadgeSampler.Pixels px = pixels;
        boolean need = o.slot == Slot.CLOAK ? capeD.isEmpty() || capeH.isEmpty()
                : o.damage <= 0 && o.health <= 0 || o.slot == Slot.WINGS && (o.damage <= 0 || o.health <= 0);
        if (need && px != null) {
            // what ML Kit did not read, from the pixels with the game's font
            try {
                // the stat column only: the icon on the left with its "Lvl" label merges rows (2026-11-29: all 8 of
                // his popups failed with the region at 8–92 % of the width)
                int pad = (int) Math.round(12 * Ui.k(px.width())), nh = nameBox.h();
                // the column left of the stat lines just under the name (the cloak's name is further right than
                // its lines); lower % boxes may be the profile's own list (2026-11-29: its "-6.35% Companion
                // Cooldown" moved the column into the icon)
                int x0 = nameBox.l;
                for (PickParser.Box b : boxes)
                    if (b.t > nameBox.b - nh / 2 && b.t <= nameBox.b + 4 * nh && b.text.contains("%") && Math.abs(b.l - nameBox.l) < 2 * nh)
                        x0 = Math.min(x0, b.l);
                x0 = Math.max(0, x0 - pad);
                // down to the popup's frame: the profile's stat list under it would add its rows
                int y1 = Math.min(maxBelow, px.height() - 1);
                for (int y = nameBox.b, run = 0; y <= y1; y++) {
                    if (popupBackground(px.rgb(x0, y))) run = 0;
                    else if (++run >= 4) { y1 = y - run; break; }
                }
                Evidence.note("OtherItemParser.font", "column x=" + x0 + ", popup bottom y=" + y1);
                CardReader.Card c = CardReader.read(px, x0, (int) (0.95 * px.width()), nameBox.b, y1);
                if (o.damage <= 0 && !Double.isNaN(c.damage)) o.damage = c.damage;
                if (o.health <= 0 && !Double.isNaN(c.health)) o.health = c.health;
                Double d = c.subs.get(Item.DAMAGE), h = c.subs.get(Item.HEALTH);
                if (o.slot == Slot.CLOAK && d != null && h != null) {
                    capeD.add(new double[]{nameBox.b + 1, Math.min(d, h)});
                    capeH.add(new double[]{nameBox.b + 1, Math.min(d, h)});
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (o.slot == Slot.CLOAK) {
            // the two main stats are equal and come first; a sub stat of the same kind is lower down
            java.util.Comparator<double[]> byTop = (x, y) -> Double.compare(x[0], y[0]);
            capeD.sort(byTop);
            capeH.sort(byTop);
            double pct = -1;
            for (double[] d : capeD) {
                for (double[] h : capeH) if (Math.abs(d[1] - h[1]) <= 0.051) { pct = d[1]; break; }
                if (pct > 0) break;
            }
            if (pct <= 0) { lastFailure = fail(boxes, nameBox, o, "cape main stat"); return null; }
            o.capePct = pct;
            return o;
        }
        boolean dmgSlot = o.slot == Slot.WEAPON || o.slot == Slot.GLOVES || o.slot == Slot.RING;
        boolean hpSlot = o.slot == Slot.HELMET || o.slot == Slot.OFFHAND || o.slot == Slot.NECKLACE;
        if (dmgSlot && o.damage <= 0 || hpSlot && o.health <= 0 || o.slot == Slot.WINGS && (o.damage <= 0 || o.health <= 0)) {
            lastFailure = fail(boxes, nameBox, o, "Damage/Health line");
            return null;
        }
        return o;
    }

    /** "15.O%" / "1O.OOK": the font's zero read as the letter O next to digits. */
    static String zeros(String n) {
        for (String prev = null; !n.equals(prev); ) {   // "1o.ook": each O found next to a digit makes the next one a neighbour
            prev = n;
            n = n.replaceAll("(?<=[0-9.])o|o(?=[0-9.])", "0");
        }
        return n;
    }

    /** What OCR gave under the name, to fix the reading from the report. */
    static String fail(List<PickParser.Box> boxes, PickParser.Box nameBox, OtherItem o, String what) {
        StringBuilder sb = new StringBuilder(o.name + ": " + what + " not read |");
        for (PickParser.Box b : boxes)
            if (b.t >= nameBox.t - nameBox.h() && b.t <= nameBox.b + 8 * nameBox.h()) sb.append(' ').append(b.text).append('@').append(b.l).append(',').append(b.t);
        return sb.toString();
    }
}
