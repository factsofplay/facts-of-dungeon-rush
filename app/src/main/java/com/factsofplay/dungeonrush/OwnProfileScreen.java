package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.OwnCheck;
import com.factsofplay.dungeonrush.engine.ProfileParser;

import java.util.List;

/**
 * My own profile popup (Dungeon screen): the stored gear is checked against what the game shows, and a difference
 * is reported once per opening, with the screen that would update it ("kanat ekranını aç").
 */
final class OwnProfileScreen {
    private final ScreenHost host;
    private String candidate, done;
    private int misses;
    /** The reading waiting for its second frame, for onStill. */
    private ProfileParser.Profile pendingProfile;
    private List<com.factsofplay.dungeonrush.engine.T.Msg> pendingDiffs;

    OwnProfileScreen(ScreenHost host) {
        this.host = host;
    }

    void onFrame(ProfileParser.Profile p) {
        if (p == null) {
            if (++misses >= 2) { done = null; candidate = null; pendingProfile = null; }   // closed: the next opening is checked again
            return;
        }
        misses = 0;
        Build b = Store.load(host.context());
        List<com.factsofplay.dungeonrush.engine.T.Msg> diffs = OwnCheck.compare(b, p);
        StringBuilder sb0 = new StringBuilder();
        for (com.factsofplay.dungeonrush.engine.T.Msg d : diffs) sb0.append(d.en()).append('\n');
        String sig = sb0.toString();
        if (sig.equals(done)) return;
        if (!sig.equals(candidate)) {   // the same result on two frames
            candidate = sig;
            pendingProfile = p;
            pendingDiffs = diffs;
            return;
        }
        report(p, diffs, sig);
    }

    /**
     * The screen stopped changing: the one reading is final. Frames only come while something moves; with the dungeon
     * behind the popup paused (2026-11-21, Stage 75: a black background) the popup gave one frame and the check never
     * got its second one, so nothing was said.
     */
    void onStill() {
        if (candidate != null && pendingProfile != null) report(pendingProfile, pendingDiffs, candidate);
    }

    private void report(ProfileParser.Profile p, List<com.factsofplay.dungeonrush.engine.T.Msg> diffs, String sig) {
        candidate = null;
        pendingProfile = null;
        done = sig;
        if (diffs.isEmpty()) {
            host.notifyUser(com.factsofplay.dungeonrush.engine.T.m("own.ok"));
            return;
        }
        host.log("Profile check: " + p.describe());
        for (com.factsofplay.dungeonrush.engine.T.Msg d : diffs) host.log("  differs: " + d.en());
        host.notifyUser(diffs.size() > 1 ? com.factsofplay.dungeonrush.engine.T.m("own.diffs2", diffs.size(), diffs.get(0), diffs.get(1))
                : com.factsofplay.dungeonrush.engine.T.m("own.diffs1", diffs.get(0)));
    }
}
