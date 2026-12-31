package com.factsofplay.dungeonrush;

import android.content.Context;
import android.icu.text.RelativeDateTimeFormatter;
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit;
import android.icu.text.RelativeDateTimeFormatter.Direction;
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit;
import android.icu.util.ULocale;

import com.factsofplay.dungeonrush.engine.AutoLootParser;
import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.MasteryGrid;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.T;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What was read from the game about the player and stands on no other tab (the ME tab, issue #53), with the time of each
 * last reading. Only readings: no advice, no estimate. MeTab lays it out.
 */
final class Facts {
    static final class Fact {
        final String label;
        /** Null: never read. */
        final String value;
        /** What to open in the game to have it read. */
        final String how;
        /** The last reading, 0 when its time is not known (read before the times were kept). */
        final long at;

        Fact(String label, String value, String how, long at) {
            this.label = label;
            this.value = value;
            this.how = how;
            this.at = at;
        }
    }

    final Fact forge, maxLevel, kept, runes;
    /** Its value is only whether the grid was read: the levels are in masteries. Its time is the oldest level's. */
    final Fact mastery;
    /** Mastery name -> level, in the game's order; a row never on screen is not there. */
    final Map<String, Integer> masteries = new LinkedHashMap<>();
    /** Sub stat name -> its total on the items read so far; empty while none was read. */
    final List<String[]> totals = new ArrayList<>();
    /** How many slots hold an item that was read, not the example's. */
    final int gearRead;
    /** The runes on the slots were read. */
    final boolean runesOn;
    private final Build build;

    Facts(Context c) {
        build = Store.load(c);
        int level = Store.forgeLevel(c), max = Store.maxItemLevel(c);
        forge = new Fact(T.t("setup.forge"), level > 0 ? String.valueOf(level) : null, T.t("setup.forge.d"), at(c, "forge"));
        maxLevel = new Fact(T.t("know.maxlevel"), max > 0 ? String.valueOf(max) : null, T.t("setup.mastery.d"), at(c, "maxLevel"));
        java.util.Set<Integer> ticked = Store.autoLootKeep(c);
        List<String> names = new ArrayList<>();
        if (ticked != null) for (int t : ticked) names.add(AutoLootParser.name(t));
        kept = new Fact(T.t("know.kept"), ticked == null ? null : names.isEmpty() ? T.t("know.none") : String.join(", ", names), T.t("know.kept.d"), at(c, "loot"));

        Store.Reading m = Store.reading(c, "mastery"), r = Store.reading(c, "runes");
        long oldest = Long.MAX_VALUE;
        if (m != null) for (Map.Entry<Integer, long[]> e : levels(m.value).entrySet()) {
            masteries.put(MasteryGrid.NAMES[e.getKey()], (int) e.getValue()[0]);
            oldest = Math.min(oldest, e.getValue()[1]);
        }
        mastery = new Fact("Mastery", masteries.isEmpty() ? null : "", T.t("know.mastery.d"), masteries.isEmpty() ? 0 : oldest);
        runes = new Fact(T.t("know.spare"), r == null ? null : r.value.isEmpty() ? T.t("know.none") : grouped(r.value), T.t("setup.runes.d"), at(c, "runes"));

        Map<String, Double> sums = new LinkedHashMap<>();
        for (String k : STATS) sums.put(k, 0.0);
        int n = 0;
        for (Slot s : Slot.values()) {
            Item it = build.items.get(s);
            if (it == null || example(s)) continue;
            n++;
            for (String k : STATS) sums.merge(k, it.get(k), Double::sum);
        }
        gearRead = n;
        for (Map.Entry<String, Double> e : sums.entrySet())
            if (Math.abs(e.getValue()) >= 0.005) totals.add(new String[]{Labels.tr(e.getKey()), ltr(T.pct(T.lang(), e.getValue() / 100, 1, false))});
        // a phone that stored its runes before their times were kept has no reading, but runes on the slots that are not
        // the example's (the first item read is stored beside those)
        boolean some = false, own = false;
        for (Slot s : Slot.values()) {
            some |= build.rune(s) > 0;
            own |= build.rune(s) != EXAMPLE.rune(s);
        }
        runesOn = r != null || some && own;
    }

    private static final String[] STATS = {Item.CRIT_CHANCE, Item.CRIT_DAMAGE, Item.ATTACK_SPEED, Item.DOUBLE_HIT, Item.DAMAGE, Item.HEALTH, Item.MELEE, Item.RANGED,
            Item.LIFESTEAL, Item.REGEN, Item.BLOCK, Item.COMP_DAMAGE, Item.COMP_COOLDOWN, Item.TRIPLE, Item.MEGA_CRIT, Item.THORNS, Item.CRIT_TAKEN, Item.MELEE_DEF,
            Item.RANGED_DEF, Item.MOVE_SPEED, Item.KNOCKBACK};

    private static long at(Context c, String what) {
        Store.Reading r = Store.reading(c, what);
        return r == null ? 0 : r.at;
    }

    private static final Build EXAMPLE = Build.defaults();

    /** The slot still holds the item of the built-in example gear: nothing of the player's was read for it. */
    boolean example(Slot s) {
        Item it = build.items.get(s), of = EXAMPLE.items.get(s);
        return it != null && it.name.equals(of.name) && it.pct.equals(of.pct);
    }

    /** "20 min. ago" in the app's language, "" when the time is not known. */
    static String ago(long at, long now) {
        if (at <= 0) return "";
        RelativeDateTimeFormatter f = RelativeDateTimeFormatter.getInstance(new ULocale(T.CODES[T.lang()]), null,
                RelativeDateTimeFormatter.Style.SHORT, android.icu.text.DisplayContext.CAPITALIZATION_NONE);
        long min = Math.max(0, now - at) / 60_000;
        if (min < 1) return f.format(Direction.PLAIN, AbsoluteUnit.NOW);
        if (min < 60) return f.format(min, Direction.LAST, RelativeUnit.MINUTES);
        if (min < 48 * 60) return f.format(min / 60, Direction.LAST, RelativeUnit.HOURS);
        return f.format(min / (24 * 60), Direction.LAST, RelativeUnit.DAYS);
    }

    // ---- what the game screens hand over, as text (Store.noteReading) ----

    /** Behind the runes when there may be more of them than were seen. */
    private static final String MORE = "?";

    /** "+5 +4 +3 +3", highest first, with MORE when that may not be all; null when nothing can be told. */
    static String runes(List<Integer> owned, boolean whole) {
        if (owned.isEmpty() && !whole) return null;
        List<Integer> o = new ArrayList<>(owned);
        o.sort((x, y) -> y - x);
        StringBuilder sb = new StringBuilder();
        for (int x : o) sb.append(sb.length() > 0 ? " " : "").append(String.format(Locale.US, "%+d", x));
        return whole ? sb.toString() : sb + " " + MORE;
    }

    /** "+5 +5 +5 +4" as "+5 x3, +4"; that there may be more is said. */
    static String grouped(String runes) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String r : runes.split(" ")) n.merge(r, 1, Integer::sum);
        boolean more = n.remove(MORE) != null;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : n.entrySet()) sb.append(sb.length() > 0 ? ", " : "").append(e.getKey()).append(e.getValue() > 1 ? " x" + e.getValue() : "");
        return more ? T.t("know.more", ltr(sb.toString())) : ltr(sb.toString());
    }

    /** Numbers with signs keep their order in a right-to-left text ("+5, +4" would be shown as "4+ ,5+"). */
    static String ltr(String s) {
        return T.rtl() ? "\u2066" + s + "\u2069" : s;
    }

    /**
     * The levels of this frame over the ones read before, each with the time it was seen: the grid scrolls, a frame may
     * lack a row. A level seen again has its time renewed once a minute (Store writes what changes).
     */
    static String mastery(String had, MasteryGrid.Result r, long now) {
        Map<Integer, long[]> all = levels(had);
        for (MasteryGrid.Tile t : r.tiles) {
            long[] was = all.get(t.index);
            if (was == null || was[0] != t.level || now - was[1] >= 60_000 || now < was[1]) all.put(t.index, new long[]{t.level, now});
        }
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<Integer, long[]> e : all.entrySet()) o.put(String.valueOf(e.getKey()), new org.json.JSONArray().put(e.getValue()[0]).put(e.getValue()[1]));
        } catch (JSONException ignored) {
        }
        return o.toString();
    }

    /** Place in MasteryGrid.NAMES -> {level, when it was read}. */
    private static Map<Integer, long[]> levels(String kept) {
        Map<Integer, long[]> out = new java.util.TreeMap<>();
        if (kept == null) return out;
        try {
            JSONObject o = new JSONObject(kept);
            for (int i = 0; i < MasteryGrid.NAMES.length; i++) {
                org.json.JSONArray a = o.optJSONArray(String.valueOf(i));
                if (a != null) out.put(i, new long[]{a.getLong(0), a.getLong(1)});
            }
        } catch (JSONException ignored) {
        }
        return out;
    }
}
