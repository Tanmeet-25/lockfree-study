package study.stack;

import java.util.concurrent.atomic.AtomicStampedReference;
import study.api.ConcurrentStack;
import study.support.Stall;

/**
 * ABA-safe Treiber stack.
 *
 * The top pointer is paired with a version number (stamp) that is incremented
 * on every successful update. A CAS succeeds only if both the reference and
 * the stamp are unchanged, so an A -> B -> A change is detected even when the
 * node object A is reused. The cost is an extra object per update inside
 * AtomicStampedReference plus an int[] holder per read; measuring that cost
 * is one of the contributions of the study.
 */
public final class StampedTreiberStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private final AtomicStampedReference<Node<T>> top = new AtomicStampedReference<>(null, 0);

    @Override
    public void push(T value) {
        Node<T> n = new Node<>(value);
        int[] stamp = new int[1];
        while (true) {
            Node<T> old = top.get(stamp);
            n.next = old;
            Stall.point();
            if (top.compareAndSet(old, n, stamp[0], stamp[0] + 1)) return;
        }
    }

    @Override
    public T pop() {
        int[] stamp = new int[1];
        while (true) {
            Node<T> old = top.get(stamp);
            if (old == null) return null;
            Node<T> next = old.next;
            Stall.point();
            if (top.compareAndSet(old, next, stamp[0], stamp[0] + 1)) return old.value;
        }
    }
}
