package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns OCR boxes of a "Pick One" screen into the two items + Choose button positions. */
public final class PickParser {
    private PickParser() {}

    public static class Box {
        public final String text;
        public final int l, t, r, b;

        public Box(String text, int l, int t, int r, int b) {
            this.text = text; this.l = l; this.t = t; this.r = r; this.b = b;
        }

        public int cx() { return (l + r) / 2; }
        public int cy() { return (t + b) / 2; }
        public int h() { return Math.max(1, b - t); }
        String norm() { return normalize(text); }
    }

    public static class Pick {
        public Item left, right;
        /** Choose buttons (may be null if not recognised). */
        public Box leftChoose, rightChoose;
        public Box leftHeader, rightHeader;
        /** Some stat text could not be read; do not trust a recommendation from this frame. */
        public boolean suspect;
        /** The middle of the left and the right card's last stat row that was read; 0: none (CardRows). */
        final int[] lastRow = new int[2];
        /** Neither card reaches as low as the buttons say: the last row of one of them was not read, unknown which. */
        public boolean lastRowLost;
        /** The pixels under the right card's last read row were looked at and hold no text. */
        boolean rightClear;

        /** suspect from what is known of the two cards now. */
        public void judge() {
            suspect = left.unreadable > 0 || right.unreadable > 0 || lastRowLost;
        }

        /** The left card has all its lines now (the stored item's): a lost last row was its own when the right card is clear. */
        public void leftCompleted() {
            if (rightClear) lastRowLost = false;
            judge();
        }
    }

    // Rarity order of the game
    private static final String[] RARITIES = {"common", "uncommon", "rare", "epic", "legendary", "mythic", "artifact", "ancient", "immortal", "divine", "ultimate"};

    /** Spaceless stat names after "%", longest first wins. */
    private static final String[][] STAT_NAMES = {
        {"criticalchance", Item.CRIT_CHANCE}, {"critchance", Item.CRIT_CHANCE},
        {"criticaldamage", Item.CRIT_DAMAGE}, {"critdamage", Item.CRIT_DAMAGE},
        {"blockchance", Item.BLOCK}, {"block", Item.BLOCK},
        {"healthregen", Item.REGEN}, {"regen", Item.REGEN},
        {"lifesteal", Item.LIFESTEAL},
        {"doublehitchance", Item.DOUBLE_HIT}, {"doublehit", Item.DOUBLE_HIT},
        {"attackspeed", Item.ATTACK_SPEED},
        {"meleedamage", Item.MELEE}, {"melee", Item.MELEE},
        {"rangeddamage", Item.RANGED}, {"ranged", Item.RANGED},
        {"companioncooldown", Item.COMP_COOLDOWN}, {"companiondamage", Item.COMP_DAMAGE},
        {"damage", Item.DAMAGE}, {"health", Item.HEALTH},
        // exceptional sub stats; the game's labels: "Triple Hit Chance", "Melee Defense",
        // "Ranged Defense", "Mega Crit Chance", "Thorns", "Critical Damage Taken", "Movement Speed", "Knockback"
        {"triplehitchance", Item.TRIPLE}, {"triplechance", Item.TRIPLE}, {"triplehit", Item.TRIPLE}, {"triple", Item.TRIPLE},
        {"megacriticalchance", Item.MEGA_CRIT}, {"megacritchance", Item.MEGA_CRIT}, {"megacritical", Item.MEGA_CRIT}, {"megacrit", Item.MEGA_CRIT},
        {"thorns", Item.THORNS}, {"thorn", Item.THORNS},
        {"criticaldamagetaken", Item.CRIT_TAKEN}, {"critdamagetaken", Item.CRIT_TAKEN}, {"critdmgtaken", Item.CRIT_TAKEN},
        {"meleedefence", Item.MELEE_DEF}, {"meleedefense", Item.MELEE_DEF},
        {"rangeddefence", Item.RANGED_DEF}, {"rangeddefense", Item.RANGED_DEF}, {"rangedefence", Item.RANGED_DEF}, {"rangedefense", Item.RANGED_DEF},
        {"movementspeed", Item.MOVE_SPEED}, {"movespeed", Item.MOVE_SPEED},
        {"knockbackchance", Item.KNOCKBACK}, {"knockback", Item.KNOCKBACK},
    };

