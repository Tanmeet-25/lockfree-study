package study.queue;

import java.util.concurrent.atomic.AtomicStampedReference;
import study.api.ConcurrentQueue;
import study.support.Stall;

/**
 * ABA-safe Michael-Scott queue. As in the original paper's "counted pointer"
 * design, head, tail and every next pointer carry a version stamp that is
 * incremented on each successful CAS.
 *
 * Garbage-collection note: after a successful dequeue the removed node's next
 * pointer is set to point to itself, as java.util.concurrent.ConcurrentLinkedQueue
 * does. Otherwise a dead node that was already promoted to the old generation
 * keeps every newer node alive ("GC nepotism"), causing long GC pauses. A thread
 * that later reads the self-link always fails its consistency check and retries,
 * so correctness is unchanged.
 */
public final class StampedMichaelScottQueue<T> implements ConcurrentQueue<T> {
    private static final class Node<T> {
        final T value;
        final AtomicStampedReference<Node<T>> next = new AtomicStampedReference<>(null, 0);
        Node(T value) { this.value = value; }
    }

    private final AtomicStampedReference<Node<T>> head;
    private final AtomicStampedReference<Node<T>> tail;

    public StampedMichaelScottQueue() {
        Node<T> dummy = new Node<>(null);
        head = new AtomicStampedReference<>(dummy, 0);
        tail = new AtomicStampedReference<>(dummy, 0);
    }

    @Override
    public void enqueue(T value) {
        Node<T> node = new Node<>(value);
        int[] ts = new int[1];
        int[] ns = new int[1];
        while (true) {
            Node<T> last = tail.get(ts);
            Node<T> next = last.next.get(ns);
            if (last == tail.getReference() && ts[0] == tail.getStamp()) {
                if (next == null) {
                    Stall.point();
                    if (last.next.compareAndSet(null, node, ns[0], ns[0] + 1)) {
                        tail.compareAndSet(last, node, ts[0], ts[0] + 1);
                        return;
                    }
                } else {
                    tail.compareAndSet(last, next, ts[0], ts[0] + 1);
                }
            }
        }
    }

    @Override
    public T dequeue() {
        int[] hs = new int[1];
        int[] ts = new int[1];
        int[] ns = new int[1];
        while (true) {
            Node<T> first = head.get(hs);
            Node<T> last = tail.get(ts);
            Node<T> next = first.next.get(ns);
            if (first == head.getReference() && hs[0] == head.getStamp()) {
                if (first == last) {
                    if (next == null) return null;
                    tail.compareAndSet(last, next, ts[0], ts[0] + 1);
                } else {
                    T value = next.value;
                    Stall.point();
                    if (head.compareAndSet(first, next, hs[0], hs[0] + 1)) {
                        first.next.set(first, ns[0] + 1); // unlink the removed node (see class comment)
                        return value;
                    }
                }
            }
        }
    }
}
