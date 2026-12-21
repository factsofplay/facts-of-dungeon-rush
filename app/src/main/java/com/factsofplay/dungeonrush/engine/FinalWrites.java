package com.factsofplay.dungeonrush.engine;

import java.util.concurrent.Executor;

/**
 * The service's last write of a thread (CaptureService.onDestroy): queued on that thread behind the work it is still
 * doing, so what a Pick One handled at the moment of stopping keeps is written too. A write made on the stopping
 * thread itself, before that work ends, would miss it.
 */
public final class FinalWrites {
    private FinalWrites() {}

    /** Queues work and then write on the thread; write runs even when work fails. */
    public static void queue(Executor thread, Runnable work, Runnable write) {
        thread.execute(() -> {
            try {
                work.run();
            } finally {
                write.run();
            }
        });
    }
}
