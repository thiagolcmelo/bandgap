package com.checkout.payment.gateway.fixtures;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Runs a task on many threads that all start at the same moment. */
public final class Concurrently {

  private static final int TIMEOUT_SECONDS = 30;

  /** What each thread does. The index tells them apart. */
  @FunctionalInterface
  public interface Task<T> {
    T run(int index) throws Exception;
  }

  private Concurrently() {}

  /** The results in index order. A task that throws fails the caller. */
  public static <T> List<T> run(int threads, Task<T> task) throws Exception {
    CyclicBarrier start = new CyclicBarrier(threads);
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    try {
      List<Future<T>> futures = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        int index = i;
        Callable<T> waitThenRun =
            () -> {
              start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
              return task.run(index);
            };
        futures.add(executor.submit(waitThenRun));
      }
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) {
        results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      }
      return results;
    } finally {
      executor.shutdownNow();
    }
  }
}
