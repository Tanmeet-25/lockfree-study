package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentQueue;
import study.support.Impls;

/** Two threads remove at the same time from a structure holding 1 and 2; each must get a different element. Implementation: michael-scott-backoff queue. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 2", "2, 1"}, expect = ACCEPTABLE, desc = "Each thread got a different element")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class MichaelScottBackoffQueue_DequeueDequeue {
    final ConcurrentQueue<Integer> s = Impls.newQueue("michael-scott-backoff");

    public MichaelScottBackoffQueue_DequeueDequeue() { s.enqueue(1); s.enqueue(2); }
    @Actor public void actor1(II_Result r) { r.r1 = v(s.dequeue()); }
    @Actor public void actor2(II_Result r) { r.r2 = v(s.dequeue()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
