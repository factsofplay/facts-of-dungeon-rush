package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.ForgeLevelJudge;
import com.factsofplay.dungeonrush.engine.ForgeLevelParser;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.T;

import java.util.List;

/** The forge level (main screen, Drop Chances popup) and the Max Item Level and Movement Speed masteries' popups. */
final class SettingsScreen {
    private final ScreenHost host;
    /** The Drop Chances / Max Item Level popup was read in the previous frame (one notice per opening). */
    private boolean forgePopupSeen, maxItemSeen;
    private final ForgeLevelJudge forgeJudge = new ForgeLevelJudge();
    private long bonusFailLoggedAt;

    SettingsScreen(ScreenHost host) {
        this.host = host;
    }

    /** The game left the screen: the next popup is a new opening. */
    void closed() {
        forgePopupSeen = maxItemSeen = false;
    }

    /** The forge level and the popups whose values go into the settings. */
    void onFrame(List<PickParser.Box> boxes, int screenW) {
        // forge level: saved silently from the main screen's XP bar; a notice when it changes, and whenever the
        // Drop Chances / Max Item Level popup is opened (so it is seen that the app read it)
        ForgeLevelParser.Reading read = ForgeLevelParser.read(boxes, screenW);
        boolean forgePopup = read != null && read.popup;
        if (read != null) {
            int old = Store.forgeLevel(host.context());
            ForgeLevelJudge.Verdict v = forgeJudge.take(read, old, android.os.SystemClock.elapsedRealtime());
            if (!v.line.isEmpty()) host.log(v.line);
            if (v.level > 0) {
                Store.saveForgeLevel(host.context(), v.level);
                host.notifyUser(old > 0 ? T.m("note.forge.changed", old, v.level) : T.m("note.forge", v.level),
                        " · read from \"" + read.raw + "\"");
            } else if (forgePopup && !forgePopupSeen && read.levels[0] == old) {
                host.notifyUser(T.m("note.forge.same", old));
            }
            if (v.confirmed) Store.noteReading(host.context(), "forge");
        }
        forgePopupSeen = forgePopup;
        int bonus = ForgeLevelParser.maxItemLevelBonus(boxes);
        if (bonus >= 0) {
            int old = Store.maxItemLevel(host.context());
            Store.noteReading(host.context(), "maxLevel");
            if (100 + bonus != old) {
                Store.saveMaxItemLevel(host.context(), 100 + bonus);
                host.notifyUser(T.m("note.maxlevel", 100 + bonus, bonus));
            } else if (!maxItemSeen) {
                host.notifyUser(T.m("note.maxlevel.same", 100 + bonus));
            }
        } else if (!ForgeLevelParser.lastBonusFailure.isEmpty()
                && System.currentTimeMillis() - bonusFailLoggedAt > 30000) {
            bonusFailLoggedAt = System.currentTimeMillis();
            host.log(ForgeLevelParser.lastBonusFailure);
        }
        maxItemSeen = bonus >= 0;
        double move = ForgeLevelParser.moveMastery(boxes);
        if (move > 0) {
            // x1.00 (level 0) is a reading too, not the default of one never read
            boolean known = Store.moveMasteryKnown(host.context());
            double oldMove = Store.moveMastery(host.context());
            if (!known || Math.abs(move - oldMove) > 1e-3) {
                Store.saveMoveMastery(host.context(), move);
                host.notifyUser(T.m("note.move", String.format(java.util.Locale.US, "x%.2f", move)));
            }
        } else if (!ForgeLevelParser.lastMoveFailure.isEmpty()
                && System.currentTimeMillis() - bonusFailLoggedAt > 30000) {
            bonusFailLoggedAt = System.currentTimeMillis();
            host.log(ForgeLevelParser.lastMoveFailure);
        }
    }
}
