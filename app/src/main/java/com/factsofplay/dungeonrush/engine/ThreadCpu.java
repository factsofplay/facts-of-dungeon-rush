package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The app's CPU time per group of threads between two log blocks, from each thread's /proc/self/task/<tid>/stat
 * (issue #13: the phone gave only the whole app's CPU time, so the reading's share could not be told from the
 * verdict's). Threads are grouped by name without digits ("ocr-read-2" and "ocr-read-1" are "ocr-read"). A thread
 * that ended between two blocks is not counted for the stretch since its last block.
 */
public final class ThreadCpu {
    private Map<Integer, Long> last = new HashMap<>();

    /** The name of a /proc stat line: what stands between the first "(" and the last ")". */
    static String name(String stat) {
        int a = stat.indexOf('('), b = stat.lastIndexOf(')');
        return a < 0 || b < a ? "?" : stat.substring(a + 1, b);
    }

    /** utime + stime of a stat line, in clock ticks; -1 when it cannot be read. */
    static long ticks(String stat) {
        int b = stat.lastIndexOf(')');
        if (b < 0) return -1;
        String[] f = stat.substring(b + 2).trim().split(" +");
        // after the name: state is field 3 of the line, utime 14 and stime 15
        if (f.length < 13) return -1;
        try {
            return Long.parseLong(f[11]) + Long.parseLong(f[12]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static String group(String name) {
        String g = name.replaceAll("[0-9]+", "").replaceAll("[-_ ]+$", "").replaceAll("--+", "-");
        return g.isEmpty() ? "?" : g;
    }

    /**
     * Groups listed even outside the top ones (1.1.16): the frame gate's recorder, the preferences writer (Android's
     * "queued-work-looper"; a thread's name in /proc holds its first 15 characters), the drawing thread and the
     * thread that writes the large texts (Store's "store-flush"). The main thread carries the process name's last 15
     * characters: the caller adds its group (group of the stat of the thread whose id is the process id).
     */
    public static final String[] ALWAYS = {"gate-record", "queued-work-loo", "RenderThread", "store-flush"};

    /** The group of a stat line's thread. */
    public static String groupOf(String stat) {
        return group(name(stat));
    }

    /**
     * @param stats the stat line of each thread now, by thread id
     * @param tickHz clock ticks a second
     * @return "ocr-read 21.3 s, ocr 10.2 s, worker 1.1 s" since the last call, the largest first, at most `top` groups
     */
    public String since(Map<Integer, String> stats, long tickHz, int top) {
        return since(stats, tickHz, top, new String[0]);
    }

    /**
     * The same, then each of the groups `always` that is not among the top ones and has a thread now, with its time
     * (0.0 s when it spent none).
     */
    public String since(Map<Integer, String> stats, long tickHz, int top, String... always) {
        Map<String, Long> by = new HashMap<>();
        Map<Integer, Long> now = new HashMap<>();
        java.util.Set<String> present = new java.util.HashSet<>();
        for (Map.Entry<Integer, String> e : stats.entrySet()) {
            long t = ticks(e.getValue());
            if (t < 0) continue;
            present.add(group(name(e.getValue())));
            now.put(e.getKey(), t);
            Long before = last.get(e.getKey());
            long d = t - (before == null ? 0 : before);
            if (d > 0) by.merge(group(name(e.getValue())), d, Long::sum);
        }
        boolean first = last.isEmpty();
        last = now;
        if (first) return "";
        List<Map.Entry<String, Long>> l = new ArrayList<>(by.entrySet());
        l.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        StringBuilder sb = new StringBuilder();
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (int i = 0; i < Math.min(top, l.size()); i++) {
            sb.append(i > 0 ? ", " : "").append(l.get(i).getKey()).append(String.format(Locale.US, " %.1f s", l.get(i).getValue() / (double) tickHz));
            listed.add(l.get(i).getKey());
        }
        for (String g : always) {
            if (g == null || !present.contains(g) || !listed.add(g)) continue;
            Long v = by.get(g);
            sb.append(sb.length() > 0 ? ", " : "").append(g).append(String.format(Locale.US, " %.1f s", (v == null ? 0 : v) / (double) tickHz));
        }
        return sb.toString();
    }
}
