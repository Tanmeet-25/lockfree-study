package study.aba;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicStampedReference;

/**
 * Step-by-step demonstration that the ABA problem can still happen in Java,
 * despite garbage collection, when node objects are reused (for example from
 * an object pool), and that a stamped reference prevents it.
 *
 * The interleaving of two threads is replayed deterministically in one thread
 * so the result is the same on every run.
 */
public final class AbaDemo {
    static final class Node {
        final String name;
        Node next;
        Node(String name) { this.name = name; }
    }

    static String show(Node top) {
        StringBuilder sb = new StringBuilder("[");
        int guard = 0;
        for (Node n = top; n != null && guard < 10; n = n.next, guard++) {
            if (sb.length() > 1) sb.append(" -> ");
            sb.append(n.name);
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        System.out.println("=== ABA demonstration (stack with node reuse) ===");
        System.out.println();
        System.out.println("--- Plain AtomicReference (Treiber stack) ---");
        Node a = new Node("A"), b = new Node("B"), c = new Node("C");
        a.next = b; b.next = c;
        AtomicReference<Node> top = new AtomicReference<>(a);
        System.out.println("Start:                         " + show(top.get()));

        // Thread 1 starts pop(): reads top = A and next = B, then is paused.
        Node t1Old = top.get();
        Node t1Next = t1Old.next;
        System.out.println("T1 reads top=A, next=B, then is paused");

        // Thread 2 runs: pop A, pop B, then push A again (node A reused from a pool).
        top.compareAndSet(a, b);
        top.compareAndSet(b, c);
        a.next = c;
        top.compareAndSet(c, a);
        System.out.println("T2 pops A, pops B, pushes A:    " + show(top.get())
                + "   (B is no longer in the stack)");

        // Thread 1 resumes: top is A again, so the CAS wrongly succeeds.
        boolean ok = top.compareAndSet(t1Old, t1Next);
        System.out.println("T1 resumes: CAS(top, A, B) " + (ok ? "SUCCEEDS" : "fails"));
        System.out.println("Result:                        " + show(top.get())
                + (top.get() == b ? "   <-- CORRUPTED: removed node B is back, node C is lost" : ""));
        boolean plainCorrupted = top.get() == b;

        System.out.println();
        System.out.println("--- AtomicStampedReference (ABA-safe Treiber stack) ---");
        Node a2 = new Node("A"), b2 = new Node("B"), c2 = new Node("C");
        a2.next = b2; b2.next = c2;
        AtomicStampedReference<Node> stop = new AtomicStampedReference<>(a2, 0);
        System.out.println("Start:                         " + show(stop.getReference()) + "  stamp=0");

        int[] h = new int[1];
        Node s1Old = stop.get(h);
        int s1Stamp = h[0];
        Node s1Next = s1Old.next;
        System.out.println("T1 reads top=A (stamp " + s1Stamp + "), next=B, then is paused");

        stop.compareAndSet(a2, b2, 0, 1);
        stop.compareAndSet(b2, c2, 1, 2);
        a2.next = c2;
        stop.compareAndSet(c2, a2, 2, 3);
        System.out.println("T2 pops A, pops B, pushes A:    " + show(stop.getReference())
                + "  stamp=" + stop.getStamp());

        boolean ok2 = stop.compareAndSet(s1Old, s1Next, s1Stamp, s1Stamp + 1);
        System.out.println("T1 resumes: CAS(top, A/stamp 0, B) " + (ok2 ? "SUCCEEDS" : "FAILS (stamp changed)"));
        System.out.println("Result:                        " + show(stop.getReference())
                + (ok2 ? "" : "   <-- correct; T1 simply retries"));

        System.out.println();
        System.out.println("Conclusion: plain CAS corrupted=" + plainCorrupted
                + ", stamped CAS corrupted=" + ok2);
    }
}
