package com.factsofplay.dungeonrush.engine;

import java.util.Iterator;
import java.util.Map;

import org.json.JSONObject;

/** An item as the app stores it (the build, the last Pick One, the Pick One history). */
public final class ItemJson {
    private ItemJson() {}

    public static JSONObject to(Item it) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", it.name);
        o.put("rarity", it.rarity);
        o.put("level", it.level);
        o.put("dmg", it.flatDamage);
        o.put("hp", it.flatHealth);
        o.put("raw", it.raw);
        if (it.weaponType != null) o.put("weaponType", it.weaponType);
        JSONObject pct = new JSONObject();
        for (Map.Entry<String, Double> e : it.pct.entrySet()) pct.put(e.getKey(), e.getValue());
        o.put("pct", pct);
        return o;
    }

    public static Item from(JSONObject o) throws Exception {
        Item it = new Item();
        it.name = o.optString("name", "");
        it.rarity = o.optString("rarity", "");
        it.level = o.optInt("level", 0);
        it.flatDamage = o.optDouble("dmg", 0);
        it.flatHealth = o.optDouble("hp", 0);
        it.raw = o.optString("raw", "");
        it.weaponType = o.has("weaponType") ? o.getString("weaponType") : null;
        JSONObject pct = o.optJSONObject("pct");
        if (pct != null) {
            Iterator<String> keys = pct.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                it.add(k, pct.getDouble(k));
            }
        }
        return it;
    }
}
