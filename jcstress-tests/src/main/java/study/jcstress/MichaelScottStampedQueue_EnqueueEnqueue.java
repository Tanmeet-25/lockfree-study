package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentQueue;
import study.support.Impls;

/** Two threads add at the same time; afterwards both elements must be present. Implementation: michael-scott-stamped queue. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 2", "2, 1"}, expect = ACCEPTABLE, desc = "Both elements present, in either order")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class MichaelScottStampedQueue_EnqueueEnqueue {
    final ConcurrentQueue<Integer> s = Impls.newQueue("michael-scott-stamped");

    @Actor public void actor1() { s.enqueue(1); }
    @Actor public void actor2() { s.enqueue(2); }
    @Arbiter public void arbiter(II_Result r) { r.r1 = v(s.dequeue()); r.r2 = v(s.dequeue()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
