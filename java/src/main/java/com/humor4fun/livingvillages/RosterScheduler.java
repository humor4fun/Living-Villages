package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** A visit consumes a slot even when its native entity is unloaded or blocked. */
final class RosterScheduler {
  record Visit(JsonObject town, JsonObject resident) {}

  private int town;
  private final Map<JsonObject, Integer> residents = new IdentityHashMap<>();

  Visit next(JsonArray towns) {
    for (int n = 0; n < towns.size(); n++) {
      var t = towns.get(Math.floorMod(town++, towns.size())).getAsJsonObject();
      var roster = t.getAsJsonArray("residents");
      if (roster.isEmpty()) continue;
      int index = Math.floorMod(residents.getOrDefault(t, 0), roster.size());
      residents.put(t, index + 1);
      return new Visit(t, roster.get(index).getAsJsonObject());
    }
    return null;
  }
}
