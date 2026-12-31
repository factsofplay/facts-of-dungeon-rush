package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.ui.Theme;

import android.graphics.Bitmap;

import com.factsofplay.dungeonrush.engine.BadgeSampler;
import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.EnchantParser;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Enchantment screen: rune level per slot. ML Kit rarely reads the badge digits, so presence and level
 * come from the badge pixels (see EnchantParser); the OCR numbers are used when they are there.
 */
final class EnchantScreen {
    /** The same reading must hold this long: opening / closing animations last a few frames. */
    private static final long STABLE_MS = 900;

    private final ScreenHost host;
    private String candidate = null;
    private long since = 0;
    private Map<Slot, Integer> pending = null;
    private List<String> unread = new ArrayList<>();
    private long noteAt = 0;

    EnchantScreen(ScreenHost host) {
        this.host = host;
    }

    /** Returns true when the frame was the Enchantment screen. */
    boolean onFrame(List<PickParser.Box> boxes, Map<Slot, EnchantParser.Badge> badges) {
        Map<Slot, Integer> ocr = EnchantParser.parse(boxes);
        if (ocr == null) {
            accept(null);
            if (++misses >= 2) hide();
            return false;
        }
        misses = 0;
        List<EnchantParser.Spot> sp = EnchantParser.badgeSpots(boxes);
        if (sp != null && !sp.isEmpty()) spots = sp;
        for (PickParser.Box b : boxes)
            if (PickParser.normalize(b.text).startsWith("merge")) { mergeBox = b; break; }
        unread = EnchantParser.unread(ocr, badges);
        // the tiles' colours (ML Kit misses most "Lvl" labels there); the labels when the pixels were not sampled
        List<Integer> own = badges instanceof EnchantParser.Badges && ((EnchantParser.Badges) badges).owned != null
                ? ((EnchantParser.Badges) badges).owned : EnchantParser.owned(boxes);
        ownedNow = own == null ? new ArrayList<>() : own;
        ownedText = badges instanceof EnchantParser.Badges && ((EnchantParser.Badges) badges).owned != null
                ? Facts.runes(ownedNow, ((EnchantParser.Badges) badges).ownedWhole) : null;
        accept(EnchantParser.combine(ocr, badges));
        return true;
    }

    /** The screen stopped changing: re-check the pending reading (it still has to have held long enough). */
    void onStill() {
        if (candidate != null && pending != null) accept(pending);
    }

    private void accept(Map<Slot, Integer> m) {
        if (m == null || m.isEmpty()) {
            candidate = null;
            pending = null;
            return;
        }
        boolean allEmpty = true;
        for (int v : m.values()) if (v != 0) { allEmpty = false; break; }
        // Every badge gone at once is real (all runes taken off) or a glitch frame: dimmed frames are
        // already dropped (title whiteness), so only ask it to hold still for longer.
        long need = allEmpty ? 2 * STABLE_MS : STABLE_MS;
        String sig = m.toString() + "|" + ownedNow;
        long now = System.currentTimeMillis();
        if (!sig.equals(candidate)) {      // a new reading: wait until it holds still
            candidate = sig;
            since = now;
            pending = m;
            return;
        }
        if (now - since < need) return;
        candidate = null;
        pending = null;
        List<Integer> owned = ownedNow;
        Build build = Store.load(host.context());
        java.util.List<com.factsofplay.dungeonrush.engine.T.Msg> changes = new java.util.ArrayList<>();
        for (Map.Entry<Slot, Integer> e : m.entrySet()) {
            if (e.getValue() != build.rune(e.getKey())) {
                changes.add(com.factsofplay.dungeonrush.engine.T.m("rune.change", com.factsofplay.dungeonrush.engine.T.m("slot." + e.getKey().name()),
                        build.rune(e.getKey()), e.getValue()));
                build.runes.put(e.getKey(), e.getValue());
            }
        }
        if (!unread.isEmpty() && now - noteAt > 15000) {
            noteAt = now;
            host.log("Rune level not read (unknown color): " + String.join(", ", unread) + " · check by hand");
        }
        if (ownedText != null) Store.noteReading(host.context(), "runes", ownedText);
        advise(build, m, owned);
        if (changes.isEmpty()) return;
        Store.save(host.context(), build);
        host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.runes", com.factsofplay.dungeonrush.engine.T.list(changes)));
    }

