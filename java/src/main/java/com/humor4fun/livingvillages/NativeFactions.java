package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;

/**
 * Faction is saved membership, never inferred from banners, equipment or current chunk presence.
 */
public final class NativeFactions {
  public static String faction(JsonObject town) {
    return town.has("faction") ? town.get("faction").getAsString() : "friendly";
  }

  public static boolean hostile(JsonObject town) {
    return faction(town).equals("pillager");
  }

  public static boolean defeated(JsonObject town) {
    return hostile(town) && town.has("defeated") && town.get("defeated").getAsBoolean();
  }

  public static void requireFriendly(JsonObject town) {
    if (hostile(town))
      throw new IllegalArgumentException("Hostile settlement controls are read-only.");
  }

  public static void validate(JsonObject town) {
    NativeHostileSites.validate(town);
    if (!Set.of("friendly", "pillager").contains(faction(town)))
      throw new IllegalArgumentException("Unknown settlement faction; saved data preserved");
    if (town.has("defeated")
        && (!hostile(town) || !town.get("defeated").getAsJsonPrimitive().isBoolean()))
      throw new IllegalArgumentException("Invalid saved defeat state");
    if (town.has("route")) {
      var route = town.getAsJsonObject("route");
      UUID.fromString(route.get("target").getAsString());
      if (!route.get("faction").getAsString().equals(faction(town))
          || route.getAsJsonArray("points").size() > 1024
          || !route.get("ready").getAsJsonPrimitive().isBoolean())
        throw new IllegalArgumentException("Invalid saved faction route");
      BlockPos.fromLong(route.get("cursor").getAsLong());
      for (var at : route.getAsJsonArray("points")) BlockPos.fromLong(at.getAsLong());
    }
    if (town.has("founders")) {
      var ids = new HashSet<String>();
      if (!hostile(town) || town.getAsJsonArray("founders").size() > 32)
        throw new IllegalArgumentException("Invalid founders");
      for (var e : town.getAsJsonArray("founders")) {
        UUID.fromString(e.getAsString());
        if (!ids.add(e.getAsString())) throw new IllegalArgumentException("Duplicate founder");
      }
    }
  }

  public static boolean compatible(JsonObject a, JsonObject b) {
    return !defeated(a) && !defeated(b) && faction(a).equals(faction(b));
  }

  public static boolean enemy(WorkerEntity worker, LivingEntity target) {
    if (target == worker
        || !target.isAlive()
        || target instanceof CaravanCrewEntity
        || target instanceof CaravanPackEntity) return false;
    if (target instanceof WorkerEntity other) return worker.hostile() != other.hostile();
    if (target instanceof PlayerEntity player)
      return worker.hostile() && !player.isCreative() && !player.isSpectator();
    if (target instanceof IllagerEntity) return !worker.hostile();
    if (target instanceof VillagerEntity
        || target instanceof net.minecraft.entity.passive.IronGolemEntity) return worker.hostile();
    return target instanceof HostileEntity;
  }

  static boolean outpost(ServerWorld w, BlockPos center) {
    int crafted = 0, high = 0;
    for (int x = -16; x <= 16; x += 4)
      for (int z = -16; z <= 16; z += 4)
        for (int y = 1; y <= 21; y += 4) {
          BlockPos at = center.add(x, y, z);
          if (!w.isChunkLoaded(at)) continue;
          var b = w.getBlockState(at);
          if (b.isOf(Blocks.DARK_OAK_PLANKS)
              || b.isOf(Blocks.DARK_OAK_LOG)
              || b.isOf(Blocks.COBBLESTONE)
              || b.isOf(Blocks.OAK_FENCE)
              || b.isOf(Blocks.DARK_OAK_FENCE)) {
            crafted++;
            if (y >= 9) high++;
            if (crafted >= 12 && high >= 4) return true;
          }
        }
    return false;
  }

  static void discoverNearby(ServerWorld w) {
    for (var player : w.getPlayers()) discover(w, player.getBlockPos());
  }

