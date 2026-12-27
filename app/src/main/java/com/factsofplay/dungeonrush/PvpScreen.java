package com.factsofplay.dungeonrush;

import android.graphics.Color;

import com.factsofplay.dungeonrush.engine.Build;
import com.factsofplay.dungeonrush.engine.ChallengeAdvice;
import com.factsofplay.dungeonrush.engine.ChallengeParser;
import com.factsofplay.dungeonrush.engine.OpponentModel;
import com.factsofplay.dungeonrush.engine.PickParser;
import com.factsofplay.dungeonrush.engine.ProfileParser;
import com.factsofplay.dungeonrush.engine.PvpSim;
import com.factsofplay.dungeonrush.engine.Ui;
import com.factsofplay.dungeonrush.ui.Theme;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * League PvP and clan war: reads an opponent's profile popup (estimate + win chance, kept per name) and marks the
 * "Choose an Opponent" rows (and the clan war's enemy cards) with the win chance of every opponent whose profile
 * was opened. A clan war fight is the league's fight against the target's PvP
 * snapshot, so the same simulation applies.
 * While any profile popup of another player is on screen (also its item / pet popups) the other screen
 * handlers are skipped: those popups show HIS wings, cloak and pets, not mine.
 */
final class PvpScreen {
    static final int RUNS = 2000;
    /** A profile read more than this long ago is not used on the list. */
    static final long MAX_AGE_MS = 24L * 3600 * 1000;

    private final ScreenHost host;
    private String candidate, done, listSig, lastProfile;
    /** The player the pending reading is of and since when; the player whose result is on screen. */
    private String candidateKey, shownKey;
    private long candidateSince;
    static final long FIRST_RESULT_MS = 1200;
    private double lastProfilePower, lastWin;
    private long lastProfileAt, itemFailLoggedAt;
    private String itemFailLogged = "";
    /** A result screen this soon after a profile was read counts for that opponent. */
    static final long RESULT_WINDOW_MS = 3 * 60 * 1000;
    private ProfileParser.Profile pending;
    /** When the opponent list's chance tags go. */
    private final com.factsofplay.dungeonrush.engine.ListPresence list = new com.factsofplay.dungeonrush.engine.ListPresence();
    private long resultLoggedAt, rowsLoggedAt;
    /**
     * Timing of item / pet popups (2026-11-24: "high-rarity rings seem slower to read"): when the popup now on
     * screen was first seen with nothing read from it, how many frames it took, and whether a frame of it
     * was logged as unreadable.
     */
    private long popupSince;
    private int popupFrames;
    private long popupOcrMs;
    private boolean popupFailLogged;
    /** This open popup's read was logged (also when it gave nothing new: re-opened items are timed too). */
    private boolean popupLogged;
    /** A read popup without the rarity / level words was logged once (the log keeps few lines). */
    private boolean popupShapeLogged;
    /** This frame's popup picture corner from the pixels (null: from the level label alone). */
    private float[] picture;
    private boolean tickShown;
    /** This popup got the red cross (open, not read). */
    private boolean crossShown;

    /** Opponents seen lately on the list or on a profile: the fight screen's name is matched against them. */
    private static final class Opp {
        final String name;
        final double power, win;
        final long seen;
        Opp(String name, double power, double win, long seen) { this.name = name; this.power = power; this.win = win; this.seen = seen; }
    }
    private final java.util.Map<String, Opp> seenOpps = new java.util.LinkedHashMap<>();
    static final long RECENT_MS = 10 * 60 * 1000, BATTLE_MS = 60 * 1000;
    private String battleOpp;
    private long battleAt;

    PvpScreen(ScreenHost host) {
        this.host = host;
    }

    /**
     * @param sampled the profile parsed with tile pixels (CaptureService, while the bitmap was alive); null when
     *                this frame is no undimmed profile popup.
     * @return true when the frame belongs to PvP (other handlers must not look at it).
     */
    boolean onFrame(List<PickParser.Box> boxes, ProfileParser.Profile sampled, int screenW) {
        return onFrame(boxes, sampled, screenW, null);
    }

    /** @param picture an item / pet popup's picture corner found in the pixels (OtherItemParser.pictureCorner), or null */
    boolean onFrame(List<PickParser.Box> boxes, ProfileParser.Profile sampled, int screenW, float[] picture) {
        this.picture = picture;
        bareBoxes = profileBoxes = null;
        onProfile = ProfileParser.isProfileContext(boxes);
        if (onProfile) profileBoxes = boxes;
        fightUnnamed = false;
        if (onProfile) {
            boolean listWasShowing = list.showing();
            list.profileFrame();
            if (listWasShowing) {
                // the opponent list's chips must not stay over a profile (2026-11-14 14:49: an opponent's profile
                // opened again showed the list's chips and no result)
                panelShown = false;
                shown.clear();
                listSig = null;
                host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearPvp("a profile opened"); });
            }
            // one of his pets / items tapped (parsed here, used below)
            com.factsofplay.dungeonrush.engine.CompanionParser.OtherPet op = com.factsofplay.dungeonrush.engine.CompanionParser.parseOtherPet(boxes);
            com.factsofplay.dungeonrush.engine.OtherItemParser.OtherItem oi = op != null ? null : com.factsofplay.dungeonrush.engine.OtherItemParser.parse(boxes);
            boolean shown = com.factsofplay.dungeonrush.engine.OtherItemParser.popupShown(boxes);
            // a popup that was read is open whatever its rarity / level words gave (2026-11-25, an opponent: his cloak,
            // weapon, helmet and gloves were read every frame but not seen as popups: no timing, no tick)
            boolean popup = shown || op != null || oi != null;
            final boolean popupNow = popup;
            if (!popup) bareBoxes = boxes;
            host.runOnMain(() -> { if (host.overlay() != null) host.overlay().setPopupOpen(popupNow); });
            if (popup && !shown && !popupShapeLogged) {
                popupShapeLogged = true;
                StringBuilder sb = new StringBuilder();
                for (PickParser.Box b : boxes) sb.append(b.text).append('@').append(b.l).append(',').append(b.t).append(' ');
                host.log("PvP: popup read but its rarity word not recognized | " + sb);
            }
            if (!popup) {
                popupSince = 0; popupFrames = 0; popupOcrMs = 0; popupFailLogged = false; popupLogged = false; popupShapeLogged = false;
                crossShown = false;
                clearTick();
            }
            else {
                if (popupSince == 0) popupSince = System.currentTimeMillis();
                popupFrames++;
                popupOcrMs += CaptureService.lastOcrMs;
            }
            // one of his pets tapped: its popup tells the pet's level (the power fit can be far off, see OpponentModel)
            // and which pet it is, also when its icon is not learned yet (the popup teaches it: IconLearner)
            if (op != null && op.def != null && merged != null && !merged.pets.contains(op.def) && merged.pets.size() < 3) {
                merged.pets.add(op.def);
                host.log("PvP: " + merged.name + "'s pet from its popup: " + op.def.name + " (" + merged.pets.size() + "/3)");
            }
            if (op != null && merged != null && merged.pets.contains(op.def)) {
                Integer old = merged.petLevels.put(op.def.name, op.level);
                if (old == null || old != op.level) {
                    host.log("PvP: " + merged.name + "'s pet level read: " + op.def.name + " Lv " + op.level + popupTiming());
                    Store.saveOppPetLevels(host.context(), merged.name, merged.power, merged.petLevels);
                    done = null;
                    candidate = null;
                    accept(merged, true);
                } else if (!popupLogged) {
                    host.log("PvP: " + merged.name + "'s pet level read again (no change): " + op.def.name + " Lv " + op.level + popupTiming());
                }
                if (!popupLogged) showTick(boxes, screenW, null);
                popupLogged = true;
                popupRead();
                return true;
            }
            // one of his items tapped: its popup has the item's real values
            if (oi == null && op != null) oi = com.factsofplay.dungeonrush.engine.OtherItemParser.parse(boxes);   // a pet of someone else's list
            if (oi != null && merged != null) {
                double[] old = merged.knownItems.put(oi.slot, oi.values());
                if (oi.slot == com.factsofplay.dungeonrush.engine.Slot.WEAPON) merged.knownWeapon = oi.name;
                if (old == null || !java.util.Arrays.equals(old, oi.values())) {
                    host.log(String.format(Locale.US, "PvP: %s's item read: %s %s (%d/8)%s", merged.name,
                            com.factsofplay.dungeonrush.engine.Labels.slotName(oi.slot), oi.name, merged.knownItems.size(), popupTiming()));
                    Store.saveOppItems(host.context(), merged.name, merged.power, merged.knownItems, merged.knownWeapon);
                    done = null;
                    candidate = null;
                    accept(merged, true);
                } else if (!popupLogged) {
                    host.log(String.format(Locale.US, "PvP: %s's item read again (no change): %s %s%s", merged.name,
                            com.factsofplay.dungeonrush.engine.Labels.slotName(oi.slot), oi.name, popupTiming()));
                }
                if (!popupLogged) showTick(boxes, screenW, oi);
                popupLogged = true;
                popupRead();
                return true;
            }
            String fail = com.factsofplay.dungeonrush.engine.OtherItemParser.lastFailure;
            if (shown && merged != null && !popupLogged && !crossShown && popupFrames >= 2) {
                // open (its rarity and level are on screen) but not read on two frames: a red cross on its picture
                float[] corner = picture != null ? picture : com.factsofplay.dungeonrush.engine.OtherItemParser.pictureCorner(boxes, screenW);
                if (corner != null) {
                    crossShown = true;
                    tickShown = true;
                    host.runOnMain(() -> { if (host.overlay() != null) host.overlay().tick(corner, false); });
                }
            }
            if (popup && fail.isEmpty() && !popupFailLogged && popupFrames >= 2) {
                // a popup whose name matched no item or pet: once per popup, with what OCR saw
                popupFailLogged = true;
                StringBuilder sb = new StringBuilder();
                for (PickParser.Box b : boxes) sb.append(b.text).append('@').append(b.l).append(',').append(b.t).append(' ');
                host.log("PvP: popup still not recognized on frame " + popupFrames + " (name not read?) | " + sb);
            }
            // a new failure at once, the same one again only after a minute (the log keeps few lines)
            if (!fail.isEmpty() && (!fail.equals(itemFailLogged) || System.currentTimeMillis() - itemFailLoggedAt > 60000)) {
                itemFailLoggedAt = System.currentTimeMillis();
                itemFailLogged = fail;
                host.log("PvP: item popup: " + com.factsofplay.dungeonrush.engine.OtherItemParser.lastFailure);
            }
            if (sampled != null && usable(sampled)) { unusable = null; accept(sampled, false); }
            else if (!popup) unusable = sampled == null ? "not parsed: " + (profileFail == null || profileFail.isEmpty() ? "?" : profileFail)
                    : String.format(Locale.US, "%d/8 rarities, %d stats, power %s", rarities(sampled), sampled.stats.size(), PvpSim.k(sampled.power));
            return true;
        }
        clearTick();   // the profile (and its popup) is gone
        shownKey = null;   // opened again: its first result again after FIRST_RESULT_MS
        boxesKey = null;   // and the name / power boxes compared frame to frame
        List<ChallengeParser.Row> rows = ChallengeParser.parse(boxes, screenW);
        if (rows != null && !rows.isEmpty() && rows.size() < 5 && System.currentTimeMillis() - rowsLoggedAt > 30000) {
            // fewer rows than the popup has: keep what OCR saw, to fix the reading from the report
            rowsLoggedAt = System.currentTimeMillis();
            StringBuilder sb = new StringBuilder();
            for (PickParser.Box b : boxes) sb.append(b.text).append('@').append(b.l).append(',').append(b.t).append(" | ");
            host.log("Opponent list: " + rows.size() + " rows read: " + sb);
        }
        if (rows == null) rows = ChallengeParser.parseClanWar(boxes, screenW);
        if (rows != null && !rows.isEmpty()) {
            showList(rows, boxes, screenW);
            return true;
        }
        boolean battle = logResult(boxes);
        // the fight screen: the list's chips go at once (2026-11-26 video: a "%0" chip stood over my fighter for the
        // first second of the fight, the two misses of a closed list take that long)
        boolean showing = list.showing();
        if (list.otherFrame(battle)) {
            boolean title = ChallengeParser.isChallengeScreen(boxes);
            String why = com.factsofplay.dungeonrush.engine.OverlayLog.listGone(battle, host.handedFrom(), title);
            hide(why);
            // the list may still be on screen: the frame goes into the report (issue #20)
            if (showing && com.factsofplay.dungeonrush.engine.OverlayLog.keepFrame(title, host.handedFrom().startsWith("the kept"),
                    listDrawnAt, System.currentTimeMillis()))
                host.keepFrame("PvP list tags removed: " + why);
        }
        return false;
    }

    /** When the list's tags were last drawn after none were on screen (System.currentTimeMillis), -1: never. */
    private long listDrawnAt = -1;

    /**
     * The green tick on the popup's picture: this popup was read. It stays until the popup closes (2026-11-25: shown
     * for 0.9 s it was gone before it was seen on some popups).
     */
    private void showTick(List<PickParser.Box> boxes, int screenW, com.factsofplay.dungeonrush.engine.OtherItemParser.OtherItem item) {
        float[] corner = picture != null ? picture : com.factsofplay.dungeonrush.engine.OtherItemParser.pictureCorner(boxes, screenW);
        if (corner == null) return;
        final float[] at = corner;
        tickShown = true;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().tick(at, true); });
    }

    private void clearTick() {
        if (!tickShown) return;
        tickShown = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearTick(); });
    }

    /** " · on frame 1 (0.4 s), OCR avg 420 ms" for the read just logged. */
    private String popupTiming() {
        if (popupSince == 0 || popupFrames == 0) return "";
        return String.format(Locale.US, " · on frame %d (%.1f s), OCR avg %d ms", popupFrames,
                (System.currentTimeMillis() - popupSince) / 1000.0, popupOcrMs / popupFrames);
    }

    /** The popup on screen gave its item / pet: frames from here on count for the next popup. */
    private void popupRead() {
        popupSince = 0;
        popupFrames = 0;
        popupOcrMs = 0;
        popupFailLogged = false;
    }

    /** The last frame was a profile; it was the fight screen and the opponent's name was not found on it. */
    private boolean onProfile, fightUnnamed;
    private long listAt;
    /** How long after the opponent list a fight may start. */
    static final long FIGHT_STARTS_MS = 10_000;

    /**
     * The boxes of the last frame that showed a profile with no popup over it (issue #23), and of the last one that
     * showed a profile at all (a popup over it too); null: none.
     */
    private List<PickParser.Box> bareBoxes, profileBoxes;

    /** These boxes were handled here as an opponent's profile, with or without a popup over it. */
    boolean onProfile(List<PickParser.Box> boxes) {
        return boxes != null && boxes == profileBoxes;
    }

    /**
     * These boxes were handled here as a profile with no popup over it: the same boxes again make the same panel, so
     * the frame gate may take them again for the same picture (FrameGate BACK) when one of its item popups closes.
     */
    boolean bareProfile(List<PickParser.Box> boxes) {
        return boxes != null && boxes == bareBoxes;
    }

    /** Something on the last frame is still to be read: the profile, the popup over it, or whom the fight is against. */
    boolean wantsFrames() {
        return onProfile ? unusable != null || (popupSince > 0 && !popupLogged) : fightUnnamed;
    }

    /** The list was left just now: the fight screen must be read, not taken for the battle screen known from before. */
    boolean fightExpected() {
        return !list.showing() && !onProfile && battleOpp == null && System.currentTimeMillis() - listAt < FIGHT_STARTS_MS;
    }

    void onStill() {
        // a closed list or profile left one frame without it, then no more frames came: its chips or panel go now
        if (list.still()) hide("the screen stood after a frame without the list or the profile");
        if (pending != null && candidate != null) accept(pending, true);
        // a profile on screen that stays unread: say why, once per reason (2026-12-01, an opponent: no panel and not a
        // word in the log about it)
        if (unusable != null && !unusable.equals(unusableLogged)) {
            unusableLogged = unusable;
            host.log("PvP profile not read: " + unusable);
        }
    }

    /** Why the last profile frame gave no result (null: it did), the reason last logged; CaptureService.profileOf's. */
    private String unusable, unusableLogged;
    volatile String profileFail = "";

    static int rarities(ProfileParser.Profile p) {
        int rar = 0;
        for (ProfileParser.Tile t : p.tiles) if (t.rarity != null) rar++;
        return rar;
    }

    /** Enough of the popup was read (not a frame of the opening animation). */
    static boolean usable(ProfileParser.Profile p) {
        int rar = 0;
        for (ProfileParser.Tile t : p.tiles) if (t.rarity != null) rar++;
        return rar >= 6 && p.stats.size() >= 3 && p.power > 0;
    }

    /** Profiles read in this session (name|power): a profile opened again starts from what was read before. */
    private final java.util.Map<String, ProfileParser.Profile> recent = new java.util.LinkedHashMap<String, ProfileParser.Profile>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, ProfileParser.Profile> e) { return size() > 30; }
    };
    private final java.util.Map<String, java.util.List<java.util.Map<Integer, Integer>>> recentVotes = new java.util.LinkedHashMap<String, java.util.List<java.util.Map<Integer, Integer>>>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, java.util.List<java.util.Map<Integer, Integer>>> e) { return size() > 30; }
    };

    /** Everything read so far of the profile on screen: each frame fills what earlier frames missed. */
    private ProfileParser.Profile merged;
    private java.util.List<java.util.Map<Integer, Integer>> levelVotes;

    /** Every tile read on both with the same rarity and level, at least 6 of them. */
    static boolean sameTiles(ProfileParser.Profile a, ProfileParser.Profile b) {
        if (a.tiles.length != b.tiles.length) return false;
        int same = 0;
        for (int i = 0; i < a.tiles.length; i++) {
            ProfileParser.Tile x = a.tiles[i], y = b.tiles[i];
            if (x == null || y == null) continue;
            if (x.levels.isEmpty() || y.levels.isEmpty()) continue;
            if (!x.levels.get(0).equals(y.levels.get(0))) return false;
            if (x.rarity != null && y.rarity != null && !x.rarity.equals(y.rarity)) return false;
            same++;
        }
        return same >= 6;
    }

    /**
     * The panel stands between his name and his power, placed from the name and power boxes of the last profile
     * frame read. 2026-12-12 (two opponents, v235): after one item popup was read the panel stood down over his
     * items, after the next one under his name, then down and up again: some frames gave other boxes for his name or
     * power. A frame whose boxes put the panel more than 2% of the screen away from the frame before is logged, as a
     * suspicious reading: the log line keeps that frame's OCR (all boxes with their places) and its screenshot.
     */
    private String boxesKey;
    private PickParser.Box lastName, lastPower;
    private int boxesLogged;
    static final int BOXES_LOG_MAX = 4;

    private void checkBoxes(ProfileParser.Profile p) {
        String key = p.name + "|" + p.power;
        if (!key.equals(boxesKey)) {
            boxesKey = key;
            boxesLogged = 0;
        } else if (boxesLogged < BOXES_LOG_MAX) {
            float lim = 0.02f * Math.max(1, Ui.screenH());
            boolean moved = (lastName == null) != (p.nameBox == null) || (lastPower == null) != (p.powerBox == null)
                    || (p.nameBox != null && lastName != null && Math.abs(p.nameBox.b - lastName.b) > lim)
                    || (p.powerBox != null && lastPower != null && Math.abs(p.powerBox.t - lastPower.t) > lim);
            if (moved) {
                boxesLogged++;
                host.log("PvP: " + p.name + "'s name / power boxes moved, suspicious: name " + box(p.nameBox) + " (frame before "
                        + box(lastName) + "), power " + box(p.powerBox) + " (frame before " + box(lastPower) + ")");
            }
        }
        lastName = p.nameBox;
        lastPower = p.powerBox;
    }

    private static String box(PickParser.Box b) {
        return b == null ? "none" : "\"" + b.text + "\"@" + b.l + "," + b.t + "," + b.r + "," + b.b;
    }

    /** A changed power of the same player on screen, waiting for a second frame. */
    private double pendingPower = -1;

    private void accept(ProfileParser.Profile p, boolean still) {
        // the same player (his name, the profile still open) with another power on one frame is a misread: the power icon read as
        // a digit before it ("424.88T" for communism's 24.88T, 2026-12-03, under an item popup). It counts from the
        // second frame in a row that reads it.
        if (merged != null && p.power != merged.power && com.factsofplay.dungeonrush.engine.NameMatch.same(merged.name, p.name)) {
            String was = PvpSim.k(merged.power), now = PvpSim.k(p.power);
            boolean prefix = now.length() > was.length() && now.endsWith(was);
            if (prefix || pendingPower != p.power) {
                pendingPower = prefix ? -1 : p.power;
                host.log("PvP: " + merged.name + "'s power read " + now + " on one frame (was " + was + "), not taken" + (prefix ? " (a digit before it)" : " yet"));
                p.power = merged.power;
                p.powerAlts = merged.powerAlts;
            } else pendingPower = -1;
        } else pendingPower = -1;
        // one player, one name: OCR may read it a little differently from frame to frame ("kite0100" / "kite01O0",
        // "Hunter23" / "Hunter23abc", 2026-11-25), which split his profile, items and pet levels in two
        // a frame with no name read ("?", 2026-12-02) at his power is still him
        if (merged != null && merged.power == p.power && com.factsofplay.dungeonrush.engine.NameMatch.unread(p.name) && !com.factsofplay.dungeonrush.engine.NameMatch.unread(merged.name))
            p.name = merged.name;
        else if (merged != null && merged.power == p.power && com.factsofplay.dungeonrush.engine.NameMatch.same(merged.name, p.name))
            p.name = merged.name.length() >= p.name.length() ? merged.name : p.name;
        // the same power and the same 8 tiles: him, whatever this frame read as his name (a 3-letter name of i / j
        // letters was read with two letters, with i for j, and as "?" on one opening, 2026-12-02)
        else if (merged != null && merged.power == p.power && !com.factsofplay.dungeonrush.engine.NameMatch.unread(merged.name) && sameTiles(merged, p))
            p.name = merged.name;
        else p.name = Store.canonicalName(host.context(), p.name, p.power);
        // pet levels read from his pet popups earlier (kept across restarts while his power is the same)
        for (java.util.Map.Entry<String, Integer> e : Store.oppPetLevels(host.context(), p.name, p.power).entrySet())
            p.petLevels.putIfAbsent(e.getKey(), e.getValue());
        if (p.knownItems.isEmpty()) {
            Object[] ki = Store.oppItems(host.context(), p.name, p.power);
            if (ki != null) {
                @SuppressWarnings("unchecked") java.util.Map<com.factsofplay.dungeonrush.engine.Slot, double[]> m = (java.util.Map<com.factsofplay.dungeonrush.engine.Slot, double[]>) ki[0];
                p.knownItems.putAll(m);
                if (p.knownWeapon == null) p.knownWeapon = (String) ki[1];
            }
        }
        // OCR reads a different subset of the small "Lvl N" texts in each frame: keep what any frame read, so the
        // estimate settles instead of changing with every frame
        boolean same = merged != null && merged.name.equals(p.name) && merged.power == p.power;
        if (!same || levelVotes == null) {
            levelVotes = new java.util.ArrayList<>();
            for (int i = 0; i < 8; i++) levelVotes.add(new java.util.HashMap<>());
            // the same profile opened again: what the earlier opening read (2026-11-15: an opponent's necklace level was
            // read the first time, missed the second time, and her win chance moved from 43 to 44)
            java.util.List<java.util.Map<Integer, Integer>> votes = recentVotes.get(p.name + "|" + p.power);
            if (votes != null) levelVotes = votes;
        }
        // a small "Lvl 8" can come out as 4 in one frame: each tile's level is the one most frames read
        // (only this frame's own readings vote, before the gaps are filled from earlier frames)
        for (int i = 0; i < 8; i++)
            if (p.tiles[i].levels.size() == 1) levelVotes.get(i).merge(p.tiles[i].levels.get(0), 1, Integer::sum);
        ProfileParser.Profile before = same ? merged : recent.get(p.name + "|" + p.power);
        if (before != null) ProfileParser.fillFrom(p, before);
        if (p != merged) checkBoxes(p);
        merged = p;
        recent.put(p.name + "|" + p.power, p);
        recentVotes.put(p.name + "|" + p.power, levelVotes);
        for (int i = 0; i < 8; i++) {
            int best = -1, n = 0;
            for (java.util.Map.Entry<Integer, Integer> v : levelVotes.get(i).entrySet())
                if (v.getValue() > n || (v.getValue() == n && v.getKey() > best)) { best = v.getKey(); n = v.getValue(); }
            if (best > 0) { p.tiles[i].levels.clear(); p.tiles[i].levels.add(best); }
        }
        StringBuilder sb = new StringBuilder(p.name).append('|').append(p.power);
        for (ProfileParser.Tile t : p.tiles) sb.append('|').append(t);
        sb.append(p.stats);
        for (com.factsofplay.dungeonrush.engine.Pets.Def d : p.pets) sb.append('|').append(d.name);   // pets change without the power
        sb.append(p.petLevels);
        for (java.util.Map.Entry<com.factsofplay.dungeonrush.engine.Slot, double[]> e : p.knownItems.entrySet())
            sb.append(e.getKey()).append(java.util.Arrays.toString(e.getValue()));
        String sig = sb.toString();
        if (sig.equals(done)) {
            // the same profile opened again (or the list's chips replaced its panel): show its result again
            if (!panelShown && lastPanel != null) show(lastPanel, p);
            // a changed reading must come on two frames in a row: OCR flickering between two readings of a moving
            // profile would otherwise redo (and log) it every other frame
            candidate = null;
            pending = null;
            return;
        }
        if (!still && !sig.equals(candidate)) {
            // The same reading on two frames confirms it, or the screen standing still. A profile whose preview keeps
            // moving (his pets and wings animate) never stands still, and OCR reads its small "Lvl" texts a little
            // differently on each frame: the first result for a player then never came (2026-12-01, an opponent, open for
            // 10 s with no panel and no log line). His first result comes after FIRST_RESULT_MS of usable frames.
            String key = p.name + "|" + p.power;
            long now = System.currentTimeMillis();
            if (!key.equals(candidateKey)) { candidateKey = key; candidateSince = now; }
            boolean firstForHim = !key.equals(shownKey);
            if (!(firstForHim && now - candidateSince >= FIRST_RESULT_MS)) { candidate = sig; pending = p; return; }
        }
        shownKey = p.name + "|" + p.power;
        candidate = null;
        pending = null;
        done = sig;

        Build b = Store.load(host.context());
        PvpSim.Fighter me = PvpSim.of(b);
        OpponentModel.Estimate e = OpponentModel.estimate(p);
        int[] past0 = Store.oppResults(host.context(), p.name, p.power);
        long fightsCpu = android.os.Debug.threadCpuTimeNanos();
        PvpSim.Result r = PvpSim.simulateUncertain(me, e.fighter, e.sigma, RUNS, p.name.hashCode(), past0[0], past0[1]);
        String kindNote = null, kindShort = null;
        if (!e.kindSure) {
            // both Melee and Ranged Damage on the profile: the weapon could be either; show the worse case
            OpponentModel.Estimate e2 = OpponentModel.estimate(p, !e.fighter.ranged);
            PvpSim.Result r2 = PvpSim.simulateUncertain(me, e2.fighter, e2.sigma, RUNS, p.name.hashCode(), past0[0], past0[1]);
            double winMelee = e.fighter.ranged ? r2.win : r.win, winRanged = e.fighter.ranged ? r.win : r2.win;
            kindNote = String.format(Locale.US, "weapon type unknown: %.0f%% if melee, %.0f%% if ranged", winMelee * 100, winRanged * 100);
            kindShort = com.factsofplay.dungeonrush.engine.T.t("pvp.warn.kind", com.factsofplay.dungeonrush.engine.T.pct(winMelee), com.factsofplay.dungeonrush.engine.T.pct(winRanged));
            if (r2.win < r.win) { e = e2; r = r2; }
            e.notes.add(0, kindNote);
        }
        host.fightsRun(android.os.Debug.threadCpuTimeNanos() - fightsCpu);
        int[] past = Store.oppResults(host.context(), p.name, p.power);
        // shown: the bad case (PvpSim.cautious), the estimate's middle stays in the log
        final double shown = PvpSim.cautious(me, e.fighter, r);
        if (past[0] + past[1] > 0) {
            e.notes.add(0, String.format(Locale.US, "your results: wins %d, losses %d", past[0], past[1])
                    + (r.resultsUsed > 0 && Math.abs(r.winWithResults - r.win) >= 0.01
                        ? String.format(Locale.US, " (%.0f%% with your results)", r.winWithResults * 100)
                        : r.resultsContradict ? " (they contradict the estimate: maybe written to the wrong opponent)" : ""));
        }
        String edge = PvpSim.edgeNote(me, e.fighter, r);
        if (edge != null) e.notes.add(0, edge);
        if (me.pets.isEmpty()) e.notes.add("your pets not counted: open your equipped pets' popups once");
        lastProfile = p.name;
        lastProfilePower = p.power;
        lastProfileAt = System.currentTimeMillis();
        lastWin = shown;
        seenOpps.put(p.name, new Opp(p.name, p.power, shown, lastProfileAt));
        java.util.List<String> saved = new java.util.ArrayList<>();
        if (e.weapon != null) saved.add("weapon " + e.weapon);
        saved.addAll(e.notes);
        Store.saveOpponent(host.context(), e.fighter, p.power, shown, e.sigma, saved.isEmpty() ? null : String.join(" · ", saved), PvpSim.sig(me));
        if (!me.pets.isEmpty()) {
            StringBuilder mp = new StringBuilder("PvP: my pets");
            for (com.factsofplay.dungeonrush.engine.Pets.Equipped pe : me.pets) mp.append(' ').append(pe.def.name).append(" Lv ").append((long) pe.level);
            host.log(mp.toString());
        }
        host.log(String.format(Locale.US, "PvP opponent %s (%s): win %.0f%% shown (bad case), estimate %.0f%% (range %.0f%%-%.0f%%, sigma %.2f) · you in %d hits, he in %d hits · avg %.1f s | %s | read: %s",
                p.name, PvpSim.k(p.power), shown * 100, r.win * 100, r.lo * 100, r.hi * 100, e.sigma, r.myHits, r.theirHits, r.avgTime, e.describe(), p.describe()));

        OverlayView.Pvp v = new OverlayView.Pvp();
        v.title = com.factsofplay.dungeonrush.engine.T.t("pvp.win") + " " + com.factsofplay.dungeonrush.engine.T.pct(shown);
        v.titleColor = color(shown);
        v.win = shown;
        v.itemsRead = p.knownItems.size();
        // his pet circles, also those whose pet is not recognised yet: "0/3" until he taps them, not "?"
        v.petsTotal = Math.max(p.pets.size(), Math.min(3, p.petCircles));
        for (com.factsofplay.dungeonrush.engine.Pets.Def d : p.pets) if (p.petLevels.containsKey(d.name)) v.petsRead++;
        if (past[0] + past[1] > 0) v.record = com.factsofplay.dungeonrush.engine.T.t("pvp.record", past[0], past[1]);
        // one warning, the one that changes the most what he should do
        if (me.pets.isEmpty()) v.warn = com.factsofplay.dungeonrush.engine.T.t("pvp.warn.pets");
        else if (kindShort != null) v.warn = kindShort;
        // no "kıl payı" / "always lost" lines (2026-11-29): the number shown is the bad case already
        else if (r.resultsContradict) v.warn = com.factsofplay.dungeonrush.engine.T.t("pvp.warn.results");
        else if (p.unreadStats() > 0) v.warn = com.factsofplay.dungeonrush.engine.T.t("pvp.warn.stat");
        // marks on his tiles (top-right corner) and pets: which popups are still to open
        if (p.pitch > 0) {
            for (int i = 0; i < 8; i++) {
                ProfileParser.Tile t = p.tiles[i];
                if (t.cx <= 0 || t.cy <= 0) continue;
                v.marks.add(new float[]{t.cx + 0.36f * p.pitch, t.cy - 0.36f * p.pitch, 0.13f * p.pitch,
                        p.knownItems.containsKey(ProfileParser.TILE_SLOTS[i]) ? 1 : 0});
            }
            if (p.petY > 0 && p.petXs.size() == p.pets.size())
                for (int i = 0; i < p.pets.size(); i++)
                    v.marks.add(new float[]{p.petXs.get(i) + 0.24f * p.pitch, p.petY - 0.24f * p.pitch, 0.11f * p.pitch,
                            p.petLevels.containsKey(p.pets.get(i).name) ? 1 : 0});
        }
        v.line1 = line1(p.name, r);
        lastPanel = v;
        host.tip("profile");
        show(v, p);
    }

    /** The result panel of the profile on screen and whether it is shown (the list's chips use the same overlay). */
    private OverlayView.Pvp lastPanel;
    private boolean panelShown;

    private void show(OverlayView.Pvp v, ProfileParser.Profile p) {
        if (p.nameBox != null && p.powerBox != null) {
            v.top = p.nameBox.b + 8;
            v.bottom = p.powerBox.t - 8;
        } else if (p.powerBox != null && p.pitch > 0) {
            // no name read: its bottom is 2.6 to 2.8 tiles above the power in the test screens, not the screen top
            v.top = p.powerBox.t - 2.5f * p.pitch;
            v.bottom = p.powerBox.t - 8;
        }
        panelShown = true;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showPvp(v); });
    }

    /** What a row showed last; kept for a moment when ML Kit misses that row in one frame (no flicker). */
    private static final class Shown {
        String name;
        int stars;
        double win;          // -1 = no profile read
        float right, cy;
        long seen;
    }

    private final java.util.Map<String, Shown> shown = new java.util.LinkedHashMap<>();
    /** The advice logged last, without its time left. */
    private String adviceSaid = "";
    // a row OCR misses is kept until another name is read at its place or the list closes; frames stop while the
    // screen is still, so a frame that missed a row would otherwise decide what stays on screen
    static final long KEEP_MS = 15000;

    private void showList(List<ChallengeParser.Row> rows, List<PickParser.Box> boxes, int screenW) {
        sawFightSinceResult = true;   // back on the list: the next end popup is another fight
        JSONObject cache = Store.opponents(host.context());
        Build b = Store.load(host.context());
        PvpSim.Fighter me = PvpSim.of(b);
        String meSig = PvpSim.sig(me);
        long now = System.currentTimeMillis();
        StringBuilder sig = new StringBuilder();
        boolean clan = rows.get(0).clan, allShown = true;
        StringBuilder log = new StringBuilder(clan ? "Clan war targets:" : "PvP opponent list:");
        for (ChallengeParser.Row row : rows) {
            double win = -1;
            JSONObject o = cache.optJSONObject(Store.opponentKey(row.name));
            // power not read on the list (ChallengeParser: -1): only his name, as stored, says who he is
            if (row.power < 0) {
                if (o == null || !o.has("power")) {
                    allShown = false;
                    continue;
                }
                row.power = o.optDouble("power");
            }
            if (o == null) {
                // the list may read his name a little differently than his profile did ("roveró" / "rover6")
                java.util.Map<String, Double> powers = new java.util.HashMap<>();
                for (java.util.Iterator<String> it = cache.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject c = cache.optJSONObject(k);
                    if (c != null && now - c.optLong("t") < MAX_AGE_MS) powers.put(k, c.optDouble("power", 0));
                }
                String k = com.factsofplay.dungeonrush.engine.NameMatch.find(Store.opponentKey(row.name), row.power, powers);
                if (k != null) o = cache.optJSONObject(k);
            }
            if (o != null && now - o.optLong("t") < MAX_AGE_MS) {
                // his profile (read with his gear) knows which case of the suffix is right
                if (row.powerAlts.length > 1 && o.has("power")) row.power = ProfileParser.closest(row.powerAlts, o.optDouble("power"));
                double ratio = row.power / Math.max(1, o.optDouble("power", row.power));
                // a power off by more than half is a misread number, not a stronger player since his profile was
                // read (2026-11-29: "7.39T" read "139T" made an opponent 4x stronger on the list: %0 next to %39)
                if (ratio > 1.5 || ratio < 1 / 1.5) ratio = 1;
                if (Math.abs(ratio - 1) <= 0.02 && (meSig + "|bad").equals(o.optString("me"))) {
                    // the same opponent against the same me: the number his profile showed (2026-11-15: an opponent
                    // %43 on his profile, %45 on the list from a second, shorter simulation)
                    win = o.optDouble("win");
                } else {
                    PvpSim.Fighter f = Store.fighterFrom(row.name, o);
                    if (Math.abs(ratio - 1) > 0.02) { f.hit *= Math.sqrt(ratio); f.maxHp *= Math.sqrt(ratio); }
                    // same runs and seed as the profile's simulation
                    win = PvpSim.cautious(me, f, PvpSim.simulateUncertain(me, f, o.optDouble("sig", 0), RUNS, o.optString("name", row.name).hashCode()));
                }
            }
            Shown sh = new Shown();
            sh.name = row.name;
            sh.stars = row.stars;
            sh.win = win;
            // keep the chip clear of the Challenge button (the button is wider than its word)
            sh.right = row.button.l - Math.round(com.factsofplay.dungeonrush.engine.Ui.w(0.045, screenW));
            sh.cy = (row.nameBox.t + row.powerBox.b) / 2f;
            sh.seen = now;
            // a different name now sits where an old row was: the list changed
            for (java.util.Iterator<Shown> it = shown.values().iterator(); it.hasNext(); ) {
                Shown old = it.next();
                if (!old.name.equals(sh.name) && Math.abs(old.cy - sh.cy) < 40) it.remove();
            }
            shown.put(row.name, sh);
            seenOpps.put(row.name, new Opp(row.name, row.power, win, now));
            sig.append(row.name).append(win).append(';');
            log.append(' ').append(row.name).append(clan ? " " + PvpSim.k(row.power) + " " + row.stars + "p" : " +" + row.stars)
                    .append(win < 0 ? " ?" : String.format(Locale.US, " %.0f%%", win * 100)).append(',');
        }
        shown.values().removeIf(sh -> now - sh.seen > KEEP_MS);
        List<ChallengeAdvice.Row> chances = new java.util.ArrayList<>();
        for (Shown sh : shown.values()) chances.add(new ChallengeAdvice.Row(sh.win, sh.stars));
        if (!clan && ChallengeParser.challenges(boxes, screenW) > shown.size()) allShown = false;   // a row not read at all
        ChallengeAdvice.Result advice = ChallengeAdvice.of(chances, allShown, clan, now);
        int place = 0;
        // the small line is the expected gain (win chance x the row's trophies, "+5" for the first row), not an
        // error margin: 2026-11-24 he read "≈ +0.1" as one and wondered why opening the items did not shrink it
        OverlayView.Pvp v = new OverlayView.Pvp();
        for (Shown sh : shown.values()) {
            boolean star = place++ == advice.star;
            if (sh.win < 0) v.tags.add(new OverlayView.Tag("?", com.factsofplay.dungeonrush.engine.T.t("pvp.openprofile"), Theme.TEXT_DIM, sh.right, sh.cy, false));
            else v.tags.add(new OverlayView.Tag(com.factsofplay.dungeonrush.engine.T.pct(sh.win), null,
                    color(sh.win), sh.right, sh.cy, star));
        }
        com.factsofplay.dungeonrush.engine.T.Msg note = advice.message();
        if (note != null) {
            v.note = note.loc();
            v.noteArea = ChallengeAdvice.noteArea(boxes, screenW);
            v.noteColor = advice.kind == ChallengeAdvice.Kind.ATTACK ? Theme.STAR : Theme.TEXT;
        }
        String said = advice.kind + (note == null ? "" : " " + note.en().replaceAll("\\d+h \\d+m|\\d+m", "…"));
        if (!said.equals(adviceSaid)) {
            adviceSaid = said;
            if (!clan) host.log("PvP opponent list advice: " + (note == null ? advice.star < 0 ? "none (a row was not read)" : "star" : note.en()));
        }
        String s = sig.toString();
        if (!s.equals(listSig)) {
            listSig = s;
            host.log(log.toString());
        }
        if (!shown.isEmpty()) host.tip(clan ? "clan" : "list");
        if (!list.showing()) listDrawnAt = now;
        list.listFrame();
        listAt = now;
        panelShown = false;
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().showPvp(v); });
    }

    /** The fight screen: whom the fight is against, by the name over his fighter (BattleName). */
    private boolean noteBattle(List<PickParser.Box> boxes) {
        long now = System.currentTimeMillis();
        boolean progress = false;
        for (PickParser.Box b : boxes)
            if (PickParser.normalize(b.text).replaceAll("[^a-z]", "").contains("battleinprogress")) progress = true;
        seenOpps.values().removeIf(o -> now - o.seen > RECENT_MS);
        if (seenOpps.isEmpty()) return progress;
        List<String> texts = new java.util.ArrayList<>();
        for (PickParser.Box b : boxes) texts.add(b.text);
        String name = com.factsofplay.dungeonrush.engine.BattleName.find(texts, seenOpps.keySet());
        if (name == null) {
            fightUnnamed = progress;
            return progress;
        }
        if (!name.equals(battleOpp) || now - battleAt > BATTLE_MS) host.log("PvP fight screen: opponent " + name);
        battleOpp = name;
        battleAt = now;
        return true;
    }

    /**
     * The end popup of a fight: logged with the opponent, to check the predictions later. The opponent is the name
     * read on the fight screen; without it, the profile opened just before (list -> profile -> close -> Challenge).
     */
    /** @return true when this frame is the fight screen (his name over his fighter, or "Battle in Progress") */
    /** The trophies of a Victory ("Rewards" with "+2" under it), or null. */
    static Integer reward(List<PickParser.Box> boxes) {
        PickParser.Box rw = null;
        for (PickParser.Box b : boxes) if (PickParser.normalize(b.text).replaceAll("[^a-z]", "").equals("rewards")) rw = b;
        if (rw == null) return null;
        for (PickParser.Box b : boxes) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\+\\s?(\\d)$").matcher(b.text.trim());
            if (m.matches() && b.t > rw.b && b.t - rw.b < 4 * rw.h()) return Integer.parseInt(m.group(1));
        }
        return null;
    }

    /** A fight screen without its end popup, or the opponent list, seen since the last result was logged. */
    private boolean sawFightSinceResult;

    private boolean logResult(List<PickParser.Box> boxes) {
        boolean battle = noteBattle(boxes);
        String hit = null;
        for (PickParser.Box b : boxes) {
            // the game's end popup: "Victory!" / "Defeat"
            String n = PickParser.normalize(b.text).replaceAll("[^a-z]", "");
            if (n.equals("victory") || n.equals("defeat")) hit = b.text;
        }
        if (hit == null) {
            if (battle) sawFightSinceResult = true;
            return battle;
        }
        // the dungeon's and co-op's end popups say "Defeat" too (BattleName.otherEnd)
        String other = com.factsofplay.dungeonrush.engine.BattleName.otherEnd(boxes);
        if (other != null) {
            if (System.currentTimeMillis() - resultLoggedAt >= 20000) {
                resultLoggedAt = System.currentTimeMillis();
                host.log("PvP: \"" + hit + "\" on a " + other + " end screen, not a PvP fight");
            }
            return battle;
        }
        // one end popup is seen over several frames: logged once. A fight or the list seen since then is a new fight
        // (2026-11-29: three fights against one opponent in 30 s, the middle Defeat fell in the 20 s and was not counted)
        if (!sawFightSinceResult && System.currentTimeMillis() - resultLoggedAt < 20000) return battle;
        sawFightSinceResult = false;
        long now = System.currentTimeMillis();
        resultLoggedAt = now;
        StringBuilder sb = new StringBuilder("PvP result screen: ").append(hit);
        String name = null;
        double power = 0, win = -1;
        Opp fought = battleOpp != null && now - battleAt < BATTLE_MS ? seenOpps.get(battleOpp) : null;
        String how = "read on the fight screen";
        if (fought == null) {
            // a Victory shows only my fighter (2026-11-29 screenshot): its reward "+N" is the stars of the list row
            // he was in, when one row alone had them
            Integer stars = reward(boxes);
            Shown only = null;
            int n = 0;
            if (stars != null)
                for (Shown sh : shown.values()) if (sh.stars == stars && now - sh.seen < RECENT_MS) { only = sh; n++; }
            if (n == 1 && seenOpps.containsKey(only.name)) {
                fought = seenOpps.get(only.name);
                how = "from the list row with reward +" + stars;
            }
        }
        if (fought != null) {
            name = fought.name;
            power = fought.power;
            win = fought.win;
            sb.append(" · opponent ").append(name).append(" (").append(how).append(")");
        } else {
            // a fight is started from the list, so the profile opened last says nothing (2026-11-22: four fights
            // against one opponent were logged for another, opened just before): not counted for anyone
            sb.append(" · opponent not read on the fight screen, the result was written to nobody");
            if (lastProfile != null) sb.append(" (last profile opened: ").append(lastProfile).append(')');
        }
        battleOpp = null;
        if (name != null && power > 0) {
            boolean won = PickParser.normalize(hit).contains("victory");
            int[] wl = Store.addOppResult(host.context(), name, power, won);
            sb.append(String.format(Locale.US, " · your results with %s: wins %d, losses %d", name, wl[0], wl[1]))
                    .append(win < 0 ? " (no estimate)" : String.format(Locale.US, " (estimate %.0f%%)", win * 100));
        }
        host.log(sb.toString());
        Store.addFight(host.context(), sb.toString().replace("PvP result screen: ", ""));
        return battle;
    }

    /** "4 vs 3 hits" alone reads like a loss; say how many of his hits actually land (a melee one walking in may land none). */
    static String line1(String name, PvpSim.Result r) {
        String his = r.theirLanded < 0.5 ? "it ends before he reaches you"
                : String.format(Locale.US, "he takes you down in %d hits (lands %.1f on average)", r.theirHits, r.theirLanded);
        return String.format(Locale.US, "%s: you take him down in %d hits, %s · ~%.1f s", name, r.myHits, his, r.avgTime);
    }

    /** The game is not in front any more (home screen, another app): nothing of PvP may stay on screen. */
    void hide() {
        hide(null);
    }

    /** @param why why the tags or the panel go, for the log */
    void hide(String why) {
        onProfile = false;
        boxesKey = null;
        merged = null;
        levelVotes = null;
        done = null;
        candidate = null;
        pending = null;
        listSig = null;
        shown.clear();
        lastPanel = null;
        panelShown = false;
        list.hidden();
        host.runOnMain(() -> { if (host.overlay() != null) host.overlay().clearPvp(why); });
    }

    static int color(double win) {
        if (win >= 0.7) return Theme.UP;
        if (win >= 0.4) return Theme.YELLOW;
        return Color.rgb(255, 107, 107);
    }
}
