package study.support;

import java.util.concurrent.locks.LockSupport;

/**
 * Fault injection for the delayed-thread experiment.
 *
 * Every data structure calls {@link #point()} in the middle of each operation:
 * inside the critical section for lock-based versions, and between reading the
 * shared pointer and the CAS for lock-free versions. When the JVM is started
 * with -Dstudy.stall=true, a chosen "victim" thread can be told to sleep at
 * that point. In normal benchmark runs ENABLED is false, a compile-time
 * constant, so the JIT removes the call completely and it costs nothing.
 */
public final class Stall {
    public static final boolean ENABLED = Boolean.getBoolean("study.stall");

    private static volatile Thread victim;
    private static volatile boolean armed;
    private static volatile long stallNanos;

    private Stall() {}

    public static void point() {
        if (ENABLED) {
            maybeStall();
        }
    }

    private static void maybeStall() {
        if (armed && Thread.currentThread() == victim) {
            armed = false;
            long end = System.nanoTime() + stallNanos;
            long left;
            while ((left = end - System.nanoTime()) > 0) {
                LockSupport.parkNanos(left);
            }
        }
    }

    /** The victim's next operation will pause for {@code nanos} at its stall point. */
    public static void arm(Thread t, long nanos) {
        victim = t;
        stallNanos = nanos;
        armed = true;
    }

    public static void disarm() {
        armed = false;
        victim = null;
    }
}
