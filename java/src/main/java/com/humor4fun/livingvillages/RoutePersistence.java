package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;

/** Route WAL replay is gated by native custody; chunk and settlement receipts commit separately. */
final class RoutePersistence {
  interface Physical {
    boolean committed(ServerWorld world, String token);

    default boolean aborted(ServerWorld world, String token) {
      return false;
    }

    void commit(ServerWorld world, String token, java.util.List<RouteInventoryPlan.Change> changes);
  }

  static final Set<String> REPORT_FIELDS=Set.of("clerkLedger","clerkConstruction","clerkConstructionNext","clerkConstructionLast","clerkReportGap");
  static Physical physical;
  private static final Map<ServerWorld, RouteJournal.Disk> disks = new WeakHashMap<>();

  static RouteJournal.Disk disk(ServerWorld world) {
    return disks.computeIfAbsent(world,w->{
      var files=new RouteJournal.Files(w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living-villages-route-wal").resolve(w.getRegistryKey().getValue().toString().replace(':','_')));
      return new RouteJournal.Disk(){
        public java.util.List<JsonObject> read() throws IOException {var rows=files.read();rows.stream().sorted(java.util.Comparator.comparingLong(r->r.get("sequence").getAsLong())).forEach(r->ClerkSources.route(w,r));return rows;}
        public void write(JsonObject r)throws IOException{files.write(r);ClerkSources.route(w,r);}
        public int count()throws IOException{return files.count();}
        public long nextSequence()throws IOException{return files.nextSequence();}
      };
    });
  }

  static JsonObject capture(SettlementState state) {
    var root = new JsonObject();
    var towns = new JsonObject();
    for (var e : state.towns){var town=e.getAsJsonObject().deepCopy();for(String key:new ArrayList<>(town.keySet()))if(REPORT_FIELDS.contains(key))town.remove(key);towns.add(town.get("id").getAsString(),town);}
    root.add("towns", towns);
    var routes = new JsonObject();
    routes.add("version", state.routes.get("version").deepCopy());
    for (String key : List.of("trails", "sites", "roads", "teams")) {
      var records = new JsonObject();
      for (var e : state.routes.getAsJsonArray(key))
        records.add(e.getAsJsonObject().get("id").getAsString(), e.deepCopy());
      routes.add(key, records);
    }
    root.add("routes", routes);
    return root;
  }

  static void restore(SettlementState state, JsonObject root) {
    var towns = new JsonArray();
    root.getAsJsonObject("towns").entrySet().forEach(e -> {var town=e.getValue().getAsJsonObject().deepCopy();var old=state.towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").getAsString().equals(e.getKey())).findFirst().orElse(null);if(old!=null){for(String key:new ArrayList<>(town.keySet()))if(REPORT_FIELDS.contains(key))town.remove(key);for(var field:old.entrySet())if(REPORT_FIELDS.contains(field.getKey()))town.add(field.getKey(),field.getValue().deepCopy());}towns.add(town);});
    syncArray(state.towns, towns);
    var routes = RouteRules.empty();
    for (String key : List.of("trails", "sites", "roads", "teams")) {
      var records = new JsonArray();
      root.getAsJsonObject("routes")
          .getAsJsonObject(key)
          .entrySet()
          .forEach(e -> records.add(e.getValue().deepCopy()));
      routes.add(key, records);
    }
    syncObject(state.routes, routes);
  }

  private static String identity(JsonElement e) {
    if (!e.isJsonObject()) return null;
    var o = e.getAsJsonObject();
    return o.has("id")
        ? o.get("id").getAsString()
        : o.has("uuid") ? o.get("uuid").getAsString() : null;
  }

  private static void syncObject(JsonObject live, JsonObject source) {
    for (var key : new ArrayList<>(live.keySet())) if (!source.has(key)) live.remove(key);
    for (var e : source.entrySet()) {
      var old = live.get(e.getKey());
      var next = e.getValue();
      if (old != null && old.isJsonObject() && next.isJsonObject())
        syncObject(old.getAsJsonObject(), next.getAsJsonObject());
      else if (old != null && old.isJsonArray() && next.isJsonArray())
        syncArray(old.getAsJsonArray(), next.getAsJsonArray());
      else live.add(e.getKey(), next.deepCopy());
    }
  }

  private static void syncArray(JsonArray live, JsonArray source) {
    var old = new ArrayList<>(live.asList());
    var next = new ArrayList<JsonElement>();
    for (int i = 0; i < source.size(); i++) {
      var value = source.get(i);
      var id = identity(value);
      JsonElement matched = null;
      if (id != null)
        matched = old.stream().filter(e -> id.equals(identity(e))).findFirst().orElse(null);
      else if (i < old.size()) matched = old.get(i);
      if (matched != null && matched.isJsonObject() && value.isJsonObject()) {
        syncObject(matched.getAsJsonObject(), value.getAsJsonObject());
        next.add(matched);
      } else next.add(value.deepCopy());
    }
    live.asList().clear();
    next.forEach(live::add);
  }

  /** Legacy WALs may contain a complete town image. Drop only owned report
   * fields from the comparison copy; all core fields retain the original checks. */
  static JsonArray reportIndependentPatches(JsonArray patches){var result=new JsonArray();for(var value:patches){var p=value.getAsJsonObject().deepCopy();var path=p.getAsJsonArray("path");if(path.size()>1&&path.get(0).getAsString().equals("towns")){if(path.size()>2&&REPORT_FIELDS.contains(path.get(2).getAsString()))continue;if(path.size()==2)for(String side:List.of("before","after"))if(p.get(side).isJsonObject())for(String field:REPORT_FIELDS)p.getAsJsonObject(side).remove(field);}result.add(p);}return result;}

  static void applyState(ServerWorld w, JsonObject record) {
    var state = SettlementState.get(w);
    var token = record.get("id").getAsString();
    if (state.routeReceipts.has(token)) return;
    var root = capture(state);
    RouteJournal.apply(root, reportIndependentPatches(record.getAsJsonArray("patches")));
    // Validate the complete candidate before publishing any source/camp membership changes.
    var changedTowns = new java.util.HashSet<String>();
    for (var e : record.getAsJsonArray("patches")) {
      var path = e.getAsJsonObject().getAsJsonArray("path");
      if (path.size() > 1 && path.get(0).getAsString().equals("towns"))
        changedTowns.add(path.get(1).getAsString());
    }
    for (var id : changedTowns)
      if (root.getAsJsonObject("towns").has(id))
        SettlementPopulation.validate(root.getAsJsonObject("towns").getAsJsonObject(id));
    restore(state, root);
    state.routeReceipts.addProperty(token, true);
    state.checkpoint(w);
    // Checkpoint is a vanilla cache write, not custody proof. The checked WAL remains
    // authoritative.
  }

  static void terrain(ServerWorld w, JsonObject record) {
    terrain(w, record, (name, after) -> {});
  }

  static void terrain(ServerWorld w, JsonObject record, CustodyJournal.IOHook hook) {
    String id = record.get("id").getAsString();
    var groups = new LinkedHashMap<ChunkPos, List<JsonObject>>();
    for (var e : record.getAsJsonArray("edits")) {
      var edit = e.getAsJsonObject();
      var at = WorkerRoutes.point(edit, "at");
      WorkerRoutes.loaded(w, at);
      groups.computeIfAbsent(new ChunkPos(at), key -> new ArrayList<>()).add(edit);
    }
    var planned = RouteTerrainAdmission.states(w, record.getAsJsonArray("edits"));
    for (var group : groups.entrySet()) {
      var chunk = w.getChunk(group.getKey().x, group.getKey().z);
      if (RouteChunkReceipts.of(chunk).contains(id)) continue;
      for (var edit : group.getValue())
        if (FactionCustody.removalPending(w, WorkerRoutes.point(edit, "at")))
          throw new IllegalArgumentException(
              "Route terrain waits for pending faction surface/container custody; preserve paid WAL");
      var prepared = RouteTerrainAdmission.prepare(w, chunk, group.getValue(), planned, id);
      try {
        RouteTerrainAdmission.admit(w, prepared, id, hook);
      } catch (IOException ex) {
        throw new IllegalArgumentException(
            "Private terrain admission failed; no unproven blocks published", ex);
      }
    }
  }

  static boolean recover(ServerWorld w, JsonObject record) throws IOException {
    if (physical == null)
      throw new IllegalStateException("Checked native custody adapter is not installed");
    return RouteJournal.recover(
        disk(w),
        record,
        new RouteJournal.Effects() {
          public boolean physicalCommitted(String token) {
            return physical.committed(w, token);
          }

          public boolean physicalAborted(String token) {
            return physical.aborted(w, token);
          }

          public void terrain(JsonObject r) {
            RoutePersistence.terrain(w, r);
          }

          public void state(JsonObject r) {
            applyState(w, r);
          }
        });
  }

  private static final class Recovery {
    final Map<String, JsonObject> records = new LinkedHashMap<>();
    final Map<String, List<String>> orders = new HashMap<>();
    final Map<ChunkPos, List<String>> chunks = new HashMap<>();
    final LinkedHashSet<String> queue = new LinkedHashSet<>();

    void add(JsonObject record) {
      String id = record.get("id").getAsString();
      if (records.putIfAbsent(id, record) != null) return;
      String order = record.has("order") ? record.get("order").getAsString() : "";
      orders.computeIfAbsent(order, k -> new ArrayList<>()).add(id);
      var columns = new HashSet<ChunkPos>();
      for (var e : record.getAsJsonArray("edits"))
        columns.add(new ChunkPos(WorkerRoutes.point(e.getAsJsonObject(), "at")));
      for (var chunk : columns) chunks.computeIfAbsent(chunk, k -> new ArrayList<>()).add(id);
    }
  }

  private static final Map<ServerWorld, Recovery> recoveries = new WeakHashMap<>();

  private static Recovery recovery(ServerWorld w) {
    if (recoveries.containsKey(w)) return recoveries.get(w);
    var recovery = new Recovery();
    try {
      for (var record : disk(w).read()) {
        recovery.add(record);
        if (!SettlementState.get(w).routeReceipts.has(record.get("id").getAsString()))
          recovery.queue.add(record.get("id").getAsString());
      }
    } catch (IOException ex) {
      throw new IllegalArgumentException("Route WAL unreadable; stop new payments", ex);
    }
    recoveries.put(w, recovery);
    return recovery;
  }

  static void record(ServerWorld w, JsonObject record) {
    var recovery = recovery(w);
    recovery.add(record);
    recovery.queue.add(record.get("id").getAsString());
  }

  static void loaded(ServerWorld w, ChunkPos chunk) {
    var recovery = recovery(w);
    recovery.queue.addAll(recovery.chunks.getOrDefault(chunk, List.of()));
  }

  static void before(ServerWorld w, String order) {
    var recovery = recovery(w);
    for (var id : recovery.orders.getOrDefault(order, List.of())) {
      var record = recovery.records.get(id);
      if (record.get("phase").getAsString().equals("aborted")
          || SettlementState.get(w).routeReceipts.has(id)) continue;
      try {
        if (recover(w, record))
          throw new IllegalArgumentException(
              "Prior route action recovered; inspect its updated cursor before continuing");
        if (record.get("phase").getAsString().equals("aborted")) continue;
        throw new IllegalArgumentException(
            "Checked route custody remains pending; resolve the original WAL before another"
                + " payment");
      } catch (IOException ex) {
        throw new IllegalArgumentException("Checked route WAL failed; stop new payments", ex);
      }
    }
  }

  static void recover(ServerWorld w) {
    var recovery = recovery(w);
    int visits = Math.min(8, recovery.queue.size());
    for (int n = 0; n < visits; n++) {
      String id = recovery.queue.iterator().next();
      recovery.queue.remove(id);
      try {
        if (!recover(w, recovery.records.get(id))
            && !recovery.records.get(id).get("phase").getAsString().equals("aborted"))
          recovery.queue.add(id);
      } catch (IOException | RuntimeException ex) {
        recovery.queue.add(id);
        LivingVillages.LOGGER.debug("Route receipt recovery waits", ex);
      }
    }
  }
}
