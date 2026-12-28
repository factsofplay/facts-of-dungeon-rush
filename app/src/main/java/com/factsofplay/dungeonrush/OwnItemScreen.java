package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.GearWait;
import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.OwnItemParser;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.Slot;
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
            Slot slot = OwnItemParser.failedSlot;
            if (slot != failingSlot) failing = 0;   // another item's popup
            failingSlot = slot;
            // each reason once, the same one again after a while
            if (!why.equals(failLogged) || System.currentTimeMillis() - failLoggedAt > 15000) {
                failLogged = why;
                failLoggedAt = System.currentTimeMillis();
                host.log("Own item popup not read: " + why);
                if (slot != null) Store.refusedItem(host.context(), slot, "item popup over my profile", OwnItemParser.failedItem, why);
            }
            candidate = null;
            pending = null;
            misses = 0;
            // the popup still opening gives a frame or two like this; one read before stays read
            if (++failing >= FAILING_FRAMES) notRead(slot);
            return true;
        }
        misses = 0;
        failing = 0;
        accept(o, picture);
        return true;
    }

    /** Not an item popup of my profile on this frame: two in a row and the popup is closed. */
    void miss() {
        candidate = null;
        pending = null;
        if (++misses < 2) return;
        lastSig = null;
        readSlot = null;
        failing = 0;
        toldNotRead = false;
        toldSlot = null;
        failLogged = "";   // the next opening's reason is logged, the same or not
        if (tickShown) {
            tickShown = false;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearTick(); });
        }
    }

    /** The screen stopped changing: a reading seen once is final. */
    void onStill() {
        if (candidate != null && pending != null) accept(pending, pendingPicture);
        else if (failing > 0) notRead(failingSlot);
    }

    /** Frames in a row an item popup must fail on before the player is told. */
    private static final int FAILING_FRAMES = 3;
    private int failing;
    /** The slot the failing frames are of, the one read in this opening, the one the player was told of. */
    private Slot failingSlot, readSlot, toldSlot;
    private boolean toldNotRead;
    private String failLogged = "";

    /** Told once per item opened: the app does not stay silent about one it could not read. */
    private void notRead(Slot slot) {
        if (slot != null && slot == readSlot || toldNotRead && slot == toldSlot) return;
        toldNotRead = true;
        toldSlot = slot;
        host.notifyUser(T.m("note.item.partly"));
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
        Item stored = build.items.get(o.slot);
        String before = stored == null ? "-" : stored.describe() + " +" + build.rune(o.slot);
        String lost = OwnItemParser.lost(build, o);
        if (lost != null) {   // the stored item with a line not read: as an unread popup
            host.log("Own profile item not stored, not read: " + lost + " · " + sig);
            Store.refusedItem(host.context(), o.slot, "item popup over my profile", o.shown, lost);
            notRead(o.slot);
            return;
        }
        readSlot = o.slot;
        T.Msg slot = T.m("slot." + o.slot.name());
        String name = (o.rune >= 0 ? "+" + o.rune + " " : "") + o.shown.name + (o.shown.level > 0 ? " Lvl " + o.shown.level : "");
        if (!OwnItemParser.apply(build, o)) {
            host.notifyUser(T.m("note.item.same", slot, name));
        } else {
            GearWait ended = Store.saveItem(host.context(), build, o.slot, stored, "item popup over my profile");
            host.log("Own profile item: " + sig + " (stored before: " + before + ")");
            if (!host.waitEnded(ended)) host.notifyUser(T.m("note.item", slot, name));
        }
        if (picture != null) {
            tickShown = true;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().tick(picture, true); });
        }
    }
}
