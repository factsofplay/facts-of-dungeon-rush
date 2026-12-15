package com.factsofplay.dungeonrush;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Writes to the log how the app's earlier runs ended, as Android recorded it (Android 11+): a crash in native code
 * (the OCR libraries), a Java crash, the system killing it for memory, ... An app killed that way writes nothing
 * itself, so without this a report only shows the run stopping. Android's record of a native crash (onnxruntime runs
 * the text reader in native code) is kept and shared with the report.
 */
final class ExitLog {
    private static final String PREFS = "exitlog";
    private static final String KEY = "lastLogged";

    private ExitLog() {
    }

    /** Logs the ends not logged yet (oldest first), at most 5. */
    static void logNew(Context c) {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            logNew30(c);
        } catch (Throwable t) {
            Store.log(c, "Exit reasons not readable: " + t.getClass().getSimpleName());
        }
    }

    @android.annotation.TargetApi(30)
    private static void logNew30(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        List<ApplicationExitInfo> all = am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 10);
        if (all == null || all.isEmpty()) return;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long last = p.getLong(KEY, 0);
        List<ApplicationExitInfo> fresh = new ArrayList<>();
        for (ApplicationExitInfo e : all) if (e.getTimestamp() > last) fresh.add(e);
        if (fresh.isEmpty()) return;
        Collections.reverse(fresh);   // Android lists the newest first
        SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.US);
        long newest = last;
        for (ApplicationExitInfo e : fresh) {
            newest = Math.max(newest, e.getTimestamp());
            String d = e.getDescription();
            String trace = saveTrace(c, e);
            String why = null;
            if (trace != null && trace.endsWith(".tombstone.pb")) {
                try {
                    why = com.factsofplay.dungeonrush.engine.Tombstone.summary(java.nio.file.Files.readAllBytes(
                            new java.io.File(dir(c), trace).toPath()), 3);
                } catch (Throwable ignored) {
                }
            }
            Store.log(c, "Earlier run ended at " + f.format(new Date(e.getTimestamp())) + ": " + reason(e.getReason())
                    + (d == null || d.isEmpty() ? "" : " (" + d + ")")
                    + " · process " + e.getProcessName()
                    + (why == null ? "" : " · " + why)
                    + " · memory " + e.getPss() / 1024 + " MB PSS, " + e.getRss() / 1024 + " MB RSS"
                    + " · status " + e.getStatus()
                    + (trace == null ? "" : " · trace saved as " + trace));
        }
        p.edit().putLong(KEY, newest).apply();
    }

    /**
     * For a native crash (Android 12+: the tombstone, protobuf) or an ANR (the threads' stacks, text): the record
     * Android kept, into the traces folder so the report carries it. Returns its name, null when none.
     */
    @android.annotation.TargetApi(30)
    private static String saveTrace(Context c, ApplicationExitInfo e) {
        int r = e.getReason();
        if (r != 5 && r != 6) return null;
        if (r == 5 && Build.VERSION.SDK_INT < 31) return null;
        String name = "exit_" + e.getTimestamp() + (r == 5 ? ".tombstone.pb" : ".anr.txt");
        try (java.io.InputStream in = e.getTraceInputStream()) {
            if (in == null) return null;
            java.io.File out = new java.io.File(dir(c), name);
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < (4 << 20)) {
                    o.write(buf, 0, n);
                    total += n;
                }
            }
            // the traces folder keeps 3 days; the bug report's journal keeps it for 7
            Store.journal(c).copy("crash", name, out, null);
            return name;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Where the crash records are kept: the newest MAX_TRACES of the last KEEP_MS. */
    static java.io.File dir(Context c) {
        java.io.File d = new java.io.File(c.getFilesDir(), "traces");
        d.mkdirs();
        java.io.File[] fs = d.listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            long now = System.currentTimeMillis();
            for (int i = 0; i < fs.length; i++) if (i >= MAX_TRACES || now - fs[i].lastModified() > KEEP_MS) fs[i].delete();
        }
        return d;
    }

    /**
     * A tombstone is 0.4 to 0.6 MB (gzip: about 0.1 MB): the report carries the 3 newest of the last 3 days, a crash
     * is shared the day it happens. v241: in the report itself (one file); the 7 of 2026-12-10 rode along in every
     * traces zip since.
     */
    static final int MAX_TRACES = 3;
    static final long KEEP_MS = 3L * 24 * 3600 * 1000;

    /** The crash records for the report: name, time, size, the file gzipped as base64. */
    static org.json.JSONArray json(Context c) {
        org.json.JSONArray out = new org.json.JSONArray();
        java.io.File[] fs = dir(c).listFiles(java.io.File::isFile);
        if (fs == null) return out;
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (java.io.File f : fs) {
            try {
                byte[] raw = java.nio.file.Files.readAllBytes(f.toPath());
                java.io.ByteArrayOutputStream z = new java.io.ByteArrayOutputStream();
                try (java.util.zip.GZIPOutputStream g = new java.util.zip.GZIPOutputStream(z)) {
                    g.write(raw);
                }
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("file", f.getName());
                o.put("time", new java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.US).format(new java.util.Date(f.lastModified())));
                o.put("bytes", raw.length);
                o.put("gzipBase64", java.util.Base64.getEncoder().encodeToString(z.toByteArray()));
                out.put(o);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /**
     * The OCR comparison of the test builds (v214 to v234) kept its frames, readings and log in files/ocrbench:
     * gone with v235, its files are deleted (crash records in it are moved to the traces folder first).
     */
    static void dropBenchFiles(Context c) {
        java.io.File old = new java.io.File(c.getFilesDir(), "ocrbench");
        java.io.File[] fs = old.listFiles();
        if (fs == null) return;
        for (java.io.File f : fs) {
            if (f.isFile() && f.getName().startsWith("exit_")) f.renameTo(new java.io.File(dir(c), f.getName()));
            else deleteAll(f);
        }
        old.delete();
    }

    private static void deleteAll(java.io.File f) {
        java.io.File[] in = f.listFiles();
        if (in != null) for (java.io.File x : in) deleteAll(x);
        f.delete();
    }

    /** ApplicationExitInfo's REASON_ values by name (numbers, so older SDK stubs need none of the newer fields). */
    static String reason(int r) {
        switch (r) {
            case 1: return "exited itself";
            case 2: return "killed by a signal";
            case 3: return "killed by the system for low memory";
            case 4: return "crashed (Java)";
            case 5: return "crashed in native code";
            case 6: return "not responding (ANR)";
            case 7: return "failed to start";
            case 8: return "killed for a permission change";
            case 9: return "killed for using too much of a resource";
            case 10: return "stopped by the user";
            case 11: return "stopped by the user (force stop)";
            case 12: return "a process it depends on died";
            case 13: return "killed by the system (other)";
            case 14: return "frozen";
            case 15: return "killed for a package state change";
            case 16: return "app updated";
            default: return "unknown (" + r + ")";
        }
    }
}
