package com.factsofplay.dungeonrush;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;
import com.factsofplay.dungeonrush.engine.Slot;
import com.factsofplay.dungeonrush.engine.T;
import com.factsofplay.dungeonrush.ui.GameButton;
import com.factsofplay.dungeonrush.ui.GridBackground;
import com.factsofplay.dungeonrush.ui.OutlinedLabel;
import com.factsofplay.dungeonrush.ui.Theme;
import com.factsofplay.dungeonrush.ui.Views;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int REQ_CAPTURE = 42;
    private static final int REQ_NOTIF = 43;
    private static final int REQ_PHOTOS = 44, REQ_SAVE = 45;

    private ScrollView scroll;
    private LinearLayout root, headerBox, tabBar;
    private boolean askedNotif = false;
    private int tab = 0;
    private static final String[] TABS = {"tab.game", "tab.hero", "tab.gear", "tab.log", "tab.me"};
    /** The bar from left to right; a tab's number is what the preferences keep. */
    private static final int[] TAB_ORDER = {0, 4, 1, 2, 3};
    /** The tab icons: a gamepad, a hero, a chest, a page of notes, three bars. */
    private static final int[] TAB_ICONS = {R.drawable.tab_game, R.drawable.tab_hero, R.drawable.tab_gear, R.drawable.tab_log, R.drawable.tab_me};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Store.lang(this);
        final android.content.Context app = getApplicationContext();
        com.factsofplay.dungeonrush.engine.RefSet.stored = () -> Store.opponentFighters(app);
        if (getActionBar() != null) getActionBar().hide();
        getWindow().setStatusBarColor(Theme.BG);
        getWindow().setNavigationBarColor(Theme.BG);
        try { tab = getSharedPreferences("factsofplay", MODE_PRIVATE).getInt("tab", 0); } catch (Exception ignored) { }
        LinearLayout outer = Views.column(this);
        outer.setBackground(new GridBackground(this));
        int pad = Theme.dpi(this, 14);
        headerBox = Views.column(this);
        headerBox.setPadding(pad, Theme.dpi(this, 18), pad, Theme.dpi(this, 8));
        outer.addView(headerBox, Views.lp(-1, -2));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root = Views.column(this);
        root.setPadding(pad, 0, pad, Theme.dpi(this, 8));
        scroll.addView(root);
        outer.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        tabBar = Views.row(this);
        tabBar.setBackgroundColor(Theme.PANEL_DARK);
        tabBar.setPadding(Theme.dpi(this, 6), Theme.dpi(this, 8), Theme.dpi(this, 6), Theme.dpi(this, 14));
        outer.addView(tabBar, Views.lp(-1, -2));
        if (Build.VERSION.SDK_INT >= 35) keepClearOfSystemBars(outer);
        setContentView(outer);
        // the bug report's text box sits low on a scrolling tab: the window shrinks above the keyboard so the
        // button under it can still be scrolled to (set here: the manifest stays as it is)
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        scroll.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (bt - t < ob - ot && reportField != null && reportField.hasFocus()) scroll.post(this::showPrepareButton);
        });
        if (b != null) restoreReport(b);
    }

    /**
     * With targetSdk 35, Android 15 and later lay the window out under the status bar, the navigation bar, the camera
     * cutout and the keyboard. The content is padded by what they cover; the padded view's background still fills the
     * whole screen.
     */
    @android.annotation.TargetApi(35)
    private static void keepClearOfSystemBars(View content) {
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets covered = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(covered.left, covered.top, covered.right, covered.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = this;
        render();
        deliverReport();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (resumed == this) resumed = null;
        Store.flushLater(this);   // the large texts that wait in memory (the history, the log), off the main thread
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("reportMessage", reportMessage);
        out.putParcelableArrayList("reportPhotos", new ArrayList<>(reportPhotos));
        out.putString("reportSavedName", reportSavedName);
        if (reportFile != null) out.putString("reportFile", reportFile.getPath());
        out.putBoolean("reportScroll", reportScroll);
    }

    /** Rebuilds the current tab from the stored state (cheap, keeps the code simple). */
    private void render() {
        // Arabic reads right to left: the whole screen mirrors
        getWindow().getDecorView().setLayoutDirection(T.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        headerBox.removeAllViews();
        if (!Store.tourDone(this)) {
            header();
            root.removeAllViews();
            tabBar.removeAllViews();
            tabBar.setVisibility(View.GONE);
            tour();
            scroll.scrollTo(0, 0);
            return;
        }
        tabBar.setVisibility(View.VISIBLE);
        header();
        root.removeAllViews();
        switch (tab) {
            case 1: expectedPanel(); petPanel(); break;   // runes: on the equipment cards
            case 2: equipmentPanel(); break;
            case 3: logPanel(); break;
            case 4:
                for (View p : new MeTab(this).panels()) {
                    root.addView(p);
                    gap(12);
                }
                break;
            default: statusPanel(); setupPanel(); focusPanel(); lastPickPanel(); appPanel();
        }
        tabs();
        scroll.scrollTo(0, 0);
        // back from the photo picker or the save dialog: the report panel, not the top of the tab
        if (reportScroll && tab == 3 && reportPanel != null) {
            final View panel = reportPanel;
            scroll.post(() -> scroll.scrollTo(0, panel.getTop()));
        }
        reportScroll = false;
    }

    /** Game-like bottom bar. */
    private void tabs() {
        tabBar.removeAllViews();
        for (int i : TAB_ORDER) {
            final int t = i;
            GameButton g = new GameButton(this, T.t(TABS[i]), i == tab ? GameButton.Style.BLUE : GameButton.Style.GRAY).textSize(13);
            android.graphics.Bitmap ic = com.factsofplay.dungeonrush.ui.VectorIcons.bitmap(this, TAB_ICONS[i], 40);
            if (ic != null) g.icon(ic);
            g.setContentDescription(T.t(TABS[i]));
            g.setOnClickListener(v -> {
                tab = t;
                try { getSharedPreferences("factsofplay", MODE_PRIVATE).edit().putInt("tab", t).apply(); } catch (Exception ignored) { }
                render();
            });
            tabBar.addView(g, Views.margins(Views.weight(1), this, 3, 0, 3, 0));
        }
    }

    private void gap(float dp) {
        View v = new View(this);
        root.addView(v, Views.lp(1, Theme.dpi(this, dp)));
    }

    // ---------- header ----------

    private void header() {
        // the name on its own row: "FACTS OF DUNGEON RUSH" is too long to share a row with the version and the state
        // on narrow phones
        LinearLayout title = Views.row(this);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(Views.appIcon(this, 34), Views.margins(Views.lp(-2, -2), this, 0, 0, 8, 0));
        title.addView(new OutlinedLabel(this, T.upper("Facts of Dungeon Rush"), 20, true, Color.WHITE).fit(), Views.weight(1));
        headerBox.addView(title);
        LinearLayout h = Views.row(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        // the installed version, so a report or a screenshot tells which build it was
        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        h.addView(new OutlinedLabel(this, ver == null ? "" : ver.toUpperCase(java.util.Locale.US), 13, true, Theme.TEXT_DIM),
                Views.margins(Views.weight(1), this, 0, 4, 0, 0));
        boolean running = CaptureService.running;
        h.addView(Views.dot(this, running ? Theme.GREEN : Theme.RED), Views.margins(Views.lp(-2, -2), this, 0, 0, 6, 0));
        h.addView(new OutlinedLabel(this, T.t(running ? "head.running" : "head.stopped"), 15, true, running ? Theme.UP : Theme.DOWN));
        headerBox.addView(h);
    }

    // ---------- status ----------

    private void statusPanel() {
        LinearLayout p = Views.panel(this, null);
        boolean overlayOk = Settings.canDrawOverlays(this);
        boolean running = CaptureService.running;

        if (!running) p.addView(Views.text(this, T.t("status.hint"), 13, false, Theme.TEXT_DIM),
                Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));

        if (!overlayOk) {
            GameButton perm = new GameButton(this, T.t("perm.overlay.btn"), GameButton.Style.YELLOW);
            perm.setOnClickListener(v -> startActivity(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
            p.addView(perm, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));
        }
        if (!ForegroundTracker.hasAccess(this)) {
            GameButton ua = new GameButton(this, T.t("perm.usage.btn"), GameButton.Style.YELLOW).textSize(15);
            ua.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            p.addView(ua, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 4));
            p.addView(Views.text(this, T.t("perm.usage.info"),
                    12, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
        }
        LinearLayout btns = Views.row(this);
        GameButton start = new GameButton(this, T.t("btn.start"), GameButton.Style.GREEN);
        start.setEnabled(overlayOk && !running);
        start.setOnClickListener(v -> start());
        GameButton stop = new GameButton(this, T.t("btn.stop"), GameButton.Style.RED);
        stop.setEnabled(running);
        stop.setOnClickListener(v -> {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP));
            scroll.postDelayed(this::render, 400);
        });
        btns.addView(start, Views.margins(Views.weight(1), this, 0, 0, 5, 0));
        btns.addView(stop, Views.margins(Views.weight(1), this, 5, 0, 0, 0));
        p.addView(btns);

        // Auto-pick
        boolean auto = Store.autoPick(this);
        boolean tapOk = TapService.instance != null;
        GameButton autoBtn = new GameButton(this, T.t(auto ? "auto.on" : "auto.off"),
                auto ? GameButton.Style.GREEN : GameButton.Style.GRAY).textSize(16);
        autoBtn.setOnClickListener(v -> {
            Store.setAutoPick(this, !auto);
            render();
        });
        p.addView(autoBtn, Views.margins(Views.lp(-1, -2), this, 0, 10, 0, 4));
        com.factsofplay.dungeonrush.engine.GearWait wait = auto ? Store.gearWait(this) : null;
        if (wait != null) p.addView(Views.text(this, wait.started().loc(), 12, false, Theme.TEXT_DIM));
        if (auto && !tapOk) {
            GameButton acc = new GameButton(this, T.t("perm.acc.btn"), GameButton.Style.YELLOW).textSize(15);
            acc.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            p.addView(acc, Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 4));
            p.addView(Views.text(this, T.t("perm.acc.info"), 12, false, Theme.TEXT_DIM));
        }
        root.addView(p);
        gap(12);
    }

    // ---------- build focus ----------

    private void focusPanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        LinearLayout p = Views.panel(this, T.t("focus.title"));
        LinearLayout r = Views.row(this);
        String[][] opts = {{"auto", T.t("focus.auto")}, {"melee", "MELEE"}, {"ranged", "RANGED"}};
        for (int i = 0; i < opts.length; i++) {
            String key = opts[i][0];
            boolean sel = key.equals(b.focus);
            GameButton g = new GameButton(this, opts[i][1], sel ? GameButton.Style.GREEN : GameButton.Style.GRAY).textSize(15);
            g.setOnClickListener(v -> setFocus(key));
            r.addView(g, Views.margins(Views.weight(1), this, i == 0 ? 0 : 3, 0, i == opts.length - 1 ? 0 : 3, 0));
        }
        p.addView(r);
        String info;
        switch (b.focus) {
            case "melee":
                info = T.t("focus.melee.info");
                break;
            case "ranged":
                info = T.t("focus.ranged.info");
                break;
            default:
                info = T.t("focus.auto.info");
        }
        p.addView(Views.text(this, info, 12, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), this, 0, 8, 0, 0));
        if (b.explicitFocus()) transitionInfo(p, b);
        root.addView(p);
        gap(12);
    }

    /** During a melee <-> ranged switch: is the weapon right yet, and how much gear still carries the old type. */
    private void transitionInfo(LinearLayout p, com.factsofplay.dungeonrush.engine.Build b) {
        String focusName = "ranged".equals(b.focus) ? "Ranged" : "Melee";
        Item w = b.items.get(Slot.WEAPON);
        String kind = w == null ? null : w.weaponKind();
        boolean weaponOk = b.focus.equals(kind);
        String wn = w == null ? "?" : w.name;
        String weaponLine = (weaponOk ? "✓ " : "⚠ ") + (kind == null ? T.t("focus.weapon.unknown", wn)
                : weaponOk ? T.t("focus.weapon.ok", wn) : T.t("focus.weapon.not", wn, focusName));
        p.addView(Views.text(this, weaponLine, 13, true, weaponOk ? Theme.UP : Theme.YELLOW),
                Views.margins(Views.lp(-1, -2), this, 0, 10, 0, 0));

        String wrongKey = "ranged".equals(b.focus) ? Item.MELEE : Item.RANGED;
        String wrongName = "ranged".equals(b.focus) ? "Melee" : "Ranged";
        double wasted = 0;
        int count = 0;
        for (Item it : b.items.values()) {
            double v = it.get(wrongKey);
            if (v > 0) { wasted += v; count++; }
        }
        String wastedLine = count == 0
                ? "✓ " + T.t("focus.wasted.none", wrongName)
                : T.t("focus.wasted", T.pct1(wasted / 100), wrongName, count);
        p.addView(Views.text(this, wastedLine, 13, true, count == 0 ? Theme.UP : Color.WHITE),
                Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 0));
        p.addView(Views.text(this, T.t("focus.seen", focusName, Store.focusWeaponsSeen(this)), 13, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 0));
    }

    private void setFocus(String f) {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        if (!f.equals(b.focus)) Store.resetFocusWeaponsSeen(this);
        b.focus = f;
        Store.save(this, b);
        render();
    }

    // ---------- last Pick One ----------

    private void lastPickPanel() {
        LinearLayout p = Views.panel(this, T.t("last.title"));
        JSONObject o = Store.lastPick(this);
        if (o == null) {
            p.addView(Views.text(this, T.t("last.none"), 13, false, Theme.TEXT_DIM));
            root.addView(p);
            gap(12);
            return;
        }
        String status = o.optString("status", "OK");
        String verdict = o.optString("verdict", "");
        Item left = Store.item(o.optJSONObject("left"));
        Item right = Store.item(o.optJSONObject("right"));
        String slotName = "";
        try { slotName = T.t("slot." + Slot.valueOf(o.getString("slot")).name()); } catch (Exception ignored) { }

        // verdict banner
        String title;
        int color;
        if (!"OK".equals(status)) {
            title = T.t("pick.none");
            color = Theme.YELLOW;
        } else if ("RIGHT".equals(verdict)) {
            title = T.t("pick.take") + "  " + (o.has("note") ? "· " + T.t("pick.focus") : Theme.pct(o.optDouble("score", 1)));
            color = Theme.UP;
        } else if ("LEFT".equals(verdict)) {
            title = T.t("pick.keep") + "  " + (o.has("note") ? "· " + T.t("pick.focus") : Theme.pct(1 / o.optDouble("score", 1)));
            color = Color.rgb(91, 184, 255);
        } else {
            title = T.t("pick.tie") + " · " + T.t("pick.keep");
            color = Color.WHITE;
        }
        LinearLayout top = Views.row(this);
        top.addView(new OutlinedLabel(this, title, 22, true, color).fit(), Views.weight(1));
        top.addView(Views.badge(this, T.upper(slotName), Theme.TILE, 12));
        p.addView(top);
        if ("SUSPECT".equals(status)) {
            p.addView(Views.text(this, T.t("last.suspect"), 13, false, Theme.TEXT_DIM));
        } else if ("INSANE".equals(status)) {
            p.addView(Views.text(this, T.t("last.insane"), 13, false, Theme.TEXT_DIM));
        } else {
            LinearLayout chips = Views.row(this);
            chips.addView(Views.statTile(this, "DPS", Theme.pct(o.optDouble("dps", 1)), Theme.deltaColor(o.optDouble("dps", 1))),
                    Views.margins(Views.weight(1), this, 0, 0, 4, 0));
            chips.addView(Views.statTile(this, T.t("tile.hp"), Theme.pct(o.optDouble("hp", 1)), Theme.deltaColor(o.optDouble("hp", 1))),
                    Views.margins(Views.weight(1), this, 4, 0, 4, 0));
            chips.addView(Views.statTile(this, T.t("tile.heal"), Theme.pct(o.optDouble("heal", 1)), Theme.deltaColor(o.optDouble("heal", 1))),
                    Views.margins(Views.weight(1), this, 4, 0, 0, 0));
            p.addView(Views.text(this, T.t("last.ifright"), 12, false, Theme.TEXT_DIM), Views.margins(Views.lp(-2, -2), this, 0, 4, 0, 4));
            p.addView(chips);
        }

        // the two cards, like the game shows them
        LinearLayout cards = Views.row(this);
        cards.setGravity(Gravity.TOP);
        boolean ok = "OK".equals(status);
        cards.addView(Views.itemCard(this, "Equipped", left, ok && ("LEFT".equals(verdict) || "TIE".equals(verdict))),
                Views.margins(Views.weight(1), this, 0, 0, 5, 0));
        cards.addView(Views.itemCard(this, "Found", right, ok && "RIGHT".equals(verdict)),
                Views.margins(Views.weight(1), this, 5, 0, 0, 0));
        p.addView(cards, Views.margins(Views.lp(-1, -2), this, 0, 12, 0, 10));

        if (ok && o.optBoolean("pending", true)) {
            p.addView(Views.text(this, T.t("last.assume"), 12, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 6));
            LinearLayout b = Views.row(this);
            GameButton keep = new GameButton(this, T.t("last.kept"), GameButton.Style.BLUE).textSize(14);
            keep.setText(T.t("last.kept"), left == null ? "" : left.name);
            keep.setOnClickListener(v -> confirm(false));
            GameButton take = new GameButton(this, T.t("last.took"), GameButton.Style.BLUE).textSize(14);
            take.setText(T.t("last.took"), right == null ? "" : right.name);
            take.setOnClickListener(v -> confirm(true));
            b.addView(keep, Views.margins(Views.weight(1), this, 0, 0, 5, 0));
            b.addView(take, Views.margins(Views.weight(1), this, 5, 0, 0, 0));
            p.addView(b);
        } else if (o.has("chosen")) {
            boolean r = "R".equals(o.optString("chosen"));
            Item it = r ? right : left;
            String what = o.optBoolean("auto", false)
                    ? "✓ " + T.t(r ? "last.auto.right" : "last.auto.left") + (it == null ? "" : " · " + it.name)
                    : T.t("save.ok", it == null ? "" : it.name);
            p.addView(Views.text(this, what, 13, true, Theme.UP));
        }

        if (!ok) {
            TextView raw = Views.text(this, T.t("last.raw") + "\n" + T.t("last.left") + ": " + (left == null ? "" : left.raw)
                    + "\n" + T.t("last.right") + ": " + (right == null ? "" : right.raw), 11, false, Theme.TEXT_DIM);
            raw.setTypeface(Views.mono());
            raw.setBackground(Theme.panel(this, Theme.PANEL_DARK, 10, 2));
            int pd = Theme.dpi(this, 8);
            raw.setPadding(pd, pd, pd, pd);
            p.addView(raw, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 0));
        }
        root.addView(p);
        gap(12);
    }

    private void confirm(boolean right) {
        Toast.makeText(this, Store.applyLastPick(this, right), Toast.LENGTH_SHORT).show();
        render();
    }

    // ---------- expected values ----------

    private void expectedPanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        com.factsofplay.dungeonrush.engine.Build.Stats s = b.stats();
        LinearLayout p = Views.panel(this, T.t("exp.title"));
        String[][] tiles = {
                {T.t("exp.hit"), k(s.hit)}, {T.t("exp.crit"), k(s.critHit)},
                {T.t("exp.dps"), k(s.dps)}, {T.t("tile.hp"), k(s.hp)},
                {T.t("exp.heal"), k(s.heal)},
                {T.t("exp.asdh"), T.pct(s.attackSpeed) + " · " + T.pct(s.doubleHit)},
        };
        for (int i = 0; i < tiles.length; i += 2) {
            // the gap under the row goes on the row: as a bottom margin of the tiles, a CENTER_VERTICAL row
            // places them at (gap/2 - gap) = 4 dp above its top and clips their top border (2026-11-17)
            LinearLayout r = Views.row(this);
            r.addView(Views.statTile(this, tiles[i][0], tiles[i][1], Color.WHITE), Views.margins(Views.weight(1), this, 0, 0, 4, 0));
            r.addView(Views.statTile(this, tiles[i + 1][0], tiles[i + 1][1], Color.WHITE), Views.margins(Views.weight(1), this, 4, 0, 0, 0));
            p.addView(r, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, i + 2 < tiles.length ? 8 : 0));
        }
        if (new Facts(this).gearRead == 0) p.addView(Views.text(this, T.t("know.example.values"), 12, false, Theme.YELLOW), Views.margins(Views.lp(-1, -2), this, 0, 8, 0, 0));
        root.addView(p);
        gap(10);
    }

    private static String k(double v) {
        return String.format(Locale.US, "%.2fK", v / 1000);
    }

    // ---------- runes ----------

    private void runePanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        LinearLayout p = Views.panel(this, T.t("rune.title"));
        p.addView(Views.text(this, T.t("rune.info"), 12, false, Theme.TEXT_DIM),
                Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));
        Slot[] slots = Slot.values();
        for (int i = 0; i < slots.length; i += 4) {
            LinearLayout r = Views.row(this);
            r.setGravity(Gravity.TOP);
            for (int j = i; j < i + 4 && j < slots.length; j++) {
                r.addView(runeTile(b, slots[j]), Views.margins(Views.weight(1), this, j == i ? 0 : 3, 0, j == i + 3 ? 0 : 3, 8));
            }
            p.addView(r);
        }
        root.addView(p);
        gap(10);
    }

    /** Every OWNED companion adds its Damage / Health; read from the pet popups. */
    private void petPanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        LinearLayout p = Views.panel(this, T.t("pets.title") + " · " + b.pets.size());
        p.addView(new OutlinedLabel(this, T.t("pets.total", kShort(b.petDamage()), kShort(b.petHealth())), 16, true, Color.WHITE).fit(), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 6));
        java.util.List<java.util.Map.Entry<String, double[]>> list = new java.util.ArrayList<>(b.pets.entrySet());
        list.sort((x, y) -> Double.compare(y.getValue()[0], x.getValue()[0]));
        for (int i = 0; i < list.size(); i += 2) {
            LinearLayout r = Views.row(this);
            for (int j = i; j < i + 2; j++) {
                TextView t = Views.text(this, j < list.size()
                        ? (list.get(j).getValue().length >= 4 && list.get(j).getValue()[2] == 1 ? "★ " : "")
                        + list.get(j).getKey() + "  " + kShort(list.get(j).getValue()[0]) + " / " + kShort(list.get(j).getValue()[1]) : "",
                        12, false, Color.rgb(225, 225, 228));
                r.addView(t, Views.weight(1));
            }
            p.addView(r, Views.margins(Views.lp(-1, -2), this, 0, 1, 0, 1));
        }
        p.addView(Views.text(this, T.t("pets.info"),
                11, false, Theme.TEXT_DIM), Views.margins(Views.lp(-1, -2), this, 0, 6, 0, 0));
        root.addView(p);
    }

    private static String kShort(double v) {
        return v >= 1000 ? String.format(Locale.US, "%.2fK", v / 1000) : String.valueOf((long) Math.rint(v));
    }

    private View runeTile(com.factsofplay.dungeonrush.engine.Build b, Slot s) {
        int lvl = b.rune(s);
        LinearLayout col = Views.column(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout tile = Views.column(this);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(Theme.panel(this, Theme.TILE, 12, 2.5f));
        tile.setPadding(0, Theme.dpi(this, 6), 0, Theme.dpi(this, 6));
        tile.setMinimumHeight(Theme.dpi(this, 62));
        TextView name = Views.text(this, T.t("slot." + s.name()), 11, true, Theme.TEXT_DIM);
        name.setGravity(Gravity.CENTER);
        tile.addView(name, Views.lp(-1, -2));
        if (lvl > 0) tile.addView(Views.badge(this, "+" + lvl, darker(Theme.rune(lvl)), 18), Views.margins(Views.lp(-2, -2), this, 0, 2, 0, 0));
        else tile.addView(new OutlinedLabel(this, "—", 18, true, Theme.TEXT_DIM).centered(), Views.margins(Views.lp(-2, -2), this, 0, 2, 0, 0));
        col.addView(tile, Views.lp(-1, -2));
        return col;
    }

    private static int darker(int c) {
        return Color.rgb((int) (Color.red(c) * 0.62), (int) (Color.green(c) * 0.62), (int) (Color.blue(c) * 0.62));
    }

    private GameButton stepper(String s, View.OnClickListener l) {
        GameButton g = new GameButton(this, s, GameButton.Style.GRAY).textSize(18);
        g.setOnClickListener(l);
        return g;
    }



    // ---------- equipment ----------

    private void equipmentPanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        LinearLayout p = Views.panel(this, T.t("gear.title"));
        Facts facts = new Facts(this);
        Slot[] slots = Slot.values();
        for (int i = 0; i < slots.length; i += 2) {
            LinearLayout r = Views.row(this);
            r.setGravity(Gravity.TOP);
            for (int j = i; j < i + 2; j++)
                r.addView(itemTile(b, slots[j], facts.example(slots[j])), Views.margins(new LinearLayout.LayoutParams(0, -1, 1), this, j == i ? 0 : 4, 0, j == i ? 4 : 0, 8));
            p.addView(r);
        }
        p.addView(Views.text(this, T.t("gear.info"), 11, false, Theme.TEXT_DIM));
        root.addView(p);
    }

    /** @param example the built-in example's item: the player's was not read yet */
    private View itemTile(com.factsofplay.dungeonrush.engine.Build b, Slot s, boolean example) {
        Item it = b.items.get(s);
        LinearLayout t = Views.column(this);
        // the item tile: its rarity background (with the moving pattern of Ancient / Immortal / Divine),
        // the slot's icon, white outlined text
        com.factsofplay.dungeonrush.ui.RarityCard card = it == null ? null : com.factsofplay.dungeonrush.ui.RarityCard.of(this, it.rarity);
        t.setBackground(card == null ? Theme.panel(this, Theme.PANEL_DARK, 12, 2.5f) : card);
        int pd = Theme.dpi(this, 10);
        t.setPadding(pd, pd, pd, pd);
        // no slot label (the icon tells it) and the rune as a chip on the icon's corner
        LinearLayout mid = Views.row(this);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.Bitmap icon = it == null ? null
                : com.factsofplay.dungeonrush.ui.VectorIcons.bitmap(this, com.factsofplay.dungeonrush.ui.VectorIcons.slot(s), 50);
        int lvl = b.rune(s);
        if (icon != null || lvl > 0) {
            com.factsofplay.dungeonrush.ui.BitmapView iv = new com.factsofplay.dungeonrush.ui.BitmapView(this, icon);
            iv.setPadding(0, 0, Theme.dpi(this, 6), Theme.dpi(this, 6));
            if (lvl > 0) iv.chip("+" + lvl, darker(Theme.rune(lvl)));
            mid.addView(iv, Views.margins(Views.lp(Theme.dpi(this, 56), Theme.dpi(this, 56)), this, 0, 0, 6, 2));
        }
        String n = it == null ? "—" : it.name.replaceAll("\\s*\\[.*\\]", "") + (it.level > 0 ? "  Lv" + it.level : "");
        TextView name = card == null ? Views.text(this, n, 13, true, it == null ? Theme.TEXT_DIM : Theme.rarity(it.rarity))
                : new com.factsofplay.dungeonrush.ui.OutlinedText(this, n, 13, true, Color.WHITE, 2.6f);
        name.setMaxLines(3);
        mid.addView(name, Views.weight(1));
        t.addView(mid, Views.margins(Views.lp(-1, -2), this, 0, 2, 0, 2));
        if (it != null) t.addView(card == null ? Views.text(this, Views.statLines(it), 11, false, Color.rgb(225, 225, 228))
                : new com.factsofplay.dungeonrush.ui.OutlinedText(this, Views.statLines(it), 11, false, Color.WHITE, 2f));
        if (example) t.addView(new com.factsofplay.dungeonrush.ui.OutlinedText(this, T.t("know.example"), 11, true, Theme.YELLOW, 2.2f), Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 0));
        return t;
    }

    private void logPanel() {
        LinearLayout p = Views.panel(this, T.t("log.title"));
        String log = Store.logText(this);
        String[] lines = log.split("\n");
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < lines.length && i < 22; i++) shown.append(i > 0 ? "\n" : "").append(lines[i]);
        TextView t = Views.text(this, log.isEmpty() ? T.t("log.empty") : shown.toString(), 11, false, Theme.TEXT_DIM);
        t.setMaxLines(26);
        t.setTypeface(Views.mono());
        p.addView(t, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));
        root.addView(p);
        gap(12);
        reportPanel();
    }

    // ---------- bug report (HATA BİLDİR) ----------

    /** What the user wrote and picked; kept across a recreation (onSaveInstanceState) and every render(). */
    private String reportMessage = "";
    private final ArrayList<Uri> reportPhotos = new ArrayList<>();
    /** Non-null once the file is saved: the panel shows where (state 2) until NEW REPORT. */
    private String reportSavedName;
    /** The built file waiting for the save dialog. */
    private File reportFile;
    private boolean reportScroll;
    private View reportPanel;
    private android.widget.EditText reportField;
    private GameButton reportPrepare;
    private final Map<Uri, android.graphics.Bitmap> reportThumbs = new HashMap<>();

    /**
     * The build runs on its own thread and may end after this activity was recreated (the system dialogs can recreate
     * it): its result waits here for the activity resumed then.
     */
    private static volatile boolean reportBuilding;
    private static File reportBuilt;
    private static Exception reportError;
    private static MainActivity resumed;

    private void restoreReport(Bundle b) {
        reportMessage = b.getString("reportMessage", "");
        ArrayList<Uri> ph = b.getParcelableArrayList("reportPhotos");
        if (ph != null) reportPhotos.addAll(ph);
        reportSavedName = b.getString("reportSavedName");
        String f = b.getString("reportFile");
        if (f != null) reportFile = new File(f);
        reportScroll = b.getBoolean("reportScroll");
    }

    private void reportPanel() {
        LinearLayout p = Views.panel(this, T.t("report.title"));
        reportPanel = p;
        reportField = null;
        reportPrepare = null;
        if (reportSavedName != null) {
            LinearLayout box = Views.column(this);
            box.setBackground(Theme.panel(this, Theme.PANEL_DARK, 12, 2.5f));
            int pad = Theme.dpi(this, 10);
            box.setPadding(pad, pad, pad, pad);
            box.addView(Views.text(this, T.t("report.saved"), 13, true, Theme.GREEN), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 4));
            // a long file name wraps (TextView breaks a word wider than the line)
            box.addView(Views.text(this, reportSavedName, 13, false, Color.WHITE), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 4));
            box.addView(Views.text(this, T.t("report.attach"), 13, false, Color.WHITE), Views.lp(-1, -2));
            p.addView(box, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
            GameButton again = new GameButton(this, T.t("report.new"), GameButton.Style.GRAY).textSize(15);
            again.setOnClickListener(v -> {
                reportMessage = "";
                reportPhotos.clear();
                reportThumbs.clear();
                reportSavedName = null;
                reportScroll = true;
                render();
            });
            p.addView(again, Views.lp(-1, -2));
            root.addView(p);
            gap(12);
            return;
        }
        p.addView(Views.text(this, T.t("report.what"), 13, true, Color.WHITE), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 4));
        android.widget.EditText f = new android.widget.EditText(this);
        f.setText(reportMessage);
        f.setTextSize(13);
        f.setTypeface(Theme.semi(this));
        f.setTextColor(Color.WHITE);
        f.setHintTextColor(Theme.TEXT_DIM);
        f.setBackground(Theme.panel(this, Theme.PANEL_DARK, 12, 2.5f));
        f.setPadding(Theme.dpi(this, 10), Theme.dpi(this, 8), Theme.dpi(this, 10), Theme.dpi(this, 8));
        f.setGravity(Gravity.TOP | Gravity.START);
        f.setMinLines(4);
        f.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        f.setContentDescription(T.t("report.what"));
        f.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable s) { reportMessage = s.toString(); }
        });
        reportField = f;
        p.addView(f, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));

        p.addView(Views.text(this, T.t("report.photos"), 13, true, Color.WHITE), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 4));
        int tile = Theme.dpi(this, 64);
        List<View> tiles = new ArrayList<>();
        for (Uri u : reportPhotos) tiles.add(photoTile(u, tile));
        tiles.add(addTile(tile));
        // four tiles a row: 4 x 64 dp with the gaps fits the panel on a 360 dp wide phone
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % 4 == 0) {
                row = Views.row(this);
                p.addView(row, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tiles.get(i) instanceof GameButton ? addTileWidth(tile) : tile, tile);
            row.addView(tiles.get(i), Views.margins(lp, this, 0, 0, 8, 0));
        }

        GameButton prepare = new GameButton(this, T.t("report.prepare"), GameButton.Style.BLUE).textSize(15);
        if (reportBuilding) {
            prepare.setText(T.t("report.preparing"), null);
            prepare.setEnabled(false);
        }
        prepare.setOnClickListener(v -> prepareReport());
        reportPrepare = prepare;
        p.addView(prepare, Views.margins(Views.lp(-1, -2), this, 0, 2, 0, 6));
        p.addView(dim(T.t("report.info"), 11), Views.lp(-1, -2));
        root.addView(p);
        gap(12);
    }

    /** A picked photo: its thumbnail and a × that removes it. */
    private View photoTile(Uri u, int size) {
        android.widget.FrameLayout fr = new android.widget.FrameLayout(this);
        android.widget.ImageView img = new android.widget.ImageView(this);
        img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        img.setBackground(Theme.panel(this, Theme.TILE, 12, 2.5f));
        img.setClipToOutline(true);
        android.graphics.Bitmap th = reportThumbs.get(u);
        if (th == null && !reportThumbs.containsKey(u)) {
            th = thumbnail(u, size);
            reportThumbs.put(u, th);
        }
        if (th != null) img.setImageBitmap(th);
        fr.addView(img, new android.widget.FrameLayout.LayoutParams(-1, -1));
        OutlinedLabel x = new OutlinedLabel(this, "×", 16, true, Color.WHITE).centered();
        x.setContentDescription(T.t("report.remove"));
        x.setOnClickListener(v -> {
            reportPhotos.remove(u);
            reportThumbs.remove(u);
            reportScroll = true;
            render();
        });
        int hit = Theme.dpi(this, 28);
        fr.addView(x, new android.widget.FrameLayout.LayoutParams(hit, hit, Gravity.TOP | Gravity.END));
        return fr;
    }

    /** The blue + tile that opens the system's file picker for images. */
    private View addTile(int size) {
        GameButton add = new GameButton(this, "+", GameButton.Style.BLUE).textSize(22);
        add.setText("+", T.t("report.add"));
        add.setContentDescription(T.t("report.add"));
        add.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                reportScroll = true;
                startActivityForResult(i, REQ_PHOTOS);
            } catch (android.content.ActivityNotFoundException e) {
                reportScroll = false;
                Toast.makeText(this, T.t("report.fail", String.valueOf(e.getMessage())), Toast.LENGTH_LONG).show();
            }
        });
        return add;
    }

    /** At least a 64 dp square, wider when the translated ADD would not fit under the +. */
    private int addTileWidth(int size) {
        android.graphics.Paint pt = new android.graphics.Paint();
        pt.setTypeface(Theme.semi(this));
        pt.setTextSize(Theme.dp(this, 11));
        return Math.max(size, (int) (pt.measureText(T.t("report.add")) + Theme.dp(this, 24)));
    }

    /** A small picture for the tile, decoded at about its size; null when the picture cannot be read. */
    private android.graphics.Bitmap thumbnail(Uri u, int size) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int s = 1;
            while (Math.min(o.outWidth, o.outHeight) / (s * 2) >= size) s *= 2;
            android.graphics.BitmapFactory.Options d = new android.graphics.BitmapFactory.Options();
            d.inSampleSize = s;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                return android.graphics.BitmapFactory.decodeStream(in, null, d);
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** With the keyboard open, scrolls so PREPARE REPORT shows, but never past the top of the text box. */
    private void showPrepareButton() {
        if (reportPanel == null || reportPrepare == null || reportField == null) return;
        int buttonBottom = reportPanel.getTop() + reportPrepare.getBottom() + Theme.dpi(this, 8);
        int fieldTop = reportPanel.getTop() + reportField.getTop() - Theme.dpi(this, 24);
        int target = Math.min(buttonBottom - scroll.getHeight(), fieldTop);
        if (target > scroll.getScrollY()) scroll.smoothScrollTo(0, target);
    }

    private void prepareReport() {
        if (reportBuilding) return;
        reportBuilding = true;
        reportBuilt = null;
        reportError = null;
        if (reportPrepare != null) {
            reportPrepare.setText(T.t("report.preparing"), null);
            reportPrepare.setEnabled(false);
        }
        final android.content.Context app = getApplicationContext();
        final String message = reportMessage;
        final List<Uri> photos = new ArrayList<>(reportPhotos);
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            File f = null;
            Exception err = null;
            try {
                f = BugReport.build(app, message, photos);
            } catch (Exception e) {
                err = e;
            }
            final File built = f;
            final Exception error = err;
            main.post(() -> {
                reportBuilt = built;
                reportError = error;
                reportBuilding = false;
                if (resumed != null) resumed.deliverReport();
            });
        }, "bugreport").start();
    }

    /** A finished build: the save dialog, or the reason it failed (the inputs stay). */
    private void deliverReport() {
        if (reportBuilding) return;
        Exception err = reportError;
        File built = reportBuilt;
        reportError = null;
        reportBuilt = null;
        if (err != null) {
            String msg = err instanceof com.factsofplay.dungeonrush.engine.BugBundle.TooLargeException ? T.t("report.toolarge")
                    : T.t("report.fail", err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName());
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            reportScroll = true;
            render();
        } else if (built != null) {
            reportFile = built;
            try {
                reportScroll = true;
                startActivityForResult(BugReport.saveIntent(built), REQ_SAVE);
            } catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(this, T.t("report.fail", String.valueOf(e.getMessage())), Toast.LENGTH_LONG).show();
                render();
            }
        }
    }

    /** The save dialog returned: copy the file there, then open the GitHub issue page right away. */
    private void onReportSaved(int res, Intent data) {
        final File f = reportFile;
        if (res != RESULT_OK || data == null || data.getData() == null || f == null || !f.isFile()) {
            Toast.makeText(this, T.t("report.notsaved"), Toast.LENGTH_LONG).show();
            return;
        }
        final Uri dest = data.getData();
        final android.content.Context app = getApplicationContext();
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        // up to 24 MB to copy: off the main thread
        new Thread(() -> {
            Exception err = null;
            try {
                BugReport.saveTo(app, f, dest);
            } catch (Exception e) {
                err = e;
            }
            final Exception error = err;
            main.post(() -> {
                MainActivity a = resumed != null ? resumed : this;
                if (error != null) {
                    Toast.makeText(app, T.t("report.fail", String.valueOf(error.getMessage())), Toast.LENGTH_LONG).show();
                    return;
                }
                a.reportSavedName = a.displayName(dest, f.getName());
                a.reportFile = null;
                f.delete();
                a.reportScroll = true;
                a.render();
                try {
                    a.startActivity(BugReport.issueIntent(a));
                } catch (android.content.ActivityNotFoundException e) {
                    Toast.makeText(app, T.t("report.nobrowser", BugReport.issueUrl(app)), Toast.LENGTH_LONG).show();
                }
            });
        }, "bugreport-save").start();
    }

    private String displayName(Uri u, String fallback) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private void onPhotosPicked(int res, Intent data) {
        if (res != RESULT_OK || data == null) return;
        List<Uri> picked = new ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) picked.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) picked.add(data.getData());
        for (Uri u : picked) if (u != null && !reportPhotos.contains(u)) reportPhotos.add(u);
    }


    // ---------- first-run tour ----------

    private int tourPage = 0;
    private static final int TOUR_PAGES = 5;

    /**
     * Five pages for a new user (2026-11-30, for F-Droid): the user's language, the game in English, what the app does and
     * from which player level the game opens each feature, the permissions, and how to
     * start. Shown once; the GAME tab can open it again.
     */
    private void tour() {
        LinearLayout p = Views.panel(this, T.t("tour.p" + tourPage + ".title"));
        switch (tourPage) {
            case 0: {
                p.addView(dim(T.t("tour.p0.text"), 14), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 12));
                p.addView(new OutlinedLabel(this, T.t("tour.lang"), 16, true, Color.WHITE), Views.margins(Views.lp(-2, -2), this, 0, 0, 0, 6));
                for (int i = 0; i < T.CODES.length; i += 2) {
                    LinearLayout r = Views.row(this);
                    for (int j = i; j < i + 2 && j < T.CODES.length; j++) {
                        final int l = j;
                        GameButton g = new GameButton(this, T.NAMES[j], j == T.lang() ? GameButton.Style.GREEN : GameButton.Style.GRAY).textSize(15);
                        g.setOnClickListener(v -> { Store.setLang(this, l); render(); });
                        r.addView(g, Views.margins(Views.weight(1), this, j == i ? 0 : 4, 0, j == i ? 4 : 0, 0));
                    }
                    p.addView(r, Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 6));
                }
                break;
            }
            case 1:
                p.addView(dim(T.t("tour.p1.text"), 14), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
                p.addView(new OutlinedLabel(this, T.t("tour.p1.how"), 16, true, Theme.YELLOW), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
                p.addView(dim(T.t("tour.p1.why"), 12));
                break;
            case 2: {
                p.addView(dim(T.t("tour.p2.text"), 13), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
                // the player level the game opens each feature at; 0 = from the start
                Object[][] f = {{"pick", 0}, {"auto", 0}, {"gear", 0}, {"pets", 5}, {"mastery", 6}, {"pvp", 15}, {"cape", 15}, {"clan", 20}};
                for (Object[] e : f) {
                    LinearLayout r = Views.row(this);
                    r.addView(new OutlinedLabel(this, T.t("tour.f." + e[0]), 15, true, Color.WHITE), Views.weight(1));
                    int lv = (Integer) e[1];
                    r.addView(Views.badge(this, lv == 0 ? T.t("tour.lvl.start") : T.t("tour.lvl", lv), lv == 0 ? Theme.TILE : darker(Theme.YELLOW), 12));
                    p.addView(r, Views.margins(Views.lp(-1, -2), this, 0, 6, 0, 2));
                    p.addView(dim(T.t("tour.f." + e[0] + ".d"), 12));
                }
                break;
            }
            case 3: {
                p.addView(dim(T.t("tour.p3.text"), 13), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 8));
                boolean overlayOk = Settings.canDrawOverlays(this);
                perm(p, "overlay", overlayOk, () -> startActivity(new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
                perm(p, "capture", false, null);
                perm(p, "usage", ForegroundTracker.hasAccess(this), () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
                perm(p, "acc", TapService.instance != null, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
                break;
            }
            default:
                p.addView(dim(T.t("tour.p4.text"), 14), Views.margins(Views.lp(-1, -2), this, 0, 0, 0, 10));
                p.addView(dim(T.t("tour.p4.data"), 13));
        }
        LinearLayout nav = Views.row(this);
        if (tourPage > 0) {
            GameButton back = new GameButton(this, T.t("tour.back"), GameButton.Style.GRAY).textSize(15);
            back.setOnClickListener(v -> { tourPage--; render(); });
            nav.addView(back, Views.margins(Views.weight(1), this, 0, 0, 5, 0));
        } else {
            GameButton skip = new GameButton(this, T.t("tour.skip"), GameButton.Style.GRAY).textSize(15);
            skip.setOnClickListener(v -> finishTour());
            nav.addView(skip, Views.margins(Views.weight(1), this, 0, 0, 5, 0));
        }
        boolean last = tourPage == TOUR_PAGES - 1;
        GameButton next = new GameButton(this, T.t(last ? "tour.done" : "tour.next"), GameButton.Style.GREEN).textSize(15);
        next.setOnClickListener(v -> { if (last) finishTour(); else { tourPage++; render(); } });
        nav.addView(next, Views.margins(Views.weight(1), this, 5, 0, 0, 0));
        p.addView(nav, Views.margins(Views.lp(-1, -2), this, 0, 14, 0, 0));
        TextView pg = dim((tourPage + 1) + " / " + TOUR_PAGES, 12);
        pg.setGravity(Gravity.CENTER);
        p.addView(pg, Views.margins(Views.lp(-1, -2), this, 0, 8, 0, 0));
        root.addView(p);
    }

    /** One permission of the tour: what it is for, ✓ when given, else the button that opens its setting. */
    private void perm(LinearLayout p, String id, boolean ok, Runnable open) {
        LinearLayout r = Views.row(this);
        r.addView(new OutlinedLabel(this, (ok ? "✓ " : "") + T.t("tour.perm." + id), 15, true, ok ? Theme.UP : Color.WHITE), Views.weight(1));
        p.addView(r, Views.margins(Views.lp(-1, -2), this, 0, 8, 0, 2));
        p.addView(dim(T.t("tour.perm." + id + ".d"), 12));
        if (!ok && open != null) {
            GameButton g = new GameButton(this, T.t("tour.perm.give"), GameButton.Style.YELLOW).textSize(14);
            g.setOnClickListener(v -> open.run());
            p.addView(g, Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 0));
        }
    }

    private void finishTour() {
        Store.setTourDone(this, true);
        tourPage = 0;
        tab = 0;
        render();
    }

    private TextView dim(String s, float sp) {
        return Views.text(this, s, sp, false, Theme.TEXT_DIM);
    }

    // ---------- what the app knows of the user yet ----------

    /**
     * What the app has read of the user's build and what to open in the game for the rest: a new user sees it fill up.
     * Hidden once everything was read.
     */
    private void setupPanel() {
        com.factsofplay.dungeonrush.engine.Build b = Store.load(this);
        Facts facts = new Facts(this);
        int items = facts.gearRead;   // the example gear is not the player's
        boolean pets = !b.pets.isEmpty(), runes = facts.runesOn, forge = Store.forgeLevel(this) > 0;
        boolean mastery = Store.maxItemLevel(this) > 0 && Store.moveMasteryKnown(this);
        if (items >= Slot.values().length && pets && runes && forge && mastery) return;
        LinearLayout p = Views.panel(this, T.t("setup.title"));
        setupRow(p, items >= Slot.values().length, T.t("setup.gear", items, Slot.values().length), T.t("setup.gear.d"));
        setupRow(p, pets, T.t("setup.pets"), T.t("setup.pets.d"));
        setupRow(p, runes, T.t("setup.runes"), T.t("setup.runes.d"));
        setupRow(p, forge, T.t("setup.forge"), T.t("setup.forge.d"));
        setupRow(p, mastery, T.t("setup.mastery"), T.t("setup.mastery.d"));
        root.addView(p);
        gap(12);
    }

    private void setupRow(LinearLayout p, boolean ok, String what, String how) {
        p.addView(Views.text(this, (ok ? "✓ " : "• ") + what, 13, true, ok ? Theme.UP : Color.WHITE),
                Views.margins(Views.lp(-1, -2), this, 0, 4, 0, 0));
        if (!ok) p.addView(dim(how, 11), Views.margins(Views.lp(-1, -2), this, 14, 1, 0, 2));
    }

    /** Language and the tour again. */
    private void appPanel() {
        LinearLayout p = Views.panel(this, T.t("app.title"));
        LinearLayout r = Views.row(this);
        GameButton lang = new GameButton(this, T.NAMES[T.lang()], GameButton.Style.GRAY).textSize(15);
        lang.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle(T.t("tour.lang"))
                .setItems(T.NAMES, (d, which) -> { Store.setLang(this, which); render(); })
                .show());
        GameButton tourBtn = new GameButton(this, T.t("app.tour"), GameButton.Style.GRAY).textSize(15);
        tourBtn.setOnClickListener(v -> { Store.setTourDone(this, false); tourPage = 0; render(); });
        r.addView(lang, Views.margins(Views.weight(1), this, 0, 0, 5, 0));
        r.addView(tourBtn, Views.margins(Views.weight(1), this, 5, 0, 0, 0));
        p.addView(r);
        p.addView(dim(T.t("app.english"), 11), Views.margins(Views.lp(-1, -2), this, 0, 8, 0, 0));
        root.addView(p);
        gap(12);
    }

    // ---------- start / permissions ----------

    private void start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, T.t("toast.overlayfirst"), Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !askedNotif
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askedNotif = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_NOTIF) start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PHOTOS) { onPhotosPicked(res, data); return; }
        if (req == REQ_SAVE) { onReportSaved(res, data); return; }
        if (req != REQ_CAPTURE) return;
        if (res != RESULT_OK || data == null) {
            Toast.makeText(this, T.t("toast.nocapture"), Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(this, CaptureService.class)
                .putExtra(CaptureService.EXTRA_CODE, res)
                .putExtra(CaptureService.EXTRA_DATA, data);
        startForegroundService(i);
        Toast.makeText(this, T.t("toast.started"), Toast.LENGTH_SHORT).show();
        moveTaskToBack(true);
    }
}
