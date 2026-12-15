package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * An Epic cloak shows its main stat as two lines (Damage %, Health %) and two sub stats: four percent lines. The plausibility
 * check took four as a merged frame, and without the pixel font reading behind it the Cloaks screen read nothing.
 * The boxes are a frame from a phone report (14.12.2026, 1272 x 2772 screen).
 */
public class EpicCloakTest {

    static List<PickParser.Box> boxes(String... rows) {
        List<PickParser.Box> out = new ArrayList<>();
        for (String r : rows) {
            int at = r.lastIndexOf('@');
            String[] n = r.substring(at + 1).split(",");
            out.add(new PickParser.Box(r.substring(0, at), Integer.parseInt(n[0]), Integer.parseInt(n[1]),
                    Integer.parseInt(n[2]), Integer.parseInt(n[3])));
        }
        return out;
    }

    static final List<PickParser.Box> DRUID_CLOAK = boxes(
            "mloqr@127,174,232,208", "Overkill@459,192,623,230", "Stage@637,194,751,231", "85@775,195,820,232",
            "162@1156,192,1262,239", "X28.78T@149,214,308,243", "Cloaks@527,542,748,596", "598@638,713,731,754",
            "Equipped@155,982,287,1009", "Lvl@155,1039,223,1070", "26@236,1039,280,1070", "x@961,1250,1048,1314",
            "Druid@479,1271,618,1313", "Cloak@648,1271,787,1313", "[Epic]@235,1324,354,1370",
            "+30.0%@438,1379,619,1421", "Damage@644,1384,836,1426", "+30.0%@437,1442,622,1481",
            "Health@648,1442,793,1481", "+66.91%@441,1512,601,1549", "Critical@642,1515,782,1552",
            "Damage@804,1517,953,1555", "Lvl@224,1560,293,1591", "26@306,1560,351,1591", "+3.45%@437,1572,588,1606",
            "Block@610,1574,718,1607", "Chance@731,1575,883,1609", "189@1187,1606,1245,1637",
            "Unequip@298,1796,518,1853", "Upgrade@754,1802,984,1851", "41/59@575,2009,691,2037",
            "20@144,2026,195,2061", "Summon@485,2118,714,2160", "x1@721,2124,786,2162", "X1@899,2152,935,2190",
            "1@1185,2163,1213,2194", "20@655,2185,705,2236", "1435@616,2391,734,2429");

    @Test
    public void epicCloakWithTwoSubStatsIsRead() {
        DetailParser.Detail d = DetailParser.parse(DRUID_CLOAK);
        assertNotNull(DetailParser.lastFailure, d);
        assertEquals(4, d.item.pct.size());
        assertEquals(30.0, d.item.pct.get(Item.DAMAGE), 1e-9);
        assertEquals(30.0, d.item.pct.get(Item.HEALTH), 1e-9);
        assertEquals(66.91, d.item.pct.get(Item.CRIT_DAMAGE), 1e-9);
        assertEquals(3.45, d.item.pct.get(Item.BLOCK), 1e-9);
    }

    @Test
    public void fourPercentLinesBesideOneFlatStatAreStillTooMany() {
        Item it = new Item();
        it.name = "Sacred Sword";
        it.rarity = "Epic";
        it.flatDamage = 9135;
        it.pct.put(Item.DAMAGE, 10.0);
        it.pct.put(Item.HEALTH, 10.0);
        it.pct.put(Item.CRIT_DAMAGE, 50.0);
        it.pct.put(Item.BLOCK, 3.0);
        assertEquals("too many stats", PickParser.implausible(it));
    }

    @Test
    public void aCloakWithTwoMainAndTwoSubLinesIsPlausible() {
        Item it = new Item();
        it.name = "Druid Cloak";
        it.rarity = "Epic";
        it.pct.put(Item.DAMAGE, 30.0);
        it.pct.put(Item.HEALTH, 30.0);
        it.pct.put(Item.CRIT_DAMAGE, 66.91);
        it.pct.put(Item.BLOCK, 3.45);
        assertNull(PickParser.implausible(it));
    }
}
