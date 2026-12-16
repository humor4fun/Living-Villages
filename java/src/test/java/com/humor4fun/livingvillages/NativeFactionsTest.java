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

  @Test
  void actualInterpreterGeneratesSharedHostileStyleWithoutMutatingNeutralRequests()
      throws Exception {
    try (var generator = new TemplateGenerator()) {
      var input =
          "{\"id\":\"cottage\",\"variant\":\"parlor\",\"layoutSeed\":42,\"faction\":\"pillager\"}";
      String actual = generator.generate(input);
      assertEquals(
          "1ef346f1096d852bf4ccd6304691ad6a10ea9cb4069ce26d41b8190d1695e99b",
          java.util.HexFormat.of()
              .formatHex(
                  java.security.MessageDigest.getInstance("SHA-256")
                      .digest(actual.getBytes(java.nio.charset.StandardCharsets.UTF_8))),
          "Exact shared Node output, not just a style marker");
      var hostile = JsonParser.parseString(actual).getAsJsonObject();
      assertEquals(
          "pillager_v1", hostile.getAsJsonObject("sourcePalette").get("theme").getAsString());
      assertTrue(
          hostile.getAsJsonArray("palette").asList().stream()
              .anyMatch(e -> e.getAsString().startsWith("living_villages:pillager_standard")));
      var neutral =
          JsonParser.parseString(generator.generate(input.replace("pillager", "friendly")))
              .getAsJsonObject();
      assertFalse(neutral.getAsJsonObject("sourcePalette").has("theme"));
      assertEquals(hostile, JsonParser.parseString(generator.generate(input)));
    }
  }
}
