package com.factsofplay.dungeonrush.engine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * OCR fixtures: real game screenshots run through an offline OCR (one box per text line), saved as
 * "left top right bottom text" rows in src/test/resources/ocr/<id>.tsv.
 * ML Kit on the phone returns words instead of lines, so every fixture is also tested split into words.
 */
final class Fixtures {
    private Fixtures() {}

    static List<String> lines(String resource) {
        List<String> out = new ArrayList<>();
        try (InputStream in = Fixtures.class.getClassLoader().getResourceAsStream(resource)) {
            // A test whose fixture is missing skips instead of failing.
            org.junit.Assume.assumeTrue("missing test resource " + resource, in != null);
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String l; (l = r.readLine()) != null; ) if (!l.isEmpty()) out.add(l);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    private static java.util.Properties names;

    /**
     * A player's name as the OCR fixtures show it, by its key ("oppb"). The fixtures carry placeholder names in place
     * of other players' in-game names (ocr/players.properties).
     */
    static synchronized String name(String key) {
        if (names == null) {
            java.util.Properties p = new java.util.Properties();
            try (InputStream in = Fixtures.class.getClassLoader().getResourceAsStream("ocr/players.properties")) {
                org.junit.Assume.assumeTrue("missing test resource ocr/players.properties", in != null);
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
            names = p;
        }
        String n = names.getProperty(key);
        if (n == null) throw new IllegalArgumentException("ocr/players.properties has no " + key);
        return n;
    }

    static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (String l : lines("ocr/index.txt")) out.add(l.trim());
        return out;
    }

    /** One box per OCR line. */
    static List<PickParser.Box> boxes(String id) {
        List<PickParser.Box> o = new ArrayList<>();
        for (String line : lines("ocr/" + id + ".tsv")) {
            String[] p = line.split("\t", 5);
            o.add(new PickParser.Box(p[4], Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
        }
        return o;
    }

    /** ML Kit style: "+9.54%Lifesteal Chance" -> "+9.54%" "Lifesteal" "Chance", widths split by letter count. */
    static List<PickParser.Box> words(String id) {
        List<PickParser.Box> o = new ArrayList<>();
        for (String line : lines("ocr/" + id + ".tsv")) {
            String[] p = line.split("\t", 5);
            int l = Integer.parseInt(p[0]), t = Integer.parseInt(p[1]), r = Integer.parseInt(p[2]), b = Integer.parseInt(p[3]);
            String txt = p[4].replaceAll("(%)([A-Za-z])", "$1 $2").replaceAll("([a-z])([A-Z])", "$1 $2");
            String[] ws = txt.trim().split("\\s+");
            int total = 0;
            for (String w : ws) total += w.length() + 1;
            int x = l;
            for (String w : ws) {
                int wl = (r - l) * w.length() / Math.max(1, total);
                o.add(new PickParser.Box(w, x, t, x + wl, b));
                x += wl + (r - l) / Math.max(1, total);
            }
        }
        return o;
    }

    /** Everything the parsers make of one screen, as one stable line. */
    static String snapshot(List<PickParser.Box> boxes) {
        StringBuilder sb = new StringBuilder();
        PickParser.Pick p = PickParser.parse(boxes);
        if (p != null)
            sb.append("PICK ").append(p.suspect ? "SUSPECT " : "")
                    .append(p.left.rarity).append(" lv").append(p.left.level).append(' ').append(p.left.describe())
                    .append(" || ").append(p.right.rarity).append(" lv").append(p.right.level).append(' ').append(p.right.describe());
        DetailParser.Detail d = DetailParser.parse(boxes);
        if (d != null)
            sb.append(sb.length() > 0 ? " ; " : "").append("DETAIL ").append(d.slot).append(' ')
                    .append(d.item.rarity).append(" lv").append(d.item.level).append(' ').append(d.item.describe());
        CompanionParser.Pet pet = CompanionParser.parse(boxes);
        if (pet != null)
            sb.append(sb.length() > 0 ? " ; " : "").append("PET ").append(pet.name)
                    .append(String.format(java.util.Locale.US, " %.0f/%.0f", pet.damage, pet.health));
        java.util.Map<Slot, Integer> runes = EnchantParser.parse(boxes);
        if (runes != null) sb.append(sb.length() > 0 ? " ; " : "").append("ENCHANT ").append(runes);
        return sb.length() == 0 ? "-" : sb.toString();
    }
}
