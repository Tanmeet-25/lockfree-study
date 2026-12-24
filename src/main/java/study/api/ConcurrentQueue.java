package study.api;

/** A thread-safe FIFO queue. dequeue() returns null when the queue is empty. */
public interface ConcurrentQueue<T> {
    void enqueue(T value);
    T dequeue();
}
