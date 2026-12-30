package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.util.math.BlockPos;

/** Directed, verified itinerary. A relay never authorizes jumping a disconnected gap. */
final class CaravanItinerary {
  record Path(List<String> legs, List<BlockPos> points, String target) {}

  static boolean verified(JsonObject road) {
    return road != null
        && road.has("ready")
        && road.get("ready").getAsBoolean()
        && !road.has("prepared")
        && !road.has("pending")
        && !(road.has("dirty") && road.get("dirty").getAsBoolean());
  }

  /** Saved JSON lookup only: never initialize WorkerRoutes and its live block registries. */
  static JsonObject find(JsonArray records, String id) {
    return records.asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(record -> record.get("id").getAsString().equals(id))
        .findFirst()
        .orElse(null);
  }

  static Path connect(JsonArray roads, List<String> legs, String origin) {
    if (legs.isEmpty() || legs.size() > 24 || new HashSet<>(legs).size() != legs.size())
      throw new IllegalArgumentException("Choose 1–24 distinct connected verified roads");
    List<BlockPos> result = new ArrayList<>();
    String at = origin;
    for (String id : legs) {
      var road = find(roads, id);
      if (!verified(road)) throw new IllegalArgumentException("Finish/repair road " + id);
      String from = road.get("from").getAsString(), to = road.get("to").getAsString();
      if (!at.equals(from) && !at.equals(to))
        throw new IllegalArgumentException("Road is not connected to this itinerary");
      var points = new ArrayList<BlockPos>();
      for (var e : road.getAsJsonArray("points")) points.add(BlockPos.fromLong(e.getAsLong()));
      if (at.equals(to)) Collections.reverse(points);
      if (points.isEmpty()) throw new IllegalArgumentException("Road has no saved waypoints");
      if (!result.isEmpty()) {
        var p = result.getLast();
        var end = points.getFirst();
        if (Math.abs(p.getX() - end.getX()) + Math.abs(p.getZ() - end.getZ()) > 64
            || Math.abs(p.getY() - end.getY()) > 12)
          throw new IllegalArgumentException("Relay road endpoints are too far apart");
        while (!p.equals(end)) {
          int dx = Integer.signum(end.getX() - p.getX());
          int dz = dx == 0 ? Integer.signum(end.getZ() - p.getZ()) : 0;
          if (dx == 0 && dz == 0)
            throw new IllegalArgumentException("Relay needs a walkable stepped connection");
          p = p.add(dx, Integer.signum(end.getY() - p.getY()), dz);
          result.add(p);
        }
      }
      for (var q : points) {
        if (!result.isEmpty()) {
          var last = result.getLast();
          if (last.equals(q)) continue;
          if (Math.abs(last.getX() - q.getX()) + Math.abs(last.getZ() - q.getZ()) != 1
              || Math.abs(last.getY() - q.getY()) > 1)
            throw new IllegalArgumentException("Road waypoint gap; repair the original route");
        }
        result.add(q);
      }
      if (result.size() > 32768) throw new IllegalArgumentException("Itinerary waypoint limit");
      at = at.equals(from) ? to : from;
    }
    if (at.equals(origin))
      throw new IllegalArgumentException("Convoy must have a different recipient");
    return new Path(List.copyOf(legs), List.copyOf(result), at);
  }

  private CaravanItinerary() {}
}
