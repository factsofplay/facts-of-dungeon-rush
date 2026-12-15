package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.TextPaint;
import android.widget.TextView;

/** Wrapping text with the game's black outline (OutlinedLabel is one line only). */
public class OutlinedText extends TextView {
    private final float stroke;

    public OutlinedText(Context c, String s, float sizeSp, boolean heavy, int color, float strokeDp) {
        super(c);
        setText(s);
        setTextSize(sizeSp);
        setTypeface(heavy ? Theme.heavy(c) : Theme.semi(c));
        setTextColor(color);
        setLineSpacing(0, 0.95f);
        setIncludeFontPadding(false);
        stroke = Theme.dp(c, strokeDp);
        int p = (int) Math.ceil(stroke / 2);
        setPadding(p, p, p, p);   // room for the outline at the edges
    }

    @Override
    protected void onDraw(Canvas cv) {
        Layout l = getLayout();
        if (l != null) {
            TextPaint p = getPaint();
            int color = p.getColor();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(Theme.OUTLINE);
            cv.save();
            cv.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
            l.draw(cv);
            cv.restore();
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(0);
            p.setColor(color);
        }
        super.onDraw(cv);
    }
}
