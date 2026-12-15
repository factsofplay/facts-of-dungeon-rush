package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.After;
import org.junit.Test;

/** Stat and slot names as the game writes them, the shown language's helpers, the screen scale, frame statistics. */
public class LabelsAndLanguageTest {
    @After
    public void reset() {
        T.setLang(T.EN);
        Ui.screen(0, 0);
    }

    @Test
    public void everyStatAndSlotHasItsOwnName() {
        Set<String> seen = new HashSet<>();
        for (String[] l : StatReader.LABELS) {
            String n = Labels.tr(l[1]);
            assertFalse(l[1], n.equals(l[1]));
            assertTrue("two stats named " + n, seen.add(n));
        }
        assertEquals("Crit Dmg Taken", Labels.tr(Item.CRIT_TAKEN));
        assertEquals("Ranged Defence", Labels.tr(Item.RANGED_DEF));
        assertEquals("somethingNew", Labels.tr("somethingNew"));
        Set<String> slots = new HashSet<>();
        for (Slot s : Slot.values()) assertTrue(s.name(), slots.add(Labels.slotName(s)));
        assertEquals("Backpack", Labels.slotName(Slot.OFFHAND));
        assertEquals("Cape", Labels.slotName(Slot.CLOAK));
    }

    @Test
    public void shownLanguageHelpers() {
        T.setLang(T.TR);
        assertEquals("tr", T.locale().getLanguage());
        assertFalse(T.rtl());
        // Turkish upper case: dotted i
        assertEquals("İKİ", T.upper("iki"));
        assertEquals(null, T.upper(null));
        assertEquals("%39", T.pct(0.39));
        assertEquals("%12.5", T.pct1(0.125));
        assertEquals("+%5.0", T.spct1(0.05));
        assertEquals(T.in(T.TR, "btn.start"), T.t("btn.start"));
        assertEquals("START", T.en("btn.start"));
        T.setLang(T.AR);
        assertTrue(T.rtl());
        // an unknown key shows as itself
        assertEquals("no.such.key", T.t("no.such.key"));
    }

    @Test
    public void messageArgumentsRenderInTheMessagesLanguage() {
        T.Msg m = T.m("plan.short", T.sp(0.05), "x", 3);
        assertEquals("STRATEGY: now +5%, x in ~3 Pick Ones", m.toString());
        assertEquals("STRATEJİ: şimdi +%5, x ~3 Pick One'da", m.in(T.TR));
        assertEquals("39%", T.p(0.39).toString());
        assertEquals("−2.3%", T.sp1(-0.023).toString());
        // an argument the text does not have is left out
        assertEquals("START", T.in(T.EN, "btn.start", 1, 2));
    }

    @Test
    public void screenScale() {
        // without the frame's size the width stands for a reference-shaped screen
        assertEquals(0, Ui.screenH());
        assertEquals(1.0, Ui.k(1182), 1e-9);
        assertEquals(2.0, Ui.k(2364), 1e-9);
        // a tablet: the UI follows the height, so the same width scales less
        Ui.screen(1600, 2560);
        assertEquals(2560, Ui.screenH());
        assertEquals(2560 / Ui.REF_H * Ui.REF_UNITS_W / 1182.0, Ui.k(1600), 1e-9);
        assertEquals(800, Ui.x(0.5, 1600), 1e-3);
    }

    @Test
    public void frameStatisticsLine() {
        FrameDiff d = new FrameDiff();
        int[] a = d.buffer(64, 64);
        java.util.Arrays.fill(a, 0);
        d.offer(64, 64, null);
        int[] b = d.buffer(64, 64);
        java.util.Arrays.fill(b, 0xffffff);
        assertEquals(1.0, d.offer(64, 64, null), 1e-9);
        assertEquals(FrameDiff.BUCKETS.length - 1, FrameDiff.bucket(150));
        assertEquals("1 frame pairs: 0 identical, 1 changed only away from text; changed tiles <1% 0, 1-5% 0, 5-25% 0, 25-50% 0,"
                + " >=50% 1; text boxes on changed tiles <1% 1, 1-5% 0, 5-25% 0, 25-50% 0, >=50% 0", d.describe());
    }
}
