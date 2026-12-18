package com.factsofplay.dungeonrush.engine;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Whom the fight is against, read from the fight screen itself. The result used to be credited to the last opened
 * profile, but a fight can be started from the list without opening one (2026-11-21: a Defeat against one opponent was
 * logged for another, whose profile had been opened just before). The fight screen says "Battle in Progress" under the
 * arena, and the arena shows both names over the fighters (OCR of the video: each name with a stray or swapped letter); the
 * intro card before it shows the player's own name, "✕" and the opponent's name.
 */
public final class BattleName {
    private BattleName() {}

    /**
     * The dungeon's and co-op's end popups say "Defeat" / "Victory!" too: "co-op" or "dungeon" for one of them, null for
     * any other frame (the PvP end popup among them). The dungeon's says "Run in progress" / "Retreat" under its stage
     * title, co-op's "CO-OP" on top (2026-12-03 07:56 Cultist Ritual stage 91, 08:09 co-op: both were logged as PvP
     * defeats against nobody). The PvP one says "Battle in Progress" and now "Run Away" too: "run" and "progress"
     * apart are no dungeon (issue #20 report: a Defeat and a Victory were not recorded), "Run in progress" is.
     */
    public static String otherEnd(List<PickParser.Box> boxes) {
        String all = " ";
        for (PickParser.Box b : boxes) all += PickParser.normalize(b.text).replaceAll("[^a-z]", "") + " ";
        if (all.contains(" coop ")) return "co-op";
        if (all.contains(" retreat ") || all.contains(" retreating ") || all.replace(" ", "").contains("runinprogress")) return "dungeon";
        return null;
    }

    public static boolean isBattle(List<String> texts) {
        // ML Kit gives words: "Battle" "in" "Progress" are three boxes (2026-11-22: no fight was recognised)
        StringBuilder all = new StringBuilder();
        for (String t : texts) all.append(letters(t));
        return all.toString().contains("battleinprogress");
    }

    /**
     * The one of {@code names} (opponents seen lately) that one of the texts spells, one character off allowed (two
     * for names of 8 or more, none for names of 3 or fewer); null when this is no fight screen, or none or several
     * names match.
     */
    public static String find(List<String> texts, Collection<String> names) {
        if (!isBattle(texts)) return null;
        String found = null;
        for (String name : names) {
            String key = name.trim().toLowerCase(Locale.ROOT);
            if (key.isEmpty()) continue;
            int allowed = key.length() <= 3 ? 0 : key.length() >= 8 ? 2 : 1;
            boolean hit = false;
            // a name with a space: the words in a row, as one (ML Kit gives words)
            int nw = key.split("\\s+").length;
            if (nw > 1) {
                java.util.List<String> toks = new java.util.ArrayList<>();
                for (String t : texts) for (String tok : t.split("[\\s✕×]+")) if (!tok.trim().isEmpty()) toks.add(tok.trim().toLowerCase(Locale.ROOT));
                for (int i = 0; i + nw <= toks.size() && !hit; i++) {
                    String w = String.join(" ", toks.subList(i, i + nw));
                    if (Math.abs(w.length() - key.length()) <= allowed && NameMatch.distance(w, key, allowed) <= allowed) hit = true;
                }
            }
            for (String t : texts) {
                if (hit) break;
                for (String tok : (t + " " + t.replace(" ", "")).split("[\\s✕×]+")) {
                    String w = tok.trim().toLowerCase(Locale.ROOT);
                    if (w.isEmpty() || Math.abs(w.length() - key.length()) > allowed) continue;
                    if (NameMatch.distance(w, key, allowed) <= allowed) { hit = true; break; }
                }
                if (hit) break;
            }
            if (!hit) continue;
            if (found != null && !found.equals(name)) return null;   // two names on screen match: do not guess
            found = name;
        }
        return found;
    }

    private static String letters(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
