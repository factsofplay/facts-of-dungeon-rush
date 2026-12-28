package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.DetailParser;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.PickParser;

import android.graphics.Color;

import com.factsofplay.dungeonrush.ui.Theme;

import java.util.List;

/** Item detail screens (Wings, Cloak...): keeps equipped items that never appear in Pick One in sync. */
final class DetailScreen {
    private final ScreenHost host;
    private String candidate = null, lastSig = null;
    private int misses = 0;
    private long lastFailAt = 0;
    private DetailParser.Detail pending = null;

    DetailScreen(ScreenHost host) {
        this.host = host;
    }

    private String fontFixLogged = "";

    /** Returns true when the frame was a detail screen. */
    boolean onFrame(List<PickParser.Box> boxes) {
        DetailParser.Detail d = DetailParser.parse(boxes);
        String fix = DetailParser.lastFontFix;
        if (d != null && !fix.isEmpty() && !fix.equals(fontFixLogged)) {
            fontFixLogged = fix;
            host.log("Equipment popup: the font corrected the OCR reading of " + d.item.name + ": " + fix);
        }
        if (d == null && DetailParser.looksLikeDetail(boxes) && !DetailParser.lastFailure.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now - lastFailAt > 15000) {
                lastFailAt = now;
                host.log("Equipment screen not read: " + DetailParser.lastFailure);
            }
        }
        accept(d);
        return d != null;
    }

    /** Cloaks screen: the advice for each cloak looked at, by its reading and the build it was worked out for. */
    private final java.util.Map<String, com.factsofplay.dungeonrush.engine.CapeAdvice.Result> advice = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * A cloak that is not equipped (its popup's button says "Equip"): simulated against the equipped one, now, at the
     * equipped one's level, and the level it needs (CapeAdvice). Shown in a panel under the popup until it closes.
     */
    private void advise(DetailParser.Detail d) {
        Build build = Store.load(host.context());
        Item cur = build.items.get(com.factsofplay.dungeonrush.engine.Slot.CLOAK);
        // cloaks that differ only in lines that change nothing for the user's build share one result (CapeAdvice.effective)
        Item cand = com.factsofplay.dungeonrush.engine.CapeAdvice.effective(build, d.item);
        String key = cand.describe() + "|" + cand.rarity + "|" + cand.level + "|" + com.factsofplay.dungeonrush.engine.PvpSim.sig(com.factsofplay.dungeonrush.engine.PvpSim.of(build));
        float top = d.buttonsBottom + 24, bottom = top + Math.max(240, (d.buttonsBottom - d.top) * 0.55f);
        com.factsofplay.dungeonrush.engine.CapeAdvice.Result res = advice.get(key);
        if (res == null && (cur == null || cur.level <= 0)) {
            show(new String[]{com.factsofplay.dungeonrush.engine.T.t("cape.title"), com.factsofplay.dungeonrush.engine.T.t("cape.nocur"), null, null}, top, bottom, Theme.TEXT_DIM);
            return;
        }
        showing = key;
        if (res == null || !Double.isNaN(res.winSwitch) && res.outlook == null && !res.dominated) {
            // worked out on its own thread (the frames keep coming); until then only "calculating" and a percent
            String working = com.factsofplay.dungeonrush.engine.T.t("cape.working"), vs = com.factsofplay.dungeonrush.engine.T.t("cape.vs", d.item.name + " Lvl " + d.item.level, cur.name + " Lvl " + cur.level);
            show(new String[]{working, vs, null, null}, top, bottom, Theme.TEXT_DIM);
            if (!key.equals(outlookKey)) {
                if (res == null) host.tip("cape");
                outlook(key, build, cand, cur, top, bottom, working, vs);
            }
            return;
        }
        verdict(res, top, bottom);
    }

    /** The pill (burn known) or the panel. */
    private void verdict(com.factsofplay.dungeonrush.engine.CapeAdvice.Result res, float top, float bottom) {
        com.factsofplay.dungeonrush.engine.T.Msg[] msgs = com.factsofplay.dungeonrush.engine.CapeAdvice.lines(res);
        String[] lines = new String[msgs.length];
        for (int i = 0; i < msgs.length; i++) lines[i] = msgs[i] == null ? null : msgs[i].loc();
        if (!Double.isNaN(res.winSwitch)) {
            // one pill: the verdict and what the switch changes, as a coloured badge (2026-11-28, the user's pick "D")
            OverlayView.Pvp p = new OverlayView.Pvp();
            p.title = lines[0];
            p.titleColor = res.switchTo ? Theme.UP : Color.rgb(91, 184, 255);
            p.capeSwitch = res.switchTo;
            p.capeTie = res.tie;
            p.capeClear = res.outlook != null && res.outlook.clear();
            p.capeDiff = com.factsofplay.dungeonrush.engine.CapeAdvice.shownDiff(res);
            p.top = top;
            p.bottom = bottom;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showCape(p); });
            return;
        }
        show(lines, top, bottom, com.factsofplay.dungeonrush.engine.CapeAdvice.go(res) ? Theme.GREEN : Color.rgb(91, 184, 255));
    }

    /** The cloak popup on screen (its advice key); null when closed. The outlook stops when it changes. */
    private volatile String showing = null, outlookKey = null;
    // 2026-12-06 (report 1359, Knight Cloak with Attack Speed vs the maintainer's Orange): 3 opponent sets stopped after 4 runs at
    // +2.59, 10 sets after 35 at +0.86 (20 sets x 200 runs: +0.88). The sets are a sample too: each run its own one.
    static final int OUTLOOK_RUNS = 40, OUTLOOK_SETS = 10;

    /**
     * CapeOutlook on its own threads (2026-12-04 desktop, one core: 6.8 s for 40 runs; 2.7 s once a clear result stops
     * after 12 runs and "now" is worked out once per opponent set; the runs share the phone's cores): the popup
     * shows "calculating" with a percent, then the pill. Everything it found goes to the log.
     */
    private void outlook(String key, Build build, Item cand, Item cur,
                         float top, float bottom, String working, String vs) {
        outlookKey = key;
        Thread t = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                com.factsofplay.dungeonrush.engine.CapeAdvice.Result res = advice.get(key);
                if (res == null) {
                    res = com.factsofplay.dungeonrush.engine.CapeAdvice.compareCore(build, cand);
                    if (Double.isNaN(res.winSwitch)) {
                        // no burn to compare: the panel shows the level it needs, worked out now
                        com.factsofplay.dungeonrush.engine.CapeAdvice.extras(build, cand, res);
                        advice.put(key, res);
                        logComparison(res, t0);
                        if (key.equals(showing)) verdict(res, top, bottom);
                        return;
                    }
                    advice.put(key, res);
                }
                if (!key.equals(showing)) return;
                long t1 = System.currentTimeMillis();
                Item sw = com.factsofplay.dungeonrush.engine.CapeAdvice.atLevel(cand, res.candAfter), kp = com.factsofplay.dungeonrush.engine.CapeAdvice.atLevel(cur, res.curAfter);
                if (com.factsofplay.dungeonrush.engine.CapeAdvice.dominated(sw, kp)) {
                    // no line better than the equipped one's after the burn: nothing to simulate over the items to come
                    com.factsofplay.dungeonrush.engine.CapeAdvice.stayDominated(res);
                    if (key.equals(showing)) verdict(res, top, bottom);
                    long shown = System.currentTimeMillis();
                    if (!res.extrasDone) com.factsofplay.dungeonrush.engine.CapeAdvice.extras(build, cand, res);
                    logComparison(res, t0);
                    host.log(String.format(java.util.Locale.US, "Cape outlook skipped (%s Lvl %d vs %s Lvl %d, pill after %.1f s): no line of it is better than the equipped one's (%s vs %s) -> stay",
                            res.candName, res.candAfter, res.curName, res.curAfter, (shown - t0) / 1000.0, sw.describe(), kp.describe()));
                    return;
                }
                com.factsofplay.dungeonrush.engine.DropModel.Settings ds = Store.dropSettings(host.context(), build);
                int[] last = {-1};
                com.factsofplay.dungeonrush.engine.CapeOutlook.Result o = com.factsofplay.dungeonrush.engine.CapeOutlook.run(build, sw, kp, ds, OUTLOOK_RUNS, OUTLOOK_SETS, (done, total) -> {
                    if (!key.equals(showing)) return false;
                    int pct = done * 100 / total / 10 * 10;
                    if (pct != last[0] && pct < 100) {
                        last[0] = pct;
                        show(new String[]{working + " %" + pct, vs, null, null}, top, bottom, Theme.TEXT_DIM);
                    }
                    return true;
                });
                if (o == null) {
                    host.log("Cape outlook stopped: the cloak popup closed");
                    return;
                }
                com.factsofplay.dungeonrush.engine.CapeAdvice.decide(res, o, cand, cur);
                if (key.equals(showing)) verdict(res, top, bottom);
                long shown = System.currentTimeMillis();
                // after the pill: the log's numbers (the level it needs, both at one level)
                if (!res.extrasDone) com.factsofplay.dungeonrush.engine.CapeAdvice.extras(build, cand, res);
                logComparison(res, t0);
                host.log(String.format(java.util.Locale.US, "Cape outlook (%s Lvl %d vs %s Lvl %d, %.1f s; pill after %.1f s): %s -> %s",
                        res.candName, res.candAfter, res.curName, res.curAfter, (shown - t1) / 1000.0, (shown - t0) / 1000.0,
                        o.describe(), res.tie ? "even" : res.switchTo ? "switch" : "stay"));
            } catch (Throwable e) {
                host.log("Cape outlook failed: " + e);
            } finally {
                if (key.equals(outlookKey)) outlookKey = null;
            }
        }, "cape-outlook");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    private void logComparison(com.factsofplay.dungeonrush.engine.CapeAdvice.Result res, long t0) {
        com.factsofplay.dungeonrush.engine.T.Msg[] l = com.factsofplay.dungeonrush.engine.CapeAdvice.lines(res);
        host.log("Cape comparison: " + l[0].en() + " | " + l[1].en() + " | " + l[2].en() + " | " + (l[3] == null ? "" : l[3].en()));
    }

    private void show(String[] lines, float top, float bottom, int color) {
        OverlayView.Pvp p = new OverlayView.Pvp();
        p.title = lines[0];
        if (lines.length > 4) {
            p.line1 = lines[4];   // the burn both ways under the verdict (the rest is in the log)
            p.line2 = lines.length > 5 ? lines[5] : null;
        } else {
            p.line1 = lines[1];
            p.line2 = lines[2];
            p.line3 = lines[3];
        }
        p.titleColor = color;
        p.top = top;
        p.bottom = bottom;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showCape(p); });
    }

    /** Popup closed or the game left the front: the cloak panel goes. */
    void hide() {
        showing = null;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearCape(); });
    }

    /** The screen stopped changing: a reading seen once is final. */
    void onStill() {
        if (candidate != null && pending != null) accept(pending);
    }

    /** The player was told in this opening that the item was not read completely. */
    private boolean toldPartly;

    private void accept(DetailParser.Detail d) {
        if (d == null) {
            candidate = null;
            pending = null;
            // closed (two empty frames, one bad frame is not enough): the next opening is read and confirmed again
            if (++misses >= 2) {
                lastSig = null;
                toldPartly = false;
                hide();
            }
            return;
        }
        misses = 0;
        String sig = d.sig();
        if (sig.equals(lastSig)) return;
        if (!sig.equals(candidate)) {      // same 2-frame / still-screen rule as Pick One
            candidate = sig;
            pending = d;
            if (d.slot == com.factsofplay.dungeonrush.engine.Slot.CLOAK && !d.equipped) prewarmCape();
            return;
        }
        candidate = null;
        pending = null;
        lastSig = sig;
        if (!d.equipped) {
            advise(d);
            return;
        }
        hide();
        Build build = Store.load(host.context());
        String lost = DetailParser.lost(build, d);
        if (lost != null) {
            host.log(d.slot + " not stored, not read: " + lost + " · " + sig);
            Store.refusedItem(host.context(), d.slot, "Wings / Cloaks screen", d.item, lost);
            if (!toldPartly) host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.item.partly"));
            toldPartly = true;
            return;
        }
        // Wings / cloak detail screens show raw values (no rune), like Pick One cards: store them as they are.
        Item before = build.items.get(d.slot);
        if (!DetailParser.apply(build, d)) {
            host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.item.same", com.factsofplay.dungeonrush.engine.T.m("slot." + d.slot.name()),
                    d.item.name + (d.item.level > 0 ? " Lvl " + d.item.level : "")));
            return;
        }
        com.factsofplay.dungeonrush.engine.GearWait ended = Store.saveItem(host.context(), build, d.slot, before, "Wings / Cloaks screen");
        if (d.slot == com.factsofplay.dungeonrush.engine.Slot.CLOAK) prewarmCape();
        if (!host.waitEnded(ended)) host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.item", com.factsofplay.dungeonrush.engine.T.m("slot." + d.slot.name()),
                d.item.name + (d.item.level > 0 ? " Lvl " + d.item.level : "")));
    }

    /** The build and equipped cloak the equipped side was last prewarmed for. */
    private volatile String prewarmed = null;

    /**
     * The equipped cloak's side of the outlook, worked out as soon as a cloak popup shows (CapeOutlook.prewarm), for
     * the burn of a Lvl 1 cloak of its rarity (most cloaks looked at; their burn leaves it at the same level).
     */
    private void prewarmCape() {
        Build build = Store.load(host.context());
        Item cur = build.items.get(com.factsofplay.dungeonrush.engine.Slot.CLOAK);
        Item kp = com.factsofplay.dungeonrush.engine.CapeAdvice.likelyKeep(cur);
        if (kp == null) return;
        String key = com.factsofplay.dungeonrush.engine.PvpSim.sig(com.factsofplay.dungeonrush.engine.PvpSim.of(build)) + "|" + kp.describe() + "|" + kp.level;
        if (key.equals(prewarmed)) return;
        prewarmed = key;
        Thread t = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                com.factsofplay.dungeonrush.engine.CapeOutlook.prewarm(build, kp, Store.dropSettings(host.context(), build), OUTLOOK_SETS);
                host.log(String.format(java.util.Locale.US, "Cape outlook: equipped side ready (%s Lvl %d, %.1f s)",
                        kp.name, kp.level, (System.currentTimeMillis() - t0) / 1000.0));
            } catch (Exception e) {
                prewarmed = null;
                host.log("Cape outlook prewarm failed: " + e);
            }
        }, "cape-prewarm");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
