package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import net.minecraft.util.WorldSavePath;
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

  private static final Map<ServerWorld, ClearingJournal> JOURNALS = new WeakHashMap<>();
  private static final Map<ServerWorld, ClearingHarvest> PRODUCERS = new WeakHashMap<>();
  private static java.nio.file.Path journalPath(ServerWorld w) {
    var dimension = w.getRegistryKey().getValue();
    return w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/clearing")
        .resolve(dimension.getNamespace()).resolve(dimension.getPath() + ".nbt");
  }
  static ClearingJournal journal(ServerWorld w) throws IOException {
    if (JOURNALS.containsKey(w)) return JOURNALS.get(w);
    var j = new ClearingJournal(journalPath(w), (name, after) -> {});
    JOURNALS.put(w, j); PRODUCERS.put(w, new ClearingHarvest(w, j, (name, after) -> {})); return j;
  }

  static void initialize() {
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.LOAD.register((server, w) -> {
      if ((java.nio.file.Files.exists(journalPath(w)) || java.nio.file.Files.exists(journalPath(w).resolveSibling(journalPath(w).getFileName() + ".initialized")))) try { journal(w); }
      catch (IOException ex) { throw new IllegalStateException("Cannot load retained native clearing authority", ex); }
    });
    ServerTickEvents.END_WORLD_TICK.register(w -> {
      if (w.getTime() % 20 != 0) return;
      var towns = SettlementState.get(w).towns;
      var retained=JOURNALS.get(w);
      if(retained!=null) for(String id:retained.ids().stream().sorted().toList()) {
        var r=retained.get(id); boolean found=false;
        for(var raw:towns){var t=raw.getAsJsonObject();if(t.has("clearing")&&t.getAsJsonObject("clearing").get("id").getAsString().equals(r.getUuid("order").toString()))found=true;}
        if(found)continue;
        try {
          var producer=PRODUCERS.get(w);producer.step(id,true,true);r=retained.get(id);
          if(Set.of("done","aborted").contains(r.getString("phase"))){producer.retire(id);retained.cancelOrder(r.getUuid("order"));}
        }catch(IOException ex){LivingVillages.LOGGER.warn("Orphan clearing settlement waits: {}",ex.getMessage());}
        break; // At most one orphan physical phase per work turn.
      }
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
      if (order.has("batches")) for (var raw : order.getAsJsonArray("batches"))
        if (!raw.isJsonArray() || raw.getAsJsonArray().isEmpty() || raw.getAsJsonArray().size() > LIMIT) throw new IllegalArgumentException("Invalid bounded continuation batch");
      for (var e : allCells(order)) {
        var c = e.getAsJsonObject(); var at = c.getAsJsonObject("at");
        for (String key : List.of("x", "y", "z")) if (!at.get(key).getAsJsonPrimitive().isNumber()
            || !at.get(key).getAsString().equals(Integer.toString(at.get(key).getAsInt()))) throw new IllegalArgumentException("Invalid frozen coordinate");
        if (!seen.add(pos(at)) || !Set.of("terrain", "tree").contains(c.get("kind").getAsString())
            || !Set.of("axe", "pickaxe", "shovel").contains(c.get("tool").getAsString())
            || !c.get("before").getAsJsonPrimitive().isString() || c.get("before").getAsString().isEmpty()) throw new IllegalArgumentException("Invalid frozen cell");
      }
      if (!order.get("operation").isJsonNull() && (!order.get("operation").isJsonPrimitive()
          || !order.get("operation").getAsString().matches("clearing:[1-9][0-9]*"))) throw new IllegalArgumentException("Unsupported native operation ID");
      if (order.get("state").getAsString().equals("clear") && (cursor != order.getAsJsonArray("cells").size()
          || order.has("batches") && !order.getAsJsonArray("batches").isEmpty())) throw new IllegalArgumentException("Unsettled batch cannot resume construction");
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
    o.add("origin", origin); o.add("batches", new JsonArray()); o.addProperty("batchIndex", 0); o.add("cells", new JsonArray()); o.add("deferred", new JsonArray()); o.addProperty("cursor", 0); o.addProperty("surveyCursor", 0);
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
      for (var value : allCells(other.getAsJsonObject("clearing")))
        if (pos(value.getAsJsonObject().getAsJsonObject("at")).equals(at)) return true;
    }
    return false;
  }

  static boolean surveyCandidate(ServerWorld w, JsonObject town, BlockPos at) {
    if (!w.isChunkLoaded(at) || at.getY() <= w.getBottomY() || protectedAt(w, town, at)
        || w.getBlockEntity(at) != null || !w.getBlockState(at).getFluidState().isEmpty() || WorkerEngine.sites(w, at, null)) return false;
    var b = w.getBlockState(at); var name = Registries.BLOCK.getId(b.getBlock()).toString();
    return tool(b) != null || !TreeFelling.wood(b).isEmpty() || b.getBlock() instanceof LeavesBlock
        || Set.of("minecraft:cocoa", "minecraft:vine", "minecraft:mangrove_propagule", "minecraft:mangrove_roots", "minecraft:muddy_mangrove_roots").contains(name);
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
    for (var entry : allCells(order)) if (pos(entry.getAsJsonObject().getAsJsonObject("at")).equals(at)) return;
    var target = order.getAsJsonArray("cells");
    if (order.has("batches") && !order.getAsJsonArray("batches").isEmpty()) {
      var batches = order.getAsJsonArray("batches"); target = batches.get(batches.size()-1).getAsJsonArray();
    }
    if (target.size() == LIMIT) {
      if (!order.has("batches")) order.add("batches", new JsonArray());
      target = new JsonArray(); order.getAsJsonArray("batches").add(target);
    }
    if (!w.isChunkLoaded(at) || at.getY() <= w.getBottomY() || protectedAt(w, town, at)
        || w.getBlockEntity(at) != null || !w.getBlockState(at).getFluidState().isEmpty())
      throw new IllegalArgumentException("Preserve protected, wet, unloaded or inventory face at " + at.toShortString());
    var c = new JsonObject(); var p = new JsonObject(); p.addProperty("x", at.getX()); p.addProperty("y", at.getY()); p.addProperty("z", at.getZ());
    c.add("at", p); c.addProperty("before", NativeCatalog.encode(w.getBlockState(at))); c.addProperty("kind", kind); c.addProperty("tool", tool);
    target.add(c);
  }

  static List<JsonElement> allCells(JsonObject o) {
    var result = new ArrayList<JsonElement>(); o.getAsJsonArray("cells").forEach(result::add);
    if (o.has("batches")) for (var batch : o.getAsJsonArray("batches")) batch.getAsJsonArray().forEach(result::add);
    return result;
  }

  static BlockPos pos(JsonObject p) { return new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()); }

  static void step(ServerWorld w, JsonObject town) {
    var o = require(town.getAsJsonObject("clearing"));
    if (Set.of("cancelled", "clear").contains(o.get("state").getAsString())) {
      var retained=JOURNALS.get(w);boolean active=false;
      if(retained!=null)for(String id:retained.ids())if(retained.get(id).getUuid("order").toString().equals(o.get("id").getAsString()))active=true;
      if(!active)return; // A stale terminal JSON projection cannot strand an accepted native op.
    }
    // Existing native authority reconciles even when design, staff or JSON changed.
    if (!o.get("operation").isJsonNull() || JOURNALS.containsKey(w) || ClearingHarvest.VERIFIED) {
      try { if (stepNative(w, town, o, ClearingHarvest.VERIFIED)) return; }
      catch (IOException ex) { o.addProperty("state", "pending"); o.addProperty("reason", ex.getMessage()); SettlementState.get(w).checkpoint(w); return; }
    }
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
            boolean seen = false; for (var value : allCells(o)) if (pos(value.getAsJsonObject().getAsJsonObject("at")).equals(at)) seen = true;
            if (seen) continue;
            var tree = TreeFelling.survey(w, at, p -> protectedAt(w, town, p));
            if (tree == null) throw new IllegalArgumentException("Unrecognized/protected tree; preserve it for inspection");
            var whole = new ArrayList<BlockPos>();
            // Valuable attachments must settle before any supporting log, even a higher one.
            for (var group : List.of(tree.attachments(), tree.leaves(), tree.logs()))
              whole.addAll(group.stream().sorted(Comparator.comparingInt(BlockPos::getY).reversed()).toList());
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
            for (var entry : allCells(o)) { var c = entry.getAsJsonObject(); if (pos(c.getAsJsonObject("at")).asLong() == d.get("pos").getAsLong() && c.get("before").equals(d.get("before"))) found = true; }
            if (!found) throw new IllegalArgumentException("Unrecognized or changed canopy/attachment; preserve and review the full tree");
          }
          o.addProperty("reviewComplete", true); o.addProperty("reason", "Review " + allCells(o).size() + " frozen cells, including whole recognized trees and attachments, then approve staff");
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

  /** Native authority is the cursor owner. allowBegin is false in production until verified. */
  static boolean stepNative(ServerWorld w, JsonObject town, JsonObject o, boolean allowBegin) throws IOException {
    var j = journal(w); ClearingToolIssue.reservations(w,j); var producer = PRODUCERS.get(w); var uuid = UUID.fromString(o.get("id").getAsString());
    var p = j.plan(uuid);
    if(p.getBoolean("cancelled")){o.addProperty("cancel",true);o.addProperty("state","cancelled");SettlementState.get(w).checkpoint(w);return true;}
    if (p.isEmpty()) {
      if (!allowBegin || !o.get("reviewComplete").getAsBoolean() || o.get("state").getAsString().equals("review") || o.get("cancel").getAsBoolean()) return false;
      var frozen = new LinkedHashMap<Long, String>();
      for (var raw : o.getAsJsonArray("cells")) { var c = raw.getAsJsonObject(); frozen.put(pos(c.getAsJsonObject("at")).asLong(), c.get("before").getAsString()); }
      if (frozen.isEmpty()) return finishClear(w, town, o);
      j.authorizeBatch(uuid, o.get("binding").getAsString(), 0, frozen); p = j.plan(uuid);
    }
    if (!p.contains("survey", 9)) {
      var survey = new net.minecraft.nbt.NbtList(); var batches = new ArrayList<JsonArray>(); batches.add(o.getAsJsonArray("cells"));
      if (o.has("batches")) for (var raw : o.getAsJsonArray("batches")) batches.add(raw.getAsJsonArray());
      for (var batch : batches) { var nativeCells = new net.minecraft.nbt.NbtList();
        for (var raw : batch) { var c = raw.getAsJsonObject(); var n = new net.minecraft.nbt.NbtCompound(); n.putLong("pos",pos(c.getAsJsonObject("at")).asLong());
          for (String key : List.of("before","kind","tool")) n.putString(key,c.get(key).getAsString()); nativeCells.add(n); }
        survey.add(nativeCells);
      }
      j.freezeSurvey(uuid,survey); p=j.plan(uuid);
    }
    restoreBatch(o,p);
    // Retire only after the native progress commit, even if the order JSON save failed.
    for (String id : j.ids()) {
      var r = j.get(id); if (!r.getUuid("order").equals(uuid)) continue;
      o.addProperty("operation", id);
      boolean cancel = !allowBegin || o.get("cancel").getAsBoolean() || !binding(town).equals(o.get("binding").getAsString());
      producer.step(id, cancel, true); r = j.get(id);
      if (r.getString("phase").equals("done") && r.getBoolean("harvested")) {
        j.advance(id); updatePreimages(town, o, j.plan(uuid));
      }
      if (Set.of("done", "aborted").contains(r.getString("phase"))) {
        producer.retire(id); o.add("operation", JsonNull.INSTANCE);
        if (!r.getBoolean("harvested")) { o.addProperty("state", "cancelled"); o.addProperty("reason", "Accepted tool settled; unchanged commissioned design retained"); }
      } else { o.addProperty("state", "settling"); o.addProperty("reason", "Native " + r.getString("phase") + "; source/tool/recipient receipts precede cursor"); }
      o.addProperty("cursor", j.plan(uuid).getInt("progress")); SettlementState.get(w).checkpoint(w); return true;
    }
    int batch = p.getInt("batch");
    updatePreimages(town, o, p);
    int cursor = p.getInt("progress"); o.addProperty("cursor", cursor); o.add("operation", JsonNull.INSTANCE);
    if (o.get("cancel").getAsBoolean()) { o.addProperty("state", "cancelled"); SettlementState.get(w).checkpoint(w); return true; }
    if (!binding(town).equals(p.getString("binding"))) throw new IOException("Commissioned design changed; cancel after native settlement");
    if (cursor == o.getAsJsonArray("cells").size()) {
      if (o.has("batches") && !o.getAsJsonArray("batches").isEmpty()) {
        var next = o.getAsJsonArray("batches").get(0).getAsJsonArray(); var frozen = new LinkedHashMap<Long,String>();
        for (var raw : next) { var c = raw.getAsJsonObject(); frozen.put(pos(c.getAsJsonObject("at")).asLong(), c.get("before").getAsString()); }
        j.authorizeBatch(uuid, p.getString("binding"), batch+1, frozen);
        restoreBatch(o,j.plan(uuid)); o.addProperty("cursor", 0);
        SettlementState.get(w).checkpoint(w); return true;
      }
      return finishClear(w, town, o);
    }
    if (!allowBegin) { o.addProperty("state", "pending"); o.addProperty("reason", ClearingHarvest.PENDING); SettlementState.get(w).checkpoint(w); return true; }
    var cell = o.getAsJsonArray("cells").get(cursor).getAsJsonObject(); String role = cell.get("kind").getAsString().equals("tree") ? "lumberjack" : "miner";
    if (!o.getAsJsonObject("crew").has(role)) throw new ClearingHarvest.Wait("Assign an equipped " + role + " for this frozen face");
    var actor = w.getEntity(UUID.fromString(o.getAsJsonObject("crew").get(role).getAsString()));
    if (!(actor instanceof WorkerEntity worker) || !worker.isAlive() || !worker.settlement().equals(town.get("id").getAsString()) || !worker.role().equals(role)) throw new ClearingHarvest.Wait("Load the living assigned " + role);
    Class<? extends Item> tool = switch (cell.get("tool").getAsString()) { case "axe" -> AxeItem.class; case "shovel" -> ShovelItem.class; default -> PickaxeItem.class; };
    IOException shortage = null;
    for (var output : WorkerEngine.stores(town, worker)) try {
      String id = producer.begin(uuid, worker, pos(cell.getAsJsonObject("at")), cell.get("before").getAsString(), output, tool);
      o.addProperty("operation", id); o.addProperty("state", "working"); SettlementState.get(w).checkpoint(w); return true;
    } catch (ClearingHarvest.Wait ex) { shortage = ex; }
      catch (IOException ex) { shortage = ex; }
    throw new ClearingHarvest.Wait(shortage == null ? "Register loaded output capacity within worker reach" : shortage.getMessage());
  }

  static void restoreBatch(JsonObject o, net.minecraft.nbt.NbtCompound authority) throws IOException {
    var survey = authority.getList("survey",9); int current = authority.getInt("batch");
    if (current < 0 || current >= survey.size()) throw new IOException("Native frozen batch geometry unavailable");
    var remaining = new JsonArray();
    for (int batch=current;batch<survey.size();batch++) {
      var cells = new JsonArray();
      for (var raw : (net.minecraft.nbt.NbtList)survey.get(batch)) {
        var n=(net.minecraft.nbt.NbtCompound)raw;var at=BlockPos.fromLong(n.getLong("pos"));var c=new JsonObject();var pos=new JsonObject();
        pos.addProperty("x",at.getX());pos.addProperty("y",at.getY());pos.addProperty("z",at.getZ());c.add("at",pos);
        for (String key : List.of("before","kind","tool"))c.addProperty(key,n.getString(key));cells.add(c);
      }
      if(batch==current)o.add("cells",cells);else remaining.add(cells);
    }
    o.add("batches",remaining);o.addProperty("batchIndex",current);o.addProperty("cursor",authority.getInt("progress"));
  }

  /** Only new funding surveys participate; old building/recovery journals are untouched. */
  static void updatePreimages(JsonObject town, JsonObject o, net.minecraft.nbt.NbtCompound authority) throws IOException {
    var job = SurveyPreview.surveyedJob(town);
    if (job == null || !binding(town).equals(o.get("binding").getAsString())) return;
    if (!job.has("before") || !job.has("beforePalette")) throw new IOException("Frozen construction preimage missing; preserve original journal");
    var before = job.getAsJsonArray("before"); var palette = job.getAsJsonArray("beforePalette");
    var cells = job.getAsJsonObject("template").getAsJsonArray("blocks"); var origin = pos(o.getAsJsonObject("origin"));
    if (before.size() != cells.size()) throw new IOException("Frozen construction preimage length differs");
    var harvested = new HashMap<Long,String>(); var sequence = authority.getLongArray("sequence");
    for (int n = 0; n < authority.getInt("progress"); n++) harvested.put(sequence[n], authority.getCompound("cells").getString(Long.toString(sequence[n])));
    if (authority.contains("survey",9)) {
      var survey=authority.getList("survey",9);
      for (int batch=0;batch<authority.getInt("batch");batch++) for (var raw:(net.minecraft.nbt.NbtList)survey.get(batch)) {
        var n=(net.minecraft.nbt.NbtCompound)raw;harvested.put(n.getLong("pos"),n.getString("before"));
      }
    }
    String air = NativeCatalog.encode(Blocks.AIR.getDefaultState()); int airIndex = -1;
    for (int n = 0; n < palette.size(); n++) if (palette.get(n).getAsString().equals(air)) airIndex = n;
    var changed = new ArrayList<Integer>();
    for (int n = 0; n < cells.size(); n++) {
      var c = cells.get(n).getAsJsonArray(); var at = origin.add(c.get(0).getAsInt(),c.get(1).getAsInt(),c.get(2).getAsInt());
      String expected = harvested.get(at.asLong()); if (expected == null) continue;
      String old = palette.get(before.get(n).getAsInt()).getAsString();
      if (!old.equals(expected) && !old.equals(air)) throw new IOException("Foreign construction preimage changed; do not rewrite it");
      changed.add(n);
    }
    if (!changed.isEmpty()) {
      if (airIndex < 0) { airIndex = palette.size(); palette.add(air); }
      for (int n : changed) before.set(n,new JsonPrimitive(airIndex));
    }
  }

  private static boolean finishClear(ServerWorld w, JsonObject town, JsonObject o) throws IOException {
    var job = SurveyPreview.surveyedJob(town); if (job == null) throw new IOException("Original frozen construction job unavailable; preserve pending recovery");
    var origin = pos(o.getAsJsonObject("origin"));
    for (var raw : job.getAsJsonObject("template").getAsJsonArray("blocks")) {
      var c = raw.getAsJsonArray(); if (c.get(1).getAsInt() <= 0) continue;
      var at = origin.add(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt());
      if (!w.isChunkLoaded(at) || !(w.getBlockState(at).isAir() || w.getBlockState(at).isReplaceable() && w.getBlockState(at).getFluidState().isEmpty() && w.getBlockEntity(at) == null)) throw new ClearingHarvest.Wait("Approved plot is not yet clear; preserve foreign edits and original design");
    }
    job.remove("clearingRequired");
    o.addProperty("state", "clear"); o.addProperty("reason", "All checked harvest settled and original plot clear; original funding/construction resumes");
    SettlementState.get(w).checkpoint(w); return true;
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
    if (!o.get("operation").isJsonNull()) {
      o.addProperty("cancel", true); o.addProperty("state", "settling"); o.addProperty("reason", "Cancellation requested; checked native tool/harvest settlement precedes release");
      SettlementState.get(player.getServerWorld()).checkpoint(player.getServerWorld()); show(player, town); return;
    }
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
