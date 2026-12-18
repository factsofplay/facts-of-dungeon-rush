package com.factsofplay.dungeonrush.engine;

import java.util.List;

/**
 * What a read frame's screen asks of the next frames (FrameGate): the handlers' parsers in the order CaptureService
 * asks the handlers. A screen a parser knows but cannot read is EVERY: the next read may do better.
 */
public final class ScreenNeed {
    private ScreenNeed() {}

    public static FrameGate.Need of(List<PickParser.Box> boxes, int screenW, int screenH) {
        boolean equipped = false, found = false, dialog = false;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.contains("quipped")) equipped = true;
            if (n.equals("found")) found = true;
            if (n.equals("confirm") || n.equals("cancel")) dialog = true;
        }
        PickParser.Pick pick = PickParser.parse(boxes);
        if (pick != null) return FrameGate.Need.SCREEN;
        // the rarity warning after a Choose: auto-pick has only a few seconds to answer it (PickScreen.maybeConfirm)
        if (dialog) return FrameGate.Need.EVERY;
        if (equipped && found) return FrameGate.Need.EVERY;
        if (AutoLootParser.looksLike(boxes)) return FrameGate.Need.SCREEN;
        if (ProfileParser.isProfileContext(boxes)) return FrameGate.Need.SCREEN;
        if (ProfileParser.isOwnProfileContext(boxes, screenH)) return FrameGate.Need.SCREEN;
        if (some(ChallengeParser.parse(boxes, screenW)) || some(ChallengeParser.parseClanWar(boxes, screenW)))
            return FrameGate.Need.SCREEN;
        // the opponent list before its rows can be read (issue #20: read twice so, it became the idle screen to come
        // back to, and coming back to it took the chance tags off the list on screen)
        if (ChallengeParser.isChallengeScreen(boxes)) return FrameGate.Need.EVERY;
        int forge = ForgeLevelParser.parse(boxes, screenW);
        if (forge > 0 && ForgeLevelParser.lastFromPopup) return FrameGate.Need.SCREEN;
        if (ForgeLevelParser.maxItemLevelBonus(boxes) >= 0 || ForgeLevelParser.moveMastery(boxes) > 0) return FrameGate.Need.SCREEN;
        if (!ForgeLevelParser.lastBonusFailure.isEmpty() || !ForgeLevelParser.lastMoveFailure.isEmpty()) return FrameGate.Need.EVERY;
        if (MasteryGrid.parse(boxes, screenW) != null) return FrameGate.Need.SCREEN;
        if (DetailParser.parse(boxes) != null) return FrameGate.Need.SCREEN;
        if (DetailParser.looksLikeDetail(boxes)) return FrameGate.Need.EVERY;
        if (EnchantParser.parse(boxes) != null) return FrameGate.Need.SCREEN;
        if (CompanionParser.parse(boxes) != null) return FrameGate.Need.SCREEN;
        if (CompanionParser.looksLikePetPopup(boxes)) return FrameGate.Need.EVERY;
        return FrameGate.Need.IDLE;
    }

    /**
     * The two cards of a Pick One, header to Choose button: {x0, y0, x1, y1} each; null when this is no Pick One. The
     * fight goes on around and between them, so nothing beyond the cards' own edges.
     */
    public static int[][] cards(List<PickParser.Box> boxes, int screenW, int screenH) {
        PickParser.Pick p = PickParser.parse(boxes);
        if (p == null || p.leftHeader == null || p.rightHeader == null) return null;
        int[][] c = PickFont.cards(p, screenW, screenH);
        int[][] out = new int[2][];
        for (int i = 0; i < 2; i++) {
            PickParser.Box head = i == 0 ? p.leftHeader : p.rightHeader, choose = i == 0 ? p.leftChoose : p.rightChoose;
            out[i] = new int[]{c[i][0], head.t, c[i][1], choose == null ? c[i][3] : choose.b};
        }
        return out;
    }

    private static boolean some(List<?> l) {
        return l != null && !l.isEmpty();
    }
}
