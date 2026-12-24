package study;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.ChainedOptionsBuilder;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import org.openjdk.jmh.runner.options.TimeValue;
import study.aba.AbaDemo;
import study.support.Impls;
import study.support.Impls.Impl;

/**
 * Runs the whole study and writes everything into the results/ folder.
 *
 *   java -jar target/benchmarks.jar            full run (about 1 hour)
 *   java -jar target/benchmarks.jar --quick    short test run (about 5-10 minutes)
 *
 * Options:
 *   --threads=1,2,4,8,16,32   thread counts for the JMH benchmarks
 *   --forks=1                 JMH forks (5 is recommended for the paper)
 *   --iterations=5            JMH measurement iterations of 1 s each (10 recommended)
 *   --repeats=1               repetitions of the delayed-thread experiment (10 recommended)
 *   --skip=aba,calibration,jmh,delayed   skip some steps
 *
 * Correctness is checked separately with jcstress and Lincheck
 * (see the jcstress-tests and lincheck-tests folders).
 *   --only=stack | --only=queue     benchmark only one kind of structure
 *   --out=results             output folder
 */
public final class RunAll {

    public static void main(String[] args) throws Exception {
        boolean quick = false;
        List<Integer> threads = null;
        int forks = 1;
        int iterations = -1;
        int repeats = 1;
        Set<String> skip = Set.of();
        String only = null;
        Path out = Path.of("results");
        for (String a : args) {
            String v = a.substring(a.indexOf('=') + 1);
            if (a.equals("--quick")) quick = true;
            else if (a.startsWith("--threads=")) threads = Arrays.stream(v.split(",")).map(String::trim).map(Integer::parseInt).toList();
            else if (a.startsWith("--forks=")) forks = Integer.parseInt(v);
            else if (a.startsWith("--iterations=")) iterations = Integer.parseInt(v);
            else if (a.startsWith("--repeats=")) repeats = Integer.parseInt(v);
            else if (a.startsWith("--skip=")) skip = Set.of(v.split(","));
            else if (a.startsWith("--only=")) only = v;
            else if (a.startsWith("--out=")) out = Path.of(v);
            else if (a.equals("--help") || a.equals("-h")) { printHelp(); return; }
            else { System.err.println("Unknown option: " + a); printHelp(); System.exit(2); }
        }
        if (threads == null) threads = quick ? List.of(1, 2, 4) : List.of(1, 2, 4, 8, 16, 32);
        Files.createDirectories(out);

        int warmIt = quick ? 1 : 3, warmMs = quick ? 500 : 1000;
        int measIt = iterations > 0 ? iterations : (quick ? 2 : 5), measMs = quick ? 500 : 1000;
        int configs = (only == null ? 33 : only.equals("stack") ? 15 : 18);
        // Two benchmark modes (throughput + latency), each with warm-up + measurement, plus JVM start-up.
        double secPerConfig = forks * (2.0 * (warmIt * warmMs + measIt * measMs) / 1000.0 + 1.5);
        double jmhMinutes = configs * threads.size() * secPerConfig / 60.0;

        System.out.println("==============================================================");
        System.out.println(" Lock-free vs lock-based concurrent data structures - full study");
        System.out.println("==============================================================");
        System.out.println(" Mode:          " + (quick ? "QUICK (for testing only, do not use these numbers in the paper)" : "FULL"));
        System.out.println(" Thread counts: " + threads);
        System.out.println(" Output folder: " + out.toAbsolutePath());
        if (!skip.contains("jmh")) System.out.printf(" Estimated benchmark time: about %.0f minutes%n", jmhMinutes);
        System.out.println(" Keep the laptop plugged in, close other programs, and do not use it while this runs.");
        System.out.println();

        writeEnvironment(out.resolve("environment.txt"), threads, forks, measIt, repeats, quick);

        if (!skip.contains("aba")) {
            step("1/3 ABA demonstration");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            PrintStream old = System.out;
            System.setOut(new PrintStream(buf, true, StandardCharsets.UTF_8));
            try { AbaDemo.main(new String[0]); } finally { System.setOut(old); }
            String text = buf.toString(StandardCharsets.UTF_8);
            System.out.print(text);
            Files.writeString(out.resolve("aba_demo.txt"), text);
        }
        if (!skip.contains("calibration")) {
            step("Calibration: duration of one consumeCPU call");
            new Runner(new OptionsBuilder()
                    .include("study\\.bench\\.ConsumeCpuCalibration\\..*")
                    .threads(1).forks(Math.max(1, forks))
                    .warmupIterations(warmIt).warmupTime(TimeValue.milliseconds(warmMs))
                    .measurementIterations(measIt).measurementTime(TimeValue.milliseconds(measMs))
                    .resultFormat(ResultFormatType.JSON)
                    .result(out.resolve("consumecpu_calibration.json").toString())
                    .build()).run();
        }
        if (!skip.contains("jmh")) {
            step("2/3 Performance benchmarks (JMH)");
            Path jmhDir = Files.createDirectories(out.resolve("jmh"));
            String include = only == null ? "study\\.bench\\.(Stack|Queue)Benchmark\\..*"
                    : only.equals("stack") ? "study\\.bench\\.StackBenchmark\\..*" : "study\\.bench\\.QueueBenchmark\\..*";
            for (int t : threads) {
                System.out.println();
                System.out.println(">>> Benchmarks with " + t + " thread(s)  [" + LocalDateTime.now().withNano(0) + "]");
                ChainedOptionsBuilder b = new OptionsBuilder()
                        .include(include)
                        .threads(t)
                        .forks(forks)
                        .warmupIterations(warmIt).warmupTime(TimeValue.milliseconds(warmMs))
                        .measurementIterations(measIt).measurementTime(TimeValue.milliseconds(measMs))
                        .jvmArgsAppend("-Xms2g", "-Xmx2g")
                        .shouldFailOnError(true)
                        .resultFormat(ResultFormatType.JSON)
                        .result(jmhDir.resolve("threads-" + t + (only == null ? "" : "-" + only) + ".json").toString());
                new Runner(b.build()).run();
            }
        }
        if (!skip.contains("delayed")) {
            step("3/3 Delayed-thread experiment");
            runDelayed(out, quick, repeats);
        }
        System.out.println();
        System.out.println("All done. Results are in " + out.toAbsolutePath());
        System.out.println("Next: python analysis/analyze.py " + out);
    }

