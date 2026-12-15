package com.factsofplay.dungeonrush;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;

/**
 * Knows which app is in front, via Usage Access. Used to show the overlay only while the game
 * is on screen: frame timing cannot tell "game paused on Pick One" from "user left the game".
 */
public final class ForegroundTracker {
    public static final String DEFAULT_GAME = "com.lavalabs.dungeonrush";
    private static final String PREFS = "factsofplay";

    private final Context ctx;
    private final UsageStatsManager usm;
    private long lastQuery = 0;
    private String foreground = null;
    private long lastChangeAt = 0;

    /** Time of the last foreground switch we know about (0 = none). */
    public long lastChangeAt() {
        return lastChangeAt;
    }

    public ForegroundTracker(Context c) {
        ctx = c;
        usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
    }

    public static boolean hasAccess(Context c) {
        try {
            AppOpsManager aom = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = Build.VERSION.SDK_INT >= 29
                    ? aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                    : aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Package currently in front, or null if unknown. */
    public String current() {
        if (usm == null) return null;
        long now = System.currentTimeMillis();
        long from = lastQuery == 0 ? now - 60 * 60 * 1000L : lastQuery - 2000;
        try {
            UsageEvents ev = usm.queryEvents(from, now);
            UsageEvents.Event e = new UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    foreground = e.getPackageName();
                    lastChangeAt = e.getTimeStamp();
                }
            }
            lastQuery = now;
        } catch (Exception ignored) {
        }
        return foreground;
    }

    public String gamePackage() {
        return DEFAULT_GAME; // a learned value could be wrong (ad / launcher in front); fresh Pick One frames cover the rest
    }

    /** Called when a Pick One screen is confirmed: whatever is in front is the game. */
    public void learnGame() {
        String fg = current();
        if (fg == null || fg.equals(ctx.getPackageName())) return;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("gamePkg", fg).apply();
    }

    /** true = the game is in front (or we cannot tell). */
    public String foregroundForLog() {
        return foreground == null ? "?" : foreground;
    }

    public boolean gameVisible() {
        if (!hasAccess(ctx)) return true;
        String fg = current();
        if (fg == null) return true;
        return fg.equals(gamePackage());
    }
}
