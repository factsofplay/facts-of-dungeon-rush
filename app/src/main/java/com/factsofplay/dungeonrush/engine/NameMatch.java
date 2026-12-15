package com.factsofplay.dungeonrush.engine;

import java.util.Map;

/**
 * The opponent list's names are read again and again, and OCR does not always read them as on his profile
 * (2026-11-20: "rover6" on the profile, "roveró" on the list, so the list kept saying "open his profile"). A
 * stored opponent counts as the same one when his name differs by one character (two for long names) and his power
 * is within 3% of the list's: power alone tells the rows of one list apart, the name only has to agree roughly.
 */
public final class NameMatch {
    private NameMatch() {}

    /** The stored key of the same opponent, or null when there is none or more than one. */
    public static String find(String key, double power, Map<String, Double> stored) {
        if (key == null || key.isEmpty()) return null;
        String found = null;
        for (Map.Entry<String, Double> e : stored.entrySet()) {
            String k = e.getKey();
            Double p = e.getValue();
            if (p == null || p <= 0 || power <= 0 || Math.abs(power / p - 1) > 0.03) continue;
            // also a name cut short on the list ("Hunter23" for "Hunter23abc", 2026-11-25) and 0/O, 1/l mixed
            if (!same(k, key)) continue;
            if (found != null) return null;   // two candidates: do not guess
            found = k;
        }
        return found;
    }

    /**
     * Letters OCR swaps in the game's font folded together: 0/O, 1/l/I/|, and i/j (2026-12-02: a name of three i / j
     * letters was read three ways on one opening of his profile, and his reads went to three names).
     */
    static String fold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if (ch == '0') b.append('o');
            else if (ch == 'ó') b.append('6');   // the font's 6 ("roveró", 2026-11-20)
            else if (ch == '1' || ch == 'l' || ch == '|' || ch == '!' || ch == 'j') b.append('i');
            else b.append(ch);
        }
        return b.toString();
    }

    /**
     * Two readings of one player's name at the same power: equal once 0/O and 1/l/I are folded ("kite0100" /
     * "kite01O0"), one or two letters apart, or one cut short of the other ("Hunter23" / "Hunter23abc",
     * 2026-11-25: the end of a long name was not read on one frame).
     */
    public static boolean same(String a, String b) {
        String x = fold(a), y = fold(b);
        if (x.isEmpty() || y.isEmpty() || unread(a) || unread(b)) return false;
        if (x.equals(y)) return true;
        String shorter = x.length() <= y.length() ? x : y, longer = shorter == x ? y : x;
        if (shorter.length() >= 5 && longer.startsWith(shorter)) return true;
        // one word of a name with a space (2026-11-27: "Ipsy" / "jkob" on the list for "Lorem Ipsy" / "QRS jkob");
        // only ever asked together with the same power
        if (shorter.length() >= 3 && !shorter.contains(" ") && java.util.Arrays.asList(longer.split("\\s+")).contains(shorter)) return true;
        // otherwise letters really read differently or one dropped: one (two in long names), counted after the
        // folding (2026-12-02: "ij" and "jj" for a 3-letter i / j name are one letter short of "iii" folded, not two edits)
        int allowed = Math.max(x.length(), y.length()) >= 8 ? 2 : 1;
        return Math.abs(x.length() - y.length()) <= allowed && distance(x, y, allowed) <= allowed;
    }

    /**
     * The same player stored under names OCR read differently (2026-11-25: "RiverO", "River0", "River", all at
     * 114.79B): keys to drop so that one entry stays, the newest. Same power (within 0.1%: profiles are read
     * exactly) and a name one character apart (two for long names).
     * @param stored key -> {power, time saved}
     */
    public static java.util.Set<String> duplicates(Map<String, double[]> stored) {
        java.util.Set<String> drop = new java.util.HashSet<>();
        java.util.List<String> keys = new java.util.ArrayList<>(stored.keySet());
        // the longest name first (a cut-short reading goes), then the newest
        keys.sort((a, b) -> a.length() != b.length() ? Integer.compare(b.length(), a.length())
                : Double.compare(stored.get(b)[1], stored.get(a)[1]));
        java.util.List<String> kept = new java.util.ArrayList<>();
        for (String k : keys) {
            double p = stored.get(k)[0];
            boolean dup = false;
            for (String q : kept) {
                double pq = stored.get(q)[0];
                if (p <= 0 || pq <= 0 || Math.abs(p / pq - 1) > 0.001) continue;
                if (same(k, q)) { dup = true; break; }
            }
            if (dup) drop.add(k); else kept.add(k);
        }
        return drop;
    }

    /**
     * No name read: the profile parser's "?" when OCR saw nothing above the power (2026-12-02: the first frame of
     * a profile, while it opened; his reads were then filed under "?" as well as under his name).
     */
    public static boolean unread(String name) {
        return name == null || !name.matches(".*[\\p{L}\\p{N}].*");
    }

    /** The one named key at this power (within 0.1%: profiles are read exactly), or null when none or several. */
    public static String samePowerNamed(double power, Map<String, Double> stored) {
        String found = null;
        for (Map.Entry<String, Double> e : stored.entrySet()) {
            if (unread(e.getKey()) || e.getValue() == null || e.getValue() <= 0 || power <= 0 || Math.abs(power / e.getValue() - 1) > 0.001) continue;
            if (found != null && !same(found, e.getKey())) return null;
            if (found == null || e.getKey().length() > found.length()) found = e.getKey();
        }
        return found;
    }

    /** The key a player at this power is stored under in this map: his own, or a near one at the same power. */
    public static String resolve(String key, double power, Map<String, Double> stored) {
        if (unread(key)) {
            // no name: the one player stored at exactly this power, if there is one
            String k = samePowerNamed(power, stored);
            return k != null ? k : key;
        }
        if (stored.containsKey(key)) return key;
        Map<String, Double> samePower = new java.util.HashMap<>();
        for (Map.Entry<String, Double> e : stored.entrySet())
            if (!unread(e.getKey()) && e.getValue() != null && e.getValue() > 0 && power > 0 && Math.abs(power / e.getValue() - 1) <= 0.001) samePower.put(e.getKey(), e.getValue());
        String found = null;
        for (String k : samePower.keySet())
            if (same(key, k)) {
                if (found != null && found.length() >= k.length()) continue;
                found = k;   // the longest matching name
            }
        // the new reading is the longer one (the whole "Lorem Ipsy" after "Lorem" was stored): it is filed under its
        // own name, and the shorter entry goes as a duplicate
        if (found != null && found.length() < key.length()) return key;
        return found != null ? found : key;
    }

    /** Levenshtein distance, cut short above max. */
    static int distance(String a, String b, int max) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
                rowMin = Math.min(rowMin, cur[j]);
            }
            if (rowMin > max) return max + 1;
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
