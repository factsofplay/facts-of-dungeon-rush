package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * My own profile popup against the gear the app has stored: the profile's stat list is the sum of the sub stats of
 * the eight items (the cloak's two main stats, Damage % and Health %, are not in it), its power is hit x HP, and its
 * tiles show each item's rarity, level and rune. A difference means an item changed while the app did not see it
 * (2026-11-14: the wing was rerolled to +56.72% Crit Damage, the app still had +5.15% Ranged: 106.66K expected,
 * 102.77K real).
 */
public final class OwnCheck {
    private OwnCheck() {}

    /** Sub stat totals the profile should show for this build. */
    public static Map<String, Double> expectedStats(Build b) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<Slot, Item> e : b.items.entrySet()) {
            double main = e.getKey() == Slot.CLOAK ? cloakMain(e.getValue()) : 0;
            for (Map.Entry<String, Double> s : e.getValue().pct.entrySet()) {
                double v = s.getValue();
                if (s.getKey().equals(Item.DAMAGE) || s.getKey().equals(Item.HEALTH)) {
                    v -= main;
                    if (main > 0 && v < 0.005) continue;
                }
                out.merge(s.getKey(), v, Double::sum);
            }
        }
        return out;
    }

    /** A cloak's first line as read: its main Damage % or Health %. */
    private static final java.util.regex.Pattern CLOAK_MAIN = java.util.regex.Pattern.compile("^\\+?(\\d+(?:\\.\\d+)?)%(?:damage|health)(?:[+-].*)?$");

    /**
     * The cloak's main Damage % = Health %: a sub stat of the same kind is added to one of them and counts on the
     * profile (issue #48: a Frozen Cloak's "+9.36% Damage" under its two "+35.6%" gave a difference that no reading
     * could remove). It is the first line of the popup; the smaller of the two sums where that is not known, which is
     * the main stat unless the cloak has a sub stat of both kinds (a Druid Cloak of report 36: +35.6% / +35.6%, +9.02%
     * Health, +9.22% Damage).
     */
    private static double cloakMain(Item cloak) {
        double least = Math.min(cloak.get(Item.DAMAGE), cloak.get(Item.HEALTH)), first = firstLine(cloak);
        return first > 0 && first <= least + 0.005 ? first : least;
    }

    private static double firstLine(Item cloak) {
        java.util.regex.Matcher m = CLOAK_MAIN.matcher(cloak.raw == null ? "" : cloak.raw);
        return m.matches() ? Double.parseDouble(m.group(1)) : 0;
    }

    /**
     * The stored cloak may have a sub stat both of Damage and of Health (Epic and up, nothing but those two read) and
     * its first line is not known: how much of k is on the profile cannot be told.
     */
    static boolean cloakUnsure(Build b, String k) {
        Item c = b.items.get(Slot.CLOAK);
        return c != null && (k.equals(Item.DAMAGE) || k.equals(Item.HEALTH)) && firstLine(c) <= 0
                && c.pct.size() == 2 && ItemMath.tier(c.rarity) >= 3;
    }

    /** What differs, as short lines (shown in the user's language, logged in English); empty = the stored gear matches. */
    public static List<T.Msg> compare(Build b, ProfileParser.Profile p) {
        List<T.Msg> out = new ArrayList<>();
        if (p.unreadStats() > 0 || p.stats.isEmpty()) return out;   // an incomplete reading proves nothing
        Build.Stats st = b.stats();
        double power = st.hit * st.hp;
        if (p.power > 0 && Math.abs(Math.log(p.power / power)) > 0.01)
            out.add(T.m("own.power", PvpSim.k(p.power), PvpSim.k(power)));
        Map<String, Double> exp = expectedStats(b);
        java.util.Set<String> keys = new java.util.LinkedHashSet<>(exp.keySet());
        keys.addAll(p.stats.keySet());
        for (String k : keys) {
            double want = exp.getOrDefault(k, 0.0), got = p.stats.getOrDefault(k, 0.0);
            if (Math.abs(want - got) < 0.05) continue;
            double diff = got - want;
            T.Msg where = itemWith(b, k, -diff);
            T.Msg line = T.m("own.stat", Labels.tr(k), T.p2(got / 100), T.p2(want / 100));
            out.add(where == null ? line : T.m("own.where", line, where));
        }
        for (int i = 0; i < 8; i++) {
            Slot s = ProfileParser.TILE_SLOTS[i];
            Item it = b.items.get(s);
            ProfileParser.Tile t = p.tiles[i];
            if (it == null || t == null) continue;
            T.Msg name = T.m("slot." + s.name());
            if (t.levels.size() == 1 && it.level > 0 && t.levels.get(0) != it.level)
                out.add(T.m("own.level", name, t.levels.get(0), it.level));
            if (t.rune != null && t.rune != b.rune(s))
                out.add(T.m("own.rune", name, t.rune, b.rune(s)));
            if (t.rarity != null && it.rarity != null && !it.rarity.isEmpty()
                    && !ProfileParser.RARITY_NAMES[t.rarity].equalsIgnoreCase(it.rarity.trim()))
                out.add(T.m("own.rarity", name, ProfileParser.RARITY_NAMES[t.rarity], it.rarity));
        }
        return out;
    }

    /** The item whose stat k has the value v (the one that is not on the profile any more), as a screen hint. */
    static T.Msg itemWith(Build b, String k, double v) {
        for (Map.Entry<Slot, Item> e : b.items.entrySet()) {
            Double x = e.getValue().pct.get(k);
            if (x == null || Math.abs(x - v) >= 0.05) continue;
            if (e.getKey() == Slot.WINGS) return T.m("own.open.wing");
            if (e.getKey() == Slot.CLOAK) return T.m("own.open.cape");
            return T.m("own.changed", T.m("slot." + e.getKey().name()));
        }
        return null;
    }
}
