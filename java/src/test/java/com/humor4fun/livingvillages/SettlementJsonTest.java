package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SettlementJsonTest {
  private static JsonObject read(byte[] bytes) {
    return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
  }

  @Test
  void explicitPaletteNullsSurviveFullFrozenGraphEquality() {
    var local = new JsonObject();local.addProperty("version", 1);
    local.add("flower", JsonNull.INSTANCE);local.addProperty("water", false);
    var palette = new JsonObject();palette.add("local", local);
    var template = new JsonObject();template.add("sourcePalette", palette.deepCopy());
    var job = new JsonObject();job.add("palette", palette);job.add("template", template);
    var unknown = new JsonObject();unknown.addProperty("futureVersion", 27);
    unknown.add("futureExplicitNull", JsonNull.INSTANCE);unknown.addProperty("futureValue", "preserve me");
    job.add("unknownFutureField", unknown);
    var town = new JsonObject();town.addProperty("id", "actual-fixture-shape");town.add("job", job);
    town.add("unknownFutureTownField", unknown.deepCopy());
    var towns = new JsonArray();towns.add(town);
    var root = new JsonObject();root.addProperty("schema", 1);root.add("towns", towns);
    var frozen = root.deepCopy();
    assertNotEquals(frozen, JsonParser.parseString(new Gson().toJson(root)), "Old durable encoder reproduces the null-loss defect");
    var restored = read(SettlementJson.encode(root));
    assertEquals(frozen, restored, "Compare the entire frozen graph, not selected fields");
    var savedJob = restored.getAsJsonArray("towns").get(0).getAsJsonObject().getAsJsonObject("job");
    assertTrue(savedJob.getAsJsonObject("palette").getAsJsonObject("local").get("flower").isJsonNull());
    assertTrue(savedJob.getAsJsonObject("template").getAsJsonObject("sourcePalette").getAsJsonObject("local").get("flower").isJsonNull());
    assertFalse(savedJob.getAsJsonObject("palette").getAsJsonObject("local").has("absent"));
    assertEquals(unknown, savedJob.get("unknownFutureField"), "Unknown nested fields are durable, not filtered by known keys");
    var savedTown = restored.getAsJsonArray("towns").get(0).getAsJsonObject();
    assertEquals(unknown, savedTown.get("unknownFutureTownField"), "Unknown town fields survive encoding");
    assertTrue(savedTown.getAsJsonObject("unknownFutureTownField").get("futureExplicitNull").isJsonNull());
    assertFalse(savedTown.has("absentFutureTownField"), "Absent is not normalized into an explicit null");
    assertEquals(frozen, root, "Encoding does not normalize or strip the live graph");
  }

  @Test
  void allDurableDomainsRetainNestedNullsAndNativeAddresses() {
    var root = new JsonObject();root.addProperty("schema", 1);
    for (String key : new String[]{"towns", "clinicCooldowns", "placedLogs", "serviceOrders", "routes", "routeReceipts"}) {
      var value = new JsonObject();value.add("explicit", JsonNull.INSTANCE);
      value.addProperty("address", -3893235219136938040L);
      value.addProperty("text", "Grain 🌾 / " + (char) 0 + " / flour");
      var array = new JsonArray();array.add(1);array.add(JsonNull.INSTANCE);array.add("last");
      value.add("ordered", array);
      if (java.util.Set.of("towns", "placedLogs", "serviceOrders").contains(key)) {
        var entries = new JsonArray();entries.add(value);root.add(key, entries);
      } else root.add(key, value);
    }
    assertEquals(root.deepCopy(), read(SettlementJson.encode(root)));
    assertEquals(-3893235219136938040L, read(SettlementJson.encode(root)).getAsJsonArray("serviceOrders").get(0).getAsJsonObject().get("address").getAsLong());
  }

  @Test
  void legacyGraphsWithoutExplicitNullsKeepTheSameEncodedBytes() {
    var root = JsonParser.parseString("{\"schema\":1,\"towns\":[{\"id\":\"old\",\"bank\":12}],\"serviceOrders\":[]}").getAsJsonObject();
    assertArrayEquals(new Gson().toJson(root).getBytes(StandardCharsets.UTF_8), SettlementJson.encode(root));
    assertArrayEquals(SettlementJson.encode(root), SettlementJson.encode(root));
    var ordinary = new JsonObject();ordinary.add("null", JsonNull.INSTANCE);
    assertEquals("{}", new Gson().toJson(ordinary), "No global Gson/catalog policy change");
  }

  // Bounded source-only invocation of these same fixture methods; not a native
  // engine/JUnit discovery result. Ordinary unit discovery still uses @Test.
  public static void main(String[] args) {
    var tests = new SettlementJsonTest();
    tests.explicitPaletteNullsSurviveFullFrozenGraphEquality();
    tests.allDurableDomainsRetainNestedNullsAndNativeAddresses();
    tests.legacyGraphsWithoutExplicitNullsKeepTheSameEncodedBytes();
    System.out.println("PASS 3 durable settlement JSON fixture methods; no Minecraft/NBT engine execution.");
  }
}
