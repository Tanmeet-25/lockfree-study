# Lock-free vs lock-based concurrent data structures in Java

Code for the paper *"Performance–Correctness Trade-offs of Lock-Free and Lock-Based
Concurrent Data Structures in Multi-Threaded Java Applications: An Empirical Study
under Contention"*.

The project has three parts:

1. **Correctness** with **jcstress** (folder `jcstress-tests`) and **Lincheck** (folder `lincheck-tests`)
2. **Experiments**: one command runs the ABA demo, the JMH benchmarks and the delayed-thread
   experiment, and saves everything in a `results` folder
3. **Analysis**: one command turns the results into tables and graphs for the paper

---

## 1. Where to run it

Run it on **your own laptop or a lab desktop**, not on Google Colab or an online compiler.
Speed results depend on the machine, so it must be a real computer you can describe in the paper.

- A machine with **more CPU cores is better** (8 or more is ideal). If your college lab has a
  powerful desktop, use that.
- Keep the laptop **plugged in**, set the power mode to **Best performance**, close Chrome,
  WhatsApp and other apps, and don't use the computer while the full run is going.

## 2. Install the tools (one time)

You need three things:

| Tool | Version | How to check |
|---|---|---|
| Java JDK | 17 or newer (21 recommended) | `java -version` |
| Maven | 3.8 or newer | `mvn -v` |
| Python | 3.9 or newer | `python --version` |

**Windows (easiest way):**

1. Install **IntelliJ IDEA Community Edition** (free) from jetbrains.com. It includes Maven.
2. Open IntelliJ, choose **Open**, and select the `lockfree-study` folder.
3. If it asks for a JDK, choose **Download JDK**, then pick version 21 (Eclipse Temurin).
4. Install Python from python.org. During setup, tick **"Add Python to PATH"**.

**Mac:** `brew install openjdk@21 maven python`
**Linux (Ubuntu):** `sudo apt install openjdk-21-jdk maven python3-pip`

Then install the Python libraries (one time):

```
pip install pandas matplotlib scipy
```

## 3. Build

In a terminal opened in the `lockfree-study` folder (in IntelliJ: **View > Tool Windows > Terminal**):

```
mvn clean package
```

This downloads JMH and creates `target/benchmarks.jar`. You should see **BUILD SUCCESS**.

If `mvn` is "not recognised" on Windows, use IntelliJ instead: open the **Maven** panel on the
right, then **Lifecycle**, and double-click **clean** and then **package**.

## 4. Check correctness (jcstress and Lincheck)

**jcstress** runs small two-thread scenarios millions of times and checks that only
correct outcomes ever appear (for example, "two threads push 1 and 2, then both must be in the stack").
There are 40 tests: 3 per stack, 4 per queue (including a FIFO-order test), and a deliberately broken
stack as a control.

```
cd jcstress-tests
mvn clean package
java -jar target/jcstress.jar -m quick
cd ..
```

`-m quick` takes roughly 10-20 minutes. For the final results in the paper, use `-m default`,
which runs longer and more thoroughly.

Open `jcstress-tests/results/index.html` in a browser. Every test should say **PASSED**, except
`BrokenStackControl_PushPush`, which **must FAIL**. That shows jcstress really catches bugs.
Take a screenshot of this page for the paper.

**Lincheck** generates random concurrent scenarios and checks that every result is linearizable.
It uses two modes: stress (real threads) and model checking (systematically explored thread
switches).

```
cd lincheck-tests
mvn clean test
cd ..
```

You should see **BUILD SUCCESS**, with 23 tests: 2 per implementation, plus `BrokenStackControlTest`,
which passes only if Lincheck finds the bug in the broken stack. This can take 10-30 minutes.

If something in these two steps fails to build, send the error message. The benchmarks in step 5
don't depend on them.

## 5. Run the experiments

**First, a quick test run (about 5–10 minutes)** to check that everything works:

```
java -jar target/benchmarks.jar --quick
```

Don't use the quick-run numbers in the paper; they are too short to be reliable.

**Then the full run (about 1 hour):**

```
java -jar target/benchmarks.jar
```

**Publication run (as requested in review: 5 forks, 10 × 1 s measurement, 10 delayed-thread repetitions).**
This takes about 9 hours, so it is split into two runs. Both write into the same `results-v2` folder.

```
java -jar target/benchmarks.jar --forks=5 --iterations=10 --repeats=10 --threads=1,2,4,8,16,24,32 --only=stack --out=results-v2
java -jar target/benchmarks.jar --forks=5 --iterations=10 --repeats=10 --threads=1,2,4,8,16,24,32 --only=queue --skip=aba,calibration,delayed --out=results-v2
python analysis/plot_with_ci.py results-v2
```

The first command (about 4.5 hours) runs the ABA demo, the consumeCPU calibration, the stack benchmarks and
the delayed-thread experiment (10 repetitions, now with a "workers-only" baseline that has no victim thread).
The second command (about 5 hours) runs the queue benchmarks.

It runs three steps and prints its progress:

1. ABA demonstration
2. Performance benchmarks with JMH: 1, 2, 4, 8, 16 and 32 threads, at high, medium and low contention
3. Delayed-thread experiment

Useful options:

