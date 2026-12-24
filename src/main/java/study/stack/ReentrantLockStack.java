package study.stack;

import java.util.concurrent.locks.ReentrantLock;
import study.api.ConcurrentStack;
import study.support.Stall;

/** Baseline: linked stack protected by an explicit (non-fair) ReentrantLock. */
public final class ReentrantLockStack<T> implements ConcurrentStack<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private Node<T> top;

    @Override
    public void push(T value) {
        Node<T> n = new Node<>(value);
        lock.lock();
        try {
            Stall.point();
            n.next = top;
            top = n;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public T pop() {
        lock.lock();
        try {
            Stall.point();
            Node<T> t = top;
            if (t == null) return null;
            top = t.next;
            return t.value;
        } finally {
            lock.unlock();
        }
    }
}
