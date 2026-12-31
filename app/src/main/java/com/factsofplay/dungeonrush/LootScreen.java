package com.factsofplay.dungeonrush;

import android.content.Context;

import com.factsofplay.dungeonrush.engine.AutoLootParser;
import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.DropModel;
import com.factsofplay.dungeonrush.engine.LootPace;
import com.factsofplay.dungeonrush.engine.LootWatch;
import com.factsofplay.dungeonrush.engine.T;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Auto Loot popup: what the player keeps (and the sub stat Filter switch) goes to the drop model, so the look-ahead
 * knows what can still come to Pick One, and a notice says whether it is the right filter (LootWatch).
 */
final class LootScreen {
    private final ScreenHost host;
    private String logged = "";
    private long loggedAt;

    /**
     * One thread below every other of the app, so a Pick One verdict never waits for it; just above Android's
     * background group, which some phones keep on a single slow core.
     */
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND + android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE);
            r.run();
        }, "loot-advice");
        t.setDaemon(true);
        return t;
    });

    private final LootWatch watch;

    LootScreen(ScreenHost host) {
        this.host = host;
        watch = new LootWatch(new LootWatch.Host() {
            private Context c() { return host.context(); }

            @Override public Build build() { return Store.buildStored(c()) ? Store.load(c()) : null; }

            @Override public DropModel.Settings drops(Build b) { return Store.dropSettings(c(), b); }

            @Override public int forgeLevel() { return Store.forgeLevel(c()); }

            @Override public java.util.Map<Integer, double[]> readOdds() { return DropModel.readRows(Store.forgeOdds(c())); }

            @Override public LootPace pace() { return LootPace.of(Store.historyText(c())); }

            @Override public String savedBasis() { return Store.lootBasis(c()); }

            @Override public void saveBasis(String basis) { Store.saveLootBasis(c(), basis); }

            @Override public void work(Runnable r) { WORK.execute(r); }

            @Override public void later(Runnable r, long ms) { host.runOnWorker(r, ms); }

            @Override public long cpuNanos() { return android.os.Debug.threadCpuTimeNanos(); }

            @Override public void say(T.Msg notice) {
                if (!host.hidden()) host.adviseUser(notice);
            }

            @Override public void log(String line) { host.log(line); }
        });
    }

    /** A frame with the popup on it; r null: not read, with why. */
    void onFrame(AutoLootParser.Result r, String fail) {
        long now = System.currentTimeMillis();
        String sig = r == null ? "fail " + fail : r.describe();
        if (!sig.equals(logged) || now - loggedAt > 60000) {
            logged = sig;
            loggedAt = now;
            host.log(r == null ? "Auto Loot not read: " + fail : "Auto Loot: " + r.describe());
        }
        if (r != null) {
            Store.saveAutoLoot(host.context(), r.keepTiers, r.filterOn, r.exceptional);
            Store.noteReading(host.context(), "loot");
            String odds = Store.saveOdds(host.context(), r.shares);
            if (odds != null) host.log(odds);
        }
        watch.frame(r);
    }

    /** A frame without the popup. */
    void closed() {
        watch.closed();
    }

    /** The service stops. */
    void stop() {
        watch.stop();
    }
}
