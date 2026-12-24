package study.stack;

import study.api.ConcurrentStack;
import study.support.Stall;

/** Baseline: linked stack protected by Java's intrinsic lock (synchronized). */
public final class SynchronizedStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private Node<T> top;

    @Override
    public synchronized void push(T value) {
        Node<T> n = new Node<>(value);
        Stall.point();
        n.next = top;
        top = n;
    }

    @Override
    public synchronized T pop() {
        Stall.point();
        Node<T> t = top;
        if (t == null) return null;
        top = t.next;
        return t.value;
    }
}
