package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentStack;
import study.support.Impls;

/** Two threads add at the same time; afterwards both elements must be present. Implementation: treiber-backoff stack. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 2", "2, 1"}, expect = ACCEPTABLE, desc = "Both elements present, in either order")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class TreiberBackoffStack_PushPush {
    final ConcurrentStack<Integer> s = Impls.newStack("treiber-backoff");

    @Actor public void actor1() { s.push(1); }
    @Actor public void actor2() { s.push(2); }
    @Arbiter public void arbiter(II_Result r) { r.r1 = v(s.pop()); r.r2 = v(s.pop()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
