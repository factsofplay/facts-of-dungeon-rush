package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * For the log's "Text reader" line: what the "card changed" reads on a Pick One saw (issue #15, 1.1.6: about two of
 * them on every Pick One). Each such read is put in one of two groups, before the verdict (the confirming read of the
 * two-frame check) or after it, with its time since the Pick One was first seen, since the verdict and since the app's
 * own auto-pick tap, and with the parts of the cards whose tiles changed: the item icon, the text rows, the Choose
 * button, the rest of the card. A press or the popup closing changes the button first; an icon that keeps moving
 * changes the icon alone, before and after the tap.
 *
 * One thread (the capture worker) calls every method.
 */
public final class CardChange {
    public static final int ICON = 0, TEXT = 1, BUTTON = 2, OTHER = 3;
    static final String[] KIND = {"icon", "text", "button", "other"};
    static final String[] SIDE = {"left", "right"};

    /** Uptime ms; NONE: not yet. */
    private long seenAt = NONE, verdictAt = NONE, tapAt = NONE;
    private static final long NONE = Long.MIN_VALUE;
    private final Group before = new Group("before verdict"), after = new Group("after verdict");

    /** A Pick One was read for the first time (uptime ms). */
    public void seen(long now) {
        seenAt = now;
        verdictAt = tapAt = NONE;
    }

    /** Its verdict was made and shown. */
    public void verdict(long now) {
        verdictAt = now;
    }

    /** The app tapped one of its Choose buttons. */
    public void tapped(long now) {
        tapAt = now;
    }

    /**
     * A "card changed" read was asked for.
     * @param areas per tile (FrameGate's tiles, row by row): side * 4 + kind, or -1 off the cards (areas())
     * @param changed per tile: differs from the frame the kept lines stand for
     */
    public void read(long now, int[] areas, boolean[] changed) {
        Group g = verdictAt == NONE ? before : after;
        g.n++;
        if (seenAt != NONE) g.sinceSeen.add(now - seenAt);
        if (verdictAt != NONE) g.sinceVerdict.add(now - verdictAt);
        if (tapAt != NONE) g.sinceTap.add(now - tapAt);
        else if (verdictAt != NONE) g.noTap++;
        if (areas == null || changed == null || areas.length != changed.length) {
            g.unknown++;
            return;
        }
        boolean[] hit = new boolean[8];
        for (int i = 0; i < areas.length; i++) if (changed[i] && areas[i] >= 0) hit[areas[i]] = true;
        boolean any = false, iconOnly = true;
        for (int a = 0; a < hit.length; a++) {
            if (!hit[a]) continue;
            any = true;
            if (a % 4 != ICON) iconOnly = false;
            g.parts.merge(a, 1, Integer::sum);
        }
        if (!any) g.none++;
        else if (iconOnly) g.iconOnly++;
    }

    /**
     * Issue #26: a change in the cards' item pictures alone was left unread (FrameGate.picturesLeftUnread), one at most
     * at the pace of the reads it stands for.
     */
    public void leftUnread(long now) {
        (verdictAt == NONE ? before : after).unread++;
    }

    public void clear() {
        before.clear();
        after.clear();
    }

    /** At most one frame of a card change after the verdict is kept in this long: about 55 KB each in the journal. */
    public static final long SHOT_GAP_MS = 10 * 60_000;
    private long shotAt = NONE;