  static JsonObject discover(ServerWorld w, BlockPos at) {
    var state = SettlementState.get(w);
    if (state.towns.size() >= 128) return null;
    var pillagers =
        w.getEntitiesByClass(PillagerEntity.class, new Box(at).expand(64), Entity::isAlive);
    Set<String> surveyed = new HashSet<>();
    for (var raider : pillagers) {
      if (!surveyed.add(raider.getUuidAsString())) continue;
      var cluster =
          pillagers.stream().filter(e -> e.squaredDistanceTo(raider) < 32 * 32).limit(32).toList();
      cluster.forEach(e -> surveyed.add(e.getUuidAsString()));
      BlockPos center = raider.getBlockPos();
      if (cluster.size() < 3
          || SettlementRuntime.nearest(w, center, 96) != null
          || !outpost(w, center)) continue;
      // Already bound founders cannot seed a second town after moving away.
      boolean bound =
          state.towns.asList().stream()
              .map(JsonElement::getAsJsonObject)
              .filter(t -> t.has("founders"))
              .anyMatch(
                  t ->
                      cluster.stream()
                          .anyMatch(
                              p ->
                                  t.getAsJsonArray("founders").asList().stream()
                                      .anyMatch(
                                          id -> id.getAsString().equals(p.getUuidAsString()))));
      if (bound) continue;
      JsonObject t = new JsonObject();
      t.addProperty("id", UUID.randomUUID().toString());
      t.addProperty("faction", "pillager");
      t.addProperty("defeated", false);
      t.addProperty(
          "name", "Blackbanner Outpost " + Integer.toUnsignedString(center.hashCode(), 36));
      t.addProperty("x", center.getX());
      t.addProperty("y", center.getY());
      t.addProperty("z", center.getZ());
      t.addProperty("builder", "");
      t.addProperty("last", w.getTime());
      t.addProperty("bank", 0L);
      t.addProperty("age", 0L);
      t.addProperty("paused", false);
      t.addProperty("layoutSeed", Integer.toUnsignedLong(w.random.nextInt()));
      t.addProperty("project", NativeCatalog.find("cottage", null).get("file").getAsString());
      t.add("credit", new JsonObject());
      t.add("completed", new JsonArray());
      t.add("residents", new JsonArray());
      var founders = new JsonArray();
      cluster.forEach(e -> { e.setPersistent(); founders.add(e.getUuidAsString()); });
      t.add("founders", founders);
      var stores = new JsonArray();
      // Snapshot founding containers once. Never adopt later player chests automatically.
      for (int x = -16; x <= 16; x++)
        for (int z = -16; z <= 16; z++)
          for (int y = -2; y <= 20; y++) {
            BlockPos chest = center.add(x, y, z);
            if (NativeInventories.at(w, chest) != null) stores.add(chest.asLong());
          }
      t.add("stores", stores);
      state.towns.add(t);
      state.checkpoint(w);
      SettlementRuntime.builder(w, t);
      return t;
    }
    return null;
  }

  /** Only an observed native death releases membership. A null lookup is unloaded/unknown. */
  static void death(ServerWorld w, String uuid) { death(w, uuid, null); }

  static void death(ServerWorld w, String uuid, net.minecraft.server.network.ServerPlayerEntity player) {
    for (var e : SettlementState.get(w).towns) {
      var t = e.getAsJsonObject();
      if (hostile(t) && !defeated(t) && NativeHostileSites.members(t).contains(uuid)) {
        try { NativeHostileSites.init(w, t); } catch (java.io.IOException ex) { NativeHostileSites.status(t, ex); }
      }
      if (hostile(t) && t.has("hostileSites")) {
        var j = NativeHostileSites.journal(t);
        if (NativeHostileSites.members(t).contains(uuid)) {
          if (!j.has("dead")) j.add("dead", new JsonArray());
          if (!j.getAsJsonArray("dead").contains(new JsonPrimitive(uuid))) j.getAsJsonArray("dead").add(uuid);
          if (!j.has("vacancies")) j.add("vacancies", new JsonArray());
          for (var r : t.getAsJsonArray("residents")) if (r.getAsJsonObject().get("uuid").getAsString().equals(uuid) && !t.get("builder").getAsString().equals(uuid)) j.getAsJsonArray("vacancies").add(r.deepCopy());
        }
      }
      boolean changed =
          t.getAsJsonArray("residents")
              .asList()
              .removeIf(r -> r.getAsJsonObject().get("uuid").getAsString().equals(uuid));
      if (t.get("builder").getAsString().equals(uuid)) {
        t.addProperty("builder", "");
        changed = true;
      }
      if (t.has("founders"))
        changed |=
            t.getAsJsonArray("founders").asList().removeIf(id -> id.getAsString().equals(uuid));
      if (!changed) continue;
      if (hostile(t) && t.has("hostileSites")) {
        NativeHostileSites.credit(t, player);
        var j = NativeHostileSites.journal(t);
        if (j.has("spawn") && j.getAsJsonObject("spawn").get("uuid").getAsString().equals(uuid)) j.remove("spawn");
        try { NativeHostileSites.checkpoint(w); NativeHostileSites.inspect(w, t); }
        catch (java.io.IOException ex) { NativeHostileSites.status(t, ex); }
      }
      SettlementState.get(w).checkpoint(w);
    }
  }

