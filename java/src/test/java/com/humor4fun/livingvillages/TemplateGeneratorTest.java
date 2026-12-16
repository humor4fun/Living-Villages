package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;

class TemplateGeneratorTest {
  private static boolean request(String token, String input) {
    return NativeBlueprints.request(token, input, () -> {});
  }

  @Test
  void failedPersistenceCannotAdmitWorkAndRetryCheckpointsTheSameSavedIntent() {
    var checkpoints = new java.util.concurrent.atomic.AtomicInteger();
    var fail = new java.util.concurrent.atomic.AtomicBoolean(true);
    JsonObject town = new JsonObject(), job = new JsonObject(), project = new JsonObject();
    town.addProperty("id", "durable-town");
    job.addProperty("layoutSeed", 4294967295L);
    project.addProperty("id", "cottage");
    project.addProperty("variant", "parlor");
    SeededConstruction.begin(town, job, project, null);
    town.add("job", job);
    JsonObject savedIntent = town.deepCopy();
    String token = job.get("request").getAsString(),
        input = new Gson().toJson(job.get("generationInput"));
    Runnable checkpoint =
        () -> {
          checkpoints.incrementAndGet();
          assertEquals(
              savedIntent,
              town,
              "The chosen seed and request are stable at every persistence attempt");
          if (fail.get()) throw new IllegalStateException("Injected intent persistence failure");
        };
    NativeBlueprints.initialize();
    try {
      assertThrows(
          IllegalStateException.class, () -> NativeBlueprints.request(token, input, checkpoint));
      assertNull(
          NativeBlueprints.take(token, input),
          "Failed checkpoint cannot leave a queued or completed result");
      fail.set(false);
      assertTrue(
          NativeBlueprints.request(token, input, checkpoint),
          "The same saved intent can retry after persistence recovers");
      assertEquals(2, checkpoints.get(), "Retry performs its own checkpoint before admission");
      assertTrue(NativeBlueprints.request(token, input, checkpoint));
      assertEquals(2, checkpoints.get(), "Polling admitted work does not create another request");
      NativeBlueprints.unload(town);
      assertTrue(NativeBlueprints.request(token, input, checkpoint));
      assertEquals(
          3, checkpoints.get(), "Reload admission checkpoints the unchanged saved intent again");
      assertEquals(savedIntent, town);
    } finally {
      NativeBlueprints.shutdown();
    }
  }

