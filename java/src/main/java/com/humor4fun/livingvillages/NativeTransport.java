package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Loaded, supplied native routes. Transport uses existing residents and their real saved packs. */
public final class NativeTransport {
  static JsonObject destination(ServerWorld w, JsonObject origin) {
    return SettlementState.get(w).towns.asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(
            t ->
                t != origin
                    && NativeFactions.compatible(origin, t)
                    && SettlementRuntime.pos(t)
                        .isWithinDistance(SettlementRuntime.pos(origin), 512))
        .min(
            Comparator.comparingDouble(
                t -> SettlementRuntime.pos(t).getSquaredDistance(SettlementRuntime.pos(origin))))
        .orElse(null);
  }

  static BlockPos storePos(ServerWorld w, JsonObject t) {
    if (!t.has("stores")) return null;
    for (var pos : t.getAsJsonArray("stores")) {
      var inv = NativeInventories.at(w, BlockPos.fromLong(pos.getAsLong()));
      if (inv != null) return BlockPos.fromLong(pos.getAsLong());
    }
    return null;
  }

  static Inventory store(ServerWorld w, JsonObject t) {
    var at = storePos(w, t);
    return at == null ? null : NativeInventories.at(w, at);
  }

  /** Whole-stack custody keeps native components and publishes only checked durable receipts. */
  static boolean handoff(
      ServerWorld w,
      WorkerEntity carrier,
      Inventory from,
      BlockPos fromPos,
      Inventory to,
      BlockPos toPos,
      int slot,
      boolean loadCargo) {
    if (carrier.work.getBoolean("handoffUncertain"))
      throw new IllegalArgumentException(
          "Legacy uncertain handoff retained; inspect original native data before migration");
    FactionCustody.transfer(w, carrier, from, fromPos, to, toPos, slot, loadCargo);
    return true;
  }

  static boolean step(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (!Set.of("road_builder", "trader", "caravan_guard").contains(worker.role())) return false;
    if (town.has("workersPaused") && town.get("workersPaused").getAsBoolean()) return true;
    JsonObject target;
    if (worker.work.contains("routeTarget")) {
      String id = worker.work.getString("routeTarget");
      target =
          SettlementState.get(w).towns.asList().stream()
              .map(JsonElement::getAsJsonObject)
              .filter(t -> t.get("id").getAsString().equals(id))
              .findFirst()
              .orElse(null);
    } else {
      target = destination(w, town);
      if (target != null) worker.work.putString("routeTarget", target.get("id").getAsString());
    }
    if (target == null || !NativeFactions.compatible(town, target)) {
      WorkerEngine.status(worker, "No active same-faction settlement within 512 blocks");
      return !worker.role().equals("caravan_guard");
    }
    if (worker.role().equals("road_builder")) {
      road(w, town, target, worker);
      return true;
    }
    if (worker.role().equals("caravan_guard")) {
      for (var r : town.getAsJsonArray("residents")) {
        Entity e = w.getEntity(UUID.fromString(r.getAsJsonObject().get("uuid").getAsString()));
        if (e instanceof WorkerEntity trader
            && trader.role().equals("trader")
            && trader.work.contains("cargoLoaded")) {
          if (worker.squaredDistanceTo(trader) > 36) WorkerEngine.go(worker, trader.getBlockPos());
          else if (!w.getEntitiesByClass(
                  net.minecraft.entity.LivingEntity.class,
                  new Box(worker.getBlockPos()).expand(24),
                  e2 -> NativeFactions.enemy(worker, e2))
              .isEmpty()) WorkerCombat.step(w, town, worker);
          return true;
        }
      }
      return false;
    }
    convoy(w, town, target, worker);
    return true;
  }

  static void road(ServerWorld w, JsonObject town, JsonObject target, WorkerEntity worker) {
    if (!town.has("route")) {
      JsonObject route = new JsonObject();
      route.addProperty("target", target.get("id").getAsString());
      route.addProperty("faction", NativeFactions.faction(town));
      route.addProperty("cursor", SettlementRuntime.pos(town).asLong());
      route.addProperty("ready", false);
      route.add("points", new JsonArray());
      town.add("route", route);
      SettlementState.get(w).checkpoint(w);
    }
    var route = town.getAsJsonObject("route");
    if (!route.get("target").getAsString().equals(target.get("id").getAsString())) return;
    if (route.get("ready").getAsBoolean()) {
      WorkerEngine.status(worker, "Same-faction road complete");
      return;
    }
    BlockPos from = BlockPos.fromLong(route.get("cursor").getAsLong()),
        goal = SettlementRuntime.pos(target);
    if (from.isWithinDistance(goal, 8)) {
      route.addProperty("ready", true);
      SettlementState.get(w).checkpoint(w);
      return;
    }
    int dx = Integer.signum(goal.getX() - from.getX()),
        dz = dx == 0 ? Integer.signum(goal.getZ() - from.getZ()) : 0;
    BlockPos next = null;
    for (int dy : new int[] {0, 1, -1}) {
      BlockPos p = from.add(dx, dy, dz);
      if (!w.isChunkLoaded(p) || !w.isChunkLoaded(p.down())) continue;
      var floor = w.getBlockState(p.down());
      if (w.getBlockState(p).isAir()
          && w.getBlockState(p.up()).isAir()
          && floor.isSolidBlock(w, p.down())
          && w.getBlockEntity(p.down()) == null
          && !SettlementRuntime.protectedAt(w, p.down())
          && !WorkerEngine.sites(w, p.down(), null)
          && !MachineBlockEntity.protectedAt(w, p.down())
          && (floor.isOf(Blocks.GRASS_BLOCK)
              || floor.isOf(Blocks.DIRT)
              || floor.isOf(Blocks.STONE)
              || floor.isOf(Blocks.COBBLESTONE))) {
        next = p;
        break;
      }
    }
    if (next == null) {
      WorkerEngine.status(
          worker, "Road blocked or unloaded; clear a safe dry route (no automatic bridges)");
      return;
    }
    if (!worker.getBlockPos().isWithinDistance(next, 3)) {
      WorkerEngine.go(worker, next);
      return;
    }
    var tool = WorkerEngine.tool(worker, ShovelItem.class, Blocks.DIRT.getDefaultState());
    if (tool.isEmpty() || NativeInventories.count(worker.pack(), Items.COBBLESTONE) < 1) {
      WorkerEngine.status(worker, "Road needs an intact shovel and carried cobblestone");
      return;
    }
    if (worker.work.getBoolean("roadUncertain")) {
      WorkerEngine.status(
          worker, "Legacy road payment uncertain; inspect original supplies and tile");
      return;
    }
    FactionCustody.road(w, town, worker, next, tool);
    WorkerEngine.status(worker, "Building a supplied " + NativeFactions.faction(town) + " road");
  }

