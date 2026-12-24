package study.queue;

import study.api.ConcurrentQueue;
import study.support.Stall;

/** Baseline: linked queue (with a dummy head node) protected by synchronized. */
public final class SynchronizedQueue<T> implements ConcurrentQueue<T> {
    private static final class Node<T> {
        final T value;
        Node<T> next;
        Node(T value) { this.value = value; }
    }

    private Node<T> head = new Node<>(null);
    private Node<T> tail = head;

    @Override
    public synchronized void enqueue(T value) {
        Node<T> n = new Node<>(value);
        Stall.point();
        tail.next = n;
        tail = n;
    }

    @Override
    public synchronized T dequeue() {
        Stall.point();
        Node<T> next = head.next;
        if (next == null) return null;
        Node<T> old = head;
        head = next;
        old.next = old; // unlink the removed node so the garbage collector can free it
        return next.value;
    }
}
