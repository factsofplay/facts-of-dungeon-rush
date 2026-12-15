package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * An item card in its rarity's colour, drawn in code: a black outline, a darker bottom edge, a face that darkens
 * downwards, a soft light behind the icon and a gloss band. The three top rarities get a moving pattern over the face:
 *   Ancient   diamonds, one tile right and down in 5 s
 *   Immortal  waves,    one tile left in 3 s
 *   Divine    sparks,   one tile up in 4 s
 * all linear and looping. The pattern only moves while the card is drawn: each frame asks for the next one.
 */
public final class RarityCard extends Drawable {
    private static final String[] NAMES = {"common", "uncommon", "rare", "epic", "legendary", "mythic", "artifact",
            "ancient", "immortal", "divine", "ultimate"};
    private static final int NONE = 0, DIAMONDS = 1, WAVES = 2, SPARKS = 3;
    private static final float PATTERN_ALPHA = 0.28f;
    private static final Map<String, Bitmap> TILES = new HashMap<>();

    private final float density, radius, outline, edge;
    private final int color, kind;
    private final Bitmap tile;
    private final float stepX, stepY;
    private final long periodMs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint patternPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final Path clip = new Path();
    private final RectF outer = new RectF(), inner = new RectF(), face = new RectF(), gloss = new RectF();
    private Shader faceShader, haloShader;
    private final Runnable tick = this::invalidateSelf;
    private int alpha = 255;

    /** Tier 1..11 of a rarity name, 0 if unknown. */
    public static int tier(String rarity) {
        String k = rarity == null ? "" : rarity.toLowerCase(Locale.US).trim();
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(k)) return i + 1;
        return 0;
    }

    /** Null when the rarity is unknown. */
    public static RarityCard of(Context c, String rarity) {
        int t = tier(rarity);
        if (t == 0) return null;
        int color = t == 11 ? Theme.rarityTile(rarity) : Theme.rarity(rarity);
        int kind = t == 8 ? DIAMONDS : t == 9 ? WAVES : t == 10 ? SPARKS : NONE;
        return new RarityCard(c, color, kind);
    }

    private RarityCard(Context c, int color, int kind) {
        this.color = color;
        this.kind = kind;
        density = c.getResources().getDisplayMetrics().density;
        radius = 14 * density;
        outline = 2.5f * density;
        edge = 5 * density;
        switch (kind) {
            case DIAMONDS: stepX = 20 * density; stepY = 20 * density; periodMs = 5000; break;
            case WAVES: stepX = -32 * density; stepY = 0; periodMs = 3000; break;
            case SPARKS: stepX = 0; stepY = -28 * density; periodMs = 4000; break;
            default: stepX = 0; stepY = 0; periodMs = 1;
        }
        tile = kind == NONE ? null : tile(kind, density);
        if (tile != null) patternPaint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    /** One repeat of a pattern, white, at the screen's density; made once per pattern. */
    private static synchronized Bitmap tile(int kind, float density) {
        String key = kind + "@" + density;
        Bitmap cached = TILES.get(key);
        if (cached != null) return cached;
        float w = kind == DIAMONDS ? 20 : kind == WAVES ? 32 : 28;
        float h = kind == DIAMONDS ? 20 : kind == WAVES ? 12 : 28;
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * density)), Math.max(1, Math.round(h * density)),
                Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.scale(b.getWidth() / w, b.getHeight() / h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        Path path = new Path();
        if (kind == DIAMONDS) {
            path.moveTo(10, 2); path.lineTo(18, 10); path.lineTo(10, 18); path.lineTo(2, 10); path.close();
        } else if (kind == WAVES) {
            path.moveTo(0, 6); path.cubicTo(4, 2, 12, 2, 16, 6); path.cubicTo(20, 10, 28, 10, 32, 6);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f);
            p.setStrokeCap(Paint.Cap.ROUND);
        } else {
            plus(path, 7, 7);
            plus(path, 21, 21);
        }
        cv.drawPath(path, p);
        TILES.put(key, b);
        return b;
    }

    /** A plus sign 8 units wide, 2 thick, centred on (cx, cy). */
    private static void plus(Path p, float cx, float cy) {
        p.addRect(cx - 1, cy - 4, cx + 1, cy + 4, Path.Direction.CW);
        p.addRect(cx - 4, cy - 1, cx - 1, cy + 1, Path.Direction.CW);
        p.addRect(cx + 1, cy - 1, cx + 4, cy + 1, Path.Direction.CW);
    }

    private static int scale(int c, float f) {
        return Color.rgb(Math.round(Color.red(c) * f), Math.round(Color.green(c) * f), Math.round(Color.blue(c) * f));
    }

    private static int withAlpha(int c, float a) {
        return Color.argb(Math.round(255 * a), Color.red(c), Color.green(c), Color.blue(c));
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        outer.set(bounds);
        inner.set(outer.left + outline, outer.top + outline, outer.right - outline, outer.bottom - outline);
        face.set(inner.left, inner.top, inner.right, Math.max(inner.top + 1, inner.bottom - edge));
        gloss.set(outer.left + 8 * density, outer.top + 6 * density, outer.right - 8 * density,
                Math.max(outer.top + 6 * density, Math.min(outer.top + 28 * density, face.bottom - 6 * density)));
        faceShader = new LinearGradient(0, face.top, 0, face.bottom, color, scale(color, 0.82f), Shader.TileMode.CLAMP);
        // soft light behind the icon, at the top left of the content
        haloShader = new RadialGradient(outer.left + 35 * density, outer.top + 37 * density, 34 * density,
                withAlpha(Color.WHITE, 0.45f), withAlpha(Color.WHITE, 0f), Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas cv) {
        if (outer.width() <= 0 || outer.height() <= 0 || faceShader == null) return;
        float r = Math.min(radius, Math.min(outer.width(), outer.height()) / 2f);
        float ri = Math.max(0, r - outline);
        // black outline, then the darker bottom edge that shows under the face
        paint.setShader(null);
        paint.setColor(Theme.OUTLINE);
        paint.setAlpha(alpha);
        cv.drawRoundRect(outer, r, r, paint);
        paint.setColor(scale(color, 0.62f));
        paint.setAlpha(alpha);
        cv.drawRoundRect(inner, ri, ri, paint);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(faceShader);
        cv.drawRoundRect(face, ri, ri, paint);
        paint.setShader(haloShader);
        cv.drawRoundRect(face, ri, ri, paint);
        paint.setShader(null);

        boolean moving = tile != null;
        if (moving) {
            float phase = (SystemClock.uptimeMillis() % periodMs) / (float) periodMs;
            clip.reset();
            clip.addRoundRect(face, ri, ri, Path.Direction.CW);
            cv.save();
            cv.clipPath(clip);
            matrix.setTranslate(face.left + phase * stepX, face.top + phase * stepY);
            patternPaint.getShader().setLocalMatrix(matrix);
            patternPaint.setAlpha(Math.round(alpha * PATTERN_ALPHA));
            cv.drawRect(face, patternPaint);
            cv.restore();
        }

        // gloss band along the top
        paint.setColor(withAlpha(Color.WHITE, 0.22f * alpha / 255f));
        cv.drawRoundRect(gloss, 9 * density, 9 * density, paint);

        if (moving) {
            // the next frame is asked for only from draw(): a card that is not drawn (another tab, the app in the
            // background) stops asking, and a frame still pending only invalidates a view that is not drawn
            unscheduleSelf(tick);
            scheduleSelf(tick, SystemClock.uptimeMillis() + 33);   // about 30 fps
        }
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
        patternPaint.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
