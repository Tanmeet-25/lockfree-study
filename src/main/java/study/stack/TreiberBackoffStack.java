package study.stack;

import java.util.concurrent.atomic.AtomicReference;
import study.api.ConcurrentStack;
import study.support.Backoff;
import study.support.Stall;

/** Treiber stack with randomised exponential backoff after every failed CAS. */
public final class TreiberBackoffStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private final AtomicReference<Node<T>> top = new AtomicReference<>();

    @Override
    public void push(T value) {
        Node<T> n = new Node<>(value);
        int limit = Backoff.BASE;
        while (true) {
            Node<T> old = top.get();
            n.next = old;
            Stall.point();
            if (top.compareAndSet(old, n)) return;
            limit = Backoff.pause(limit);
        }
    }

    @Override
    public T pop() {
        int limit = Backoff.BASE;
        while (true) {
            Node<T> old = top.get();
            if (old == null) return null;
            Node<T> next = old.next;
            Stall.point();
            if (top.compareAndSet(old, next)) return old.value;
            limit = Backoff.pause(limit);
        }
    }
}
