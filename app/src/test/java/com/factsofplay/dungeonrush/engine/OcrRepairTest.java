package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/** OCR mistakes seen in real reports, each must keep being repaired (or flagged). */
public class OcrRepairTest {

    static final Pattern PCT = Pattern.compile("([+-]?)(\\d+(?:\\.\\d+)?)%([a-z]+)");

    static String stats(String raw) {
        String s = PickParser.fixPercents(raw);
        StringBuilder sb = new StringBuilder();
        Matcher m = PCT.matcher(s);
        while (m.find()) sb.append(sb.length() > 0 ? " " : "").append(m.group(2)).append('=').append(PickParser.statKey(m.group(3)));
        return sb.toString();
    }

    @Test
    public void percentSignAndPunctuationRepairs() {
        // report 2026-11-11 22:26: "%%" made the Melee line disappear
        assertEquals("35.65=melee 7.34=health", stats("health7.68k+35.65%%meleedamage+7.34%health29"));
        // same report: "critical2.damage"
        assertEquals("39.54=attackSpeed 50.24=critDamage", stats("health7.68k+39.54%attackspeed+50.24%critical2.damage"));
        // "%l.lifesteal"
        assertEquals("19.21=lifesteal 5.32=ranged", stats("+19.21%l.lifesteal+5.32%rangeddamage"));
        assertEquals("34.32=doubleHit 24.50=attackSpeed", stats("damage1.48k+34.32%doublehitchance+24.50%attackspeed"));
    }

    /** report 2026-11-12 00:08: "+13.16% Damage" of the equipped Sacred Gloves was lost and saved that way. */
    @Test
    public void aLostSubStatLineMakesTheScreenSuspect() {
        String[][] cases = {{"48b037b9", "4.66"}, {"ba548a1d", "34.32"}, {"8da103f0", "33.07"}, {"d2cefc01", "18.14"}};
        for (String[] c : cases) {
            PickParser.Pick clean = PickParser.parse(Fixtures.boxes(c[0]));
            assertNotNull(c[0], clean);
            assertFalse(c[0] + " clean screen must not be suspect", clean.suspect);
            List<PickParser.Box> cut = new ArrayList<>();
            for (PickParser.Box b : Fixtures.boxes(c[0])) if (!b.text.contains(c[1])) cut.add(b);
            PickParser.Pick p = PickParser.parse(cut);
            assertTrue(c[0] + " without " + c[1] + " must be suspect", p == null || p.suspect);
        }
    }

    /** A frame caught while one Pick One fades into the next mixes two items: never accept it. */
    @Test
    public void transitionFramesAreRejected() {
        String[][] pairs = {{"50a668bb", "07fc5150"}, {"601e56cb", "d0ced450"}, {"fa1ecaf6", "8721851c"}, {"c9d3813f", "73c96854"}};
        for (String[] pr : pairs)
            for (int dy : new int[]{0, 12, 40}) {
                List<PickParser.Box> m = new ArrayList<>(Fixtures.boxes(pr[0]));
                for (PickParser.Box x : Fixtures.boxes(pr[1])) {
                    String n = PickParser.normalize(x.text);
                    if (!n.equals("equipped") && !n.equals("found") && !n.contains("choose"))
                        m.add(new PickParser.Box(x.text, x.l, x.t + dy, x.r, x.b + dy));
                }
                assertNull(pr[0] + "+" + pr[1] + " dy=" + dy, PickParser.parse(m));
            }
    }

    /** "Lvl 98" read as 198 / "Lvl 70" as 170 / lost: the level that fits the shown value wins. */
    @Test
    public void levelIsRepairedFromTheValue() {
        Item ring = Item.of("Templar Ring", 1480, 0);
        ring.rarity = "Legendary";
        ring.level = 198;
        ItemMath.refine(Slot.RING, ring);
        assertEquals(98, ring.level);
        assertEquals(1482, ring.flatDamage, 0);

        Item hat = Item.of("Wizard Hat", 0, 29170);
        hat.rarity = "Mythic";
        hat.level = 170;
        ItemMath.refine(Slot.HELMET, hat);
        assertEquals(70, hat.level);

        Item gloves = Item.of("Crystal Gloves", 4720, 0);
        gloves.rarity = "Mythic";
        gloves.level = 0;
        ItemMath.refine(Slot.GLOVES, gloves);
        assertTrue("level solved from the value: " + gloves.level, gloves.level > 0);
        assertEquals(4720, gloves.flatDamage, 0.006 * 4720);
    }

    /**
     * The game's UI behind the Pick One popup shows between the cards and past the right card ("72", "3") and can
     * end up in a stat line ("+77.79% Crit Damage3", 2026-11-13). Words outside the cards are left out.
     */
    @Test
    public void backgroundBetweenAndBesideTheCards() {
        List<PickParser.Box> boxes = new java.util.ArrayList<>(Fixtures.boxes("ba548a1d"));
        PickParser.Pick clean = PickParser.parse(boxes);
        assertNotNull(clean);
        PickParser.Box eq = null, fd = null, stat = null;
        for (PickParser.Box b : boxes) {
            String n = b.norm();
            if (n.contains("quipped")) eq = b;
            if (n.equals("found")) fd = b;
        }
        for (PickParser.Box b : boxes) if (b.cx() > (eq.cx() + fd.cx()) / 2 && b.text.matches("^[+-]\\d.*%.*") && stat == null) stat = b;
        int mid = (eq.cx() + fd.cx()) / 2, edge = fd.cx() + (int) (0.52 * (fd.cx() - eq.cx()));
        boxes.add(new PickParser.Box("72", mid - 10, stat.t, mid + 10, stat.b));
        boxes.add(new PickParser.Box("3", edge - 6, stat.t, edge + 6, stat.b));
        PickParser.Pick withJunk = PickParser.parse(boxes);
        assertNotNull(withJunk);
        assertFalse(withJunk.suspect);
        assertEquals(clean.left.describe(), withJunk.left.describe());
        assertEquals(clean.right.describe(), withJunk.right.describe());
    }

    /** The six SUSPECT reads of 2026-11-13 (cards still animating in), as they came out of the old repair. */
    @Test
    public void entryAnimationFrames() {
        String[][] cases = {
                {"damage4.74k+13.91%damage*12.90llifesteal", "damage4.74k+13.91%damage+12.90%lifesteal"},
                {"health9.63k-4.18%companioncooldown•11.68rangeddamage", "health9.63k-4.18%companioncooldown+11.68%rangeddamage"},
                {"health6.42k4.85%criticalchance+77.79%criticaldamage3", "health6.42k+4.85%criticalchance+77.79%criticaldamage"},
                {"health36.43k•15.48llifesteal+12.24%rangeddamage", "health36.43k+15.48%lifesteal+12.24%rangeddamage"},
                {"health36.64k*1.60%health*10.19lifesteal/:3", "health36.64k+1.60%health+10.19%lifesteal"},
                {"health36.86k+4.88%lhealthregen+3.82%health7:3", "health36.86k+4.88%healthregen+3.82%health"},
                {"health7.41k+26.13%doublehitchance•37.99lattackspeed", "health7.41k+26.13%doublehitchance+37.99%attackspeed"},
                // clean lines stay as they are
                {"health36.43k+15.48%lifesteal+12.24%rangeddamage", "health36.43k+15.48%lifesteal+12.24%rangeddamage"},
                {"damage1.48k+34.32%doublehitchance+24.50%attackspeed", "damage1.48k+34.32%doublehitchance+24.50%attackspeed"}};
        for (String[] c : cases) assertEquals(c[0], c[1], PickParser.fixPercents(c[0]));
    }
}
