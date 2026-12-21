package com.factsofplay.dungeonrush.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * The Pick One history in memory, newest first (Store; stored as a JSON array, StorageLayout.TEXTS), and for each
 * entry what found() takes from it. Before 1.1.16 every Pick One parsed and wrote again the whole history, about
 * 270 KB.
 */
public final class PickHistory {
    /** An entry found() skips, and one it stops at (it could not be read: found() stopped there before 1.1.16 too). */
    private static final Object NOT_FOUND = new Object(), FOUND_STOP = new Object();

    private final NewestFirst entries;
    private final ArrayDeque<Object> found = new ArrayDeque<>();

    public PickHistory(int max) {
        entries = new NewestFirst(max);
    }

    /** The history as stored (a JSON array), null or unreadable: empty. */
    public synchronized void load(String stored) {
        List<String> list = new ArrayList<>();
        found.clear();
        try {
            JSONArray a = stored == null ? new JSONArray() : new JSONArray(stored);
            for (int i = 0; i < a.length(); i++) {
                // each element exactly as the array writes it
                String one = new JSONArray().put(a.get(i)).toString();
                String e = one.substring(1, one.length() - 1);
                list.add(e);
                found.add(foundOf(e));
            }
        } catch (Exception e) {
            list.clear();
            found.clear();
        }
        entries.loadEntries(list);
    }

    /** A new newest entry (a JSON object's text). */
    public synchronized void add(String entry) {
        entries.add(entry);
        found.addFirst(foundOf(entry));
        while (found.size() > entries.size()) found.removeLast();
    }

    /** Notes the side auto-pick tapped on the newest entry; false when there is none. */
    public synchronized boolean markChosen(boolean right) throws Exception {
        String top = entries.newest();
        if (top == null) return false;
        JSONObject o = new JSONObject(top);
        o.put("chosen", right ? "R" : "L");
        entries.replaceNewest(o.toString());
        return true;
    }

    /** Recently found items (cleanly read Pick One right cards), newest first, as copies. */
    public synchronized List<Strategy.PoolItem> found() {
        List<Strategy.PoolItem> out = new ArrayList<>();
        for (Object x : found) {
            if (x == FOUND_STOP) break;
            if (!(x instanceof Strategy.PoolItem)) continue;
            Strategy.PoolItem p = (Strategy.PoolItem) x;
            out.add(new Strategy.PoolItem(p.slot, p.item.copy()));
        }
        return out;
    }

    /** The stored text: the entries as a JSON array, newest first. */
    public synchronized String jsonArray() {
        return entries.jsonArray();
    }

    public synchronized int size() {
        return entries.size();
    }

    /** What found() takes from one entry (as stored): its found item, NOT_FOUND or FOUND_STOP. */
    private static Object foundOf(String entry) {
        try {
            Object v = new JSONTokener(entry).nextValue();
            JSONObject o = v instanceof JSONObject ? (JSONObject) v : null;
            if (o == null || !"OK".equals(o.optString("status"))) return NOT_FOUND;
            Slot slot;
            try { slot = Slot.valueOf(o.optString("slot")); } catch (Exception e) { return NOT_FOUND; }
            Item it = o.has("rItem") ? ItemJson.from(o.getJSONObject("rItem")) : ItemText.parse(o.optString("right"));
            return it != null ? new Strategy.PoolItem(slot, it) : NOT_FOUND;
        } catch (Exception e) {
            return FOUND_STOP;
        }
    }
}
