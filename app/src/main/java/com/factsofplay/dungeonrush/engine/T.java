package com.factsofplay.dungeonrush.engine;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The app's texts in its 10 languages (the game's 10, English first and the default). Only what the user reads on
 * screen goes through here; the log and the report stay English (2026-11-30, the maintainer's choice) so a report reads the same
 * whatever language the phone shows. Game words (Pick One, Choose, stat and item names) stay English in every
 * language: the game must be English for the app to read it, so they match what the user sees in the game.
 *
 * Texts are in {@link Strings}; "{0}", "{1}" mark the arguments (their order may change between languages).
 * Numbers keep the game's dot decimals in every language (the game shows "+77.79%"); only the percent sign moves.
 */
public final class T {
    private T() { }

    public static final String[] CODES = {"en", "tr", "ar", "fr", "de", "it", "ja", "ko", "es", "pt"};
    /** Each language in its own name, for the picker. */
    public static final String[] NAMES = {"English", "Türkçe", "العربية", "Français", "Deutsch", "Italiano", "日本語", "한국어", "Español", "Português"};
    public static final int EN = 0, TR = 1, AR = 2;

    private static volatile int lang = EN;
    private static final Map<String, String[]> TABLE = new HashMap<>();
    static {
        for (String[] row : Strings.ROWS) {
            if (TABLE.put(row[0], row) != null) throw new IllegalStateException("duplicate text key " + row[0]);
        }
    }

    public static int lang() { return lang; }

    public static void setLang(int l) { lang = l < 0 || l >= CODES.length ? EN : l; }

    /** The language index of a code ("de"), English for an unknown one. */
    public static int index(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return EN;
    }

    /** Arabic is written right to left. */
    public static boolean rtl() { return lang == AR; }

    public static Locale locale() { return locale(lang); }

    public static Locale locale(int l) { return new Locale(CODES[l]); }

    /** Upper case by the rules of the shown language (Turkish i → İ). */
    public static String upper(String s) { return s == null ? null : s.toUpperCase(locale()); }

    public static boolean has(String key) { return TABLE.containsKey(key); }

    /** The text in the shown language. */
    public static String t(String key, Object... args) { return in(lang, key, args); }

    /** The text in English (the log, the report). */
    public static String en(String key, Object... args) { return in(EN, key, args); }

    public static String in(int l, String key, Object... args) {
        String[] row = TABLE.get(key);
        String s = row == null ? key : row[1 + l] == null || row[1 + l].isEmpty() ? row[1] : row[1 + l];
        if (args == null || args.length == 0) return s;
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' && i + 2 < s.length() && Character.isDigit(s.charAt(i + 1)) && s.charAt(i + 2) == '}') {
                int k = s.charAt(i + 1) - '0';
                out.append(k < args.length ? render(l, args[k]) : "");
                i += 2;
            } else out.append(c);
        }
        return out.toString();
    }

    private static String render(int l, Object a) {
        if (a instanceof Msg) return ((Msg) a).in(l);
        if (a instanceof Pct) return ((Pct) a).in(l);
        return String.valueOf(a);
    }

    // ---------- percents ----------

    /** "39%" in the shown language ("%39" in Turkish, "39 %" in French / German / Spanish). */
    public static String pct(double fraction) { return pct(lang, fraction, 0, false); }

    /** One decimal: "12.5%". */
    public static String pct1(double fraction) { return pct(lang, fraction, 1, false); }

    /** Signed, one decimal: "+5.0%", "−2.3%". */
    public static String spct1(double fraction) { return pct(lang, fraction, 1, true); }

    public static String pct(int l, double fraction, int decimals, boolean signed) {
        double v = fraction * 100;
        String num = String.format(Locale.US, "%." + decimals + "f", Math.abs(v));
        // "-0" / "+0.0": no sign on a zero
        boolean zero = Double.parseDouble(num) == 0;
        String sign = !signed || zero ? (v < 0 && !zero ? "−" : "") : v < 0 ? "−" : "+";
        switch (CODES[l]) {
            case "tr": return sign + "%" + num;
            case "fr": case "de": case "es": return sign + num + " %";
            default: return sign + num + "%";
        }
    }

    /** A percent argument of a {@link Msg}, formatted in the language the message is shown in. */
    public static final class Pct {
        final double fraction;
        final int decimals;
        final boolean signed;
        Pct(double f, int d, boolean s) { fraction = f; decimals = d; signed = s; }
        String in(int l) { return pct(l, fraction, decimals, signed); }
        @Override public String toString() { return in(EN); }
    }

    public static Pct p(double fraction) { return new Pct(fraction, 0, false); }
    public static Pct p1(double fraction) { return new Pct(fraction, 1, false); }
    public static Pct sp1(double fraction) { return new Pct(fraction, 1, true); }
    public static Pct sp(double fraction) { return new Pct(fraction, 0, true); }
    public static Pct p2(double fraction) { return new Pct(fraction, 2, false); }

    // ---------- messages for both the screen and the log ----------

    /** A text and its arguments, rendered on screen in the user's language and in the log in English. */
    public static final class Msg {
        final String key;
        final Object[] args;
        Msg(String key, Object[] args) { this.key = key; this.args = args; }
        public String in(int l) {
            if (key != null) return T.in(l, key, args);
            StringBuilder sb = new StringBuilder();   // a list: its items joined
            for (Object o : args) sb.append(sb.length() > 0 ? ", " : "").append(render(l, o));
            return sb.toString();
        }
        public String en() { return in(EN); }
        public String loc() { return in(lang); }
        @Override public String toString() { return en(); }
    }

    public static Msg m(String key, Object... args) { return new Msg(key, args); }

    /** Items (texts or messages) joined with ", " in the language shown. */
    public static Msg list(java.util.List<?> items) { return new Msg(null, items.toArray()); }
}