    private static final Pattern PCT = Pattern.compile("([+-]?)(\\d+(?:\\.\\d+)?)%([a-z]+)");
    /** Flat "Damage 4.80K"; must not be the tail of a word ("companiondamage") nor a percent. */
    private static final Pattern MAIN = Pattern.compile("(?:(?<![a-z%])|(?<=[0-9][kmb]))(damage|health)(\\d+(?:\\.\\d+)?)([kmb])(?![\\d.]*%)");
    /** Power rows like "9.98B", "X 9.29B", "-1.41B", "+726.14M". */
    private static final Pattern POWER = Pattern.compile("^[x×*+-]?\\d+(\\.\\d+)?[kmbtqsond]$");
    private static final Pattern LEVEL = Pattern.compile("^[l1i|]{1,2}[a-z|!]{0,3}[^a-z0-9]{0,2}(\\d{1,4})$");

    /**
     * ML Kit gives words, so a name with a space comes as two boxes (2026-11-27: "Lorem Ipsy" was "Ipsy" on the
     * opponent list, its "y" reaching lower than "Lorem", and "Lorem" on his profile, so the list never found him;
     * "QRS jkob" the same). The seed and the words next to it on its line, in the same font size, joined with spaces.
     */
    public static Box joinLine(Box seed, java.util.List<Box> boxes, java.util.function.Predicate<Box> ok) {
        Box cur = seed;
        java.util.Set<Box> used = new java.util.HashSet<>();
        used.add(seed);
        for (boolean grew = true; grew; ) {
            grew = false;
            for (Box o : boxes) {
                if (used.contains(o) || !ok.test(o)) continue;
                int overlap = Math.min(cur.b, o.b) - Math.max(cur.t, o.t);
                if (overlap < 0.5 * Math.min(seed.h(), o.h())) continue;
                double hr = (double) o.h() / seed.h();
                if (hr < 0.6 || hr > 1.6) continue;
                int h = seed.h();
                int right = o.l - cur.r, left = cur.l - o.r;
                if (right >= -0.3 * h && right <= 1.2 * h) {
                    cur = new Box(cur.text + " " + o.text, cur.l, Math.min(cur.t, o.t), o.r, Math.max(cur.b, o.b));
                } else if (left >= -0.3 * h && left <= 1.2 * h) {
                    cur = new Box(o.text + " " + cur.text, o.l, Math.min(cur.t, o.t), cur.r, Math.max(cur.b, o.b));
                } else continue;
                used.add(o);
                grew = true;
            }
        }
        return cur;
    }

    // normalize's patterns, compiled once: normalize runs for every OCR line, and String.replaceAll compiles its pattern on each call
    private static final Pattern SIX_AS_O = Pattern.compile("(?<=[0-9.])ó|ó(?=[0-9.])");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern PERCENT_WITH_STROKE = Pattern.compile("(?<=\\d)[l|i!]?%[%°o]?");
    private static final Pattern PERCENT_AS_STROKE = Pattern.compile("(?<=\\d\\.\\d{1,2})[l|i!][o°]?\\.?(?=" + PickParser.STAT_START + ")");
    private static final Pattern PERCENT_AS_O = Pattern.compile("(?<=\\+\\d{1,3}\\.\\d{1,2})[o°](?=" + PickParser.STAT_START + ")");
    private static final Pattern PERCENT_AS_POINT = Pattern.compile("(?<=\\+\\d{1,3}\\.\\d{1,2})\\.(?=" + PickParser.STAT_START + ")");
    private static final Pattern ZERO_AS_O = Pattern.compile("(?<=\\d\\.)o(?=[0-9o]?[kmbtq%])");
    private static final Pattern SECOND_ZERO_AS_O = Pattern.compile("(?<=\\d\\.\\d)o(?=[kmbtq%])");
    private static final Pattern EXTRA_O = Pattern.compile("(?<=\\d\\.\\d\\d)o(?=[kmbtq])");

