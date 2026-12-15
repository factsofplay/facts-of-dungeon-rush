package com.factsofplay.dungeonrush.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import com.factsofplay.dungeonrush.R;
import com.factsofplay.dungeonrush.engine.Slot;
import java.util.HashMap;
import java.util.Map;

/** The app's own vector icons (res/drawable), drawn once into bitmaps for views that take a Bitmap. */
public final class VectorIcons {
    private VectorIcons() {}

    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    /** The icon of an equipment slot. */
    public static int slot(Slot s) {
        switch (s) {
            case WEAPON: return R.drawable.slot_weapon;
            case HELMET: return R.drawable.slot_helmet;
            case GLOVES: return R.drawable.slot_gloves;
            case WINGS: return R.drawable.slot_wings;
            case OFFHAND: return R.drawable.slot_offhand;
            case NECKLACE: return R.drawable.slot_necklace;
            case RING: return R.drawable.slot_ring;
            default: return R.drawable.slot_cloak;
        }
    }

    /** A square bitmap of sizeDp of a vector drawable; null if it cannot be loaded. */
    public static synchronized Bitmap bitmap(Context c, int resId, float sizeDp) {
        int px = Math.max(1, Theme.dpi(c, sizeDp));
        String key = resId + "@" + px;
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Bitmap b = null;
        Drawable d = c.getDrawable(resId);
        if (d != null) {
            b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, px, px);
            d.draw(new Canvas(b));
        }
        CACHE.put(key, b);
        return b;
    }
}
