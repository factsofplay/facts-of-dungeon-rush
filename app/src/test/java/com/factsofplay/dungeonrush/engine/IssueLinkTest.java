package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.*;

import org.junit.Test;

/** The GitHub issue link and the photo sizes of the bug report. */
public class IssueLinkTest {
    @Test
    public void formFieldsAreFilledAndEncoded() {
        String u = IssueLink.url("1.0.0 (244)", "2.3.1 (60)", "samsung SM-S918B, Android 14 (API 34)");
        assertEquals("https://github.com/factsofplay/facts-of-dungeon-rush/issues/new?template=bug_report.yml"
                + "&app-version=1.0.0%20%28244%29&game-version=2.3.1%20%2860%29"
                + "&device=samsung%20SM-S918B%2C%20Android%2014%20%28API%2034%29", u);
    }

    @Test
    public void emptyValuesAreLeftOutAndLongOnesCut() {
        String u = IssueLink.url("1.0.0", "", null);
        assertTrue(u, u.endsWith("&app-version=1.0.0"));
        assertFalse(u.contains("game-version") || u.contains("device"));
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 500; i++) longName.append('ş');
        String l = IssueLink.url("1", "1", longName.toString());
        assertEquals(IssueLink.MAX_VALUE * 6, l.length() - l.indexOf("&device=") - "&device=".length());   // %C5%9F each
        assertTrue(l.length() < 1000);
        assertEquals("a%26b%3Dc%2B%2F~_.-", IssueLink.encode("a&b=c+/~_.-"));
    }

    @Test
    public void photoSizes() {
        assertArrayEquals(new int[]{1080, 1920}, PhotoScale.target(1080, 1920, 1920));
        assertArrayEquals(new int[]{1920, 1440}, PhotoScale.target(4000, 3000, 1920));
        assertArrayEquals(new int[]{886, 1920}, PhotoScale.target(1440, 3120, 1920));
        assertArrayEquals(new int[]{1, 1920}, PhotoScale.target(10, 40000, 1920));
        assertArrayEquals(new int[]{0, 5}, PhotoScale.target(0, 5, 1920));
        assertEquals(2, PhotoScale.sampleSize(4000, 3000, 1920));   // decoded 2000 x 1500, then scaled to 1920
        assertEquals(1, PhotoScale.sampleSize(1440, 3120, 1920));
        assertEquals(4, PhotoScale.sampleSize(8000, 6000, 1920));
        assertEquals(1, PhotoScale.sampleSize(800, 600, 1920));
    }
}
