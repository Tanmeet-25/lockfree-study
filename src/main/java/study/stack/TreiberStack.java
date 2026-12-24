package study.stack;

import java.util.concurrent.atomic.AtomicReference;
import study.api.ConcurrentStack;
import study.support.Stall;

/**
 * Treiber's lock-free stack (1986).
 *
 * push: read top, link the new node to it, CAS top from old to new; retry on failure.
 * pop:  read top, CAS top from old to old.next; retry on failure.
 * Linearization point: the successful CAS on top (or reading null for an empty pop).
 */
public final class TreiberStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private final AtomicReference<Node<T>> top = new AtomicReference<>();

    @Override
    public void push(T value) {
        Node<T> n = new Node<>(value);
        while (true) {
            Node<T> old = top.get();
            n.next = old;
            Stall.point();
            if (top.compareAndSet(old, n)) return;
        }
    }

    @Override
    public T pop() {
        while (true) {
            Node<T> old = top.get();
            if (old == null) return null;
            Node<T> next = old.next;
            Stall.point();
            if (top.compareAndSet(old, next)) return old.value;
        }
    }
}
