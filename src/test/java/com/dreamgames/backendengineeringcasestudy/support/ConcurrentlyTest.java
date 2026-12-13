package com.dreamgames.backendengineeringcasestudy.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ConcurrentlyTest {

    private static final long WAIT_SECONDS = 5;
    private static final int MAX_THREADS = 64;

    @Test
    void returnsResultsInCallOrderWhateverOrderTheyFinish() throws Exception {
        CountDownLatch lastFinished = new CountDownLatch(1);
        List<Callable<Integer>> calls = List.of(
                () -> {
                    lastFinished.await(WAIT_SECONDS, TimeUnit.SECONDS);
                    return 0;
                },
                () -> 1,
                () -> {
                    lastFinished.countDown();
                    return 2;
                });

        assertThat(Concurrently.run(calls)).containsExactly(0, 1, 2);
    }

    @Test
    void runsEveryCallAtTheSameTime() throws Exception {
        int parties = 10;
        CyclicBarrier allRunning = new CyclicBarrier(parties);

        List<Integer> results = Concurrently.repeat(parties, () -> allRunning.await(WAIT_SECONDS, TimeUnit.SECONDS));

        assertThat(results).hasSize(parties).doesNotHaveDuplicates();
    }

    @Test
    void rethrowsTheFailureOfACall() {
        List<Callable<String>> calls = List.of(() -> "fine", () -> {
            throw new IllegalStateException("boom");
        });

        assertThatThrownBy(() -> Concurrently.run(calls))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");
    }

    @Test
    void repeatRunsTheCallTheGivenNumberOfTimes() throws Exception {
        AtomicInteger runs = new AtomicInteger();

        List<Integer> results = Concurrently.repeat(7, runs::incrementAndGet);

        assertThat(results).hasSize(7);
        assertThat(runs).hasValue(7);
    }

    @Test
    void usesAtMostSixtyFourThreads() throws Exception {
        Set<String> threads = ConcurrentHashMap.newKeySet();
        List<Callable<Boolean>> calls = new ArrayList<>();
        for (int i = 0; i < 2 * MAX_THREADS; i++) {
            calls.add(() -> threads.add(Thread.currentThread().getName()));
        }

        Concurrently.run(calls);

        assertThat(threads).hasSizeLessThanOrEqualTo(MAX_THREADS);
    }
}
