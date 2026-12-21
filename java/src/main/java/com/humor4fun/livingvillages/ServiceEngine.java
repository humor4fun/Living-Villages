package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.inventory.Inventory;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Bounded whole-stack native delivery; processing recipes must be implemented separately. */
public final class ServiceEngine {
  public static boolean supported(JsonElement e) {
    try {
      ServiceOrders.validate(e.getAsJsonObject());
      return true;
    } catch (RuntimeException ex) {
      return false;
    }
  }

  static void save(ServerWorld w, JsonObject order) {
    ServiceOrders.validate(order);
    var state = SettlementState.get(w);
    int index = -1;
    for (int i = 0; i < state.serviceOrders.size(); i++)
      if (supported(state.serviceOrders.get(i))
          && state.serviceOrders.get(i).getAsJsonObject().get("id").equals(order.get("id")))
        index = i;
    if(index<0&&Set.of("completed","cancelled").contains(order.get("state").getAsString())&&!order.has("clerkAudit"))throw new IllegalArgumentException("Finished order lacks its original source receipt; do not recreate archived work");
    order=order.deepCopy();
    if(index>=0){var previous=state.serviceOrders.get(index).getAsJsonObject();if(previous.has("clerkAudit"))order.add("clerkAudit",previous.get("clerkAudit").deepCopy());}
    if (index < 0) state.serviceOrders.add(order);
    else state.serviceOrders.set(index, order);
    try{ClerkEvents.capture(w,order);}catch(RuntimeException ex){LivingVillages.LOGGER.warn("Order retained for audit recovery; native goods unchanged",ex);}
    state.checkpoint(w);
  }

  static void archive(ServerWorld w,JsonObject requested){
    var state=SettlementState.get(w);var order=state.serviceOrders.asList().stream().filter(ServiceEngine::supported).map(JsonElement::getAsJsonObject).filter(o->o.get("id").equals(requested.get("id"))).findFirst().orElseThrow(()->new IllegalArgumentException("Unknown service order"));
    if(!Set.of("completed","cancelled").contains(order.get("state").getAsString()))throw new IllegalArgumentException("Only completed or cancelled orders can be archived");
    ClerkEvents.capture(w,order); // Same saved image retains the event before removing source detail.
    state.serviceOrders.remove(order);state.checkpoint(w);
  }

  public static List<JsonObject> orders(ServerWorld w, JsonObject town) {
    return SettlementState.get(w).serviceOrders.asList().stream()
        .filter(ServiceEngine::supported)
        .map(JsonElement::getAsJsonObject)
        .filter(o -> o.get("village").getAsString().equals(town.get("id").getAsString()))
        .toList();
  }

  public static boolean assigned(ServerWorld w, WorkerEntity staff) {
    return SettlementState.get(w).serviceOrders.asList().stream()
        .filter(ServiceEngine::supported)
        .map(JsonElement::getAsJsonObject)
        .anyMatch(
            o ->
                o.get("staff").getAsString().equals(staff.getUuidAsString())
                    && !ServiceOrders.TERMINAL.contains(o.get("state").getAsString()));
  }

