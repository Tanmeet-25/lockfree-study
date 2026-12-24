package study.queue;

import java.util.concurrent.atomic.AtomicReference;
import study.api.ConcurrentQueue;
import study.support.Backoff;
import study.support.Stall;

/** Michael-Scott queue with randomised exponential backoff after a failed CAS. *
 * Garbage-collection note: after a successful dequeue the removed node's next
 * pointer is set to point to itself, as java.util.concurrent.ConcurrentLinkedQueue
 * does. Otherwise a dead node that was already promoted to the old generation
 * keeps every newer node alive ("GC nepotism"), causing long GC pauses. A thread
 * that later reads the self-link always fails its consistency check and retries,
 * so correctness is unchanged.
 */
public final class MichaelScottBackoffQueue<T> implements ConcurrentQueue<T> {
    private static final class Node<T> {
        final T value;
        final AtomicReference<Node<T>> next = new AtomicReference<>();
        Node(T value) { this.value = value; }
    }

    private final AtomicReference<Node<T>> head;
    private final AtomicReference<Node<T>> tail;

    public MichaelScottBackoffQueue() {
        Node<T> dummy = new Node<>(null);
        head = new AtomicReference<>(dummy);
        tail = new AtomicReference<>(dummy);
    }

    @Override
    public void enqueue(T value) {
        Node<T> node = new Node<>(value);
        int limit = Backoff.BASE;
        while (true) {
            Node<T> last = tail.get();
            Node<T> next = last.next.get();
            if (last == tail.get()) {
                if (next == null) {
                    Stall.point();
                    if (last.next.compareAndSet(null, node)) {
                        tail.compareAndSet(last, node);
                        return;
                    }
                    limit = Backoff.pause(limit);
                } else {
                    tail.compareAndSet(last, next);
                }
            }
        }
    }

    @Override
    public T dequeue() {
        int limit = Backoff.BASE;
        while (true) {
            Node<T> first = head.get();
            Node<T> last = tail.get();
            Node<T> next = first.next.get();
            if (first == head.get()) {
                if (first == last) {
                    if (next == null) return null;
                    tail.compareAndSet(last, next);
                } else {
                    T value = next.value;
                    Stall.point();
                    if (head.compareAndSet(first, next)) {
                        first.next.lazySet(first); // unlink the removed node (see class comment)
                        return value;
                    }
                    limit = Backoff.pause(limit);
                }
            }
        }
    }
}
