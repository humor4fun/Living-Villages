package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PopulationTest {
  private JsonObject town(String id, int count) {
    var t = new JsonObject();
    t.addProperty("id", id);
    var residents = new JsonArray();
    for (int n = 0; n < count; n++) {
      var r = new JsonObject();
      r.addProperty("uuid", UUID.nameUUIDFromBytes((id + n).getBytes()).toString());
      r.addProperty("bed", n);
      residents.add(r);
    }
    t.add("residents", residents);
    return t;
  }

  @Test
  void unsupportedRosterShapesRemainRejectedWithoutChangingSavedData() {
    var missing = new JsonObject();
    for (var value : new JsonElement[] {JsonNull.INSTANCE, new JsonObject(), new JsonPrimitive(128)}) {
      var invalid = new JsonObject();
      invalid.add("residents", value);
      var before = invalid.deepCopy();
      assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(invalid));
      assertEquals(before, invalid);
    }
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(missing));
    assertFalse(missing.has("residents"), "Validation must not silently create or discard a roster");
    var oversized = town("oversized", 129);
    var before = oversized.deepCopy();
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(oversized));
    assertEquals(before, oversized);
  }

  @Test
  void lowerSavedTargetsAndFullRostersRemainIndependent() {
    var t = town("first", 128);
    assertEquals(128, SettlementPopulation.target(t));
    for (int target : SettlementPopulation.TARGETS) {
      t.addProperty("populationLimit", target);
      var loaded = JsonParser.parseString(t.toString()).getAsJsonObject();
      SettlementPopulation.validate(loaded);
      assertEquals(target, SettlementPopulation.target(loaded));
      assertEquals(128, loaded.getAsJsonArray("residents").size());
    }
    t.addProperty("populationLimit", 500);
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(t));
    t.addProperty("populationLimit", 32.5);
    assertThrows(IllegalArgumentException.class, () -> SettlementPopulation.validate(t));
    assertThrows(
        IllegalArgumentException.class, () -> SettlementPopulation.validate(town("large", 129)));
  }

  @Test
  void fairBoundedVisitsReachTwoFullTownsEvenWhenEveryTickStopsEarly() {
    var towns = new JsonArray();
    towns.add(town("first", 128));
    towns.add(town("second", 128));
    String before = towns.toString();
    var scheduler = new RosterScheduler();
    Set<String> visited = new HashSet<>();
    for (int tick = 0; tick < 32; tick++) {
      int first = 0;
      for (int n = 0; n < WorkerEngine.VISITS_PER_TICK; n++) {
        var visit = scheduler.next(towns);
        if (visit.town().get("id").getAsString().equals("first")) first++;
        visited.add(visit.resident().get("uuid").getAsString());
      }
      assertEquals(4, first);
    }
    assertEquals(256, visited.size());
    visited.clear();
    for (int tick = 0; tick < 256; tick++)
      visited.add(scheduler.next(towns).resident().get("uuid").getAsString());
    assertEquals(256, visited.size());
    assertEquals(before, towns.toString());
    assertNull(new RosterScheduler().next(new JsonArray()));
  }
}
