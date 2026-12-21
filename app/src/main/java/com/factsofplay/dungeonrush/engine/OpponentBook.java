package com.factsofplay.dungeonrush.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The stored opponent profiles (name -> {fighter fields, power, time, win}, Store) as the app reads them: one player
 * under one key, and as fighters for RefSet and the PvP list.
 */
public final class OpponentBook {
    private OpponentBook() {}

    /** The stored text as the app reads it; unreadable: empty. */
    public static JSONObject read(String stored) {
        try {
            JSONObject raw = new JSONObject(stored == null ? "{}" : stored);
            // entries saved before the keys were lower-cased ("ZAP"): file them under the lower-case key, newest wins
            JSONObject all = new JSONObject();
            for (Iterator<String> it = raw.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject o = raw.optJSONObject(k);
                if (o == null) continue;
                String lk = key(k);
                JSONObject had = all.optJSONObject(lk);
                if (had == null || had.optLong("t") < o.optLong("t")) all.put(lk, o);
            }
            // one player under names OCR read differently ("RiverO", "River0", "River"): the newest stays
            Map<String, double[]> pt = new HashMap<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject o = all.optJSONObject(k);
                if (o != null) pt.put(k, new double[]{o.optDouble("power", 0), o.optLong("t")});
            }
            for (String k : NameMatch.duplicates(pt)) all.remove(k);
            // a record under no name at exactly one named player's power is his (newest kept, under his name)
            Map<String, Double> powers = new HashMap<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                powers.put(k, all.getJSONObject(k).optDouble("power", 0));
            }
            for (Map.Entry<String, Double> e : powers.entrySet()) {
                if (!NameMatch.unread(e.getKey()) || !all.has(e.getKey())) continue;
                String named = NameMatch.samePowerNamed(e.getValue(), powers);
                if (named != null) adoptUnread(all, named, e.getValue(), false);
            }
            return all;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** The key a player is stored under. */
    public static String key(String name) {
        return name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Every profile with a hit and a health as a fighter, in name order (the same profiles make the same set). */
    public static List<PvpSim.Fighter> fighters(JSONObject all) {
        List<PvpSim.Fighter> made = new ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject o = all.optJSONObject(k);
            if (o == null || o.optDouble("hit", 0) <= 0 || o.optDouble("hp", 0) <= 0) continue;
            made.add(fighter(o.optString("name", k), o));
        }
        made.sort((x, y) -> x.name.compareTo(y.name));
        return made;
    }

    public static PvpSim.Fighter fighter(String name, JSONObject o) {
        PvpSim.Fighter f = new PvpSim.Fighter();
        f.name = name;
        f.hit = o.optDouble("hit"); f.maxHp = o.optDouble("hp"); f.attackSpeed = o.optDouble("as"); f.crit = o.optDouble("crit");
        f.critDamage = o.optDouble("cd"); f.mega = o.optDouble("mega"); f.doubleHit = o.optDouble("dh"); f.triple = o.optDouble("tri");
        f.block = o.optDouble("blk"); f.lifesteal = o.optDouble("ls"); f.regen = o.optDouble("reg"); f.thorns = o.optDouble("th");
        f.meleeDef = o.optDouble("md"); f.rangedDef = o.optDouble("rd"); f.critTaken = Math.abs(o.optDouble("ct", 0)); /* stored negative before v189 */ f.knockback = o.optDouble("kb", 0); f.ranged = o.optBoolean("ranged", true);
        // stored with the mastery assumed then (before v148 x1.1, no "mvm"): his Movement Speed % kept, the mastery
        // the one assumed now
        if (o.has("mv")) {
            double movePct = (12 * o.optDouble("mv") - 5.5) / (20 * o.optDouble("mvm", 1.1)) - 1;
            f.moveSpeed = PvpSim.walkSpeed(PvpSim.OPP_MASTERY, movePct);
        }
        f.projectileSpeed = o.optDouble("ps", 8);
        JSONArray pa = o.optJSONArray("pets");
        if (pa != null)
            for (int i = 0; i < pa.length(); i++) {
                JSONObject x = pa.optJSONObject(i);
                Pets.Def d = x == null ? null : Pets.byName(x.optString("n"));
                if (d != null) f.pets.add(new Pets.Equipped(d, x.optDouble("lv", 0),
                        (x.optDouble("dm", 1) - 1) * 100, (1 - x.optDouble("cd", 1)) * 100));
            }
        return f;
    }

    /**
     * What was filed under no name ("?", a frame where OCR saw no name) at exactly his power goes to his name: the
     * items / pet levels merged in (his own kept), the rest taken when he has none (2026-12-02: one player's 8 items and 3
     * pets were split between "?", his name and a misread of it). Only changes `all`; the caller saves it, or reads from it.
     */
    public static void adoptUnread(JSONObject all, String key, double power, boolean aliases) {
        List<String> unread = new ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject o = all.optJSONObject(k);
            if (o == null || k.equals(key) || power <= 0 || Math.abs(o.optDouble("power", 0) / power - 1) > 0.001) continue;
            // also his name read another way at this power (2026-12-02: his pets went to a two-letter misread of it)
            if (NameMatch.unread(k) || (aliases && NameMatch.same(k, key))) unread.add(k);
        }
        for (String k : unread) {
            JSONObject u = (JSONObject) all.remove(k);
            JSONObject mine = all.optJSONObject(key);
            try {
                if (mine == null) {
                    if (u.has("name")) u.put("name", key);
                    all.put(key, u);
                    continue;
                }
                // the opponent record itself: the newer one, under his name
                if (u.optLong("t") > mine.optLong("t") && u.has("hit")) {
                    u.put("name", mine.optString("name", key));
                    all.put(key, u);
                    continue;
                }
                for (String part : new String[]{"items", "lv"}) {
                    JSONObject from = u.optJSONObject(part), to = mine.optJSONObject(part);
                    if (from == null) continue;
                    if (to == null) { mine.put(part, from); continue; }
                    for (Iterator<String> it = from.keys(); it.hasNext(); ) {
                        String s = it.next();
                        if (!to.has(s)) to.put(s, from.get(s));
                    }
                }
                if (!mine.has("weapon") && u.has("weapon")) mine.put("weapon", u.get("weapon"));
            } catch (Exception ignored) {
            }
        }
    }
}
