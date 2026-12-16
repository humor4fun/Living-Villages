package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;

/** Server-thread admission of pure generator results into the persisted construction journal. */
final class SeededConstruction {
  static void begin(JsonObject town, JsonObject job, JsonObject project, JsonObject observations) {
    JsonObject input = new JsonObject();
    input.add("id", project.get("id"));
    input.addProperty("faction", NativeFactions.faction(town));
    input.add("variant", project.get("variant"));
    input.add("layoutSeed", job.get("layoutSeed"));
    if (job.has("moatControlsVersion")) input.add("moatControlsVersion", job.get("moatControlsVersion"));
    input.addProperty("decorVersion", 3);
    input.add("villageId", town.get("id"));
    input.addProperty("special", project.has("special") && project.get("special").getAsBoolean());
    if (observations != null) input.add("observations", observations);
    job.add("generationInput", input);
    job.addProperty("request", UUID.randomUUID().toString());
    job.addProperty("phase", observations == null ? "generating" : "pricing");
    job.addProperty(
        "status",
        observations == null
            ? "Preparing the saved layout seed"
            : "Verifying local materials and the exact shared bill");
  }

  static boolean poll(ServerWorld world, JsonObject town, JsonObject job) {
    if (job.has("generationError")) return false;
    String token = job.get("request").getAsString(),
        input = NativeCatalog.JSON.toJson(job.get("generationInput"));
    if (!NativeBlueprints.request(
        token, input, () -> SettlementState.get(world).checkpoint(world))) {
      job.addProperty("status", "Blueprint queue busy; the saved layout seed is waiting");
      return false;
    }
    JsonObject result;
    try {
      result = NativeBlueprints.take(token, input);
    } catch (RuntimeException ex) {
      fail(world, job, ex);
      return false;
    }
    if (result == null) return false;
    // No callback captures a world. Polling checks the current persisted intent.
    if (town.getAsJsonObject("job") != job) return false;
    try {
      validate(result, job.getAsJsonObject("generationInput"));
      if (job.get("phase").getAsString().equals("pricing")) {
        JsonArray before =
            NativeBlueprints.reorderBefore(
                job.getAsJsonObject("template"), result, job.getAsJsonArray("before"));
        job.add("before", before);
        job.add("needs", result.get("needs").deepCopy());
        job.add("palette", result.get("sourcePalette").deepCopy());
        job.addProperty("phase", "funding");
        job.addProperty("since", world.getTime());
        job.addProperty("cursor", 0);
        job.addProperty("status", "Local plot surveyed; waiting for shared materials");
      } else {
        job.addProperty("phase", "survey");
        job.addProperty("status", "Surveying a clear local plot");
      }
      job.add("template", result);
      job.remove("generationInput");
      job.remove("request");
      SettlementState.get(world).checkpoint(world);
      return true;
    } catch (RuntimeException ex) {
      fail(world, job, ex);
      return false;
    }
  }

  private static void fail(ServerWorld world, JsonObject job, RuntimeException ex) {
    job.addProperty("generationError", true);
    job.addProperty(
        "status",
        "Blueprint waits: "
            + ex.getMessage()
            + ". Use Retry; the saved seed and supplies are kept.");
    SettlementState.get(world).checkpoint(world);
  }

  static void validate(JsonObject result, JsonObject input) {
    for (String key : List.of("id", "variant", "layoutSeed", "decorVersion"))
      if (!result.get(key).equals(input.get(key)))
        throw new IllegalArgumentException("Blueprint intent mismatch");
    if (input.has("faction")
        && input.get("faction").getAsString().equals("pillager")
        && (!result.has("sourcePalette")
            || !result.getAsJsonObject("sourcePalette").has("theme")
            || !result
                .getAsJsonObject("sourcePalette")
                .get("theme")
                .getAsString()
                .equals("pillager_v1")))
      throw new IllegalArgumentException("Hostile blueprint style mismatch");
    int width = result.get("width").getAsInt(),
        depth = result.get("depth").getAsInt(),
        height = result.get("height").getAsInt();
    if (width < 1 || depth < 1 || height < 1 || width > 128 || depth > 128 || height > 256)
      throw new IllegalArgumentException("Blueprint dimensions exceed safe limits");
    var palette = result.getAsJsonArray("palette");
    for (JsonElement type : palette) NativeCatalog.state(type.getAsString());
    var blocks = result.getAsJsonArray("blocks");
    if (blocks.size() > 90000)
      throw new IllegalArgumentException("Blueprint cells exceed safe limit");
    Set<String> coordinates = new HashSet<>();
    for (JsonElement e : blocks) {
      var b = e.getAsJsonArray();
      if (b.size() != 4
          || b.get(0).getAsInt() < 0
          || b.get(0).getAsInt() >= width
          || b.get(1).getAsInt() < 0
          || b.get(1).getAsInt() >= height
          || b.get(2).getAsInt() < 0
          || b.get(2).getAsInt() >= depth
          || b.get(3).getAsInt() < 0
          || b.get(3).getAsInt() >= palette.size()
          || !coordinates.add(NativeBlueprints.coordinate(b)))
        throw new IllegalArgumentException("Invalid blueprint cell");
    }
  }

  static BlockState state(JsonObject template, String encoded, JsonObject palette) {
    return template.has("nativeSnapshot")
        ? NativeCatalog.state(encoded)
        : NativePalette.apply(encoded, palette);
  }

  private SeededConstruction() {}
}
