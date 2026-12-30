package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Explicit public links, live native counts and bounded whole-stack sorting. No trade credit. */
public final class StorekeeperService {
  public static final Set<String> CATEGORIES =
      Set.of("all", "food", "wood", "stone", "metal", "equipment", "other");

  public static String category(String id) {
    String s = id.replace("minecraft:", "");
    if (s.matches(
        ".*(flour|wheat|carrot|potato|beetroot|bread|apple|melon|pumpkin|beef|porkchop|chicken|mutton|rabbit|cod|salmon|berry|berries|sugar|egg|seed|hay_block).*"))
      return "food";
    if (s.matches(".*(_log|_wood|_planks|_sapling|stick|bamboo)$")) return "wood";
    if (s.matches(".*(stone|deepslate|granite|diorite|andesite|sand|gravel|dirt|brick).*"))
      return "stone";
    if (s.matches(".*(ingot|nugget|_ore|diamond|emerald|coal|redstone|lapis_lazuli)$")
        || s.contains("raw_")) return "metal";
    if (s.matches(
        ".*(_pickaxe|_axe|_shovel|_hoe|_sword|_helmet|_chestplate|_leggings|_boots|bow|shield)$"))
      return "equipment";
    return "other";
  }

  static JsonArray rules(JsonObject town) {
    var rules = town.has("stockRules") ? town.getAsJsonArray("stockRules") : new JsonArray();
    if (rules.size() > 8)
      throw new IllegalArgumentException("Invalid saved stock rules; preserve record");
    var stores = new HashSet<Long>();
    for (var e : rules) {
      var r = e.getAsJsonObject();
      if (!stores.add(r.get("store").getAsLong())
          || !CATEGORIES.contains(r.get("category").getAsString())
          || r.getAsJsonArray("targets").size() > 16)
        throw new IllegalArgumentException("Invalid saved stock rule");
      var ids = new HashSet<String>();
      for (var value : r.getAsJsonArray("targets")) {
        var t = value.getAsJsonObject();
        int min = t.get("min").getAsBigDecimal().intValueExact(),
            max = t.get("max").getAsBigDecimal().intValueExact();
        if (!ids.add(t.get("item").getAsString()) || min < 0 || max < min || max > 3456)
          throw new IllegalArgumentException("Invalid saved stock target");
      }
    }
    return rules;
  }

  static JsonObject rule(JsonObject town, BlockPos at) {
    for (var e : rules(town))
      if (e.getAsJsonObject().get("store").getAsLong() == at.asLong()) return e.getAsJsonObject();
    var r = new JsonObject();
    r.addProperty("store", at.asLong());
    r.addProperty("category", "all");
    r.add("targets", new JsonArray());
    return r;
  }

  static List<BlockPos> publicStores(JsonObject town) {
    if (!town.has("stores")) return List.of();
    return town.getAsJsonArray("stores").asList().stream()
        .map(e -> BlockPos.fromLong(e.getAsLong()))
        .distinct()
        .toList();
  }

  static boolean aliases(ServerWorld w, BlockPos a, BlockPos b) {
    if (a.equals(b)) return true;
    var x = NativeInventories.at(w, a);
    var y = NativeInventories.at(w, b);
    return x != null
        && y != null
        && (x == y || x.size() > 27 && y.size() > 27 && a.getManhattanDistance(b) == 1);
  }

  static JsonObject target(JsonObject rule, String item) {
    for (var e : rule.getAsJsonArray("targets"))
      if (e.getAsJsonObject().get("item").getAsString().equals(item)) return e.getAsJsonObject();
    return null;
  }

  public record Stock(
      BlockPos at,
      boolean shared,
      JsonObject rule,
      Inventory inventory,
      Map<String, Integer> counts,
      String error) {}

