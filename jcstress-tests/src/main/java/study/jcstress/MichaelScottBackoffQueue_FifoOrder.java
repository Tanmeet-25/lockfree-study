package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentQueue;
import study.support.Impls;

/** The queue holds 1; one thread enqueues 2 while another dequeues. FIFO order means the dequeuer must get 1. Implementation: michael-scott-backoff queue. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 2"}, expect = ACCEPTABLE, desc = "First in, first out")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class MichaelScottBackoffQueue_FifoOrder {
    final ConcurrentQueue<Integer> s = Impls.newQueue("michael-scott-backoff");

    public MichaelScottBackoffQueue_FifoOrder() { s.enqueue(1); }
    @Actor public void actor1() { s.enqueue(2); }
    @Actor public void actor2(II_Result r) { r.r1 = v(s.dequeue()); }
    @Arbiter public void arbiter(II_Result r) { r.r2 = v(s.dequeue()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