    public static String normalize(String s) {
        String t = s.toLowerCase(Locale.US);
        // the font's 6 read as ó: "Damage 50.6óK" for 50.66K on an opponent's Green Dragon (2026-11-25), "roveró"
        // for "rover6" (2026-11-20)
        t = SIX_AS_O.matcher(t).replaceAll("6");
        t = SPACES.matcher(t).replaceAll("")
                .replace(',', '.')
                .replace('−', '-').replace('–', '-').replace('—', '-').replace('~', '-');
        // the % sign read with a stray stroke around it, seen on cloak popups (2026-11-17): "+10.0l% Damage",
        // "+22.5%% Damage", "+22.5%o Damage" (no stat name starts with o)
        t = PERCENT_WITH_STROKE.matcher(t).replaceAll("%");
        // the % read as a stroke alone: "+22.5l Health" on a Knight Cloak (2026-11-19); only before a stat name,
        // so "+12.5 Lifesteal" keeps its l
        // an opponent's Knight Cloak (2026-11-24): "+24.9lo Damage", "+13.97l, Damage" (the comma is a "." by now)
        t = PERCENT_AS_STROKE.matcher(t).replaceAll("%");
        // the % read as an o: "+10.0o Damage" on an Orange Cloak (2026-12-09 sweep)
        t = PERCENT_AS_O.matcher(t).replaceAll("%");
        // the % read as a point: "+18.58. Companion Damage" on a Peasant Cloak (2026-12-09 sweep of the reports)
        t = PERCENT_AS_POINT.matcher(t).replaceAll("%");
        // the font's 0 read as O after a decimal point: "Damage 37.0OK" on the Wings screen (2026-11-17), a Pick
        // One card's power difference "+1.8OT" (issue #13), which otherwise joined the stats as "+1.8%ot"
        t = ZERO_AS_O.matcher(t).replaceAll("0");
        t = SECOND_ZERO_AS_O.matcher(t).replaceAll("0");
        // an extra O read after two decimals: "Health 489.00OK" (Fiend, 2026-11-21), a power difference "+2.40OT"
        // for "+2.40T" (issue #44)
        return EXTRA_O.matcher(t).replaceAll("");
    }

    /** Why the last parse() returned null (for the app's log). Parsing runs on one thread. */
    public static String lastFailure = "";

