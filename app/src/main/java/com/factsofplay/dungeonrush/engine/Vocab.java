package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The closed vocabulary of the game (2026-11-28): every name the screens can show is known (ItemNames,
 * Pets, the rarities). What OCR read is snapped to
 * the one word it stands for, so a misread letter ("lce Javelin [(Range]", "lmmortal", "[Meleo]") no longer reaches
 * the rest of the app.
 *
 * Matching: letters only, lower case; the glyphs ML Kit confuses in the game's font folded together (I / l / 1 / |,
 * c / e, O / 0, rn / m); then edit distance, accepted when it is small for the word's length and no other word is as
 * close (two words at the same distance: no guess).
 */
public final class Vocab {
    private Vocab() {}

    public static final String[] RARITIES = {"Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic", "Artifact",
            "Ancient", "Immortal", "Divine", "Ultimate"};

    private static final java.util.regex.Pattern NOT_LETTER_OR_DIGIT = java.util.regex.Pattern.compile("[^a-z0-9|]");
    private static final java.util.regex.Pattern DIGIT = java.util.regex.Pattern.compile("[0-9]");

    static String letters(String s) {
        return s == null ? "" : NOT_LETTER_OR_DIGIT.matcher(s.toLowerCase(Locale.US)).replaceAll("");
    }

    /** The read letters with the font's look-alikes made one. */
    static String fold(String k) {
        return DIGIT.matcher(k.replace("rn", "m").replace('|', 'i').replace('1', 'i').replace('l', 'i').replace('c', 'e').replace('0', 'o'))
                .replaceAll("");
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++)
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** Edits allowed for a word of this many letters: none under 4, one up to 8, then one per 6 letters. */
    static int allowed(int len) {
        return len < 4 ? 0 : len <= 8 ? 1 : 1 + (len - 3) / 6;
    }

    /**
     * The word of the list the read text stands for, or null. Exact (folded) first; else the single closest within the
     * allowed edits.
     */
    public static String snap(String read, List<String> words) {
        String k = fold(letters(read));
        if (k.isEmpty()) return null;
        String best = null;
        int bestD = Integer.MAX_VALUE;
        boolean tie = false;
        for (String w : words) {
            int d = distance(k, fold(letters(w)));
            if (d < bestD) { bestD = d; best = w; tie = false; }
            else if (d == bestD && !w.equals(best)) tie = true;
        }
        if (best == null || tie || bestD > allowed(Math.max(k.length(), fold(letters(best)).length()))) return null;
        return best;
    }

    private static final List<String> RARITY_LIST = java.util.Arrays.asList(RARITIES);

    /** "Immortal" for "lmmortal", "IMMORTAL", "[Immortal]"; null for anything else. */
    public static String rarity(String read) {
        if (read == null) return null;
        String k = letters(read);
        if (k.length() < 3 || k.length() > 11) return null;
        // four letters or less ("Rare", "Epic"): exactly, or "attack rate" in a pet's text becomes "Rare" (2026-11-28)
        if (fold(k).length() <= 4) {
            for (String r : RARITIES) if (fold(letters(r)).equals(fold(k))) return r;
            return null;
        }
        return snap(read, RARITY_LIST);
    }

    private static List<String> petNames;

    public static Pets.Def pet(String read) {
        if (petNames == null) {
            List<String> l = new ArrayList<>();
            for (Pets.Def d : Pets.DEFS) l.add(d.name);
            petNames = l;
        }
        String n = snap(read, petNames);
        return n == null ? null : Pets.byName(n);
    }

    /**
     * An item name as the game writes it ("Ice Javelin [Range]" with the weapon's tag, as the card shows it), or the
     * read text unchanged when it stands for no item of the game.
     */
    public static String itemName(String read) {
        if (read == null) return null;
        ItemNames.Entry e = ItemNames.find(read);
        if (e == null) return read.trim();
        if (e.weaponKind != null) return e.name + ("ranged".equals(e.weaponKind) ? " [Range]" : " [Melee]");
        return e.name;
    }
}
