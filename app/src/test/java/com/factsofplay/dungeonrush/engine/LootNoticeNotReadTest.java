package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Test;

/**
 * The captured frames show the app's own notice under the Auto Loot popup, with the names of rarities and with numbers in
 * it: what the popup reads as stays the same, in every language.
 */
public class LootNoticeNotReadTest {
    @After
    public void english() { T.setLang(T.EN); }

    static List<T.Msg> notices() {
        T.Msg swap = T.m("loot.swap", "Artifact + Ancient", "Immortal"), untick = T.m("loot.untick", "Ancient"), tick = T.m("loot.tick", "Divine");
        return Arrays.asList(T.m("loot.checking"), T.m("loot.right", "Immortal + Divine"), T.m("loot.advice", untick, T.m("loot.same", "3")),
                T.m("loot.advice", swap, T.m("loot.better", "2.4")), T.m("loot.advice", tick, T.m("loot.most")),
                T.m("loot.advice", tick, T.m("loot.faster", "1.5")), T.m("loot.no", T.m("loot.no.item", T.m("slot.RING"))));
    }

    @Test
    public void thePopupReadsTheSameWithTheNoticeOnIt() {
        for (String id : new String[]{"autoloot_ancient_off", "autoloot_mlkit_o32", "autoloot_exceptional_20261204"}) {
            List<PickParser.Box> popup = Fixtures.boxes(id);
            AutoLootParser.Result want = AutoLootParser.parse(popup, null);
            assertNotNull(id + " " + AutoLootParser.lastFailure, want);
            int keptB = 0;
            for (PickParser.Box b : popup) if (b.text.startsWith("Kept") || b.text.startsWith("kept")) keptB = b.b;
            assertTrue(id, keptB > 0);
            for (int l = 0; l < T.CODES.length; l++) {
                T.setLang(l);
                for (T.Msg m : notices()) {
                    List<PickParser.Box> words = new ArrayList<>(popup), line = new ArrayList<>(popup);
                    int x = 230, y = keptB + 180;
                    StringBuilder row = new StringBuilder();
                    for (String w : m.loc().split(" ")) {
                        int wide = 20 * w.length();
                        if (x + wide > 1080) {
                            line.add(new PickParser.Box(row.toString().trim(), 230, y, x, y + 36));
                            row.setLength(0);
                            x = 230;
                            y += 58;
                        }
                        words.add(new PickParser.Box(w, x, y, x + wide, y + 36));
                        row.append(w).append(' ');
                        x += wide + 12;
                    }
                    line.add(new PickParser.Box(row.toString().trim(), 230, y, x, y + 36));
                    for (List<PickParser.Box> frame : Arrays.asList(words, line)) {
                        String at = id + " " + T.CODES[l] + " " + m.loc();
                        AutoLootParser.Result r = AutoLootParser.parse(frame, null);
                        assertNotNull(at + ": " + AutoLootParser.lastFailure, r);
                        assertEquals(at, want.keepTiers, r.keepTiers);
                        assertArrayEquals(at, want.shares, r.shares, 0);
                        assertEquals(at, want.exceptional, r.exceptional, 0);
                    }
                }
            }
        }
    }
}
