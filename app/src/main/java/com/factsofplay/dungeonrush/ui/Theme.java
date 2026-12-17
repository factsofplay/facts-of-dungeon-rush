package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import java.util.Locale;

/** Dungeon Rush look: dark grid, chunky black outlines, bold rounded font, rarity colours. */
public final class Theme {
    private Theme() {}

    // Surfaces
    public static final int BG = Color.rgb(20, 20, 22);
    public static final int GRID = Color.rgb(31, 31, 34);
    public static final int PANEL = Color.rgb(43, 43, 46);
    public static final int PANEL_DARK = Color.rgb(30, 30, 32);
    public static final int TILE = Color.rgb(58, 58, 62);
    public static final int OUTLINE = Color.rgb(12, 12, 12);
    public static final int TEXT = Color.WHITE;
    public static final int TEXT_DIM = Color.rgb(170, 170, 176);

    // Accents (taken from the game's buttons and +/- numbers)
    public static final int BLUE = Color.rgb(61, 155, 233), BLUE_SHADE = Color.rgb(31, 103, 174);
    public static final int GREEN = Color.rgb(92, 200, 92), GREEN_SHADE = Color.rgb(47, 138, 53);
    public static final int RED = Color.rgb(240, 90, 90), RED_SHADE = Color.rgb(169, 52, 52);
    public static final int YELLOW = Color.rgb(255, 210, 63), YELLOW_SHADE = Color.rgb(201, 154, 0);
    public static final int GRAY = Color.rgb(120, 120, 126), GRAY_SHADE = Color.rgb(78, 78, 84);
    public static final int UP = Color.rgb(124, 227, 106);
    public static final int DOWN = Color.rgb(255, 107, 107);
    public static final int STAR = Color.rgb(255, 217, 59), STAR_DEEP = Color.rgb(245, 170, 0);

    private static Typeface heavy, semi;

    public static Typeface heavy(Context c) {
        if (heavy == null) heavy = load(c, "fonts/Baloo2-ExtraBold.ttf", Typeface.DEFAULT_BOLD);
        return heavy;
    }

    public static Typeface semi(Context c) {
        if (semi == null) semi = load(c, "fonts/Baloo2-SemiBold.ttf", Typeface.DEFAULT);
        return semi;
    }

    private static Typeface load(Context c, String path, Typeface fallback) {
        try {
            return Typeface.createFromAsset(c.getAssets(), path);
        } catch (Exception e) {
            return fallback;
        }
    }

    public static float dp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    public static int dpi(Context c, float v) {
        return Math.round(dp(c, v));
    }

    /** Rarity colour as the game draws the rarity title. */
    public static int rarity(String r) {
        String k = r == null ? "" : r.toLowerCase(Locale.US).trim();
        switch (k) {
            case "common": return Color.rgb(217, 217, 217);
            case "uncommon": return Color.rgb(232, 207, 160);
            case "rare": return Color.rgb(182, 224, 90);
            case "epic": return Color.rgb(76, 195, 245);
            case "legendary": return Color.rgb(255, 224, 102);
            case "mythic": return Color.rgb(167, 139, 250);
            case "artifact": return Color.rgb(76, 175, 122);
            case "ancient": return Color.rgb(90, 110, 230);
            case "immortal": return Color.rgb(240, 110, 110);
            case "divine": return Color.rgb(255, 190, 70);
            default: return TEXT;
        }
    }

    /** Background of an item's icon tile in the game, by rarity (sampled from the game's tiles); 0 if unknown. */
    public static int rarityTile(String r) {
        String k = r == null ? "" : r.toLowerCase(Locale.US).trim();
        switch (k) {
            case "common": return Color.rgb(202, 202, 202);
            case "uncommon": return Color.rgb(224, 198, 157);
            case "rare": return Color.rgb(181, 224, 92);
            case "epic": return Color.rgb(69, 196, 255);
            case "legendary": return Color.rgb(255, 221, 97);
            case "mythic": return Color.rgb(162, 136, 242);
            case "artifact": return Color.rgb(73, 168, 114);
            case "ancient": return Color.rgb(60, 74, 194);
            case "immortal": return Color.rgb(230, 97, 97);
            case "divine": return Color.rgb(255, 178, 54);
            case "ultimate": return Color.rgb(100, 76, 173);
            default: return 0;
        }
    }

    /** An item card in its rarity's colour, a little darker at the bottom, with the game's black outline. */
    public static GradientDrawable rarityCard(Context c, int color) {
        int dark = Color.rgb(Math.round(Color.red(color) * 0.72f), Math.round(Color.green(color) * 0.72f), Math.round(Color.blue(color) * 0.72f));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color, dark});
        g.setCornerRadius(dp(c, 12));
        g.setStroke(dpi(c, 2.5f), OUTLINE);
        return g;
    }

    /** Rune badge colour: +1/+2 grey, +3..+5 green, +6 and up purple (like the Enchantment screen). */
    public static int rune(int level) {
        if (level >= 6) return Color.rgb(167, 139, 250);
        if (level >= 3) return Color.rgb(166, 224, 90);
        return Color.rgb(207, 207, 207);
    }

    public static GradientDrawable panel(Context c, int fill, float radiusDp, float borderDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dpi(c, borderDp), OUTLINE);
        return g;
    }

    /** Text with a thick black outline, the way the game writes every title and number. */
    public static void outlinedText(Canvas cv, String s, float x, float y, Paint fill, float stroke) {
        Paint p = new Paint(fill);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(OUTLINE);
        cv.drawText(s, x, y, p);
        cv.drawText(s, x, y, fill);
    }

    /** Five-point star with a black outline, rotated like the game's reward stars. */
    public static void star(Canvas cv, float cx, float cy, float r, float rotationDeg, int fill, float stroke) {
        Path path = new Path();
        for (int i = 0; i < 10; i++) {
            double ang = Math.toRadians(rotationDeg - 90 + i * 36);
            float rr = (i % 2 == 0) ? r : r * 0.48f;
            float x = cx + (float) (Math.cos(ang) * rr), y = cy + (float) (Math.sin(ang) * rr);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(stroke);
        s.setStrokeJoin(Paint.Join.ROUND);
        s.setColor(OUTLINE);
        cv.drawPath(path, s);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setColor(fill);
        cv.drawPath(path, f);
        // small highlight like the game's glossy icons
        Paint h = new Paint(Paint.ANTI_ALIAS_FLAG);
        h.setColor(Color.argb(110, 255, 255, 255));
        cv.drawCircle(cx - r * 0.18f, cy - r * 0.22f, r * 0.16f, h);
    }

    /** "+6.1%" / "−8.6%" from a ratio, with the percent sign where the user's language puts it. */
    public static String pct(double ratio) {
        return com.factsofplay.dungeonrush.engine.T.spct1(ratio - 1);
    }

    public static int deltaColor(double ratio) {
        double v = (ratio - 1) * 100;
        if (v > 0.05) return UP;
        if (v < -0.05) return DOWN;
        return TEXT;
    }
}
