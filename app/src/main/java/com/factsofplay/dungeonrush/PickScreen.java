package com.factsofplay.dungeonrush;


import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.Evaluator;
import com.factsofplay.dungeonrush.engine.GearWait;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.ItemMath;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.StoredItem;

import java.util.List;

/**
 * Pick One screen: read both cards, compare, draw the verdict, optionally tap Choose, and keep the
 * stored equipment in sync (the Equipped card is the truth for its slot).
 */
final class PickScreen {
    /** Results this far off are almost certainly a misread; never act on them. */
    private static final double MAX_SANE_RATIO = 2.5;
    /**
     * Auto-pick waits this long before its tap (the same Pick One must still be on screen). Was 1200 ms so the verdict
     * could be seen; 2026-12-07, the user: "Pick Ones take me too much time" (and the overlay shows the verdict after).
     */
    private static final long AUTO_DELAY_MS = 350;
    /** After an auto tap the game may ask "giving up a higher rarity, sell anyway?": confirm only within this window. */
    private static final long CONFIRM_WINDOW_MS = 5000;

    private final ScreenHost host;

    // the verdict on screen (re-shown when the game comes back to the front)
    private PickParser.Pick shownPick;
    private Evaluator.Result shownResult;
    private String shownMsg;
    private volatile boolean overlayShown = false;

    // the last evaluated Pick One
    private String lastSignature = null;
    private Slot lastSlot = null;
    private Item lastRight = null;
    private Evaluator.Pick lastVerdict = null;
    private int missFrames = 0;
    // A pick must read identically in 2 consecutive frames before we trust it (filters fade animations).
    private String candidate = null;
    private PickParser.Pick pending = null;
    private String tappedSig = null;
    private volatile long autoTapAt = 0;

    private String lastUnparsed = null;
    /** Last drop model settings written to the log (forge level, filter...). */
    private String lastModel = null;
    private long lastUnparsedAt = 0;

    PickScreen(ScreenHost host) {
        this.host = host;
    }

    /** This frame's card pixels (PickFont), or null. */
    private com.factsofplay.dungeonrush.engine.BadgeSampler.Pixels cards;
    private String lastFontNote;

    void setCards(com.factsofplay.dungeonrush.engine.BadgeSampler.Pixels px) {
        cards = px;
    }

    private String fontRaw;
    private Item fontLeft, fontRight;

    private static Item snapshot(Item it) {
        Item c = Item.of(it.name, it.flatDamage, it.flatHealth);
        c.pct.putAll(it.pct);
        c.unreadable = it.unreadable;
        c.lack = it.lack;
        return c;
    }

    private static void copyStats(Item from, Item to) {
        to.flatDamage = from.flatDamage;
        to.flatHealth = from.flatHealth;
        to.pct.clear();
        to.pct.putAll(from.pct);
        to.unreadable = from.unreadable;
        to.lack = from.lack;
    }

    /** Returns true when the frame held a Pick One (the other screens are not looked at then). */
    boolean onFrame(List<PickParser.Box> boxes) {
        PickParser.Pick pick = PickParser.parse(boxes);
        if (pick != null && cards != null) {
            // the cards read again with the game's font: wrong values corrected, lost lines put back. The same ML Kit
            // reading as the last frame gets the same correction (the font reading takes a while on the phone).
            String raw = pick.left.describe() + "|" + pick.left.unreadable + "||" + pick.right.describe() + "|" + pick.right.unreadable;
            try {
                if (raw.equals(fontRaw) && fontLeft != null) {
                    copyStats(fontLeft, pick.left);
                    copyStats(fontRight, pick.right);
                    pick.judge();
                } else {
                    long f0 = android.os.SystemClock.uptimeMillis();
                    List<String> notes = com.factsofplay.dungeonrush.engine.PickFont.apply(pick, cards);
                    fontMs += android.os.SystemClock.uptimeMillis() - f0;
                    String n = String.join(" · ", notes);
                    if (!notes.isEmpty() && !n.equals(lastFontNote)) host.log("Pick One " + n);
                    lastFontNote = n;
                    fontRaw = raw;
                    fontLeft = snapshot(pick.left);
                    fontRight = snapshot(pick.right);
                }
            } catch (RuntimeException ignored) {
            }
            PickParser.checkPixels(pick, cards);
        }
        cards = null;
        if (pick != null) completeEquipped(pick);
        if (pick != null) {
            host.pickFrameSeen();
        } else if (looksLikePickScreen(boxes) && !isDialog(boxes) && !singleCard(boxes)) {
            // Same kind of failure (side + reason, ignoring the noisy text) at most every 20 s
            String sig = PickParser.lastFailure.replaceAll("text=[^\\]]*", "");
            long now = System.currentTimeMillis();
            if (!sig.equals(lastUnparsed) || now - lastUnparsedAt > 20000) {
                lastUnparsed = sig;
                lastUnparsedAt = now;
                host.log("Cards not read: " + PickParser.lastFailure);
            }
        }
        accept(pick, false);
        return pick != null;
    }

