package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Another player's profile popup (PvP opponent list, leaderboard, chat): name, power, the 8 gear tiles
 * (rarity from the tile colour, level from "Lvl N", rune from the "+N" badge) and the total stat list.
 *
 * Tile order (game layout): weapon, helmet, gloves, wings / offhand, necklace, ring, cloak.
 * Geometry is taken relative to the screen width (measured on the maintainer's phone, 1182 px wide):
 * tile pitch 0.1476 W, the 4 columns centred; row 1 one pitch below the power text.
 */
public final class ProfileParser {
    private ProfileParser() {}

    public static final Slot[] TILE_SLOTS = {Slot.WEAPON, Slot.HELMET, Slot.GLOVES, Slot.WINGS,
            Slot.OFFHAND, Slot.NECKLACE, Slot.RING, Slot.CLOAK};

    /** Rarity colours as the game draws them; index = rarity order (Common .. Ultimate). */
    static final int[][] RARITY_RGB = {
            {202, 202, 202}, {224, 198, 157}, {181, 224, 92}, {69, 196, 255}, {255, 221, 97}, {162, 136, 242},
            {73, 168, 114}, {60, 74, 194}, {230, 97, 97}, {255, 178, 54}, {100, 76, 173}};
    public static final String[] RARITY_NAMES = {"Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic",
            "Artifact", "Ancient", "Immortal", "Divine", "Ultimate"};

    public static final class Tile {
        public Integer rarity, rune;
        /** The badge number read from its digits with the game's font, when it differs from the chip colour. */
        public Integer runeDigits;
        /** Level candidates from OCR, most likely first; empty = not read. */
        public final List<Integer> levels = new ArrayList<>();
        public int cx, cy;

        @Override
        public String toString() {
            return (rarity == null ? "?" : RARITY_NAMES[rarity]) + " lv" + (levels.isEmpty() ? "?" : levels.toString().replace(" ", ""))
                    + " +" + (rune == null ? "?" : rune) + (runeDigits == null ? "" : "(rakam " + runeDigits + ")");
        }
    }

    public static final class Profile {
        public String name;
        public double power;
        /** Every power the word can mean when OCR mixed up the case of the suffix (q/Q, s/S); >1 = ambiguous. */
        public double[] powerAlts = new double[0];
        public final Map<String, Double> stats = new LinkedHashMap<>();
        public final Tile[] tiles = new Tile[8];
        public int pitch;
        /** Where his pet icons sit (centres, screen pixels), in the order of pets; petY 0 = not found. */
        public int petY;
        public final List<Integer> petXs = new ArrayList<>();
        /** How many pet circles the profile shows, recognised or not (PetMatcher.circles); 0 = not seen. */
        public int petCircles;
        /** The weapon on the weapon tile, found from its icon (WeaponMatcher); null = not recognised. */
        public String weaponName;
        public Boolean weaponRanged;
        public PickParser.Box powerBox, nameBox;
        /** ML Kit's stat lines with their place (key, value, centre y), to be matched with the font reading. */
        public final List<Object[]> statLines = new ArrayList<>();
        /** My own profile popup (Dungeon screen), not another player's. */
        public boolean own;
        /** The equipped pets, from their icons (PetMatcher); empty = not read. */
        public final List<Pets.Def> pets = new ArrayList<>();
        /** Levels of his pets read from their popups (pet name -> level); the others are fitted to his power. */
        public final Map<String, Integer> petLevels = new LinkedHashMap<>();
        /** His items read from their popups: slot -> {damage, health, cloak %} as OtherItemParser gives them. */
        public final Map<Slot, double[]> knownItems = new java.util.EnumMap<>(Slot.class);
        /** The weapon's name from its popup (its kind and projectile speed follow from it). */
        public String knownWeapon;
        /** Top of the Block / Report buttons under the stat list (-1 = not seen). */
        public int buttonsTop = -1;
        /** Stat rows of text seen in the pixels (0 = not looked at); more rows than stats = some line unread. */
        public int statRows;
        /** The stats the font read (they win over ML Kit's in later frames too). */
        public final Map<String, Double> fontStats = new LinkedHashMap<>();
        /** What the font reading changed against ML Kit (for the report). */
        public final List<String> statFixes = new ArrayList<>();

        /** This reading as it is now: PvpScreen fills the one it gets from earlier frames and popups. */
        public Profile copy() {
            Profile c = new Profile();
            c.name = name;
            c.power = power;
            c.powerAlts = powerAlts;
            c.stats.putAll(stats);
            for (int i = 0; i < tiles.length; i++) {
                if (tiles[i] == null) continue;
                Tile t = c.tiles[i] = new Tile();
                t.rarity = tiles[i].rarity;
                t.rune = tiles[i].rune;
                t.runeDigits = tiles[i].runeDigits;
                t.levels.addAll(tiles[i].levels);
                t.cx = tiles[i].cx;
                t.cy = tiles[i].cy;
            }
            c.pitch = pitch;
            c.petY = petY;
            c.petXs.addAll(petXs);
            c.petCircles = petCircles;
            c.weaponName = weaponName;
            c.weaponRanged = weaponRanged;
            c.powerBox = powerBox;
            c.nameBox = nameBox;
            c.statLines.addAll(statLines);
            c.own = own;
            c.pets.addAll(pets);
            c.petLevels.putAll(petLevels);
            c.knownItems.putAll(knownItems);
            c.knownWeapon = knownWeapon;
            c.buttonsTop = buttonsTop;
            c.statRows = statRows;
            c.fontStats.putAll(fontStats);
            c.statFixes.addAll(statFixes);
            return c;
        }

        /** Stat lines on screen that neither the font nor ML Kit could read. */
        public int unreadStats() {
            return Math.max(0, statRows - stats.size());
        }

        /**
         * Every row of the stat list was read, by its places: the rows follow one another evenly, the first one under
         * the tiles and the last one over the buttons as far as always (54 recorded readings of 10 to 14 rows on a 1272
         * px screen, 2026-12-28, in row steps: 1 between rows, 6.3 to the second row of tiles, 1.5 to the buttons). A
         * notice of the app over the list fails it too.
         */
        public boolean statsComplete() {
            if (unreadStats() > 0 || statLines.size() < 3 || buttonsTop < 0 || tiles[4] == null) return false;
            List<Integer> y = new ArrayList<>(), steps = new ArrayList<>();
            for (Object[] l : statLines) y.add((Integer) l[2]);
            Collections.sort(y);
            for (int i = 1; i < y.size(); i++) steps.add(y.get(i) - y.get(i - 1));
            Collections.sort(steps);
            double step = steps.get(steps.size() / 2);
            return steps.get(0) > 0.5 * step && steps.get(steps.size() - 1) < 1.5 * step
                    && y.get(0) - tiles[4].cy < 6.8 * step && buttonsTop - y.get(y.size() - 1) < 2 * step;
        }

        public String describe() {
            StringBuilder sb = new StringBuilder(name).append(" power ").append(PvpSim.k(power).replace("K", "K"));
            sb.append(" | ");
            for (int i = 0; i < 8; i++) sb.append(Labels.slotName(TILE_SLOTS[i])).append(' ').append(tiles[i]).append(i < 7 ? ", " : "");
            sb.append(" | ").append(stats);
            if (!pets.isEmpty()) {
                sb.append(" | petler:");
                for (Pets.Def d : pets) sb.append(' ').append(d.name);
            }
            if (!statFixes.isEmpty()) sb.append(" | fonttan: ").append(String.join(", ", statFixes));
            if (unreadStats() > 0) sb.append(" | unreadable stat lines: ").append(unreadStats());
            return sb.toString();
        }
    }

    /** A profile popup of another player is on screen (also while one of its item / pet popups is open). */
    public static boolean isProfileContext(List<PickParser.Box> boxes) {
        boolean report = false, friend = false;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            // league / ranking profiles have Block, Report, Add Friend; a clan war target's profile only Block and
            // Add Friend (2026-11-15)
            if (n.equals("report") || isBlockButton(b, boxes)) report = true;
            // after a friend request the button reads "Sent" (2026-11-30, an opponent: his profile was lost on that tap)
            if (n.contains("addfriend") || n.equals("friend") || n.equals("sent")) friend = true;
        }
        return report && friend;
    }

    /** The profile's red "Block" button, not the word of a "+2.67% Block Chance" stat line. */
    static boolean isBlockButton(PickParser.Box b, List<PickParser.Box> boxes) {
        if (!b.norm().equals("block")) return false;
        for (PickParser.Box o : boxes)
            if (o != b && Math.abs(o.cy() - b.cy()) < b.h() && (o.norm().startsWith("chance") || o.norm().endsWith("%"))) return false;
        return true;
    }

    /**
     * The game's number suffixes, case-sensitive:
     * "", K, M, B, T, q, Q, s, S, O, N, D (each x1000), then two lower-case letters aa, ab, ac ... (x1000 each).
     */
    static final String SUFFIXES = "KMBTqQsSOND";
    static final Pattern POWER = Pattern.compile("^[^0-9]{0,2}(\\d+(?:\\.\\d+)?)([A-Za-z]{1,2})$");

    /**
     * ML Kit reads a zero in a power as the letter "O" ("9.4OB") and a one as "l" / "i": fixed inside numbers. An "O"
     * at the very end stays: it is the game's suffix for 1e27. Not before a digit for "l"/"i": the swords icon can be
     * read as a letter.
     */
    public static String digits(String s) {
        return s.replaceAll("(?<=[\\d.])[oO](?=[\\d.A-Za-z])|[oO](?=[\\d.])", "0")
                .replaceAll("(?<=[\\d.])[il](?=[\\d.A-Za-z])|(?<=[\\d.])[il]$", "1");
    }

    /**
     * ML Kit reads the suffix "q" (1e15) as "g" now and then: "3.01g" for an opponent in the Challenge list (2026-12-06, report
     * 2148), and his row went without a chance. "g" is none of the game's suffixes on its own.
     */
    static String gIsQ(String u) {
        return u.equals("g") ? "q" : u;
    }

    /** Multiplier of a suffix, or -1 when it is none of the game's. */
    public static double suffix(String u) {
        u = gIsQ(u);
        if (u.length() == 1) {
            int i = SUFFIXES.indexOf(u);
            // ML Kit sometimes lower-cases: k, m, b, t, n, d have no lower-case twin in the list
            if (i < 0 && "kmbtndo".contains(u)) i = SUFFIXES.indexOf(u.toUpperCase(java.util.Locale.ROOT));
            return i < 0 ? -1 : Math.pow(1000, i + 1);
        }
        char a = u.charAt(0), b = u.charAt(1);
        if (a < 'a' || a > 'z' || b < 'a' || b > 'z') return -1;
        return 1e36 * Math.pow(1000, (a - 'a') * 26 + (b - 'a'));
    }

    /**
     * Every power a word can mean: the suffix as read and with its case swapped, when both are the game's (q/Q, s/S).
     * OCR can mix up the case; the profile's gear (OpponentModel) or the other rows of the list (ChallengeParser) decide.
     */
    public static double[] powerCandidates(PickParser.Box b) {
        Matcher m = POWER.matcher(powerText(b.text));
        if (!m.matches()) return new double[0];
        double n = Double.parseDouble(m.group(1));
        String u = gIsQ(m.group(2));
        java.util.LinkedHashSet<Double> out = new java.util.LinkedHashSet<>();
        double a = suffix(u);
        if (a > 0) out.add(n * a);
        if (u.length() == 1) {
            String sw = Character.isUpperCase(u.charAt(0)) ? u.toLowerCase(java.util.Locale.ROOT) : u.toUpperCase(java.util.Locale.ROOT);
            int i = SUFFIXES.indexOf(sw);
            if (i >= 0 && SUFFIXES.indexOf(u) >= 0) out.add(n * Math.pow(1000, i + 1));   // only a true twin (q/Q, s/S)
        }
        double[] r = new double[out.size()];
        int k = 0;
        for (double d : out) r[k++] = d;
        return r;
    }

    /**
     * A word's text as a power: cleaned, letters inside the number as digits, and a "q" read as a 9 put back. The
     * game writes a power with two decimals and its suffix ("3.19q", "450.68T"); PP-OCR read an opponent's "3.19q" as
     * "3.199" (2026-12-11, recorded frame): three decimals and no suffix is no power the game writes.
     */
    static String powerText(String t) {
        String d = digits(cleanNumber(t));
        return NINE_IS_Q.matcher(d).matches() ? d.substring(0, d.length() - 1) + "q" : d;
    }

    static final Pattern NINE_IS_Q = Pattern.compile("^[^0-9]{0,2}\\d+\\.\\d{2}9$");

    /**
     * Spaces out, a comma as the point, and a doubled point as one: ML Kit read an opponent's "259.10T" as "259.,10T" in the
     * Challenge list (2026-12-09, report 1330) and his row went without a chance.
     */
    static String cleanNumber(String t) {
        return t.replaceAll("\\s+", "").replace(',', '.').replaceAll("\\.{2,}", ".");
    }

    /** Of the candidates, the one closest (in ratio) to a reference power. */
    public static double closest(double[] alts, double ref) {
        double best = alts[0];
        for (double a : alts) if (Math.abs(Math.log(a / ref)) < Math.abs(Math.log(best / ref))) best = a;
        return best;
    }

    /** The power written in a word ("A16.18T", "6.97B", "9.4OB"), or -1. */
    public static double powerValue(PickParser.Box b) {
        Matcher m = POWER.matcher(powerText(b.text));
        if (!m.matches()) return -1;
        double mult = suffix(m.group(2));
        return mult < 0 ? -1 : Double.parseDouble(m.group(1)) * mult;
    }
    /**
     * A word the game wrote as a power: with its decimal point ("53.86T"; the game writes two decimals, powerText).
     * A player's name such as "T3K" or "A1B" also reads as a power (3000) and was skipped as a name (2026-12-15:
     * no name box, and the win-chance panel went to the top of the screen).
     */
    static boolean writtenPower(PickParser.Box b) {
        return powerValue(b) >= 0 && powerText(b.text).contains(".");
    }

    /**
     * Where the profile popup's text can be, as a fraction of the reference width from either side (Ui.x): the popup is
     * 678.9 units of 881 wide, its stat lines are centred well inside it (StatReader looks between 0.2 and 0.8).
     */
    static final double POPUP_TEXT_FROM = 0.15;
    static final Pattern BADGE = Pattern.compile("^\\+(\\d{1,2})$");
    static final Pattern STAT = Pattern.compile("^([+-])(\\d+(?:\\.\\d+)?)%?([a-z].*)$");

    /** @param screenW screen width in pixels (tile geometry is relative to it). null when not a readable profile. */
    public static Profile parse(List<PickParser.Box> boxes, int screenW, int screenH) {
        if (!isProfileContext(boxes)) return null;
        return parseBody(boxes, screenW, screenH);
    }

    /**
     * My own profile popup (from the Dungeon screen): Report and Battle buttons, no Add Friend, and the popup's name is
     * the one in the game's top bar.
     */
    public static boolean isOwnProfileContext(List<PickParser.Box> boxes, int screenH) {
        boolean report = false, battle = false;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.equals("report")) report = true;
            if (n.equals("battle")) battle = true;
            if (n.contains("addfriend") || n.equals("friend")) return false;
        }
        return report && battle;
    }

    /** My own profile, parsed like another player's (null when this is not my profile popup). */
    public static Profile parseOwn(List<PickParser.Box> boxes, int screenW, int screenH) {
        if (!isOwnProfileContext(boxes, screenH)) return null;
        Profile p = parseBody(boxes, screenW, screenH);
        if (p == null) return null;
        p.own = true;
        // the top bar's name (left, above the popup) must be the popup's name
        int topBar = Math.round(0.11f * screenH);
        for (PickParser.Box b : boxes)
            if (b.b <= topBar && b.cx() < screenW / 3 && b.norm().equalsIgnoreCase(PickParser.normalize(p.name))) return p;
        return null;
    }

    static Profile parseBody(List<PickParser.Box> boxes, int screenW, int screenH) {
        List<List<PickParser.Box>> lines = lines(boxes);
        // power: the "3.36B" under the hero picture (not the own power in the top bar, which has an "X" icon
        // before it and sits at the very top)
        PickParser.Box power = null;
        double pv = 0;
        int topBar = Math.round(0.11f * screenH);   // the game's top bar (own name, own power, gems)
        for (PickParser.Box b : boxes) {
            double v = powerValue(b);
            if (v < 0) continue;
            if (b.t < topBar || b.cy() < 0.25 * screenH) continue;
            // centred under the picture: the Dungeon screen's event timer at the left edge ("1d 2h", ML Kit words
            // "1d" "2h", 2026-11-22) is a "power" of 1 D at the same height
            if (Math.abs(b.cx() - screenW / 2) > Ui.w(0.2, screenW)) continue;
            if (power == null || b.t < power.t) {
                power = b;
                pv = v;
            }
        }
        if (power == null) return null;
        Profile p = new Profile();
        p.power = pv;
        p.powerAlts = powerCandidates(power);
        p.powerBox = power;
        int s = Math.round(Ui.w(0.1476, screenW));   // the tile grid, in canvas units (Ui)
        p.pitch = s;
        // name: the largest centred text above the power, within the popup: the name sits ~0.2 H above the power,
        // a screen title ~0.29 H ("Clan War" on the clan war screen, 2026-11-16: an opponent's name was read as "Clan"), and our
        // own panel's lines have ":" / "·" / "%" in them
        PickParser.Box name = null;
        for (PickParser.Box b : boxes) {
            if (b.b > power.t || b.t < topBar || Math.abs(b.cx() - screenW / 2) > Ui.w(0.2, screenW)) continue;
            // our own panel's lines ("(yeteneği hesaba katılmadı) - Lv 31") have ":" "·" "%" or brackets in them
            if (b.t < power.t - 0.245 * screenH || b.text.matches(".*[:·%()].*")) continue;
            boolean panelRow = false;   // a word of one of our panel's lines ("KAZANMA %0" read as "KAZANMA%" "O")
            for (PickParser.Box o : boxes)
                if (o != b && Math.abs(o.cy() - b.cy()) < 0.3 * b.h() && o.text.matches(".*[:·%(),].*")) panelRow = true;
            if (panelRow) continue;
            if (!b.text.matches(".*[A-Za-z0-9].*") || writtenPower(b)) continue;
            if (name == null || betterName(b, name)) name = b;
        }
        if (name != null) {
            // a name with a space: ML Kit's words joined (2026-11-27: "Lorem Ipsy" was "Lorem")
            final int tb = topBar, pt = power.t;
            name = PickParser.joinLine(name, boxes, o -> o.t >= tb && o.b <= pt && Math.abs(o.cx() - screenW / 2) < Ui.w(0.4, screenW)
                    && !o.text.matches(".*[:·%(),?].*") && o.text.matches(".*[A-Za-z0-9].*") && !writtenPower(o));
        }
        p.name = name == null ? "?" : name.text.trim();
        p.nameBox = name;

        // stats: lines below the tiles with a percentage. Only the popup's own words: the screen behind it shows at
        // its sides, and a word there on a stat's row spoils the line (issue #12: the Companions page's "Lvl 7:" and
        // "Sun" in front of Double Hit and Mega Crit, both read as missing)
        int tilesBottom = power.cy() + 2 * s + s / 2;
        float popupL = Ui.x(POPUP_TEXT_FROM, screenW), popupR = Ui.x(1 - POPUP_TEXT_FROM, screenW);
        List<PickParser.Box> inPopup = new ArrayList<>();
        for (PickParser.Box b : boxes) if (b.cx() >= popupL && b.cx() <= popupR) inPopup.add(b);
        for (List<PickParser.Box> line : lines(inPopup)) {
            if (line.get(0).t < power.b + s / 2) continue;
            StringBuilder sb = new StringBuilder();
            for (PickParser.Box b : line) sb.append(b.norm());
            String t = PickParser.fixPercents(sb.toString());
            Matcher m = STAT.matcher(t);
            if (!m.matches() || line.get(0).t < tilesBottom - s / 3) continue;
            String key = statKey(m.group(3));
            if (key == null) continue;
            double v = Double.parseDouble(m.group(2)) * (m.group(1).equals("-") ? -1 : 1);
            p.stats.merge(key, v, Double::sum);
            p.statLines.add(new Object[]{key, v, (line.get(0).t + line.get(0).b) / 2});
        }
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if ((isBlockButton(b, boxes) || n.equals("report")) && b.cx() < screenW / 2 && b.t > power.b && (p.buttonsTop < 0 || b.t < p.buttonsTop))
                p.buttonsTop = b.t;
        }

        // tiles
        int x0 = screenW / 2 - 3 * s / 2;
        int y1 = power.cy() + s;
        // refine the row positions from the badges and level texts we can see
        List<Integer> dy = new ArrayList<>();
        for (PickParser.Box b : boxes) {
            if (b.cy() < power.b || b.cy() > power.cy() + 3 * s) continue;
            if (BADGE.matcher(b.norm()).matches()) dy.add(b.cy() + Math.round(0.43f * s) - nearestRow(b.cy() + Math.round(0.43f * s), y1, s));
            else if (isLevel(b.norm())) dy.add(b.cy() - Math.round(0.25f * s) - nearestRow(b.cy() - Math.round(0.25f * s), y1, s));
        }
        if (!dy.isEmpty()) {
            Collections.sort(dy);
            int adj = dy.get(dy.size() / 2);
            if (Math.abs(adj) < s / 3) y1 += adj;
        }
        for (int i = 0; i < 8; i++) {
            Tile t = new Tile();
            t.cx = x0 + (i % 4) * s;
            t.cy = y1 + (i / 4) * s;
            p.tiles[i] = t;
        }
        // badges and levels: merge words on the same line first ("Lvl" "7")
        for (List<PickParser.Box> line : lines) {
            for (PickParser.Box b : mergeClose(line, s / 6)) {
                String n = b.norm();
                Matcher bm = BADGE.matcher(n);
                if (bm.matches()) {
                    Tile t = nearest(p, b.cx() + Math.round(0.424f * s), b.cy() + Math.round(0.43f * s), s);
                    // a rune tier is at most the number of tier colours: "+71" is "+11" misread (PP-OCR, 2026-12-11)
                    int r = Integer.parseInt(bm.group(1));
                    if (t != null && t.rune == null && r <= RARITY_RGB.length) t.rune = r;
                } else if (isLevel(n)) {
                    Tile t = nearest(p, b.cx(), b.cy() - Math.round(0.25f * s), s);
                    if (t != null && t.levels.isEmpty()) t.levels.addAll(levels(n));
                }
            }
        }
        return p;
    }

    /**
     * Of two name candidates, a word with a letter beats a bare number, then the taller one wins. An opponent's item
     * popup over his profile puts a number ("39") there, taller than his name (issue #5: the popup's item went to "39").
     */
    static boolean betterName(PickParser.Box b, PickParser.Box name) {
        boolean letter = b.text.matches(".*\\p{L}.*"), nameLetter = name.text.matches(".*\\p{L}.*");
        if (letter != nameLetter) return letter;
        return b.h() > name.h();
    }

    static int nearestRow(int y, int y1, int s) {
        return Math.abs(y - y1) <= Math.abs(y - (y1 + s)) ? y1 : y1 + s;
    }

    static Tile nearest(Profile p, int x, int y, int s) {
        Tile best = null;
        double bd = 0.45 * s;
        for (Tile t : p.tiles) {
            double d = Math.hypot(t.cx - x, t.cy - y);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    static final Pattern LVL = Pattern.compile("^l[vy]([li1|!]?)(\\d{1,3})$");

    static boolean isLevel(String n) {
        return LVL.matcher(n.replace('i', 'l').replace('ı', 'l')).matches() || LVL.matcher(n).matches();
    }

    /**
     * "lvl7" -> [7]; "lvi7" -> [7]; "lv17" -> [7, 17] (the "l" read as "1"); "lv18" -> [8, 18]; "lvl17" -> [17].
     */
    static List<Integer> levels(String n) {
        List<Integer> out = new ArrayList<>();
        Matcher m = LVL.matcher(n);
        if (!m.matches()) {
            m = LVL.matcher(n.replace('i', 'l'));
            if (!m.matches()) return out;
        }
        String sep = m.group(1), d = m.group(2);
        if (!sep.isEmpty() && !sep.equals("1")) out.add(Integer.parseInt(d));
        else if (sep.equals("1")) {
            out.add(Integer.parseInt(d));                      // "lv1" + "7": the l was read as 1
            out.add(Integer.parseInt("1" + d));
        } else {
            if (d.length() >= 2 && d.charAt(0) == '1') {
                out.add(Integer.parseInt(d.substring(1)));
                out.add(Integer.parseInt(d));
            } else out.add(Integer.parseInt(d));
        }
        return out;
    }

    /** Stat names of the profile list; the exceptional ones first so "critical damage taken" is not "critical damage". */
    static String statKey(String letters) {
        return PickParser.statKey(letters);
    }

    /** OCR words -> lines (same row), each sorted left to right. */
    static List<List<PickParser.Box>> lines(List<PickParser.Box> boxes) {
        List<PickParser.Box> sorted = new ArrayList<>(boxes);
        sorted.sort((a, b) -> Integer.compare(a.cy(), b.cy()));
        List<List<PickParser.Box>> out = new ArrayList<>();
        for (PickParser.Box b : sorted) {
            List<PickParser.Box> last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && Math.abs(last.get(0).cy() - b.cy()) < Math.max(last.get(0).h(), b.h()) / 2) last.add(b);
            else {
                List<PickParser.Box> n = new ArrayList<>();
                n.add(b);
                out.add(n);
            }
        }
        for (List<PickParser.Box> l : out) l.sort((a, b) -> Integer.compare(a.l, b.l));
        return out;
    }

    /** Joins words of one line that are close together ("Lvl" "9" -> "Lvl9"). */
    static List<PickParser.Box> mergeClose(List<PickParser.Box> line, int gap) {
        List<PickParser.Box> out = new ArrayList<>();
        PickParser.Box cur = null;
        for (PickParser.Box b : line) {
            if (cur != null && b.l - cur.r <= gap && !BADGE.matcher(b.norm()).matches() && !BADGE.matcher(cur.norm()).matches())
                cur = new PickParser.Box(cur.text + b.text, cur.l, Math.min(cur.t, b.t), b.r, Math.max(cur.b, b.b));
            else {
                if (cur != null) out.add(cur);
                cur = b;
            }
        }
        if (cur != null) out.add(cur);
        return out;
    }

    /** Fills what this reading of a profile lacks from an earlier reading of the same profile. */
    public static void fillFrom(Profile p, Profile earlier) {
        for (int i = 0; i < 8; i++) {
            Tile t = p.tiles[i], e = earlier.tiles[i];
            if (t.rarity == null) t.rarity = e.rarity;
            if (t.rune == null) t.rune = e.rune;
            // a clear level beats none or an ambiguous one ("lv17" = 7 or 17)
            if ((t.levels.isEmpty() || t.levels.size() > 1) && e.levels.size() == 1) { t.levels.clear(); t.levels.addAll(e.levels); }
            else if (t.levels.isEmpty()) t.levels.addAll(e.levels);
        }
        if (p.weaponName == null) { p.weaponName = earlier.weaponName; p.weaponRanged = earlier.weaponRanged; }
        for (Map.Entry<String, Double> s : earlier.stats.entrySet()) p.stats.putIfAbsent(s.getKey(), s.getValue());
        for (Map.Entry<String, Double> s : earlier.fontStats.entrySet()) {
            if (p.fontStats.containsKey(s.getKey())) continue;
            p.fontStats.put(s.getKey(), s.getValue());
            p.stats.put(s.getKey(), s.getValue());
        }
        p.statRows = Math.max(p.statRows, earlier.statRows);
        // pets read on another frame or named by their popups (PvpScreen): up to the three a profile shows
        for (Pets.Def d : earlier.pets) if (p.pets.size() < 3 && !p.pets.contains(d)) p.pets.add(d);
        p.petCircles = Math.max(p.petCircles, earlier.petCircles);
        if (p.petXs.isEmpty() && p.pets.size() == earlier.petXs.size()) { p.petXs.addAll(earlier.petXs); p.petY = earlier.petY; }
        for (Map.Entry<String, Integer> e : earlier.petLevels.entrySet()) p.petLevels.putIfAbsent(e.getKey(), e.getValue());
        for (Map.Entry<Slot, double[]> e : earlier.knownItems.entrySet()) p.knownItems.putIfAbsent(e.getKey(), e.getValue());
        if (p.knownWeapon == null) p.knownWeapon = earlier.knownWeapon;
        for (String f : earlier.statFixes) if (!p.statFixes.contains(f)) p.statFixes.add(f);
    }

    // ---- pixels ----

    /** Fills rarity (tile colour) and, where ML Kit did not read the badge, the rune (chip colour + font digits). */
    public static void samplePixels(Profile p, BadgeSampler.Pixels img) {
        refineGrid(p, img);
        int s = p.pitch;
        // the weapon from its icon (after the rarities: only that rarity's weapons are tried)
        Runnable weapon = () -> {
            Tile w = p.tiles[0];
            if (w.rarity == null) return;   // all 59 icons would be too slow for every frame
            WeaponMatcher.Match m = WeaponMatcher.match(img, w.cx, w.cy, s, w.rarity);
            if (m != null) { p.weaponName = m.name; p.weaponRanged = m.ranged; }
        };
        for (Tile t : p.tiles) {
            int[] votes = new int[RARITY_RGB.length];
            int n = 0;
            for (int a = 0; a < 16; a++) {
                double ang = a * Math.PI / 8;
                for (double rad : new double[]{0.27, 0.32}) {
                    int x = t.cx + (int) Math.round(Math.cos(ang) * rad * s), y = t.cy + (int) Math.round(Math.sin(ang) * rad * s);
                    if (x < 0 || y < 0 || x >= img.width() || y >= img.height()) continue;
                    Integer r = nearestRarity(img.rgb(x, y), 30);
                    if (r != null) { votes[r]++; n++; }
                }
            }
            int best = -1;
            for (int i = 0; i < votes.length; i++) if (best < 0 || votes[i] > votes[best]) best = i;
            if (best >= 0 && votes[best] >= 6 && votes[best] * 2 > n) t.rarity = best;
            Evidence.note("ProfileParser.tile", String.format(Locale.US, "(%d,%d): rarity votes %s / %d -> %s", t.cx, t.cy,
                    java.util.Arrays.toString(votes), n, t.rarity == null ? "?" : String.valueOf(t.rarity)));
            if (t == p.tiles[0]) weapon.run();
            if (t.levels.size() != 1) {
                // "Lvl N" read with the game's font when ML Kit missed it (white digits on red Immortal tiles) or
                // left it ambiguous ("lv17": 7 or 17)
                Integer lv = GlyphReader.readLevel(img, t.cx, t.cy, s);
                if (lv != null && (t.levels.isEmpty() || t.levels.contains(lv))) { t.levels.clear(); t.levels.add(lv); }
            }
            if (t.rune == null) {
                // the chip colour (a rune tier colour) and the white digits on it, read with the game's font
                Integer byColour = badgeRune(t, img, s);
                Integer byDigits = GlyphReader.readBadge(img, t.cx - Math.round(0.424f * s), t.cy - Math.round(0.43f * s), s);
                if (byColour == null) t.rune = byDigits;
                else if (byColour == 0) t.rune = byDigits != null ? byDigits : 0;   // a dark chip edge, digits still there
                else {
                    t.rune = byColour;   // the colour has been right on every profile so far; a disagreement is logged
                    if (byDigits != null && !byDigits.equals(byColour)) t.runeDigits = byDigits;
                }
            }
        }
        readStats(p, img);
        readPets(p, img);
    }

    /** The last profile whose pets were read (the icon matching takes a while): reused for its next frames. */
    private static String petsKey;
    private static long petsAt;
    private static List<Pets.Def> petsRead;
    private static List<Integer> petXsRead = new ArrayList<>();
    private static int petYRead;
    /** Equipped pets can change without the power changing (every owned pet counts): read them again after this. */
    static final long PETS_REREAD_MS = 10000;

    static void readPets(Profile p, BadgeSampler.Pixels img) {
        String key = p.name + "|" + p.power;
        synchronized (ProfileParser.class) {
            if (key.equals(petsKey) && System.currentTimeMillis() - petsAt < PETS_REREAD_MS) {
                p.pets.addAll(petsRead);
                p.petXs.addAll(petXsRead);
                p.petY = petYRead;
                p.petCircles = petsRead.size();
                return;
            }
        }
        int s = p.pitch;
        int yTop = p.tiles[4].cy + Math.round(0.5f * s);
        int yBottom = yTop + 2 * s;
        List<Pets.Def> read;
        try {
            read = PetMatcher.read(img, yTop, yBottom, p.petXs);
            p.petCircles = PetMatcher.circles(img, yTop, yBottom);
        } catch (RuntimeException e) {
            return;
        }
        p.pets.addAll(read);
        if (!p.petXs.isEmpty()) p.petY = p.petXs.remove(p.petXs.size() - 1);
        if (read.size() == 3) synchronized (ProfileParser.class) {
            petsKey = key; petsAt = System.currentTimeMillis(); petsRead = new ArrayList<>(read);
            petXsRead = new ArrayList<>(p.petXs); petYRead = p.petY;
        }
    }

    /**
     * The stat lines read from the pixels with the game's font (StatReader). ML Kit dropped a whole line in some
     * profiles, in every frame (2026-11-14: "+9.43% Block Chance", "+30.68% Health",
     * "+34.91% Health" of three opponents). A row the font reads replaces ML Kit's line at that place; a row it cannot read keeps ML
     * Kit's; ML Kit lines outside the rows are kept too.
     */
    /**
     * The last profile whose stat list the font read completely, when, and what it read: the next frames of the same
     * popup get that reading instead of a new one (the font reading takes a while).
     */
    private static String fontReadKey;
    private static long fontReadAt;
    private static Profile fontRead;
    static final long FONT_REREAD_MS = 4000;

    static void readStats(Profile p, BadgeSampler.Pixels img) {
        String key = p.name + "|" + p.power;
        long now = System.currentTimeMillis();
        synchronized (ProfileParser.class) {
            if (key.equals(fontReadKey) && now - fontReadAt < FONT_REREAD_MS) {
                for (Map.Entry<String, Double> e : fontRead.fontStats.entrySet()) {
                    p.stats.put(e.getKey(), e.getValue());
                    p.fontStats.put(e.getKey(), e.getValue());
                }
                p.statRows = Math.max(p.statRows, fontRead.statRows);
                for (String f : fontRead.statFixes) if (!p.statFixes.contains(f)) p.statFixes.add(f);
                return;
            }
        }
        int s = p.pitch;
        int yTop = p.tiles[4].cy + Math.round(0.5f * s);
        int yBottom = p.buttonsTop > 0 ? p.buttonsTop - 2 : Math.round(0.92f * img.height());
        if (yBottom - yTop < s) return;
        List<StatReader.Row> rows;
        try {
            rows = StatReader.read(img, yTop, yBottom);
        } catch (RuntimeException e) {
            return;
        }
        int read = 0;
        for (StatReader.Row r : rows) if (r.key != null) read++;
        if (read == 0) return;   // not the stat list (or nothing readable): ML Kit's reading stays
        Map<String, Double> out = new LinkedHashMap<>();
        List<Object[]> used = new ArrayList<>();
        for (StatReader.Row r : rows) {
            Object[] ml = null;
            for (Object[] l : p.statLines) {
                int cy = (Integer) l[2];
                if (cy >= r.y0 - 6 && cy <= r.y1 + 6) { ml = l; break; }
            }
            if (ml != null) used.add(ml);
            if (r.key != null) {
                double v = r.value;
                out.merge(r.key, v, Double::sum);
                p.fontStats.merge(r.key, v, Double::sum);
                if (ml == null) p.statFixes.add(r.key + " " + r.number + " (OCR did not read it)");
                else if (!ml[0].equals(r.key) || Math.abs((Double) ml[1] - v) > 0.005)
                    p.statFixes.add(r.key + " " + r.number + " (OCR: " + ml[0] + " " + ml[1] + ")");
            } else if (ml != null) {
                out.merge((String) ml[0], (Double) ml[1], Double::sum);
            }
        }
        for (Object[] l : p.statLines) if (!used.contains(l)) out.putIfAbsent((String) l[0], (Double) l[1]);
        p.stats.clear();
        p.stats.putAll(out);
        p.statRows = rows.size();
        if (read == rows.size()) synchronized (ProfileParser.class) { fontReadKey = key; fontReadAt = now; fontRead = p; }
    }

    /**
     * The tiles' spacing from the pixels. The tiles keep their size, but the grid is tighter when no item carries a
     * rune badge (2026-11-13: 154 px apart on a 1182 px screen instead of 174): the dark gaps between the
     * columns tell which spacing it is. Row 1 stays where it is; row 2 moves with the spacing.
     */
    static void refineGrid(Profile p, BadgeSampler.Pixels img) {
        // the tighter grid is the one without rune badges: a badge read means the usual spacing (2026-12-11: a 4 px
        // shift of row 1 made 175 px win over 188 on a profile full of +10/+11 badges, two tiles lost their rarity)
        for (Tile t : p.tiles) if (t.rune != null && t.rune > 0) return;
        int s = p.pitch, w = img.width(), cx0 = w / 2;
        int y1 = p.tiles[0].cy;
        double best = -1, atS = -1;
        int bestQ = s;
        for (int q = Math.round(0.82f * s); q <= Math.round(1.04f * s); q++) {
            int hit = 0, n = 0;
            for (int row = 0; row < 2; row++) {
                int yc = y1 + row * q;
                for (int dy = -q / 4; dy <= q / 4; dy += 3) {
                    for (int k = -1; k <= 1; k++) { n++; if (dark(img, cx0 + k * q, yc + dy)) hit++; }        // gaps
                    for (int k = -3; k <= 3; k += 2) { n++; if (!dark(img, cx0 + k * q / 2, yc + dy)) hit++; } // tiles
                }
            }
            double sc = (double) hit / n;
            if (q == s) atS = sc;
            if (sc > best + 1e-9 || (Math.abs(sc - best) < 1e-9 && Math.abs(q - s) < Math.abs(bestQ - s))) { best = sc; bestQ = q; }
        }
        // a spacing that fits only a little better is noise: a wide plateau of near-equal scores (2026-12-01, an opponent's
        // gold tiles: 0.89-0.91 from 168 to 192 px with 188 right; 171 won and put the weapon tile 25 px off). The
        // tighter grid without rune badges wins by far more.
        if (bestQ == s || best - atS < PLATEAU) return;
        for (int i = 0; i < 8; i++) {
            p.tiles[i].cx = cx0 + Math.round(((i % 4) - 1.5f) * bestQ);
            p.tiles[i].cy = y1 + (i / 4) * bestQ;
        }
    }

    static final double PLATEAU = 0.03;

    static boolean dark(BadgeSampler.Pixels img, int x, int y) {
        if (x < 0 || y < 0 || x >= img.width() || y >= img.height()) return false;
        int c = img.rgb(x, y);
        return Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) < 70;
    }

    /**
     * Rune badge at the tile's top-left corner, by its chip colour (the rune tier colours are the rarity colours).
     * Each pixel votes for the nearest tier colour; outline (dark) and digit (white) pixels do not vote.
     * No chip colour at all = no badge = +0. ML Kit rarely reads the small "+N" digits.
     */
    static Integer badgeRune(Tile t, BadgeSampler.Pixels img, int s) {
        int bx = t.cx - Math.round(0.424f * s), by = t.cy - Math.round(0.43f * s);
        int rx = Math.max(2, Math.round(0.11f * s)), ry = Math.max(2, Math.round(0.10f * s));
        int[] votes = new int[RARITY_RGB.length];
        int total = 0, dark = 0;
        for (int dx = -rx; dx <= rx; dx += 2)
            for (int dy = -ry; dy <= ry; dy += 2) {
                int x = bx + dx, y = by + dy;
                if (x < 0 || y < 0 || x >= img.width() || y >= img.height()) continue;
                total++;
                int c = img.rgb(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                if (mx < 70) { dark++; continue; }
                if (mn > 225) continue;
                Integer k = nearestRarity(c, 45);
                if (k != null) votes[k]++;
            }
        if (total == 0) return null;
        int best = 0, second = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        for (int i = 0; i < votes.length; i++) if (i != best) second = Math.max(second, votes[i]);
        if (votes[best] >= 0.15 * total && votes[best] >= 1.5 * second) return best + 1;   // tier n = rarity index n-1
        if (dark >= 0.85 * total) return 0;    // dark panel background: no badge
        return null;
    }

    static Integer nearestRarity(int rgb, double tol) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        Integer best = null;
        double bd = tol;
        for (int i = 0; i < RARITY_RGB.length; i++) {
            int[] c = RARITY_RGB[i];
            double d = Math.sqrt(Math.pow(r - c[0], 2) + Math.pow(g - c[1], 2) + Math.pow(b - c[2], 2));
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /** The popup is dimmed (an item / pet popup on top of it): pixels are not trusted. */
    public static boolean dimmed(Profile p, BadgeSampler.Pixels img) {
        PickParser.Box b = p.powerBox;
        int best = 0;
        for (int x = Math.max(0, b.l); x < Math.min(img.width(), b.r); x += 2)
            for (int y = Math.max(0, b.t); y < Math.min(img.height(), b.b); y += 2) {
                int c = img.rgb(x, y);
                best = Math.max(best, (c >> 8) & 255);   // the power text is bright green
            }
        Evidence.note("ProfileParser.dimmed", "brightest green of the power text " + best + (best < 200 ? " (dimmed)" : ""));
        return best < 200;
    }

    static String fmt(double v) { return String.format(Locale.US, "%.2f", v); }
}
