package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** The game's dark background with a faint square grid. */
public class GridBackground extends Drawable {
    private final Paint bg = new Paint();
    private final Paint line = new Paint();
    private final float cell;

    public GridBackground(Context c) {
        bg.setColor(Theme.BG);
        line.setColor(Theme.GRID);
        line.setStrokeWidth(Theme.dp(c, 1.5f));
        cell = Theme.dp(c, 30);
    }

    @Override
    public void draw(Canvas cv) {
        Rect b = getBounds();
        cv.drawRect(b, bg);
        for (float x = b.left; x < b.right; x += cell) cv.drawLine(x, b.top, x, b.bottom, line);
        for (float y = b.top; y < b.bottom; y += cell) cv.drawLine(b.left, y, b.right, y, line);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
