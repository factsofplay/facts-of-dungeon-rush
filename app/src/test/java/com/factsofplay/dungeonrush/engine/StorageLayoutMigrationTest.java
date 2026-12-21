package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 1.1.16: an install of 1.1.15 (everything in the main preferences) moves to the new layout (StorageLayout) and the
 * app reads the same: the found items, the history, the side auto-pick tapped, the stored opponents as fighters, the
 * log, the PvP results and the OCR frames. The verdict replay builds its own found and opponent lists, so it does not
 * reach these.
 */
public class StorageLayoutMigrationTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static Item item(String name, int level, double dmg, String stat, double pct) {
        Item it = new Item();
        it.name = name;
        it.rarity = "Epic";
        it.level = level;
        it.flatDamage = dmg;
        it.raw = name + " raw";
        it.add(stat, pct);
        return it;
    }

    static JSONObject entry(long t, String slot, String status, Item left, Item right) throws Exception {
        JSONObject o = new JSONObject();
        o.put("t", t);
        o.put("slot", slot);
        o.put("status", status);
        o.put("left", left.describe());
        o.put("right", right.describe());
        if ("OK".equals(status)) { o.put("rItem", ItemJson.to(right)); o.put("lItem", ItemJson.to(left)); }
        o.put("verdict", "RIGHT");
        o.put("score", 2.25);
        o.put("wl", 0.4125);
        o.put("wr", 0.5875);
        return o;
    }

    static JSONObject opponent(String name, double power, long t, double hit) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", name);
        o.put("hit", hit); o.put("hp", 90000.0); o.put("as", 1.25); o.put("crit", 0.2); o.put("cd", 1.8);
        o.put("mega", 0.0); o.put("dh", 0.1); o.put("tri", 0.0); o.put("blk", 0.05); o.put("ls", 0.02);
        o.put("reg", 0.0); o.put("th", 0.0); o.put("md", 0.1); o.put("rd", 0.0); o.put("ct", -0.1); o.put("kb", 0.0);
        o.put("ranged", false); o.put("mv", 1.1); o.put("mvm", 1.1); o.put("power", power); o.put("t", t);
        o.put("win", 0.5); o.put("sig", 0.05); o.put("ps", 8.0);
        JSONArray pets = new JSONArray();
        pets.put(new JSONObject().put("n", Pets.DEFS[0].name).put("lv", 12.0).put("dm", 1.1).put("cd", 0.9));
        o.put("pets", pets);
        return o;
    }

    /** The main preferences of a 1.1.15 install. */
    static Map<String, String> oldInstall() throws Exception {
        Map<String, String> p = new TreeMap<>();
        JSONArray history = new JSONArray();
        history.put(entry(5, "WEAPON", "OK", item("Bronze Sword", 40, 1200, Item.CRIT_CHANCE, 4.5), item("Iron Sword", 41, 1500, Item.ATTACK_SPEED, 6)));
        history.put(entry(4, "RING", "SUSPECT", item("Old Ring", 30, 0, Item.LIFESTEAL, 1), item("New Ring", 31, 0, Item.LIFESTEAL, 2)));
        // read from its text (an entry saved before rItem was stored)
        JSONObject textOnly = entry(3, "GLOVES", "OK", item("Wool Gloves", 20, 300, Item.DOUBLE_HIT, 3), item("Silk Gloves", 21, 350, Item.DOUBLE_HIT, 4));
        textOnly.remove("rItem");
        history.put(textOnly);
        // an entry that cannot be read: found() stops there
        JSONObject broken = entry(2, "CLOAK", "OK", item("Grey Cloak", 10, 0, Item.CRIT_DAMAGE, 5), item("Red Cloak", 11, 0, Item.CRIT_DAMAGE, 6));
        broken.put("rItem", "not an item");
        history.put(broken);
        history.put(entry(1, "HELMET", "OK", item("Cap", 5, 0, Item.CRIT_CHANCE, 1), item("Helm", 6, 0, Item.CRIT_CHANCE, 2)));
        p.put("history", history.toString());
        p.put("log", "12:00:02  Pick One: Iron Sword\n12:00:01  Service started");
        p.put("fights", "21.12 12:00:00  won against player one");
        p.put("ocrFrames", "{\"t\":5,\"what\":[\"Pick One\"],\"ocr\":[\"Pick One@1,2,3,4\"]}\n{\"t\":4,\"what\":[\"x\"],\"ocr\":[]}");
        JSONObject opps = new JSONObject();
        opps.put("player one", opponent("Player One", 1.5e6, 10, 4000));
        opps.put("PLAYER TWO", opponent("PLAYER TWO", 2.5e6, 11, 5000));   // saved before the keys were lower-cased
        opps.put("?", opponent("?", 2.5e6, 12, 5100));                     // no name read, at player two's power
        opps.put("no hit", opponent("no hit", 3e6, 13, 0));               // not a fighter
        p.put("opponents", opps.toString());
        p.put("oppItems", "{\"player one\":{\"power\":1500000,\"items\":{}}}");
        p.put("oppPets", "{}");
        p.put("oppResults", "{\"player one\":{\"power\":1500000,\"w\":2,\"l\":1}}");
        p.put("build_v1", "{\"formulaVersion\":3,\"items\":{},\"runes\":{}}");
        p.put("lastPick", "{\"slot\":\"WEAPON\",\"pending\":false,\"chosen\":\"R\",\"auto\":true}");
        p.put("lang", "tr");
        return p;
    }

    static String describe(List<Strategy.PoolItem> found) {
        StringBuilder sb = new StringBuilder();
        for (Strategy.PoolItem p : found) sb.append(p.slot).append(' ').append(p.item.level).append(' ').append(p.item.describe()).append('\n');
        return sb.toString();
    }

    static String describeFighters(List<PvpSim.Fighter> fighters) {
        StringBuilder sb = new StringBuilder();
        for (PvpSim.Fighter f : fighters)
            sb.append(f.name).append(' ').append(PvpSim.sig(f)).append(' ').append(f.meleeDef).append(' ').append(f.critTaken)
                    .append(' ').append(f.moveSpeed).append(' ').append(f.projectileSpeed).append('\n');
        return sb.toString();
    }

    /** What the app reads from one layout, and what it reads after auto-pick taps and one more Pick One. */
    static String readAll(String history, String opponents, String log, String fights, String ocrFrames) throws Exception {
        StringBuilder out = new StringBuilder();
        PickHistory h = new PickHistory(250);
        h.load(history);
        out.append("found\n").append(describe(h.found()));
        out.append("history ").append(new JSONArray(h.jsonArray()).length()).append('\n').append(h.jsonArray()).append('\n');
        assertTrue(h.markChosen(true));
        h.add(entry(6, "NECKLACE", "OK", item("Plain Chain", 50, 0, Item.CRIT_DAMAGE, 7), item("Gold Chain", 51, 0, Item.CRIT_DAMAGE, 8)).toString());
        out.append("after\n").append(describe(h.found())).append(h.jsonArray()).append('\n');
        out.append("fighters\n").append(describeFighters(OpponentBook.fighters(OpponentBook.read(opponents))));
        for (String text : new String[]{log, fights, ocrFrames}) {
            NewestFirst r = new NewestFirst(250);
            r.load(text == null ? "" : text);
            out.append(r.size()).append(' ').append(r.newest()).append('\n').append(r.text()).append('\n');
        }
        return out.toString();
    }

    @Test
    public void anOldInstallReadsTheSameAfterTheMove() throws Exception {
        Map<String, String> main = oldInstall();
        String before = readAll(main.get("history"), main.get("opponents"), main.get("log"), main.get("fights"), main.get("ocrFrames"));
        // what is read is what was stored: two clean right cards, then the entry that stops found()
        assertTrue(before, before.startsWith("found\nWEAPON 41 Iron Sword | Hasar 1.50K"));
        assertTrue(before, before.contains("\nGLOVES 0 Silk Gloves | Hasar 0.35K"));
        assertTrue(before, before.contains("history 5\n"));
        assertTrue(before, before.contains("\"chosen\":\"R\""));
        // the record under no name at his power is his; a profile without a hit is no fighter
        List<PvpSim.Fighter> fighters = OpponentBook.fighters(OpponentBook.read(main.get("opponents")));
        assertEquals(2, fighters.size());
        assertEquals("PLAYER TWO", fighters.get(0).name);
        assertEquals(5100, fighters.get(0).hit, 0);
        assertEquals("Player One", fighters.get(1).name);

        TextFiles texts = new TextFiles(new File(tmp.getRoot(), StorageLayout.TEXT_DIR));
        Map<String, String> opponentPrefs = new TreeMap<>();
        StorageMove.Source mainSource = new StorageMove.Source() {
            @Override
            public String get(String key) {
                return main.get(key);
            }

            @Override
            public void remove(java.util.Collection<String> keys) {
                main.keySet().removeAll(keys);
            }
        };
        assertEquals(StorageLayout.TEXTS, StorageMove.move(mainSource, texts, StorageLayout.TEXTS));
        assertEquals(StorageLayout.OPPONENT_KEYS, StorageMove.move(mainSource, new StorageMove.Target() {
            @Override
            public String get(String key) {
                return opponentPrefs.get(key);
            }

            @Override
            public void writeAll(Map<String, String> values) {
                opponentPrefs.putAll(values);
            }

            @Override
            public void delete(java.util.Collection<String> keys) {
                throw new AssertionError("every value reads back the same");
            }
        }, StorageLayout.OPPONENT_KEYS));

        // the main preferences keep only the small values
        assertEquals("[build_v1, lang, lastPick]", new ArrayList<>(main.keySet()).toString());
        for (String k : StorageLayout.TEXTS) assertNull(k, main.get(k));
        String after = readAll(texts.read("history"), opponentPrefs.get("opponents"), texts.read("log"), texts.read("fights"), texts.read("ocrFrames"));
        assertEquals(before, after);
        assertEquals("{\"player one\":{\"power\":1500000,\"w\":2,\"l\":1}}", opponentPrefs.get("oppResults"));
    }

    /** A new install: nothing to move, everything reads empty. */
    @Test
    public void aNewInstallReadsEmpty() throws IOException, Exception {
        TextFiles texts = new TextFiles(new File(tmp.getRoot(), StorageLayout.TEXT_DIR));
        assertTrue(StorageMove.move(new StorageMove.Source() {
            @Override
            public String get(String key) {
                return null;
            }

            @Override
            public void remove(java.util.Collection<String> keys) {
                throw new AssertionError("nothing to remove");
            }
        }, texts, StorageLayout.TEXTS).isEmpty());
        PickHistory h = new PickHistory(250);
        h.load(texts.read("history"));
        assertEquals(0, h.size());
        assertEquals("[]", h.jsonArray());
        assertTrue(h.found().isEmpty());
        assertTrue(!h.markChosen(false));
        assertTrue(OpponentBook.fighters(OpponentBook.read(null)).isEmpty());
        h.load("not json");
        assertEquals(0, h.size());
        assertEquals("{}", OpponentBook.read("not json").toString());
    }
}
