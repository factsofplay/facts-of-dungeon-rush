package com.factsofplay.dungeonrush;

import com.factsofplay.dungeonrush.engine.MasteryGrid;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.ui.Theme;

import java.util.List;
import java.util.Locale;

/** The Mastery tab: a star on the mastery worth upgrading next (MasteryGrid). */
final class MasteryScreen {
    private final ScreenHost host;
    private int misses;
    private String lastLog = "";
    private boolean showing;

    MasteryScreen(ScreenHost host) {
        this.host = host;
    }

    boolean onFrame(List<PickParser.Box> boxes, int screenW) {
        MasteryGrid.Result r = MasteryGrid.parse(boxes, screenW);
        if (r == null) {
            if (++misses >= 2) hide();
            return false;
        }
        misses = 0;
        StringBuilder sb = new StringBuilder("Mastery screen:");
        for (MasteryGrid.Tile t : r.tiles) sb.append(' ').append(MasteryGrid.NAMES[t.index]).append(" Lvl ").append(t.level).append(',');
        sb.append(r.suggested != null ? String.format(Locale.US, " suggestion %s (+%.1f%%, %d gem)", MasteryGrid.NAMES[r.suggested.index], r.gain * 100, r.cost)
                : " no suggestion (" + r.note + ")");
        if (!sb.toString().equals(lastLog)) {
            lastLog = sb.toString();
            host.log(lastLog);
        }
        Store.Reading had = Store.reading(host.context(), "mastery");
        if (!r.tiles.isEmpty()) Store.noteReading(host.context(), "mastery", Facts.mastery(had == null ? null : had.value, r, System.currentTimeMillis()));
        OverlayView.Pvp v = new OverlayView.Pvp();
        if (r.suggested != null) {
            PickParser.Box b = r.suggested.box;
            String small = com.factsofplay.dungeonrush.engine.T.pct(com.factsofplay.dungeonrush.engine.T.lang(), r.gain, 1, true) + " · " + r.cost + " gem";
            host.tip("mastery");
            v.tags.add(new OverlayView.Tag(com.factsofplay.dungeonrush.engine.T.t("mastery.best"), small, Theme.UP, b.cx() + com.factsofplay.dungeonrush.engine.Ui.w(0.115, screenW), b.t - com.factsofplay.dungeonrush.engine.Ui.w(0.2, screenW), true));
        }
        showing = true;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showMastery(v); });
        return true;
    }

    void hide() {
        misses = 0;
        if (!showing) return;
        showing = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearMastery(); });
    }
}
