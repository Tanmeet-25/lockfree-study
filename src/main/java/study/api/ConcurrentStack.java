package study.api;

/** A thread-safe LIFO stack. pop() returns null when the stack is empty. */
public interface ConcurrentStack<T> {
    void push(T value);
    T pop();
}
