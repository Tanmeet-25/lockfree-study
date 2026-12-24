package study.support;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Randomised exponential backoff used after a failed CAS.
 *
 * After the k-th consecutive failure a thread spins for a random number of
 * iterations drawn uniformly from [1, min(BASE * 2^k, MAX)].
 * Randomness ("jitter") stops competing threads from retrying in lock-step.
 */
public final class Backoff {
    public static final int BASE = 16;
    public static final int MAX = 1024;

    private Backoff() {}

    /** Spins for a random time below {@code limit} and returns the next, doubled limit. */
    public static int pause(int limit) {
        int spins = 1 + ThreadLocalRandom.current().nextInt(limit);
        for (int i = 0; i < spins; i++) {
            Thread.onSpinWait();
        }
        return Math.min(limit << 1, MAX);
    }
}