  /** Real ordinary supplies only, from saved camp containers. No ambient credit generation. */
  static void fund(ServerWorld w, JsonObject t) {
    var entity =
        w.getEntity(
            UUID.fromString(
                t.get("builder").getAsString().isEmpty()
                    ? "00000000-0000-0000-0000-000000000000"
                    : t.get("builder").getAsString()));
    if (!(entity instanceof WorkerEntity foreman)) return;
    if (FactionCustody.busy(foreman)) {
      if (t.has("job"))
        t.getAsJsonObject("job")
            .addProperty(
                "status", "Foreman's pending faction transfer must recover before funding resumes");
      return;
    }
    if (foreman.work.getBoolean("fundingUncertain")
        || foreman.work.getBoolean("handoffUncertain")) {
      if (t.has("job"))
        t.getAsJsonObject("job")
            .addProperty(
                "status",
                "Native foreman supply handoff uncertain; inspect saved pack, receipt and credit");
      return;
    }
    // Once funded, leave the foreman free to walk to the construction approach.
    boolean missing =
        SettlementRuntime.project(t).getAsJsonObject("needs").entrySet().stream()
            .anyMatch(e -> SettlementRuntime.credit(t, e.getKey()) < e.getValue().getAsInt());
    if (missing) gather(w, t, foreman);
    equip(w, t, foreman);
    // Foreman's carried native pack is also lootable on confirmed death.
    for (var need : SettlementRuntime.project(t).getAsJsonObject("needs").entrySet()) {
      int remaining = need.getValue().getAsInt() - SettlementRuntime.credit(t, need.getKey());
      if (remaining <= 0) continue;
      var item = Registries.ITEM.get(Identifier.of(need.getKey()));
      if (need.getKey().equals("minecraft:oak_log")) {
        for (int i = 0; i < foreman.pack().size(); i++) {
          var carried = foreman.pack().getStack(i);
          if (carried.isIn(net.minecraft.registry.tag.ItemTags.LOGS)
              && NativeInventories.ordinary(carried)) {
            item = carried.getItem();
            break;
          }
        }
      }
      int take = Math.min(remaining, NativeInventories.count(foreman.pack(), item));
      if (take == 0) continue;
      for (int slot = 0; slot < foreman.pack().size() && take > 0; slot++) {
        var stack = foreman.pack().getStack(slot);
        if (stack.isOf(item) && NativeInventories.ordinary(stack)) {
          int amount = Math.min(take, stack.getCount());
          FactionCustody.funding(w, t, foreman, slot, amount, need.getKey());
          take -= amount;
        }
      }
    }
    if (t.has("job") && t.getAsJsonObject("job").get("phase").getAsString().equals("funding"))
      t.getAsJsonObject("job")
          .addProperty(
              "status",
              "Foreman needs real construction supplies in camp stores; no player funding"
                  + " controls");
  }

  static void equip(ServerWorld w, JsonObject t, WorkerEntity worker) {
    if (FactionCustody.busy(worker)) return;
    if (!t.has("stores") || worker.work.getBoolean("handoffUncertain")) return;
    for (var saved : t.getAsJsonArray("stores")) {
      BlockPos at = BlockPos.fromLong(saved.getAsLong());
      var inv = NativeInventories.at(w, at);
      if (inv == null) continue;
      for (int slot = 0; slot < inv.size(); slot++) {
        var stack = inv.getStack(slot);
        boolean useful =
            switch (worker.role()) {
              case "builder" ->
                  stack.getItem() instanceof AxeItem || stack.getItem() instanceof PickaxeItem;
              case "road_builder" ->
                  stack.getItem() instanceof ShovelItem || stack.isOf(Items.COBBLESTONE);
              case "citizen", "town_guard", "raider", "caravan_guard" ->
                  stack.getItem() instanceof SwordItem;
              case "ranger" -> stack.isOf(Items.BOW) || stack.isOf(Items.ARROW);
              default -> false;
            };
        if (useful
            && NativeInventories.ordinary(stack)
            && NativeInventories.count(worker.pack(), stack.getItem()) == 0) {
          if (!worker.getBlockPos().isWithinDistance(at, 4)) {
            WorkerEngine.go(worker, at);
            return;
          }
          NativeTransport.handoff(w, worker, inv, at, worker.pack(), null, slot, false);
          return;
        }
      }
    }
  }

  static void gather(ServerWorld w, JsonObject t, WorkerEntity foreman) {
    if (FactionCustody.busy(foreman)) return;
    if (!t.has("stores")) return;
    for (var saved : t.getAsJsonArray("stores")) {
      BlockPos at = BlockPos.fromLong(saved.getAsLong());
      var inventory = NativeInventories.at(w, at);
      if (inventory == null) continue;
      if (!foreman.getBlockPos().isWithinDistance(at, 4)) {
        WorkerEngine.go(foreman, at);
        return;
      }
      for (int i = 0; i < inventory.size(); i++) {
        var stack = inventory.getStack(i);
        if (!NativeInventories.ordinary(stack)) continue;
        String id = Registries.ITEM.getId(stack.getItem()).toString();
        var needs = SettlementRuntime.project(t).getAsJsonObject("needs");
        String resource =
            stack.isIn(net.minecraft.registry.tag.ItemTags.LOGS) ? "minecraft:oak_log" : id;
        if (needs.has(resource)
                && SettlementRuntime.credit(t, resource)
                        + NativeInventories.count(foreman.pack(), stack.getItem())
                    < needs.get(resource).getAsInt()
            || stack.getItem() instanceof ToolItem
                && NativeInventories.count(foreman.pack(), stack.getItem()) == 0) {
          NativeTransport.handoff(w, foreman, inventory, at, foreman.pack(), null, i, false);
          return;
        }
      }
    }
    if (t.has("job"))
      t.getAsJsonObject("job")
          .addProperty(
              "status",
              "Camp stores need the displayed real construction supplies and an intact axe; no"
                  + " ambient credit or unjournaled field harvesting");
  }

  private NativeFactions() {}
}