    /** @return null when the boxes are not a Pick One screen. */
    public static Pick parse(List<Box> boxes) {
        lastFailure = "";
        Box eq = null, fd = null;
        List<Box> chooses = new ArrayList<>();
        for (Box b : boxes) {
            String n = b.norm();
            if (eq == null && (n.equals("equipped") || n.contains("quipped") || n.startsWith("equip"))) eq = b;
            else if (fd == null && n.equals("found")) fd = b;
            else if (n.contains("choose") || n.equals("chooze")) chooses.add(b);
        }
        if (eq == null || fd == null || fd.cx() <= eq.cx()) {
            lastFailure = "no headers";
            return null;
        }

        int midX = (eq.cx() + fd.cx()) / 2;
        int top = Math.max(eq.b, fd.b);
        int bottom = Integer.MAX_VALUE;
        Pick p = new Pick();
        p.leftHeader = eq;
        p.rightHeader = fd;
        for (Box c : chooses) {
            if (c.t <= top) continue;
            bottom = Math.min(bottom, c.t);
            if (c.cx() < midX) { if (p.leftChoose == null) p.leftChoose = c; }
            else if (p.rightChoose == null) p.rightChoose = c;
        }

        // Each card spans about 0.47 of the header distance to either side of its header. The game's own UI behind
        // the popup shows in the gap between the cards and past the right card's edge ("72", "/3"): those words are
        // no card text (2026-11-13: seen glued to stat lines, "+77.79% Crit Damage3").
        int half = Math.round(0.47f * (fd.cx() - eq.cx()));
        List<Box> left = new ArrayList<>(), right = new ArrayList<>();
        for (Box b : boxes) {
            if (b.cy() <= top || b.cy() >= bottom) continue;
            if (b.cx() < midX) { if (Math.abs(b.cx() - eq.cx()) <= half) left.add(b); }
            else if (Math.abs(b.cx() - fd.cx()) <= half) right.add(b);
        }
        p.left = parseColumn(left);
        String leftWhy = lastColumnFailure;
        p.right = parseColumn(right);
        String rightWhy = lastColumnFailure;
        if (p.left == null || p.right == null) {
            lastFailure = (p.left == null ? "LEFT [" + leftWhy + "] " : "") + (p.right == null ? "RIGHT [" + rightWhy + "]" : "");
            return null;
        }
        // a level badge the item's picture reaches into, read wrong or not at all: the main stat tells (issue #30)
        ItemMath.settleLevel(p.left);
        ItemMath.settleLevel(p.right);
        // Pick One items always have ONE main stat (Damage or Health) and as many sub stats as their rarity rolls
        // (2 up to Ancient, 3 for Immortal / Divine; wings and cloaks never drop here).
        // Anything else is two cards blended during a transition. 2026-11-24: an Immortal Dread Gloves
        // (Melee + Block + Lifesteal) was refused as a transition frame by the old "at most 2" rule.
        String bad = pickShape(p.left);
        if (bad == null) bad = pickShape(p.right);
        if (bad != null) {
            lastFailure = "transition frame (" + bad + ")";
            return null;
        }
        for (Item it : new Item[]{p.left, p.right}) if (it.flatDamage <= 0 && it.flatHealth <= 0) it.lacks("no Damage / Health line");
        CardRows.check(p, left, right);
        p.judge();
        return p;
    }

    /** A parsed Pick One against its frame's pixels: a row that is on a card but was not read makes it suspect. */
    public static void checkPixels(Pick p, BadgeSampler.Pixels px) {
        CardRows.checkPixels(p, px);
    }

    /** Minimum number of sub stat lines for a rarity; 0 when unknown. */
    static int expectedSubs(String rarity) {
        String r = rarity == null ? "" : rarity.toLowerCase(java.util.Locale.US).replaceAll("[^a-z]", "");
        switch (r) {
            case "immortal": case "divine": case "ultimate":
                return 3;
            case "legendary": case "mythic": case "artifact": case "ancient":
                return 2;
            case "rare": case "epic": return 1;
            default: return 0;
        }
    }

    /** The "[EXP]" in front of an exceptional item's name, on a card's header row. */
    private static final Pattern EXCEPTIONAL_TAG = Pattern.compile("^(?:[\\[({|]e[x×]p|e[x×]p[\\])}|]).*");

    static boolean exceptionalTag(String row) {
        return EXCEPTIONAL_TAG.matcher(normalize(row)).matches();
    }

    /**
     * The sub stat lines a card must still have, or null. Every rarity rolls a fixed number of normal lines
     * (expectedSubs), and an exceptional item has one or two exceptional lines ON TOP of them: so on all cards
     * of 7,350 recorded Pick Ones (2026-12-28), 6,378 of them exceptional. Counting all lines together let an exceptional item
     * lose one or two unseen (issue #48).
     */
    static String missing(String rarity, int normal, int exceptional, boolean tagged) {
        int need = expectedSubs(rarity);
        if (normal < need) return normal + " of " + need + " normal sub stats";
        return tagged && need > 0 && exceptional == 0 ? "no exceptional sub stat on an [EXP] item" : null;
    }

