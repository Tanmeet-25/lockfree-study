package study.bench;

import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Measures how long one Blackhole.consumeCPU(tokens) call takes on this machine,
 * so the medium (50 tokens) and low (500 tokens) contention levels can be
 * reported in nanoseconds and reproduced on other hardware.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
public class ConsumeCpuCalibration {
    @Param({"50", "500"})
    public int tokens;

    @Benchmark
    public void consumeCpu() {
        Blackhole.consumeCPU(tokens);
    }
}
