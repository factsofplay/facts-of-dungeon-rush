package com.factsofplay.dungeonrush.engine;

import static com.factsofplay.dungeonrush.engine.FrameGateTest.H;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.T;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.W;
import static com.factsofplay.dungeonrush.engine.FrameGateTest.fill;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.factsofplay.dungeonrush.engine.FrameGate.Act;
import com.factsofplay.dungeonrush.engine.FrameGate.Need;

import java.util.Random;

import org.junit.Test;

/** A co-op dungeon's room scrolls all the time (issue #37): not read on its way, whatever comes over it is. */
public class ScrollingSceneTest {
    final FrameGate g = new FrameGate();
    long t = 1000;

    /** A top bar with a title over a room, another part of it at every look. */
    static int[] scene(long t, int title) {
        int[] p = new int[W * H];
        for (int i = 0; i < 10; i++) fill(p, i * T + 8, 8, i * T + 40, 40, 0xE0E0E0);
        fill(p, 3 * T, T + 8, 7 * T, 2 * T - 8, 0x0F0F0F * (4 + title));
        Random r = new Random(t);
        for (int y = 2 * T; y < H; y += 32) for (int x = 0; x < W; x += 32) fill(p, x, y, x + 32, y + 32, 0x010101 * (70 + r.nextInt(150)));
        return p;
    }

    static int[] dimmed(int[] p) {
        for (int i = 0; i < p.length; i++) p[i] = p[i] >> 1 & 0x7F7F7F;
        return p;
    }

    Act look(int[] px) {
        g.size(W, H);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        return g.look(t, false, false);
    }

    /** Looks at the scrolling room for so long; how often it was read. */
    int scroll(long ms, Need found, int[] level) {
        int reads = 0;
        for (long end = t + ms; t < end; t += 200)
            if (look(scene(t, 1)) == Act.READ) {
                g.done(found, null, level);
                reads++;
            }
        return reads;
    }

    @Test
    public void theRoomIsReadAtTheSafetyPaceOnceKnown() {
        scroll(3000, Need.IDLE, null);
        int reads = scroll(30_000, Need.IDLE, null);
        assertTrue("reads in 30 s " + reads, reads >= 5 && reads <= 6);
        t += 200;
        // held, and no hurry: the next look at the usual pace
        if (look(scene(t, 1)) == Act.READ) g.done(Need.IDLE, null, null);
        t += 200;
        assertEquals(Act.WAIT, look(scene(t, 1)));
        assertEquals(FrameGate.SCROLLING, g.heldBack());
        assertFalse(g.moving());
        // no frame after it: the room stands, the held frame is read
        assertEquals(Act.READ, g.settled(t + 100));
    }

    @Test
    public void aSceneTheAppReadsOrWithALevelIsReadAsBefore() {
        scroll(3000, Need.SCREEN, null);
        assertTrue(scroll(10_000, Need.SCREEN, null) > 10);
        scroll(3000, Need.IDLE, new int[]{0, 0, 64, 64});
        assertTrue(scroll(10_000, Need.IDLE, new int[]{0, 0, 64, 64}) > 10);
    }

    /** What moves on is another scene when its bar is dimmed or has another title: read after MAX_WAIT_MS as before. */
    void readSoon(java.util.function.LongFunction<int[]> screen) {
        scroll(4000, Need.IDLE, null);
        while (look(scene(t, 1)) != Act.READ) t += 200;
        g.done(Need.IDLE, null, null);
        t += 200;
        assertEquals(Act.WAIT, look(scene(t, 1)));
        long from = t;
        Act a;
        do {
            t += 80;
            a = look(screen.apply(t));
        } while (a == Act.WAIT);
        assertEquals(Act.READ, a);
        assertTrue("read after " + (t - from) + " ms", t - from <= 600);
    }

    @Test
    public void aDimmedRoomIsRead() {
        readSoon(at -> dimmed(scene(at, 1)));
    }

    @Test
    public void anotherTitleIsRead() {
        readSoon(at -> scene(at, 9));
    }

    @Test
    public void aScreenThatStandsIsRead() {
        int[] still = scene(5, 1);
        readSoon(at -> still);
    }

    @Test
    public void theFightExpectedAfterTheListIsRead() {
        scroll(4000, Need.IDLE, null);
        t += 200;
        g.size(W, H);
        int[] px = scene(t, 1);
        for (int y = 0; y < H; y += FrameGate.rowStep()) g.row(y, px, y * W);
        g.look(t, false, true);
        assertNotEquals(FrameGate.SCROLLING, g.heldBack());
    }
}
