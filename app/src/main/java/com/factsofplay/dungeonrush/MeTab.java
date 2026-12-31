package com.factsofplay.dungeonrush;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.factsofplay.dungeonrush.engine.MasteryGrid;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.T;
import com.factsofplay.dungeonrush.ui.OutlinedLabel;
import com.factsofplay.dungeonrush.ui.OutlinedText;
import com.factsofplay.dungeonrush.ui.Theme;
import com.factsofplay.dungeonrush.ui.Views;

import java.util.ArrayList;
import java.util.List;

/** The ME tab: what was read of the player and stands on no other tab (Facts). A value never read keeps its place. */
final class MeTab {
    /** The time the readings' ages are told against (a picture of a stored state sets its own). */
    static java.util.function.LongSupplier clock = System::currentTimeMillis;

    private final Context c;
    private final Facts f;

    MeTab(Context c) {
        this.c = c;
        f = new Facts(c);
    }

    List<View> panels() {
        List<View> out = new ArrayList<>();
        LinearLayout loot = Views.panel(c, T.t("know.loot.title"));
        LinearLayout levels = Views.row(c);
        levels.addView(tile(f.forge), sides(new LinearLayout.LayoutParams(0, -1, 1), 0, 4));
        levels.addView(tile(f.maxLevel), sides(new LinearLayout.LayoutParams(0, -1, 1), 4, 0));
        loot.addView(levels, Views.margins(Views.lp(-1, -2), c, 0, 0, 0, 8));
        loot.addView(tile(f.kept));
        out.add(loot);

        if (!f.totals.isEmpty()) {
            LinearLayout stats = Views.panel(c, T.t("know.totals"));
            int all = Slot.values().length;
            if (f.gearRead < all) stats.addView(Views.text(c, T.t("setup.gear", f.gearRead, all), 12, false, Theme.YELLOW), Views.margins(Views.lp(-1, -2), c, 0, 0, 0, 4));
            stats.addView(columns(f.totals));
            out.add(stats);
        }

        LinearLayout mastery = Views.panel(c, "MASTERY");
        if (f.mastery.value == null) mastery.addView(tile(f.mastery));
        else {
            List<String[]> lines = new ArrayList<>();
            for (int i = 0; i < MasteryGrid.NAMES.length; i++) {
                Integer l = f.masteries.get(MasteryGrid.NAMES[i]);
                lines.add(new String[]{MasteryGrid.NAMES[i], Facts.ltr((l == null ? "?" : l) + "/" + MasteryGrid.MAX[i])});
            }
            mastery.addView(columns(lines));
            age(mastery, f.mastery);
        }
        out.add(mastery);

        LinearLayout runes = Views.panel(c, T.t("rune.title"));
        runes.addView(tile(f.runes));
        out.add(runes);
        return out;
    }

    /** A value tile like the expected values', with the reading's age under it, or with what to open in the game. */
    private View tile(Facts.Fact x) {
        LinearLayout t = Views.column(c);
        t.setBackground(Theme.panel(c, x.value == null ? Theme.PANEL_DARK : Theme.TILE, 12, 2.5f));
        t.setPadding(Theme.dpi(c, 10), Theme.dpi(c, 6), Theme.dpi(c, 10), Theme.dpi(c, 8));
        t.addView(Views.text(c, x.label, 11, false, Theme.TEXT_DIM));
        if (x.value == null) {
            t.addView(new OutlinedText(c, T.t("know.unread"), 15, true, Theme.YELLOW, 2.6f), Views.margins(Views.lp(-1, -2), c, 0, 2, 0, 2));
            t.addView(Views.text(c, x.how, 11, false, Theme.TEXT_DIM));
            return t;
        }
        if (x.value.length() <= 5) t.addView(new OutlinedLabel(c, x.value, 20, true, Color.WHITE));
        else t.addView(new OutlinedText(c, x.value, 15, true, Color.WHITE, 2.6f), Views.margins(Views.lp(-1, -2), c, 0, 2, 0, 2));
        age(t, x);
        return t;
    }

    private void age(LinearLayout p, Facts.Fact x) {
        String ago = Facts.ago(x.at, clock.getAsLong());
        if (!ago.isEmpty()) p.addView(Views.text(c, ago, 11, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), c, 0, 2, 0, 0));
    }

    /** Margins (dp) at the line's start and end: Arabic mirrors them. */
    private LinearLayout.LayoutParams sides(LinearLayout.LayoutParams p, float start, float end) {
        p.setMarginStart(Theme.dpi(c, start));
        p.setMarginEnd(Theme.dpi(c, end));
        return p;
    }

    /** Name and value lines in two columns ("Max Pickaxes  6/10"). */
    private View columns(List<String[]> lines) {
        LinearLayout col = Views.column(c);
        for (int i = 0; i < lines.size(); i += 2) {
            LinearLayout r = Views.row(c);
            r.setGravity(Gravity.TOP);
            for (int j = i; j < i + 2; j++) {
                LinearLayout one = Views.row(c);
                one.setGravity(Gravity.TOP);
                if (j < lines.size()) {
                    TextView name = Views.text(c, lines.get(j)[0], 12, false, Theme.TEXT_DIM);
                    name.setTextDirection(T.rtl() ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);   // an English name starts an Arabic line too
                    one.addView(name, Views.weight(1));
                    one.addView(Views.text(c, lines.get(j)[1], 12, true, Color.WHITE), sides(Views.lp(-2, -2), 4, 0));
                }
                r.addView(one, sides(Views.weight(1), j == i ? 0 : 8, j == i ? 8 : 0));
            }
            col.addView(r, Views.margins(Views.lp(-1, -2), c, 0, 2, 0, 2));
        }
        return col;
    }
}