    private String lastCompleted;
    /** The last left card compared with the stored items (its reading and the build), and what to put in its place. */
    private String comparedCard, comparedBuild;
    private Item comparedAs;

    /** The stored item with a line not read is no new item: its verdict is made with the stored lines (StoredItem). */
    private void completeEquipped(PickParser.Pick pick) {
        // the same reading against the same build gives the same: the build is parsed only for a new one
        String card = pick.left.rarity + "|" + pick.left.level + "|" + pick.left.unreadable + "|" + pick.left.describe(), raw = Store.rawBuild(host.context());
        if (card.equals(comparedCard) && raw.equals(comparedBuild)) {
            if (comparedAs != null) {
                copyStats(comparedAs, pick.left);
                pick.leftCompleted();
            }
            return;
        }
        Item read = pick.left.copy();
        Build build = Store.load(host.context());
        String lost = StoredItem.complete(build, pick);
        comparedCard = card;
        comparedBuild = raw;
        comparedAs = lost == null ? null : snapshot(pick.left);
        if (lost == null) return;
        String key = read.describe() + "|" + lost;
        if (key.equals(lastCompleted)) return;
        lastCompleted = key;
        host.log("Equipped card not read completely, the stored item is used: " + lost + " · " + read.raw);
        Slot slot = build.findSlot(pick.left, pick.right);
        if (slot != null) Store.refusedItem(host.context(), slot, "Pick One, Equipped card", read, lost);
    }

    /** The screen stopped changing (Android sends no frames then): a reading seen once is final. */
    void onStill() {
        if (candidate != null && pending != null) accept(pending, true);
    }

    /** A line of this Pick One is unreadable so far: the next frames may read it (SUSPECT_GRACE_MS). */
    boolean wantsFrames() {
        return pending != null && pending.suspect;
    }

