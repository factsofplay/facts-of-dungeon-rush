package android.graphics;

/** Stands in for Android's class in the unit tests: the colours of the overlay's tags (ui/Theme). */
public final class Color {
    private Color() { }

    public static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000, TRANSPARENT = 0;

    public static int rgb(int r, int g, int b) { return argb(255, r, g, b); }

    public static int argb(int a, int r, int g, int b) { return a << 24 | r << 16 | g << 8 | b; }

    public static int red(int c) { return c >> 16 & 255; }

    public static int green(int c) { return c >> 8 & 255; }

    public static int blue(int c) { return c & 255; }
}
