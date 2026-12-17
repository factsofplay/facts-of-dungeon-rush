package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.CompanionParser;
import com.factsofplay.dungeonrush.engine.PickParser;

import java.util.List;
import java.util.Locale;

/** Companion popup: every owned pet's Damage / Health counts, so one entry per pet name is kept. */
final class PetScreen {
    private final ScreenHost host;
    private String candidate = null, done = null;
    private CompanionParser.Pet pending = null;
    private int misses = 0;

    PetScreen(ScreenHost host) {
        this.host = host;
    }

    private long failLoggedAt;

    void onFrame(List<PickParser.Box> boxes) {
        CompanionParser.Pet p = CompanionParser.parse(boxes);
        if (p == null && CompanionParser.looksLikePetPopup(boxes) && System.currentTimeMillis() - failLoggedAt > 3000) {
            // a pet popup we could not read: keep what OCR saw, to fix the parser from the report
            failLoggedAt = System.currentTimeMillis();
            StringBuilder sb = new StringBuilder();
            for (PickParser.Box b : boxes) sb.append(b.text).append('@').append(b.l).append(',').append(b.t).append(',').append(b.b).append(" | ");
            host.log("Pet popup not read: " + sb);
        }
        accept(p);
    }

    /**
     * The screen stopped changing: a reading seen once is final. A pet popup is still, so Android sends
     * no second frame; without this a popup that opened with an animation was never confirmed
     * (report 2026-11-12 19:25: Storm Eye 540 / 1.62K not taken).
     */
    void onStill() {
        if (candidate != null && pending != null) accept(pending);
    }

    static final long CONFIRM_MS = 700;

    private void accept(CompanionParser.Pet p) {
        if (p == null) {
            // one frame without the popup (OCR missed it) does not drop the reading waiting for its confirmation
            if (++misses >= 2) {
                candidate = null;
                pending = null;
                done = null;   // closed (two empty frames): the next opening is read again
            }
            return;
        }
        misses = 0;
        String sig = p.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "") + "|" + p.damage + "|" + p.health + "|" + p.equipped;
        if (sig.equals(done)) return;                                   // already handled while open
        if (!sig.equals(candidate)) {
            // same reading on 2 frames, or still on screen CONFIRM_MS later (2026-12-01, the user: "Pet updated" came
            // when the user closed the popup, the closing frame being the second one)
            candidate = sig;
            pending = p;
            host.runOnWorker(() -> { if (sig.equals(candidate) && pending != null) accept(pending); }, CONFIRM_MS);
            return;
        }
        candidate = null;
        pending = null;
        done = sig;
        Build build = Store.load(host.context());
        double[] old = build.pets.get(p.name);
        boolean wasEquipped = old != null && old.length >= 4 && old[2] == 1;
        // equipped or not is kept with the time of the reading: the three latest "Unequip" ones fight in PvP
        build.pets.put(p.name, new double[]{p.damage, p.health, p.equipped ? 1 : 0, System.currentTimeMillis()});
        Store.save(host.context(), build);
        com.factsofplay.dungeonrush.engine.T.Msg name = p.equipped ? com.factsofplay.dungeonrush.engine.T.m("pet.equipped", p.name) : com.factsofplay.dungeonrush.engine.T.m("raw", p.name);
        if (old != null && old[0] == p.damage && old[1] == p.health) {
            host.notifyUser(wasEquipped == p.equipped ? com.factsofplay.dungeonrush.engine.T.m("note.pet.same", name)
                    : com.factsofplay.dungeonrush.engine.T.m(p.equipped ? "note.pet.marked" : "note.pet.unmarked", name));
            return;
        }
        host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("note.pet", name, fmtK(p.damage), fmtK(p.health), fmtK(build.petDamage())));
    }

    static String fmtK(double v) {
        return v >= 1000 ? String.format(Locale.US, "%.2fK", v / 1000) : String.valueOf((long) v);
    }
}
