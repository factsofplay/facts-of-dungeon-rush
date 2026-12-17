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
            for (Map.Entry<String, Double> s : e.getValue().pct.entrySet()) {
                if (e.getKey() == Slot.CLOAK && (s.getKey().equals(Item.DAMAGE) || s.getKey().equals(Item.HEALTH))) continue;
                out.merge(s.getKey(), s.getValue(), Double::sum);
            }
        }
        return out;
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
