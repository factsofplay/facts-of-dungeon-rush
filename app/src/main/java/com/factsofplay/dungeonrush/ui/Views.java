package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.factsofplay.dungeonrush.engine.Item;
import com.factsofplay.dungeonrush.engine.Labels;

import java.util.Locale;
import java.util.Map;

/** Small factories for the game-styled screen pieces. */
public final class Views {
    private Views() {}

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams weight(float wt) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, wt);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, float l, float t, float r, float b) {
        p.setMargins(Theme.dpi(c, l), Theme.dpi(c, t), Theme.dpi(c, r), Theme.dpi(c, b));
        return p;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView text(Context c, String s, float sp, boolean heavy, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(heavy ? Theme.heavy(c) : Theme.semi(c));
        t.setTextColor(color);
        t.setLineSpacing(0, 0.95f);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Dark rounded panel with a thick black border and an outlined title. */
    public static LinearLayout panel(Context c, String title) {
        LinearLayout p = column(c);
        p.setBackground(Theme.panel(c, Theme.PANEL, 18, 3));
        int pad = Theme.dpi(c, 14);
        p.setPadding(pad, Theme.dpi(c, 10), pad, pad);
        if (title != null) {
            OutlinedLabel t = new OutlinedLabel(c, title, 19, true, Color.WHITE);
            p.addView(t, margins(lp(-2, -2), c, 0, 0, 0, 8));
        }
        return p;
    }

    /** Value tile: small grey caption, big outlined number. */
    public static LinearLayout statTile(Context c, String caption, String value, int valueColor) {
        LinearLayout t = column(c);
        t.setBackground(Theme.panel(c, Theme.TILE, 12, 2.5f));
        t.setPadding(Theme.dpi(c, 10), Theme.dpi(c, 6), Theme.dpi(c, 10), Theme.dpi(c, 6));
        t.addView(text(c, caption, 11, false, Theme.TEXT_DIM));
        t.addView(new OutlinedLabel(c, value, 20, true, valueColor));
        return t;
    }

    /** Pill badge like the "+6" rune markers on item icons. */
    public static View badge(Context c, String s, int fill, float sizeSp) {
        OutlinedLabel l = new OutlinedLabel(c, s, sizeSp, true, Color.WHITE).centered();
        l.setBackground(Theme.panel(c, fill, 8, 2));
        l.setPadding(Theme.dpi(c, 7), 0, Theme.dpi(c, 7), 0);
        return l;
    }

    public static String statLines(Item it) {
        StringBuilder sb = new StringBuilder();
        if (it.flatDamage > 0) sb.append(String.format(Locale.US, "Damage %.2fK", it.flatDamage / 1000));
        if (it.flatHealth > 0) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(String.format(Locale.US, "Health %.2fK", it.flatHealth / 1000));
        }
        for (Map.Entry<String, Double> e : it.pct.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(String.format(Locale.US, "%+.2f%% %s", e.getValue(), Labels.tr(e.getKey())).replace("-", "−"));
        }
        return sb.toString();
    }

    /** Item card styled like the game's "Equipped / Found" cards. */
    public static LinearLayout itemCard(Context c, String header, Item it, boolean highlighted) {
        LinearLayout card = column(c);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        android.graphics.drawable.GradientDrawable bg = Theme.panel(c, Theme.PANEL_DARK, 14, 3);
        if (highlighted) bg.setStroke(Theme.dpi(c, 3.5f), Theme.STAR);
        card.setBackground(bg);
        card.setPadding(Theme.dpi(c, 8), Theme.dpi(c, 8), Theme.dpi(c, 8), Theme.dpi(c, 10));
        TextView h = text(c, header, 13, true, Theme.TEXT_DIM);
        h.setGravity(Gravity.CENTER);
        card.addView(h);
        if (it == null) return card;
        if (it.rarity != null && !it.rarity.isEmpty()) {
            OutlinedLabel r = new OutlinedLabel(c, it.rarity, 15, true, Theme.rarity(it.rarity)).centered();
            card.addView(r, lp(-1, -2));
        }
        TextView name = text(c, it.name, 15, true, Theme.rarity(it.rarity));
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(Theme.dp(c, 2), 0, Theme.dp(c, 1), Color.BLACK);
        card.addView(name, margins(lp(-1, -2), c, 0, 4, 0, 4));
        TextView st = text(c, statLines(it), 13, false, Color.WHITE);
        st.setGravity(Gravity.CENTER);
        st.setLineSpacing(Theme.dp(c, 2), 1f);
        card.addView(st, lp(-1, -2));
        return card;
    }

    /** The app's own launcher icon (the adaptive icon, in the launcher's shape), for the header. */
    public static View appIcon(Context c, float sizeDp) {
        android.widget.ImageView v = new android.widget.ImageView(c) {
            @Override
            protected void onMeasure(int w, int h) {
                int s = Theme.dpi(c, sizeDp);
                setMeasuredDimension(s, s);
            }
        };
        v.setImageResource(com.factsofplay.dungeonrush.R.mipmap.ic_launcher);
        v.setContentDescription(null);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** Coloured dot for the running / stopped status. */
    public static View dot(Context c, int color) {
        return new View(c) {
            @Override
            protected void onMeasure(int w, int h) {
                int s = Theme.dpi(c, 14);
                setMeasuredDimension(s, s);
            }

            @Override
            protected void onDraw(Canvas cv) {
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                float r = getWidth() / 2f;
                p.setColor(Theme.OUTLINE);
                cv.drawCircle(r, r, r, p);
                p.setColor(color);
                cv.drawCircle(r, r, r - Theme.dp(c, 2.5f), p);
            }
        };
    }

    public static Typeface mono() {
        return Typeface.MONOSPACE;
    }
}
