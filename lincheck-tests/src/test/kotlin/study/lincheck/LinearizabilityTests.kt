package study.lincheck

import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.strategy.managed.modelchecking.ModelCheckingOptions
import org.jetbrains.kotlinx.lincheck.strategy.stress.StressOptions
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import study.support.Impls
import study.verify.BrokenStack

/*
 * Lincheck linearizability tests for every implementation in the study.
 *
 * Lincheck generates random concurrent scenarios from the @Operation methods,
 * runs them (stress mode: real threads; model checking mode: systematically
 * explored thread interleavings) and checks that every result could be
 * explained by some sequential order of the operations (linearizability).
 *
 * Run with:  mvn test     (from the lincheck-tests folder)
 */

// Shared settings so every implementation is tested with the same effort.
fun stress() = StressOptions().iterations(50).invocationsPerIteration(10_000)
fun modelChecking() = ModelCheckingOptions().iterations(50).invocationsPerIteration(10_000)

class SynchronizedStackTest {
    private val s = Impls.newStack("synchronized")
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class ReentrantlockStackTest {
    private val s = Impls.newStack("reentrantlock")
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class TreiberStackTest {
    private val s = Impls.newStack("treiber")
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class TreiberBackoffStackTest {
    private val s = Impls.newStack("treiber-backoff")
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class TreiberStampedStackTest {
    private val s = Impls.newStack("treiber-stamped")
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class SynchronizedQueueTest {
    private val q = Impls.newQueue("synchronized")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class ReentrantlockQueueTest {
    private val q = Impls.newQueue("reentrantlock")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class MichaelScottQueueTest {
    private val q = Impls.newQueue("michael-scott")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class MichaelScottBackoffQueueTest {
    private val q = Impls.newQueue("michael-scott-backoff")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class MichaelScottStampedQueueTest {
    private val q = Impls.newQueue("michael-scott-stamped")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

class JdkClqQueueTest {
    private val q = Impls.newQueue("jdk-clq")
    @Operation fun enqueue(x: Int) = q.enqueue(x)
    @Operation fun dequeue(): Int? = q.dequeue()
    @Test fun stressTest() = stress().check(this::class)
    @Test fun modelCheckingTest() = modelChecking().check(this::class)
}

/**
 * NEGATIVE CONTROL: BrokenStack is deliberately wrong. This test PASSES only
 * if Lincheck FINDS the bug, which shows the tool really detects errors.
 */
class BrokenStackControlTest {
    private val s = BrokenStack<Int>()
    @Operation fun push(x: Int) = s.push(x)
    @Operation fun pop(): Int? = s.pop()
    @Test fun lincheckFindsTheBug() {
        assertThrows(Throwable::class.java) { modelChecking().check(this::class) }
    }
}