  public static List<Stock> observe(ServerWorld w, JsonObject town, WorkerEntity staff) {
    var links = publicStores(town);
    var addresses = new ArrayList<BlockPos>();
    if (staff != null && staff.work.contains("store"))
      addresses.add(BlockPos.fromLong(staff.work.getLong("store")));
    addresses.addAll(links);
    var result = new ArrayList<Stock>();
    for (var at : addresses) {
      if(HouseholdPantries.isPantry(w,at))continue;
      if (result.stream().anyMatch(s -> aliases(w, s.at(), at))) continue;
      var inv = NativeInventories.at(w, at);
      var counts = new TreeMap<String, Integer>();
      if (inv != null)
        for (int n = 0; n < inv.size(); n++) {
          var item = inv.getStack(n);
          if (!item.isEmpty())
            counts.merge(
                Registries.ITEM.getId(item.getItem()).toString(), item.getCount(), Integer::sum);
        }
      result.add(
          new Stock(
              at,
              links.stream().anyMatch(p -> aliases(w, p, at)),
              rule(town, at),
              inv,
              counts,
              inv == null ? "Load/restore original linked chest or barrel" : null));
    }
    return result;
  }

  static int output(Inventory inv, ItemStack item, boolean merge) {
    // One durable payload goes into one physical slot. Prefer compatible merges.
    for (boolean empty : merge ? new boolean[] {false, true} : new boolean[] {true})
      for (int n = 0; n < inv.size(); n++) {
        if(FactionCustody.reserved(inv,n))continue;
        var old = inv.getStack(n);
        if (empty
            ? !old.isEmpty()
            : old.isEmpty() || !ItemStack.areItemsAndComponentsEqual(old, item)) continue;
        if (old.getCount() + item.getCount() <= Math.min(item.getMaxCount(), inv.getMaxCount(item)))
          return n;
      }
    return -1;
  }

  public record Move(BlockPos source, BlockPos destination, int slot, int output, String item) {}

  public static Move next(ServerWorld w, List<Stock> report) {
    for (var dest : report)
      if (dest.shared() && dest.error() == null)
        for (var source : report)
          if (source.error() == null && !aliases(w, source.at(), dest.at()))
            for (int n = 0; n < source.inventory().size(); n++) {
              if(FactionCustody.reserved(source.inventory(),n)||HouseholdPantries.reserved(w,source.at(),n))continue;
              var item = source.inventory().getStack(n);
              if (item.isEmpty()) continue;
              String id = Registries.ITEM.getId(item.getItem()).toString(),
                  cat = dest.rule().get("category").getAsString();
              if (!cat.equals("all") && !cat.equals(category(id))) continue;
              var t = target(dest.rule(), id);
              var own = target(source.rule(), id);
              int count = dest.counts().getOrDefault(id, 0);
              boolean misplaced =
                  source.shared()
                      && !source.rule().get("category").getAsString().equals("all")
                      && !source.rule().get("category").getAsString().equals(category(id));
              boolean shortage = t != null && count < t.get("min").getAsInt();
              if (!shortage && !misplaced && source.shared()) continue;
              if (t != null && count + item.getCount() > t.get("max").getAsInt()) continue;
              if (own != null
                  && source.counts().getOrDefault(id, 0) - item.getCount()
                      < own.get("max").getAsInt()) continue;
              int output = output(dest.inventory(), item, true);
              if (output >= 0) return new Move(source.at(), dest.at(), n, output, id);
            }
    return null;
  }

  static void ready(ServerWorld w, JsonObject town, WorkerEntity staff) { ready(w,town,staff,true); }

  static void credentials(ServerWorld w,JsonObject town,WorkerEntity staff) { ready(w,town,staff,false); }

