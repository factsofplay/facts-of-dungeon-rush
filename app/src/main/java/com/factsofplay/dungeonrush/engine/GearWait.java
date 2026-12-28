package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Auto-pick waits while the stored gear is known to lack a line of an item: it does not choose for the player from an
 * incomplete record (issue #48, the owner's decision of 2026-12-28). The verdicts stay on screen; the player chooses.
 *
 * Two things tell it, and it is over when neither does:
 *  - my profile shows more of a stat than the stored gear holds. Ends at a later complete profile reading without
 *    any stat that differs, or once stored items are read again as the same items with the missing amount added; an item replaced
 *    meanwhile ends nothing;
 *  - a stored item has fewer lines than its rarity rolls (1.2.0 stored some so). Ends when that slot holds a whole item.
 * A complete profile reading ends both only when no stat differs in either direction: it then says the stored lines are all
 * there are. A stat that is lower on the profile (an item stored wrong or changed) can hide a missing line in the sum, so
 * it keeps a wait going (differs), but starts none.
 * Immutable; stored as JSON, so a restart of the service keeps it.
 */
public final class GearWait {
    /** OwnCheck's tolerance: the profile's rounded lines against their sum. */
    static final double TOLERANCE = 0.05;

    /** When it started. */
    public final long since;
    /** Stat key -> {missing amount left, on the profile, in the stored gear}; signed as the stat is. */
    private final Map<String, double[]> missing;
    /** The slots whose stored item is short of a line by its rarity's count. */
    private final List<Slot> shorts;
    /** The last complete profile reading showed nothing missing any more, but a stat lower than stored. */
    private final boolean differs;

    private GearWait(long since, Map<String, double[]> missing, List<Slot> shorts, boolean differs) {
        this.differs = differs;
        this.since = since;
        this.missing = missing;
        this.shorts = shorts;
    }

    /** The one place that decides: a wait when a stat or a line is missing, else null. */
    private static GearWait of(GearWait cur, Map<String, double[]> missing, List<Slot> shorts, boolean differs, long now) {
        if (missing.isEmpty() && shorts.isEmpty()) return null;
        return new GearWait(cur == null ? now : cur.since, missing, shorts, differs);
    }

    /** The wait for the stored gear as it is (the service's start): what the profile told stays. */
    public static GearWait atStart(GearWait cur, Build b, String accepted, long now) {
        return of(cur, cur == null ? Map.of() : cur.missing, shorts(b, accepted), cur != null && cur.differs, now);
    }

    /** The slots with an item short of a line, but for the items a complete profile reading confirmed (accepted: their texts). */
    private static List<Slot> shorts(Build b, String accepted) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : StoredItem.shortOnes(b)) if (!accepted.contains(text(b, s))) out.add(s);
        return out;
    }

    private static String text(Build b, Slot s) {
        return "[" + s.name() + " " + b.items.get(s).describe() + "]";
    }

    /** What to keep as accepted after a complete profile reading that ended or started no wait. */
    public static String accepted(Build b) {
        StringBuilder sb = new StringBuilder();
        for (Slot s : StoredItem.shortOnes(b)) sb.append(text(b, s));
        return sb.toString();
    }

    /** Stats the profile shows more of than the stored gear holds; a stat with a minus ("-5.66% Companion Cooldown") by its size. */
    static Map<String, double[]> more(Build b, ProfileParser.Profile p) {
        Map<String, double[]> out = new LinkedHashMap<>();
        Map<String, Double> exp = OwnCheck.expectedStats(b);
        for (Map.Entry<String, Double> e : p.stats.entrySet()) {
            double got = e.getValue(), want = exp.getOrDefault(e.getKey(), 0.0);
            if (Math.abs(got) - Math.abs(want) < TOLERANCE || OwnCheck.cloakUnsure(b, e.getKey())) continue;
            out.put(e.getKey(), new double[]{got - want, got, want});
        }
        return out;
    }

    /** Some stat differs between the profile and the stored gear, whichever way. */
    private static boolean anyDiffers(Build b, ProfileParser.Profile p) {
        Map<String, Double> exp = OwnCheck.expectedStats(b);
        java.util.Set<String> keys = new java.util.HashSet<>(exp.keySet());
        keys.addAll(p.stats.keySet());
        for (String k : keys)
            if (Math.abs(p.stats.getOrDefault(k, 0.0) - exp.getOrDefault(k, 0.0)) >= TOLERANCE && !OwnCheck.cloakUnsure(b, k)) return true;
        return false;
    }

    /** The wait after a reading of my profile: null when no stat differs, cur when the reading is not complete. */
    public static GearWait afterProfile(GearWait cur, Build b, ProfileParser.Profile p, String accepted, long now) {
        if (!p.statsComplete()) return cur;
        Map<String, double[]> more = more(b, p);
        if (!more.isEmpty()) return of(cur, more, shorts(b, accepted), false, now);
        if (!anyDiffers(b, p)) return null;
        return of(cur, cur == null ? Map.of() : cur.missing, shorts(b, accepted), true, now);
    }

    /** The wait after a slot's stored item before was replaced by the reading after, giving b: this one, a smaller one, or null (over). */
    public GearWait afterItem(Item before, Item after, Build b, String accepted) {
        List<Slot> slots = shorts(b, accepted);
        Map<String, double[]> left = missingAfter(before, after);
        return left == missing && slots.equals(shorts) ? this : of(this, left, slots, differs, since);
    }

    /** The stats still missing; the same map when nothing changed. */
    private Map<String, double[]> missingAfter(Item before, Item after) {
        if (before == null || after == null || !StoredItem.sameItem(before, after)) return missing;
        Map<String, double[]> left = new LinkedHashMap<>();
        boolean changed = false;
        for (Map.Entry<String, double[]> e : missing.entrySet()) {
            double[] m = e.getValue();
            double grown = after.get(e.getKey()) - before.get(e.getKey());
            if (grown * m[0] <= 0 || Math.abs(grown) > Math.abs(m[0]) + TOLERANCE) {
                left.put(e.getKey(), m);
                continue;
            }
            changed = true;
            if (Math.abs(m[0] - grown) >= TOLERANCE) left.put(e.getKey(), new double[]{m[0] - grown, m[1], m[2] + grown});
        }
        return changed ? left : missing;
    }

    /** The profile check's differences that are of another kind (a level, a rune): not a missing stat, nor the power that follows from it. */
    public List<T.Msg> others(List<T.Msg> diffs) {
        List<T.Msg> out = new ArrayList<>();
        for (T.Msg d : diffs) {
            boolean told = d.en().startsWith("Power: ");
            if (!differs) for (String k : missing.keySet()) told |= d.en().startsWith(Labels.tr(k) + ": ");
            if (!told) out.add(d);
        }
        return out;
    }

    /** That auto-pick waits, for which stat with its numbers, and what to open. */
    public T.Msg started() {
        if (differs) return T.m("own.wait.differs", T.m("own.wait.items"));   // which item is wrong is not known
        List<T.Msg> parts = new ArrayList<>();
        for (Map.Entry<String, double[]> e : missing.entrySet())
            parts.add(T.m("own.wait.stat", Labels.tr(e.getKey()), T.p2(e.getValue()[1] / 100), T.p2(e.getValue()[2] / 100)));
        return T.m("own.wait", parts.isEmpty() ? stats() : first(parts, 1), toOpen());
    }

    /** At a Pick One left to the player. */
    public T.Msg left() {
        return T.m("own.wait.pick", stats(), toOpen());
    }

    /** The missing stats' names; "a stat line" when only the count tells. */
    public T.Msg stats() {
        if (missing.isEmpty()) return T.m("own.wait.line");
        List<String> names = new ArrayList<>();
        for (String k : missing.keySet()) names.add(Labels.tr(k));
        return first(names, 2);
    }

    /** The first n and how many more: a fifth line of the notice would cover the Choose buttons under the longest cards. */
    private static T.Msg first(List<?> all, int n) {
        List<Object> shown = new ArrayList<>(all.subList(0, Math.min(n, all.size())));
        if (all.size() > n) shown.add("+" + (all.size() - n));
        return T.list(shown);
    }

    private T.Msg toOpen() {
        if (shorts.isEmpty() || differs) return T.m("own.wait.items");
        List<T.Msg> names = new ArrayList<>();
        for (Slot s : shorts) names.add(T.m("slot." + s.name()));
        return T.m("own.wait.open", T.list(names));
    }

    /** The numbers for the log. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, double[]> e : missing.entrySet())
            sb.append(sb.length() > 0 ? ", " : "").append(String.format(java.util.Locale.US, "%s %+.2f (profile %.2f, stored %.2f)",
                    Labels.tr(e.getKey()), e.getValue()[0], e.getValue()[1], e.getValue()[2]));
        for (Slot s : shorts) sb.append(sb.length() > 0 ? ", " : "").append("the stored ").append(Labels.slotName(s)).append(" is short of a line");
        return sb + (differs ? "; another stat is lower on the profile than stored" : "");
    }

    public JSONObject json() {
        JSONObject o = new JSONObject();
        try {
            JSONObject m = new JSONObject();
            for (Map.Entry<String, double[]> e : missing.entrySet()) {
                JSONArray a = new JSONArray();
                for (double v : e.getValue()) a.put(v);
                m.put(e.getKey(), a);
            }
            o.put("since", since);
            o.put("missing", m);
            JSONArray s = new JSONArray();
            for (Slot x : shorts) s.put(x.name());
            o.put("short", s);
            o.put("differs", differs);
        } catch (Exception ignored) {
        }
        return o;
    }

    /** Null for no wait, or a text that cannot be read. */
    public static GearWait parse(String json) {
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json), m = o.getJSONObject("missing");
            Map<String, double[]> missing = new LinkedHashMap<>();
            for (Iterator<String> it = m.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONArray a = m.getJSONArray(k);
                missing.put(k, new double[]{a.getDouble(0), a.getDouble(1), a.getDouble(2)});
            }
            List<Slot> shorts = new ArrayList<>();
            JSONArray s = o.getJSONArray("short");
            for (int i = 0; i < s.length(); i++) shorts.add(Slot.valueOf(s.getString(i)));
            return of(null, missing, shorts, o.optBoolean("differs"), o.getLong("since"));
        } catch (Exception e) {
            return null;
        }
    }
}
