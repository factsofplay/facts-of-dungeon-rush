package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.GearWait;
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
    /** A notice stays at most 8 s (OverlayView.nextNotice), and there may be two. */
    private static final long NOTICE_MS = 16_500;
    private long noticeUntil;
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
        // this screen's own notice lies over the lower stat lines: what they read as meanwhile is no reading
        if (!p.statsComplete() && android.os.SystemClock.uptimeMillis() < noticeUntil) return;
        Build b = Store.load(host.context());
        List<com.factsofplay.dungeonrush.engine.T.Msg> diffs = OwnCheck.compare(b, p);
        StringBuilder sb0 = new StringBuilder();
        for (com.factsofplay.dungeonrush.engine.T.Msg d : diffs) sb0.append(d.en()).append('\n');
        String sig = sb0 + (p.statsComplete() ? "" : "not every stat line");   // only a complete reading moves auto-pick's wait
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
        noticeUntil = android.os.SystemClock.uptimeMillis() + NOTICE_MS;
        Build b = Store.load(host.context());
        GearWait before = Store.gearWait(host.context()), wait = Store.waitAfterProfile(host.context(), b, p);
        if (p.statsComplete() && (before != null || wait != null)) {
            host.log("Auto-pick's wait: " + (wait == null ? "ends, a complete profile reading has every stat as the stored gear"
                    : (before == null ? "starts at a complete profile reading: " : "goes on after a complete profile reading: ") + wait.describe())
                    + (Store.autoPick(host.context()) ? "" : " (auto-pick is off)"));
        }
        boolean auto = Store.autoPick(host.context());
        if (diffs.isEmpty()) {
            if (wait == null) host.notifyUser(com.factsofplay.dungeonrush.engine.T.m(before != null && auto ? "own.wait.ok" : "own.ok"));
            else host.log("Profile check: not every stat line was read, nothing is said");
            return;
        }
        host.log("Profile check: " + p.describe());
        for (com.factsofplay.dungeonrush.engine.T.Msg d : diffs) host.log("  differs: " + d.en());
        if (wait != null && !p.statsComplete()) host.log("Auto-pick's wait is left as it is: not every stat line was read");
        if (wait != null && auto && p.statsComplete()) {
            host.adviseUser(wait.started());
            List<com.factsofplay.dungeonrush.engine.T.Msg> others = wait.others(diffs);
            if (!others.isEmpty()) host.alsoTell(differences(others));
            return;
        }
        if (before != null && wait == null && auto) {
            host.adviseUser(com.factsofplay.dungeonrush.engine.T.m("own.wait.other", diffs.get(0)));
            return;
        }
        host.notifyUser(differences(diffs));
    }

    private static com.factsofplay.dungeonrush.engine.T.Msg differences(List<com.factsofplay.dungeonrush.engine.T.Msg> diffs) {
        return diffs.size() > 1 ? com.factsofplay.dungeonrush.engine.T.m("own.diffs2", diffs.size(), diffs.get(0), diffs.get(1))
                : com.factsofplay.dungeonrush.engine.T.m("own.diffs1", diffs.get(0));
    }
}
