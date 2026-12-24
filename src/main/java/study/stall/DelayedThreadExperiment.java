package study.stall;

import java.io.PrintWriter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import study.support.Impls;
import study.support.Impls.Container;
import study.support.Impls.Impl;
import study.support.Stall;

/**
 * Delayed-thread experiment: what happens to everyone else when one thread
 * is paused in the middle of an operation (as when the OS deschedules it or
 * a page fault hits)?
 *
 * W worker threads run put/take pairs as fast as possible. One extra
 * "victim" thread does the same, but every PERIOD it is paused for STALL
 * in the middle of an operation: while holding the lock (lock-based) or
 * between its read and its CAS (lock-free). Each implementation is run
 * twice: without pauses (baseline) and with pauses.
 *
 * Garbage-collection activity is recorded too: in a linked queue, a paused
 * thread that still references an old node keeps every newer node reachable,
 * which can cause long GC pauses even for lock-free designs.
 *
 * Must be run with -Dstudy.stall=true (RunAll does this automatically).
 *
 * Usage: java -Dstudy.stall=true -cp target/benchmarks.jar study.stall.DelayedThreadExperiment
 *            [--workers=N] [--duration=ms] [--stall=ms] [--period=ms] [--out=file.csv]
 *            [--only=queue/michael-scott]
 * RunAll starts one fresh JVM per implementation so that garbage left by one
 * implementation cannot affect the next.
 */
public final class DelayedThreadExperiment {

    public static void main(String[] args) throws Exception {
        if (!Stall.ENABLED) {
            System.err.println("Run with -Dstudy.stall=true");
            System.exit(2);
        }
        int cores = Runtime.getRuntime().availableProcessors();
        int workers = Math.max(1, Math.min(cores, 8) - 1);
        long durationMs = 3000, stallMs = 50, periodMs = 100;
        Path out = Path.of("results/delayed_thread.csv");
        String only = null;
        int repeat = 1;
        for (String a : args) {
            String v = a.substring(a.indexOf('=') + 1);
            if (a.startsWith("--workers=")) workers = Integer.parseInt(v);
            else if (a.startsWith("--duration=")) durationMs = Long.parseLong(v);
            else if (a.startsWith("--stall=")) stallMs = Long.parseLong(v);
            else if (a.startsWith("--period=")) periodMs = Long.parseLong(v);
            else if (a.startsWith("--out=")) out = Path.of(v);
            else if (a.startsWith("--only=")) only = v; // e.g. queue/michael-scott
            else if (a.startsWith("--repeat=")) repeat = Integer.parseInt(v);
            else throw new IllegalArgumentException("Unknown option " + a);
        }
        if (out.toAbsolutePath().getParent() != null) Files.createDirectories(out.toAbsolutePath().getParent());

        System.out.printf("Delayed-thread experiment: %d workers + 1 victim, %d ms per run, "
                + "victim paused %d ms every %d ms%n", workers, durationMs, stallMs, periodMs);
        System.out.printf("%-6s %-24s %-12s %12s %13s %11s %12s%n",
                "kind", "implementation", "scenario", "pairs/s", "max lat (ms)", "pairs >1ms", "GC time (ms)");
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
            w.println("repeat,structure,implementation,lock_free,scenario,workers,duration_ms,stall_ms,period_ms,"
                    + "worker_pairs_per_sec,max_latency_ms,pairs_over_1ms,gc_count,gc_time_ms");
            for (Impl impl : Impls.all()) {
                if (!impl.faultInjectable()) continue;
                if (only != null && !only.equals(impl.kind().name().toLowerCase() + "/" + impl.name())) continue;
                // Short warm-up so the JIT has compiled the code before measuring.
                runOnce(impl, workers, 500, stallMs, periodMs, false, true);
                // workers-only: the same workers with no victim thread at all (a stricter baseline)
                for (String scenario : new String[] {"workers-only", "baseline", "delayed"}) {
                    boolean stalled = scenario.equals("delayed");
                    boolean withVictim = !scenario.equals("workers-only");
                    Result r = runOnce(impl, workers, durationMs, stallMs, periodMs, stalled, withVictim);
                    w.printf("%d,%s,%s,%s,%s,%d,%d,%d,%d,%.0f,%.3f,%d,%d,%d%n", repeat, impl.kind().name().toLowerCase(),
                            impl.name(), impl.lockFree(), scenario, workers, durationMs, stallMs, periodMs,
                            r.pairsPerSec, r.maxLatencyMs, r.slowPairs, r.gcCount, r.gcTimeMs);
                    System.out.printf("%-6s %-24s %-12s %12.0f %13.3f %11d %12d%n", impl.kind().name().toLowerCase(),
                            impl.name(), scenario, r.pairsPerSec, r.maxLatencyMs, r.slowPairs, r.gcTimeMs);
                }
            }
        }
    }

    record Result(double pairsPerSec, double maxLatencyMs, long slowPairs, long gcCount, long gcTimeMs) {}

    private static long[] gcTotals() {
        long count = 0, time = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
            count += Math.max(0, b.getCollectionCount());
            time += Math.max(0, b.getCollectionTime());
        }
        return new long[] {count, time};
    }

    static final class WorkerStats {
        long pairs;
        long maxNanos;
        long slow;
    }

    static Result runOnce(Impl impl, int workers, long durationMs, long stallMs, long periodMs,
                          boolean stalled, boolean withVictim) throws Exception {
        Container c = impl.factory().get();
        for (int i = 0; i < 1024; i++) c.put(i);
        CountDownLatch start = new CountDownLatch(1);
        long[] deadline = new long[1];
        List<WorkerStats> stats = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();
        final long oneMs = TimeUnit.MILLISECONDS.toNanos(1);

        for (int i = 0; i < workers; i++) {
            WorkerStats s = new WorkerStats();
            stats.add(s);
            Thread t = new Thread(() -> {
                await(start);
                long end = deadline[0];
                long pairs = 0, max = 0, slow = 0;
                long now = System.nanoTime();
                while (now < end) {
                    c.put(1);
                    c.take();
                    long after = System.nanoTime();
                    long lat = after - now;
                    if (lat > max) max = lat;
                    if (lat > oneMs) slow++;
                    pairs++;
                    now = after;
                }
                s.pairs = pairs; s.maxNanos = max; s.slow = slow;
            }, "worker-" + i);
            threads.add(t);
        }
        Thread victim = new Thread(() -> {
            await(start);
            long end = deadline[0];
            long nextStall = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(periodMs);
            while (System.nanoTime() < end) {
                if (stalled && System.nanoTime() >= nextStall) {
                    Stall.arm(Thread.currentThread(), TimeUnit.MILLISECONDS.toNanos(stallMs));
                    nextStall += TimeUnit.MILLISECONDS.toNanos(periodMs);
                }
                c.put(2);
                c.take();
            }
            Stall.disarm();
        }, "victim");
        if (withVictim) threads.add(victim);
        System.gc();
        long[] gc0 = gcTotals();
        for (Thread t : threads) t.start();
        deadline[0] = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(durationMs);
        start.countDown();
        for (Thread t : threads) t.join();
        long[] gc1 = gcTotals();

        long pairs = 0, max = 0, slow = 0;
        for (WorkerStats s : stats) { pairs += s.pairs; max = Math.max(max, s.maxNanos); slow += s.slow; }
        return new Result(pairs / (durationMs / 1000.0), max / 1e6, slow, gc1[0] - gc0[0], gc1[1] - gc0[1]);
    }

    private static void await(CountDownLatch l) {
        try { l.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