  static void convoy(ServerWorld w, JsonObject town, JsonObject target, WorkerEntity worker) {
    var route = town.has("route") ? town.getAsJsonObject("route") : null;
    if (route == null
        || !route.get("ready").getAsBoolean()
        || !route.get("target").getAsString().equals(target.get("id").getAsString())) {
      WorkerEngine.status(worker, "Caravan waits for a completed same-faction road");
      return;
    }
    boolean guard =
        town.getAsJsonArray("residents").asList().stream()
            .anyMatch(
                r -> {
                  Entity e =
                      w.getEntity(UUID.fromString(r.getAsJsonObject().get("uuid").getAsString()));
                  return e instanceof WorkerEntity g
                      && g.isAlive()
                      && g.hostile() == worker.hostile()
                      && g.role().equals("caravan_guard")
                      && g.squaredDistanceTo(worker) < 26 * 26
                      && !WorkerEngine.tool(g, SwordItem.class, Blocks.COBWEB.getDefaultState())
                          .isEmpty();
                });
    if (!guard) {
      WorkerEngine.status(worker, "Caravan needs a nearby same-faction guard with an intact sword");
      return;
    }
    if (!worker.work.contains("cargoLoaded")) {
      BlockPos sourceAt = storePos(w, town);
      Inventory source = store(w, town);
      if (sourceAt != null && !worker.getBlockPos().isWithinDistance(sourceAt, 4)) {
        WorkerEngine.go(worker, sourceAt);
        return;
      }
      if (source == null) {
        WorkerEngine.status(worker, "Caravan needs a loaded source chest or barrel");
        return;
      }
      for (int i = 0; i < source.size(); i++)
        if (NativeInventories.ordinary(source.getStack(i))) {
          // Pack must be empty so personal gear is never delivered as cargo.
          if (!worker.pack().isEmpty()) {
            WorkerEngine.status(worker, "Empty trader pack before loading native cargo");
            return;
          }
          if (handoff(w, worker, source, sourceAt, worker.pack(), null, i, true)) {
            return;
          }
        }
      WorkerEngine.status(worker, "Caravan source needs an ordinary supply stack");
      return;
    }
    var points = route.getAsJsonArray("points");
    int cursor = worker.work.getInt("routeCursor");
    if (cursor < points.size()) {
      BlockPos next = BlockPos.fromLong(points.get(cursor).getAsLong());
      if (!w.isChunkLoaded(next)
          || !w.getBlockState(next).isAir()
          || !w.getBlockState(next.up()).isAir()
          || !w.getBlockState(next.down()).isOf(Blocks.COBBLESTONE)) {
        WorkerEngine.status(worker, "Caravan waits for loaded, intact road and clear headroom");
        return;
      }
      if (worker.getBlockPos().isWithinDistance(next, 2))
        worker.work.putInt("routeCursor", cursor + 1);
      else WorkerEngine.go(worker, next);
      WorkerEngine.status(
          worker, "Travelling with real native cargo; pack is saved on this resident");
      return;
    }
    BlockPos outputAt = storePos(w, target);
    if (outputAt != null && !worker.getBlockPos().isWithinDistance(outputAt, 4)) {
      WorkerEngine.go(worker, outputAt);
      return;
    }
    Inventory output = store(w, target);
    if (output == null) {
      WorkerEngine.status(worker, "Caravan destination needs a loaded chest or barrel");
      return;
    }
    for (int i = 0; i < worker.pack().size(); i++)
      if (!worker.pack().getStack(i).isEmpty()) {
        if (!handoff(w, worker, worker.pack(), null, output, outputAt, i, false))
          WorkerEngine.status(worker, "Caravan destination is full");
        return;
      }
    worker.work.remove("cargoLoaded");
    worker.work.remove("routeTarget");
    worker.work.remove("routeCursor");
    WorkerEngine.status(worker, "Native cargo delivered; returning to home settlement");
  }

  private NativeTransport() {}
}
