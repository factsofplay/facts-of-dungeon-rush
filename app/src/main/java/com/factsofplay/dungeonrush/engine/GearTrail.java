package com.factsofplay.dungeonrush.engine;

import org.json.JSONObject;

/**
 * For the bug report (issue #48): which screen last changed each slot's stored item, and the last reading of the slot
 * that was refused with what it lacked. One JSON object, slot name -> {changed, refused}.
 */
public final class GearTrail {
    private GearTrail() {}

    /** The trail with a change of a slot's item by a screen; the same text when the item did not change. */
    public static String changed(String trail, Slot slot, String screen, Item before, Item after, long time) {
        String was = text(before), now = text(after);
        if (was.equals(now)) return trail;
        return with(trail, slot, "changed", new String[]{"screen", screen, "before", was, "after", now}, time);
    }

    public static String refused(String trail, Slot slot, String screen, Item read, String lack, long time) {
        return with(trail, slot, "refused", new String[]{"screen", screen, "read", text(read), "lack", lack}, time);
    }

    /** The trail as an object; an empty one when there is none or it cannot be read. */
    public static JSONObject parse(String trail) {
        try {
            return new JSONObject(trail);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static String with(String trail, Slot slot, String kind, String[] pairs, long time) {
        JSONObject all = parse(trail);
        try {
            JSONObject s = all.optJSONObject(slot.name());
            if (s == null) s = new JSONObject();
            JSONObject o = new JSONObject();
            o.put("t", time);
            for (int i = 0; i < pairs.length; i += 2) o.put(pairs[i], pairs[i + 1]);
            s.put(kind, o);
            all.put(slot.name(), s);
        } catch (Exception ignored) {
        }
        return all.toString();
    }

    private static String text(Item it) {
        return it == null ? "-" : (it.rarity + " Lvl " + it.level + " " + it.describe()).trim();
    }
}