    static String pickShape(Item it) {
        if (it.flatDamage > 0 && it.flatHealth > 0) return "iki ana stat";
        // an exceptional item has one or two exceptional lines on top (2026-12-07:
        // "[EXP] Void Scythe" with Mega Crit and Thorns, five lines, was taken for a transition frame and left alone)
        int exc = 0;
        for (String k : it.pct.keySet()) if (Item.exceptional(k)) exc++;
        int max = Math.max(2, expectedSubs(it.rarity)) + Math.min(2, exc);
        if (it.pct.size() > max) return it.pct.size() + " sub stats (at most " + max + ")";
        return null;
    }

    /** Groups boxes into visual rows (top to bottom, left to right). */
    static List<List<Box>> rows(List<Box> col) {
        col.sort(Comparator.comparingInt(Box::cy));
        List<List<Box>> rows = new ArrayList<>();
        List<Box> cur = null;
        int curY = 0;
        for (Box b : col) {
            if (cur == null || b.cy() - curY > b.h() / 2) {
                cur = new ArrayList<>();
                rows.add(cur);
                curY = b.cy();
            }
            cur.add(b);
        }
        for (List<Box> r : rows) r.sort(Comparator.comparingInt(x -> x.l));
        return rows;
    }

    static String lastColumnFailure = "";

    public static Item parseColumn(List<Box> col) {
        lastColumnFailure = "";
        if (col.isEmpty()) {
            lastColumnFailure = "empty";
            return null;
        }
        Item it = new Item();
        List<List<Box>> rows = rows(col);
        boolean inStats = false;
        List<String> nameCandidates = new ArrayList<>();
        StringBuilder statText = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            StringBuilder raw = new StringBuilder();
            for (Box b : rows.get(i)) { if (raw.length() > 0) raw.append(' '); raw.append(b.text); }
            String n = normalize(raw.toString());
            if (POWER.matcher(n).matches()) continue;
            // The power line ("11.79B", "-635.20M") always sits below the stats: stop there.
            // OCR may mangle it ("m11.79b", "-635.2%om"), so look for a B/M number with almost no letters.
            if (inStats && n.matches(".*\\d.*[bm]$") && n.replaceAll("[^a-z]", "").length() <= 3) break;
            if (!inStats) {
                if (isRarity(n)) { it.rarity = Vocab.rarity(n); continue; }
                if (isBadge(n)) continue; // "NEW" label above a never-seen item's name
                if (n.startsWith("[") && n.endsWith("]") && isRarity(n.substring(1, n.length() - 1))) {
                    it.rarity = Vocab.rarity(n.substring(1, n.length() - 1));
                    continue;
                }
                if (looksLikeStat(n)) { inStats = true; statText.append(n); continue; }
                Matcher lv = LEVEL.matcher(n);
                if (lv.find()) { it.level = Integer.parseInt(lv.group(1)); continue; }
                // Header rows: rarity, level label (often mangled: "LLvl 98", "Lvi", "Lvl 100O"), name.
                if (n.matches(".*[a-z]{3,}.*") || n.matches("^[l1i|]{1,2}[vu].*")) nameCandidates.add(raw.toString().trim());
                continue;
            }
            statText.append(n);
        }
        // The name is the last header row before the stats that has no digits (level labels always have one,
        // unless OCR dropped it: those start with "Lv").
        for (int i = nameCandidates.size() - 1; i >= 0 && it.name.isEmpty(); i--) {
            String c = normalize(nameCandidates.get(i));
            boolean levelish = c.matches("^[l1i|]{1,2}[vu].{0,6}$");
            if (!levelish && !c.replaceFirst("^\\+?\\d+", "").matches(".*\\d.*")) it.name = nameCandidates.get(i);
        }
        if (it.name.isEmpty() && !nameCandidates.isEmpty()) it.name = nameCandidates.get(nameCandidates.size() - 1);
        // a long weapon name wraps: "Blizzard Greatsword" / "[Melee]" (2026-11-28, read "[Meleo]"): the tag row alone
        // is no name, the row above belongs to it
        int at = nameCandidates.lastIndexOf(it.name);
        if (at > 0 && isTagOnly(it.name)) it.name = nameCandidates.get(at - 1).trim() + " " + it.name.trim();
        // the game's own name for it ("lce Javelin [(Range]" -> "Ice Javelin [Range]"), when it is one (Vocab)
        it.name = Vocab.itemName(it.name);
        String nn = normalize(it.name);
        it.weaponType = Item.tagType(nn);
        String s = fixPercents(statText.toString());
        it.raw = s;

