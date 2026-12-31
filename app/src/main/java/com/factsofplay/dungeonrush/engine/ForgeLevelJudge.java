package com.factsofplay.dungeonrush.engine;

/**
 * Whether a forge level reading is stored (issue #53: "Lvl 101" was stored as 1). A forge level rises one step at a
 * time, so a sure reading just above the stored level is taken at once. Anything else (a drop, as with a new game
 * account, or a jump) is held and stored only when it is read again AGAIN_MS later or on the other screen: the same
 * still screen can be misread twice, a real change is there on the next look. A text with two meanings ("Lv158": 58 or
 * 158) stores nothing but such a small step; the popup or a sure reading of the main screen tells it.
 */
public final class ForgeLevelJudge {
    /** The most levels the forge can be up since the app last read it and still be taken from one reading. */
    static final int STEP = 3;
    /** A held reading counts for a second time after this long, or from the other screen (popup, main screen). */
    static final long AGAIN_MS = 30_000;

    public static final class Verdict {
        /** The level to store; 0: keep the stored one. */
        public final int level;
        /** The reading stands for the level that is stored now: its time counts. */
        public final boolean confirmed;
        /** For the log, "" when there is nothing new to say. */
        public final String line;

        Verdict(int level, boolean confirmed, String line) {
            this.level = level;
            this.confirmed = confirmed;
            this.line = line;
        }
    }

    /** The reading held back: its level (0 none), when it was first read and on which screen. */
    private int held;
    private long heldAt;
    private boolean heldPopup;
    /** The lines said since the last level stored: the main screen is read every few seconds. */
    private final java.util.Set<String> said = new java.util.HashSet<>();

    /** @param now a clock that only runs forward, ms */
    public Verdict take(ForgeLevelParser.Reading r, int stored, long now) {
        int v = r.levels[0];
        if (r.levels.length > 1) {
            for (int x : r.levels) if (stored > 0 && x > stored && x - stored <= STEP) return store(x);
            return new Verdict(0, false, once("Forge level not told: " + v + " or " + r.levels[1]
                    + (stored > 0 ? ", stored " + stored : ", none stored") + " · read from \"" + r.raw + "\""));
        }
        if (v == stored) {
            held = 0;
            return new Verdict(0, true, "");
        }
        if (!r.oneTitle) {
            if (stored <= 0 || v > stored && v - stored <= STEP) return store(v);
            // what the old misreading left behind ("101" kept as 1, "102" as 2): healed by the first reading that is sure
            if (v > 100 && stored <= v - 100) return store(v);
        }
        if (held == v && (now - heldAt >= AGAIN_MS || heldPopup != r.popup)) return store(v);
        if (held != v) {
            held = v;
            heldAt = now;
            heldPopup = r.popup;
        }
        return new Verdict(0, false, once("Forge level " + v + " read" + (stored > 0 ? " against the stored " + stored : ", none stored")
                + ": kept until a later reading agrees · read from \"" + r.raw + "\""));
    }

    private Verdict store(int level) {
        held = 0;
        said.clear();
        return new Verdict(level, true, "");
    }

    private String once(String line) {
        return said.add(line) ? line : "";
    }
}
