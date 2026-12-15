package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.OwnItemParser;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.T;

import java.util.List;

/**
 * An item popup over my own profile (issue #1): the item goes into the stored gear for its slot, as a Pick One
 * "Equipped" card would put it, with the same two-frame rule; a green tick on its picture says it was read. When the
 * popup closes, the profile check runs again on the updated gear (OwnProfileScreen).
 */
final class OwnItemScreen {
    private final ScreenHost host;
    private String candidate, lastSig;
    private OwnItemParser.OwnItem pending;
    private float[] pendingPicture;
    private int misses;
    private long failLoggedAt;
    private boolean tickShown;

    OwnItemScreen(ScreenHost host) {
        this.host = host;
    }

    /** True when the frame is an item popup over my own profile, read or not. */
    boolean onFrame(List<PickParser.Box> boxes, int screenW, int screenH, float[] picture) {
        OwnItemParser.OwnItem o = OwnItemParser.parse(boxes, screenW, screenH);
        if (o == null) {
            String why = OwnItemParser.lastFailure;
            if (why.isEmpty()) { miss(); return false; }
            if (System.currentTimeMillis() - failLoggedAt > 15000) {
                failLoggedAt = System.currentTimeMillis();
                host.log("Own item popup not read: " + why);
            }
            candidate = null;
            pending = null;
            return true;
        }
        misses = 0;
        accept(o, picture);
        return true;
    }

    /** Not an item popup of my profile on this frame: two in a row and the popup is closed. */
    void miss() {
        candidate = null;
        pending = null;
        if (++misses < 2) return;
        lastSig = null;
        if (tickShown) {
            tickShown = false;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearTick(); });
        }
    }

    /** The screen stopped changing: a reading seen once is final. */
    void onStill() {
        if (candidate != null && pending != null) accept(pending, pendingPicture);
    }

    private void accept(OwnItemParser.OwnItem o, float[] picture) {
        String sig = o.describe();
        if (sig.equals(lastSig)) return;
        if (!sig.equals(candidate)) {   // same 2-frame / still-screen rule as Pick One
            candidate = sig;
            pending = o;
            pendingPicture = picture;
            return;
        }
        candidate = null;
        pending = null;
        lastSig = sig;
        Build build = Store.load(host.context());
        String before = build.items.get(o.slot) == null ? "-" : build.items.get(o.slot).describe() + " +" + build.rune(o.slot);
        T.Msg slot = T.m("slot." + o.slot.name());
        String name = (o.rune >= 0 ? "+" + o.rune + " " : "") + o.shown.name + (o.shown.level > 0 ? " Lvl " + o.shown.level : "");
        if (!OwnItemParser.apply(build, o)) {
            host.notifyUser(T.m("note.item.same", slot, name));
        } else {
            Store.save(host.context(), build);
            host.log("Own profile item: " + sig + " (stored before: " + before + ")");
            host.notifyUser(T.m("note.item", slot, name));
        }
        if (picture != null) {
            tickShown = true;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().tick(picture, true); });
        }
    }
}
