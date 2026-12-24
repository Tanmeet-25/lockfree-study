package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentQueue;
import study.support.Impls;

/** One thread adds 1 while another removes from an empty structure; the element must be seen exactly once. Implementation: michael-scott-backoff queue. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 0"}, expect = ACCEPTABLE, desc = "The remover got the element")
@Outcome(id = {"0, 1"}, expect = ACCEPTABLE, desc = "The remover found it empty; the element is still there")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class MichaelScottBackoffQueue_EnqueueDequeue {
    final ConcurrentQueue<Integer> s = Impls.newQueue("michael-scott-backoff");

    @Actor public void actor1() { s.enqueue(1); }
    @Actor public void actor2(II_Result r) { r.r1 = v(s.dequeue()); }
    @Arbiter public void arbiter(II_Result r) { r.r2 = v(s.dequeue()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
