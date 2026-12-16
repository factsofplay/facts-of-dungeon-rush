package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;

import org.junit.Test;

/** A profile handed to the handlers a second time must be the one read, not what they made of it the first time. */
public class ProfileCopyTest {
    /** Every field set to something else than a new object's, so that a field added later and not copied fails here. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(Object o) throws Exception {
        for (Field f : o.getClass().getFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> c = f.getType();
            if (c == int.class) f.setInt(o, 7);
            else if (c == double.class) f.setDouble(o, 7.5);
            else if (c == boolean.class) f.setBoolean(o, true);
            else if (c == String.class) f.set(o, "x");
            else if (c == Boolean.class) f.set(o, true);
            else if (c == Integer.class) f.set(o, 3);
            else if (c == double[].class) f.set(o, new double[]{1, 2});
            else if (c == PickParser.Box.class) f.set(o, new PickParser.Box("b", 1, 2, 3, 4));
            else if (Collection.class.isAssignableFrom(c)) ((Collection) f.get(o)).add(f.getName().equals("levels") ? (Object) 5 : null);
            else if (Map.class.isAssignableFrom(c)) ((Map) f.get(o)).put(f.getName().equals("knownItems") ? Slot.WEAPON : (Object) "k", null);
            else if (c == ProfileParser.Tile[].class) {
                ProfileParser.Tile[] t = (ProfileParser.Tile[]) f.get(o);
                for (int i = 0; i < 7; i++) set(t[i] = new ProfileParser.Tile());   // the last one stays null
            } else throw new AssertionError("a field of a new kind: " + f);
        }
    }

    private static void same(Object a, Object b) throws Exception {
        for (Field f : a.getClass().getFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Object x = f.get(a), y = f.get(b);
            if (x instanceof ProfileParser.Tile[]) {
                for (int i = 0; i < 7; i++) same(((ProfileParser.Tile[]) x)[i], ((ProfileParser.Tile[]) y)[i]);
                continue;
            }
            assertEquals(f.getName(), x, y);
            if (x instanceof Collection || x instanceof Map) assertNotSame(f.getName(), x, y);
        }
    }

    @Test
    public void everyFieldIsCopiedAndNoListIsShared() throws Exception {
        ProfileParser.Profile p = new ProfileParser.Profile();
        set(p);
        ProfileParser.Profile c = p.copy();
        same(p, c);
        c.tiles[0].levels.clear();
        c.petLevels.clear();
        assertEquals(1, p.tiles[0].levels.size());
        assertTrue(p.petLevels.containsKey("k"));
    }
}