    // ---- where the runes should go (RuneAdvice, 2026-12-06) ----
    private int misses;
    private volatile List<EnchantParser.Spot> spots;
    /** The layout on screen (its key) and the one being worked out; null when none. */
    private volatile String showingKey, runningKey;
    private final Map<String, com.factsofplay.dungeonrush.engine.RuneAdvice.Result> advice = new java.util.HashMap<>();
    static final int SETS = 3;

    /** The layout to reach and all the runes it was made for (RuneAdvice.pool). */
    private volatile com.factsofplay.dungeonrush.engine.RuneAdvice.Result plan;
    private volatile String planPool;
    /** The Merge All button's label on screen, for its chip. */
    private volatile PickParser.Box mergeBox;

    /** ownedNow for the ME tab, null when it is not from the tiles' colours: the labels alone miss most tiles. */
    private volatile String ownedText;
    /** The owned runes (not on) in the latest frame. */
    private volatile List<Integer> ownedNow = new ArrayList<>();

    private void advise(Build build, Map<Slot, Integer> runes, List<Integer> owned) {
        String key = runes.toString() + "|" + owned + "|" + com.factsofplay.dungeonrush.engine.PvpSim.sig(com.factsofplay.dungeonrush.engine.PvpSim.of(build));
        showingKey = key;
        com.factsofplay.dungeonrush.engine.RuneAdvice.Result r;
        synchronized (advice) { r = advice.get(key); }
        if (r != null) {
            show(r, -1);
            return;
        }
        if (key.equals(runningKey)) return;
        String pool = com.factsofplay.dungeonrush.engine.RuneAdvice.pool(runes, owned);
        com.factsofplay.dungeonrush.engine.RuneAdvice.Result p = plan;
        // the plan stays while the user carries it out (2026-12-06, report 1251: the user did the cloak's chip, the rest went and
        // "already the best" came, as the other steps were worth less than the noise on their own)
        if (p != null && pool.equals(planPool) && com.factsofplay.dungeonrush.engine.RuneAdvice.same(p.best, runes)) {
            com.factsofplay.dungeonrush.engine.RuneAdvice.Result done = p.toward(runes, 0);
            done.planned = false;
            synchronized (advice) { advice.put(key, done); }
            show(done, -1);
            return;
        }
        boolean inPlan = p != null && pool.equals(planPool);
        runningKey = key;
        Map<Slot, Integer> now = new java.util.EnumMap<>(runes);
        Thread t = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                if (inPlan) {
                    double left = (com.factsofplay.dungeonrush.engine.RuneAdvice.win(build, p.best, SETS) - com.factsofplay.dungeonrush.engine.RuneAdvice.win(build, now, SETS)) * 100;
                    com.factsofplay.dungeonrush.engine.RuneAdvice.Result step = p.toward(now, left);
                    synchronized (advice) { advice.put(key, step); }
                    host.log(String.format(java.util.Locale.US, "Runes: on the way to the plan, %+.1f pts left (%.1f s)", left, (System.currentTimeMillis() - t0) / 1000.0));
                    if (key.equals(showingKey)) show(step, -1);
                    return;
                }
                int[] last = {-1};
                com.factsofplay.dungeonrush.engine.RuneAdvice.Result res = com.factsofplay.dungeonrush.engine.RuneAdvice.best(build, now, owned, SETS, (done, total) -> {
                    if (!key.equals(showingKey)) return false;
                    int pct = done * 100 / Math.max(1, total) / 10 * 10;
                    if (pct != last[0] && pct < 100) {
                        last[0] = pct;
                        show(null, pct);
                    }
                    return true;
                });
                if (res == null) return;
                synchronized (advice) { advice.put(key, res); }
                if (res.change()) {
                    plan = res;
                    planPool = pool;
                } else plan = null;
                host.log(res.describe() + String.format(java.util.Locale.US, " (%.1f s)", (System.currentTimeMillis() - t0) / 1000.0));
                if (key.equals(showingKey)) show(res, -1);
            } catch (Throwable e) {
                host.log("Rune advice failed: " + e);
            } finally {
                if (key.equals(runningKey)) runningKey = null;
            }
        }, "rune-advice");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    /**
     * On the game's slots: the rune each one should get, only where it differs (green up, red down); under the grid
     * one chip with the gain and a star, or a tick when the current layout is the best. While working: "… %40".
     */
    private void show(com.factsofplay.dungeonrush.engine.RuneAdvice.Result r, int pct) {
        List<EnchantParser.Spot> sp = spots;
        if (sp == null || sp.isEmpty()) return;
        float dx = 0, maxX = 0, maxY = 0;
        for (EnchantParser.Spot a : sp) {
            maxX = Math.max(maxX, a.x);
            maxY = Math.max(maxY, a.y);
            for (EnchantParser.Spot b : sp)
                if (Math.abs(a.y - b.y) < a.half && b.x > a.x && (dx == 0 || b.x - a.x < dx)) dx = b.x - a.x;
        }
        if (dx <= 0) return;
        OverlayView.Pvp v = new OverlayView.Pvp();
        float right = maxX + 0.76f * dx, cy = maxY + 0.95f * dx;
        if (r == null) {
            v.tags.add(new OverlayView.Tag("… %" + pct, com.factsofplay.dungeonrush.engine.T.t("rune.best"), Theme.TEXT_DIM, right, cy, false));
        } else if (!r.change()) {
            v.tags.add(new OverlayView.Tag("✓", com.factsofplay.dungeonrush.engine.T.t("rune.bestnow"), Theme.UP, right, cy, false));
        } else {
            for (EnchantParser.Spot a : sp) {
                int now = r.now.getOrDefault(a.slot, 0), best = r.best.getOrDefault(a.slot, 0);
                if (now == best) continue;
                v.tags.add(new OverlayView.Tag(best > 0 ? "→ +" + best : "→ 0", null, best > now ? Theme.UP : Theme.DOWN,
                        a.x + 0.76f * dx, a.y + 0.25f * dx, false));
            }
            // reached only with Merge / Dismantle: the steps instead of "best layout" (the game's button names)
            v.tags.add(new OverlayView.Tag(String.format(java.util.Locale.US, "%+.1f", r.gain).replace("-", "−"),
                    r.steps != null ? r.steps : com.factsofplay.dungeonrush.engine.T.t("rune.best"), Theme.UP, right, cy, true));
        }
        // Merge All: a red cross when it would cost (it merges every 3 of a tier not on, for good), a tick when it helps
        PickParser.Box mb = mergeBox;
        if (r != null && mb != null && !Double.isNaN(r.mergeAll) && Math.abs(r.mergeAll) >= com.factsofplay.dungeonrush.engine.RuneAdvice.MIN_GAIN) {
            boolean good = r.mergeAll > 0;
            v.tags.add(new OverlayView.Tag((good ? "✓ " : "✗ ") + String.format(java.util.Locale.US, "%+.1f", r.mergeAll).replace("-", "−"), null,
                    good ? Theme.UP : Theme.DOWN, mb.r + 1.3f * (mb.b - mb.t), mb.t - 1.5f * (mb.b - mb.t), false));
        }
        drawn = true;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showRunes(v); });
    }

    /** A frame another screen took. */
    void miss() {
        if (++misses >= 2) hide();
    }

    private volatile boolean drawn;

    void hide() {
        misses = 0;
        showingKey = null;
        if (!drawn) return;
        drawn = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearRunes(); });
    }

    /** Pixel part, run on the OCR callback while the bitmap is still alive (see BadgeSampler). */
    static Map<Slot, EnchantParser.Badge> badges(String allText, List<PickParser.Box> boxes, Bitmap bmp) {
        try {
            return BadgeSampler.sample(allText, boxes, new BadgeSampler.Pixels() {
                @Override public int width() { return bmp.getWidth(); }
                @Override public int height() { return bmp.getHeight(); }
                @Override public int rgb(int x, int y) { return bmp.getPixel(x, y) & 0xFFFFFF; }
            });
        } catch (Exception e) {
            return null;
        }
    }
}
