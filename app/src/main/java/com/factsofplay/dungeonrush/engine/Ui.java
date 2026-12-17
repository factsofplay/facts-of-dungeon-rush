package com.factsofplay.dungeonrush.engine;

/**
 * The game's UI scale (2026-11-28): the UI scales with the screen (reference resolution 1080 x 1920, matched on
 * height), i.e. by the screen's HEIGHT (one canvas unit = height / 1920 px), and the popups are centred (the profile
 * and item popups: anchored to the middle, 678.9 units wide; measured 900 px on the 1182 x 2576 screen = 1.33 px per unit).
 *
 * The parsers' sizes were measured as fractions of the width on 1182 x 2576 screens. On a phone of the same shape
 * (the maintainer's 1272 x 2772 too) that is the same thing; on a wider screen (a tablet, 1600 x 2560) the UI is narrower than the
 * screen and a width fraction is wrong. Sizes go through w() and horizontal positions through x(): fractions of the
 * 1182 px reference screen turned into canvas units (x 881 = 1182 / (2576 / 1920)), then into this screen's pixels.
 *
 * The screen's height comes with each frame (screen()); without it (tests with OCR boxes only) the width stands in
 * for it as on a reference-shaped screen, which is what the parsers did before.
 */
public final class Ui {
    private Ui() {}

    /** Reference height (the UI is matched on height). */
    public static final double REF_H = 1920;
    /** The width of the 1182 x 2576 reference screen in canvas units. */
    public static final double REF_UNITS_W = 1182 / (2576 / REF_H);

    private static volatile int sw, sh;

    /** The frame's size (set before the parsers run). */
    public static void screen(int w, int h) {
        sw = w;
        sh = h;
    }

    /** The frame's height from screen() (0 before it is known). */
    public static int screenH() {
        return sh;
    }

    /** The frame's width from screen(), or the given guess (e.g. twice a centred title's x) before it is known. */
    public static int width(int guess) {
        return sw > 0 && sh > 0 ? sw : guess;
    }

    /** Pixels per canvas unit on a screen this wide (its height known from screen(), else a reference shape). */
    public static double unit(int screenW) {
        if (screenW == sw && sh > 0) return sh / REF_H;
        return screenW / REF_UNITS_W;
    }

    /** A size measured as a fraction of the width of the 1182 px reference screen, in this screen's pixels. */
    public static float w(double frac, int screenW) {
        return (float) (frac * REF_UNITS_W * unit(screenW));
    }

    /** A horizontal position measured as a fraction of the reference screen's width, on this screen (centred UI). */
    public static float x(double frac, int screenW) {
        return (float) (screenW / 2.0 + (frac - 0.5) * REF_UNITS_W * unit(screenW));
    }

    /** Scale of text and glyphs against the 1182 x 2576 screen. */
    public static double k(int screenW) {
        return unit(screenW) * REF_UNITS_W / 1182.0;
    }
}
