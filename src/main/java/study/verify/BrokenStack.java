package study.verify;

import study.api.ConcurrentStack;

/**
 * A deliberately INCORRECT stack (read-then-write without CAS or lock).
 * It is used only as a negative control: the verification tools must report
 * violations for it, which shows that they are able to catch real bugs.
 */
public final class BrokenStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private volatile Node<T> top;

    @Override
    public void push(T value) {
        Node<T> n = new Node<>(value);
        Node<T> old = top;
        Thread.yield(); // widen the race window
        n.next = old;
        top = n;
    }

    @Override
    public T pop() {
        Node<T> old = top;
        if (old == null) return null;
        Thread.yield();
        top = old.next;
        return old.value;
    }
}
