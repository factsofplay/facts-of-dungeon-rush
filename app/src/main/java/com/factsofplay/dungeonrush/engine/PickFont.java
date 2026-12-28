package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The two Pick One cards read again from the pixels glyph by glyph (CardReader, off while no glyph data ships) and set against ML Kit's
 * reading (2026-11-28). Where the font reading is complete (the main stat and as many sub stats as the rarity rolls)
 * it is what the card says: a value ML Kit got wrong is corrected, a line it lost is put back (the frame is then no
 * longer SUSPECT). Where it is not complete, ML Kit's reading stays as it is.
 */
public final class PickFont {
    private PickFont() {}

    /** The screen part the two cards fill, for copying only those pixels out of the frame: {x0, y0, x1, y1}. */
    public static int[] region(PickParser.Pick p, int screenW, int screenH) {
        int[][] c = cards(p, screenW, screenH);
        return new int[]{c[0][0], Math.min(c[0][2], c[1][2]), c[1][1], Math.max(c[0][3], c[1][3])};
    }

    /** {x0, x1, y0, y1} of the left and the right card. */
    static int[][] cards(PickParser.Pick p, int screenW, int screenH) {
        int half = Math.round(0.47f * (p.rightHeader.cx() - p.leftHeader.cx()));
        int top = Math.max(p.leftHeader.b, p.rightHeader.b);
        int bottom = Math.min(p.leftChoose != null ? p.leftChoose.t : screenH, p.rightChoose != null ? p.rightChoose.t : screenH);
        if (bottom >= screenH) bottom = Math.min(screenH - 1, top + (int) (0.45 * screenH));
        return new int[][]{
                {Math.max(0, p.leftHeader.cx() - half), p.leftHeader.cx() + half, top, bottom},
                {p.rightHeader.cx() - half, Math.min(screenW, p.rightHeader.cx() + half), top, bottom}};
    }

    /**
     * Corrects the two items from the pixels; returns what changed (for the log), empty when nothing did.
     * @param px the frame (only the cards' region needs to be filled)
     */
    public static List<String> apply(PickParser.Pick p, BadgeSampler.Pixels px) {
        List<String> notes = new ArrayList<>();
        int[][] c = cards(p, px.width(), px.height());
        Item[] items = {p.left, p.right};
        String[] side = {"left", "right"};
        for (int i = 0; i < 2; i++) {
            CardReader.Card card;
            try {
                card = CardReader.read(px, c[i][0], c[i][1], c[i][2], c[i][3]);
            } catch (RuntimeException e) {
                continue;
            }
            String n = fix(items[i], card);
            if (n != null) notes.add(side[i] + ": " + n);
        }
        if (!notes.isEmpty()) p.judge();
        return notes;
    }

    /**
     * The font read every line: the rarity's normal ones and, on an exceptional item, one or two more (issue #48). With
     * two exceptional lines possible, one of them unread is only seen by a row left unread or by a line OCR has.
     */
    private static boolean complete(Item it, CardReader.Card card) {
        int need = PickParser.expectedSubs(it.rarity);
        if (need == 0) return true;
        int exceptional = 0;
        for (String k : card.subs.keySet()) if (Item.exceptional(k)) exceptional++;
        if (card.subs.size() - exceptional != need || exceptional > 2) return false;
        if (exceptional == 0) return !PickParser.exceptionalTag(it.name) && !it.hasExceptional();
        return card.unread == 0 && card.subs.keySet().containsAll(it.pct.keySet());
    }

    /** One card: the font's reading when complete; what changed, or null. */
    static String fix(Item it, CardReader.Card card) {
        if (!card.hasMain() || card.subs.isEmpty() || !complete(it, card)) return null;
        StringBuilder ch = new StringBuilder();
        double mlMain = it.flatDamage > 0 ? it.flatDamage : it.flatHealth;
        double fMain = !Double.isNaN(card.damage) ? card.damage : card.health;
        boolean dmg = !Double.isNaN(card.damage);
        if (mlMain <= 0 || Math.abs(fMain - mlMain) > 0.005 * fMain || (dmg ? it.flatDamage <= 0 : it.flatHealth <= 0)) {
            ch.append(dmg ? "Hasar " : "Can ").append(PvpSim.k(mlMain)).append("→").append(PvpSim.k(fMain)).append(' ');
            if (dmg) { it.flatDamage = fMain; it.flatHealth = 0; } else { it.flatHealth = fMain; it.flatDamage = 0; }
        }
        boolean differ = it.pct.size() != card.subs.size();
        for (Map.Entry<String, Double> e : card.subs.entrySet()) {
            Double v = it.pct.get(e.getKey());
            if (v == null || Math.abs(v - e.getValue()) > 0.005) differ = true;
        }
        if (differ) {
            ch.append(it.pct).append("→").append(card.subs);
            it.pct.clear();
            it.pct.putAll(card.subs);
        }
        if (ch.length() == 0 && it.unreadable == 0) return null;
        if (it.unreadable > 0) ch.append(" (a line OCR could not read was read from the font)");
        it.unreadable = 0;
        it.lack = "";
        return "fixed from the font: " + ch.toString().trim();
    }
}
