package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * 2026-11-27, clan war: an opponent's Druid Cloak (Epic Lvl 30, +31.6% Damage / Health) was not read: the clan list
 * behind the popup ("Mi..." on the left, "...ts" of "Points" on the right edge) shares the rows, and "+31.6% Health"
 * became "+31.6% Health ts". The boxes as the phone logged them.
 */
public class ClanWarCloakTest {
    @Test
    public void cloakOverTheClanList() {
        Object[][] d = {{"Mi", 102, 1328, 150, 1375}, {"Mi", 102, 1458, 150, 1505}, {"Mi", 103, 1588, 150, 1635},
                {"(Epic]", 237, 1326, 350, 1365}, {"Lvl", 230, 1560, 290, 1600}, {"30", 306, 1560, 350, 1600},
                {"Druid", 481, 1271, 630, 1325}, {"Cloak", 644, 1271, 795, 1325}, {"+31.6%", 437, 1375, 610, 1425},
                {"Damage", 632, 1381, 815, 1430}, {"+31.6%", 439, 1444, 610, 1494}, {"Health", 633, 1444, 790, 1494},
                {"+11.42%", 438, 1511, 600, 1550}, {"Ranged", 625, 1514, 770, 1555}, {"Damage", 790, 1516, 950, 1555},
                {"-2.24%", 439, 1574, 600, 1613}, {"Companion", 611, 1574, 840, 1613}, {"Cooldown", 438, 1631, 640, 1670},
                {"ts", 1125, 1328, 1170, 1375}, {"ts", 1125, 1458, 1170, 1505}, {"ts", 1125, 1588, 1170, 1635}};
        List<PickParser.Box> bx = new ArrayList<>();
        for (Object[] o : d) bx.add(new PickParser.Box((String) o[0], (Integer) o[1], (Integer) o[2], (Integer) o[3], (Integer) o[4]));
        OtherItemParser.OtherItem it = OtherItemParser.parse(bx);
        assertNotNull(OtherItemParser.lastFailure, it);
        assertEquals("Druid Cloak", it.name);
        assertEquals(31.6, it.capePct, 1e-9);
    }

    /** Another opponent's Holy Cloak (Mythic Lvl 46, +95.0%), same clan list behind it. */
    @Test
    public void holyCloak() {
        Object[][] d = {{"Mi", 103, 1328, 150, 1375}, {"Mi", 103, 1458, 150, 1505}, {"Mi", 103, 1588, 150, 1635}, {"Mi", 103, 1718, 150, 1765},
                {"[Mythic]", 213, 1325, 350, 1365}, {"Lvl", 237, 1552, 297, 1592}, {"46", 307, 1552, 350, 1592},
                {"Holy", 494, 1269, 615, 1323}, {"Cloak", 628, 1268, 780, 1323}, {"+95.0%", 438, 1377, 625, 1427},
                {"Damage", 644, 1383, 830, 1432}, {"+95.0%", 439, 1444, 625, 1494}, {"Health", 647, 1444, 805, 1494},
                {"+13.98%", 437, 1510, 605, 1550}, {"Damage", 631, 1516, 790, 1555}, {"+8.56", 439, 1566, 570, 1605},
                {"Ranged", 612, 1568, 760, 1608}, {"Damage", 778, 1571, 935, 1610},
                {"ts", 1125, 1328, 1170, 1375}, {"ts", 1125, 1458, 1170, 1505}, {"ts", 1125, 1588, 1170, 1635}, {"ts", 1125, 1718, 1170, 1765}};
        List<PickParser.Box> bx = new ArrayList<>();
        for (Object[] o : d) bx.add(new PickParser.Box((String) o[0], (Integer) o[1], (Integer) o[2], (Integer) o[3], (Integer) o[4]));
        OtherItemParser.OtherItem it = OtherItemParser.parse(bx);
        assertNotNull(OtherItemParser.lastFailure, it);
        assertEquals("Holy Cloak", it.name);
        assertEquals(95.0, it.capePct, 1e-9);
    }
}