    private static void runDelayed(Path out, boolean quick, int repeats) throws Exception {
        Path dir = Files.createDirectories(out.resolve("delayed"));
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String cp = System.getProperty("java.class.path");
        List<String> merged = new ArrayList<>();
        for (int rep = 1; rep <= repeats; rep++) {
            System.out.println(">>> Delayed-thread experiment, repetition " + rep + " of " + repeats);
            for (Impl impl : Impls.all()) {
                if (!impl.faultInjectable()) continue;
                String id = impl.kind().name().toLowerCase() + "/" + impl.name();
                Path f = dir.resolve(id.replace('/', '-') + "-rep" + rep + ".csv");
                List<String> cmd = List.of(java, "-Xms1g", "-Xmx1g", "-Dstudy.stall=true", "-cp", cp,
                        "study.stall.DelayedThreadExperiment", "--only=" + id, "--out=" + f,
                        "--duration=" + (quick ? 1000 : 3000), "--repeat=" + rep);
                int code = new ProcessBuilder(cmd).inheritIO().start().waitFor();
                if (code != 0) throw new IllegalStateException("Delayed-thread run failed for " + id);
                List<String> lines = Files.readAllLines(f);
                if (merged.isEmpty()) merged.add(lines.get(0));
                merged.addAll(lines.subList(1, lines.size()));
            }
        }
        Files.write(out.resolve("delayed_thread.csv"), merged);
    }

    private static void writeEnvironment(Path f, List<Integer> threads, int forks, int measIt, int repeats,
                                         boolean quick) throws Exception {
        List<String> l = new ArrayList<>();
        l.add("Date: " + LocalDateTime.now().withNano(0));
        l.add("Mode: " + (quick ? "quick" : "full") + ", JMH forks: " + forks + ", measurement iterations: " + measIt
                + ", thread counts: " + threads + ", delayed-thread repetitions: " + repeats);
        l.add("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")");
        l.add("CPU: " + cpuName());
        l.add("Logical processors: " + Runtime.getRuntime().availableProcessors());
        try {
            var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            l.add(String.format("Physical memory: %.1f GB", os.getTotalMemorySize() / 1e9));
        } catch (Throwable ignored) {
            l.add("Physical memory: unknown");
        }
        l.add("Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ", "
                + System.getProperty("java.vm.name") + ")");
        l.add("Benchmark JVM heap: -Xms2g -Xmx2g; delayed-thread JVM heap: -Xms1g -Xmx1g");
        Files.write(f, l);
        System.out.println(String.join(System.lineSeparator(), l));
    }

    private static String cpuName() {
        try {
            String env = System.getenv("PROCESSOR_IDENTIFIER"); // Windows
            if (env != null && !env.isBlank()) return env + " (check exact model in Task Manager > Performance > CPU)";
            Path p = Path.of("/proc/cpuinfo"); // Linux
            if (Files.exists(p)) {
                for (String s : Files.readAllLines(p)) {
                    if (s.startsWith("model name")) return s.substring(s.indexOf(':') + 1).trim();
                }
            }
            Process pr = new ProcessBuilder("sysctl", "-n", "machdep.cpu.brand_string").start(); // macOS
            String s = new String(pr.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!s.isEmpty()) return s;
        } catch (Exception ignored) { }
        return "unknown (please add it by hand)";
    }

    private static void step(String name) {
        System.out.println();
        System.out.println("--------------------------------------------------------------");
        System.out.println(" " + name);
        System.out.println("--------------------------------------------------------------");
    }

    private static void printHelp() {
        System.out.println("Usage: java -jar target/benchmarks.jar [--quick] [--threads=1,2,4,8] [--forks=5] [--iterations=10]");
        System.out.println("       [--repeats=10] [--skip=aba,calibration,jmh,delayed] [--only=stack|queue] [--out=results]");
    }

}
