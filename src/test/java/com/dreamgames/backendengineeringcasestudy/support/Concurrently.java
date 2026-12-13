package com.dreamgames.backendengineeringcasestudy.support;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class Concurrently {

    private static final long TIMEOUT_SECONDS = 30;
    private static final int MAX_THREADS = 64;

    private Concurrently() {}

    public static <T> List<T> repeat(int times, Callable<T> call) throws Exception {
        return run(Collections.nCopies(times, call));
    }

    // every call waits on one latch, so they start as close together as possible
    public static <T> List<T> run(List<Callable<T>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(calls.size(), MAX_THREADS));
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> call : calls) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            // one deadline for the whole batch, not 30 s per call
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(resultOf(future, deadline));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private static <T> T resultOf(Future<T> future, long deadline) throws Exception {
        try {
            return future.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw ex;
        }
    }
}