  @Test
  void actualAdmissionDeadlineFailsRecoverablyAndTheSameIntentCanRetry() throws Exception {
    String token = "deadline-request",
        input = "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":4294967295}";
    var checkpoints = new java.util.concurrent.atomic.AtomicInteger();
    NativeBlueprints.initialize(1);
    try {
      assertTrue(NativeBlueprints.request(token, input, checkpoints::incrementAndGet));
      CompletionException timeout =
          assertThrows(
              CompletionException.class,
              () -> {
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (System.nanoTime() < end) {
                  JsonObject result = NativeBlueprints.take(token, input);
                  assertNull(
                      result,
                      "A timed-out request must not deliver a partial or seed-zero substitute");
                  Thread.sleep(5);
                }
                fail("The actual bounded admission deadline did not fire");
              });
      assertInstanceOf(TimeoutException.class, timeout.getCause());
    } finally {
      NativeBlueprints.shutdown();
    }
    NativeBlueprints.initialize();
    try {
      assertTrue(NativeBlueprints.request(token, input, checkpoints::incrementAndGet));
      assertEquals(
          2, checkpoints.get(), "Timeout retry checkpoints the identical seed/request again");
      NativeBlueprints.cancel(token);
      assertNull(NativeBlueprints.take(token, input), "A late result cannot escape cancellation");
    } finally {
      NativeBlueprints.shutdown();
    }
  }

  @Test
  void realJava21InterpreterMatchesSharedNodeFixtures() throws Exception {
    JsonArray fixtures;
    try (var source =
        TemplateGeneratorTest.class.getResourceAsStream(
            "/data/living_villages/catalog/parity-fixtures.json")) {
      fixtures =
          JsonParser.parseString(new String(source.readAllBytes(), StandardCharsets.UTF_8))
              .getAsJsonArray();
    }
    for (JsonElement e : fixtures) {
      var fixture = e.getAsJsonObject();
      try (var generator = new TemplateGenerator()) {
        String output = generator.generate(fixture.get("input").getAsString());
        String hash =
            java.util.HexFormat.of()
                .formatHex(
                    MessageDigest.getInstance("SHA-256")
                        .digest(output.getBytes(StandardCharsets.UTF_8)));
        assertEquals(fixture.get("sha256").getAsString(), hash, fixture.get("input").getAsString());
        assertTrue(output.length() < TemplateGenerator.MAX_OUTPUT);
      }
    }
  }

  @Test
  void guestHasNoHostFileNetworkOrPackageAccessAndCanActuallyBeStopped() throws Exception {
    try (var context = TemplateGenerator.newContext()) {
      assertEquals(
          "undefined,undefined,undefined,undefined,undefined",
          context
              .eval(
                  "js",
                  "[typeof Java,typeof load,typeof require,typeof fetch,typeof Polyglot].join(',')")
              .asString());
      for (String spec :
          java.util.List.of("file:///etc/passwd", "https://example.com/", "node:fs")) {
        context.eval(
            "js",
            "globalThis.denied=false;import("
                + new Gson().toJson(spec)
                + ").catch(()=>{globalThis.denied=true})");
        assertTrue(context.eval("js", "globalThis.denied").asBoolean());
      }
    }
    var context = TemplateGenerator.newContext();
    context.eval("js", "1"); // Finish lazy context initialization before the runaway loop.
    var executor = Executors.newSingleThreadExecutor();
    var entered = new CountDownLatch(1);
    try {
      var task =
          executor.submit(
              () -> {
                entered.countDown();
                context.eval("js", "while(true){}");
              });
      assertTrue(entered.await(5, TimeUnit.SECONDS));
      Thread.sleep(50);
      context.close(true);
      assertThrows(ExecutionException.class, () -> task.get(5, TimeUnit.SECONDS));
      assertTrue(
          task.isDone(), "Guest execution really terminates, leaving the bounded worker usable");
    } finally {
      context.close(true);
      executor.shutdownNow();
    }
  }

  @Test
  void oneBoundedQueueRejectsOverflowAndShutdownDiscardsLateResults() {
    NativeBlueprints.initialize();
    try {
      for (int i = 0; i < 9; i++)
        assertTrue(
            request("test-" + i, "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":42}"));
      assertFalse(request("overflow", "{}"));
      assertFalse(
          request("test-0", "{\"layoutSeed\":43}"), "A token cannot adopt a different seed");
      NativeBlueprints.cancel("test-0");
      assertNull(NativeBlueprints.take("test-0", "{}"), "Cancelled results cannot be admitted");
    } finally {
      NativeBlueprints.shutdown();
    }
    assertFalse(request("after-shutdown", "{}"));
  }

  @Test
  void repeatedUnloadResubmissionKeepsTheSavedRequestAndCannotAccumulateDuplicates() {
    JsonObject town = new JsonObject(), job = new JsonObject();
    job.addProperty("phase", "generating");
    job.addProperty("request", "saved-request");
    job.addProperty("layoutSeed", 4294967295L);
    town.add("job", job);
    String input = "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":4294967295}";
    JsonObject original = town.deepCopy();
    NativeBlueprints.initialize();
    try {
      for (int i = 0; i < 3; i++) {
        assertTrue(request("saved-request", input));
        assertTrue(request("saved-request", input), "Repeated polling reuses one request");
        NativeBlueprints.unload(town);
        assertEquals(
            original, town, "Unloading changes no persisted intent, request identity or seed");
        assertNull(
            NativeBlueprints.take("saved-request", input),
            "Late results are discarded after unload");
      }
    } finally {
      NativeBlueprints.shutdown();
    }
    NativeBlueprints.initialize();
    try {
      assertTrue(request("saved-request", input), "Restart queues the identical saved intent");
      NativeBlueprints.unload(town);
    } finally {
      NativeBlueprints.shutdown();
    }
    assertEquals(original, town);
  }

  @Test
  void surveyBeforeImagesFollowCoordinatesWhenLocalPaletteChangesPlacementOrder() {
    JsonObject old = new JsonObject(), next = new JsonObject();
    old.add("blocks", JsonParser.parseString("[[0,0,0,0],[1,0,0,1],[2,0,0,2]]"));
    next.add("blocks", JsonParser.parseString("[[2,0,0,0],[0,0,0,1],[1,0,0,2]]"));
    assertEquals(
        JsonParser.parseString("[12,10,11]"),
        NativeBlueprints.reorderBefore(
            old, next, JsonParser.parseString("[10,11,12]").getAsJsonArray()));
    next.add("blocks", JsonParser.parseString("[[3,0,0,0]]"));
    assertThrows(
        IllegalStateException.class,
        () ->
            NativeBlueprints.reorderBefore(
                old, next, JsonParser.parseString("[10,11,12]").getAsJsonArray()));
  }
}
