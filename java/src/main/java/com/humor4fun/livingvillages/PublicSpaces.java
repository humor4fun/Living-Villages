package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.LightType;
import net.minecraft.world.Heightmap;
import net.minecraft.world.explosion.Explosion;

/** Existing building identity and supplied public works. No reconstruction or stock seeding. */
public final class PublicSpaces {
  private static final Map<ServerWorld, LinkedHashMap<String, JsonObject>> PLANS = new WeakHashMap<>();
  private static final Map<ServerWorld, PublicBlastLedger> BLAST = new WeakHashMap<>();
  private static final Map<ServerWorld,Integer> PLAQUE_CURSOR = new WeakHashMap<>();
  private static final Set<String> DESIGNS = Set.of("crook", "twins", "pagoda", "beacon", "pennant",
      "garden", "bench", "cart", "noticeboard", "trough", "cairn", "trellis");

  /** Malformed saved origins must never be interpreted as coordinates at zero. */
  static boolean positioned(JsonObject building) {
    for (String axis : new String[] {"x", "y", "z"}) {
      var value = building.get(axis);
      if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return false;
      try { value.getAsBigDecimal().intValueExact(); }
      catch (ArithmeticException | NumberFormatException invalid) { return false; }
    }
    return true;
  }

  static String identity(JsonObject town, JsonObject building) {
    if (!positioned(building)) throw new IllegalArgumentException("Building origin missing or invalid; preserve saved record");
    return town.get("id").getAsString() + ":" + SettlementRuntime.pos(building).asLong();
  }

  static boolean terminal(JsonObject order) {
    return Set.of("completed", "cancelled").contains(order.get("state").getAsString());
  }

  static JsonArray orders(JsonObject town) {
    if (!town.has("publicWorks")) town.add("publicWorks", new JsonArray());
    return town.getAsJsonArray("publicWorks");
  }

  static PublicBlastLedger ledger(ServerWorld w, boolean create) throws IOException {
    if (!BLAST.containsKey(w)) BLAST.put(w, new PublicBlastLedger(
        w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/public-blasts")
            .resolve(w.getRegistryKey().getValue().toString().replace(':', '_') + ".nbt"), create));
    return BLAST.get(w);
  }

  static void reloadBlastLedger(ServerWorld w) { BLAST.remove(w); }

  static JsonObject building(JsonObject town, int number) {
    var all = town.getAsJsonArray("completed");
    if (number < 1 || number > all.size()) throw new IllegalArgumentException("Choose a building number from /livingvillages publicspaces");
    return all.get(number - 1).getAsJsonObject();
  }

