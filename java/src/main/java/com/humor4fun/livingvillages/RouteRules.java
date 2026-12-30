package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Edition-independent, bounded route/save contract. Coordinates are native packed positions. */
public final class RouteRules {
  public static final int TRAIL_LENGTH = 1024,
      TRAILS = 48,
      SITES = 24,
      SITES_PER_TOWN = 12,
      BRIDGES = 512,
      ROADS = 276,
      ROAD_LENGTH = 8192,
      BRIDGE_LENGTH = 4096,
      TEAMS = 2;
  public static final Map<String, Integer> KIT;

  static {
    var kit = new LinkedHashMap<String, Integer>();
    kit.put("oak_log", 64);
    kit.put("cobblestone", 128);
    kit.put("bread", 32);
    kit.put("white_wool", 24);
    kit.put("chest", 1);
    for (String tool : List.of("pickaxe", "axe", "shovel", "hoe")) kit.put("iron_" + tool, 1);
    kit.put("torch", 16);
    kit.put("wheat_seeds", 16);
    kit.put("oak_sapling", 8);
    kit.put("water_bucket", 2);
    KIT = Collections.unmodifiableMap(kit);
  }

  public static JsonObject empty() {
    var r = new JsonObject();
    r.addProperty("version", 1);
    for (String k : List.of("trails", "sites", "roads", "teams")) r.add(k, new JsonArray());
    return r;
  }

  public static void validate(JsonObject root) {
    if (!root.has("version")
        || !root.get("version").isJsonPrimitive()
        || !root.get("version").getAsJsonPrimitive().isNumber()
        || root.get("version").getAsBigDecimal().compareTo(java.math.BigDecimal.ONE) != 0)
      throw new IllegalArgumentException("Unsupported route save; preserving data");
    for (var limit :
        Map.of("trails", TRAILS, "sites", SITES, "roads", ROADS, "teams", TEAMS).entrySet()) {
      var rows = root.getAsJsonArray(limit.getKey());
      if (rows == null || rows.size() > limit.getValue())
        throw new IllegalArgumentException("Route record limit");
      var ids = new HashSet<String>();
      for (var e : rows) {
        var r = e.getAsJsonObject();
        if (!ids.add(r.get("id").getAsString()))
          throw new IllegalArgumentException("Duplicate route identity");
        if(r.has("survey"))ExplorerEvidence.validate(r.getAsJsonObject("survey"),r.getAsJsonArray("points").size());
        if (limit.getKey().equals("roads")) {
          for (var field : List.of("traffic","inspections","damageReports","probe","patrolTurn")) {
            if (!r.has(field)) continue;
            var value = r.get(field);
            int max = field.equals("traffic") ? 255 : field.equals("probe") ? 262143 : 65535;
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                || !value.getAsString().matches("0|[1-9][0-9]{0,5}") || value.getAsInt() > max)
              throw new IllegalArgumentException("Invalid saved road inspection counter");
          }
          if (r.has("patrol") != r.has("patrolUntil") || r.has("patrol")
              && (!r.get("patrol").isJsonPrimitive() || !r.get("patrol").getAsJsonPrimitive().isString()
                  || !r.get("patrol").getAsString().matches("[0-9a-fA-F-]{36}")
                  || !r.get("patrolUntil").isJsonPrimitive()
                  || !r.get("patrolUntil").getAsJsonPrimitive().isNumber()
                  || !r.get("patrolUntil").getAsString().matches("[0-9]{1,18}")))
            throw new IllegalArgumentException("Invalid saved road crew claim");
          if (r.has("damageAt") && (!r.has("tiles") || !r.get("tiles").isJsonArray()
              || r.getAsJsonArray("tiles").asList().stream()
                  .noneMatch(tile -> tile.getAsJsonObject().get("at").equals(r.get("damageAt")))))
            throw new IllegalArgumentException("Inspection damage outside the saved road");
        }
        if (r.has("points")
            && (r.getAsJsonArray("points").isEmpty()
                || r.getAsJsonArray("points").size()
                    > (limit.getKey().equals("trails") ? TRAIL_LENGTH : ROAD_LENGTH)))
          throw new IllegalArgumentException("Route point budget");
      }
    }
  }

  /** Same stepped arch as bridge-geometry.js, with three clear walking lanes. */
  public static int bridgeY(int from, int to, int length, int n) {
    int rise = Math.min(4, (length - Math.abs(to - from)) / 2);
    return Math.min(Math.max(from, to) + rise, Math.min(from + n, to + length - n));
  }

  public static String direction(int dx, int dz) {
    return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? "E" : "W" : dz > 0 ? "S" : "N";
  }

  private RouteRules() {}
}
