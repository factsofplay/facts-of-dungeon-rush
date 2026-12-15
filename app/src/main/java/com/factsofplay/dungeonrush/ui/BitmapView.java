package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

/** A bitmap fitted into the view, keeping its aspect ratio; optionally a rune chip on its bottom right corner. */
public class BitmapView extends View {
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint chipFill = new Paint(Paint.ANTI_ALIAS_FLAG), chipLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String chip;

    public BitmapView(Context c, Bitmap b) {
        super(c);
        bitmap = b;
    }

    /** "+7" in a rounded chip of the given colour, like the game's rune chips. */
    public BitmapView chip(String text, int color) {
        chip = text;
        Context c = getContext();
        chipFill.setColor(color);
        chipLine.setColor(Theme.OUTLINE);
        chipText.setTypeface(Theme.heavy(c));
        chipText.setTextSize(Theme.dp(c, 11));
        chipText.setColor(Color.WHITE);
        invalidate();
        return this;
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (bitmap != null) {
            float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom();
            float s = Math.min(w / bitmap.getWidth(), h / bitmap.getHeight());
            float bw = bitmap.getWidth() * s, bh = bitmap.getHeight() * s;
            float x = getPaddingLeft() + (w - bw) / 2f, y = getPaddingTop() + (h - bh) / 2f;
            cv.drawBitmap(bitmap, new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight()), new RectF(x, y, x + bw, y + bh), paint);
        }
        if (chip == null) return;
        Context c = getContext();
        float border = Theme.dp(c, 2), ch = Theme.dp(c, 17), cw = Math.max(ch * 1.5f, chipText.measureText(chip) + Theme.dp(c, 12));
        RectF r = new RectF(getWidth() - cw, getHeight() - ch, getWidth(), getHeight());
        float rad = ch / 2f;
        cv.drawRoundRect(r, rad, rad, chipLine);
        cv.drawRoundRect(new RectF(r.left + border, r.top + border, r.right - border, r.bottom - border), rad - border, rad - border, chipFill);
        // centred on the glyphs themselves, not on the font's line box (Baloo's box is far from its digits)
        Rect g = new Rect();
        chipText.getTextBounds(chip, 0, chip.length(), g);
        float tx = r.centerX() - g.exactCenterX(), ty = r.centerY() - g.exactCenterY();
        Theme.outlinedText(cv, chip, tx, ty, chipText, Theme.dp(c, 2.2f));
    }
}
