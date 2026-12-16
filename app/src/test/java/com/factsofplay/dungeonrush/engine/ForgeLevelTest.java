package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** The forge level from the game's screens (2026-11-16: Lvl 58). */
public class ForgeLevelTest {
    @Test
    public void mainScreenAndPopup() {
        for (boolean words : new boolean[]{false, true}) {
            assertEquals(58, ForgeLevelParser.parse(words ? Fixtures.words("162643b2") : Fixtures.boxes("162643b2"), 1182));
            assertEquals(58, ForgeLevelParser.parse(words ? Fixtures.words("bff85ef9") : Fixtures.boxes("bff85ef9"), 918));
        }
        // the item tiles' "Lvl 106" / "Lvl 28" are no forge level
        List<PickParser.Box> noXp = new ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("162643b2")) if (!b.text.contains("/")) noXp.add(b);
        assertEquals(-1, ForgeLevelParser.parse(noXp, 1182));
        // paging to another level's odds: the two titles differ, nothing is taken
        List<PickParser.Box> paged = new ArrayList<>();
        boolean first = true;
        for (PickParser.Box b : Fixtures.boxes("bff85ef9")) {
            if (b.text.equals("Level 58") && first) { first = false; paged.add(new PickParser.Box("Level 58", b.l, b.t, b.r, b.b)); continue; }
            paged.add(b.text.equals("Level 58") ? new PickParser.Box("Level 59", b.l, b.t, b.r, b.b) : b);
        }
        // the XP bar is on the popup too, so the level next to it would still count; without it: none
        List<PickParser.Box> pagedNoXp = new ArrayList<>();
        for (PickParser.Box b : paged) if (!b.text.contains("/")) pagedNoXp.add(b);
        assertEquals(-1, ForgeLevelParser.parse(pagedNoXp, 918));
        // "Lvl 58" read with the l as a 1
        List<PickParser.Box> one = new ArrayList<>();
        for (PickParser.Box b : Fixtures.boxes("162643b2")) one.add(b.text.equals("LvI58") ? new PickParser.Box("Lv158", b.l, b.t, b.r, b.b) : b);
        assertEquals(58, ForgeLevelParser.parse(one, 1182));
        // odds of level 58 as the game shows them
        double[] r = DropModel.RARITY_ODDS[58 - 1];
        assertEquals(93.59, r[5], 1e-9);
        assertEquals(6.25, r[6], 1e-9);
        assertEquals(0.16, r[7], 1e-9);
    }

    /** Items just sold: the XP gained stands behind the XP, and that is when the level goes up. */
    @Test
    public void levelWhileXpIsGained() {
        for (String xp : new String[]{"1.00M/1.03M", "1.00M/1.03M(+14)", "609.68K/1.06M(+98)", "1.00M/1.03M (+1.2K)"}) {
            List<PickParser.Box> bar = new ArrayList<>();
            bar.add(new PickParser.Box(xp, 472, 1591, 796, 1621));
            bar.add(new PickParser.Box("Lvl", 1148, 1606, 1199, 1636));
            bar.add(new PickParser.Box("89", 1203, 1606, 1246, 1636));
            assertEquals(xp, 89, ForgeLevelParser.parse(bar, 1272));
            assertArrayEquals(new int[]{1148, 1606, 1246, 1636}, ForgeLevelParser.levelBox(bar, 1272));
        }
    }

    /** Where the main screen's level stands (FrameGate watches it); the popup's and the item tiles' levels are not it. */
    @Test
    public void levelBox() {
        for (boolean words : new boolean[]{false, true}) {
            List<PickParser.Box> main = words ? Fixtures.words("162643b2") : Fixtures.boxes("162643b2");
            int[] at = ForgeLevelParser.levelBox(main, 1182);
            StringBuilder in = new StringBuilder();
            for (PickParser.Box b : main) if (b.l >= at[0] && b.r <= at[2] && b.t >= at[1] && b.b <= at[3]) in.append(b.norm());
            assertTrue(in.toString(), ForgeLevelParser.LVL.matcher(in).matches());
            List<PickParser.Box> noXp = new ArrayList<>();
            for (PickParser.Box b : main) if (!b.text.contains("/")) noXp.add(b);
            assertNull(ForgeLevelParser.levelBox(noXp, 1182));
        }
    }

    /** The Max Item Level mastery: +8 now (Lvl 4), so 108 is the highest level an item can have. */
    @Test
    public void maxItemLevel() {
        assertEquals(8, ForgeLevelParser.maxItemLevelBonus(Fixtures.boxes("742a782a")));
        assertEquals(8, ForgeLevelParser.maxItemLevelBonus(Fixtures.words("742a782a")));
        assertEquals(-1, ForgeLevelParser.maxItemLevelBonus(Fixtures.words("80482cda")));
        assertEquals(-1, ForgeLevelParser.maxItemLevelBonus(Fixtures.words("bff85ef9")));
    }

    /** 2026-11-17: the popups again (forge 59), and the readings ML Kit may give of the Max Item Level popup. */
    @Test
    public void popupsAgain() {
        for (boolean w : new boolean[]{false, true}) {
            assertEquals(59, ForgeLevelParser.parse(w ? Fixtures.words("1be5bfb4") : Fixtures.boxes("1be5bfb4"), 1182));
            assertEquals(true, ForgeLevelParser.lastFromPopup);
            assertEquals(8, ForgeLevelParser.maxItemLevelBonus(w ? Fixtures.words("54c80bd8") : Fixtures.boxes("54c80bd8")));
        }
        assertEquals(58, ForgeLevelParser.parse(Fixtures.boxes("162643b2"), 1182));
        assertEquals(false, ForgeLevelParser.lastFromPopup);   // the main screen's XP bar
        // as the phone read it (2026-11-17 11:48): "+8>" and "+1O" as two words
        List<PickParser.Box> phone = new ArrayList<>();
        for (PickParser.Box x : Fixtures.boxes("54c80bd8")) {
            if (x.text.equals("+8 > +10")) {
                phone.add(new PickParser.Box("+8>", 532, 1472, 640, 1520));
                phone.add(new PickParser.Box("+1O", 654, 1472, 740, 1520));
            } else phone.add(x);
        }
        assertEquals(8, ForgeLevelParser.maxItemLevelBonus(phone));
        String[][] variants = {{"Max Item Level", "Max ltem Level"}, {"+8 > +10", "+8 › +10"}, {"+8 > +10", "+8>+10"}, {"+8 > +10", "+20"}};
        int[] want = {8, 8, 8, 20};
        for (int i = 0; i < variants.length; i++) {
            List<PickParser.Box> b = new ArrayList<>();
            for (PickParser.Box x : Fixtures.boxes("54c80bd8"))
                b.add(new PickParser.Box(x.text.equals(variants[i][0]) ? variants[i][1] : x.text, x.l, x.t, x.r, x.b));
            assertEquals(variants[i][1], want[i], ForgeLevelParser.maxItemLevelBonus(b));
        }
    }
}
