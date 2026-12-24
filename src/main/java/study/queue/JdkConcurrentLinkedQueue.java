package study.queue;

import java.util.concurrent.ConcurrentLinkedQueue;
import study.api.ConcurrentQueue;

/** Reference point: Java's built-in ConcurrentLinkedQueue (an optimised Michael-Scott queue). */
public final class JdkConcurrentLinkedQueue<T> implements ConcurrentQueue<T> {
    private final ConcurrentLinkedQueue<T> q = new ConcurrentLinkedQueue<>();

    @Override
    public void enqueue(T value) { q.offer(value); }

    @Override
    public T dequeue() { return q.poll(); }
}
