package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/**
 * "Choose an Opponent" popup of the league PvP: five rows of name, power, "+N" stars and a Challenge button.
 * Stars per row come from the server; on the maintainer's screens they are +5 .. +1 from
 * the top. When the small yellow "+N" is not read, the row order gives it.
 */
public final class ChallengeParser {
    private ChallengeParser() {}

    public static final class Row {
        public String name;
        public double power;
        /** Powers the word can mean (q/Q, s/S read in the wrong case); >1 = ambiguous. */
        public double[] powerAlts = new double[0];
        public int stars;
        public boolean starsRead;
        /** A clan war target: "stars" are the contribution points of a win ("50 pts"). */
        public boolean clan;
        public PickParser.Box nameBox, powerBox, button;
    }

    public static boolean isChallengeScreen(List<PickParser.Box> boxes) {
        boolean choose = false, opp = false;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.contains("choose")) choose = true;
            if (n.contains("opponent")) opp = true;
        }
        return choose && opp;
    }

    /** The Battle tab of the clan screen: "Clan War" title, enemy cards each with a "50 pts" battle button. */
    public static boolean isClanWarScreen(List<PickParser.Box> boxes) {
        boolean clan = false, war = false, pts = false;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.equals("clan") || n.equals("clanwar")) clan = true;
            if (n.equals("war") || n.equals("clanwar")) war = true;
            if (n.endsWith("pts")) pts = true;
        }
        return clan && war && pts;
    }

    static final java.util.regex.Pattern PTS = java.util.regex.Pattern.compile("^(\\d{1,4})(pts)?$");

    /**
     * Enemy cards of the clan war (name, power, battle button with the win's points, or
     * "Defeated"). The war bar's "1,900 pts" / "0 pts" at the top has no power next to it; the card cut by the
     * Rewards / Days & Results buttons at the bottom is left out.
     */
    public static List<Row> parseClanWar(List<PickParser.Box> boxes, int screenW) {
        if (!isClanWarScreen(boxes)) return null;
        int bottom = Integer.MAX_VALUE, top = 0;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.equals("rewards") || n.startsWith("days&") || n.equals("days")) bottom = Math.min(bottom, b.t);
            // the cards start under "Ends in 12:18:50" and the "5/5" tickets
            if (n.startsWith("endsin") || n.equals("ends")) top = Math.max(top, b.b);
        }
        // the points of each battle button: "50 pts" in one word, or "50" and "pts" side by side
        List<PickParser.Box> buttons = new ArrayList<>();
        List<Integer> points = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            if (b.cx() < Ui.x(0.65, screenW) || b.t < top || b.b > bottom) continue;
            java.util.regex.Matcher m = PTS.matcher(b.norm());
            if (!m.matches()) continue;
            if (m.group(2) == null) {
                boolean unit = false;   // a bare number is a button only with "pts" right of it
                for (PickParser.Box o : boxes) if (o != b && o.norm().equals("pts") && Math.abs(o.cy() - b.cy()) < b.h() && o.l > b.l) unit = true;
                if (!unit) continue;
            }
            buttons.add(b);
            points.add(Integer.parseInt(m.group(1)));
        }
        List<Row> rows = new ArrayList<>();
        // the game's top bar (the player's own name and power) is above everything of the clan screen; without
        // "Ends in" on screen (scrolled) it would pass as a card (2026-11-16: the player's name and "33.32B")
        int topBar = Math.round(Ui.w(0.24, screenW));   // a height, in canvas units (Ui)
        for (PickParser.Box p : boxes) {
            if (p.t < top || p.t < topBar || p.b > bottom || p.cx() > Ui.x(0.6, screenW)) continue;
            double pv = ProfileParser.powerValue(p);   // the trophy icon may come out as a letter
            if (pv < 0) continue;
            PickParser.Box name = null;
            for (PickParser.Box b : boxes) {
                if (b == p || b.b > p.t + p.h() / 2 || b.b < p.t - 2 * p.h() || Math.abs(b.l - p.l) > Ui.w(0.09, screenW)) continue;
                if (ProfileParser.powerValue(b) >= 0) continue;
                if (name == null || b.b > name.b) name = b;
            }
            if (name == null) continue;
            // the card's button is level with the name / power pair; none read: "Defeated" or not read in this frame
            float cy = (name.t + p.b) / 2f;
            int bi = -1;
            for (int i = 0; i < buttons.size(); i++)
                if (Math.abs(buttons.get(i).cy() - cy) < 2 * p.h() && (bi < 0 || Math.abs(buttons.get(i).cy() - cy) < Math.abs(buttons.get(bi).cy() - cy))) bi = i;
            boolean defeated = false;
            for (PickParser.Box b : boxes)
                if (b.cx() > Ui.x(0.6, screenW) && b.norm().startsWith("defeat") && Math.abs(b.cy() - cy) < 2 * p.h()) defeated = true;
            if (defeated) continue;
            Row r = new Row();
            r.clan = true;
            r.name = name.text.trim();
            r.power = pv;
            r.powerAlts = ProfileParser.powerCandidates(p);
            r.nameBox = name;
            r.powerBox = p;
            if (bi >= 0) {
                r.button = buttons.get(bi);
                r.stars = points.get(bi);
                r.starsRead = true;
            } else {
                int h = p.h() * 2;
                r.button = new PickParser.Box("pts", Math.round(Ui.x(0.80, screenW)), Math.round(cy) - h / 2, Math.round(Ui.x(0.92, screenW)), Math.round(cy) + h / 2);
                r.stars = 50;   // 50 on every card seen so far
            }
            rows.add(r);
        }
        rows.sort((a, b) -> Integer.compare(a.nameBox.t, b.nameBox.t));
        return rows;
    }

    /** The popup's title, the topmost "opponent": the app's one-time tip under the list says it too (issue #20). */
    static PickParser.Box title(List<PickParser.Box> boxes) {
        PickParser.Box title = null;
        for (PickParser.Box b : boxes) if (b.norm().contains("opponent") && (title == null || b.t < title.t)) title = b;
        return title;
    }

    /** Where the popup's fifth and last row ends: its Challenge button's word ends 0.875 W below the title's top. */
    static int rowsEnd(PickParser.Box title, int screenW) {
        return title.t + Math.round(Ui.w(0.93, screenW));
    }

    /** The rows' Challenge buttons: "Challenge" (an overlay chip next to it can cost a letter or two in OCR). */
    private static List<PickParser.Box> buttons(List<PickParser.Box> boxes, PickParser.Box title, int screenW) {
        List<PickParser.Box> out = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (b.t > title.b && (n.contains("allenge") || n.startsWith("challen")) && !n.contains("ticket") && b.cx() > Ui.x(0.6, screenW)) out.add(b);
        }
        return out;
    }

    /** How many opponents can be challenged on this frame by their buttons, also the ones whose row was not read; 0: not the popup. */
    public static int challenges(List<PickParser.Box> boxes, int screenW) {
        PickParser.Box title = isChallengeScreen(boxes) ? title(boxes) : null;
        return title == null ? 0 : buttons(boxes, title, screenW).size();
    }

    public static List<Row> parse(List<PickParser.Box> boxes, int screenW) {
        if (!isChallengeScreen(boxes)) return null;
        PickParser.Box title = title(boxes);
        int titleB = title.b, end = rowsEnd(title, screenW);
        List<PickParser.Box> buttons = buttons(boxes, title, screenW), stars = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (b.t <= titleB) continue;
            // ML Kit often drops the "+", or reads the trophy before it as a letter ("O+4", 2026-12-06 report 2148);
            // PP-OCR reads it as a letter or a digit ("y+3", "4+5", 2026-12-11)
            if (n.matches("^(?:[^+]{1,2}\\+|\\+)?\\d$") && b.cx() > Ui.x(0.6, screenW)) stars.add(b);
        }
        // the popup ends above the league list's own big Challenge button (centred, behind the popup's bottom)
        int bottom = Integer.MAX_VALUE;
        for (PickParser.Box b : boxes) {
            if (b.t <= titleB || !b.norm().equals("challenge") || b.cx() > Ui.x(0.6, screenW)) continue;
            boolean sentence = false;   // "Challenge tickets are replenished in ..." under the title
            for (PickParser.Box o : boxes)
                if (o != b && Math.abs(o.cy() - b.cy()) < b.h() && o.norm().matches(".*(ticket|replenish|are|in).*")) sentence = true;
            if (!sentence) bottom = Math.min(bottom, b.t);
        }
        List<Row> rows = new ArrayList<>();
        for (PickParser.Box p : boxes) {
            // under the rows stands the app's own message (ChallengeAdvice): its "25m" reads as a power
            if (p.b > bottom || p.cy() > end) continue;
            double pv = ProfileParser.powerValue(p);   // the swords icon may come out as "M", "A", "K", "X"
            if (pv < 0 || p.t <= titleB || p.cx() > Ui.x(0.6, screenW)) continue;
            // its Challenge button is on the same row (the button is a bit higher than the power text)
            PickParser.Box btn = null;
            for (PickParser.Box b : buttons)
                if (Math.abs(b.cy() - p.cy()) < 3 * p.h() && (btn == null || Math.abs(b.cy() - p.cy()) < Math.abs(btn.cy() - p.cy()))) btn = b;
            if (btn == null) {
                // button word not read in this frame: the buttons sit at a fixed spot on the right
                int h = p.h() * 2;
                btn = new PickParser.Box("Challenge", Math.round(Ui.x(0.69, screenW)), p.t - h, Math.round(Ui.x(0.80, screenW)), p.t);
            }
            PickParser.Box name = null;
            for (PickParser.Box b : boxes) {
                if (b == p || b.b > p.t + p.h() / 3 || b.b < p.t - 2 * p.h() || Math.abs(b.l - p.l) > Ui.w(0.06, screenW)) continue;
                if (name == null || b.b > name.b) name = b;
            }
            if (name == null) continue;
            // the whole name: its other words on the line (not our chip over the row, nor the power)
            final PickParser.Box pw = p;
            name = PickParser.joinLine(name, boxes, o -> o != pw && o.cx() < Ui.x(0.6, screenW)
                    && !o.text.matches(".*[%?≈:·].*") && ProfileParser.powerValue(o) < 0);
            Row r = new Row();
            r.name = name.text.trim();
            r.power = pv;
            r.powerAlts = ProfileParser.powerCandidates(p);
            r.nameBox = name;
            r.powerBox = p;
            r.button = btn;
            for (PickParser.Box s : stars)
                if (s.b <= btn.cy() && s.b > btn.t - 2 * btn.h()) { r.stars = Integer.parseInt(s.norm().replaceAll("^.*?(\\d)$", "$1")); r.starsRead = true; }
            rows.add(r);
        }
        // a Challenge button with a name at the name column but no power that reads as one ("259.,10T" before
        // 2026-12-09, report 1330: an opponent's row went, the overlay with it): the row stays, power unknown (-1); the
        // stored profile of that name gives it (PvpScreen.showList)
        if (!rows.isEmpty()) {
            Row ref = rows.get(0);
            int dy = ref.nameBox.t - ref.button.t, col = ref.nameBox.l;
            for (PickParser.Box btn : buttons) {
                if (btn.b > bottom) continue;
                boolean taken = false;
                for (Row r : rows) if (Math.abs(r.button.cy() - btn.cy()) < btn.h()) taken = true;
                if (taken) continue;
                PickParser.Box name = null;
                for (PickParser.Box b : boxes) {
                    if (Math.abs(b.l - col) > Ui.w(0.03, screenW) || Math.abs(b.t - (btn.t + dy)) > ref.nameBox.h()) continue;
                    String n = b.norm();
                    if (n.length() < 2 || ProfileParser.powerValue(b) >= 0 || n.matches(".*\\d+[.,]+\\d+.*")) continue;
                    if (name == null || Math.abs(b.t - (btn.t + dy)) < Math.abs(name.t - (btn.t + dy))) name = b;
                }
                if (name == null) continue;
                final PickParser.Box nb = name;
                name = PickParser.joinLine(name, boxes, o -> o != nb && o.cx() < Ui.x(0.6, screenW)
                        && !o.text.matches(".*[%?≈:·].*") && ProfileParser.powerValue(o) < 0 && !o.norm().matches(".*\\d+[.,]+\\d+.*"));
                Row r = new Row();
                r.name = name.text.trim();
                r.power = -1;
                r.powerAlts = new double[0];
                r.nameBox = name;
                // where the power stands on the other rows
                r.powerBox = new PickParser.Box("?", ref.powerBox.l, name.t + (ref.powerBox.t - ref.nameBox.t),
                        ref.powerBox.r, name.t + (ref.powerBox.b - ref.nameBox.t));
                r.button = btn;
                for (PickParser.Box st : stars)
                    if (st.b <= btn.cy() && st.b > btn.t - 2 * btn.h()) { r.stars = Integer.parseInt(st.norm().replaceAll("^.*?(\\d)$", "$1")); r.starsRead = true; }
                rows.add(r);
            }
        }
        rows.sort((a, b) -> Integer.compare(a.nameBox.t, b.nameBox.t));
        // a suffix whose case OCR may have mixed up (q/Q, s/S): the reading closest to the clear rows (one league)
        List<Double> clear = new ArrayList<>();
        for (Row r : rows) if (r.power > 0 && r.powerAlts.length < 2) clear.add(Math.log(r.power));
        if (clear.isEmpty()) for (Row r : rows) if (r.power > 0) clear.add(Math.log(r.power));   // all ambiguous: the majority reading
        if (!clear.isEmpty()) {
            java.util.Collections.sort(clear);
            double median = Math.exp(clear.get(clear.size() / 2));
            for (Row r : rows) if (r.powerAlts.length > 1) r.power = ProfileParser.closest(r.powerAlts, median);
        }
        // unread "+N": from the row's slot (rows are 0.148 W apart, the first name 0.242 W below the title), not its
        // index among the rows read in this frame (a missed row would shift every star below it)
        // The top row is worth as many as there are rows left: +5 with five, +4 once one is fought (2026-12-06, report
        // 2148: "+4" on the top row ... "+1" on the last came out +5 ... +2). The "+N" read on other rows tells where it starts.
        int titleT = title.t;
        java.util.Map<Integer, Integer> tops = new java.util.HashMap<>();
        int[] slots = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            slots[i] = Math.round((rows.get(i).nameBox.t - titleT - Ui.w(0.242, screenW)) / Ui.w(0.148, screenW));
            if (rows.get(i).starsRead) tops.merge(rows.get(i).stars + slots[i], 1, Integer::sum);
        }
        int top = 5, most = 0;
        for (java.util.Map.Entry<Integer, Integer> e : tops.entrySet())
            if (e.getValue() > most || e.getValue() == most && e.getKey() > top) { most = e.getValue(); top = e.getKey(); }
        if (most == 0) top = Math.min(5, Math.max(rows.size(), 1));   // nothing read: one per row, the last +1
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.starsRead) continue;
            r.stars = Math.max(1, Math.min(5, top - slots[i]));
        }
        return rows;
    }
}