| Option | Meaning |
|---|---|
| `--threads=1,2,4,8` | choose the thread counts (for example, up to your number of cores) |
| `--forks=5` | number of separate JVM runs per configuration (5 recommended for the paper) |
| `--iterations=10` | measurement iterations of 1 s each per fork |
| `--repeats=10` | repetitions of the delayed-thread experiment |
| `--only=stack` or `--only=queue` | benchmark only one structure |
| `--skip=jmh` | skip a step (`aba`, `calibration`, `jmh`, `delayed`) |

## 6. Make the tables and graphs

```
python analysis/analyze.py results
```

(Use `python3` on Mac or Linux.) This creates:

- `results/summary.md`: the key numbers in plain sentences, including the Lincheck results, to help you write the Results section
- `results/tables/*.csv`: tables you can open in Excel
- `results/figures/*.png`: graphs ready for the paper (300 dpi)

## 7. Which output goes in which section of the paper

| Paper section | Use these files |
|---|---|
| 4. Experimental framework: hardware and software | `results/environment.txt` |
| 5. Implementation: verification | jcstress: screenshot of `jcstress-tests/results/index.html`; Lincheck: `tables/lincheck.csv` |
| 3/5. ABA problem | `results/aba_demo.txt` |
| 6. Results: throughput | `figures/stack_throughput.png`, `figures/queue_throughput.png`, `tables/throughput_wide_*.csv` |
| 6. Results: speedup | `figures/*_speedup.png`, `tables/throughput.csv` (speedup and efficiency columns) |
| 6. Results: tail latency | `figures/*_p99_latency.png`, `tables/latency.csv` |
| 6. Results: effect of backoff | `tables/backoff_effect.csv` |
| 6. Results: cost of ABA safety | `tables/aba_safety_cost.csv` |
| 6. Results: scalability model | `figures/*_usl_fit.png`, `tables/usl_fit.csv` (σ = contention, κ = coherence, N* = best thread count) |
| 6. Results: delayed thread | `figures/delayed_thread.png`, `tables/delayed_thread_summary.csv` |

## 8. What is in the code

```
src/main/java/study/
  stack/    SynchronizedStack, ReentrantLockStack,
            TreiberStack, TreiberBackoffStack, StampedTreiberStack (ABA-safe)
  queue/    SynchronizedQueue, ReentrantLockQueue,
            MichaelScottQueue, MichaelScottBackoffQueue, StampedMichaelScottQueue (ABA-safe),
            JdkConcurrentLinkedQueue (Java's built-in queue, for reference)
  support/  Backoff (randomised exponential backoff), Stall (fault injection), Impls (list of all versions)
  verify/   BrokenStack (a deliberately wrong stack, used as a control in jcstress and Lincheck)
  aba/      AbaDemo
  bench/    StackBenchmark, QueueBenchmark (JMH)
  stall/    DelayedThreadExperiment
  RunAll    runs everything
jcstress-tests/   40 jcstress tests (one class per implementation and scenario)
lincheck-tests/   Lincheck tests (stress and model checking) for every implementation
analysis/analyze.py   tables, graphs, USL fit
```

## 9. Notes for writing the paper

**Workload.** Each benchmark operation is one *pair*: a push then a pop, or an enqueue then a
dequeue. This is the standard workload in the literature, and it models a producer–consumer task
queue. Contention is controlled by private busy-work between operations: high = 0, medium = 50,
low = 500 JMH CPU tokens. Throughput is reported in **million pairs per second**.

**Equations used:**

- Throughput: X(n) = completed pairs / time
- Speedup: S(n) = X(n) / X(1); efficiency: E(n) = S(n) / n
- Backoff: after the k-th failed CAS, spin for a random time in [1, min(16 · 2^k, 1024)] iterations
- Universal Scalability Law: X(N) = λN / (1 + σ(N − 1) + κN(N − 1)), with best thread count N* = √((1 − σ) / κ)

**Correctness checking.** As in the proposal, correctness is checked with **jcstress** and
**Lincheck**, against linearizability. Both include a deliberately broken stack as a negative
control. jcstress must report it as failed, and Lincheck must find its bug. This shows that the
tools really detect errors, which strengthens the claim that the real implementations are correct.

**Garbage collection and linked queues (a point for the Discussion).** In Java, when a node is
removed from a linked queue, its `next` pointer still points to newer nodes. If the old node has
already moved to the old generation of the heap, it keeps those newer nodes alive ("GC
nepotism"). In early tests this caused GC pauses of up to about 190 ms. All queues in this code
therefore make a removed node point to itself, as Java's own `ConcurrentLinkedQueue` does. This
supports your supervisor's point that garbage collection does not solve every memory problem in
Java lock-free code.

**ABA.** Garbage collection prevents ABA only when nodes are never reused. `AbaDemo` shows the
problem when nodes are reused (for example, through an object pool). It also shows how
`AtomicStampedReference` prevents it. The `*-stamped` versions measure how much that protection
costs in speed.

**Delayed-thread experiment.** One "victim" thread is paused for 50 ms, every 100 ms, in the
middle of an operation. For locks, it pauses while holding the lock. For lock-free versions, it
pauses between reading the pointer and the CAS. With locks, every other thread has to wait
(worst latency ≈ 50 ms). With lock-free structures, the other threads keep working. On machines
with few cores, lock-free throughput can even rise above 100% while the victim sleeps, because
there is less competition. Explain this in the Discussion. `ConcurrentLinkedQueue` is not part of
this experiment, because its internal code cannot be paused.
