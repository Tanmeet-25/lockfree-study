package study.queue;

import java.util.concurrent.locks.ReentrantLock;
import study.api.ConcurrentQueue;
import study.support.Stall;

/** Baseline: linked queue (with a dummy head node) protected by one ReentrantLock. */
public final class ReentrantLockQueue<T> implements ConcurrentQueue<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private Node<T> head = new Node<>(null);
    private Node<T> tail = head;

    @Override
    public void enqueue(T value) {
        Node<T> n = new Node<>(value);
        lock.lock();
        try {
            Stall.point();
            tail.next = n;
            tail = n;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public T dequeue() {
        lock.lock();
        try {
            Stall.point();
            Node<T> next = head.next;
            if (next == null) return null;
            Node<T> old = head;
            head = next;
            old.next = old; // unlink the removed node so the garbage collector can free it
            return next.value;
        } finally {
            lock.unlock();
        }
    }
}
