package android.os;

/** Stands in for Android's class in the unit tests: a clock the tests move (AutoPickWaitTest). */
public final class SystemClock {
    public static volatile long now = 1_000_000;

    private SystemClock() { }

    public static long uptimeMillis() { return now; }

    public static long elapsedRealtime() { return now; }
}
