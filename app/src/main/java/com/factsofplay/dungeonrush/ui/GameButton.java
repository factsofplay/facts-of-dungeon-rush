package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Chunky button like the game's "Choose": black outline, darker bottom edge,
 * the face sinks into the edge while pressed.
 */
public class GameButton extends View {
    public enum Style { BLUE, GREEN, RED, YELLOW, GRAY }

    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text;
    private String subText;
    private final Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean down;
    private final float edge, border, radius, stroke;
    private Style style;
    private android.graphics.Bitmap icon;
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    public GameButton(Context c, String text, Style style) {
        super(c);
        this.text = text;
        edge = Theme.dp(c, 5);
        border = Theme.dp(c, 3);
        radius = Theme.dp(c, 12);
        outline.setColor(Theme.OUTLINE);
        gloss.setColor(Color.argb(55, 255, 255, 255));
        label.setTypeface(Theme.heavy(c));
        label.setTextSize(Theme.dp(c, 17));
        label.setColor(Color.WHITE);
        sub.setTypeface(Theme.semi(c));
        sub.setTextSize(Theme.dp(c, 11));
        sub.setColor(Color.argb(235, 255, 255, 255));
        stroke = Theme.dp(c, 3);
        setStyle(style);
        setClickable(true);
    }

    public GameButton textSize(float dp) {
        label.setTextSize(Theme.dp(getContext(), dp));
        requestLayout();
        return this;
    }

    /** An icon instead of the label (the tab bar). */
    public GameButton icon(android.graphics.Bitmap b) {
        icon = b;
        requestLayout();
        invalidate();
        return this;
    }

    public void setStyle(Style s) {
        style = s;
        int f, sh;
        switch (s) {
            case GREEN: f = Theme.GREEN; sh = Theme.GREEN_SHADE; break;
            case RED: f = Theme.RED; sh = Theme.RED_SHADE; break;
            case YELLOW: f = Theme.YELLOW; sh = Theme.YELLOW_SHADE; break;
            case GRAY: f = Theme.GRAY; sh = Theme.GRAY_SHADE; break;
            default: f = Theme.BLUE; sh = Theme.BLUE_SHADE;
        }
        face.setColor(f);
        shade.setColor(sh);
        invalidate();
    }

    public void setText(String t, String subtitle) {
        text = t;
        subText = subtitle;
        requestLayout();
        invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.45f);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        Context c = getContext();
        int h = Theme.dpi(c, icon != null ? 60 : subText == null ? 52 : 64);
        int w = icon != null ? Theme.dpi(c, 60) : (int) (label.measureText(text) + Theme.dp(c, 36));
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                boolean inside = e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight();
                down = false;
                invalidate();
                if (inside) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                down = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float sink = down ? edge - Theme.dp(getContext(), 1) : 0;
        // outline + dark bottom edge
        cv.drawRoundRect(new RectF(0, sink, w, h), radius, radius, outline);
        cv.drawRoundRect(new RectF(border, border + sink, w - border, h - border), radius - border, radius - border, shade);
        // face
        RectF f = new RectF(border, border + sink, w - border, h - border - edge + sink);
        cv.drawRoundRect(f, radius - border, radius - border, face);
        // gloss band on top
        RectF g = new RectF(f.left + Theme.dp(getContext(), 6), f.top + Theme.dp(getContext(), 4),
                f.right - Theme.dp(getContext(), 6), f.top + (f.height() * 0.38f));
        cv.drawRoundRect(g, radius / 2, radius / 2, gloss);

        if (icon != null) {
            float pad = Theme.dp(getContext(), 5);
            float bw = f.width() - 2 * pad, bh = f.height() - 2 * pad;
            float sc = Math.min(bw / icon.getWidth(), bh / icon.getHeight());
            float iw = icon.getWidth() * sc, ih = icon.getHeight() * sc;
            float ix = f.left + (f.width() - iw) / 2f, iy = f.top + (f.height() - ih) / 2f;
            cv.drawBitmap(icon, new android.graphics.Rect(0, 0, icon.getWidth(), icon.getHeight()), new RectF(ix, iy, ix + iw, iy + ih), iconPaint);
            return;
        }
        // a longer translation shrinks to fit the button (down to 60 %) instead of running over its edges
        Paint lp = label;
        float room = w - Theme.dp(getContext(), 16);
        float tw = label.measureText(text);
        if (tw > room && tw > 0) {
            lp = new Paint(label);
            lp.setTextSize(label.getTextSize() * Math.max(0.6f, room / tw));
        }
        Paint.FontMetrics fm = lp.getFontMetrics();
        float th = fm.descent - fm.ascent;
        float total = subText == null ? th : th + sub.getTextSize() * 1.1f;
        float top = f.top + (f.height() - total) / 2f;
        float tx = (w - lp.measureText(text)) / 2f;
        Theme.outlinedText(cv, text, tx, top - fm.ascent, lp, stroke);
        if (subText != null) {
            Paint.FontMetrics sm = sub.getFontMetrics();
            String s = ellipsize(subText, sub, w - Theme.dp(getContext(), 20));
            float sx = (w - sub.measureText(s)) / 2f;
            Theme.outlinedText(cv, s, sx, top + th - sm.ascent * 0.95f, sub, Theme.dp(getContext(), 2));
        }
    }

    private static String ellipsize(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        while (s.length() > 1 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
}