  public static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot) {
    return enqueue(w, town, staff, slot, "native_delivery");
  }

  public static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot, String service) {
    return enqueue(w, town, staff, slot, service, null, null);
  }

  static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot,
      String service, BlockPos source, BlockPos destination) {
    return enqueue(w,town,staff,slot,service,source,destination,false,null);
  }
  static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot,
      String service, BlockPos source, BlockPos destination, boolean gardenDemand) {
    return enqueue(w,town,staff,slot,service,source,destination,gardenDemand,null);
  }
  static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot,
      String service, BlockPos source, BlockPos destination, String clerkText) {
    return enqueue(w,town,staff,slot,service,source,destination,false,clerkText);
  }
  private static JsonObject enqueue(ServerWorld w, JsonObject town, WorkerEntity staff, int slot,
      String service, BlockPos source, BlockPos destination, boolean gardenDemand, String clerkText) {
    if (!Set.of("native_delivery", "storekeeper_sort", BakerRecipe.ID, ClerkRecipe.ID).contains(service)
        || service.equals(BakerRecipe.ID) && !staff.role().equals("baker")
        || service.equals("storekeeper_sort") && !staff.role().equals("storekeeper")
        || service.equals(ClerkRecipe.ID) && !staff.role().equals("clerk"))
      throw new IllegalArgumentException("Choose assigned staff for the selected service");
    if(service.equals(ClerkRecipe.ID)){ClerkService.ready(w,town,staff);ClerkRecipe.lines("issued:9223372036854775807",clerkText);}
    ServiceCustody.journal(
        w); // Surface unavailable/corrupt native custody before accepting more work.
    if (SettlementState.get(w).serviceOrders.size() >= 256)
      throw new IllegalArgumentException(
          "World service history full (256); archive finished orders first");
    if (!staff.work.contains("store")
        || !town.has("stores")
        || town.getAsJsonArray("stores").isEmpty())
      throw new IllegalArgumentException(
          "Link personal storage and a separate communal output store first");
    if (staff.role().equals("citizen")
        || assigned(w, staff)
        || WorkerRoutes.reserved(w, staff.getUuidAsString()))
      throw new IllegalArgumentException("Choose working staff without an active service order");
    if (orders(w, town).size() >= 32)
      throw new IllegalArgumentException(
          "Service history full (32); archive finished orders first");
    var o = new JsonObject();
    o.addProperty("version", 2);
    try {
      o.addProperty("id", ServiceCustody.journal(w).issue());
    } catch (java.io.IOException ex) {
      throw ServiceCustody.fail(w, ex);
    }
    o.addProperty("village", town.get("id").getAsString());
    o.addProperty("staff", staff.getUuidAsString());
    o.addProperty("role", staff.role());
    o.addProperty("service", service);
    o.addProperty("definition", 1);
    if(gardenDemand)o.addProperty("gardenDemand",true);
    o.addProperty("source", source == null ? staff.work.getLong("store") : source.asLong());
    o.addProperty(
        "destination",
        destination == null
            ? town.getAsJsonArray("stores").get(0).getAsLong()
            : destination.asLong());
    o.addProperty("slot", slot);
    o.addProperty("progress", 0);
    o.addProperty("state", "queued");
    o.addProperty("reason", "Waiting for assigned staff");
    if(service.equals(ClerkRecipe.ID))o.addProperty("clerkText",clerkText);
    save(w, o);
    return o;
  }

  static void ready(ServerWorld w, JsonObject o) {
    var town =
        SettlementState.get(w).towns.asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(t -> o.get("village").equals(t.get("id")))
            .findFirst()
            .orElse(null);
    if (town == null
        || town.getAsJsonArray("residents").asList().stream()
            .noneMatch(r -> r.getAsJsonObject().get("uuid").equals(o.get("staff"))))
      throw new IllegalArgumentException("Assigned staff is absent or dead");
    var entity = w.getEntity(UUID.fromString(o.get("staff").getAsString()));
    if (!(entity instanceof WorkerEntity staff) || !staff.isAlive())
      throw new IllegalArgumentException("Assigned staff is absent, dead or unloaded");
    if (FactionCustody.busy(staff))
      throw new IllegalArgumentException(
          "Staff has a pending faction transfer; repair/restart before this duty");
    if(staff.role().equals("gardener"))GardenerOrders.station(w,town,staff);
    if(o.has("gardenDemand")&&o.get("gardenDemand").getAsBoolean()){
      ServiceCustody.requireGardenDestinationIdle(w, BlockPos.fromLong(o.get("destination").getAsLong()));
      var candidate=GardenerOrders.demand(w,town,staff);if(candidate==null||candidate.source().asLong()!=o.get("source").getAsLong()||candidate.destination().asLong()!=o.get("destination").getAsLong()||candidate.slot()!=o.get("slot").getAsInt())throw new IllegalArgumentException("Garden ingredient/decoration target or surplus changed; cancel and replan");
    }
    if(staff.role().equals("farmer")&&FarmerOrders.assigned(w,staff)&&!FarmerOrders.housed(w,town,staff))throw new IllegalArgumentException("Farmer needs a loaded intact assigned bed");
    if (!staff.role().equals(o.get("role").getAsString()) || staff.role().equals("citizen"))
      throw new IllegalArgumentException(
          "Assigned staff changed profession; cancel and create a new order");
    if (town.has("workersPaused") && town.get("workersPaused").getAsBoolean()
        || town.has("pending") && !town.get("pending").isJsonNull())
      throw new IllegalArgumentException("Settlement work is paused");
  }

  static Inventory store(ServerWorld w, BlockPos at, WorkerEntity staff) { return store(w, at, staff, true); }

  static Inventory store(ServerWorld w, BlockPos at, WorkerEntity staff, boolean nearby) {
    if (!w.isChunkLoaded(at))
      throw new IllegalArgumentException("Source or output store is unloaded");
    var block = w.getBlockState(at);
    if (!block.isOf(Blocks.CHEST)
        && !block.isOf(Blocks.TRAPPED_CHEST)
        && !block.isOf(Blocks.BARREL))
      throw new IllegalArgumentException("Storage equipment is missing, broken or unsupported");
    var inv = NativeInventories.at(w, at);
    if (inv == null) throw new IllegalArgumentException("Storage equipment is missing or broken");
    if (nearby && !at.isWithinDistance(staff.getPos(), 8))
      throw new IllegalArgumentException(
          "Assigned staff must be within eight blocks of both stores");
    boolean access = false;
    for (var d : Direction.Type.HORIZONTAL) {
      var p = at.offset(d);
      if (w.isChunkLoaded(p)
          && w.getBlockState(p).isAir()
          && w.getBlockState(p.up()).isAir()
          && w.getBlockState(p.down()).isSolidBlock(w, p.down())) access = true;
    }
    if (!access) throw new IllegalArgumentException("Store needs a clear standing space");
    return inv;
  }

  public static ServiceOrders.Plan prepare(ServerWorld w, JsonObject o) {
    var staff = (WorkerEntity) w.getEntity(UUID.fromString(o.get("staff").getAsString()));
    var source = BlockPos.fromLong(o.get("source").getAsLong());
    var destination = BlockPos.fromLong(o.get("destination").getAsLong());
    if (o.has("gardenDemand") && o.get("gardenDemand").getAsBoolean())
      ServiceCustody.requireGardenDestinationIdle(w, destination);
    if (o.get("service").getAsString().equals("storekeeper_sort")) {
      var move = StorekeeperService.validate(w, o, staff);
      if(move==null)throw new IllegalArgumentException("Storekeeper is walking to the assigned station; no goods extracted");
      return new ServiceOrders.Plan(
          move.output(), () -> ServiceCustody.begin(w, o, move.output()), true);
    }
    boolean clerk=o.get("service").getAsString().equals(ClerkRecipe.ID);
    if(clerk)ClerkService.ready(w,o);
    boolean bakery = o.get("service").getAsString().equals(BakerRecipe.ID);
    var from = store(w, source, staff, !bakery);
    var to = store(w, destination, staff, !bakery);
    // Double chest instances are wrappers; adjacent halves are conservatively aliases.
    if (source.equals(destination)
        || from == to
        || from.size() > 27 && source.getManhattanDistance(destination) == 1)
      throw new IllegalArgumentException(
          "Choose separate stores; double-chest halves share one inventory");
    int input = o.get("slot").getAsInt();
    if (FactionCustody.reserved(from, input))
      throw new IllegalArgumentException(
          "Selected slot has pending faction custody; other slots remain usable");
    if (input >= from.size() || from.getStack(input).isEmpty())
      throw new IllegalArgumentException("Missing input: selected source slot is empty");
    FarmerOrders.delivery(w, staff, from, from.getStack(input));
    GardenerOrders.delivery(w, staff, from, from.getStack(input));
    int output = -1;
    for (int i = 0; i < to.size(); i++)
      if (!FactionCustody.reserved(to, i) && to.getStack(i).isEmpty()) {
        output = i;
        break;
      }
    if (output < 0)
      throw new IllegalArgumentException("Output storage is full; needs an empty slot");
    if (o.get("service").getAsString().equals(BakerRecipe.ID)) {
      BakerRecipe.ingredient(from.getStack(input));
    }
    if (!o.get("service").getAsString().equals(BakerRecipe.ID) && from.getStack(input).getCount() > to.getMaxCount(from.getStack(input)))
      throw new IllegalArgumentException(
          "Native stack exceeds output capacity; original remains in source");
    if(clerk)ClerkRecipe.paid(from.getStack(input),o.get("id").getAsString(),o.get("clerkText").getAsString());
    if (!ServiceCustody.issued(ServiceCustody.journal(w), o))
      throw new IllegalArgumentException(
          "Legacy/unissued or retired order cannot debit; archive/cancel and create a new order");
    int reserved = output;
    return new ServiceOrders.Plan(output, () -> ServiceCustody.begin(w, o, reserved), true, () -> {
      if(clerk)ClerkService.ready(w,o);
      if (bakery) { BakerService.ready(w, o, false); store(w, source, staff); store(w, destination, staff); }
    });
  }

  /**
   * In-memory helper for mock/simple inventories only; production stores MUST use ServiceCustody.
   */
  static void handoff(Inventory from, Inventory to, int input, int output) {
    if (FactionCustody.reserved(from, input) || FactionCustody.reserved(to, output))
      throw new IllegalArgumentException("Selected faction custody slot is pending");
    if (from == to || from.getStack(input).isEmpty() || !to.getStack(output).isEmpty())
      throw new IllegalArgumentException("Reserved storage changed");
    if (from.getStack(input).getCount() > to.getMaxCount(from.getStack(input)))
      throw new IllegalArgumentException("Native stack exceeds output capacity");
    // Transfer the actual native object including all components, no ID/count codec.
    var original = from.removeStack(input);
    try {
      to.setStack(output, original);
    } catch (RuntimeException ex) {
      // No guessed compensation if an inventory implementation wrote then threw.
      // Vanilla chest/barrel setStack is synchronous. Retain native custody at source
      // only when output is still empty; otherwise pause with the native locations.
      if (to.getStack(output).isEmpty() && from.getStack(input).isEmpty())
        from.setStack(input, original);
      throw ex;
    }
    from.markDirty();
    to.markDirty();
  }

  public static void tick(ServerWorld w) {
    try {
      ServiceCustody.reconcile(w);
    } catch (RuntimeException ex) {
      ServiceCustody.reportFailure(w, ex);
      return;
    } // Fail closed: never start a new debit with unavailable WAL.
    var journal = ServiceCustody.journal(w);
    var active =
        SettlementState.get(w).serviceOrders.asList().stream()
            .filter(ServiceEngine::supported)
            .map(JsonElement::getAsJsonObject)
            .filter(o -> !ServiceOrders.TERMINAL.contains(o.get("state").getAsString()))
            .filter(o -> journal.get(o.get("id").getAsString()) == null)
            .toList();
    ClerkService.tick(w);
    if (active.isEmpty()) return;
    var o = active.get(Math.floorMod((int) (w.getTime() / 20), active.size()));
    if (o.get("version").getAsInt() == 2 && !journal.reserved(o.get("id").getAsString())) {
      var retired = o.deepCopy();
      retired.addProperty("state", "cancelled");
      retired.addProperty(
          "reason",
          "Retired/unissued custody ID: no replay. Inspect stores before creating a new order; this"
              + " history can be archived.");
      save(w, retired);
      return;
    }
    try {
      ServiceOrders.step(o, () -> ready(w, o), order -> prepare(w, order), next -> save(w, next));
    } catch (RuntimeException ex) {
      LivingVillages.LOGGER.warn("Service order paused; native stores preserved", ex);
    }
  }

  private ServiceEngine() {}
}