  /** Legacy snapshots stay legacy; seeded snapshots regenerate only from saved source identity. */
  static JsonObject plan(ServerWorld w, JsonObject town, JsonObject b) {
    String key = identity(town, b);
    var cache = PLANS.computeIfAbsent(w, k -> new LinkedHashMap<>());
    if (cache.containsKey(key)) return cache.get(key);
    JsonObject result;
    if (!b.has("layoutSeed")) {
      result = NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString())).deepCopy();
      // Legacy palettes are native Java translations, not Bedrock palette JSON.
      var palette = new JsonArray();
      for (var state : result.getAsJsonArray("palette"))
        palette.add(NativeCatalog.encode(NativePalette.apply(state.getAsString(), b.getAsJsonObject("palette"))));
      result.add("palette", palette);
      result.add("reinforcement", legacyBill(result));
    } else {
      var layout = NativeCatalog.byFile(b.get("file").getAsString());
      var input = new JsonObject();
      input.add("id", layout.get("id"));
      input.add("variant", layout.get("variant"));
      input.add("layoutSeed", b.get("layoutSeed"));
      input.add("decorVersion", b.get("decorVersion"));
      input.addProperty("villageId", town.get("id").getAsString());
      input.addProperty("faction", b.has("faction") ? b.get("faction").getAsString() : NativeFactions.faction(town));
      if (!b.has("sourcePalette")) throw new IllegalArgumentException("Saved source palette missing; preserve building record");
      input.add("palette", b.get("sourcePalette").deepCopy());
      String token = "public-building:" + key, json = input.toString();
      if (!NativeBlueprints.request(token, json, () -> {})) return null;
      result = NativeBlueprints.take(token, json);
      if (result == null) return null;
      SeededConstruction.validate(result, input);
    }
    if (cache.size() >= 8) cache.remove(cache.keySet().iterator().next());
    cache.put(key, result);
    return result;
  }

  static JsonObject legacyBill(JsonObject template) {
    var bill = new LinkedHashMap<String, Double>();
    long points = 0;
    var recipes = NativeCatalog.index().getAsJsonObject("recipes");
    var masonry = NativeCatalog.index().getAsJsonArray("masonry");
    for (var e : template.getAsJsonArray("blocks")) {
      var cell = e.getAsJsonArray();
      String id = template.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString().split("\\[")[0];
      if (Set.of("minecraft:air", "minecraft:water", "minecraft:flowing_water").contains(id)) continue;
      points++;
      if (recipes.has(id)) {
        for (var r : recipes.getAsJsonObject(id).entrySet())
          bill.merge(r.getKey(), r.getValue().getAsDouble(), Double::sum);
      } else if (id.matches("minecraft:(stripped_)?(oak|spruce|birch|jungle|acacia|dark_oak|mangrove|cherry)_(log|wood|planks|fence|stairs|slab|door|fence_gate)")) {
        double n = id.endsWith("_planks") || id.endsWith("_door") ? .25
            : id.endsWith("_fence_gate") ? 1 : id.endsWith("_fence") ? 5.0/12
            : id.endsWith("_stairs") ? .375 : id.endsWith("_slab") ? .125 : 1;
        bill.merge("logs", n, Double::sum);
      } else if (masonry.contains(new JsonPrimitive(id))) bill.merge("minecraft:cobblestone", 1.0, Double::sum);
      else if (id.endsWith("_stairs") || id.endsWith("_slab") || id.endsWith("_wall"))
        bill.merge("minecraft:cobblestone", id.endsWith("_stairs") ? 1.5 : id.endsWith("_slab") ? .5 : 1, Double::sum);
    }
    var out = new JsonObject();
    var needs = new JsonObject();
    for (String id : List.of("logs", "minecraft:cobblestone")) {
      int n = (int) Math.floor(bill.getOrDefault(id, 0.0) * .1 + 1e-8);
      if (n > 0) needs.addProperty(id, n);
    }
    out.addProperty("points", points); out.add("needs", needs);
    return out;
  }

  static void uniqueName(ServerWorld w, JsonObject town, JsonObject b) {
    var used=new HashSet<String>();
    for(var te:SettlementState.get(w).towns) for(var be:te.getAsJsonObject().getAsJsonArray("completed"))
      if(be.getAsJsonObject().has("name")) used.add(be.getAsJsonObject().get("name").getAsString());
    if(b.has("name") && !used.contains(b.get("name").getAsString())) return;
    int n=Math.floorMod(identity(town,b).hashCode(),9999)+1; String name;
    do { name="Amber Willow Hall "+n++; } while(used.contains(name));
    b.addProperty("name",name);
  }

  static void names(ServerWorld w) {
    var used = new HashSet<String>();
    var state = SettlementState.get(w);
    for (var t : state.towns) for (var b : t.getAsJsonObject().getAsJsonArray("completed"))
      if (b.isJsonObject() && b.getAsJsonObject().has("name") && !b.getAsJsonObject().get("name").isJsonNull()) used.add(b.getAsJsonObject().get("name").getAsString());
    boolean changed = false;
    for (var t : state.towns) {
      var town = t.getAsJsonObject();
      int i = 0;
      for (var e : town.getAsJsonArray("completed")) {
        if (!e.isJsonObject()) continue;
        var b = e.getAsJsonObject(); i++;
        if (b.has("name") || !positioned(b)) continue;
        int n = Math.floorMod(identity(town, b).hashCode(), 9999) + 1;
        String name;
        do { name = "Amber Willow Hall " + n++; } while (used.contains(name));
        b.addProperty("name", name); used.add(name); changed = true;
      }
    }
    if (changed) state.checkpoint(w);
  }

  static boolean within(JsonObject b, BlockPos at, int margin) {
    var o = SettlementRuntime.pos(b);
    return at.getX() >= o.getX() - margin && at.getX() < o.getX() + b.get("w").getAsInt() + margin
        && at.getZ() >= o.getZ() - margin && at.getZ() < o.getZ() + b.get("d").getAsInt() + margin
        && at.getY() >= o.getY() - 1 && at.getY() < o.getY() + b.get("h").getAsInt() + 2;
  }

  static boolean reserved(ServerWorld w, BlockPos at, JsonObject except) {
    return reserved(w,at,except,null);
  }

  private static boolean reserved(ServerWorld w, BlockPos at, JsonObject except, JsonObject ownPlaque) {
    for (var te : SettlementState.get(w).towns) {
      var t = te.getAsJsonObject();
      if (t.has("job")) {
        var job = t.getAsJsonObject("job");
        if (job.has("x") && job.has("template")) {
          var p = job.getAsJsonObject("template");
          // The reservation predicate reads only this box, never blueprint blocks.
          // Avoid cloning a full template for every surveyed cell; keep saved jobs untouched.
          var b = new JsonObject();
          for(String coordinate:List.of("x","y","z"))b.add(coordinate,job.get(coordinate));
          b.add("w", p.get("width")); b.add("d", p.get("depth")); b.add("h", p.get("height"));
          if (within(b, at, 1)) return true;
        }
      }
      for (var be : t.getAsJsonArray("completed")) {
        var b = be.getAsJsonObject();
        if (b != ownPlaque && b.has("plaque") && BlockPos.fromLong(b.get("plaque").getAsLong()).equals(at)) return true;
      }
      if (t.has("publicWorks")) for (var oe : orders(t)) {
        var o = oe.getAsJsonObject();
        if (o == except || o.get("state").getAsString().equals("cancelled") && !o.has("previousPlan")
            || !o.get("kind").getAsString().equals("furnish")) continue;
        var origin = BlockPos.fromLong(o.get("at").getAsLong());
        if (at.getX() >= origin.getX() && at.getX() < origin.getX() + 7
            && at.getZ() >= origin.getZ() && at.getZ() < origin.getZ() + 7
            && at.getY() >= origin.getY() && at.getY() < origin.getY() + 8) return true;
      }
    }
    return false;
  }

  static boolean fixtureOverlap(JsonArray towns, BlockPos origin, JsonObject template) {
    for(var te:towns) {
      var town=te.getAsJsonObject(); if(!town.has("publicWorks")) continue;
      for(var oe:town.getAsJsonArray("publicWorks")) {
        var o=oe.getAsJsonObject();
        if(!o.get("kind").getAsString().equals("furnish")
            || o.get("state").getAsString().equals("cancelled") && !o.has("previousPlan")) continue;
        var p=BlockPos.fromLong(o.get("at").getAsLong());
        if(origin.getX()<p.getX()+10 && origin.getX()+template.get("width").getAsInt()+3>p.getX()
            && origin.getZ()<p.getZ()+10 && origin.getZ()+template.get("depth").getAsInt()+3>p.getZ()) return true;
      }
    }
    return false;
  }

  static boolean natural(ServerWorld w, BlockPos at) {
    var s = w.getBlockState(at);
    return w.getBlockEntity(at) == null && s.getFluidState().isEmpty()
        && (s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.SAND)
            || s.isOf(Blocks.STONE) || s.isOf(Blocks.COBBLESTONE) || s.isOf(Blocks.STONE_BRICKS)
            || s.isOf(Blocks.SANDSTONE) || s.isOf(Blocks.RED_SANDSTONE) || s.isOf(Blocks.DIRT_PATH));
  }

  static boolean access(ServerWorld w, BlockPos at, WorkerEntity worker, JsonObject order) {
    return access(w,at,worker,order,null);
  }

  private static boolean access(ServerWorld w, BlockPos at, WorkerEntity worker, JsonObject order, JsonObject ownPlaque) {
    for (var p : BlockPos.iterate(at.add(-1, -1, -1), at.add(1, 2, 1))) {
      if (!w.isChunkLoaded(p) || w.getBlockEntity(p) != null
          || reserved(w, p, order, ownPlaque) || MachineBlockEntity.protectedAt(w, p)
          || WorkerEngine.sites(w, p, worker) || FactionCustody.removalPending(w, p)) return false;
      var s = w.getBlockState(p); var b = s.getBlock();
      if (b instanceof DoorBlock || b instanceof TrapdoorBlock || b instanceof FenceGateBlock
          || b instanceof LadderBlock || b instanceof BedBlock || b instanceof CropBlock
          || b instanceof FarmlandBlock || b instanceof RailBlock) return false;
    }
    return true;
  }

  static boolean plaqueSafe(ServerWorld w, BlockPos at, JsonObject owner) {
    if (!w.isChunkLoaded(at) || !w.getBlockState(at).isAir() || !w.getBlockState(at.up()).isAir()
        || !natural(w,at.down()) || !w.getBlockState(at.down()).isSideSolidFullSquare(w,at.down(),Direction.UP)
        || !access(w,at,null,null,owner)) return false;
    for(var te:SettlementState.get(w).towns) for(var be:te.getAsJsonObject().getAsJsonArray("completed")) {
      var other=be.getAsJsonObject();
      if(within(other,at,0)||within(other,at.up(),0)) return false;
    }
    return true;
  }

  static void plaque(ServerWorld w, JsonObject t, JsonObject b, JsonObject template) {
    if (!b.has("name")) return;
    var lines = PublicSpaceRules.nameLines(b.get("name").getAsString());
    if (!b.has("plaque")) {
      var entry = template.getAsJsonObject("entry");
      var o = SettlementRuntime.pos(b).add(entry.get("x").getAsInt(), entry.get("y").getAsInt(), 0);
      search: for (int dz : new int[] {-2,-3,-4}) for (int dx : new int[] {-1,1,-2,2}) {
        var at = o.add(dx, 0, dz);
        if (!plaqueSafe(w,at,b)) continue;
        b.addProperty("plaque", at.asLong());
        SettlementState.get(w).checkpoint(w);
        break search;
      }
    }
    if (!b.has("plaque")) return;
    var at = BlockPos.fromLong(b.get("plaque").getAsLong());
    if (!w.isChunkLoaded(at)) return;
    boolean placed=false;
    if (plaqueSafe(w,at,b)) {
      var palette = b.has("sourcePalette") ? b.getAsJsonObject("sourcePalette") : b.getAsJsonObject("palette");
      String wood = palette != null && palette.has("wood") ? palette.get("wood").getAsString() : "oak";
      var id = Identifier.ofVanilla((wood.isEmpty() ? "oak" : wood) + "_sign");
      var block = Registries.BLOCK.get(id);
      if (!(block instanceof SignBlock)) block = Blocks.OAK_SIGN;
      w.setBlockState(at, block.getDefaultState().with(SignBlock.ROTATION,8),Block.NOTIFY_ALL);
      placed=true;
    }
    if (w.getBlockEntity(at) instanceof SignBlockEntity sign) {
      var names = new ArrayList<String>();
      for (int i=0;i<4;i++) names.add(i<lines.size() ? lines.get(i) : "");
      var front = new ArrayList<String>(); var back = new ArrayList<String>();
      for(int i=0;i<4;i++) {
        front.add(sign.getFrontText().getMessage(i,false).getString());
        back.add(sign.getBackText().getMessage(i,false).getString());
      }
      // A new empty sign, the old name-only plaque, or an unchanged managed
      // plaque can receive live values. Player edits on either side stop refresh.
      boolean fresh=placed && front.stream().allMatch(String::isEmpty) && back.stream().allMatch(String::isEmpty);
      if (!fresh && (!front.equals(names) || !(back.equals(names) || PublicSpaceRules.managedValues(back)))) return;
      var values=PublicSpaceRules.plaqueValues(b,template.getAsJsonObject("reinforcement"));
      for(boolean side:new boolean[]{true,false}) {
        var text=sign.getText(side); var wanted=side ? names : values;
        for(int i=0;i<4;i++) text=text.withMessage(i,Text.literal(wanted.get(i)));
        sign.setText(text,side);
      }
      sign.setWaxed(true); sign.markDirty();
    }
  }

  /** Called only from the explosion hook, never from mining or ordinary block mutation. */
  public static boolean protect(ServerWorld w, BlockPos at, BlockState actual) {
    return protect(w,at,actual,new Explosion(w,null,at.getX(),at.getY(),at.getZ(),2,false,Explosion.DestructionType.DESTROY));
  }

  public static boolean protect(ServerWorld w, BlockPos at, BlockState actual, Explosion explosion) {
    if(PublicBlastRecovery.replaying(w,at)) return false;
    for (var te : SettlementState.get(w).towns) {
      var t = te.getAsJsonObject();
      for (var be : t.getAsJsonArray("completed")) {
        var b = be.getAsJsonObject();
        if (!b.has("reinforcement") || !within(b, at, 0)) continue;
        try {
          var template = b.has("publicAuthored") ? b.getAsJsonObject("publicAuthored") : plan(w, t, b);
          if (template == null) continue;
          var r = template.getAsJsonObject("reinforcement"); PublicSpaceRules.validate(b, r);
          var relative = at.subtract(SettlementRuntime.pos(b));
          boolean matches = false;
          for (var ce : template.getAsJsonArray("blocks")) {
            var c = ce.getAsJsonArray();
            if (c.get(0).getAsInt() != relative.getX() || c.get(1).getAsInt() != relative.getY()
                || c.get(2).getAsInt() != relative.getZ()) continue;
            var authored = NativeCatalog.state(template.getAsJsonArray("palette").get(c.get(3).getAsInt()).getAsString());
            // Bedrock matches material, while orientation and native neighbor shapes may change.
            matches = authored.getBlock() == actual.getBlock() && !authored.isAir() && authored.getFluidState().isEmpty();
            break;
          }
          if (!matches) continue;
          long purchased = PublicSpaceRules.integer(PublicSpaceRules.armor(b), "durability", 0);
          if(purchased==0) continue; // Partial/unpaid layers never acquire a proof-failure hold.
          return PublicBlastRecovery.intercept(w,at,actual,explosion,identity(t,b),purchased);
        } catch (RuntimeException ex) {
          LivingVillages.LOGGER.warn("Public blast protection waits: {}", ex.getMessage());
        }
      }
    }
    return false;
  }

  static JsonObject order(ServerWorld w, JsonObject town, WorkerEntity worker, String kind) {
    NativeFactions.requireFriendly(town);
    if (!worker.role().equals("road_builder")) throw new IllegalArgumentException("Assign a Road Builder for public works");
    if (WorkerRoutes.ownsDuty(w, town, worker) || assigned(w, worker))
      throw new IllegalArgumentException("Finish the worker's current public/route order first");
    if (orders(town).size() >= 256) throw new IllegalArgumentException("Public works registry full");
    var o = new JsonObject();
    o.addProperty("id", UUID.randomUUID().toString()); o.addProperty("version", 1);
    o.addProperty("kind", kind); o.addProperty("staff", worker.getUuidAsString());
    o.addProperty("state", "queued"); o.addProperty("cursor", 0);
    o.addProperty("reason", "Waiting for loaded work area and supplies");
    return o;
  }

  static void enqueue(ServerWorld w, JsonObject town, JsonObject o) {
    orders(town).add(o); SettlementState.get(w).checkpoint(w);
  }

  static void reinforce(ServerWorld w, JsonObject t, WorkerEntity worker, int number) {
    var b = building(t, number); var template = plan(w, t, b);
    if (template == null) throw new IllegalArgumentException("Saved building plan is preparing; retry shortly");
    var p = template.getAsJsonObject("reinforcement"); PublicSpaceRules.validate(b, p);
    boolean fresh = SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject)
        .flatMap(town -> town.getAsJsonArray("completed").asList().stream())
        .noneMatch(row -> row.getAsJsonObject().has("reinforcement"));
    try { ledger(w, fresh); PublicBlastRecovery.prepare(w); } catch (IOException ex) { throw new IllegalArgumentException("Blast ledger unavailable; supplies untouched", ex); }
    var o = order(w, t, worker, "reinforce");
    o.addProperty("building", number); o.addProperty("buildingIdentity",identity(t,b)); o.addProperty("target", PublicSpaceRules.integer(PublicSpaceRules.armor(b), "level", 0) + 1);
    enqueue(w, t, o);
  }

  static void upgradeFixture(ServerWorld w, JsonObject town, String id) {
    var o = orders(town).asList().stream().map(JsonElement::getAsJsonObject)
        .filter(row -> row.get("id").getAsString().equals(id)).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown saved fixture"));
    if (!o.get("kind").getAsString().equals("furnish")
        || !o.get("state").getAsString().equals("completed") || o.get("level").getAsInt() != 1
        || !Set.of("crook","twins","pagoda","beacon","pennant","garden").contains(o.get("design").getAsString()))
      throw new IllegalArgumentException("Choose a completed level-one lightpost");
    var worker = WorkerRoutes.worker(w, o.get("staff").getAsString());
    if (assigned(w, worker) || WorkerRoutes.ownsDuty(w,town,worker))
      throw new IllegalArgumentException("Finish the assigned worker's other duty first");
    RoutePersistence.before(w,id);
    o.add("previousPlan", o.get("plan").deepCopy());
    o.addProperty("level",2); o.addProperty("state","queued");
    o.addProperty("reason","Waiting for supplied light pavers");
    o.remove("input"); o.remove("plan");
    SettlementState.get(w).checkpoint(w);
  }

  static void audit(ServerWorld w, JsonObject t, WorkerEntity worker, int number, boolean pavers) {
    var o = order(w,t,worker,pavers ? "pavers" : "lighting");
    if (number == 0) {
      var area = new JsonObject(); var center = SettlementRuntime.pos(t);
      area.addProperty("x",center.getX()-58); area.addProperty("y",center.getY()); area.addProperty("z",center.getZ()-58);
      area.addProperty("w",117); area.addProperty("d",117); area.addProperty("h",33); area.addProperty("nativeArea",true);
      o.add("area",area);
    } else {
      var b=building(t,number); o.addProperty("building",number); o.addProperty("buildingIdentity",identity(t,b));
    }
    enqueue(w,t,o);
  }

  static void furnish(ServerWorld w, JsonObject t, WorkerEntity worker, String design, BlockPos at, int level, int rotation) {
    if (!DESIGNS.contains(design)) throw new IllegalArgumentException("Choose crook, twins, pagoda, beacon, pennant, garden, bench, cart, noticeboard, trough, cairn or trellis");
    if (!SettlementRuntime.pos(t).isWithinDistance(at, 128)) throw new IllegalArgumentException("Choose a site within 128 blocks of the settlement");
    var o = order(w, t, worker, "furnish");
    o.addProperty("at", at.asLong()); o.addProperty("design", design);
    o.addProperty("level", level); o.addProperty("rotation", rotation);
    var site = new JsonObject(); site.addProperty("width", 7); site.addProperty("depth", 7);
    var entry = new JsonObject(); entry.addProperty("y", 1); site.add("entry", entry);
    o.add("observations", NativeSurvey.observations(w, at, site));
    enqueue(w, t, o);
  }

  static boolean assigned(ServerWorld w, WorkerEntity a) {
    for (var te : SettlementState.get(w).towns) {
      var t = te.getAsJsonObject(); if (!t.has("publicWorks")) continue;
      for (var oe : orders(t)) {
        var o = oe.getAsJsonObject();
        if (o.get("staff").getAsString().equals(a.getUuidAsString()) && !terminal(o)) return true;
      }
    }
    return false;
  }

  /** Exact after-pack (including crafting surplus/tool wear) uses the checked #217 adapter. */
  static void paid(ServerWorld w, JsonObject o, WorkerEntity a, SimpleInventory afterPack, JsonArray edits, Runnable finish) {
    RoutePersistence.before(w, o.get("id").getAsString());
    var state = SettlementState.get(w); var before = RoutePersistence.capture(state); JsonObject after;
    try { finish.run(); after = RoutePersistence.capture(state); }
    finally { RoutePersistence.restore(state, before); }
    var changes = List.of(new RouteInventoryPlan.Change("worker:" + a.getUuidAsString(), a.pack(),
        RouteInventoryPlan.snapshot(w, a.pack()), RouteInventoryPlan.snapshot(w, afterPack)));
    try {
      var record = RouteJournal.prepare(RoutePersistence.disk(w), edits, before, after, o.get("id").getAsString());
      RoutePersistence.record(w, record);
      RouteJournal.commit(RoutePersistence.disk(w), record,
          () -> RoutePersistence.physical.commit(w, record.get("id").getAsString(), changes));
      if (!RoutePersistence.recover(w, record)) throw new IllegalArgumentException("Checked public payment remains pending; preserve original worker and WAL");
    } catch (IOException ex) { throw new IllegalArgumentException("Checked public works WAL waits: " + ex.getMessage(), ex); }
  }

  static SimpleInventory supplies(ServerWorld w, WorkerEntity worker, JsonObject inputs, JsonArray outputs, Class<? extends Item> toolType) {
    FactionCustody.requireIdle(worker);
    if (!RouteNativeCustody.packAvailable(worker)) throw new IllegalArgumentException("Finish native carried-pack recovery first");
    var pack = RouteInventoryPlan.copy(worker.pack());
    var tool = WorkerEngine.tool(worker, toolType, Blocks.DIRT.getDefaultState());
    if (tool.isEmpty()) throw new IllegalArgumentException("Carry an intact ordinary " + toolType.getSimpleName());
    for (var e : inputs.entrySet()) {
      var id = Identifier.of(e.getKey());
      if (!Registries.ITEM.containsId(id) || !NativeInventories.take(pack, Registries.ITEM.get(id), e.getValue().getAsInt()))
        throw new IllegalArgumentException("Need " + e.getValue() + " ordinary " + e.getKey() + " in the carried pack");
    }
    for (int i = 0; i < worker.pack().size(); i++) if (worker.pack().getStack(i) == tool) {
      var worn = pack.getStack(i);
      if (worn.isDamageable()) {
        if (worn.getDamage() + 1 >= worn.getMaxDamage()) pack.setStack(i, ItemStack.EMPTY);
        else worn.setDamage(worn.getDamage() + 1);
      }
      break;
    }
    var surplus = new ArrayList<ItemStack>();
    for (var e : outputs) {
      var value = e.getAsJsonObject(); var id = Identifier.of(value.get("typeId").getAsString());
      if (!Registries.ITEM.containsId(id)) throw new IllegalArgumentException("Unsupported crafting output " + id);
      int count = value.get("amount").getAsInt(); var item = Registries.ITEM.get(id);
      while (count > 0) { int n = Math.min(64, count); surplus.add(new ItemStack(item, n)); count -= n; }
    }
    if (!NativeInventories.add(pack, surplus)) throw new IllegalArgumentException("Leave carried space for real crafting surplus");
    return pack;
  }

  static JsonObject counts(WorkerEntity a) {
    var out = new JsonObject();
    for (int i = 0; i < a.pack().size(); i++) {
      var stack = a.pack().getStack(i);
      if (!NativeInventories.ordinary(stack) || FactionCustody.reserved(a.pack(), i)) continue;
      String id = Registries.ITEM.getId(stack.getItem()).toString();
      out.addProperty(id, (out.has(id) ? out.get(id).getAsInt() : 0) + stack.getCount());
    }
    return out;
  }

  static void donate(ServerWorld w, JsonObject t, JsonObject o, WorkerEntity a, JsonObject b, JsonObject template) {
    var p = template.getAsJsonObject("reinforcement");
    if (PublicSpaceRules.integer(PublicSpaceRules.armor(b), "level", 0) >= o.get("target").getAsLong()) { done(w, o); return; }
    var needs = PublicSpaceRules.remaining(b, p); var available = counts(a);
    var inputs = new JsonObject(); var delivery = new LinkedHashMap<String,Integer>();
    for (var e : needs.entrySet()) {
      int left = e.getValue().getAsInt(), taken = 0;
      for (var stock : available.entrySet()) {
        boolean accepts = e.getKey().equals("logs")
            ? Registries.ITEM.get(Identifier.of(stock.getKey())) instanceof BlockItem block && block.getBlock().getDefaultState().isIn(BlockTags.LOGS)
            : stock.getKey().equals(e.getKey()) || NativeCatalog.index().getAsJsonArray("masonry").contains(new JsonPrimitive(stock.getKey()));
        if (!accepts || left <= 0) continue;
        int n = Math.min(left, stock.getValue().getAsInt());
        inputs.addProperty(stock.getKey(), n); left -= n; taken += n;
      }
      if (taken > 0) delivery.put(e.getKey(), taken);
    }
    if (delivery.isEmpty()) throw new IllegalArgumentException("Reinforcement needs " + needs + "; supply ordinary logs and cobblestone");
    var pack = supplies(w, a, inputs, new JsonArray(), PickaxeItem.class);
    paid(w, o, a, pack, new JsonArray(), () -> {
      PublicSpaceRules.donate(b, p, delivery);
      if (!b.has("publicAuthored")) {
        var authored = new JsonObject();
        for (String key : List.of("palette", "blocks", "reinforcement")) authored.add(key, template.get(key).deepCopy());
        b.add("publicAuthored", authored);
      }
      if (PublicSpaceRules.integer(PublicSpaceRules.armor(b), "level", 0) >= o.get("target").getAsLong()) o.addProperty("state", "completed");
      o.addProperty("reason", "Native reinforcement payment recorded");
    });
  }

  static boolean sameAuthored(BlockState actual, BlockState authored) {
    if (actual.getBlock() != authored.getBlock()) return false;
    // Native fence connections evolve when a neighbor is placed; other player state edits stay.
    if (authored.getBlock() instanceof FenceBlock || authored.getBlock() instanceof WallBlock) return true;
    return actual.equals(authored);
  }

  static JsonObject edit(ServerWorld w, BlockPos at, BlockState next) {
    var edit = WorkerRoutes.edit(w, at, next.getBlock());
    edit.addProperty("afterState", NativeCatalog.encode(next)); return edit;
  }

  static void done(ServerWorld w, JsonObject o) {
    o.addProperty("state", "completed"); o.addProperty("reason", "Public work complete; no stocks seeded");
    SettlementState.get(w).checkpoint(w);
  }

  static void furnishStep(ServerWorld w, JsonObject t, JsonObject o, WorkerEntity a) {
    var at = BlockPos.fromLong(o.get("at").getAsLong());
    if (!o.has("plan")) {
      var input = new JsonObject(); input.addProperty("mode", "public_furnishing");
      input.add("design", o.get("design")); input.add("level", o.get("level")); input.add("rotation", o.get("rotation"));
      if (o.has("previousPlan")) input.add("palette", o.getAsJsonObject("previousPlan").get("sourcePalette"));
      else input.add("observations", o.get("observations"));
      input.addProperty("faction", NativeFactions.faction(t));
      input.add("available", counts(a));
      String json = input.toString(), token = "public-fixture:" + o.get("id").getAsString();
      // Freeze the actual crafting choice across async polling and reloads.
      if (!o.has("input")) { o.add("input", input); SettlementState.get(w).checkpoint(w); }
      json = o.get("input").toString();
      if (!NativeBlueprints.request(token, json, () -> {})) return;
      var result = NativeBlueprints.take(token, json); if (result == null) return;
      o.add("plan", result); SettlementState.get(w).checkpoint(w);
    }
    var p = o.getAsJsonObject("plan"); var edits = new JsonArray();
    for (var te : SettlementState.get(w).towns) for (var be : te.getAsJsonObject().getAsJsonArray("completed")) {
      var b = be.getAsJsonObject(); var origin = SettlementRuntime.pos(b);
      if (at.getX() < origin.getX() + b.get("w").getAsInt() + 2 && at.getX() + 9 > origin.getX()
          && at.getZ() < origin.getZ() + b.get("d").getAsInt() + 2 && at.getZ() + 9 > origin.getZ())
        throw new IllegalArgumentException("Fixture overlaps an existing building/work area");
    }
    if (o.has("previousPlan")) {
      var old = o.getAsJsonObject("previousPlan");
      var expected = new HashMap<BlockPos,BlockState>();
      for (var ce : old.getAsJsonArray("blocks")) {
        var c = ce.getAsJsonObject();
        var cell = at.add(c.get("x").getAsInt(),c.get("y").getAsInt(),c.get("z").getAsInt());
        var state = NativeCatalog.state(c.get("state").getAsString()); expected.put(cell,state);
        if (!w.isChunkLoaded(cell) || !sameAuthored(w.getBlockState(cell),state) || w.getBlockEntity(cell) != null)
          throw new IllegalArgumentException("Changed lightpost preserved; restore original cells or cancel upgrade");
      }
      for (var ce : p.getAsJsonArray("blocks")) {
        var c = ce.getAsJsonObject();
        var cell = at.add(c.get("x").getAsInt(),c.get("y").getAsInt(),c.get("z").getAsInt());
        var desired = NativeCatalog.state(c.get("state").getAsString());
        if (expected.containsKey(cell) && sameAuthored(expected.get(cell),desired)) continue;
        if (!desired.isOf(VillageBlocks.LIGHT_PAVER) || !access(w,cell,a,o)
            || !expected.containsKey(cell) && !(cell.getY() == at.getY() ? natural(w,cell) : w.getBlockState(cell).isAir()))
          throw new IllegalArgumentException("Unsafe lightpost paver upgrade; original cells retained");
        edits.add(edit(w,cell,desired));
      }
      if (edits.isEmpty()) { done(w,o); return; }
      var inputs = new JsonObject(); inputs.addProperty("living_villages:light_paver",edits.size());
      var pack = supplies(w,a,inputs,new JsonArray(),ShovelItem.class);
      paid(w,o,a,pack,edits,() -> { o.addProperty("state","completed"); o.addProperty("reason","Paid lightpost paver upgrade installed"); });
      return;
    }
    for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
      var floor = at.add(x,0,z);
      if (!w.isChunkLoaded(floor) || !natural(w, floor) || !w.getBlockState(floor.down()).isSolidBlock(w, floor.down()))
        throw new IllegalArgumentException("Fixture needs intact, level natural ground");
      for (int y = 1; y < 8; y++) {
        var cell = floor.up(y);
        if (!w.getBlockState(cell).isAir() || !access(w, cell, a, o))
          throw new IllegalArgumentException("Fixture needs clear space away from doors, inventories and work areas");
      }
    }
    for (var ce : p.getAsJsonArray("blocks")) {
      var c = ce.getAsJsonObject(); var cell = at.add(c.get("x").getAsInt(), c.get("y").getAsInt(), c.get("z").getAsInt());
      if (reserved(w, cell, o) || w.getBlockEntity(cell) != null) throw new IllegalArgumentException("Public fixture claim conflicts");
      edits.add(edit(w, cell, NativeCatalog.state(c.get("state").getAsString())));
    }
    var pack = supplies(w, a, p.getAsJsonObject("inputs"), p.getAsJsonArray("outputs"), AxeItem.class);
    paid(w, o, a, pack, edits, () -> { o.addProperty("state", "completed"); o.addProperty("reason", "Supplied fixture installed"); });
  }

  /** Persistent scan over saved footprint plus apron. One paid edit per scheduled worker turn. */
  static void lightingStep(ServerWorld w, JsonObject t, JsonObject o, WorkerEntity a, JsonObject b) {
    int width = b.get("w").getAsInt() + 12, depth = b.get("d").getAsInt() + 12;
    boolean nativeArea = b.has("nativeArea");
    int height = nativeArea ? 35 : b.get("h").getAsInt() + 4;
    long total = (long) width * depth * height;
    int cursor = o.get("cursor").getAsInt();
    var origin = SettlementRuntime.pos(b).add(-6, -1, -6);
    boolean pavers = o.get("kind").getAsString().equals("pavers");
    for (int scan = 0; scan < 128 && cursor < total; scan++, cursor++) {
      var floor = origin.add(cursor % width, cursor / (width * depth), cursor / width % depth);
      if (nativeArea) {
        var column = new BlockPos(floor.getX(),0,floor.getZ());
        if (!w.isChunkLoaded(column)) throw new IllegalArgumentException("Load the native-building lighting audit area");
        int roof = w.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,column).getY()-1;
        floor = new BlockPos(floor.getX(),Math.max(w.getBottomY()+2,roof-32)+cursor/(width*depth),floor.getZ());
      }
      if (!w.isChunkLoaded(floor)) throw new IllegalArgumentException("Load the building lighting audit area");
      var foot = floor.up(); var head = floor.up(2); var s = w.getBlockState(floor);
      if (!s.isSideSolidFullSquare(w, floor, Direction.UP) || !s.getFluidState().isEmpty()
          || !w.getBlockState(head).isAir() || !access(w, foot, a, o)) continue;
      boolean known = !nativeArea && within(b, floor, 0);
      if (pavers && known) {
        var template = plan(w,t,b); if (template == null) return;
        var relative = floor.subtract(SettlementRuntime.pos(b)); boolean original = false;
        for (var ce : template.getAsJsonArray("blocks")) {
          var c = ce.getAsJsonArray();
          if (c.get(0).getAsInt() == relative.getX() && c.get(1).getAsInt() == relative.getY() && c.get(2).getAsInt() == relative.getZ()) {
            original = sameAuthored(s,NativeCatalog.state(template.getAsJsonArray("palette").get(c.get(3).getAsInt()).getAsString())); break;
          }
        }
        if (!original) continue;
      }
      if (!known && !(nativeArea ? craftedFloor(w,floor) : natural(w,floor))) continue;
      if (pavers ? !w.getBlockState(foot).isOf(Blocks.TORCH)
          : !w.getBlockState(foot).isAir() || w.getLightLevel(LightType.BLOCK, foot) >= 8) continue;
      if (a.squaredDistanceTo(Vec3d.ofCenter(foot)) > 36) {
        WorkerEngine.go(a, foot); WorkerEngine.status(a, "Walking to public lighting audit"); return;
      }
      var inputs = new JsonObject(); inputs.addProperty(pavers ? "living_villages:light_paver" : "minecraft:torch", 1);
      var outputs = new JsonArray();
      var edits = new JsonArray();
      if (pavers) {
        edits.add(edit(w, floor, VillageBlocks.LIGHT_PAVER.getDefaultState()));
        edits.add(edit(w, foot, Blocks.AIR.getDefaultState()));
        var torch = new JsonObject(); torch.addProperty("typeId", "minecraft:torch"); torch.addProperty("amount", 1); outputs.add(torch);
      } else edits.add(edit(w, foot, Blocks.TORCH.getDefaultState()));
      var pack = supplies(w, a, inputs, outputs, ShovelItem.class);
      final int next = cursor + 1;
      paid(w, o, a, pack, edits, () -> { o.addProperty("cursor", next); o.addProperty("reason", "Supplied light installed"); });
      return;
    }
    o.addProperty("cursor", cursor);
    if (cursor >= total) done(w, o); else SettlementState.get(w).markDirty();
  }

  static boolean craftedFloor(ServerWorld w, BlockPos at) {
    var s=w.getBlockState(at); String id=Registries.BLOCK.getId(s.getBlock()).getPath();
    if (s.isIn(BlockTags.PLANKS) || id.endsWith("_bricks") || id.endsWith("_tiles")
        || id.endsWith("_wool") || id.endsWith("_concrete") || id.endsWith("_terracotta")
        || id.endsWith("_stairs") || id.endsWith("_slab") || s.isOf(Blocks.BRICKS)
        || s.isOf(Blocks.COBBLESTONE) || s.isOf(Blocks.SMOOTH_STONE)
        || s.isOf(Blocks.SANDSTONE) || s.isOf(Blocks.RED_SANDSTONE)) return true;
    if (s.isIn(BlockTags.LOGS))
      for (var d:Direction.Type.HORIZONTAL)
        if (w.isChunkLoaded(at.offset(d)) && w.getBlockState(at.offset(d)).isIn(BlockTags.PLANKS)) return true;
    return false;
  }

  static boolean automaticAudit(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (!worker.role().equals("road_builder") || WorkerRoutes.ownsDuty(w,town,worker)
        || w.getTime()<PublicSpaceRules.integer(town,"publicAutoAfter",0)
        || WorkerEngine.tool(worker,ShovelItem.class,Blocks.DIRT.getDefaultState()).isEmpty()) return false;
    var stock=counts(worker);
    if (!stock.has("minecraft:torch") || stock.get("minecraft:torch").getAsInt()<1) return false;
    // Reuse terminal automatic history instead of consuming the bounded registry forever.
    for (var e:new ArrayList<>(orders(town).asList())) {
      var old=e.getAsJsonObject();
      if (old.has("automatic") && terminal(old)) orders(town).remove(old);
    }
    audit(w,town,worker,0,false);
    var o=orders(town).get(orders(town).size()-1).getAsJsonObject(); o.addProperty("automatic",true);
    town.addProperty("publicAutoAfter",w.getTime()+1200); SettlementState.get(w).checkpoint(w);
    return true;
  }

  static boolean step(ServerWorld w, JsonObject town, WorkerEntity a) {
    if (!town.has("publicWorks")) return automaticAudit(w,town,a);
    for (var oe : orders(town)) {
      var o = oe.getAsJsonObject();
      if (!o.get("staff").getAsString().equals(a.getUuidAsString()) || terminal(o)) continue;
      try {
        RoutePersistence.before(w, o.get("id").getAsString());
        if (!a.role().equals("road_builder") || !a.settlement().equals(town.get("id").getAsString()))
          throw new IllegalArgumentException("Restore the assigned Road Builder or cancel this order");
        var kind = o.get("kind").getAsString();
        var b = o.has("area") ? o.getAsJsonObject("area") : o.has("building") ? building(town, o.get("building").getAsInt()) : null;
        if (o.has("building") && !identity(town,b).equals(o.get("buildingIdentity").getAsString()))
          throw new IllegalArgumentException("Original building identity changed; preserve order and inspect");
        var target = b == null ? BlockPos.fromLong(o.get("at").getAsLong()).add(3,1,-1)
            : SettlementRuntime.pos(b).add(b.get("w").getAsInt()/2, 1, -2);
        if (!w.isChunkLoaded(target)) throw new IllegalArgumentException("Load the public work area");
        if (!kind.equals("lighting") && !kind.equals("pavers") && a.squaredDistanceTo(Vec3d.ofCenter(target)) > 36) {
          WorkerEngine.go(a, target); WorkerEngine.status(a, "Walking to public work"); return true;
        }
        if (kind.equals("furnish")) furnishStep(w, town, o, a);
        else if (kind.equals("reinforce")) {
          var template = plan(w, town, b);
          if (template == null) throw new IllegalArgumentException("Preparing saved building plan");
          donate(w, town, o, a, b, template);
        } else lightingStep(w, town, o, a, b);
        WorkerEngine.status(a, o.get("reason").getAsString());
      } catch (RuntimeException ex) {
        o.addProperty("reason", ex.getMessage()); SettlementState.get(w).markDirty();
        WorkerEngine.status(a, "Public works: " + ex.getMessage());
      }
      return true;
    }
    return automaticAudit(w,town,a);
  }

  static Block roadMaterial(ServerWorld w, JsonObject town, JsonObject road, int level) {
    if (town == null) throw new IllegalArgumentException("Original road source settlement unavailable");
    if (!road.has("publicSourcePalette")) {
      var template = new JsonObject(); template.addProperty("width",1); template.addProperty("depth",1);
      var entry = new JsonObject(); entry.addProperty("y",0); template.add("entry",entry);
      road.add("publicSourcePalette",NativePalette.sample(w,SettlementRuntime.pos(town),template));
      SettlementState.get(w).checkpoint(w);
    }
    if (level == 0) return Blocks.DIRT_PATH;
    return NativePalette.apply(level == 1 ? "minecraft:cobblestone" : "minecraft:stone_bricks",
        road.getAsJsonObject("publicSourcePalette")).getBlock();
  }

  static void show(ServerPlayerEntity player, JsonObject town) {
    int i = 0; var w = player.getServerWorld();
    for (var be : town.getAsJsonArray("completed")) {
      var b = be.getAsJsonObject(); i++;
      var template = plan(w, town, b); String details = " (saved plan preparing)";
      if (template != null) {
        var p = template.getAsJsonObject("reinforcement");
        var r = PublicSpaceRules.armor(b);
        long purchased = PublicSpaceRules.integer(r, "durability", 0), spent = 0;
        if (purchased > 0) try { spent = ledger(w, false).spent(identity(town, b)); }
        catch (IOException ex) { throw new IllegalArgumentException("Blast ledger waits: " + ex.getMessage()); }
        details = " R" + PublicSpaceRules.integer(r,"level",0) + " blast budget " + Math.max(0,purchased-spent)
            + "; next layer " + PublicSpaceRules.remaining(b,p);
      }
      player.sendMessage(Text.literal(i + ". " + (b.has("name") ? b.get("name").getAsString() : b.get("file").getAsString()) + details), false);
    }
    if (town.has("publicWorks")) for (var oe : orders(town)) {
      var o = oe.getAsJsonObject();
      player.sendMessage(Text.literal(o.get("id").getAsString() + " " + o.get("kind").getAsString() + " " + o.get("state").getAsString() + ": " + o.get("reason").getAsString()), false);
    }
  }

  public static void initialize() {
    PublicDropPublication.initialize();
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(PublicBlastRecovery::stopped);
    ServerTickEvents.END_WORLD_TICK.register(w -> {
      if (!w.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD) || w.getTime() % 100 != 0) return;
      PublicBlastRecovery.retry(w);
      names(w);
      var entries = new ArrayList<JsonObject[]>();
      for (var te : SettlementState.get(w).towns) {
        var t = te.getAsJsonObject(); if (NativeFactions.defeated(t)) continue;
        for (var be : t.getAsJsonArray("completed")) {
          if (!be.isJsonObject() || !positioned(be.getAsJsonObject())) {
            LivingVillages.LOGGER.warn("Public maintenance paused for invalid building origin in settlement {}", t.get("id"));
            continue;
          }
          if (w.isChunkLoaded(SettlementRuntime.pos(be.getAsJsonObject()))) entries.add(new JsonObject[]{t,be.getAsJsonObject()});
        }
      }
      if (entries.isEmpty()) return;
      int cursor = PLAQUE_CURSOR.getOrDefault(w,0);
      for (int n = 0; n < Math.min(2,entries.size()); n++) {
        var row = entries.get(Math.floorMod(cursor++,entries.size()));
        try { var p = plan(w,row[0],row[1]); if (p != null) plaque(w,row[0],row[1],p); }
        catch (RuntimeException ex) { LivingVillages.LOGGER.debug("Public plaque waits",ex); }
      }
      PLAQUE_CURSOR.put(w,cursor);
    });
  }
  private PublicSpaces() {}
}
