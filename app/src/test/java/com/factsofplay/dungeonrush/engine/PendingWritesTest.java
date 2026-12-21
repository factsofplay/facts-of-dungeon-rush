package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/** 1.1.16: the large texts a Pick One changes wait in memory and are written together (Store.flush). */
public class PendingWritesTest {
    @Test
    public void theNewestValueWaitsUntilWritten() {
        PendingWrites p = new PendingWrites(StorageLayout.TEXTS);
        assertTrue(p.isEmpty());
        assertNull(p.get("log"));
        p.put("fights", "a");
        p.put("fights", "b");
        AtomicInteger made = new AtomicInteger();
        p.put("log", () -> "text " + made.incrementAndGet());
        assertEquals("b", p.get("fights"));
        assertEquals(0, made.get());   // made when read or written, not when put
        assertEquals("text 1", p.get("log"));
        PendingWrites.Batch b = p.take();
        assertEquals("{fights=b, log=text 2}", b.text.toString());
        // still there for readers until the batch is written
        assertTrue(p.has("fights"));
        p.written(b);
        assertTrue(p.isEmpty());
    }

    /** A value that changed after the batch was taken still waits: the next write takes it. */
    @Test
    public void aNewerValueOutlivesTheBatch() {
        PendingWrites p = new PendingWrites(StorageLayout.TEXTS);
        p.put("history", "[1]");
        p.put("log", "x");
        PendingWrites.Batch b = p.take();
        p.put("history", "[2,1]");
        p.written(b);
        assertFalse(p.has("log"));
        assertEquals("[2,1]", p.get("history"));
        p.remove("history");
        assertTrue(p.isEmpty());
        assertTrue(p.take().text.isEmpty());
    }

    /**
     * The build and the last Pick One are written at once (a killed process skips every later write: the issue #34
     * report has 11 kills for a package update and 3 by the system), so they may not wait.
     */
    @Test
    public void theBuildAndTheLastPickDoNotWait() {
        assertFalse(StorageLayout.TEXTS.contains("build_v1"));
        assertFalse(StorageLayout.TEXTS.contains("lastPick"));
        PendingWrites p = new PendingWrites(StorageLayout.TEXTS);
        for (String key : new String[]{"build_v1", "lastPick", "opponents"}) {
            try {
                p.put(key, "{}");
                fail(key + " waited");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().startsWith(key));
            }
        }
        assertTrue(p.isEmpty());
    }

    /** flush writes everything that waits once; a failed write keeps it waiting for the next flush. */
    @Test
    public void flushWritesOnceAndKeepsWhatFailed() throws IOException {
        PendingWrites p = new PendingWrites(StorageLayout.TEXTS);
        Map<String, String> disk = new LinkedHashMap<>();
        assertEquals(0, p.flush(disk::putAll));
        p.put("log", "a");
        p.put("history", "[]");
        try {
            p.flush(t -> { throw new IOException("disk full"); });
            fail();
        } catch (IOException expected) {
            assertEquals("disk full", expected.getMessage());
        }
        assertTrue(p.has("log"));
        assertEquals(2, p.flush(disk::putAll));
        assertEquals("{log=a, history=[]}", disk.toString());
        assertTrue(p.isEmpty());
        assertEquals(0, p.flush(t -> fail("nothing waits")));
    }
}
