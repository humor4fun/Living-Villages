package com.humor4fun.livingvillages;

import static com.humor4fun.livingvillages.WorkerRoutes.*;

import com.google.gson.*;
import java.util.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Only observations are ephemeral. Scores, reports and the next survey position
 * belong to the existing route record. No tickets or simulated arrivals. */
final class RoadPatrol {
  private record Sample(BlockPos pos, long tick) {}
  private static final Map<ServerWorld, LinkedHashMap<UUID, Sample>> samples = new WeakHashMap<>();

  static int count(JsonObject road, String key) {
    return road.has(key) ? number(road, key) : 0;
  }

  static void increment(JsonObject road, String key, int limit) {
    road.addProperty(key, Math.min(limit, count(road, key) + 1));
  }

  // Sample actual workers and travelling merchants near the inspection crew.
  // An idle actor, first sighting, large jump or reload earns no demand.
  static void observe(ServerWorld w, WorkerEntity builder, List<JsonObject> roads) {
    observeAt(w, builder, roads, w.getTime());
  }

  static void observeAt(ServerWorld w, WorkerEntity builder, List<JsonObject> roads, long now) {
    var seen = samples.computeIfAbsent(w, ignored -> new LinkedHashMap<>());
    var moving = new HashMap<Long,Long>();
    for (var actor : w.getEntitiesByClass(MobEntity.class, new Box(builder.getBlockPos()).expand(32),
        e -> e.isAlive() && (e instanceof WanderingTraderEntity
            || e instanceof WorkerEntity worker && !worker.role().equals("road_builder")))) {
      var at = actor.getBlockPos();
      var old = seen.put(actor.getUuid(), new Sample(at, now));
      if (seen.size() > 512) seen.remove(seen.keySet().iterator().next());
      if (old != null && now > old.tick() && now - old.tick() <= 200
          && !at.equals(old.pos()) && at.isWithinDistance(old.pos(), 8))
        moving.put(at.asLong(),old.pos().asLong());
    }
    if (moving.isEmpty()) return;
    for (var road : roads) {
      if (count(road,"traffic") >= 255) continue;
      var points = road.getAsJsonArray("points");
      for (var point : points) {
        var from = moving.get(point.getAsLong());
        if (from != null && points.contains(new JsonPrimitive(from.longValue()))) {
          increment(road, "traffic", 255);
          break;
        }
      }
    }
  }

  // Probe one recorded tile per road per scheduling pass. Never force a load.
  static void inspect(ServerWorld w, JsonObject road) {
    var tiles = road.getAsJsonArray("tiles");
    if (tiles.size() == 0 || road.has("damageAt")) return;
    int probe = count(road, "probe") % tiles.size();
    road.addProperty("probe", (probe + 1) % tiles.size());
    var tile = tiles.get(probe).getAsJsonObject();
    var at = point(tile, "at");
    if (!w.isChunkLoaded(at)) return;
    if (!matches(w, tile)) {
      road.addProperty("damageAt", at.asLong());
      increment(road, "damageReports", 65535);
    }
  }

  static boolean matches(ServerWorld w, JsonObject tile) {
    var at = point(tile, "at");
    return w.isChunkLoaded(at) && block(w, at).equals(text(tile, "after"))
        && (tile.has("bridge") || !tile.has("afterState")
            || NativeCatalog.encode(w.getBlockState(at)).equals(text(tile, "afterState")));
  }

  static int score(JsonObject road, boolean busy) {
    return (road.has("damageAt") ? 256 : 0) + (busy ? count(road, "traffic") : 0);
  }

  static JsonObject choose(List<JsonObject> roads, int turn, boolean busy) {
    if (!busy) return roads.get(turn % roads.size());
    var best = roads.get((turn / 4) % roads.size());
    if (turn % 4 != 3)
      for (var r : roads) if (score(r,busy) > score(best,busy)) best = r;
    return best;
  }

  static JsonObject dispatch(ServerWorld w, JsonObject town, WorkerEntity worker, JsonObject own) {
    NativeFactions.requireFriendly(town);
    var available = new ArrayList<JsonObject>();
    for (var e : rows(w, "roads")) {
      var road = e.getAsJsonObject();
      if (!road.get("from").equals(town.get("id")) || !road.has("ready")
          || !road.get("ready").getAsBoolean() || road.has("prepared") || road.has("bridge")
          || !road.has("tiles") || !road.has("points")) continue;
      available.add(road);
    }
    if (available.stream().noneMatch(r -> r == own))
      throw new IllegalArgumentException("Load the builder’s own completed road order before inspection");
    // Recovery can replace a record. Resolve older custody before touching
    // its inspection metadata or appointing a second crew.
    for (var r : available) RoutePersistence.before(w, text(r, "id"));
    observe(w,worker,available);
    for (var road : available) inspect(w,road);
    SettlementState.get(w).markDirty();
    // A bounded approach lease keeps two crews off one work face.
    // It cannot authorize a debit. WAL custody still owns each physical action.
    long now = w.getTime();
    String id = worker.getUuidAsString();
    for (var road : available)
      if (claimed(road,now) && text(road,"patrol").equals(id)) return road;
    available.removeIf(r -> claimed(r,now));
    if (available.isEmpty()) return null;
    int turn = count(own, "patrolTurn");
    var target = choose(available, turn, !town.has("busyRoads") || town.get("busyRoads").getAsBoolean());
    own.addProperty("patrolTurn", (turn + 1) % 65536);
    target.addProperty("patrol", id);
    target.addProperty("patrolUntil", now + 600);
    return target;
  }

  static boolean claimed(JsonObject r, long now) {
    if (!r.has("patrol") || !r.has("patrolUntil")) return false;
    long remaining = r.get("patrolUntil").getAsLong() - now;
    return remaining > 0 && remaining <= 600;
  }

  static void release(JsonObject r) {
    r.remove("patrol");
    r.remove("patrolUntil");
    r.addProperty("traffic",count(r,"traffic") / 2);
  }

  static String report(JsonObject r) {
    return " · " + count(r,"traffic") + " recent passes · " + count(r,"inspections")
        + " visits · " + count(r,"damageReports") + " damage reports"
        + (r.has("damageAt") ? " · inspect " + point(r,"damageAt").toShortString() : "");
  }

  private RoadPatrol() {}
}
