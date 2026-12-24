package study.bench;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import study.api.ConcurrentQueue;
import study.support.Impls;

/**
 * Producer-consumer task-queue workload: every thread enqueues a task and then
 * dequeues one (enqueue/dequeue pairs), with private busy-work in between to
 * set the contention level. See StackBenchmark for details.
 */
@BenchmarkMode({Mode.Throughput, Mode.SampleTime})
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class QueueBenchmark {
    private static final Integer ITEM = 42;
    private static final int PREFILL = 1024;

    @Param({"synchronized", "reentrantlock", "michael-scott", "michael-scott-backoff",
            "michael-scott-stamped", "jdk-clq"})
    public String impl;

    @Param({"high", "medium", "low"})
    public String contention;

    private ConcurrentQueue<Integer> queue;
    private int work;

    @Setup(Level.Trial)
    public void setup() {
        queue = Impls.newQueue(impl);
        work = Impls.contentionTokens(contention);
        for (int i = 0; i < PREFILL; i++) queue.enqueue(ITEM);
    }

    @Benchmark
    public Integer enqueueDequeue() {
        queue.enqueue(ITEM);
        Blackhole.consumeCPU(work);
        Integer v = queue.dequeue();
        Blackhole.consumeCPU(work);
        return v;
    }
}
