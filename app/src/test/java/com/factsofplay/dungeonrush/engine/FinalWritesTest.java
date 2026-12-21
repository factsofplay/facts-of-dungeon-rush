package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

/**
 * 1.1.16: when the service stops, a Pick One the worker or the OCR thread is handling at that moment is written too:
 * the last write is queued behind it on its thread (CaptureService.onDestroy).
 */
public class FinalWritesTest {
    @Test
    public void theLastWriteFollowsTheWorkInProgress() throws Exception {
        PendingWrites pending = new PendingWrites(StorageLayout.TEXTS);
        Map<String, String> disk = new LinkedHashMap<>();
        ExecutorService thread = Executors.newSingleThreadExecutor();
        CountDownLatch started = new CountDownLatch(1), stop = new CountDownLatch(1);
        try {
            // a Pick One being handled when the service stops: it keeps its history entry after the stop began
            thread.execute(() -> {
                started.countDown();
                try {
                    stop.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                pending.put("history", "[{\"slot\":\"WEAPON\"}]");
            });
            started.await();
            // onDestroy on its own thread: a write made right there misses the entry
            pending.flush(disk::putAll);
            assertNull(disk.get("history"));
            boolean[] closed = new boolean[1];
            FinalWrites.queue(thread, () -> closed[0] = true, () -> {
                try {
                    pending.flush(disk::putAll);
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
            });
            stop.countDown();
        } finally {
            thread.shutdown();
            assertTrue(thread.awaitTermination(10, TimeUnit.SECONDS));
        }
        assertEquals("[{\"slot\":\"WEAPON\"}]", disk.get("history"));
        assertTrue(pending.isEmpty());
    }

    /** The write runs even when the thread's last work fails (closing the OCR). */
    @Test
    public void theWriteRunsWhenTheWorkFails() {
        int[] writes = new int[1];
        try {
            FinalWrites.queue(Runnable::run, () -> { throw new IllegalStateException("close failed"); }, () -> writes[0]++);
        } catch (IllegalStateException expected) {
            assertEquals("close failed", expected.getMessage());
        }
        assertEquals(1, writes[0]);
    }
}
