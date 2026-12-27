package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * How long a drop and a Pick One take on this phone, from the times of the Pick One history (LootAdvice weighs a
 * filter's gain by them).
 *
 * The gap between two Pick Ones is one Pick One and the drops sold in between: on average PICK + DROP / kept share.
 * The game opens several boxes at once, so the shortest gaps hold no box time at all: with auto-pick the 5th percentile
 * of the gaps is the time of a Pick One, and what the average has over it, times the kept share, is the time of a drop.
 * 8,357 gaps of one phone at kept shares from 10% to 41% (2026-12-16 to 27) gave 0.34 to 0.39 s a drop at every share,
 * while a Pick One went from 3.4 to 2.0 s as the app got faster.
 */
public final class LootPace {
    /** From those gaps, app 1.1.16 to 1.1.18 with auto-pick on: used until this phone's history tells. */
    public static final double DROP = 0.36, PICK = 2.1;
    /** Gaps wanted before the history counts. */
    static final int MIN_GAPS = 40;
    /** A longer gap (s), or one over this many medians, is a break in the looting, not a pace. */
    static final double BREAK_S = 20, BREAK_MEDIANS = 6;
    /**
     * Below this kept share (7%) hardly any gap is free of box time, so the time of a Pick One does not show in the
     * gaps: it stays PICK, and the drops get the rest.
     */
    static final double MIN_SHARE = 0.07;

    /** Seconds. */
    public final double drop, pick;
    /** The gaps measured; 0: the built-in times. */
    public final int gaps;
    /** The measured Pick Ones were tapped by auto-pick. */
    public final boolean auto;

    LootPace(double drop, double pick, int gaps, boolean auto) {
        this.drop = drop;
        this.pick = pick;
        this.gaps = gaps;
        this.auto = auto;
    }

    static LootPace builtIn() {
        return new LootPace(DROP, PICK, 0, true);
    }

    /**
     * The kept share as a history entry keeps it, 0 when it is not known (the popup or the forge level not read). With a
     * sub stat filter it is an estimate that moves a little with the build: two digits, so the gaps stay together.
     */
    public static double kept(DropModel.Settings s) {
        if (s == null || !s.keepKnown || !s.forgeKnown || s.keptShare <= 0) return 0;
        return Double.parseDouble(String.format(Locale.US, s.keep.isEmpty() ? "%.5f" : "%.1e", s.keptShare));
    }

    /**
     * From the stored history (a JSON array, newest first). An entry's "kept" is the share of the drops that reached
     * Pick One then (kept), "chosen" is there when auto-pick tapped it. Gaps of one kept share and one way
     * of tapping go together; the newest such group with enough of them counts.
     */
    public static LootPace of(String history) {
        Map<String, List<Double>> groups = new LinkedHashMap<>();
        try {
            JSONArray h = new JSONArray(history);
            for (int i = 0; i + 1 < h.length(); i++) {
                JSONObject next = h.getJSONObject(i), one = h.getJSONObject(i + 1);
                double kept = one.optDouble("kept", 0), gap = (next.optLong("t") - one.optLong("t")) / 1000.0;
                if (kept <= 0 || kept != next.optDouble("kept", 0) || gap <= 0) continue;
                groups.computeIfAbsent(kept + (one.has("chosen") ? " auto" : " hand"), k -> new ArrayList<>()).add(gap);
            }
        } catch (org.json.JSONException e) {
            return builtIn();
        }
        for (Map.Entry<String, List<Double>> e : groups.entrySet()) {
            String[] k = e.getKey().split(" ");
            LootPace p = measure(e.getValue(), Double.parseDouble(k[0]), k[1].equals("auto"));
            if (p != null) return p;
        }
        return builtIn();
    }

    /** From the gaps (s) at one kept share; null when they are too few or make no sense. */
    static LootPace measure(List<Double> gaps, double kept, boolean auto) {
        List<Double> g = new ArrayList<>(gaps);
        Collections.sort(g);
        if (g.isEmpty()) return null;
        double most = Math.max(BREAK_S, BREAK_MEDIANS * g.get(g.size() / 2)), mean = 0;
        while (g.get(g.size() - 1) > most) g.remove(g.size() - 1);
        if (g.size() < MIN_GAPS) return null;
        for (double x : g) mean += x / g.size();
        double pick, drop;
        if (!auto) {
            // a hand taps after a different time each time: the shortest gaps tell the fastest tap, not the usual one
            drop = DROP;
            pick = mean - drop / kept;
        } else {
            pick = kept < MIN_SHARE ? PICK : g.get((int) (0.05 * g.size()));
            drop = (mean - pick) * kept;
        }
        return drop < 0.05 || drop > 5 || pick < 0.5 || pick > 60 ? null : new LootPace(drop, pick, g.size(), auto);
    }

    /** For the log. */
    public String describe() {
        return String.format(Locale.US, "%.2f s a drop, %.2f s a Pick One (%s)", drop, pick,
                gaps == 0 ? "built in, too few Pick Ones to measure" : gaps + " gaps of the history, " + (auto ? "auto-pick" : "tapped by hand"));
    }
}
