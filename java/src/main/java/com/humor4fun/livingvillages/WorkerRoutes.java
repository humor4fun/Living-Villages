package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;

/** Loaded-world route orders. No chunk tickets, teleporting, invented stock or settler spawning. */
public final class WorkerRoutes {
  static final int[][] CARDINAL = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
  private static final Set<Block> SOIL =
      Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL);
  private static final Set<Block> NATURAL =
      Set.of(
          Blocks.GRASS_BLOCK,
          Blocks.DIRT,
          Blocks.COARSE_DIRT,
          Blocks.PODZOL,
          Blocks.STONE,
          Blocks.SAND,
          Blocks.DIRT_PATH);
  private static final Set<Block> COVER =
      Set.of(Blocks.AIR, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.SNOW);

  static JsonArray rows(ServerWorld w, String key) {
    return SettlementState.get(w).routes.getAsJsonArray(key);
  }

  static String text(JsonObject r, String k) {
    return r.get(k).getAsString();
  }

  static int number(JsonObject r, String k) {
    return r.get(k).getAsInt();
  }

  static BlockPos point(JsonObject r, String k) {
    return BlockPos.fromLong(r.get(k).getAsLong());
  }

  static JsonObject find(JsonArray list, String id) {
    return list.asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(r -> text(r, "id").equals(id))
        .findFirst()
        .orElse(null);
  }

  static JsonObject record(String from) {
    var r = new JsonObject();
    r.addProperty("id", UUID.randomUUID().toString());
    r.addProperty("from", from);
    r.addProperty("status", "Queued");
    return r;
  }

  static void save(ServerWorld w) {
    SettlementState.get(w).checkpoint(w);
  }

  static void loaded(ServerWorld w, BlockPos p) {
    if (p.getY() < w.getBottomY() + 2 || p.getY() >= w.getTopY() - 9 || !w.isChunkLoaded(p))
      throw new IllegalArgumentException("Route area is unloaded or outside safe build height");
  }

  static boolean reserved(ServerWorld w, String id) {
    for (var e : rows(w, "teams")) {
      var t = e.getAsJsonObject();
      if (text(t, "leader").equals(id)
          || t.getAsJsonArray("members").asList().stream()
              .anyMatch(m -> m.getAsString().equals(id))) return true;
    }
    return false;
  }

  static WorkerEntity worker(ServerWorld w, String id) {
    Entity e = w.getEntity(UUID.fromString(id));
    if (!(e instanceof WorkerEntity a) || !a.isAlive())
      throw new IllegalArgumentException(
          "Assigned worker is dead, missing or unloaded; supplies stay with survivors");
    FactionCustody.requireIdle(a);
    return a;
  }

  static void role(WorkerEntity a, String expected) {
    FactionCustody.requireIdle(a);
    if (!a.role().equals(expected))
      throw new IllegalArgumentException("Restore assigned " + expected + " profession");
  }

  static void tool(WorkerEntity a, Class<? extends Item> type) {
    if (WorkerEngine.tool(a, type, Blocks.DIRT.getDefaultState()).isEmpty())
      throw new IllegalArgumentException(
          "Supply an intact ordinary "
              + type.getSimpleName().replace("Item", "")
              + " in the worker pack");
  }

  static boolean walk(WorkerEntity a, BlockPos p) {
    loaded((ServerWorld) a.getWorld(), p);
    if (a.squaredDistanceTo(Vec3d.ofBottomCenter(p)) <= 3.24) {
      a.getNavigation().stop();
      return true;
    }
    a.getNavigation().startMovingTo(p.getX() + .5, p.getY(), p.getZ() + .5, .65);
    return false;
  }

  static boolean safe(ServerWorld w, BlockPos p, WorkerEntity a) {
    loaded(w, p);
    return !FactionCustody.removalPending(w, p)
        && !FactionCustody.removalPending(w, p.down())
        && !WorkerEngine.blocked(w, p, a)
        && !WorkerEngine.blocked(w, p.down(), a)
        && w.getBlockEntity(p.down()) == null
        && COVER.contains(w.getBlockState(p).getBlock())
        && w.getBlockState(p.up()).isAir()
        && w.getBlockState(p.down()).getFluidState().isEmpty()
        && NATURAL.contains(w.getBlockState(p.down()).getBlock());
  }

  static String block(ServerWorld w, BlockPos p) {
    return Registries.BLOCK.getId(w.getBlockState(p).getBlock()).toString();
  }

  static JsonObject edit(ServerWorld w, BlockPos p, Block after) {
    loaded(w, p);
    var e = new JsonObject();
    e.addProperty("at", p.asLong());
    e.addProperty("before", block(w, p));
    e.addProperty("beforeState", NativeCatalog.encode(w.getBlockState(p)));
    e.addProperty("afterState", NativeCatalog.encode(after.getDefaultState()));
    e.addProperty("after", Registries.BLOCK.getId(after).toString());
    return e;
  }

  static Item item(String id) {
    return Registries.ITEM.get(id.contains(":") ? Identifier.of(id) : Identifier.ofVanilla(id));
  }

  static void supplies(Inventory bag, Map<String, Integer> costs) {
    for (var c : costs.entrySet())
      if (NativeInventories.count(bag, item(c.getKey())) < c.getValue())
        throw new IllegalArgumentException(
            "Need " + c.getValue() + " ordinary " + c.getKey() + " in the carried pack");
  }

  static void action(
      ServerWorld w,
      JsonObject order,
      WorkerEntity a,
      Map<String, Integer> cost,
      JsonArray edits,
      Runnable finish) {
    action(w, order, a, cost, edits, finish, null, null, -1);
  }

  static void action(
      ServerWorld w,
      JsonObject order,
      WorkerEntity a,
      Map<String, Integer> cost,
      JsonArray edits,
      Runnable finish,
      Inventory output,
      BlockPos outputAt,
      int slot) {
    if (order.has("prepared")) throw new IllegalArgumentException(ServiceOrders.RECOVERY);
    RoutePersistence.before(w, text(order, "id"));
    if (RoutePersistence.physical == null)
      throw new IllegalArgumentException("Checked native route custody is unavailable");
    for (var e : edits) {
      var cell = e.getAsJsonObject();
      var p = point(cell, "at");
      loaded(w, p);
      if (WorkerEngine.blocked(w, p, a)
          || w.getBlockEntity(p) != null
          || !NativeCatalog.encode(w.getBlockState(p)).equals(text(cell, "beforeState")))
        throw new IllegalArgumentException(
            "Route changed or protected; preserve original blocks and stores");
    }
    var state = SettlementState.get(w);
    var before = RoutePersistence.capture(state);
    boolean initialReport=order.has("survey")&&text(order.getAsJsonObject("survey"),"stage").equals("preparing");
    JsonObject after;
    int reportRevision=order.has("survey")?(order.getAsJsonObject("survey").has("reportRevision")?number(order.getAsJsonObject("survey"),"reportRevision"):0)+1:0;
    try {
      finish.run();
      if(order.has("survey"))order.getAsJsonObject("survey").addProperty("reportRevision",reportRevision);
      after = RoutePersistence.capture(state);
    } finally {
      RoutePersistence.restore(state, before);
    }
    String reportPayload=null;
    if(order.has("survey"))reportPayload=ExplorerReport.encode(ExplorerReport.build(after.getAsJsonObject("routes").getAsJsonObject("trails").getAsJsonObject(text(order,"id")),w.getRegistryKey().getValue().toString()));
    var changes=RouteInventoryPlan.plan(w,a,cost,!edits.isEmpty(),output,outputAt,slot,order.has("survey")?text(order,"id"):null,reportPayload,initialReport);
    try {
      var record =
          RouteJournal.prepare(RoutePersistence.disk(w), edits, before, after, text(order, "id"));
      RoutePersistence.record(w, record);
      RouteJournal.commit(
          RoutePersistence.disk(w),
          record,
          () -> RoutePersistence.physical.commit(w, text(record, "id"), changes));
      if (!RoutePersistence.recover(w, record))
        throw new IllegalArgumentException("Native route custody remains pending");
    } catch (java.io.IOException ex) {
      throw new IllegalArgumentException(
          "Checked route WAL failed; retain recovery intent: " + ex.getMessage(), ex);
    }
  }

  static boolean ownsDuty(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (reserved(w, worker.getUuidAsString()) || worker.role().equals("explorer") && ExplorerExpeditions.active(w,worker)!=null) return true;
    if (!worker.role().equals("road_builder") || NativeFactions.hostile(town)) return false;
    return rows(w, "roads").asList().stream()
            .anyMatch(e -> text(e.getAsJsonObject(), "staff").equals(worker.getUuidAsString()))
        || rows(w, "sites").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .anyMatch(s -> s.get("from").equals(town.get("id")) && !s.get("marked").getAsBoolean())
        || rows(w, "trails").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .anyMatch(t -> t.get("from").equals(town.get("id")) && t.has("to") && !t.has("road"));
  }

  public static void step(ServerWorld w, JsonObject town, WorkerEntity a) {
    NativeFactions.requireFriendly(town);
    FactionCustody.requireIdle(a);
    // Reserved followers never run their old duties or unload the founding kit.
    var team =
        rows(w, "teams").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(t -> text(t, "leader").equals(a.getUuidAsString()))
            .findFirst()
            .orElse(null);
    if (team != null) {
      team(w, town, a, team);
      return;
    }
    if (reserved(w, a.getUuidAsString())) {
      WorkerEngine.status(a, "Walking with the Pioneer team");
      return;
    }
    if (a.role().equals("explorer")) ExplorerExpeditions.step(w, town, a);
    else if (a.role().equals("road_builder")) road(w, town, a);
    else WorkerEngine.status(a, "Use Routes to send this Pioneer to a marked survey site");
  }

  static JsonObject trail(ServerWorld w, JsonObject town, WorkerEntity a) {
    var old =
        rows(w, "trails").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(
                t ->
                    text(t, "staff").equals(a.getUuidAsString())
                        && !t.get("complete").getAsBoolean())
            .findFirst()
            .orElse(null);
    if (old != null) return old;
    if (rows(w, "trails").size() >= RouteRules.TRAILS)
      throw new IllegalArgumentException("World trail limit reached (48)");
    var start = WorkerEngine.surface(w, a.getBlockPos());
    if (start == null || !safe(w, start, a))
      throw new IllegalArgumentException("Explorer needs a safe loaded starting point");
    var t = record(text(town, "id"));
    t.addProperty("staff", a.getUuidAsString());
    t.addProperty("complete", false);
    var points = new JsonArray();
    points.add(start.asLong());
    t.add("points", points);
    var known =
        SettlementState.get(w).towns.asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(
                o ->
                    o != town
                        && rows(w, "trails").asList().stream()
                            .map(JsonElement::getAsJsonObject)
                            .noneMatch(
                                r ->
                                    r.has("to")
                                        && r.get("from").equals(town.get("id"))
                                        && r.get("to").equals(o.get("id"))))
            .min(
                Comparator.comparingDouble(o -> SettlementRuntime.pos(o).getSquaredDistance(start)))
            .orElse(null);
    int[] d = CARDINAL[Math.floorMod(a.getUuid().hashCode() + rows(w, "trails").size(), 4)];
    t.addProperty(
        "goal",
        (known == null
                ? SettlementRuntime.pos(town).add(d[0] * 512, 0, d[1] * 512)
                : SettlementRuntime.pos(known))
            .asLong());
    rows(w, "trails").add(t);
    save(w);
    return t;
  }

  static void explore(ServerWorld w, JsonObject town, WorkerEntity a) {
    tool(a, ShovelItem.class);
    var t = trail(w, town, a);
    if (t.has("prepared")) throw new IllegalArgumentException(ServiceOrders.RECOVERY);
    var points = t.getAsJsonArray("points");
    var p = BlockPos.fromLong(points.get(points.size() - 1).getAsLong());
    if (!walk(a, p)) {
      WorkerEngine.status(a, "Walking the narrow exploration trail");
      return;
    }
    // Discover only physically loaded villagers; saved remote towns are destinations, never loaded
    // by us.
    var dest = SettlementRuntime.nearest(w, p, 24);
    if (dest == null
        && w.getEntitiesByClass(
                    net.minecraft.entity.passive.VillagerEntity.class,
                    new Box(p).expand(24),
                    v -> !(v instanceof WorkerEntity))
                .size()
            >= 3) dest = SettlementRuntime.discover(w, p);
    if (dest != null && dest != town) {
      t.addProperty("to", text(dest, "id"));
      t.addProperty("complete", true);
      save(w);
      return;
    }
    if (points.size() >= RouteRules.TRAIL_LENGTH)
      throw new IllegalArgumentException("Trail survey reached its length budget (1024)");
    if (points.size() % 48 == 0) survey(w, town, a, t, p);
    var used = new HashSet<Long>();
    for (var e : points) {
      var q = BlockPos.fromLong(e.getAsLong());
      used.add(new BlockPos(q.getX(), 0, q.getZ()).asLong());
    }
    var goal = point(t, "goal");
    BlockPos best = null;
    double score = Double.POSITIVE_INFINITY;
    for (var d : CARDINAL)
      for (int dy : new int[] {0, 1, -1}) {
        var q = p.add(d[0], dy, d[1]);
        if (used.contains(new BlockPos(q.getX(), 0, q.getZ()).asLong()) || !w.isChunkLoaded(q))
          continue;
        if (!safe(w, q, a)) continue;
        double s =
            Math.abs(q.getX() - goal.getX()) + Math.abs(q.getZ() - goal.getZ()) + Math.abs(dy) * .5;
        if (s < score) {
          score = s;
          best = q;
        }
      }
    if (best == null)
      throw new IllegalArgumentException(
          "Trail blocked by water, cliff or protected terrain; Explorers never bridge gaps");
    var q = best;
    var edits = new JsonArray();
    if (!w.getBlockState(q).isAir()) edits.add(edit(w, q, Blocks.AIR));
    if (SOIL.contains(w.getBlockState(q.down()).getBlock()))
      edits.add(edit(w, q.down(), Blocks.DIRT_PATH));
    action(w, t, a, Map.of(), edits, () -> points.add(q.asLong()));
    WorkerEngine.status(a, "Surveying narrow trail · " + points.size() + " / 1024");
  }

  static void survey(ServerWorld w, JsonObject town, WorkerEntity a, JsonObject trail, BlockPos p) {
    if (rows(w, "sites").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .filter(s -> s.get("from").equals(town.get("id")))
                .count()
            >= RouteRules.SITES_PER_TOWN
        || rows(w, "sites").size() >= RouteRules.SITES
        || rows(w, "sites").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .anyMatch(s -> point(s, "at").isWithinDistance(p, 96))
        || SettlementRuntime.nearest(w, p, 160) != null) return;
    for (int x : new int[] {-12, 0, 12})
      for (int z : new int[] {-12, 0, 12}) {
        var at = WorkerEngine.surface(w, p.add(x, 0, z));
        if (at == null || Math.abs(at.getY() - p.getY()) > 1 || !safe(w, at, a)) return;
      }
    var s = record(text(town, "id"));
    s.addProperty("at", p.asLong());
    s.addProperty("trail", text(trail, "id"));
    s.addProperty("index", trail.getAsJsonArray("points").size() - 1);
    s.addProperty("marked", false);
    rows(w, "sites").add(s);
    save(w);
  }

  static void mark(ServerWorld w, JsonObject town, WorkerEntity a, JsonObject s) {
    var p = point(s, "at").east(2);
    loaded(w, p);
    if (!walk(a, point(s, "at"))) return;
    if (!w.getBlockState(p).isAir() || !w.getBlockState(p.down()).isSolidBlock(w, p.down()))
      throw new IllegalArgumentException("Survey marker needs clear supported ground");
    var edits = new JsonArray();
    edits.add(edit(w, p, Blocks.OAK_SIGN));
    var lines = new JsonArray();
    for (String line :
        List.of(
            "New settlement", text(s, "id").substring(0, 8), "Surveyed site", text(town, "name")))
      lines.add(line);
    edits.get(0).getAsJsonObject().add("lines", lines);
    action(
        w,
        s,
        a,
        Map.of("oak_log", 1),
        edits,
        () -> {
          s.addProperty("marked", true);
          s.addProperty("marker", p.asLong());
        });
  }

  static void sign(ServerWorld w, BlockPos p, List<String> lines) {
    if (!(w.getBlockEntity(p) instanceof SignBlockEntity sign))
      throw new IllegalArgumentException("Native sign is unavailable");
    for (boolean front : new boolean[] {true, false}) {
      var text = sign.getText(front);
      for (int i = 0; i < Math.min(4, lines.size()); i++)
        text = text.withMessage(i, Text.literal(lines.get(i)));
      sign.setText(text, front);
    }
    sign.setWaxed(true);
    sign.markDirty();
    w.updateListeners(p, w.getBlockState(p), w.getBlockState(p), Block.NOTIFY_ALL);
  }

  public static JsonObject orderRoad(
      ServerWorld w, JsonObject town, WorkerEntity a, String destination) {
    return orderRoad(w, town, a, destination, false);
  }

  /** Caravan-only commercial admission; generic resident/faction route guards remain intact. */
  static JsonObject orderCommercialRoad(
      ServerWorld w, JsonObject town, WorkerEntity a, String destination) {
    return orderRoad(w, town, a, destination, true);
  }

  private static JsonObject orderRoad(
      ServerWorld w, JsonObject town, WorkerEntity a, String destination, boolean commercial) {
    NativeFactions.requireFriendly(town);
    role(a, "road_builder");
    if (PublicSpaces.assigned(w,a)) throw new IllegalArgumentException("Finish the assigned public work first");
    if (reserved(w, a.getUuidAsString()))
      throw new IllegalArgumentException("Worker is reserved by a founding team");
    var to = find(SettlementState.get(w).towns, destination);
    if (to == null || to == town)
      throw new IllegalArgumentException("Choose a different surveyed settlement ID from Routes");
    if (!commercial) NativeFactions.requireFriendly(to);
    else if (!CaravanRules.eligible(town)
        || !CaravanRules.eligible(to)
        || !SettlementRuntime.pos(town).isWithinDistance(SettlementRuntime.pos(to), 8192))
      throw new IllegalArgumentException(
          "Commercial roads need two qualifying towns within the existing route limit");
    var existing =
        rows(w, "roads").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(r -> r.get("from").equals(town.get("id")) && r.get("to").equals(to.get("id")))
            .findFirst()
            .orElse(null);
    if (existing != null) throw new IllegalArgumentException("That road already has a saved order");
    if (rows(w, "roads").size() >= RouteRules.ROADS)
      throw new IllegalArgumentException("World road limit reached (276)");
    if (rows(w, "roads").asList().stream()
        .map(JsonElement::getAsJsonObject)
        .anyMatch(r -> text(r, "staff").equals(a.getUuidAsString())))
      throw new IllegalArgumentException("This Road Builder already maintains a route");
    var r = record(text(town, "id"));
    r.addProperty("to", destination);
    r.addProperty("staff", a.getUuidAsString());
    r.addProperty("goal", SettlementRuntime.pos(to).asLong());
    r.addProperty("cursor", 0);
    r.addProperty("audit", 0);
    r.addProperty("level", 0);
    r.addProperty("ready", false);
    var p = WorkerEngine.surface(w, a.getBlockPos());
    if (p == null) throw new IllegalArgumentException("Road entrance unavailable");
    var pts = new JsonArray();
    pts.add(p.asLong());
    r.add("points", pts);
    r.add("tiles", new JsonArray());
    PublicSpaces.roadMaterial(w,town,r,0);
    rows(w, "roads").add(r);
    save(w);
    return r;
  }

  static void road(ServerWorld w, JsonObject town, WorkerEntity a) {
    role(a, "road_builder");
    if (!a.isAlive() || !FarmerOrders.housed(w, town, a))
      throw new IllegalArgumentException("Restore the Road Builder's assigned bed and load their home");
    tool(a, ShovelItem.class);
    tool(a, PickaxeItem.class);
    var site =
        rows(w, "sites").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(s -> s.get("from").equals(town.get("id")) && !s.get("marked").getAsBoolean())
            .findFirst()
            .orElse(null);
    if (site != null) {
      mark(w, town, a, site);
      return;
    }
    var r =
        rows(w, "roads").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(o -> text(o, "staff").equals(a.getUuidAsString()))
            .findFirst()
            .orElse(null);
    if (r == null) {
      var trail =
          rows(w, "trails").asList().stream()
              .map(JsonElement::getAsJsonObject)
              .filter(t -> t.get("from").equals(town.get("id")) && t.has("to") && !t.has("road"))
              .findFirst()
              .orElse(null);
      if (trail == null)
        throw new IllegalArgumentException(
            "Waiting for Explorer connection; use Routes to order a road to a known settlement");
      r = orderRoad(w, town, a, text(trail, "to"));
      trail.addProperty("road", text(r, "id"));
      save(w);
    }
    if (r.has("prepared")) throw new IllegalArgumentException(ServiceOrders.RECOVERY);
    if (r.has("bridge")) {
      bridge(w, a, r);
      return;
    }
    var pts = r.getAsJsonArray("points");
    int cursor = number(r, "cursor");
    if (cursor < pts.size()) {
      pave(w, a, r, BlockPos.fromLong(pts.get(cursor).getAsLong()), cursor, false);
      return;
    }
    if (r.get("ready").getAsBoolean()) {
      var selected = RoadPatrol.dispatch(w, town, a, r);
      if (selected == null) {
        WorkerEngine.status(a, "Another Road Builder is already inspecting this order");
        return;
      }
      try {
        audit(w, a, selected);
      } catch (IllegalArgumentException blocked) {
        // Navigation, obstruction and supply failures yield the next shift.
        if (!selected.has("prepared")) {
          selected.addProperty("status", blocked.getMessage());
          if (selected.has("patrol")) RoadPatrol.release(selected);
          SettlementState.get(w).markDirty();
        }
        throw blocked;
      }
      return;
    }
    var p = BlockPos.fromLong(pts.get(pts.size() - 1).getAsLong());
    var goal = point(r, "goal");
    if (p.getManhattanDistance(goal) <= 12) {
      r.addProperty("ready", true);
      save(w);
      return;
    }
    if (pts.size() >= RouteRules.ROAD_LENGTH)
      throw new IllegalArgumentException("Road length limit reached (8192)");
    var used = new HashSet<Long>();
    for (var e : pts) {
      var q = BlockPos.fromLong(e.getAsLong());
      used.add(new BlockPos(q.getX(), 0, q.getZ()).asLong());
    }
    var choices = new ArrayList<BlockPos>();
    for (var d : CARDINAL)
      for (int dy : new int[] {0, 1, -1}) {
        var q = p.add(d[0], dy, d[1]);
        if (!w.isChunkLoaded(q) || used.contains(new BlockPos(q.getX(), 0, q.getZ()).asLong()))
          continue;
        if (stripSafe(w, a, q, p)) choices.add(q);
      }
    choices.sort(Comparator.comparingInt(q -> q.getManhattanDistance(goal)));
    if (!choices.isEmpty()
        && choices.get(0).getManhattanDistance(goal) < p.getManhattanDistance(goal)) {
      pts.add(choices.get(0).asLong());
      save(w);
      return;
    }
    // Survey a straight loaded gap incrementally; no unbounded scan or air clearing.
    int dx = goal.getX() - p.getX(), dz = goal.getZ() - p.getZ();
    var d =
        Math.abs(dx) > Math.abs(dz)
            ? new int[] {Integer.signum(dx), 0}
            : new int[] {0, Integer.signum(dz)};
    int bridges =
        rows(w, "roads").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .mapToInt(
                route ->
                    (route.has("bridges") ? number(route, "bridges") : 0)
                        + (route.has("bridge") ? 1 : 0))
            .sum();
    if (bridges >= RouteRules.BRIDGES)
      throw new IllegalArgumentException("World bridge record limit reached (512)");
    var b = new JsonObject();
    b.addProperty("from", p.asLong());
    b.addProperty("dx", d[0]);
    b.addProperty("dz", d[1]);
    b.addProperty("scan", 1);
    b.addProperty("built", 0);
    b.addProperty("gap", false);
    r.add("bridge", b);
    save(w);
  }

  static List<BlockPos> strip(BlockPos p, BlockPos prev) {
    return p.getX() != prev.getX()
        ? List.of(p, p.north(), p.south())
        : List.of(p, p.east(), p.west());
  }

  static boolean stripSafe(ServerWorld w, WorkerEntity a, BlockPos p, BlockPos prev) {
    for (var q : strip(p, prev)) if (!w.isChunkLoaded(q) || !safe(w, q, a)) return false;
    return true;
  }

  static void pave(
      ServerWorld w, WorkerEntity a, JsonObject r, BlockPos p, int index, boolean repair) {
    var pts = r.getAsJsonArray("points");
    var prev =
        BlockPos.fromLong(
            pts.get(index == 0 ? Math.min(1, pts.size() - 1) : index - 1).getAsLong());
    if (pts.size() == 1) {
      var goal = point(r, "goal");
      int dx = goal.getX() - p.getX(), dz = goal.getZ() - p.getZ();
      prev =
          Math.abs(dx) > Math.abs(dz)
              ? p.add(Integer.signum(dx), 0, 0)
              : p.add(0, 0, Integer.signum(dz));
    }
    if (!walk(a, p)) {
      WorkerEngine.status(a, "Walking to road work order");
      return;
    }
    Block material = PublicSpaces.roadMaterial(w, find(SettlementState.get(w).towns,text(r,"from")), r, number(r,"level"));
    var edits = new JsonArray();
    for (var q : strip(p, prev)) {
      loaded(w, q);
      var ground = w.getBlockState(q.down());
      var receipt = r.getAsJsonArray("tiles").asList().stream()
          .map(JsonElement::getAsJsonObject)
          .filter(t -> point(t, "at").equals(q.down())).findFirst().orElse(null);
      boolean owned = receipt != null && RoadPatrol.matches(w, receipt);
      if (repair && (receipt == null || receipt.has("bridge"))) continue;
      if (repair || receipt != null) {
        if (!(owned || repair && ground.isAir())
            || w.getBlockEntity(q.down()) != null || !w.getBlockState(q).isAir()
            || !w.getBlockState(q.up()).isAir() || WorkerEngine.blocked(w, q, a)
            || WorkerEngine.blocked(w, q.down(), a)
            || FactionCustody.removalPending(w, q.down()) || FactionCustody.removalPending(w, q))
          throw new IllegalArgumentException(
              "Road repair blocked by changed terrain; player edits preserved");
      } else if (!safe(w, q, a)) {
        throw new IllegalArgumentException(
            "Road strip obstructed, wet or changed; player blocks are preserved");
      }
      if (ground.isOf(material)) continue;
      if (!w.getBlockState(q).isAir()) edits.add(edit(w, q, Blocks.AIR));
      edits.add(edit(w, q.down(), material));
    }
    if (edits.isEmpty()) {
      if (repair && r.has("damageAt") && strip(p, prev).stream()
          .anyMatch(q -> q.down().equals(point(r, "damageAt")))) r.remove("damageAt");
      r.addProperty(repair ? "audit" : "cursor", repair ? number(r, "audit") + 1 : index + 1);
      save(w);
      return;
    }
    var rr = r;
    action(
        w,
        r,
        a,
        Map.of(number(r,"level") == 0 ? "cobblestone" : Registries.BLOCK.getId(material).toString(),
            (int) edits.asList().stream().filter(e -> !text(e.getAsJsonObject(),"after").equals("minecraft:air")).count()),
        edits,
        () -> {
          for (var e : edits)
            if (!text(e.getAsJsonObject(), "after").equals("minecraft:air")) {
              var cells = rr.getAsJsonArray("tiles");
              cells
                  .asList()
                  .removeIf(
                      old -> old.getAsJsonObject().get("at").equals(e.getAsJsonObject().get("at")));
              cells.add(e.deepCopy());
            }
          if (repair) {
            if (rr.has("damageAt") && edits.asList().stream().map(JsonElement::getAsJsonObject)
                .anyMatch(e -> point(e,"at").equals(point(rr,"damageAt")))) rr.remove("damageAt");
            rr.addProperty("audit", number(rr, "audit") + 1);
          }
          else rr.addProperty("cursor", index + 1);
        });
    WorkerEngine.status(a, "Supplied three-block road · " + number(r, "cursor"));
  }

  static void audit(ServerWorld w, WorkerEntity a, JsonObject r) {
    var pts = r.getAsJsonArray("points");
    int i = number(r, "audit") % pts.size();
    if (r.has("damageAt")) {
      var damage = point(r, "damageAt");
      double nearest = Double.POSITIVE_INFINITY;
      for (int n = 0; n < pts.size(); n++) {
        double distance = BlockPos.fromLong(pts.get(n).getAsLong()).getSquaredDistance(damage);
        if (distance < nearest) {
          nearest = distance;
          i = n;
        }
      }
      r.addProperty("audit", i);
    }
    var p = BlockPos.fromLong(pts.get(i).getAsLong());
    if (!walk(a, p)) {
      if (!r.has("damageAt") || !w.getBlockState(p.down()).isAir()) return;
      // Approach holes from intact neighbors without placing the worker in the gap.
      for (int step : new int[] {-1, 1}) {
        if (i + step < 0 || i + step >= pts.size()) continue;
        var near = BlockPos.fromLong(pts.get(i + step).getAsLong());
        if (!w.isChunkLoaded(near) || !w.getBlockState(near.down()).isSolidBlock(w,near.down())) continue;
        walk(a, near);
        return;
      }
      return;
    }
    RoadPatrol.release(r);
    RoadPatrol.increment(r, "inspections", 65535);
    r.addProperty("status", "Inspecting strip " + i + " of " + pts.size());
    if (!r.has("damageAt") && signpost(w, a, r, p)) return;
    // Bridge cells retain their own immutable expected states, including guard rails.
    var tiles = r.getAsJsonArray("tiles");
    for (var e : tiles) {
      var t = e.getAsJsonObject();
      var q = point(t, "at");
      if (r.has("damageAt") && !point(r, "damageAt").equals(q)) continue;
      if (!r.has("damageAt") && !q.isWithinDistance(p, 4)) continue;
      loaded(w, q);
      if (RoadPatrol.matches(w, t)) {
        if (r.has("damageAt")) r.remove("damageAt");
        continue;
      }
      if (!r.has("damageAt")) {
        r.addProperty("damageAt", q.asLong());
        RoadPatrol.increment(r,"damageReports",65535);
      }
      if (!w.getBlockState(q).isAir() || w.getBlockEntity(q) != null
          || FactionCustody.removalPending(w,q) || WorkerEngine.blocked(w,q,a))
        throw new IllegalArgumentException(
            "Road repair blocked by changed player block; preserved");
      if (t.has("bridge")) {
        var edits = new JsonArray();
        if (!q.isWithinDistance(a.getBlockPos(), 6))
          throw new IllegalArgumentException("Bridge repair waits for a nearby work face");
        var replacement = edit(w, q, Registries.BLOCK.get(Identifier.of(text(t, "after"))));
        edits.add(replacement);
        String supply = text(t, "after");
        if (!Set.of("minecraft:cobblestone","minecraft:oak_fence","minecraft:lantern").contains(supply))
          throw new IllegalArgumentException("Unrecognized bridge material; preserve the original tile");
        action(w, r, a, Map.of(supply, 1), edits, () -> {
          if (r.has("damageAt") && point(r,"damageAt").equals(q)) r.remove("damageAt");
        });
        return;
      }
    }
    // Bridge centers are skipped by surface widening, but their tiles were audited above.
    if (r.has("bridgePoints")
        && r.getAsJsonArray("bridgePoints").contains(new JsonPrimitive(p.asLong()))) {
      r.addProperty("audit", number(r, "audit") + 1);
      save(w);
      return;
    }
    pave(w, a, r, p, i, true);
  }

  static BlockPos bridgePoint(JsonObject b, int n, int lane) {
    var from = point(b, "from");
    int dx = number(b, "dx"), dz = number(b, "dz");
    int y =
        b.has("length")
            ? RouteRules.bridgeY(from.getY(), number(b, "toY"), number(b, "length"), n)
            : from.getY();
    return new BlockPos(from.getX() + dx * n - dz * lane, y, from.getZ() + dz * n + dx * lane);
  }

  static void bridge(ServerWorld w, WorkerEntity a, JsonObject r) {
    var b = r.getAsJsonObject("bridge");
    if (!b.has("length")) {
      for (int visit = 0; visit < 24; visit++) {
        int n = number(b, "scan");
        if (n > RouteRules.BRIDGE_LENGTH)
          throw new IllegalArgumentException("Bridge survey length budget reached (4096)");
        var p = bridgePoint(b, n, 0);
        loaded(w, p);
        BlockPos landing = null;
        for (int dy : new int[] {0, 1, -1, 2, -2}) {
          var q = p.up(dy);
          if (stripSafe(w, a, q, q.add(-number(b, "dx"), 0, -number(b, "dz")))) {
            landing = q;
            break;
          }
        }
        if (landing != null && n >= 2 && b.get("gap").getAsBoolean()) {
          if (r.getAsJsonArray("points").size() + n > RouteRules.ROAD_LENGTH)
            throw new IllegalArgumentException("Bridge exceeds remaining road point budget");
          b.addProperty("length", n);
          b.addProperty("toY", landing.getY());
          b.addProperty("verify", 0);
          save(w);
          return;
        }
        // Only a genuinely open/wet gap qualifies; houses, trees and stores stop the survey.
        for (int lane = -2; lane <= 2; lane++) {
          var q = bridgePoint(b, n, lane);
          loaded(w, q);
          if (WorkerEngine.blocked(w, q, a)
              || w.getBlockEntity(q) != null
              || !(w.getBlockState(q).isAir() || w.getBlockState(q).isOf(Blocks.WATER)))
            throw new IllegalArgumentException(
                "Bridge survey obstructed; no player blocks are cleared");
        }
        if (!w.getBlockState(p.down()).isSolidBlock(w, p.down())) b.addProperty("gap", true);
        b.addProperty("scan", n + 1);
      }
      save(w);
      WorkerEngine.status(a, "Surveying loaded bridge span · " + number(b, "scan"));
      return;
    }
    // Complete geometry/approach verification before spending or building any section.
    if (number(b, "verify") <= number(b, "length")) {
      int n = number(b, "verify");
      bridgeEdits(w, a, b, n);
      b.addProperty("verify", n + 1);
      save(w);
      return;
    }
    int n = number(b, "built");
    if (n > number(b, "length")) {
      r.addProperty("bridges", (r.has("bridges") ? number(r, "bridges") : 0) + 1);
      r.remove("bridge");
      save(w);
      return;
    }
    var at = bridgePoint(b, Math.max(0, n - 1), 0);
    if (!walk(a, at)) {
      WorkerEngine.status(a, "Walking to guarded bridge approach");
      return;
    }
    var edits = bridgeEdits(w, a, b, n);
    action(
        w,
        r,
        a,
        Map.of("cobblestone", 8, "oak_log", 2),
        edits,
        () -> {
          for (var e : edits) {
            var cell = e.getAsJsonObject().deepCopy();
            cell.addProperty("bridge", true);
            r.getAsJsonArray("tiles").add(cell);
          }
          var p = bridgePoint(b, n, 0);
          if (!r.has("bridgePoints")) r.add("bridgePoints", new JsonArray());
          if (n > 0) {
            r.getAsJsonArray("points").add(p.asLong());
            r.getAsJsonArray("bridgePoints").add(p.asLong());
          }
          // Raised abutment at index zero replaces the surface path point.
          else {
            var pts = r.getAsJsonArray("points");
            pts.set(pts.size() - 1, new JsonPrimitive(p.asLong()));
            r.getAsJsonArray("bridgePoints").add(p.asLong());
          }
          r.addProperty("cursor", r.getAsJsonArray("points").size());
          b.addProperty("built", n + 1);
        });
    WorkerEngine.status(
        a, "Building guarded five-block bridge · " + n + " / " + number(b, "length"));
  }

  static JsonArray bridgeEdits(ServerWorld w, WorkerEntity a, JsonObject b, int n) {
    var edits = new JsonArray();
    int length = number(b, "length");
    // Three walkable center lanes, raised continuous stone/fence edges and periodic piers.
    // Native full blocks form one-block steps, matching the shared stepped arch.
    if (n == 0 || n == length || n % 16 == 0)
      for (int lane : new int[] {-2, 2}) {
        var p = bridgePoint(b, n, lane).down();
        int depth = 0;
        while (depth < 96) {
          var q = p.down(depth + 1);
          loaded(w, q);
          if (w.getBlockState(q).isSolidBlock(w, q) && w.getBlockEntity(q) == null) break;
          if (!w.getBlockState(q).isAir() && !w.getBlockState(q).isOf(Blocks.WATER))
            throw new IllegalArgumentException("Bridge pier foundation obstructed");
          depth++;
        }
        if (depth == 96)
          throw new IllegalArgumentException(
              "Bridge pier needs a solid foundation within 96 blocks");
        for (int d = depth; d > 0; d--)
          bridgeCell(w, a, edits, p.down(d), Blocks.COBBLESTONE, n == 0 || n == length);
      }
    for (int lane = -2; lane <= 2; lane++) {
      var p = bridgePoint(b, n, lane);
      for (int h = 0; h < 3; h++) {
        var q = p.up(h);
        loaded(w, q);
        if (Math.abs(lane) < 2 && !w.getBlockState(q).isAir())
          throw new IllegalArgumentException("Bridge walking clearance is obstructed");
      }
      bridgeCell(w, a, edits, p.down(), Blocks.COBBLESTONE, n == 0 || n == length);
      if (Math.abs(lane) == 2) {
        bridgeCell(w, a, edits, p, Blocks.COBBLESTONE, false);
        boolean tower = n == 0 || n == length || n % 16 == 0;
        int cap = Math.min(7, Math.max(2, length / 4)), bottom = Math.min(3, cap);
        double u = (double) n / length;
        int cable = bottom + (int) Math.round((cap - bottom) * (1 - 4 * u * (1 - u)));
        if (tower) {
          for (int h = 1; h <= cap; h++)
            bridgeCell(w, a, edits, p.up(h), Blocks.COBBLESTONE, false);
          bridgeCell(w, a, edits, p.up(cap + 1), Blocks.LANTERN, false);
        } else {
          bridgeCell(w, a, edits, p.up(), Blocks.OAK_FENCE, false);
          int low = p.getY() + cable;
          for (int neighbor : new int[] {n - 1, n + 1})
            if (neighbor >= 0 && neighbor <= length) {
              double v = (double) neighbor / length;
              low =
                  Math.min(
                      low,
                      bridgePoint(b, neighbor, lane).getY()
                          + bottom
                          + (int) Math.round((cap - bottom) * (1 - 4 * v * (1 - v))));
            }
          for (int y = low; y <= p.getY() + cable; y++)
            bridgeCell(w, a, edits, new BlockPos(p.getX(), y, p.getZ()), Blocks.OAK_FENCE, false);
          if (n % 4 == 0)
            for (int h = 2; h < cable; h++)
              bridgeCell(w, a, edits, p.up(h), Blocks.OAK_FENCE, false);
        }
      }
    }
    return edits;
  }

  static void bridgeCell(
      ServerWorld w, WorkerEntity a, JsonArray edits, BlockPos p, Block after, boolean bank) {
    loaded(w, p);
    var state = w.getBlockState(p);
    if (WorkerEngine.blocked(w, p, a)
        || w.getBlockEntity(p) != null
        || !(state.isAir()
            || state.isOf(Blocks.WATER)
            || bank && NATURAL.contains(state.getBlock())))
      throw new IllegalArgumentException(
          "Bridge geometry changed or protected; original blocks preserved");
    edits.asList().removeIf(e -> point(e.getAsJsonObject(), "at").equals(p));
    edits.add(edit(w, p, after));
  }

  static boolean signpost(ServerWorld w, WorkerEntity a, JsonObject r, BlockPos p) {
    if (!r.has("signs")) r.add("signs", new JsonArray());
    var at = p.add(2, 0, 2);
    if (r.getAsJsonArray("signs").contains(new JsonPrimitive(at.asLong()))) return false;
    var directions = new HashSet<String>();
    var names = new ArrayList<String>();
    for (var e : rows(w, "roads")) {
      var other = e.getAsJsonObject();
      if (!other.get("ready").getAsBoolean()) continue;
      var points = other.getAsJsonArray("points");
      for (int i = 0; i < points.size(); i++)
        if (BlockPos.fromLong(points.get(i).getAsLong()).equals(p)) {
          for (int neighbor : new int[] {i - 1, i + 1})
            if (neighbor >= 0 && neighbor < points.size()) {
              var next = BlockPos.fromLong(points.get(neighbor).getAsLong());
              directions.add((next.getX() - p.getX()) + "," + (next.getZ() - p.getZ()));
            }
          var dest = find(SettlementState.get(w).towns, text(other, "to"));
          var goal = point(other, "goal");
          if (dest != null)
            names.add(
                RouteRules.direction(goal.getX() - p.getX(), goal.getZ() - p.getZ())
                    + " "
                    + text(dest, "name").substring(0, Math.min(12, text(dest, "name").length()))
                    + " "
                    + (points.size() - 1 - i)
                    + "b");
          break;
        }
    }
    if (directions.size() < 3 || names.size() < 2) return false;
    loaded(w, at);
    if (!w.getBlockState(at).isAir() || !w.getBlockState(at.down()).isSolidBlock(w, at.down()))
      return false;
    var edits = new JsonArray();
    edits.add(edit(w, at, Blocks.OAK_SIGN));
    var lines = new JsonArray();
    lines.add("Trade routes");
    names.subList(0, Math.min(3, names.size())).forEach(lines::add);
    edits.get(0).getAsJsonObject().add("lines", lines);
    action(w, r, a, Map.of("oak_log", 1), edits, () -> r.getAsJsonArray("signs").add(at.asLong()));
    return true;
  }

  public static void send(ServerWorld w, JsonObject town, WorkerEntity leader, String siteId) {
    NativeFactions.requireFriendly(town);
    role(leader, "pioneer");
    var site = find(rows(w, "sites"), siteId);
    if (site == null
        || !site.get("from").equals(town.get("id"))
        || !site.get("marked").getAsBoolean()
        || site.has("claimed"))
      throw new IllegalArgumentException(
          "Choose an unclaimed marked site surveyed from this settlement");
    loaded(w, point(site, "marker"));
    if (!(w.getBlockEntity(point(site, "marker")) instanceof SignBlockEntity))
      throw new IllegalArgumentException(
          "Repair the survey sign before assembling a founding team");
    if (rows(w, "teams").size() >= RouteRules.TEAMS
        || reserved(w, leader.getUuidAsString())
        || ServiceEngine.assigned(w, leader))
      throw new IllegalArgumentException(
          "Two founding teams are travelling, or Pioneer already has an order");
    supplies(leader.pack(), RouteRules.KIT);
    var members = new JsonArray();
    var chosen = new HashSet<String>();
    for (String profession : List.of("farmer", "lumberjack", "miner", "arborist")) {
      WorkerEntity member = null;
      for (var e : town.getAsJsonArray("residents")) {
        var id = text(e.getAsJsonObject(), "uuid");
        if (chosen.contains(id) || reserved(w, id)) continue;
        var entity = w.getEntity(UUID.fromString(id));
        if (entity instanceof WorkerEntity candidate
            && candidate.isAlive()
            && candidate.role().equals(profession)
            && candidate.getBlockPos().isWithinDistance(leader.getBlockPos(), 16)
            && !FactionCustody.busy(candidate)
            && RouteNativeCustody.packAvailable(candidate)
            && !ServiceEngine.assigned(w, candidate)) {
          member = candidate;
          break;
        }
      }
      if (member == null)
        throw new IllegalArgumentException(
            "Assembly needs a real nearby " + profession + " without another order");
      chosen.add(member.getUuidAsString());
      members.add(member.getUuidAsString());
    }
    // Equipment stays real in the leader's kit until deposited at camp. Existing personal metadata
    // is untouched.
    var team = record(text(town, "id"));
    team.addProperty("leader", leader.getUuidAsString());
    team.add("members", members);
    team.addProperty("site", siteId);
    team.addProperty("cursor", 0);
    team.addProperty("stage", "walking");
    rows(w, "teams").add(team);
    site.addProperty("claimed", text(team, "id"));
    save(w);
  }

  static void team(ServerWorld w, JsonObject source, WorkerEntity leader, JsonObject t) {
    NativeFactions.requireFriendly(source);
    FactionCustody.requireIdle(leader);
    role(leader, "pioneer");
    if (t.has("prepared")) throw new IllegalArgumentException(ServiceOrders.RECOVERY);
    var members = new ArrayList<WorkerEntity>();
    for (var e : t.getAsJsonArray("members")) members.add(worker(w, e.getAsString()));
    var site = find(rows(w, "sites"), text(t, "site"));
    if (site == null || !text(site, "claimed").equals(text(t, "id")))
      throw new IllegalArgumentException("Team survey claim is missing; preserving supplies");
    var trail = find(rows(w, "trails"), text(site, "trail"));
    if (trail == null) throw new IllegalArgumentException("Saved walking trail is missing");
    if (text(t, "stage").equals("walking")) {
      supplies(leader.pack(), RouteRules.KIT);
      int cursor = number(t, "cursor");
      var path = trail.getAsJsonArray("points");
      if (cursor >= path.size())
        throw new IllegalArgumentException("Surveyed trail does not reach the selected site");
      var at = BlockPos.fromLong(path.get(cursor).getAsLong());
      loaded(w, at);
      if (!safe(w, at, leader))
        throw new IllegalArgumentException(
            "Migration trail changed; repair its safe walking clearance");
      boolean arrived = walk(leader, at);
      for (var member : members) {
        if (member.getCustomer() != null)
          throw new IllegalArgumentException("Teammate is trading; waiting");
        arrived = walk(member, at) && arrived;
      }
      WorkerEngine.status(
          leader, "Founding team walking · " + cursor + " / " + number(site, "index"));
      if (!arrived) return;
      if (cursor >= number(site, "index")) t.addProperty("stage", "depot");
      else t.addProperty("cursor", cursor + 1);
      save(w);
      return;
    }
    var at = point(site, "at");
    var depot = at.west(3);
    loaded(w, depot);
    if (text(t, "stage").equals("depot")) {
      if (!w.getBlockState(depot).isAir()
          || !w.getBlockState(depot.down()).isSolidBlock(w, depot.down()))
        throw new IllegalArgumentException("Starter depot needs clear supported ground");
      var edits = new JsonArray();
      edits.add(edit(w, depot, Blocks.CHEST));
      action(
          w,
          t,
          leader,
          Map.of("chest", 1),
          edits,
          () -> {
            t.addProperty("stage", "found");
            t.addProperty("depot", depot.asLong());
          });
      return;
    }
    var store = NativeInventories.at(w, depot);
    if (store == null)
      throw new IllegalArgumentException(
          "Starter chest is missing; restore it to finish migration");
    if (text(t, "stage").equals("found")) {
      if (SettlementState.get(w).towns.size() >= 128
          || SettlementRuntime.nearest(w, at, 160) != null)
        throw new IllegalArgumentException(
            "Settlement limit or nearby settlement prevents founding");
      // Funding and state migration use the same fail-closed native handoff journal.
      action(
          w,
          t,
          leader,
          Map.of("oak_log", 64, "cobblestone", 128, "white_wool", 24, "bread", 16),
          new JsonArray(),
          () -> {
            var camp = new JsonObject();
            camp.addProperty(
                "project", NativeCatalog.find("cottage", null).get("file").getAsString());
            camp.addProperty("layoutSeed", Integer.toUnsignedLong(w.random.nextInt()));
            for (String key : List.of("job", "stores", "blocked", "workersPaused", "pending"))
              camp.remove(key);
            camp.addProperty("id", text(t, "id"));
            camp.addProperty("foundingToken", text(t, "id"));
            camp.addProperty("name", text(source, "name") + " Outpost");
            camp.addProperty("x", at.getX());
            camp.addProperty("y", at.getY());
            camp.addProperty("z", at.getZ());
            camp.addProperty("bank", 0L);
            camp.addProperty("age", 0L);
            camp.addProperty("last", w.getTime());
            camp.addProperty("paused", false);
            camp.addProperty("builder", leader.getUuidAsString());
            camp.add("completed", new JsonArray());
            camp.add("credit", new JsonObject());
            var credit = camp.getAsJsonObject("credit");
            credit.addProperty("minecraft:oak_log", 64);
            credit.addProperty("minecraft:cobblestone", 128);
            credit.addProperty("minecraft:white_wool", 24);
            credit.addProperty("minecraft:bread", 16);
            var stores = new JsonArray();
            stores.add(depot.asLong());
            camp.add("stores", stores);
            camp.add("residents", new JsonArray());
            Set<String> ids = new HashSet<>();
            ids.add(leader.getUuidAsString());
            for (var m : members) ids.add(m.getUuidAsString());
            for (var e : source.getAsJsonArray("residents"))
              if (ids.contains(text(e.getAsJsonObject(), "uuid"))) {
                var r = e.getAsJsonObject().deepCopy();
                var migration = new JsonObject();
                migration.addProperty("from", text(source, "id"));
                migration.addProperty("team", text(t, "id"));
                if (r.has("bed")) migration.add("previousBed", r.get("bed").deepCopy());
                r.add("migration", migration);
                r.remove("bed");
                r.remove("slot");
                r.addProperty("manual", true);
                camp.getAsJsonArray("residents").add(r);
              }
            source
                .getAsJsonArray("residents")
                .asList()
                .removeIf(e -> ids.contains(text(e.getAsJsonObject(), "uuid")));
            SettlementState.get(w).towns.add(camp);
            site.addProperty("settlement", text(camp, "id"));
            t.addProperty("stage", "unload");
          });
      return;
    }
    // Move original native stacks intact, one at a time. No item reconstruction or copied
    // inventories.
    for (int i = 0; i < leader.pack().size(); i++)
      if (!leader.pack().getStack(i).isEmpty()) {
        final int slot = i;
        if (!NativeInventories.fits(store, List.of(leader.pack().getStack(i).copy())))
          throw new IllegalArgumentException(
              "Starter chest is full; make room for the real founding kit");
        action(w, t, leader, Map.of(), new JsonArray(), () -> {}, store, depot, slot);
        return;
      }
    action(
        w,
        t,
        leader,
        Map.of(),
        new JsonArray(),
        () -> {
          var camp = find(SettlementState.get(w).towns, text(t, "id"));
          for (var e : camp.getAsJsonArray("residents"))
            if (text(e.getAsJsonObject(), "uuid").equals(leader.getUuidAsString()))
              e.getAsJsonObject().addProperty("role", "builder");
          rows(w, "teams").remove(t);
        });
    reconcileMembership(w, find(SettlementState.get(w).towns, text(t, "id")), leader);
  }

  static void reconcileMembership(ServerWorld w, JsonObject town, WorkerEntity worker) {
    for (var e : town.getAsJsonArray("residents")) {
      var r = e.getAsJsonObject();
      if (!text(r, "uuid").equals(worker.getUuidAsString()) || !r.has("migration")) continue;
      worker.membership(town);
      if (!r.has("bed")) worker.getBrain().forget(MemoryModuleType.HOME);
      else
        worker
            .getBrain()
            .remember(
                MemoryModuleType.HOME,
                GlobalPos.create(w.getRegistryKey(), BlockPos.fromLong(r.get("bed").getAsLong())));
      var team = text(r.getAsJsonObject("migration"), "team");
      if (!worker.work.getString("migrationApplied").equals(team)) {
        worker.work.remove("store");
        worker.work.remove("site");
        worker.work.remove("station");
        worker.work.putString("migrationApplied", team);
      }
      if (r.has("role") && text(r, "role").equals("builder")) {
        worker.role("builder");
        worker.addCommandTag("living_villages.builder");
      }
    }
  }

  static void waiting(ServerWorld w, WorkerEntity a, String message) {
    boolean changed = false;
    for (String key : List.of("trails", "roads", "teams"))
      for (var e : rows(w, key)) {
        var r = e.getAsJsonObject();
        String owner = r.has("staff") ? text(r, "staff") : text(r, "leader");
        if (owner.equals(a.getUuidAsString()) && !text(r, "status").equals(message)) {
          r.addProperty("status", message);
          changed = true;
        }
      }
    if (changed) save(w);
  }

  public static void show(ServerPlayerEntity p, JsonObject town) {
    var w = p.getServerWorld();
    p.sendMessage(Text.literal("Routes · " + text(town, "name")), false);
    for (var e : SettlementState.get(w).towns) {
      var t = e.getAsJsonObject();
      p.sendMessage(Text.literal("Settlement " + text(t, "id") + " · " + text(t, "name")), false);
    }
    for (String key : List.of("trails", "sites", "roads", "teams"))
      for (var e : rows(w, key)) {
        var r = e.getAsJsonObject();
        if (!r.get("from").equals(town.get("id"))
            && !(r.has("id") && r.get("id").equals(town.get("id")))) continue;
        p.sendMessage(
            Text.literal(
                key
                    + " · "
                    + text(r, "id")
                    + " · "
                    + (r.has("prepared") ? ServiceOrders.RECOVERY : text(r, "status"))
                    + (r.has("cursor") ? " · cursor " + r.get("cursor") : "")
                    + (r.has("ready") ? " · ready " + r.get("ready") + RoadPatrol.report(r) : "")
                    + (r.has("marked") ? " · marked " + r.get("marked") : "")
                    + (r.has("stage") ? " · " + r.get("stage") : "")),
            false);
      }
    p.sendMessage(Text.literal("Road inspections · "
        + (town.has("busyRoads") && !town.get("busyRoads").getAsBoolean()
            ? "rotating" : "busy roads first")), false);
    ExplorerExpeditions.show(p,town);
    p.sendMessage(
        Text.literal(
            "Supply Explorer: shovel, compass, writable book, 9 bread, 5 torches, paper and ink sac. Road Builder: shovel, pickaxe, cobblestone, oak logs. Pioneer"
                + " kit: "
                + RouteRules.KIT
                + ". Assemble nearby Farmer, Lumberjack, Miner and Arborist. Use /livingvillages"
                + " road <worker> <settlement-id>, found <worker> <site-id>, or routeupgrade"
                + " <road-id> <1|2>."),
        false);
  }

  public static void upgrade(ServerWorld w, JsonObject town, String id, int level) {
    var r = find(rows(w, "roads"), id);
    if (r == null
        || !r.get("from").equals(town.get("id"))
        || r.has("prepared")
        || !r.get("ready").getAsBoolean())
      throw new IllegalArgumentException("Choose a finished, certain road from this settlement");
    if (level <= number(r, "level"))
      throw new IllegalArgumentException("Choose a higher surface level");
    r.addProperty("level", level);
    r.addProperty("audit", 0);
    save(w);
  }

  private WorkerRoutes() {}
}