        Matcher m = MAIN.matcher(s);
        while (m.find()) {
            double v = Double.parseDouble(m.group(2)) * unit(m.group(3));
            if (m.group(1).equals("damage")) { if (it.flatDamage == 0) it.flatDamage = v; }
            else if (it.flatHealth == 0) it.flatHealth = v;
        }
        Matcher pm = PCT.matcher(s);
        int normal = 0, exceptional = 0;
        while (pm.find()) {
            String key = statKey(pm.group(3));
            // "-2.83% Companion" with its wrapped "Cooldown" lost (2026-11-29, the maintainer's Orange Cloak: the sub stat was
            // dropped without a word and the cloak came out worse): a minus is the cooldown, the pets' damage only
            // goes up; "+x% Companion" alone could be either, so the row counts as unread
            if (key == null && pm.group(3).matches("compan[a-z]{0,3}") && "-".equals(pm.group(1))) key = Item.COMP_COOLDOWN;
            if (key != null && Item.exceptional(key)) exceptional++;
            else normal++;
            if (key == null) {
                it.lacks("unknown sub stat '" + pm.group() + "'");
                continue;
            }
            double v = Double.parseDouble(pm.group(2));
            if (v > 150) { it.lacks("value out of range '" + pm.group() + "'"); continue; } // e.g. "+" read as "4": 426.38%
            if ("-".equals(pm.group(1))) v = -v;
            it.add(key, v);
        }
        // Legendary and better items always have 2 sub stats, Rare / Epic 1: fewer means OCR lost a line
        // (seen: "+13.16% Damage" of Sacred Gloves dropped, the equipped item then got saved without it).
        boolean tagged = false;
        for (String c : nameCandidates) if (exceptionalTag(c)) tagged = true;
        String missing = missing(it.rarity, normal, exceptional, tagged);
        if (missing != null) it.lacks(missing);
        // Stat words left over after removing everything we parsed = a row we could not read
        String rest = PCT.matcher(MAIN.matcher(s.replaceAll("\\[(melee|ranged?)\\]?|(melee|ranged?)\\]", " ")).replaceAll(" ")).replaceAll(" ");
        if (rest.matches(".*(attack|speed|double|lifest|critic|melee|ranged|block|regen).*")
                || rest.matches(".*\\d+\\.\\d{2}k.*")) it.lacks("text left over '" + rest.trim() + "'"); // a lost main stat like "Darnage 1.42K" (always 2 decimals)