  private static void ready(ServerWorld w, JsonObject town, WorkerEntity staff, boolean onsite) {
    if (!staff.isAlive() || !staff.role().equals("storekeeper"))
      throw new IllegalArgumentException("Living Storekeeper required");
    var resident =
        town.getAsJsonArray("residents").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(r -> r.get("uuid").getAsString().equals(staff.getUuidAsString()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Resident Storekeeper required"));
    if (!resident.has("bed") || !resident.has("slot") || !staff.work.contains("station"))
      throw new IllegalArgumentException(
          "Storekeeper needs a reserved home and assigned granary/storehouse station");
    var bed = BlockPos.fromLong(resident.get("bed").getAsLong());
    if (!w.isChunkLoaded(bed)
        || !(w.getBlockState(bed).getBlock() instanceof net.minecraft.block.BedBlock))
      throw new IllegalArgumentException("Restore/load Storekeeper home bed");
    var at = BlockPos.fromLong(staff.work.getLong("station"));
    boolean assigned = false;
    for (var e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      if (!resident.get("slot").getAsString().startsWith(b.get("file").getAsString() + ":"))
        continue;
      var slots =
          b.has("workplaces")
              ? b.getAsJsonArray("workplaces")
              : NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString()))
                  .getAsJsonArray("workplaces");
      for (var value : slots) {
        var s = value.getAsJsonObject();
        if (!s.get("role").getAsString().equals("storekeeper")
            || !resident
                .get("slot")
                .getAsString()
                .equals(b.get("file").getAsString() + ":" + s.get("slot").getAsString())) continue;
        var p = s.getAsJsonObject("station");
        var expected =
            new BlockPos(
                b.get("x").getAsInt() + p.get("x").getAsInt(),
                b.get("y").getAsInt() + p.get("y").getAsInt(),
                b.get("z").getAsInt() + p.get("z").getAsInt());
        if (expected.equals(at)
            && w.isChunkLoaded(at)
            && Registries.BLOCK
                .getId(w.getBlockState(at).getBlock())
                .toString()
                .equals(s.get("stationType").getAsString())) assigned = true;
      }
    }
    if (!assigned)
      throw new IllegalArgumentException("Restore/load the assigned Storekeeper station");
    if (onsite && !at.isWithinDistance(staff.getPos(), 8))
      throw new IllegalArgumentException("Storekeeper must attend station within eight blocks");
    if(onsite) for (var row : observe(w, town, staff)) ServiceEngine.store(w, row.at(), staff);
    if (publicStores(town).isEmpty())
      throw new IllegalArgumentException("Link public stores with /livingvillages storage");
  }

  static JsonObject town(ServerWorld w, JsonObject order) {
    return SettlementState.get(w).towns.asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(t -> t.get("id").equals(order.get("village")))
        .findFirst()
        .orElseThrow();
  }

  static Move validate(ServerWorld w, JsonObject order, WorkerEntity staff) { return validate(w,order,staff,false); }

  static Move validate(ServerWorld w, JsonObject order, WorkerEntity staff, boolean reportOnly) {
    var town = town(w, order);
    if (!reportOnly && !attend(w, staff)) return null;
    ready(w, town, staff);
    var move = next(w, observe(w, town, staff));
    if (move == null
        || move.source().asLong() != order.get("source").getAsLong()
        || move.destination().asLong() != order.get("destination").getAsLong()
        || move.slot() != order.get("slot").getAsInt())
      throw new IllegalArgumentException(
          "Stock/category/target changed; cancel and let Storekeeper replan");
    return move;
  }

  private static boolean attend(ServerWorld w, WorkerEntity staff) {
    if(staff!=null&&FactionCustody.busy(staff))throw new IllegalArgumentException("Storekeeper has a pending faction transfer; no walking or extraction permitted");
    if (staff == null || !staff.isAlive() || !staff.role().equals("storekeeper"))
      throw new IllegalArgumentException("Living Storekeeper required");
    if (staff.work.contains("station")) {
      var at = BlockPos.fromLong(staff.work.getLong("station"));
      if (!at.isWithinDistance(staff.getPos(), 6)) {
        for (var direction : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
          var stand = at.offset(direction);
          if (w.isChunkLoaded(stand)
              && w.getBlockState(stand).isAir()
              && w.getBlockState(stand.up()).isAir()
              && w.getBlockState(stand.down()).isSolidBlock(w, stand.down())) {
            WorkerEngine.go(staff, stand);
            return false;
          }
        }
        throw new IllegalArgumentException("Clear a standing space beside Storekeeper station");
      }
    }
    return true;
  }

