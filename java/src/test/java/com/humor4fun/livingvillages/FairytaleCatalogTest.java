package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

class FairytaleCatalogTest {
  private static final String TYPE = "mega_neuschwanstein";

  @Test
  void activeMenuAndHistoricalFileLookupStaySeparate() {
    var active = NativeCatalog.layouts().stream()
        .filter(row -> row.get("id").getAsString().equals(TYPE)).toList();
    assertEquals(3, active.size());
    assertTrue(active.stream().allMatch(row -> row.get("variant").getAsString().endsWith("_roof2")));
    assertTrue(NativeCatalog.find(TYPE, null).get("variant").getAsString().endsWith("_roof2"));
    for (String composition : List.of("heritage", "terraces", "grand")) {
      String variant = TYPE + "_" + composition;
      String file = TYPE + "--" + variant + ".json.gz";
      var row = NativeCatalog.byFile(file);
      assertEquals(variant, row.get("variant").getAsString());
      assertEquals(row, NativeCatalog.find(TYPE, variant));
      assertFalse(NativeCatalog.layouts().contains(row));
      assertEquals(variant, NativeCatalog.template(row).get("variant").getAsString());
    }
    assertThrows(IllegalArgumentException.class, () -> NativeCatalog.byFile("missing-layout.json.gz"));
  }

  @Test
  void publishedNativePayloadsRemainByteIdentical() throws Exception {
    var baseline = JsonParser.parseString(Files.readString(Path.of("..", "tests", "fairytale-roof-legacy.json")))
        .getAsJsonObject().getAsJsonObject("native");
    for (var expected : baseline.entrySet()) {
      String file = expected.getKey();
      try (var source = getClass().getResourceAsStream("/data/living_villages/catalog/" + file)) {
        assertNotNull(source, "Old native filename is still exported: " + file);
        byte[] bytes = new GZIPInputStream(source).readAllBytes();
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertEquals(expected.getValue().getAsJsonObject().get("sha256").getAsString(), digest, file);
        assertEquals(digest, NativeCatalog.byFile(file).get("hash").getAsString());
      }
    }
  }

  @Test
  void oldJobsWithoutProjectOrVariantSnapshotsRetainCursorAndStockedClaims() {
    String file = TYPE + "--" + TYPE + "_heritage.json.gz";
    JsonObject town = new JsonObject();
    town.addProperty("project", file);
    town.add("residents", new JsonArray());
    var job = JsonParser.parseString("{\"phase\":\"building\",\"cursor\":43123,\"before\":[0,1],\"beforePalette\":[\"minecraft:air\",\"minecraft:dirt\"],\"stocked\":[\"17_24_20\"]}").getAsJsonObject();
    var beforeCells = new JsonArray();
    for (int i = 0; i < 86387; i++) beforeCells.add(i == 43123 ? 1 : 0);
    job.add("before", beforeCells);
    town.add("job", job);
    JsonObject before = town.deepCopy();
    var state = new SettlementState();
    state.towns.add(town);
    var restored = SettlementState.read(state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
    town = restored.towns.get(0).getAsJsonObject();
    job = town.getAsJsonObject("job");
    assertEquals(before, town, "Native reload retains the original pending snapshot");
    var project = SettlementRuntime.project(town);
    assertEquals(file, project.get("file").getAsString());
    assertEquals(TYPE + "_heritage", project.get("variant").getAsString());
    var template = NativeCatalog.template(project);
    assertEquals(86387, template.getAsJsonArray("blocks").size());
    assertEquals(before, town, "Lookup must not reset a placement cursor, before-image or stocked claims");
    // Saved project/template snapshots take precedence even if optional variant metadata is absent.
    project.remove("variant");
    job.add("project", project.deepCopy());
    job.add("template", template.deepCopy());
    var saved = town.deepCopy();
    assertEquals(project, SettlementRuntime.project(town));
    assertEquals(saved, town);
    assertEquals(template.getAsJsonArray("blocks").get(43123), job.getAsJsonObject("template").getAsJsonArray("blocks").get(job.get("cursor").getAsInt()));
  }
}
