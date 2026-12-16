package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.*;
import net.minecraft.util.math.BlockPos;

/** Bounded, explicit frozen-survey approval; legacy construction jobs are never retroactively changed. */
final class ClearingOrders {
  static final int LIMIT = 4096;
  private static final Map<ServerWorld, Integer> TURNS = new WeakHashMap<>();

  static void initialize() {
    ServerTickEvents.END_WORLD_TICK.register(w -> {
      if (w.getTime() % 20 != 0) return;
      var towns = SettlementState.get(w).towns;
      if (towns.isEmpty()) return;
      int turn = Math.floorMod(TURNS.getOrDefault(w, 0), towns.size()); TURNS.put(w, turn + 1);
      var town = towns.get(turn).getAsJsonObject();
      if (!town.has("clearing")) return;
      try { step(w, town); }
      catch (IllegalArgumentException ex) {
        // Unsupported records stay untouched; a future version or administrator may inspect them.
        LivingVillages.LOGGER.warn("Clearing order waits: {}", ex.getMessage());
      }
    });
  }

  static String binding(JsonObject town) {
    var job = SurveyPreview.surveyedJob(town);
    if (job == null) return "";
    var frozen = new JsonObject();
    for (String k : List.of("template", "palette", "layoutSeed", "x", "y", "z"))
      if (job.has(k)) frozen.add(k, job.get(k).deepCopy());
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(NativeCatalog.JSON.toJson(frozen).getBytes(StandardCharsets.UTF_8))); }
    catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
  }

  static JsonObject require(JsonObject order) {
    try {
      if (order == null || !order.has("schema") || !order.get("schema").isJsonPrimitive()
          || !order.get("schema").getAsJsonPrimitive().isNumber() || !order.get("schema").getAsString().equals("1")
          || !order.has("id") || !order.has("cells") || !order.has("binding")
          || !order.has("reviewComplete") || !order.get("reviewComplete").getAsJsonPrimitive().isBoolean()
          || !order.has("surveyCursor") || !order.get("surveyCursor").getAsJsonPrimitive().isNumber()
          || !order.get("cancel").getAsJsonPrimitive().isBoolean()
          || !order.get("reason").getAsJsonPrimitive().isString()
          || !order.has("cursor") || !order.get("cursor").getAsJsonPrimitive().isNumber()
          || !Set.of("review", "approved", "pending", "working", "settling", "clear", "cancelled").contains(order.get("state").getAsString()))
        throw new IllegalArgumentException("Unsupported clearing order");
      UUID.fromString(order.get("id").getAsString());
      int cursor = order.get("cursor").getAsInt();
      if (!order.get("cursor").getAsString().equals(Integer.toString(cursor)) || cursor < 0
          || cursor > order.getAsJsonArray("cells").size() || order.getAsJsonArray("cells").size() > LIMIT)
        throw new IllegalArgumentException("Invalid clearing progress");
      var seen = new HashSet<BlockPos>();
      for (var e : order.getAsJsonArray("cells")) {
        var c = e.getAsJsonObject(); var at = c.getAsJsonObject("at");
        for (String key : List.of("x", "y", "z")) if (!at.get(key).getAsJsonPrimitive().isNumber()
            || !at.get(key).getAsString().equals(Integer.toString(at.get(key).getAsInt()))) throw new IllegalArgumentException("Invalid frozen coordinate");
        if (!seen.add(pos(at)) || !Set.of("terrain", "tree").contains(c.get("kind").getAsString())
            || !Set.of("axe", "pickaxe", "shovel").contains(c.get("tool").getAsString())
            || !c.get("before").getAsJsonPrimitive().isString() || c.get("before").getAsString().isEmpty()) throw new IllegalArgumentException("Invalid frozen cell");
      }
      if (!order.get("operation").isJsonNull() || order.get("state").getAsString().equals("clear") && cursor != order.getAsJsonArray("cells").size())
        throw new IllegalArgumentException("Native order integration is not yet enabled for this record");
      return order;
    } catch (RuntimeException ex) { throw new IllegalArgumentException("Unsupported clearing order; preserve saved record: " + ex.getMessage(), ex); }
  }

  static boolean blocks(JsonObject town) {
    if (!town.has("clearing")) return false;
    var o = require(town.getAsJsonObject("clearing"));
    return !Set.of("clear", "cancelled").contains(o.get("state").getAsString());
  }

  static void review(ServerPlayerEntity player, JsonObject town) {
    var w = player.getServerWorld();
    var job = SurveyPreview.surveyedJob(town);
    if (job == null) throw new IllegalArgumentException("Finish the local frozen survey before reviewing clearing; old pending construction keeps its recovery journal");
    if (town.has("clearing") && blocks(town)) { show(player, town); return; }
    var o = new JsonObject(); o.addProperty("schema", 1); o.addProperty("id", UUID.randomUUID().toString());
    o.addProperty("village", town.get("id").getAsString()); o.addProperty("binding", binding(town));
    var origin = new JsonObject(); for (String k : List.of("x", "y", "z")) origin.add(k, job.get(k).deepCopy());
    o.add("origin", origin); o.add("cells", new JsonArray()); o.add("deferred", new JsonArray()); o.addProperty("cursor", 0); o.addProperty("surveyCursor", 0);
    o.addProperty("reviewComplete", false); o.addProperty("state", "review"); o.addProperty("cancel", false);
    o.add("operation", JsonNull.INSTANCE); o.add("staff", JsonNull.INSTANCE); o.add("role", JsonNull.INSTANCE); o.add("crew", new JsonObject());
    o.addProperty("reason", "Scanning up to 32 frozen survey cells per work turn; no destructive work");
    town.add("clearing", o); SettlementState.get(w).checkpoint(w); show(player, town);
  }

  private static boolean protectedAt(ServerWorld w, JsonObject town, BlockPos at) {
    if (ClearingProtection.placedAt(w, at) || FactionCustody.removalPending(w, at) || SettlementRuntime.protectedAt(w, at, town)
        || MachineBlockEntity.protectedAt(w, at)) return true;
    if (SettlementState.get(w).placedLogs.contains(new JsonPrimitive(at.asLong()))) return true;
    for (var entry : SettlementState.get(w).towns) {
      var other = entry.getAsJsonObject();
      if (other == town || !other.has("clearing") || !blocks(other)) continue;
      for (var value : other.getAsJsonObject("clearing").getAsJsonArray("cells"))
        if (pos(value.getAsJsonObject().getAsJsonObject("at")).equals(at)) return true;
    }
    return false;
  }

  static String tool(BlockState b) {
    var id = Registries.BLOCK.getId(b.getBlock());
    if (!id.getNamespace().equals("minecraft")) return null;
    if (b.isIn(BlockTags.DIRT) || b.isOf(Blocks.SAND) || b.isOf(Blocks.RED_SAND) || b.isOf(Blocks.GRAVEL)) return "shovel";
    if (b.isIn(BlockTags.BASE_STONE_OVERWORLD) || Set.of("stone", "deepslate", "calcite", "tuff", "sandstone", "red_sandstone", "terracotta").contains(id.getPath())
        || id.getPath().matches("(?:deepslate_)?(?:coal|iron|copper|gold|redstone|emerald|lapis|diamond)_ore")) return "pickaxe";
    return null;
  }

  private static void add(ServerWorld w, JsonObject town, JsonObject order, BlockPos at, String kind, String tool) {
    for (var entry : order.getAsJsonArray("cells")) if (pos(entry.getAsJsonObject().getAsJsonObject("at")).equals(at)) return;
    if (order.getAsJsonArray("cells").size() >= LIMIT) throw new IllegalArgumentException("Frozen clearing exceeds 4096 cells; no approval available");
    if (!w.isChunkLoaded(at) || at.getY() <= w.getBottomY() || protectedAt(w, town, at)
        || w.getBlockEntity(at) != null || !w.getBlockState(at).getFluidState().isEmpty())
      throw new IllegalArgumentException("Preserve protected, wet, unloaded or inventory face at " + at.toShortString());
    var c = new JsonObject(); var p = new JsonObject(); p.addProperty("x", at.getX()); p.addProperty("y", at.getY()); p.addProperty("z", at.getZ());
    c.add("at", p); c.addProperty("before", NativeCatalog.encode(w.getBlockState(at))); c.addProperty("kind", kind); c.addProperty("tool", tool);
    order.getAsJsonArray("cells").add(c);
  }

  static BlockPos pos(JsonObject p) { return new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()); }

  static void step(ServerWorld w, JsonObject town) {
    var o = require(town.getAsJsonObject("clearing"));
    if (Set.of("cancelled", "clear").contains(o.get("state").getAsString())) return;
    if (!binding(town).equals(o.get("binding").getAsString())) { o.addProperty("state", "pending"); o.addProperty("reason", "Commissioned design/survey changed; cancel this order before reviewing the current plot"); SettlementState.get(w).checkpoint(w); return; }
    if (!o.get("reviewComplete").getAsBoolean() && o.get("state").getAsString().equals("review")) {
      var job = SurveyPreview.surveyedJob(town); var template = job.getAsJsonObject("template");
      var cells = template.getAsJsonArray("blocks"); var origin = pos(o.getAsJsonObject("origin"));
      int cursor = o.get("surveyCursor").getAsInt();
      try {
        for (int n = 0; n < 32 && cursor < cells.size(); n++, cursor++) {
          var c = cells.get(cursor).getAsJsonArray();
          if (c.get(1).getAsInt() <= 0) continue;
          var at = origin.add(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt());
          if (!w.isChunkLoaded(at)) throw new IllegalArgumentException("Load frozen survey chunks to finish clearing review");
          var b = w.getBlockState(at); if (b.isAir()) continue;
          if (protectedAt(w, town, at)) throw new IllegalArgumentException("Protected player/build face at " + at.toShortString());
          if (b.isReplaceable() && b.getFluidState().isEmpty() && !(b.getBlock() instanceof LeavesBlock)) continue;
          if (!TreeFelling.wood(b).isEmpty()) {
            boolean seen = false; for (var value : o.getAsJsonArray("cells")) if (pos(value.getAsJsonObject().getAsJsonObject("at")).equals(at)) seen = true;
            if (seen) continue;
            var tree = TreeFelling.survey(w, at, p -> protectedAt(w, town, p));
            if (tree == null) throw new IllegalArgumentException("Unrecognized/protected tree; preserve it for inspection");
            var whole = new ArrayList<BlockPos>(); whole.addAll(tree.attachments()); whole.addAll(tree.leaves()); whole.addAll(tree.logs());
            whole.sort(Comparator.comparingInt(BlockPos::getY).reversed());
            for (var p : whole) add(w, town, o, p, "tree", "axe");
          } else {
            String tool = tool(b);
            if (tool == null) {
              String name = Registries.BLOCK.getId(b.getBlock()).toString();
              if (b.getBlock() instanceof LeavesBlock || Set.of("minecraft:cocoa", "minecraft:vine", "minecraft:mangrove_propagule", "minecraft:mangrove_roots", "minecraft:muddy_mangrove_roots").contains(name)) {
                if (o.getAsJsonArray("deferred").size() >= LIMIT) throw new IllegalArgumentException("Tree review exceeds bounded capacity");
                var deferred = new JsonObject(); deferred.addProperty("pos", at.asLong()); deferred.addProperty("before", NativeCatalog.encode(b)); o.getAsJsonArray("deferred").add(deferred);
              } else throw new IllegalArgumentException("Preserve unsupported obstruction " + b + " at " + at.toShortString());
            } else add(w, town, o, at, "terrain", tool);
          }
        }
        o.addProperty("surveyCursor", cursor);
        if (cursor == cells.size()) {
          for (var value : o.getAsJsonArray("deferred")) {
            var d = value.getAsJsonObject(); boolean found = false;
            for (var entry : o.getAsJsonArray("cells")) { var c = entry.getAsJsonObject(); if (pos(c.getAsJsonObject("at")).asLong() == d.get("pos").getAsLong() && c.get("before").equals(d.get("before"))) found = true; }
            if (!found) throw new IllegalArgumentException("Unrecognized or changed canopy/attachment; preserve and review the full tree");
          }
          o.addProperty("reviewComplete", true); o.addProperty("reason", "Review " + o.getAsJsonArray("cells").size() + " frozen cells, including whole recognized trees and attachments, then approve staff");
        }
      } catch (IllegalArgumentException ex) {
        o.addProperty("surveyCursor", cursor); o.addProperty("reason", ex.getMessage());
      }
      SettlementState.get(w).checkpoint(w); return;
    }
    if (!o.get("state").getAsString().equals("review")) {
      o.addProperty("state", "pending"); o.addProperty("reason", ClearingHarvest.PENDING);
      SettlementState.get(w).checkpoint(w);
    }
  }

  static void approve(ServerPlayerEntity player, JsonObject town, UUID uuid) {
    var o = require(town.getAsJsonObject("clearing"));
    if (!o.get("reviewComplete").getAsBoolean() || !Set.of("review", "pending", "approved").contains(o.get("state").getAsString()) || !o.get("operation").isJsonNull())
      throw new IllegalArgumentException("Finish the frozen review before assigning an idle crew");
    if (!binding(town).equals(o.get("binding").getAsString())) throw new IllegalArgumentException("Design changed; cancel and review the new survey");
    var actor = player.getServerWorld().getEntity(uuid);
    if (!(actor instanceof WorkerEntity worker) || !worker.isAlive() || !worker.settlement().equals(town.get("id").getAsString())
        || !Set.of("miner", "lumberjack").contains(worker.role())) throw new IllegalArgumentException("Choose a living loaded Miner or Lumberjack belonging to this town");
    o.getAsJsonObject("crew").addProperty(worker.role(), uuid.toString()); o.addProperty("staff", uuid.toString()); o.addProperty("role", worker.role());
    o.addProperty("state", "pending"); o.addProperty("reason", ClearingHarvest.PENDING);
    SettlementState.get(player.getServerWorld()).checkpoint(player.getServerWorld()); show(player, town);
  }

  static void cancel(ServerPlayerEntity player, JsonObject town) {
    var o = require(town.getAsJsonObject("clearing"));
    if (!o.get("operation").isJsonNull()) throw new IllegalArgumentException("Accepted native harvest must settle before cancellation finishes");
    o.addProperty("cancel", true); o.addProperty("state", "cancelled"); o.addProperty("reason", "Clearing cancelled before destructive work; commissioned design and construction journal retained");
    SettlementState.get(player.getServerWorld()).checkpoint(player.getServerWorld()); show(player, town);
  }

  static void show(ServerPlayerEntity player, JsonObject town) {
    String status = "No clearing order. Finish a local survey, then review clearing.";
    if (town.has("clearing")) {
      var o = require(town.getAsJsonObject("clearing"));
      status = o.get("id").getAsString() + " · " + o.get("state").getAsString() + " · " + o.get("cursor") + "/" + o.getAsJsonArray("cells").size() + "\n" + o.get("reason").getAsString();
    }
    player.sendMessage(Text.literal(status), false);
    for (String action : List.of("clearingreview", "clearingcancel")) player.sendMessage(Text.literal("[" + action + "] ").styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingvillages " + action))), false);
    for (var r : town.getAsJsonArray("residents")) {
      var resident = r.getAsJsonObject(); if (!resident.has("uuid")) continue;
      var actor = player.getServerWorld().getEntity(UUID.fromString(resident.get("uuid").getAsString()));
      if (actor instanceof WorkerEntity worker && Set.of("miner", "lumberjack").contains(worker.role()))
        player.sendMessage(Text.literal("[Approve " + worker.role() + " " + worker.getName().getString() + "]").styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/livingvillages clearingapprove " + worker.getUuid()))), false);
    }
  }
  private ClearingOrders() {}
}
