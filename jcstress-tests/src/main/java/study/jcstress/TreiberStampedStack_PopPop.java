package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.api.ConcurrentStack;
import study.support.Impls;

/** Two threads remove at the same time from a structure holding 1 and 2; each must get a different element. Implementation: treiber-stamped stack. Value 0 means "empty" (null). */
@JCStressTest
@Outcome(id = {"1, 2", "2, 1"}, expect = ACCEPTABLE, desc = "Each thread got a different element")
@Outcome(expect = FORBIDDEN, desc = "Lost, duplicated or wrongly ordered element: NOT correct")
@State
public class TreiberStampedStack_PopPop {
    final ConcurrentStack<Integer> s = Impls.newStack("treiber-stamped");

    public TreiberStampedStack_PopPop() { s.push(1); s.push(2); }
    @Actor public void actor1(II_Result r) { r.r1 = v(s.pop()); }
    @Actor public void actor2(II_Result r) { r.r2 = v(s.pop()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
