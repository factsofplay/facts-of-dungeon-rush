package com.factsofplay.dungeonrush.engine;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** CPU time per thread group for the log (issue #13). */
public class ThreadCpuTest {
    static String stat(int tid, String name, long utime, long stime) {
        return tid + " (" + name + ") S 1 2 3 0 -1 4194368 100 0 0 0 " + utime + " " + stime + " 0 0 20 0 30 0 5000";
    }

    @Test
    public void readsTheNameAndTheTimes() {
        assertEquals("ocr-read-1", ThreadCpu.name(stat(7, "ocr-read-1", 10, 5)));
        assertEquals(15, ThreadCpu.ticks(stat(7, "ocr-read-1", 10, 5)));
        assertEquals("a (b) c", ThreadCpu.name(stat(7, "a (b) c", 1, 2)));   // a name with brackets and spaces
        assertEquals(3, ThreadCpu.ticks(stat(7, "a (b) c", 1, 2)));
        assertEquals(-1, ThreadCpu.ticks("garbage"));
        assertEquals("ocr-read", ThreadCpu.group("ocr-read-12"));
        assertEquals("pool-thread", ThreadCpu.group("pool-3-thread-1"));
    }

    @Test
    public void groupsWhatWasSpentSinceTheLastBlock() {
        ThreadCpu c = new ThreadCpu();
        Map<Integer, String> s = new HashMap<>();
        s.put(1, stat(1, "ocr-read-1", 100, 0));
        s.put(2, stat(2, "ocr-read-2", 50, 0));
        s.put(3, stat(3, "pick-verdict", 10, 0));
        assertEquals("", c.since(s, 100, 5));         // the first call only notes where they stand
        s.put(1, stat(1, "ocr-read-1", 300, 20));
        s.put(2, stat(2, "ocr-read-2", 150, 0));
        s.put(3, stat(3, "pick-verdict", 60, 0));
        s.put(4, stat(4, "strategy-1", 5, 0));        // new since: all its time counts
        assertEquals("ocr-read 3.2 s, pick-verdict 0.5 s, strategy 0.1 s", c.since(s, 100, 5));
        assertEquals("", c.since(s, 100, 5));         // nothing spent since
    }
}
