package study.jcstress;

import static org.openjdk.jcstress.annotations.Expect.ACCEPTABLE;
import static org.openjdk.jcstress.annotations.Expect.FORBIDDEN;

import org.openjdk.jcstress.annotations.*;
import org.openjdk.jcstress.infra.results.II_Result;
import study.verify.BrokenStack;

/**
 * NEGATIVE CONTROL. BrokenStack is deliberately wrong (no lock, no CAS).
 * jcstress is EXPECTED to report this test as FAILED: that shows the tool
 * really catches lost updates. Value 0 means "empty".
 */
@JCStressTest
@Outcome(id = {"1, 2", "2, 1"}, expect = ACCEPTABLE, desc = "Both elements present")
@Outcome(expect = FORBIDDEN, desc = "Lost push: the bug is caught (expected for this control)")
@State
public class BrokenStackControl_PushPush {
    final BrokenStack<Integer> s = new BrokenStack<>();

    @Actor public void actor1() { s.push(1); }
    @Actor public void actor2() { s.push(2); }
    @Arbiter public void arbiter(II_Result r) { r.r1 = v(s.pop()); r.r2 = v(s.pop()); }

    private static int v(Integer x) { return x == null ? 0 : x; }
}
