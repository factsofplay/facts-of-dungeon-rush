package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Test;

/** Issue #42: the opponent list's star and message by the chances and the time to the renewal of the tickets. */
public class ChallengeAdviceTest {
    static final long NOON = at("2026-12-27T12:35:00Z"), LATE = at("2026-12-27T21:50:00Z");

    static long at(String utc) { return Instant.parse(utc).toEpochMilli(); }

    /** Rows worth +5, +4, ... with these chances in percent; -1: not known. */
    static List<ChallengeAdvice.Row> rows(double... percent) {
        List<ChallengeAdvice.Row> out = new ArrayList<>();
        for (int i = 0; i < percent.length; i++) out.add(new ChallengeAdvice.Row(percent[i] < 0 ? -1 : percent[i] / 100, 5 - i));
        return out;
    }

    static void check(ChallengeAdvice.Result r, int star, String message) {
        assertEquals(star, r.star);
        assertEquals(message, r.message() == null ? null : r.message().en());
    }

    @After
    public void english() { T.setLang(T.EN); }

    @Test
    public void aRowWorthATicketGetsTheStar() {
        // 20% x 4 = 0.8 beats 13% x 5 = 0.65
        check(ChallengeAdvice.of(rows(13, 20, 10, 0, 1), true, false, NOON), 1, null);
        check(ChallengeAdvice.of(rows(13, 20, 10, 0, 1), true, false, LATE), 1, null);
    }

    @Test
    public void aLowerChanceWithABiggerRewardIsNotStarred() {
        // 4% x 5 = 0.20 trophies against 7% x 1 = 0.07: 4% is not worth a ticket while 7% is there
        check(ChallengeAdvice.of(rows(4, 0, 0, 0, 7), true, false, NOON), 4, null);
        check(ChallengeAdvice.of(rows(4, 0, 0, 0, 7), true, false, LATE), 4, null);
    }

    /** What counts is the number on the list: 4.6% is shown as 5%. */
    @Test
    public void theLimitIsTheShownNumber() {
        check(ChallengeAdvice.of(rows(4.6, 0), true, false, NOON), 0, null);
        check(ChallengeAdvice.of(rows(4.4, 0), true, false, NOON), -1,
                "All hard now (best 4%). Open boxes first; unused tickets are gone in 11h 25m.");
    }

    @Test
    public void allHardWithTimeLeft() {
        check(ChallengeAdvice.of(rows(2, 1, 0, 0, 2), true, false, NOON), -1,
                "All hard now (best 2%). Open boxes first; unused tickets are gone in 11h 25m.");
    }

    @Test
    public void allHardCloseToTheRenewal() {
        check(ChallengeAdvice.of(rows(2, 1, 0, 0, 3), true, false, LATE), 0, "Attack now, unused tickets are gone in 2h 10m.");
        // 3 hours to the millisecond is already the last call
        assertEquals(ChallengeAdvice.Kind.ATTACK, ChallengeAdvice.of(rows(2), true, false, at("2026-12-27T21:00:00Z")).kind);
        assertEquals(ChallengeAdvice.Kind.WAIT, ChallengeAdvice.of(rows(2), true, false, at("2026-12-27T21:00:00Z") - 1).kind);
    }

    @Test
    public void unknownRowsFirst() {
        for (long now : new long[]{NOON, LATE}) {
            check(ChallengeAdvice.of(rows(2, -1, 0), true, false, now), -1, "Open the profiles marked ? first.");
            check(ChallengeAdvice.of(rows(-1, -1, -1), true, false, now), -1, "Open the profiles marked ? first.");
            check(ChallengeAdvice.of(rows(-1, 9, -1), true, false, now), 1, null);
        }
    }

    /** A row whose power and name were not read shows no tag at all: it may be the one worth a ticket. */
    @Test
    public void aRowThatCouldNotBeShown() {
        check(ChallengeAdvice.of(rows(2, 1, 0), false, false, NOON), -1, null);
        check(ChallengeAdvice.of(rows(2, 9, 0), false, false, NOON), 1, null);
    }

    @Test
    public void clanWarKeepsItsStarAndSaysNothing() {
        for (long now : new long[]{NOON, LATE}) {
            check(ChallengeAdvice.of(rows(2, 1, 0, 4), true, true, now), 0, null);
            check(ChallengeAdvice.of(rows(-1, 1, -1), true, true, now), 1, null);
            check(ChallengeAdvice.of(rows(-1, -1), true, true, now), -1, null);
        }
    }

