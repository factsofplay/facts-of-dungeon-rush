package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Single-line label with the game's thick black text outline. */
public class OutlinedLabel extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String text = "";
    private float stroke;
    private boolean center = false;
    private boolean fit = false;

    public OutlinedLabel(Context c, String text, float sizeSp, boolean heavy, int color) {
        super(c);
        this.text = text;
        fill.setTypeface(heavy ? Theme.heavy(c) : Theme.semi(c));
        fill.setTextSize(sizeSp * c.getResources().getDisplayMetrics().scaledDensity);
        fill.setColor(color);
        stroke = Math.max(Theme.dp(c, 2.5f), fill.getTextSize() * 0.16f);
    }

    public OutlinedLabel centered() {
        center = true;
        return this;
    }

    /** Shrinks the text when it is wider than the space it gets (narrow phones, large font settings). */
    public OutlinedLabel fit() {
        fit = true;
        return this;
    }

    public void setText(String t) {
        text = t == null ? "" : t;
        requestLayout();
        invalidate();
    }

    public void setColor(int color) {
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        Paint.FontMetrics fm = fill.getFontMetrics();
        int w = (int) Math.ceil(fill.measureText(text) + stroke * 2) + getPaddingLeft() + getPaddingRight();
        int h = (int) Math.ceil(fm.descent - fm.ascent + stroke) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas cv) {
        Paint p = fill;
        float st = stroke;
        float tw = p.measureText(text);
        float room = getWidth() - getPaddingLeft() - getPaddingRight() - stroke * 2;
        if (fit && tw > room && room > 0) {
            float k = room / tw;
            p = new Paint(fill);
            p.setTextSize(fill.getTextSize() * k);
            st = stroke * k;
            tw = p.measureText(text);
        }
        Paint.FontMetrics fm = p.getFontMetrics();
        float x = center ? (getWidth() - tw) / 2f : getPaddingLeft() + st;
        float y = (getHeight() - (fm.descent - fm.ascent)) / 2f - fm.ascent;
        Theme.outlinedText(cv, text, x, y, p, st);
    }
}
