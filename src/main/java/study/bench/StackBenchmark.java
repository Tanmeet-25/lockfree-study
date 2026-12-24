package study.bench;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import study.api.ConcurrentStack;
import study.support.Impls;

/**
 * Each benchmark operation is one push followed by one pop (the standard
 * "pairs" workload), so the stack size stays constant. Between operations a
 * thread does some private busy-work: none (high contention), a little
 * (medium) or a lot (low). The number of threads is set by the runner.
 *
 * Throughput mode reports pairs per microsecond; SampleTime mode reports the
 * latency distribution (used for the 99th percentile).
 */
@BenchmarkMode({Mode.Throughput, Mode.SampleTime})
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class StackBenchmark {
    private static final Integer ITEM = 42;
    private static final int PREFILL = 1024;

    @Param({"synchronized", "reentrantlock", "treiber", "treiber-backoff", "treiber-stamped"})
    public String impl;

    @Param({"high", "medium", "low"})
    public String contention;

    private ConcurrentStack<Integer> stack;
    private int work;

    @Setup(Level.Trial)
    public void setup() {
        stack = Impls.newStack(impl);
        work = Impls.contentionTokens(contention);
        for (int i = 0; i < PREFILL; i++) stack.push(ITEM);
    }

    @Benchmark
    public Integer pushPop() {
        stack.push(ITEM);
        Blackhole.consumeCPU(work);
        Integer v = stack.pop();
        Blackhole.consumeCPU(work);
        return v;
    }
}
