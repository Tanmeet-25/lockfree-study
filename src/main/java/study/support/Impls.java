package study.support;

import java.util.List;
import java.util.function.Supplier;
import study.api.ConcurrentQueue;
import study.api.ConcurrentStack;
import study.queue.*;
import study.stack.*;

/** Names and factories for every implementation in the study. */
public final class Impls {
    private Impls() {}

    public enum Kind { STACK, QUEUE }

    /** A put/take view so stacks and queues can share test and experiment code. */
    public interface Container {
        void put(Integer v);
        Integer take();
    }

    public record Impl(String name, Kind kind, boolean lockFree, boolean faultInjectable,
                       Supplier<Container> factory) {}

    public static final List<String> STACKS =
            List.of("synchronized", "reentrantlock", "treiber", "treiber-backoff", "treiber-stamped");
    public static final List<String> QUEUES =
            List.of("synchronized", "reentrantlock", "michael-scott", "michael-scott-backoff",
                    "michael-scott-stamped", "jdk-clq");

    public static ConcurrentStack<Integer> newStack(String name) {
        return switch (name) {
            case "synchronized" -> new SynchronizedStack<>();
            case "reentrantlock" -> new ReentrantLockStack<>();
            case "treiber" -> new TreiberStack<>();
            case "treiber-backoff" -> new TreiberBackoffStack<>();
            case "treiber-stamped" -> new StampedTreiberStack<>();
            default -> throw new IllegalArgumentException("Unknown stack: " + name);
        };
    }

    public static ConcurrentQueue<Integer> newQueue(String name) {
        return switch (name) {
            case "synchronized" -> new SynchronizedQueue<>();
            case "reentrantlock" -> new ReentrantLockQueue<>();
            case "michael-scott" -> new MichaelScottQueue<>();
            case "michael-scott-backoff" -> new MichaelScottBackoffQueue<>();
            case "michael-scott-stamped" -> new StampedMichaelScottQueue<>();
            case "jdk-clq" -> new JdkConcurrentLinkedQueue<>();
            default -> throw new IllegalArgumentException("Unknown queue: " + name);
        };
    }

    public static Container stackContainer(ConcurrentStack<Integer> s) {
        return new Container() {
            public void put(Integer v) { s.push(v); }
            public Integer take() { return s.pop(); }
        };
    }

    public static Container queueContainer(ConcurrentQueue<Integer> q) {
        return new Container() {
            public void put(Integer v) { q.enqueue(v); }
            public Integer take() { return q.dequeue(); }
        };
    }

    /** All implementations, stacks first. */
    public static List<Impl> all() {
        java.util.ArrayList<Impl> out = new java.util.ArrayList<>();
        for (String n : STACKS) {
            out.add(new Impl(n, Kind.STACK, !n.equals("synchronized") && !n.equals("reentrantlock"),
                    true, () -> stackContainer(newStack(n))));
        }
        for (String n : QUEUES) {
            out.add(new Impl(n, Kind.QUEUE, !n.equals("synchronized") && !n.equals("reentrantlock"),
                    !n.equals("jdk-clq"), () -> queueContainer(newQueue(n))));
        }
        return out;
    }

    /** Busy-work (in JMH "tokens") done between operations for each contention level. */
    public static int contentionTokens(String level) {
        return switch (level) {
            case "high" -> 0;
            case "medium" -> 50;
            case "low" -> 500;
            default -> throw new IllegalArgumentException("Unknown contention level: " + level);
        };
    }
}