    void hide() {
        overlayShown = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clear("the game left the front"); });
    }

    void reshow() {
        if (shownPick == null) return;
        overlayShown = true;
        PickParser.Pick p = shownPick;
        Evaluator.Result r = shownResult;
        String m = shownMsg;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().show(p, r, m); });
    }

    /**
     * A line that did not read cleanly is usually a frame of the cards' entry animation ('+' read as '*' or '•',
     * '%' as 'l'): the next frames read it fine (2026-11-13: all 6 SUSPECT reads had a clean read 2-3 s later).
     * So it only shows "reading" for a while; it becomes "no advice" (and a report entry) when the screen has
     * stopped changing or it stays unreadable this long.
     */
    static final long SUSPECT_GRACE_MS = 2500;
    private long suspectSince = 0;
    /** When this Pick One was first read (for the log's timing). */
    private long firstSeen = android.os.SystemClock.uptimeMillis();
    /** Time spent reading this Pick One's cards with the game's font (PickFont), over its frames. */
    private long fontMs;
    /** How the frame of this Pick One's first sighting was read (ScreenHost.pickRead). */
    private String firstRead = "";

    /**
     * For the journal's pick record: how the first sighting's frame and the frame of the verdict were read
     * ("first cards; verdict left known, a read frame"); see PickOneRead.readClass.
     */
    private String readHow() {
        return "first " + firstRead + "; verdict " + host.pickRead() + ", " + host.handedFrom();
    }

    /** Overlay message (a T key) while a frame is still being read (OverlayView shows "READING…"). */
    static final String READING = "pick.msg.reading";

    /** pick == null means "no Pick One on screen". */
    private void accept(PickParser.Pick pick, boolean still) {
        if (pick == null) suspectSince = 0;
        if (pick == null) {
            candidate = null;
            pending = null;
            missFrames++;
            if (missFrames == 1) clearOverlay();   // Choose pressed / screen changed: drop the old verdict now
            if (missFrames >= 2) {
                commitAssumedChoice();
                shownPick = null;
                shownResult = null;
                shownMsg = null;
                host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clear("2 frames without a Pick One"); });
            }
            return;
        }
        missFrames = 0;

        String sig = pick.left.describe() + "||" + pick.right.describe();
        // the second reading of a Pick One from a read frame: what it catches (the log)
        if (candidate != null && !still && !sig.equals(lastSignature) && CaptureService.READ_FRAME.equals(host.handedFrom()))
            host.pickSecondReading(!sig.equals(candidate));
        if (sig.equals(lastSignature)) {                 // already evaluated
            if (!overlayShown && shownPick != null) display(shownPick, shownResult, shownMsg); // one bad frame cleared it
            return;
        }
        if (!sig.equals(candidate)) {                    // first sighting: wait for a 2nd frame or a still screen
            clearOverlay();                              // a new Pick One: never leave the previous verdict up
            if (!sig.equals(candidate) && pending == null) {
                firstSeen = android.os.SystemClock.uptimeMillis();
                fontMs = 0;
                firstRead = host.pickRead();
                host.pickSeen();
            }
            candidate = sig;
            pending = pick;
            host.lookSoon();
            if (!pick.suspect) prepare(pick, sig);
            return;
        }
        candidate = null;
        pending = null;
        if (lastSignature != null) commitAssumedChoice();

        Build build = Store.load(host.context());
        Slot slot = build.findSlot(pick.left, pick.right);
        if (slot == null) {
            host.log("Slot not recognized: " + pick.left.name + " / " + pick.right.name);
            display(pick, null, "pick.msg.noslot");
            return;
        }
        // exact item values (game formula) instead of the screen's 3 significant digits
        ItemMath.refine(slot, pick.left);
        ItemMath.refine(slot, pick.right);
        if (pick.suspect) {
            long now = System.currentTimeMillis();
            if (suspectSince == 0) suspectSince = now;
            if (!still && now - suspectSince < SUSPECT_GRACE_MS) {
                display(pick, null, READING);   // no verdict yet; the next frames decide
                candidate = sig;                // a still screen (onStill) makes this reading final
                pending = pick;
                return;
            }
            suspectSince = 0;
            host.log("Unreadable line: " + Labels.slotName(slot) + side(" · left: ", pick.left) + side(" · right: ", pick.right)
                    + (pick.lastRowLost ? " · the last row of one of the cards was not read" : ""));
            if (pick.left.unreadable > 0) Store.refusedItem(host.context(), slot, "Pick One, Equipped card", pick.left, pick.left.lack);
            reject(pick, slot, sig, "SUSPECT", null, "pick.msg.suspect");
            return;
        }
        if (slot == Slot.WEAPON && build.explicitFocus() && build.focus.equals(pick.right.weaponKind())) {
            Store.addFocusWeaponSeen(host.context());
            if (!build.focus.equals(pick.left.weaponKind()))
                host.log("Focus weapon found: " + pick.right.name);
        }
        suspectSince = 0;
        Verdict v = null;
        Prepared pr = prepared;
        prepared = null;
        if (pr != null && pr.sig.equals(sig)) {
            try {
                Verdict pv = pr.verdict.get();
                // made with the build of now (a Pick One committed in between changes it)
                if (pv != null && pv.key.equals(buildKey()) && pv.slot == slot) v = pv;
            } catch (Exception ignored) {
            }
        }
        if (v == null) v = evaluate(build, slot, pick.left, pick.right, buildKey());
        if (!v.model.equals(lastModel)) {
            lastModel = v.model;
            host.log("Drop model: " + v.model);
        }
        Evaluator.Result r = v.r;
        long poolMs = v.poolMs, evalMs = v.evalMs;
        // the next Pick One's opponent sets, for the build that will be on (made while the chest opens)
        Build next = build.copy();
        next.items.put(slot, r.pick == Evaluator.Pick.RIGHT ? pick.right : pick.left);
        Evaluator.prewarm(next);
        if (r.note == null && r.plan == null && (r.analyticScore > MAX_SANE_RATIO || r.analyticScore < 1 / MAX_SANE_RATIO)) {
            host.log("Suspicious result ignored: " + Labels.slotName(slot));
            reject(pick, slot, sig, "INSANE", r, "pick.msg.insane");
            return;
        }
        // The equipped card is the truth for this slot: keep our state in sync with the game.
        Item before = build.items.put(slot, pick.left);
        long kept = android.os.Debug.threadCpuTimeNanos();
        host.waitEnded(Store.saveItem(host.context(), build, slot, before, "Pick One, Equipped card"));
        Store.saveLastPick(host.context(), slot, pick.left, pick.right, "OK", r);
        Store.addHistory(host.context(), slot, pick.left, pick.right, "OK", r, null, readHow());
        host.pickKept(android.os.Debug.threadCpuTimeNanos() - kept);
        host.log(Labels.slotName(slot) + ": " + r.headline() + (r.shotNote == null ? "" : " · " + r.shotNote)
                + (r.refInfo == null ? "" : " · " + r.refInfo)
                + String.format(java.util.Locale.US, " · seen %d ms ago, verdict %d ms%s (drop pools %d ms; fights %d ms (sets %d ms), %d draws; look-ahead %d ms; font reading %d ms; OCR %d ms a frame)",
                android.os.SystemClock.uptimeMillis() - firstSeen, evalMs, v.early ? " made on the first sighting" : "", poolMs, r.fightsMs, r.setsMs, r.draws, r.aheadMs, fontMs, host.ocrMs())
                + (host.hidden() ? " (hidden: in front " + host.foregroundForLog() + ")" : ""));
        lastSignature = sig;
        lastSlot = slot;
        lastRight = pick.right;
        lastVerdict = r.pick;
        display(pick, r, null);
        host.pickVerdict();
        host.tip("pick");
        maybeAutoTap(sig, pick, r);
    }

    private static String side(String label, Item it) {
        return it.unreadable == 0 ? "" : label + it.lack + " (" + it.raw + ")";
    }

    /** A verdict and what went into it. */
    private static final class Verdict {
        Slot slot;
        Evaluator.Result r;
        long poolMs, evalMs;
        String model, key;
        boolean early;
    }

    /** The verdict started on a Pick One's first sighting, while the next frame is read. */
    private static final class Prepared {
        final String sig;
        final java.util.concurrent.Future<Verdict> verdict;

        Prepared(String sig, java.util.concurrent.Future<Verdict> verdict) {
            this.sig = sig;
            this.verdict = verdict;
        }
    }

    private volatile Prepared prepared;
    private static final java.util.concurrent.ExecutorService PREPARE = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pick-verdict");
        t.setDaemon(true);
        return t;
    });

    /**
     * v236: the verdict is worked out from the first reading, while the second frame (which must read the same) is
     * captured and read; when it does, the verdict is ready (2026-12-11: about 330 ms of fights after the second
     * frame, up to 1.8 s with a look-ahead). Nothing is shown or stored until then.
     */
    private void prepare(PickParser.Pick pick, String sig) {
        String key = buildKey();   // before the build: one stored in between makes the verdict stale, not the key new
        Build build = Store.load(host.context());
        Slot slot = build.findSlot(pick.left, pick.right);
        if (slot == null) return;
        Item left = pick.left.copy(), right = pick.right.copy();
        ItemMath.refine(slot, left);
        ItemMath.refine(slot, right);
        Prepared before = prepared;
        if (before != null) before.verdict.cancel(false);   // a reading of the cards still coming in: not needed
        prepared = new Prepared(sig, PREPARE.submit(() -> {
            Verdict v = evaluate(build, slot, left, right, key);
            v.early = true;
            return v;
        }));
    }

    /** The build, forge, max level and movement mastery a verdict was made with. */
    private String buildKey() {
        android.content.Context c = host.context();
        return Store.rawBuild(c) + "|" + Store.forgeLevel(c) + "|" + Store.maxItemLevel(c) + "|" + Store.moveMastery(c);
    }

    /** The verdict: fights now, then the look-ahead, each path with the drop pool its own item makes. */
    private Verdict evaluate(Build build, Slot slot, Item left, Item right, String key) {
        Verdict v = new Verdict();
        v.slot = slot;
        v.key = key;
        com.factsofplay.dungeonrush.engine.DropModel.Settings drops = Store.dropSettings(host.context(), build);
        v.model = com.factsofplay.dungeonrush.engine.DropModel.describe(drops);
        com.factsofplay.dungeonrush.engine.Strategy.setKeptShare(drops.keptShare);
        long t0 = android.os.SystemClock.uptimeMillis();
        Build withLeft = build.copy(), withRight = build.copy();
        withLeft.items.put(slot, left);
        withRight.items.put(slot, right);
        java.util.List<com.factsofplay.dungeonrush.engine.Strategy.PoolItem> poolL = com.factsofplay.dungeonrush.engine.DropModel.cachedPool(withLeft, drops, 1500);
        java.util.List<com.factsofplay.dungeonrush.engine.Strategy.PoolItem> poolR = com.factsofplay.dungeonrush.engine.DropModel.cachedPool(withRight, drops, 1500);
        v.poolMs = android.os.SystemClock.uptimeMillis() - t0;
        v.r = Evaluator.compare(build, slot, left, right, poolL, poolR);
        v.evalMs = android.os.SystemClock.uptimeMillis() - t0;
        return v;
    }

    /** A Pick One we will not act on: recorded for the report, nothing changes. */
    private void reject(PickParser.Pick pick, Slot slot, String sig, String status, Evaluator.Result r, String msg) {
        long kept = android.os.Debug.threadCpuTimeNanos();
        Store.saveLastPick(host.context(), slot, pick.left, pick.right, status, r);
        Store.addHistory(host.context(), slot, pick.left, pick.right, status, r, null, readHow());
        host.pickKept(android.os.Debug.threadCpuTimeNanos() - kept);
        lastSignature = sig;
        lastSlot = null;
        lastRight = null;
        lastVerdict = null;
        display(pick, null, msg);
    }

    /** The player is told at the first Pick One auto-pick leaves to them, then again this long after the last time. */
    private static final long WAIT_SAID_EVERY_MS = 60_000;
    private long waitSaidAt, waitSaidFor;

    private void leftToPlayer(GearWait wait, Evaluator.Result r) {
        host.log("Auto-pick waits, this Pick One is left to the player (advice: " + r.pick + "): " + wait.describe());
        long now = android.os.SystemClock.uptimeMillis();
        if (waitSaidFor == wait.since && now - waitSaidAt < WAIT_SAID_EVERY_MS) return;
        waitSaidFor = wait.since;
        waitSaidAt = now;
        host.adviseUser(wait.left());
    }

    /**
     * Auto-pick: tap the recommended Choose button, only for a clean read, and only if the same
     * Pick One is still on screen with the game in front when the delay ends.
     */
    private void maybeAutoTap(String sig, PickParser.Pick pick, Evaluator.Result r) {
        if (!Store.autoPick(host.context()) || TapService.instance == null) return;
        // Tie: keep what is equipped (left)
        PickParser.Box b = r.pick == Evaluator.Pick.RIGHT ? pick.rightChoose : pick.leftChoose;
        if (b == null || sig.equals(tappedSig)) return;
        GearWait wait = Store.gearWait(host.context());
        if (wait != null) {
            leftToPlayer(wait, r);
            return;
        }
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().setAutoPending(true); });
        host.runOnWorker(() -> {
            if (!sig.equals(lastSignature) || host.hidden() || !Store.autoPickTaps(host.context()) || sig.equals(tappedSig)) return;
            if (!host.gameOnScreen()) return;
            tappedSig = sig;
            if (TapService.tap((b.l + b.r) / 2f, (b.t + b.b) / 2f)) {
                autoTapAt = System.currentTimeMillis();
                host.pickTapped();
                long kept = android.os.Debug.threadCpuTimeNanos();
                Store.markAutoChosen(host.context(), r.pick == Evaluator.Pick.RIGHT);
                Store.markHistoryChosen(host.context(), r.pick == Evaluator.Pick.RIGHT);
                host.pickKept(android.os.Debug.threadCpuTimeNanos() - kept);
                clearOverlay();
                host.log("Auto-pick: " + (r.pick == Evaluator.Pick.RIGHT ? "right" : r.pick == Evaluator.Pick.TIE ? "tie, left (current)" : "left") + " Choose");
            } else {
                host.log("Auto-pick could not tap (accessibility service off?)");
            }
        }, AUTO_DELAY_MS);
    }

    /**
     * Auto-pick follow-up: right after OUR tap, the game may ask to confirm selling the item with
     * the higher rarity. Tap "Confirm" then, and only then (never for the user's own taps).
     * Returns true when the frame was that dialog.
     */
    boolean maybeConfirm(List<PickParser.Box> boxes) {
        if (autoTapAt == 0) return false;
        if (System.currentTimeMillis() - autoTapAt > CONFIRM_WINDOW_MS || !Store.autoPick(host.context())) {
            autoTapAt = 0;
            return false;
        }
        PickParser.Box confirm = null;
        boolean rarityDialog = false;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.equals("confirm") || n.equals("conflrm") || n.equals("comfirm")) confirm = b;
            if (n.contains("rarity") || n.contains("sellitanyway") || n.contains("givingup")) rarityDialog = true;
        }
        if (confirm == null || !rarityDialog) return false;
        autoTapAt = 0; // one shot
        host.log("Rarity warning: Confirm");
        final float x = confirm.cx(), y = confirm.cy();
        host.runOnWorker(() -> {
            if (host.gameOnScreen()) TapService.tap(x, y);
        }, 300);
        return true;
    }

    private void display(PickParser.Pick p, Evaluator.Result r, String msg) {
        shownPick = p;
        shownResult = r;
        shownMsg = msg;
        if (host.hidden()) return; // shown again by reshow() when the game is back
        overlayShown = true;
        host.runOnMain(() -> { if (host.overlay() != null && p != null) host.overlay().show(p, r, msg); });
    }

    private void clearOverlay() {
        if (!overlayShown) return;
        overlayShown = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clear("a frame without a Pick One: Choose pressed or the screen changed"); });
    }

    /**
     * The Pick One screen closed. We cannot see which button was pressed, so assume the
     * recommendation was followed. If not, the next Pick One for that slot corrects it
     * (its "Equipped" card is always the truth).
     */
    private void commitAssumedChoice() {
        if (lastSignature == null) return;
        if (lastVerdict == Evaluator.Pick.RIGHT && lastSlot != null && lastRight != null) {
            assumeChosen(host, lastSlot, lastRight);
        }
        lastSignature = null;
        lastSlot = null;
        lastRight = null;
        lastVerdict = null;
    }

    static void assumeChosen(ScreenHost host, Slot slot, Item advised) {
        Build build = Store.load(host.context());
        Item before = build.items.put(slot, advised);
        host.waitEnded(Store.saveItem(host.context(), build, slot, before, "Pick One, the advised item taken as chosen"));
    }

    static boolean looksLikePickScreen(List<PickParser.Box> boxes) {
        boolean eq = false, fd = false;
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.contains("quipped")) eq = true;
            if (n.equals("found")) fd = true;
        }
        return eq && fd;
    }

    /**
     * The first item of an empty slot is not a Pick One: the game opens another popup then. One centered card with
     * "Found", a "NEW" tag and one "Choose" button; no "Pick One" title, no "Equipped" card. PickParser.parse already
     * returns null for it (no "Equipped" header) and looksLikePickScreen is false; this guard only keeps a frame where
     * an "Equipped" word shows behind it from being logged as a failure.
     */
    static boolean singleCard(List<PickParser.Box> boxes) {
        int n = 0;
        for (PickParser.Box b : boxes) {
            String t = PickParser.normalize(b.text);
            if (t.contains("choose") || t.equals("chooze")) n++;
        }
        return n == 1;
    }

    /** The rarity warning (Confirm / Cancel): not worth a "cards unreadable" log line. */
    static boolean isDialog(List<PickParser.Box> boxes) {
        for (PickParser.Box b : boxes) {
            String n = PickParser.normalize(b.text);
            if (n.equals("confirm") || n.equals("cancel")) return true;
        }
        return false;
    }
}