  public static void assignStation(
      ServerWorld w, JsonObject town, WorkerEntity staff, BlockPos at) {
    if (!staff.role().equals("storekeeper"))
      throw new IllegalArgumentException("Choose a Storekeeper first");
    for (var e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      var slots =
          b.has("workplaces")
              ? b.getAsJsonArray("workplaces")
              : NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString()))
                  .getAsJsonArray("workplaces");
      for (var value : slots) {
        var slot = value.getAsJsonObject();
        if (!slot.get("role").getAsString().equals("storekeeper")) continue;
        var p = slot.getAsJsonObject("station");
        var expected =
            new BlockPos(
                b.get("x").getAsInt() + p.get("x").getAsInt(),
                b.get("y").getAsInt() + p.get("y").getAsInt(),
                b.get("z").getAsInt() + p.get("z").getAsInt());
        String id = b.get("file").getAsString() + ":" + slot.get("slot").getAsString();
        if (!at.equals(expected)
            || !w.isChunkLoaded(at)
            || !Registries.BLOCK
                .getId(w.getBlockState(at).getBlock())
                .toString()
                .equals(slot.get("stationType").getAsString())) continue;
        if (town.getAsJsonArray("residents").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .anyMatch(
                r ->
                    r.has("slot")
                        && r.get("slot").getAsString().equals(id)
                        && !r.get("uuid").getAsString().equals(staff.getUuidAsString())))
          throw new IllegalArgumentException("That Storekeeper station already has staff");
        var resident =
            town.getAsJsonArray("residents").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .filter(r -> r.get("uuid").getAsString().equals(staff.getUuidAsString()))
                .findFirst()
                .orElseThrow();
        if (ServiceEngine.assigned(w, staff))
          throw new IllegalArgumentException(
              "Finish/cancel the active service before changing station");
        resident.addProperty("slot", id);
        staff.work.putLong("station", at.asLong());
        staff.work.putString("stationType", slot.get("stationType").getAsString());
        SettlementState.get(w).checkpoint(w);
        return;
      }
    }
    throw new IllegalArgumentException(
        "Look at an intact completed granary/storehouse Storekeeper station");
  }

  static void tick(ServerWorld w, JsonObject town, WorkerEntity staff) {
    if (!attend(w, staff)) return;
    ready(w, town, staff);
    var move = next(w, observe(w, town, staff));
    if (move == null) {
      WorkerEngine.status(
          staff,
          "Stock surveyed: no whole stack fits category/target rules; see /livingvillages stock");
      return;
    }
    ServiceEngine.enqueue(
        w, town, staff, move.slot(), "storekeeper_sort", move.source(), move.destination());
    WorkerEngine.status(staff, "Native sorting queued; see Service orders");
  }

  public static void configure(
      ServerWorld w, JsonObject town, int index, String category, String item, int min, int max) {
    var links = publicStores(town);
    if (index < 1 || index > links.size())
      throw new IllegalArgumentException(
          "Choose linked public store number from /livingvillages stock");
    if (!CATEGORIES.contains(category) || min < 0 || min > max || max > 3456)
      throw new IllegalArgumentException("Invalid category or stock target (0–3456)");
    if (item != null && !Registries.ITEM.containsId(Identifier.of(item)))
      throw new IllegalArgumentException("Unknown native item");
    var at = links.get(index - 1);
    var r = rule(town, at).deepCopy();
    r.addProperty("category", category);
    if (item != null) {
      var targets = r.getAsJsonArray("targets");
      var old = target(r, item);
      if (old != null) targets.remove(old);
      if (max > 0) {
        if (targets.size() >= 16)
          throw new IllegalArgumentException("At most sixteen targets per store");
        var t = new JsonObject();
        t.addProperty("item", item);
        t.addProperty("min", min);
        t.addProperty("max", max);
        targets.add(t);
      }
    }
    var next = new JsonArray();
    for (var e : rules(town))
      if (e.getAsJsonObject().get("store").getAsLong() != at.asLong()) next.add(e.deepCopy());
    if (next.size() >= 8) throw new IllegalArgumentException("At most eight public stock rules");
    next.add(r);
    town.add("stockRules", next);
    SettlementState.get(w).checkpoint(w);
  }

  private StorekeeperService() {}
}