        if (Item.tagType(s) != null) it.weaponType = Item.tagType(s);
        String why = implausible(it);
        if (why != null) {
            lastColumnFailure = why + " | name='" + it.name + "' text=" + s;
            return null;
        }
        return it;
    }

    /** A row that is only a weapon tag: "[Melee]", "[Meleo]", "(Range]". */
    static boolean isTagOnly(String row) {
        String n = normalize(row);
        return Item.tagType(n) != null && n.replaceAll("[\\[\\]()|]", " ").replaceAll("(?i)m[ae]l[ae][eo0]?|rang[eo]?[ld]?", " ").trim().isEmpty();
    }

    /**
     * OCR often mangles the percent sign: "26.38%" -> "26.3896", "26.38°/o", "26.38" (dropped).
     * Stat values always have 1-2 decimals and percent stats always start with a sign.
     */
    /** Stat names a sub stat line can start with (after its value). */
    static final String STAT_START = "(?:lifesteal|attack|double|critical|damage|health|block|melee|ranged|companion|triple|mega|thorns|movement|knockback)";

    static String fixPercents(String s) {
        // frames of the cards' entry animation (2026-11-13): "+" read as "•" / "*", "%" as "l", a lost "+" right
        // after the main stat, and the game's UI behind the popup at the end ("damage3", "health7:3")
        s = s.replaceAll("(?<=[a-z])[0-9/:;|]{1,4}$", "");
        s = s.replaceAll("(?<=^|[a-z%])[•*·](?=\\d{1,3}\\.\\d)", "+");
        s = s.replaceAll("(\\d\\.\\d{2})l(?=" + STAT_START + ")", "$1%");
        s = s.replaceAll("%l(?=" + STAT_START.replace("lifesteal|", "") + ")", "%");
        s = s.replaceAll("(?<=\\d\\.\\d{2}k|\\d\\.\\d{2}m|\\d\\.\\d{2}b)(?=\\d{1,3}\\.\\d{1,2}%)", "+");
        s = s.replaceAll("%{2,}", "%");                              // "+35.65%%melee" (OCR doubled the sign)
        s = s.replaceAll("(?<=[a-z%])\\d?[.:;'`|!]+(?=[a-z])", "");  // "%l.lifesteal", "critical2.damage"
        s = s.replaceAll("(?<=[a-z])%(?=[a-z])", "");
        s = s.replaceAll("(?<=[a-z])\\d{1,3}(?=[a-jl-z])", "");
        s = s.replaceAll("(\\d\\.\\d{1,2})(?:96|9/o|o/o|°/o|°/0|%o|‰|/o|9o)(?=[a-z])", "$1%");
        s = s.replaceAll("([+-]\\d{1,3}\\.\\d{1,2})(?=[a-z])", "$1%");
        return s;
    }

    /**
     * Rejects garbage, e.g. a frame captured while one Pick One card fades into the next
     * (texts of two items merged). Real items have at most 2 sub stats (+1 for cloaks) and a real name.
     */
    static boolean plausible(Item it) {
        return implausible(it) == null;
    }

    /** null = looks like a real item, otherwise the reason it does not. */
    static String implausible(Item it) {
        if (it.flatDamage == 0 && it.flatHealth == 0 && it.pct.isEmpty()) return "no stats";
        // Immortal / Divine / Ultimate items roll 3 sub stats, Exceptional items can carry special ones on top
        boolean big = it.hasExceptional() || expectedSubs(it.rarity) == 3;
        // wings (both flat stats) roll up to 5 sub stats: Green Dragon 4, Celestial / Eternal 5
        boolean wing = it.flatDamage > 0 && it.flatHealth > 0;
        // cloaks (no flat stat) show their main stat as two lines and, from Epic on, 2 sub stats: four lines
        boolean cloak = it.flatDamage == 0 && it.flatHealth == 0;
        if (it.pct.size() > (big || wing ? 5 : cloak ? 4 : 3)) return "too many stats";
        // otherwise 3 sub stats only on cloaks (no flat stat) and wings (both flat stats), never with one flat stat
        if (!big && it.pct.size() == 3 && ((it.flatDamage > 0) != (it.flatHealth > 0))) return "3 stats + one main stat";
        String n = normalize(it.name == null ? "" : it.name);
        if (n.isEmpty() || LEVEL.matcher(n).find() || !n.matches(".*[a-z]{3,}.*")) return "no/invalid name";
        if (n.replaceFirst("^\\+?\\d+", "").matches(".*\\d.*")) return "adda rakam"; // names have no digits (a "+5 " prefix is ok)
        return null;
    }

    static boolean looksLikeStat(String n) {
        return n.matches("^(damage|health)\\d.*") || n.matches("^[+-]?\\d+(\\.\\d+)?%.*");
    }

    /** A card's level label as read ("Lvl 87", "Lv16"): the badge drawn on the item's picture. */
    static boolean levelLabel(String text) {
        return LEVEL.matcher(normalize(text)).find();
    }

    static boolean isBadge(String n) {
        return n.matches("^(new|nevv|nev|neu|nem)!?$");
    }

    static boolean isRarity(String n) {
        for (String r : RARITIES) if (n.equals(r)) return true;
        // the closed list of the game's rarities: "lmmortal", "Legendarv" (Vocab)
        return n.matches("[a-z|1]{3,11}") && Vocab.rarity(n) != null;
    }

    static String statKey(String letters) {
        // "melee defence" / "critical damage taken" start like Melee / Crit Damage: settle those first (typos too)
        if (letters.contains("taken") || letters.contains("takn")) return Item.CRIT_TAKEN;
        if (letters.matches("^.{0,2}(mel|ran)[a-z]*def.*")) return letters.matches("^.{0,2}mel.*") ? Item.MELEE_DEF : Item.RANGED_DEF;
        for (int skip = 0; skip <= 2 && skip < letters.length(); skip++) {
            String k = exactKey(letters.substring(skip));
            if (k != null) return k;
        }
        return fuzzyKey(letters);
    }

    static String exactKey(String letters) {
        String best = null;
        int bestLen = 0;
        for (String[] sn : STAT_NAMES) {
            if (letters.startsWith(sn[0]) && sn[0].length() > bestLen) { best = sn[1]; bestLen = sn[0].length(); }
        }
        return best;
    }

    static String fuzzyKey(String letters) {
        // Tolerate small OCR typos ("atackspeed", "doublehlt", "lifesteai", "meleedamaqe" ...)
        if (letters.length() < 4) return null;
        String l = letters;
        // exceptional ones first: "meleedefnce" must not become Melee, "criticaldamagetakn" not Crit Damage
        if (l.contains("taken") || l.contains("takn")) return Item.CRIT_TAKEN;
        if (l.contains("def")) return l.startsWith("mel") ? Item.MELEE_DEF : l.startsWith("ran") ? Item.RANGED_DEF : null;
        if (l.startsWith("tri")) return Item.TRIPLE;
        if (l.startsWith("meg")) return Item.MEGA_CRIT;
        if (l.startsWith("tho")) return Item.THORNS;
        if (l.startsWith("mov")) return Item.MOVE_SPEED;
        if (l.startsWith("kno")) return Item.KNOCKBACK;
        if (l.startsWith("at") || l.startsWith("ak")) return Item.ATTACK_SPEED; // no other stat starts like this
        if (l.startsWith("dou") || l.startsWith("dbl")) return Item.DOUBLE_HIT;
        if (l.startsWith("lif")) return Item.LIFESTEAL;
        if (l.startsWith("cri")) return l.contains("ch") ? Item.CRIT_CHANCE : l.contains("dam") || l.contains("dmg") ? Item.CRIT_DAMAGE : null;
        if (l.startsWith("mel")) return Item.MELEE;
        if (l.startsWith("ran")) return Item.RANGED;
        if (l.startsWith("blo")) return Item.BLOCK;
        if (l.startsWith("com")) return l.contains("coo") ? Item.COMP_COOLDOWN : l.contains("dam") ? Item.COMP_DAMAGE : null;
        if (l.startsWith("hea") || l.startsWith("hel")) return l.contains("reg") ? Item.REGEN : Item.HEALTH;
        if (l.startsWith("dam") || l.startsWith("dma")) return Item.DAMAGE;
        return null;
    }

    static double unit(String u) {
        switch (u) {
            case "k": return 1e3;
            case "m": return 1e6;
            case "b": return 1e9;
            case "t": return 1e12;
            default: return 1;
        }
    }
}
