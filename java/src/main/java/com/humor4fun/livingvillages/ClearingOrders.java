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
  private static final Map<WorkerEntity,BlockPos> WORK_STORES=new WeakHashMap<>();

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

  static boolean ownsCrew(ServerWorld w,UUID worker) {
    var journal=JOURNALS.get(w);if(journal==null)return false;
    for(var raw:SettlementState.get(w).towns){var town=raw.getAsJsonObject();if(!town.has("clearing"))continue;var o=town.getAsJsonObject("clearing");if(!o.has("crew")||!journal.activeOrder(UUID.fromString(o.get("id").getAsString())))continue;for(var entry:o.getAsJsonObject("crew").entrySet())if(entry.getValue().getAsString().equals(worker.toString()))return true;}
    return false;
  }
  static boolean hasNativeObligations(ServerWorld w,JsonObject town) {
    if(!town.has("clearing"))return false;var j=JOURNALS.get(w);if(j==null)return false;
    var id=UUID.fromString(require(town.getAsJsonObject("clearing")).get("id").getAsString());
    return j.activeOrder(id)||j.ids().stream().anyMatch(operation->j.get(operation).getUuid("order").equals(id));
  }
  static void initialize() {
    ClearingApproach.initialize();ClearingAccess.initialize();
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.LOAD.register((server, w) -> {
      if ((java.nio.file.Files.exists(journalPath(w)) || java.nio.file.Files.exists(journalPath(w).resolveSibling(journalPath(w).getFileName() + ".initialized")))) try { journal(w); }
      catch (IOException ex) { throw new IllegalStateException("Cannot load retained native clearing authority", ex); }
    });
    ServerTickEvents.END_WORLD_TICK.register(w -> {
      if (w.getTime() % 20 != 0) return;
      var towns = SettlementState.get(w).towns;
      var retained=JOURNALS.get(w);
      if(retained!=null)try{retained.maintain(16);}catch(IOException ex){LivingVillages.LOGGER.warn("Clearing page retirement waits: {}",ex.getMessage());}
      if(retained!=null) for(String id:retained.ids().stream().sorted().toList()) {
        var r=retained.get(id); boolean found=false;
        for(var raw:towns){var t=raw.getAsJsonObject();if(t.has("clearing")&&t.getAsJsonObject("clearing").get("id").getAsString().equals(r.getUuid("order").toString()))found=true;}
        if(found)continue;
        try {
          var producer=PRODUCERS.get(w);producer.step(id,true,true);r=retained.get(id);
          if(Set.of("done","aborted").contains(r.getString("phase"))){producer.retire(id);retained.cancelOrder(r.getUuid("order"));ClearingAccess.retire(w,r.getUuid("order"));}
        }catch(IOException ex){LivingVillages.LOGGER.warn("Orphan clearing settlement waits: {}",ex.getMessage());}
        break; // At most one orphan physical phase per work turn.
      }
      if (towns.isEmpty()) return;
      int turn = Math.floorMod(TURNS.getOrDefault(w, 0), towns.size()); TURNS.put(w, turn + 1);
      var town = towns.get(turn).getAsJsonObject();
      if (!town.has("clearing")) return;
      if(town.has("paused")&&town.get("paused").getAsBoolean()&&!town.getAsJsonObject("clearing").get("cancel").getAsBoolean())return;
      try { step(w, town); }
      catch (IllegalArgumentException ex) {
        // Unsupported records stay untouched; a future version or administrator may inspect them.
        LivingVillages.LOGGER.warn("Clearing order waits: {}", ex.getMessage());
      }
    });
  }

  private record BindingMemo(JsonObject template,String header,String digest) {}
  private static final ClearingIdentityCache<JsonObject,BindingMemo> BINDINGS=new ClearingIdentityCache<>();
  static String binding(JsonObject town) {
    var job = SurveyPreview.surveyedJob(town);
    if (job == null) return "";
    var header=new JsonObject();for(String key:List.of("palette","layoutSeed","x","y","z"))if(job.has(key))header.add(key,job.get(key));
    String signature=NativeCatalog.JSON.toJson(header);var memo=BINDINGS.get(job);
    if(memo!=null&&memo.template()==job.getAsJsonObject("template")&&memo.header().equals(signature))return memo.digest();
    var frozen = new JsonObject();
    for (String k : List.of("template", "palette", "layoutSeed", "x", "y", "z"))
      if (job.has(k)) frozen.add(k, job.get(k).deepCopy());
    try { String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(NativeCatalog.JSON.toJson(frozen).getBytes(StandardCharsets.UTF_8)));BINDINGS.put(job,new BindingMemo(job.getAsJsonObject("template"),signature,digest));return digest; }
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
    if(ClearingProtection.structureReason(w,at)!=null)return true;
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

  private static final class ReviewIndex {final Map<Long,JsonObject> cells=new HashMap<>();int batch,index;boolean ready;}
  private static final ClearingIdentityCache<JsonObject,ReviewIndex> REVIEW_INDEX=new ClearingIdentityCache<>();
  static boolean warmReview(JsonObject o) {
    var state=REVIEW_INDEX.computeIfAbsent(o,key->new ReviewIndex());if(state.ready)return true;
    int batches=1+(o.has("batches")?o.getAsJsonArray("batches").size():0),work=0;
    while(state.batch<batches&&work<ClearingScan.BUDGET) {
      var cells=state.batch==0?o.getAsJsonArray("cells"):o.getAsJsonArray("batches").get(state.batch-1).getAsJsonArray();
      if(state.index==cells.size()){state.batch++;state.index=0;continue;}
      var c=cells.get(state.index++).getAsJsonObject();state.cells.put(pos(c.getAsJsonObject("at")).asLong(),c);work++;
    }
    state.ready=state.batch==batches;return state.ready;
  }
  private static void add(ServerWorld w, JsonObject town, JsonObject order, BlockPos at, String kind, String tool) {
    var index=REVIEW_INDEX.get(order);if(index==null||!index.ready)throw new IllegalArgumentException("Restore the bounded review index before adding cells");
    if(index.cells.containsKey(at.asLong()))return;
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
    if(!ClearingProtection.natural(w,at))throw new IllegalArgumentException(ClearingProtection.unknown(at));
    var c = new JsonObject(); var p = new JsonObject(); p.addProperty("x", at.getX()); p.addProperty("y", at.getY()); p.addProperty("z", at.getZ());
    c.add("at", p); c.addProperty("before", NativeCatalog.encode(w.getBlockState(at))); c.addProperty("kind", kind); c.addProperty("tool", tool);
    target.add(c);index.cells.put(at.asLong(),c);
  }

  static List<JsonElement> allCells(JsonObject o) {
    var result = new ArrayList<JsonElement>(); o.getAsJsonArray("cells").forEach(result::add);
    if (o.has("batches")) for (var batch : o.getAsJsonArray("batches")) batch.getAsJsonArray().forEach(result::add);
    return result;
  }

  static BlockPos pos(JsonObject p) { return new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()); }

  // Resolve the world's current authoritative registration on every call. JSON
  // equality, copied ids and stale pre-reload objects confer no native authority.
  static boolean enabled(ServerWorld w,JsonObject town){
    if(!ClearingHarvest.VERIFIED||w==null||town==null||!w.getServer().isOnThread())return false;
    for(var registered:SettlementState.get(w).towns)if(registered==town)return true;
    return false;
  }

  static void step(ServerWorld w, JsonObject town) {
    var o = require(town.getAsJsonObject("clearing"));
    if (Set.of("cancelled", "clear").contains(o.get("state").getAsString())) {
      var retained=JOURNALS.get(w);boolean active=false;
      if(retained!=null)for(String id:retained.ids())if(retained.get(id).getUuid("order").toString().equals(o.get("id").getAsString()))active=true;
      if(retained!=null&&!retained.plan(UUID.fromString(o.get("id").getAsString())).isEmpty())active=true;
      if(!active)return; // A stale terminal JSON projection cannot strand an accepted native op.
    }
    // Existing native authority reconciles even when design, staff or JSON changed.
    boolean allowBegin=enabled(w,town);
    if (!o.get("operation").isJsonNull() || JOURNALS.containsKey(w) || allowBegin) {
      try { if (stepNative(w, town, o, allowBegin)) return; }
      catch (IOException ex) { o.addProperty("state", "pending"); o.addProperty("reason", ex.getMessage()); SettlementState.get(w).checkpoint(w); return; }
    }
    if (!binding(town).equals(o.get("binding").getAsString())) { o.addProperty("state", "pending"); o.addProperty("reason", "Commissioned design/survey changed; cancel this order before reviewing the current plot"); SettlementState.get(w).checkpoint(w); return; }
    if (!o.get("reviewComplete").getAsBoolean() && o.get("state").getAsString().equals("review")) {
      var job = SurveyPreview.surveyedJob(town); var template = job.getAsJsonObject("template");
      var cells = template.getAsJsonArray("blocks"); var origin = pos(o.getAsJsonObject("origin"));
      int cursor = o.get("surveyCursor").getAsInt();
      if(!warmReview(o)){o.addProperty("reason","Restoring 32 frozen review cells per work turn");SettlementState.get(w).checkpoint(w);return;}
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
            if(REVIEW_INDEX.get(o).cells.containsKey(at.asLong()))continue;
            var tree = TreeFelling.survey(w, at, p -> protectedAt(w, town, p));
            if (tree == null) throw new IllegalArgumentException("Unrecognized/protected tree; preserve it for inspection");
            var whole = new ArrayList<BlockPos>();
            // Valuable attachments must settle before any supporting log, even a higher one.
            for (var group : List.of(tree.attachments(), tree.leaves(), tree.logs()))
              whole.addAll(group.stream().sorted(Comparator.comparingInt(BlockPos::getY).reversed().thenComparingLong(BlockPos::asLong)).toList());
            long treeKey=tree.logs().stream().mapToLong(BlockPos::asLong).min().orElseThrow();int rank=0;
            for(var part:whole){add(w,town,o,part,"tree","axe");var entry=REVIEW_INDEX.get(o).cells.get(part.asLong());if(entry.has("tree")&&entry.get("tree").getAsLong()!=treeKey)throw new IllegalArgumentException("Ambiguous overlapping tree ownership; preserve attachments");entry.addProperty("tree",treeKey);entry.addProperty("rank",rank++);}
          } else {
            String tool = tool(b);
            if (tool == null) {
              String name = Registries.BLOCK.getId(b.getBlock()).toString();
              if (b.getBlock() instanceof LeavesBlock || Set.of("minecraft:cocoa", "minecraft:vine", "minecraft:mangrove_propagule", "minecraft:mangrove_roots", "minecraft:muddy_mangrove_roots").contains(name)) {
                var deferred = new JsonObject(); deferred.addProperty("pos", at.asLong()); deferred.addProperty("before", NativeCatalog.encode(b)); o.getAsJsonArray("deferred").add(deferred);
              } else throw new IllegalArgumentException("Preserve unsupported obstruction " + b + " at " + at.toShortString());
            } else add(w, town, o, at, "terrain", tool);
          }
        }
        o.addProperty("surveyCursor", cursor);
        if (cursor == cells.size()) {
          if(!checkDeferred(o)){o.addProperty("reason","Checking deferred natural canopy in bounded work turns");SettlementState.get(w).checkpoint(w);return;}
          o.addProperty("reviewComplete", true); o.addProperty("reason", "Review " + REVIEW_INDEX.get(o).cells.size() + " frozen cells, including whole recognized trees and attachments, then approve staff");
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

  static boolean checkDeferred(JsonObject o) {
    var index=REVIEW_INDEX.get(o);if(index==null||!index.ready)throw new IllegalArgumentException("Restore bounded natural review index first");
    int checked=o.has("deferredCursor")?o.get("deferredCursor").getAsInt():0;
    var window=ClearingScan.window(checked,o.getAsJsonArray("deferred").size());
    for(int n=window.start();n<window.end();n++){var d=o.getAsJsonArray("deferred").get(n).getAsJsonObject();var c=index.cells.get(d.get("pos").getAsLong());if(c==null||!c.get("before").equals(d.get("before")))throw new IllegalArgumentException("Unrecognized or changed canopy/attachment; preserve the full tree");}
    o.addProperty("deferredCursor",window.end());return window.done();
  }

  /** Native authority is the cursor owner. allowBegin requires the production approved-order gate. */
  static boolean stepNative(ServerWorld w, JsonObject town, JsonObject o, boolean allowBegin) throws IOException {
    var j = journal(w); ClearingToolIssue.reservations(w,j); var producer = PRODUCERS.get(w); var uuid = UUID.fromString(o.get("id").getAsString());
    var p = j.plan(uuid);var terminal=j.terminal(uuid);
    if(!terminal.isEmpty()) {
      if(!terminal.getString("binding").equals(o.get("binding").getAsString()))throw new IOException("Terminal native order binding differs");
      if(!p.isEmpty())j.finishOrder(uuid,terminal.getString("state"));
      ClearingAccess.retire(w,uuid);
      o.addProperty("state",terminal.getString("state"));o.add("operation",JsonNull.INSTANCE);SettlementState.get(w).checkpoint(w);return true;
    }
    if(p.getBoolean("cancelled")) {
      o.addProperty("cancel",true);if(!updatePreimages(town,o,p)){SettlementState.get(w).checkpoint(w);return true;}
      o.addProperty("state","cancelled");forceSettlement(w,town);j.finishOrder(uuid,"cancelled");ClearingAccess.retire(w,uuid);return true;
    }
    if (p.isEmpty()) {
      if (!allowBegin || !o.get("reviewComplete").getAsBoolean() || o.get("state").getAsString().equals("review") || o.get("cancel").getAsBoolean()) return false;
      var frozen = new LinkedHashMap<Long, String>();
      for (var raw : o.getAsJsonArray("cells")) { var c = raw.getAsJsonObject(); frozen.put(pos(c.getAsJsonObject("at")).asLong(), c.get("before").getAsString()); }
      if (frozen.isEmpty()) return finishClear(w, town, o);
      j.authorizeBatch(uuid, o.get("binding").getAsString(), 0, frozen); p = j.plan(uuid);
    }
    int count=p.contains("surveyCount")?p.getInt("surveyCount"):1+(o.has("batches")?o.getAsJsonArray("batches").size():0);
    if(!p.contains("survey",9)&&p.getInt("surveyFrozen")<count) {
      int index=p.getInt("surveyFrozen");var batch=index==0?o.getAsJsonArray("cells"):o.getAsJsonArray("batches").get(index-1).getAsJsonArray();
      var nativeCells=new net.minecraft.nbt.NbtList();
      for(var raw:batch){var c=raw.getAsJsonObject();var n=new net.minecraft.nbt.NbtCompound();n.putLong("pos",pos(c.getAsJsonObject("at")).asLong());for(String key:List.of("before","kind","tool"))n.putString(key,c.get(key).getAsString());if(c.has("tree")){n.putLong("tree",c.get("tree").getAsLong());n.putInt("rank",c.get("rank").getAsInt());}nativeCells.add(n);}
      j.freezeBatch(uuid,index,count,nativeCells);o.addProperty("reason","Freezing checked native survey segment "+(index+1)+"/"+count);SettlementState.get(w).checkpoint(w);return true;
    }
    REVIEW_INDEX.remove(o);
    restoreBatch(o,p,j.surveyBatch(uuid,p.getInt("batch")),p.contains("survey",9)?p.getList("survey",9).size():p.getInt("surveyCount"));
    // Retire only after the native progress commit, even if the order JSON save failed.
    for (String id : j.ids()) {
      var r = j.get(id); if (!r.getUuid("order").equals(uuid)) continue;
      o.addProperty("operation", id);
      boolean cancel = !allowBegin || o.get("cancel").getAsBoolean() || !binding(town).equals(o.get("binding").getAsString());
      producer.step(id, cancel, true); r = j.get(id);
      if (r.getString("phase").equals("done") && r.getBoolean("harvested")) {
        j.advance(id);
      }
      if (Set.of("done", "aborted").contains(r.getString("phase"))) {
        producer.retire(id); o.add("operation", JsonNull.INSTANCE);
        if (!r.getBoolean("harvested")) { o.addProperty("cancel",true);o.addProperty("state", "cancelled"); o.addProperty("reason", "Accepted tool settled; unchanged commissioned design retained"); }
      } else { o.addProperty("state", "settling"); o.addProperty("reason", "Native " + r.getString("phase") + "; source/tool/recipient receipts precede cursor"); }
      o.addProperty("cursor", j.plan(uuid).getInt("progress")); SettlementState.get(w).checkpoint(w); return true;
    }
    int batch = p.getInt("batch");
    int cursor = p.getInt("progress"); o.addProperty("cursor", cursor); o.add("operation", JsonNull.INSTANCE);
    if (o.get("cancel").getAsBoolean()) {
      if(!updatePreimages(town,o,p)){SettlementState.get(w).checkpoint(w);return true;}
      o.addProperty("state","cancelled");forceSettlement(w,town);j.finishOrder(uuid,"cancelled");ClearingAccess.retire(w,uuid);ClearingScan.close(w,uuid);return true;
    }
    if (!binding(town).equals(p.getString("binding"))) throw new IOException("Commissioned design changed; cancel after native settlement");
    int batchCount=p.contains("survey",9)?p.getList("survey",9).size():p.getInt("surveyCount");
    boolean batchDone=cursor==o.getAsJsonArray("cells").size();
    int completed=ClearingJournal.completedBatches(p)+(batchDone&&!p.getBoolean("reported")?1:0);
    if(batchDone&&completed==batchCount){if(!updatePreimages(town,o,p)){SettlementState.get(w).checkpoint(w);return true;}return finishClear(w,town,o);}
    if (!allowBegin) { o.addProperty("state", "pending"); o.addProperty("reason", ClearingHarvest.PENDING); SettlementState.get(w).checkpoint(w); return true; }
    boolean exhausted=batchDone;IOException shortage=null;
    if(!batchDone) {
      exhausted=true;boolean assigned=false;
      for(String role:List.of("miner","lumberjack")) {
        if(!o.getAsJsonObject("crew").has(role))continue;
        var actor=w.getEntity(UUID.fromString(o.getAsJsonObject("crew").get(role).getAsString()));
        if(!(actor instanceof WorkerEntity worker)||!worker.isAlive()||!worker.settlement().equals(town.get("id").getAsString())||!worker.role().equals(role)){shortage=new ClearingHarvest.Wait("Load the living assigned "+role);continue;}
        assigned=true;
        if(ClearingFrontier.invalid(worker)){WORK_STORES.remove(worker);ClearingFrontier.reset(worker);}
        var outputs=WorkerEngine.stores(town,worker);BlockPos output=WORK_STORES.get(worker);
        if(output==null||!outputs.contains(output)) {
          WORK_STORES.remove(worker);
          if(outputs.isEmpty()){shortage=new ClearingHarvest.Wait("Register loaded real output storage with an accessible supported approach");continue;}
          String key="storeChoice_"+role;int selected=Math.floorMod(o.has(key)?o.get(key).getAsInt():0,outputs.size());output=outputs.get(selected);
          try{ClearingStoreAdmission.address(w,output);}catch(IOException|IllegalArgumentException unavailable){shortage=new ClearingHarvest.Wait("Load the registered real output store: "+unavailable.getMessage());o.addProperty(key,(selected+1)%outputs.size());continue;}
          if(!ClearingFrontier.delivery(w,worker,"prepare:"+uuid,output)) {
            exhausted=false;if(ClearingFrontier.exhausted(worker)){o.addProperty(key,(selected+1)%outputs.size());ClearingFrontier.reset(worker);}
            shortage=new ClearingHarvest.Wait("Walking/searching a loaded supported route to registered output before accepting any tool or terrain debit");continue;
          }
          // Preserve the first actual store approach, not a later disconnected
          // mining-range island which merely still has a ray to the barrel.
          var docks=j.plan(uuid).getCompound("returnStands");String dockKey=Long.toString(output.asLong());
          if(!docks.contains(dockKey,4))j.bindReturnStand(uuid,output.asLong(),worker.getBlockPos().asLong());
          WORK_STORES.put(worker,output);ClearingFrontier.reset(worker);
        }
        String token=uuid+":"+batch+":"+cursor+":"+p.getCompound("completed").getSize();
        var choice=ClearingFrontier.step(w,worker,token,o.getAsJsonArray("cells"),p,ClearingAccess.excluded(w,uuid,j));
        if(choice==null){exhausted&=ClearingFrontier.exhausted(worker);continue;}
        var cell=choice.cell();Class<? extends Item> tool=switch(cell.get("tool").getAsString()){case "axe"->AxeItem.class;case "shovel"->ShovelItem.class;default->PickaxeItem.class;};
        try {
          ClearingApproach.stop(worker);var access=ClearingAccess.prepare(w,worker,uuid,j,pos(cell.getAsJsonObject("at")),output);
          if(access==ClearingAccess.Status.CHECKING){o.addProperty("reason","Checking safe return and remaining frozen work before tool issuance");o.addProperty("state","working");SettlementState.get(w).checkpoint(w);return true;}
          if(access==ClearingAccess.Status.DEFERRED){ClearingFrontier.reset(worker);o.addProperty("reason","Retaining this walking support; complete dependent far-side work or restore an alternate loaded supported approach");o.addProperty("state","working");SettlementState.get(w).checkpoint(w);return true;}
          String id=producer.begin(uuid,worker,pos(cell.getAsJsonObject("at")),cell.get("before").getAsString(),output,tool);
          WORK_STORES.remove(worker);ClearingFrontier.reset(worker);
          for(var crew:o.getAsJsonObject("crew").entrySet()){var other=w.getEntity(UUID.fromString(crew.getValue().getAsString()));if(other instanceof WorkerEntity staff){WORK_STORES.remove(staff);ClearingFrontier.reset(staff);}}
          o.addProperty("operation",id);o.addProperty("state","working");SettlementState.get(w).checkpoint(w);return true;
        }catch(IOException unavailable){shortage=unavailable;WORK_STORES.remove(worker);ClearingFrontier.reset(worker);exhausted=false;}
      }
      if(!assigned)throw new ClearingHarvest.Wait("Load and approve equipped Miner/Lumberjack crews for the remaining frozen terrain and trees");
    }
    if(exhausted) {
      // A later segment may contain the exposed entrance. Persist this segment's
      // actual settled preimages before switching; never reorder design geometry.
      if(!updatePreimages(town,o,p)){SettlementState.get(w).checkpoint(w);return true;}
      forceSettlement(w,town);if(batchCount>1)j.switchBatch(uuid,(batch+1)%batchCount);
      for(var crew:o.getAsJsonObject("crew").entrySet()){var actor=w.getEntity(UUID.fromString(crew.getValue().getAsString()));if(actor instanceof WorkerEntity worker){WORK_STORES.remove(worker);ClearingFrontier.reset(worker);}}
      o.addProperty("reason",ClearingAccess.excluded(w,uuid,j).isEmpty()?"Searching the next frozen frontier segment; expose a dry supported entrance if no segment has safe access":"Retaining commissioned supports: restore loaded safe access to remaining work, complete far-side work or cancel");
    }else o.addProperty("reason",shortage==null?"Searching supported access to remaining frozen faces; keep commissioned supports intact, restore a dry approach or cancel":shortage.getMessage());
    o.addProperty("state","working");SettlementState.get(w).checkpoint(w);return true;
  }

  static void restoreBatch(JsonObject o,net.minecraft.nbt.NbtCompound authority) throws IOException {
    var survey=authority.getList("survey",9);int current=authority.getInt("batch");
    if(current<0||current>=survey.size())throw new IOException("Native frozen batch geometry unavailable");
    restoreBatch(o,authority,(net.minecraft.nbt.NbtList)survey.get(current),survey.size());
  }
  private static void restoreBatch(JsonObject o,net.minecraft.nbt.NbtCompound authority,net.minecraft.nbt.NbtList nativeCells,int count) {
    var cells=new JsonArray();for(var raw:nativeCells){var n=(net.minecraft.nbt.NbtCompound)raw;var at=BlockPos.fromLong(n.getLong("pos"));var c=new JsonObject();var pos=new JsonObject();pos.addProperty("x",at.getX());pos.addProperty("y",at.getY());pos.addProperty("z",at.getZ());c.add("at",pos);for(String key:List.of("before","kind","tool"))c.addProperty(key,n.getString(key));if(n.contains("tree",4)){c.addProperty("tree",n.getLong("tree"));c.addProperty("rank",n.getInt("rank"));}cells.add(c);}
    o.add("cells",cells);o.add("batches",new JsonArray());o.addProperty("batchIndex",authority.getInt("batch"));o.addProperty("batchCount",count);o.addProperty("paged",true);o.addProperty("cursor",authority.getInt("progress"));
  }

  /** Only new funding surveys participate; old building/recovery journals are untouched. */
  static boolean updatePreimages(JsonObject town,JsonObject o,net.minecraft.nbt.NbtCompound authority) throws IOException {
    var job=SurveyPreview.surveyedJob(town);if(job==null||!binding(town).equals(o.get("binding").getAsString()))return true;
    if(!job.has("before")||!job.has("beforePalette"))throw new IOException("Frozen construction preimage missing; preserve original journal");
    var before=job.getAsJsonArray("before");var palette=job.getAsJsonArray("beforePalette");var cells=job.getAsJsonObject("template").getAsJsonArray("blocks");var origin=pos(o.getAsJsonObject("origin"));
    if(before.size()!=cells.size())throw new IOException("Frozen construction preimage length differs");
    String token=authority.getInt("batch")+":"+authority.getInt("progress")+":"+authority.getCompound("completed").getSize();
    if(!o.has("preimageToken")||!o.get("preimageToken").getAsString().equals(token)){o.addProperty("preimageToken",token);o.addProperty("preimageCursor",0);}
    if(authority.getInt("progress")==0&&authority.getCompound("completed").isEmpty())return true;
    var harvested=new HashMap<Long,String>();var sequence=authority.getLongArray("sequence");
    for(int n=0;n<authority.getInt("progress");n++)harvested.put(sequence[n],authority.getCompound("cells").getString(Long.toString(sequence[n])));
    for(String at:authority.getCompound("completed").getKeys())if(authority.getCompound("completed").getBoolean(at))harvested.put(Long.parseLong(at),authority.getCompound("cells").getString(at));
    String air=NativeCatalog.encode(Blocks.AIR.getDefaultState());int airIndex=-1;
    for(int n=0;n<palette.size();n++)if(palette.get(n).getAsString().equals(air))airIndex=n;
    var window=ClearingScan.window(o.get("preimageCursor").getAsInt(),cells.size());var changed=new ArrayList<Integer>();
    for(int n=window.start();n<window.end();n++) {
      var c=cells.get(n).getAsJsonArray();var at=origin.add(c.get(0).getAsInt(),c.get(1).getAsInt(),c.get(2).getAsInt());String expected=harvested.get(at.asLong());if(expected==null)continue;
      String old=palette.get(before.get(n).getAsInt()).getAsString();if(!old.equals(expected)&&!old.equals(air))throw new IOException("Foreign construction preimage changed; do not rewrite it");changed.add(n);
    }
    if(!changed.isEmpty()){if(airIndex<0){airIndex=palette.size();palette.add(air);}for(int n:changed)before.set(n,new JsonPrimitive(airIndex));}
    o.addProperty("preimageCursor",window.end());o.addProperty("reason","Updating checked construction preimages "+window.end()+"/"+cells.size());return window.done();
  }

  static void forceSettlement(ServerWorld w,JsonObject town) throws IOException {
    var state=SettlementState.get(w);boolean registered=false;for(var raw:state.towns)if(raw.getAsJsonObject()==town)registered=true;
    if(!registered)throw new IOException("Native clearing settlement proof requires the actual registered town");
    var expected=state.writeNbt(new net.minecraft.nbt.NbtCompound(),w.getRegistryManager());
    var file=GraveDisk.dimension(w).resolve("data/living_villages.dat");state.markDirty();state.saveChecked(file.toFile(),w.getRegistryManager());GraveJournal.force(file);CustodyJournal.forceDirectory(file.getParent());
    if(!net.minecraft.nbt.NbtIo.readCompressed(file,net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes()).getCompound("data").equals(expected))throw new IOException("Forced native settlement data differs; retain clearing authority");
  }

  static boolean finishClear(ServerWorld w, JsonObject town, JsonObject o) throws IOException {
    var job = SurveyPreview.surveyedJob(town); if (job == null) throw new IOException("Original frozen construction job unavailable; preserve pending recovery");
    var origin = pos(o.getAsJsonObject("origin"));
    var uuid=UUID.fromString(o.get("id").getAsString());var watch=ClearingScan.open(w,uuid,o);var cells=job.getAsJsonObject("template").getAsJsonArray("blocks");
    var window=ClearingScan.window(o.get("clearCursor").getAsInt(),cells.size());
    for(int n=window.start();n<window.end();n++) {
      var c = cells.get(n).getAsJsonArray(); if (c.get(1).getAsInt() <= 0) continue;
      var at = origin.add(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt());
      if (!w.isChunkLoaded(at) || !(w.getBlockState(at).isAir() || w.getBlockState(at).isReplaceable() && w.getBlockState(at).getFluidState().isEmpty() && w.getBlockEntity(at) == null)) throw new ClearingHarvest.Wait("Approved plot is not yet clear; preserve foreign edits and original design");
      watch.add(at);
    }
    o.addProperty("clearCursor",window.end());
    if(!window.done()){o.addProperty("reason","Checking original plot "+window.end()+"/"+cells.size());SettlementState.get(w).checkpoint(w);return true;}
    if(watch.invalid)throw new ClearingHarvest.Wait("A checked plot cell changed; repeat the bounded final check");
    job.remove("clearingRequired");
    o.addProperty("state", "clear"); o.addProperty("reason", "All checked harvest settled and original plot clear; original funding/construction resumes");
    forceSettlement(w,town);journal(w).finishOrder(uuid,"clear");ClearingAccess.retire(w,uuid);ClearingScan.close(w,uuid);BINDINGS.remove(job);return true;
  }

  static void requireCrewAvailable(WorkerEntity worker) {
    if(MineCustody.pending(worker))throw new IllegalArgumentException("Finish the retained Miner order in its original mine before assigning plot clearing");
    if(WorkerMining.ordered(worker))throw new IllegalArgumentException("Finish or explicitly clear the old Miner order before assigning plot clearing");
    if(worker.work.getBoolean("timberDelivery")||worker.work.contains("renewRoot"))throw new IllegalArgumentException("Complete the timber delivery and Arborist request before assigning plot clearing");
  }

  static void approve(ServerPlayerEntity player, JsonObject town, UUID uuid) {
    var o = require(town.getAsJsonObject("clearing"));
    if (!o.get("reviewComplete").getAsBoolean() || !Set.of("review", "pending", "approved").contains(o.get("state").getAsString()) || !o.get("operation").isJsonNull())
      throw new IllegalArgumentException("Finish the frozen review before assigning an idle crew");
    if (!binding(town).equals(o.get("binding").getAsString())) throw new IllegalArgumentException("Design changed; cancel and review the new survey");
    var actor = player.getServerWorld().getEntity(uuid);
    if (!(actor instanceof WorkerEntity worker) || !worker.isAlive() || !worker.settlement().equals(town.get("id").getAsString())
        || !Set.of("miner", "lumberjack").contains(worker.role())) throw new IllegalArgumentException("Choose a living loaded Miner or Lumberjack belonging to this town");
    requireCrewAvailable(worker);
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
