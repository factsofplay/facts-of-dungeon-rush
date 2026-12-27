package com.factsofplay.dungeonrush.engine;

import java.util.List;

/**
 * "Choose an Opponent": which row gets the star, and what to say when no row is worth a ticket now (issue #42).
 *
 * There are 5 challenge tickets a day, renewed at 00:00 UTC; what was not used is gone. A lost fight costs a ticket
 * too, so with every chance below WORTH_IT it is better to open boxes first and come back stronger, until the time
 * left is so short that a ticket not used is a ticket lost. The chance on the list is the bad case (PvpSim.cautious):
 * 5% there was about 10% in the middle of the estimate, and from a real 10% down a few hours of looting about double it.
 *
 * In a clan war only a win uses an attack up: trying costs nothing, so its star is always on the best target and nothing
 * is said.
 */
public final class ChallengeAdvice {
    private ChallengeAdvice() {}

    /** The lowest chance worth a ticket, in whole percent as the list shows it. */
    static final int WORTH_IT = 5;
    /** With this long or less to the renewal the tickets are used whatever the chances (a first value, not measured). */
    static final long LAST_CALL_MS = 3 * 3600_000L;
    static final long DAY_MS = 24 * 3600_000L;

    public enum Kind { NONE, WAIT, ATTACK, OPEN_PROFILES }

    /** One row: the win chance (0..1, below 0: not known yet) and the trophies a win brings. */
    public static final class Row {
        final double win;
        final int stars;

        public Row(double win, int stars) {
            this.win = win;
            this.stars = stars;
        }

        int percent() { return (int) Math.round(100 * win); }
    }

    public static final class Result {
        /** The starred row's place in the list, -1: none. */
        public final int star;
        public final Kind kind;
        /** The highest chance on the list, -1 when none is known. */
        public final double best;
        /** Until the tickets are renewed. */
        public final long leftMs;

        Result(int star, Kind kind, double best, long leftMs) {
            this.star = star;
            this.kind = kind;
            this.best = best;
            this.leftMs = leftMs;
        }

        /** What to show under the list, or null. */
        public T.Msg message() {
            switch (kind) {
                case WAIT: return T.m("pvp.wait", T.p(best), timeLeft(leftMs));
                case ATTACK: return T.m("pvp.attack", timeLeft(leftMs));
                case OPEN_PROFILES: return T.m("pvp.openfirst");
                default: return null;
            }
        }
    }

    /** Milliseconds from now (epoch) to the next 00:00 UTC; the phone's time zone plays no part. */
    static long untilRenewal(long now) {
        return DAY_MS - Math.floorMod(now, DAY_MS);
    }

    /** "11h 25m", under an hour "25m"; never "0m". */
    static T.Msg timeLeft(long ms) {
        long min = Math.max(1, ms / 60_000);
        return min >= 60 ? T.m("time.hm", min / 60, min % 60) : T.m("time.m", min);
    }

    /**
     * @param rows     the rows shown, in the list's order
     * @param allShown false when a row of the popup was seen but could not be shown: with nothing worth a ticket among
     *                 the others nothing is said, because it may be the one
     */
    public static Result of(List<Row> rows, boolean allShown, boolean clan, long now) {
        int bestReward = -1, bestWorth = -1;
        double best = -1;
        boolean unknown = false;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.win < 0) {
                unknown = true;
                continue;
            }
            best = Math.max(best, r.win);
            if (better(rows, i, bestReward)) bestReward = i;
            if (r.percent() >= WORTH_IT && better(rows, i, bestWorth)) bestWorth = i;
        }
        long left = untilRenewal(now);
        if (clan) return new Result(bestReward, Kind.NONE, best, left);
        if (bestWorth >= 0) return new Result(bestWorth, Kind.NONE, best, left);
        if (unknown) return new Result(-1, Kind.OPEN_PROFILES, best, left);
        if (!allShown || best < 0) return new Result(-1, Kind.NONE, best, left);
        if (left > LAST_CALL_MS) return new Result(-1, Kind.WAIT, best, left);
        return new Result(bestReward, Kind.ATTACK, best, left);
    }

    /** Row i brings more trophies on average (win chance x trophies) than row than; the first of two equal ones stays. */
    private static boolean better(List<Row> rows, int i, int than) {
        if (than < 0) return true;
        Row a = rows.get(i), b = rows.get(than);
        return a.win * a.stars > b.win * b.stars;
    }

    /**
     * The area for the message, {left, top, right, bottom} in screen pixels: under the place of the popup's fifth row
     * (ChallengeParser.rowsEnd: its words are no row's), over the popup's lower edge, and above the league screen's own
     * big Challenge button behind the popup, by which ChallengeParser finds the popup's end.
     */
    public static int[] noteArea(List<PickParser.Box> boxes, int screenW) {
        int top = ChallengeParser.rowsEnd(ChallengeParser.title(boxes), screenW) + Math.round(Ui.w(0.012, screenW));
        return new int[]{Math.round(Ui.x(0.13, screenW)), top, Math.round(Ui.x(0.87, screenW)), top + Math.round(Ui.w(0.135, screenW))};
    }
}
