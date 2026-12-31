package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Which rarities to keep in Auto Loot (issue #41). For a set of kept rarities
 *
 *   gain per hour = 3600 * sum(share * g) / (time per drop + time per Pick One * sum(share))
 *
 * share = the rarity's share of the drops (the popup shows it), g = the win chance one Pick One of it brings on average
 * (LootGain), the times from the phone's own history (LootPace). Opening a box costs nothing but time, so gain per hour
 * is what counts. The best set is always the rarities with the highest g down to some point, so they are added one by
 * one, highest g first. The recommended filter is the narrowest of these sets within LIMIT of the best: boxes come in
 * faster than they can be opened, so a filter that opens them faster is worth a small loss. A rarity that hardly slows
 * the boxes down stays in: Divine at 1% of the drops costs them 1% of their speed, and nobody gives it up for that
 * (the owner, 2026-12-27).
 *
 * The rarities only: which sub stats the Filter switch keeps is not read, and g is an average over all of them.
 */
public final class LootAdvice {
    /**
     * How much of the best gain per hour the narrower filter may give up. On 64 cases (52 modelled builds, 8 real ones,
     * two of these also at forge 99 and 100) it cost 1% on average, 13% at most.
     */
    public static final double LIMIT = 0.20;
    /** Under this ratio a difference is told as "a little", without a number, and is no reason to untick a rarity. */
    static final double LITTLE = 1.1;
    /** Two shares of one rarity (percent) that differ by no more than this are the same (the popup rounds to 0.01). */
    private static final double SHARE_OFF = 0.02;
    /** The shown shares add up to 100 within this, or one was not read. */
    private static final double SUM_OFF = 0.1;

    /** What an advice rests on: kept (Store) until the build or the forge level changes, so it does not flip. */
    public static final class Basis {
        /** The build and the drops it was made for (key). */
        final String key;
        final int forge;
        /** Win chance per Pick One by tier, NaN where not worked out. */
        final double[] gain;
        final LootPace pace;
        /** The opponents fought, for the log. */
        final String opponents;

        Basis(String key, int forge, double[] gain, LootPace pace, String opponents) {
            this.key = key;
            this.forge = forge;
            this.gain = gain;
            this.pace = pace;
            this.opponents = opponents;
        }

        /** It answers for this build, forge level and these rarities. */
        boolean fits(String key, int forge, Collection<Integer> tiers) {
            return this.forge == forge && gainsFor(key, tiers);
        }

        /** Its gains hold: they hang on the build and the opponents, not on the forge level. */
        boolean gainsFor(String key, Collection<Integer> tiers) {
            if (!this.key.equals(key)) return false;
            for (int t : tiers) if (Double.isNaN(gain[t])) return false;
            return true;
        }

        public String save() {
            try {
                JSONArray g = new JSONArray();
                for (double x : gain) g.put(Double.isNaN(x) ? -1 : x);
                return new JSONObject().put("method", LootGain.METHOD).put("build", key).put("forge", forge).put("gain", g).put("drop", pace.drop).put("pick", pace.pick)
                        .put("gaps", pace.gaps).put("auto", pace.auto).put("opponents", opponents).toString();
            } catch (org.json.JSONException e) {
                return "";
            }
        }

        /** Null when there is none, it cannot be read or its gains were worked out in an older way. */
        public static Basis load(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                JSONObject o = new JSONObject(s);
                if (o.optInt("method") != LootGain.METHOD) return null;
                JSONArray g = o.getJSONArray("gain");
                double[] gain = new double[ItemMath.TIERS.length];
                for (int t = 0; t < gain.length; t++) gain[t] = g.getDouble(t) < 0 ? Double.NaN : g.getDouble(t);
                return new Basis(o.getString("build"), o.getInt("forge"), gain,
                        new LootPace(o.getDouble("drop"), o.getDouble("pick"), o.getInt("gaps"), o.getBoolean("auto")), o.getString("opponents"));
            } catch (org.json.JSONException e) {
                return null;
            }
        }
    }

    /**
     * Works out the basis; null when stopped. The gains of an earlier one for the same build are taken over (a new
     * forge level changes the shares, not what an item is worth).
     */
    static Basis work(Build b, DropModel.Settings s, int forge, Collection<Integer> tiers, LootPace pace, Basis before, BooleanSupplier stop) {
        String key = key(b, s);
        if (before != null && before.gainsFor(key, tiers)) return new Basis(key, forge, before.gain, pace, before.opponents);
        RefSet set = RefSet.apart(b);
        if (stop.getAsBoolean()) return null;
        double[] gain = LootGain.perPickOne(b, s, tiers, set, stop);
        return gain == null ? null : new Basis(key, forge, gain, pace, set.describe());
    }

    /** Everything of the build and the drops (not the forge level) a gain hangs on, in an order that reading an item or a pet again does not change. */
    static String key(Build b, DropModel.Settings s) {
        StringBuilder k = new StringBuilder();
        for (Slot sl : Slot.values()) {
            Item it = b.items.get(sl);
            k.append(sl).append('+').append(b.rune(sl)).append(' ');
            if (it != null) k.append(it.rarity).append(' ').append(it.level).append(' ').append(it.weaponKind()).append(' ')
                    .append(it.flatDamage).append(' ').append(it.flatHealth).append(' ').append(new java.util.TreeMap<>(it.pct));
            k.append('|');
        }
        Set<String> pets = new TreeSet<>();
        for (Pets.Equipped p : b.equippedPets()) pets.add(p.def.name);
        return k.append(pets).append('|').append(b.petDamage()).append('|').append(b.petHealth()).append('|').append(b.weaponType()).append('|').append(b.moveMastery)
                .append("|max ").append(s.maxLevel).append("|exceptional ").append(String.format(Locale.US, "%.4f", s.exceptional)).toString();
    }

    /**
     * Each rarity's share of the drops by tier (0..1): the forge level's row when the popup's shares agree with it
     * (then a tile that was not read does not matter), else the popup's own when they are complete (the forge level
     * rose and the main screen was not read since). Null when neither can be told.
     * @param read the rows this phone read above the table
     */
    static double[] shares(double[] shown, int forge, java.util.Map<Integer, double[]> read) {
        double[] out = new double[ItemMath.TIERS.length];
        double[] row = DropModel.odds(forge, read);
        boolean agree = true;
        double sum = 0;
        for (int t = 0; t < out.length; t++) {
            if (shown[t] <= 0) continue;
            sum += shown[t];
            if (t >= row.length || Math.abs(shown[t] - row[t]) > SHARE_OFF) agree = false;
        }
        if (!agree && Math.abs(sum - 100) > SUM_OFF) return null;
        for (int t = 0; t < out.length; t++) out[t] = Math.max(0, agree ? t < row.length ? row[t] : 0 : shown[t]) / 100;
        return out;
    }

    static Set<Integer> tiers(double[] shares) {
        Set<Integer> out = new TreeSet<>();
        for (int t = 0; t < shares.length; t++) if (shares[t] > 0) out.add(t);
        return out;
    }

    /**
     * A slot whose item is still the built-in example gear (Build.defaults stands for what was never read), null when
     * there is none. Only the slots the forge drops: an item is weighed against the one in its slot.
     */
    static Slot unread(Build b) {
        Build d = Build.defaults();
        for (Slot s : DropModel.FORGE_SLOTS) {
            Item it = b.items.get(s), example = d.items.get(s);
            if (it != null && it.describe().equals(example.describe())) return s;
        }
        return null;
    }

    // ---- the comparison ----

    final Basis basis;
    final double[] shares;
    final Set<Integer> ticked, recommended;
    /** The rarities by gain, highest first; the first n are the set of n. */
    private final List<Integer> order;
    private final double best;

    LootAdvice(Basis basis, double[] shares, Set<Integer> ticked) {
        this.basis = basis;
        this.shares = shares;
        this.ticked = new TreeSet<>(ticked);
        order = new ArrayList<>(tiers(shares));
        order.sort((x, y) -> basis.gain[x] != basis.gain[y] ? Double.compare(basis.gain[y], basis.gain[x]) : y - x);
        double most = 0;
        for (int n = 1; n <= order.size(); n++) most = Math.max(most, perHour(order.subList(0, n)));
        best = most;
        int n = 1;
        while (n < order.size() && perHour(order.subList(0, n)) < (1 - LIMIT) * best) n++;
        for (int wider = n + 1; wider <= order.size(); wider++) {
            List<Integer> now = order.subList(0, n), more = order.subList(0, wider);
            if (perHour(more) > perHour(now) && boxes(now) < LITTLE * boxes(more)) n = wider;
        }
        recommended = new TreeSet<>(order.subList(0, n));
    }

    private double share(Collection<Integer> keep) {
        double s = 0;
        for (int t : keep) s += shares[t];
        return s;
    }

    /** Win chance gained in an hour of looting with these rarities kept: for comparing filters, not a forecast. */
    double perHour(Collection<Integer> keep) {
        double s = 0;
        for (int t : keep) s += shares[t] * (shares[t] > 0 ? basis.gain[t] : 0);
        return s * boxes(keep);
    }

    /** Boxes opened in an hour with these rarities kept. */
    double boxes(Collection<Integer> keep) {
        return 3600 / (basis.pace.drop + basis.pace.pick * share(keep));
    }

    /** No sampled item of any rarity beats what is equipped. */
    boolean nothing() {
        return best < 1e-9;
    }

    /** More is ticked than recommended, and unticking it would speed up neither the boxes nor the progress by much. */
    private boolean harmless() {
        return ticked.containsAll(recommended) && boxes(recommended) < LITTLE * boxes(ticked) && perHour(recommended) < LITTLE * perHour(ticked);
    }

    /** The notice (LootWatch shows it). */
    T.Msg notice() {
        if (nothing()) return no("loot.no.upgrade");
        if (ticked.equals(recommended) || harmless()) return T.m("loot.right", names(ticked));
        Set<Integer> add = new TreeSet<>(recommended), drop = new TreeSet<>(ticked);
        add.removeAll(ticked);
        drop.removeAll(recommended);
        double now = perHour(ticked), then = perHour(recommended), faster = boxes(recommended) / boxes(ticked);
        double progress = now > 0 ? then / now : Double.POSITIVE_INFINITY;
        T.Msg act = add.isEmpty() ? T.m("loot.untick", names(drop)) : drop.isEmpty() ? T.m("loot.tick", names(add))
                : T.m("loot.swap", names(add), names(drop));
        T.Msg why;
        double added = 0, all = 0;
        for (int t : recommended) all += shares[t] * basis.gain[t];
        for (int t : add) added += shares[t] * basis.gain[t];
        if (drop.isEmpty() && added >= all / 2) why = T.m(add.size() == 1 ? "loot.most" : "loot.most.many");
        else if (add.isEmpty() && progress >= 1 + LIMIT) why = T.m("loot.better", times(progress));
        else if (progress >= (drop.isEmpty() ? LITTLE : 1 + LIMIT)) why = T.m("loot.faster", times(progress));
        else if (!drop.isEmpty() && faster >= LITTLE) why = T.m("loot.same", times(faster));
        else why = T.m(progress >= 1 ? "loot.little" : "loot.same.little");
        return T.m("loot.advice", act, why);
    }

    /** No advice, with the reason. */
    static T.Msg no(String reason, Object... args) {
        return T.m("loot.no", T.m(reason, args));
    }

    /** "1.4", "2", "12": how many times as fast. */
    static String times(double x) {
        double v = Math.min(x, 100);
        return v >= 2.95 ? String.valueOf(Math.round(v)) : String.format(Locale.US, "%.1f", v).replace(".0", "");
    }

    /** "Immortal + Divine", as the game names them. */
    static String names(Collection<Integer> tiers) {
        StringBuilder sb = new StringBuilder();
        for (int t : tiers) sb.append(sb.length() > 0 ? " + " : "").append(AutoLootParser.name(t));
        return sb.length() == 0 ? "nothing" : sb.toString();
    }

    /** One line that is enough to check the advice from a report. */
    String describe() {
        StringBuilder sb = new StringBuilder("ticked ").append(names(ticked)).append(", recommended ").append(names(recommended))
                .append(" · forge level ").append(basis.forge).append(" · share and gain of a Pick One:");
        for (int t : order) sb.append(String.format(Locale.US, " %s %.2f%% %.4f pts,", AutoLootParser.name(t), shares[t] * 100, basis.gain[t] * 100));
        sb.setLength(sb.length() - 1);
        sb.append(" · pts and boxes an hour:");
        for (int n = 1; n <= order.size(); n++) sb.append(rates(new TreeSet<>(order.subList(0, n)))).append(',');
        sb.append(" ticked").append(rates(ticked).replace(names(ticked) + " ", ""));
        return sb.append(" · ").append(basis.pace.describe()).append(" · ").append(basis.opponents).toString();
    }

    private String rates(Set<Integer> keep) {
        return String.format(Locale.US, " %s %.2f / %.0f", names(keep), perHour(keep) * 100, boxes(keep));
    }
}