    /**
     * Issue #23 (1.1.8 log): on every Pick One one "card changed" read came after the verdict and before the app's tap,
     * with the icon and the rest of both cards changed; the log could not tell what moved there. Such a read keeps its
     * frame, at most one in SHOT_GAP_MS, with this text: the changed card tiles, marked where the app's overlay covered
     * part of them (the cover is left out of the comparison, so a tile changed beside it).
     *
     * @param areas   as for read()
     * @param changed as for read()
     * @param covered the cells (OverlayCover) the overlay covered on that look, or null
     * @return the text, or null when no frame is to be kept
     */
    public String shotWhy(long now, int[] areas, boolean[] changed, boolean[] covered, int tile, int screenW) {
        if (verdictAt == NONE || tapAt != NONE || (shotAt != NONE && now - shotAt < SHOT_GAP_MS)) return null;
        if (areas == null || changed == null || areas.length != changed.length) return null;
        int across = (screenW + tile - 1) / tile;
        Map<Integer, List<String>> byArea = new TreeMap<>();
        for (int i = 0; i < areas.length; i++) {
            if (!changed[i] || areas[i] < 0) continue;
            int x = i % across * tile, y = i / across * tile;
            byArea.computeIfAbsent(areas[i], k -> new ArrayList<>()).add(x + "," + y + (covers(covered, x, y, tile, screenW) ? "*" : ""));
        }
        if (byArea.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("Pick One card changed after the verdict, no tap yet: verdict ").append(now - verdictAt)
                .append(" ms ago, seen ").append(seenAt == NONE ? "?" : String.valueOf(now - seenAt))
                .append(" ms ago; changed card tiles (").append(tile).append(" px, x,y; * the overlay covered part of it):");
        String sep = " ";
        for (Map.Entry<Integer, List<String>> e : byArea.entrySet()) {
            sb.append(sep).append(SIDE[e.getKey() / 4]).append(' ').append(KIND[e.getKey() % 4]).append(' ').append(String.join(" ", e.getValue()));
            sep = "; ";
        }
        return sb.toString();
    }

    /** The frame of shotWhy() went into the journal. */
    public void shotKept(long now) {
        shotAt = now;
    }

    private static boolean covers(boolean[] covered, int x0, int y0, int tile, int screenW) {
        if (covered == null) return false;
        for (int y = y0; y < y0 + tile; y += OverlayCover.CELL)
            for (int x = x0; x < Math.min(screenW, x0 + tile); x += OverlayCover.CELL) {
                int c = OverlayCover.cell(x, y, screenW);
                if (c < covered.length && covered[c]) return true;
            }
        return false;
    }

    /**
     * "; card changed reads: before verdict 11 (seen 310 ms ago; left icon 11, right text 2; icon only 9), after verdict
     * 12 (seen 900, verdict 420 ms ago; 8 after the app's tap, 60 ms; 4 with no tap yet; left button 8, ...; icon alone,
     * not read 13)"; "" when there was none. Times are medians; "icon alone, not read" counts leftUnread(), not reads.
     */
    public String part() {
        if (before.n + after.n + before.unread + after.unread == 0) return "";
        List<String> l = new ArrayList<>();
        for (Group g : new Group[]{before, after}) if (g.n > 0 || g.unread > 0) l.add(g.text());
        return "; card changed reads: " + String.join(", ", l);
    }

    /**
     * What each tile of the cards covers. Only tiles wholly inside a card count, as for FrameGate's "card changed".
     * In a card: a tile touching the Choose button is "button"; one touching the item icon (icon()) is "icon"; one
     * touching a line of text is "text"; any other is "other".
     * @param focus the cards {x0, y0, x1, y1} (ScreenNeed.cards), left one first
     */
    public static int[] areas(List<PickParser.Box> boxes, int[][] focus, int screenW, int screenH, int tile) {
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null || focus == null || focus.length != 2) return null;
        int tx = (screenW + tile - 1) / tile, ty = (screenH + tile - 1) / tile;
        int[] out = new int[tx * ty];
        java.util.Arrays.fill(out, -1);
        for (int side = 0; side < 2; side++) {
            int[] r = focus[side];
            PickParser.Box choose = side == 0 ? p.leftChoose : p.rightChoose;
            List<PickParser.Box> text = new ArrayList<>();
            for (PickParser.Box b : boxes)
                if (b != choose && b.cx() >= r[0] && b.cx() < r[2] && b.cy() >= r[1] && b.cy() < r[3]) text.add(b);
            int[] icon = icon(text, side == 0 ? p.leftHeader : p.rightHeader, r);
            for (int j = (r[1] + tile - 1) / tile; j < Math.min(ty, r[3] / tile); j++)
                for (int i = (r[0] + tile - 1) / tile; i < Math.min(tx, r[2] / tile); i++) {
                    int x0 = i * tile, y0 = j * tile, x1 = x0 + tile, y1 = y0 + tile;
                    int kind = OTHER;
                    if (choose != null && touches(choose, x0, y0, x1, y1)) kind = BUTTON;
                    else if (icon != null && icon[0] < x1 && icon[2] > x0 && icon[1] < y1 && icon[3] > y0) kind = ICON;
                    else for (PickParser.Box b : text) if (touches(b, x0, y0, x1, y1)) kind = TEXT;
                    out[j * tx + i] = side * 4 + kind;
                }
        }
        return out;
    }