    @Test
    public void theDayEndsAtMidnightUtcInEveryTimeZone() {
        TimeZone home = TimeZone.getDefault();
        try {
            for (String zone : new String[]{"UTC", "Europe/Istanbul", "America/Los_Angeles", "Asia/Kolkata", "Pacific/Kiritimati"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                assertEquals(zone, 1000, ChallengeAdvice.untilRenewal(at("2026-12-27T23:59:59Z")));
                assertEquals(zone, 24 * 3600_000L, ChallengeAdvice.untilRenewal(at("2026-12-28T00:00:00Z")));
                assertEquals(zone, 24 * 3600_000L - 1000, ChallengeAdvice.untilRenewal(at("2026-12-28T00:00:01Z")));
            }
        } finally {
            TimeZone.setDefault(home);
        }
    }

    /** The list of 2026-12-26, 23:56 in Istanbul: the game said "replenished in 3h 3m!". */
    @Test
    public void theTimeLeftIsTheOneTheGameShows() {
        assertEquals("3h 3m", ChallengeAdvice.timeLeft(ChallengeAdvice.untilRenewal(1798318599090L)).en());
    }

    @Test
    public void timeLeftInWords() {
        assertEquals("1h 0m", ChallengeAdvice.timeLeft(3600_000L).en());
        assertEquals("59m", ChallengeAdvice.timeLeft(3600_000L - 1).en());
        assertEquals("1m", ChallengeAdvice.timeLeft(1).en());
        T.setLang(T.TR);
        assertEquals("Şu an hepsi zor (en iyisi %2). Önce kutu aç; kullanılmayan biletler 11 sa 25 dk sonra silinir.",
                ChallengeAdvice.of(rows(2, 1), true, false, NOON).message().loc());
    }

    /**
     * The captured frames show the message too: none of its words may become a row ("25m" reads as a power of 25M), and
     * its area stays off the rows and off the big Challenge button that marks the popup's end.
     */
    @Test
    public void theMessageIsNotReadAsARow() {
        List<PickParser.Box> list = Fixtures.boxes("challenge_oppm_3_01g");
        List<ChallengeParser.Row> before = ChallengeParser.parse(list, 1272);
        int[] a = ChallengeAdvice.noteArea(list, 1272);
        for (ChallengeParser.Row r : before) assertTrue(r.button.b < a[1] && r.powerBox.b < a[1]);
        for (PickParser.Box b : list) if (b.norm().equals("challenge") && b.cx() < 763 && b.t > 1500) assertTrue(b.t > a[3]);
        for (int l = 0; l < T.CODES.length; l++) {
            T.setLang(l);
            for (long now : new long[]{NOON, LATE}) {
                List<PickParser.Box> frame = new ArrayList<>(list);
                // its words over several lines, starting at every column
                for (int x0 = a[0] + 20; x0 < a[0] + 420; x0 += 20) {
                    int x = x0, y = a[1] + 28;
                    for (String w : ChallengeAdvice.of(rows(2, 1), true, false, now).message().loc().split(" ")) {
                        int wide = 20 * w.length();
                        if (x + wide > a[2]) { x = x0; y += 60; }
                        frame.add(new PickParser.Box(w, x, y, x + wide, y + 36));
                        x += wide + 12;
                    }
                }
                List<ChallengeParser.Row> rows = ChallengeParser.parse(frame, 1272);
                assertEquals(T.CODES[l], before.size(), rows.size());
                for (int i = 0; i < rows.size(); i++) {
                    assertEquals(before.get(i).name, rows.get(i).name);
                    assertEquals(before.get(i).power, rows.get(i).power, 0);
                    assertEquals(before.get(i).stars, rows.get(i).stars);
                }
            }
        }
    }

    /** A row whose name was not read is missing from the rows; its button still tells that it is there. */
    @Test
    public void aMissedRowIsStillCounted() {
        List<PickParser.Box> list = Fixtures.boxes("challenge_oppm_3_01g");
        List<ChallengeParser.Row> rows = ChallengeParser.parse(list, 1272);
        assertEquals(rows.size(), ChallengeParser.challenges(list, 1272));
        PickParser.Box name = rows.get(1).nameBox;
        List<PickParser.Box> frame = new ArrayList<>(list);
        frame.removeIf(b -> Math.abs(b.cy() - name.cy()) < name.h() && b.cx() < 763);
        assertEquals(rows.size() - 1, ChallengeParser.parse(frame, 1272).size());
        assertEquals(rows.size(), ChallengeParser.challenges(frame, 1272));
        assertEquals(0, ChallengeParser.challenges(Fixtures.boxes("05840a38"), 1182));
    }

    /** The place of the fifth row holds in the five-row lists read so far. */
    @Test
    public void theFifthRowIsAboveTheMessage() {
        for (String id : new String[]{"28d4d647", "63f65b15", "f9ac4b59", "list_oppn_20261127"}) {
            List<PickParser.Box> list = Fixtures.boxes(id);
            List<ChallengeParser.Row> rows = ChallengeParser.parse(list, 1182);
            assertNotNull(id, rows);
            int end = ChallengeParser.rowsEnd(ChallengeParser.title(list), 1182);
            for (ChallengeParser.Row r : rows) assertTrue(id, r.button.b < end && r.powerBox.b < end);
        }
    }
}
