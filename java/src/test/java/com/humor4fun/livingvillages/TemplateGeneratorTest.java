package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;

class TemplateGeneratorTest {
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
            NativeBlueprints.request(
                "test-" + i, "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":42}"));
      assertFalse(NativeBlueprints.request("overflow", "{}"));
      assertFalse(
          NativeBlueprints.request("test-0", "{\"layoutSeed\":43}"),
          "A token cannot adopt a different seed");
      NativeBlueprints.cancel("test-0");
      assertNull(NativeBlueprints.take("test-0", "{}"), "Cancelled results cannot be admitted");
    } finally {
      NativeBlueprints.shutdown();
    }
    assertFalse(NativeBlueprints.request("after-shutdown", "{}"));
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
        assertTrue(NativeBlueprints.request("saved-request", input));
        assertTrue(
            NativeBlueprints.request("saved-request", input),
            "Repeated polling reuses one request");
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
      assertTrue(
          NativeBlueprints.request("saved-request", input),
          "Restart queues the identical saved intent");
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
