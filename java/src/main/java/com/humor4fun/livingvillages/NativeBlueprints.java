package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.*;

/** One bounded server-wide generator. Saved jobs own results; workers own only JSON strings. */
final class NativeBlueprints {
  private static final Map<String, Work> WORK = new HashMap<>();
  private static ThreadPoolExecutor executor;
  private static ScheduledExecutorService deadlines;
  private static long timeoutMillis;

  private static class Work {
    final String input;
    final CompletableFuture<String> result = new CompletableFuture<>();
    final TemplateGenerator generator = new TemplateGenerator();
    Runnable task;

    Work(String input) {
      this.input = input;
    }
  }

  static synchronized void initialize() {
    initialize(30_000);
  }

  // Package-private shorter deadlines let tests exercise the real admission/timeout path.
  static synchronized void initialize(long deadlineMillis) {
    if (deadlineMillis < 1)
      throw new IllegalArgumentException("Positive blueprint deadline required");
    if (executor != null && !executor.isShutdown()) return;
    timeoutMillis = deadlineMillis;
    executor =
        new ThreadPoolExecutor(
            1,
            1,
            30,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8),
            r -> {
              Thread t = new Thread(r, "Living Villages blueprints");
              t.setDaemon(true);
              return t;
            });
    executor.allowCoreThreadTimeOut(true);
    deadlines =
        Executors.newSingleThreadScheduledExecutor(
            r -> {
              Thread t = new Thread(r, "Living Villages blueprint timeout");
              t.setDaemon(true);
              return t;
            });
  }

  static synchronized boolean request(String token, String input, Runnable checkpoint) {
    if (executor == null || executor.isShutdown()) return false;
    if (WORK.containsKey(token)) return WORK.get(token).input.equals(input);
    if (WORK.size() >= 9) return false;
    // The callback runs on the calling server thread, before any transient work exists.
    // Failed persistence leaves no admission behind; a retry must checkpoint again.
    checkpoint.run();
    Work work = new Work(input);
    try {
      ScheduledExecutorService clock = deadlines;
      long duration = timeoutMillis;
      work.task =
          () -> {
            if (work.result.isCancelled()) return;
            ScheduledFuture<?> timeout = null;
            try {
              timeout =
                  clock.schedule(
                      () -> {
                        work.result.completeExceptionally(
                            new TimeoutException(
                                "Blueprint generation timed out; retry the saved seed"));
                        work.generator.close();
                      },
                      duration,
                      TimeUnit.MILLISECONDS);
              work.result.complete(work.generator.generate(input));
            } catch (Exception ex) {
              work.result.completeExceptionally(ex);
            } finally {
              if (timeout != null) timeout.cancel(false);
              work.generator.close();
            }
          };
      executor.execute(work.task);
      WORK.put(token, work);
      return true;
    } catch (RejectedExecutionException full) {
      return false;
    }
  }

  static synchronized JsonObject take(String token, String input) {
    Work work = WORK.get(token);
    if (work == null || !work.input.equals(input) || !work.result.isDone()) return null;
    WORK.remove(token);
    return JsonParser.parseString(work.result.join()).getAsJsonObject();
  }

  /** Drop transient work while leaving the world's persisted intent untouched. */
  static synchronized void cancel(String token) {
    Work work = WORK.remove(token);
    if (work == null) return;
    work.result.cancel(false);
    if (executor != null && work.task != null) executor.remove(work.task);
    if (deadlines != null && !deadlines.isShutdown()) deadlines.execute(work.generator::close);
  }

  static void unload(JsonObject town) {
    if (!town.has("job")) return;
    JsonObject job = town.getAsJsonObject("job");
    if (Set.of("generating", "pricing").contains(job.get("phase").getAsString())
        && job.has("request")) cancel(job.get("request").getAsString());
  }

  static synchronized void shutdown() {
    for (Work work : WORK.values()) {
      work.result.cancel(false);
      deadlines.execute(work.generator::close);
    }
    WORK.clear();
    if (executor != null) executor.shutdownNow();
    if (deadlines != null) deadlines.shutdown();
    try {
      if (executor != null) executor.awaitTermination(5, TimeUnit.SECONDS);
      if (deadlines != null) deadlines.awaitTermination(5, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  static String coordinate(JsonArray cell) {
    return cell.get(0) + "," + cell.get(1) + "," + cell.get(2);
  }

  static JsonArray reorderBefore(JsonObject previous, JsonObject current, JsonArray before) {
    Map<String, JsonElement> byCell = new HashMap<>();
    var old = previous.getAsJsonArray("blocks");
    if (old.size() != before.size())
      throw new IllegalStateException("Incomplete saved survey; retry required");
    for (int i = 0; i < old.size(); i++)
      byCell.put(coordinate(old.get(i).getAsJsonArray()), before.get(i));
    JsonArray result = new JsonArray();
    for (JsonElement e : current.getAsJsonArray("blocks")) {
      var value = byCell.get(coordinate(e.getAsJsonArray()));
      if (value == null)
        throw new IllegalStateException("Seeded footprint changed; saved survey retained");
      result.add(value);
    }
    if (result.size() != before.size())
      throw new IllegalStateException("Seeded footprint changed; saved survey retained");
    return result;
  }

  private NativeBlueprints() {}
}