    /**
     * The item icon's side, a share of the card's width. Issue #26, a 1.1.10 report on a 1272 px wide screen: a 216 px
     * square on a 568 px card; the "Lvl" label's lower edge 2/3 of its height above the square's, the rarity word's
     * lower edge 2/3 of its height above the square's upper edge.
     */
    static final double ICON_SIDE = 0.38;
    /** The "Lvl N" label as the text reader gives it: "Lvl 12", "LvI102", "-Lvl8". */
    private static final Pattern LEVEL_LABEL = Pattern.compile("^[^a-z0-9]?[l1i|]{1,2}[vu]");

    /**
     * {x0, y0, x1, y1} of the item icon: a square of ICON_SIDE of the card's width under the header's centre, placed by
     * the "Lvl" label at its lower edge, or without a label by the rarity word (the first line under the header) above
     * it; null when neither was read.
     */
    private static int[] icon(List<PickParser.Box> card, PickParser.Box header, int[] r) {
        int side = (int) (ICON_SIDE * (r[2] - r[0])), cx = header.cx();
        PickParser.Box label = null, first = null;
        for (PickParser.Box b : card) {
            if (b == header || b.t < header.b) continue;
            if (LEVEL_LABEL.matcher(b.norm()).find()) {
                if (Math.abs(b.cx() - cx) < side / 2 && b.b < header.b + 8 * side / 5 && (label == null || b.t < label.t)) label = b;
            } else if (first == null || b.t < first.t) first = b;
        }
        int top;
        if (label != null) top = label.b + 2 * label.h() / 3 - side;
        else if (first != null) top = first.b + 2 * first.h() / 3;
        else return null;
        return new int[]{cx - side / 2, top, cx + side / 2, top + side};
    }

    /** The tiles of areas() on either card's item icon, for FrameGate (issue #26); null for null. */
    public static boolean[] pictures(int[] areas) {
        if (areas == null) return null;
        boolean[] out = new boolean[areas.length];
        for (int i = 0; i < areas.length; i++) out[i] = areas[i] >= 0 && areas[i] % 4 == ICON;
        return out;
    }

    private static boolean touches(PickParser.Box b, int x0, int y0, int x1, int y1) {
        return b.l < x1 && b.r > x0 && b.t < y1 && b.b > y0;
    }

    private static final class Group {
        final String name;
        int n, noTap, unknown, none, iconOnly;
        /** Changes in the item pictures alone left unread (leftUnread()): not in n. */
        int unread;
        final List<Long> sinceSeen = new ArrayList<>(), sinceVerdict = new ArrayList<>(), sinceTap = new ArrayList<>();
        /** side * 4 + kind: in how many reads its tiles changed. */
        final Map<Integer, Integer> parts = new TreeMap<>();

        Group(String name) {
            this.name = name;
        }

        void clear() {
            n = noTap = unknown = none = iconOnly = unread = 0;
            sinceSeen.clear();
            sinceVerdict.clear();
            sinceTap.clear();
            parts.clear();
        }

        String text() {
            List<String> times = new ArrayList<>();
            if (!sinceSeen.isEmpty()) times.add("seen " + mid(sinceSeen));
            if (!sinceVerdict.isEmpty()) times.add("verdict " + mid(sinceVerdict));
            StringBuilder sb = new StringBuilder(name).append(' ').append(n).append(" (");
            if (!times.isEmpty()) sb.append(String.join(", ", times)).append(" ms ago");
            List<String> l = new ArrayList<>();
            if (!sinceTap.isEmpty()) l.add(sinceTap.size() + " after the app's tap, " + mid(sinceTap) + " ms");
            if (noTap > 0) l.add(noTap + " with no tap yet");
            List<Map.Entry<Integer, Integer>> e = new ArrayList<>(parts.entrySet());
            e.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey() - b.getKey() : b.getValue() - a.getValue());
            List<String> p = new ArrayList<>();
            for (Map.Entry<Integer, Integer> x : e) p.add(SIDE[x.getKey() / 4] + " " + KIND[x.getKey() % 4] + " " + x.getValue());
            if (!p.isEmpty()) l.add(String.join(", ", p));
            if (iconOnly > 0) l.add("icon only " + iconOnly);
            if (none > 0) l.add("no card tile " + none);
            if (unknown > 0) l.add("cards unknown " + unknown);
            if (unread > 0) l.add("icon alone, not read " + unread);
            for (String s : l) sb.append(sb.charAt(sb.length() - 1) == '(' ? "" : "; ").append(s);
            return sb.append(')').toString();
        }
    }

    private static long mid(List<Long> l) {
        List<Long> s = new ArrayList<>(l);
        Collections.sort(s);
        return s.get(s.size() / 2);
    }
}
