package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NativeFactionsTest {
  private JsonObject town(String faction) {
    JsonObject t = new JsonObject();
    if (faction != null) t.addProperty("faction", faction);
    return t;
  }

  @Test
  void oldSavesStayFriendlyAndRoutesRejectOpposingOrDefeatedTowns() {
    var old = town(null);
    var friendly = town("friendly");
    var hostile = town("pillager");
    NativeFactions.validate(old);
    assertFalse(NativeFactions.hostile(old));
    assertTrue(NativeFactions.compatible(old, friendly));
    assertFalse(NativeFactions.compatible(old, hostile));
    assertThrows(IllegalArgumentException.class, () -> NativeFactions.requireFriendly(hostile));
    var other = town("pillager");
    assertTrue(NativeFactions.compatible(hostile, other));
    other.addProperty("defeated", true);
    assertFalse(NativeFactions.compatible(hostile, other));
    assertThrows(IllegalArgumentException.class, () -> NativeFactions.validate(town("other")));
  }

  @Test
  void foundersAreUniqueStableIdentitiesAndInvalidSavesFailClosed() {
    var t = town("pillager");
    var ids = new JsonArray();
    String uuid = UUID.randomUUID().toString();
    ids.add(uuid);
    t.add("founders", ids);
    NativeFactions.validate(t);
    assertEquals(t, JsonParser.parseString(t.toString()));
    ids.add(uuid);
    assertThrows(IllegalArgumentException.class, () -> NativeFactions.validate(t));
    var neutral = town("friendly");
    neutral.addProperty("defeated", false);
    assertThrows(IllegalArgumentException.class, () -> NativeFactions.validate(neutral));
  }

  private static String sha256(String value) throws Exception {
    return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  @Test
  void actualInterpreterGeneratesSharedHostileStyleWithoutMutatingNeutralRequests()
      throws Exception {
    try (var generator = new TemplateGenerator()) {
      var input =
          "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":42,\"faction\":\"pillager\"}";
      JsonArray references;
      var fixtureResource=NativeFactionsTest.class.getResource("/data/living_villages/catalog/faction-fixtures.json");
      assertNotNull(fixtureResource,"Exact-input shared Node references must be freshly exported with the generator");
      try(var stream=fixtureResource.openStream()) {
        byte[] bytes=stream.readAllBytes();
        System.err.println("Native faction Node references="+fixtureResource+" SHA256="+java.util.HexFormat.of().formatHex(
            java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
        references=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
      }
      assertEquals(2,references.size(),"Both exact hostile and friendly request strings have Node references");
      var hostileReference=references.asList().stream().map(JsonElement::getAsJsonObject)
          .filter(reference->reference.get("input").getAsString().equals(input)).findFirst().orElseThrow();
      String friendlyInput=input.replace("pillager","friendly");
      var friendlyReference=references.asList().stream().map(JsonElement::getAsJsonObject)
          .filter(reference->reference.get("input").getAsString().equals(friendlyInput)).findFirst().orElseThrow();
      String actual = generator.generate(input);
      var hostile = JsonParser.parseString(actual).getAsJsonObject();
      var canonicalBuilding = hostile.deepCopy();
      var reinforcement = canonicalBuilding.remove("reinforcement");
      String actualHash=sha256(actual),canonicalHash=sha256(canonicalBuilding.toString());
      String currentNodeHash=hostileReference.get("sha256").getAsString();
      assertEquals("90ad039d3182f2370d606faa324eddb983971edb9fc56159ec2c174abb1c25c1",currentNodeHash,"Source-bound exact-input Node fixture includes the independently verified additive bill");
      String canonicalNodeHash="1ef346f1096d852bf4ccd6304691ad6a10ea9cb4069ce26d41b8190d1695e99b";
      var resource=TemplateGenerator.class.getResource("/data/living_villages/catalog/generator.js");
      assertNotNull(resource,"Identify the same bundled source used by the real interpreter");
      try(var stream=resource.openStream()) {
        System.err.println("Native faction origin="+resource+" generatorSHA256="+java.util.HexFormat.of().formatHex(
            java.security.MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes()))
            +" request="+input+" outputSHA256="+actualHash+" canonicalBuildingSHA256="+canonicalHash
            +" reinforcement="+reinforcement);
      }
      if(!currentNodeHash.equals(actualHash)||!canonicalNodeHash.equals(canonicalHash)) {
        // Preserve the full actual palette/indexed block map and all non-block fields.
        // The original archive had only a digest, which cannot localize a materialization mismatch.
        System.err.println("Native faction actual materialization="+actual);
        var typeCounts=new java.util.TreeMap<String,Integer>();
        for(var cell:hostile.getAsJsonArray("blocks")) {
          var block=cell.getAsJsonArray();String type=hostile.getAsJsonArray("palette").get(block.get(3).getAsInt()).getAsString();
          typeCounts.merge(type,1,Integer::sum);
        }
        System.err.println("Native faction actual native-state counts="+typeCounts);
      }
      // Public reinforcement is an additive, exact bill, not a change to the canonical building.
      // Keep BOTH complete current Node bytes and the original canonical Node hash strict.
      assertEquals(hostileReference.get("output").getAsString(),actual,"Full byte-for-byte exact-input Node/Graal equality including all block types and components");
      assertEquals(currentNodeHash,actualHash,"Exact full shared Node output including public reinforcement");
      assertEquals(canonicalNodeHash,hostileReference.get("canonicalBuildingSha256").getAsString(),"Node itself retains the original canonical building hash");
      assertEquals(hostileReference.get("reinforcement"),reinforcement,"Graal retains every shared Node bill field");
      assertEquals(canonicalNodeHash,canonicalHash,"Exact original shared Node building output, not just a style marker");
      assertEquals(JsonParser.parseString("{\"points\":1519,\"needs\":{\"logs\":14,\"minecraft:cobblestone\":111}}"),
          reinforcement,"Exact hostile shared bill: additional authored-cell budget and ten-percent full material cost");
      assertEquals(
          "pillager_v1", hostile.getAsJsonObject("sourcePalette").get("theme").getAsString());
      assertTrue(
          hostile.getAsJsonArray("palette").asList().stream()
              .anyMatch(e -> e.getAsString().startsWith("living_villages:pillager_standard")));
      String friendlyActual=generator.generate(friendlyInput);
      if(!friendlyReference.get("output").getAsString().equals(friendlyActual))
        System.err.println("Native faction friendly actual materialization="+friendlyActual);
      assertEquals(friendlyReference.get("output").getAsString(),friendlyActual,"Full byte-for-byte exact-input friendly Node/Graal equality");
      assertEquals(friendlyReference.get("sha256").getAsString(),sha256(friendlyActual),"Exact friendly Node output hash");
      var neutral=JsonParser.parseString(friendlyActual).getAsJsonObject();
      assertEquals(friendlyReference.get("reinforcement"),neutral.get("reinforcement"),"Friendly bill remains the same full shared recipe cost");
      assertFalse(neutral.getAsJsonObject("sourcePalette").has("theme"));
      assertEquals(hostile, JsonParser.parseString(generator.generate(input)));
    }
  }
}
