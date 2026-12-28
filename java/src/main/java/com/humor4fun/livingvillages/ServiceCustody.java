package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

/** Service scheduling adapter. Durable native ownership is independent of settlement JSON. */
final class ServiceCustody {
  private static final Map<ServerWorld, CustodyJournal> JOURNALS = new WeakHashMap<>();
  private static final Map<ServerWorld, Integer> CURSOR = new WeakHashMap<>();
  private static final Map<ServerWorld, String> FAILED = new WeakHashMap<>();

  static CustodyJournal journal(ServerWorld w) {
    if (FAILED.containsKey(w)) throw new IllegalArgumentException(FAILED.get(w));
    if (JOURNALS.containsKey(w)) return JOURNALS.get(w);
    var dimension = w.getRegistryKey().getValue();
    var path =
        w.getServer()
            .getSavePath(WorldSavePath.ROOT)
            .resolve("living_villages/custody")
            .resolve(dimension.getNamespace())
            .resolve(dimension.getPath() + ".nbt");
    try {
      var journal = new CustodyJournal(path);
      for (String id : journal.ids()) {
        var record = journal.get(id);
        if (!NativeCustody.terminal(record)) NativeStoreCustody.payload(w, record);
      }
      JOURNALS.put(w, journal);
      return journal;
    } catch (IOException | RuntimeException ex) {
      throw fail(w, ex);
    }
  }

  static IllegalArgumentException fail(ServerWorld w, Exception ex) {
    String reason =
        "Native custody paused: "
            + ex.getMessage()
            + ". Preserve WAL/chunks, repair storage and restart; do not replace journal.";
    FAILED.put(w, reason);
    LivingVillages.LOGGER.error(reason, ex);
    return new IllegalArgumentException(reason, ex);
  }

  static void reportFailure(ServerWorld world, RuntimeException failure) {
    String reason =
        FAILED.getOrDefault(
            world,
            "Native custody unavailable: "
                + failure.getMessage()
                + "; preserve journals and matching chunks for administrator repair");
    for (var element :
        SettlementState.get(world)
            .serviceOrders
            .asList()
            .toArray(com.google.gson.JsonElement[]::new)) {
      if (!ServiceEngine.supported(element)) continue;
      var order = element.getAsJsonObject();
      if (!Set.of("completed", "cancelled").contains(order.get("state").getAsString()))
        status(world, order, "paused", reason);
    }
  }

  static boolean issued(CustodyJournal journal, JsonObject order) {
    return order.get("version").getAsInt() == 2
        && journal.reserved(order.get("id").getAsString())
        && journal.get(order.get("id").getAsString()) == null;
  }

  /** New automatic demand may not promise output behind any retained native
   * delivery into the same physical inventory. Positions (not wrapper identity
   * or a mutable order projection) include both currently joined chest halves.
   * A replaced store conservatively stays blocked until its old custody settles.
   * Paid recovery never calls this admission-only guard.
   */
  static void requireGardenDestinationIdle(ServerWorld w, BlockPos destination) {
    var physical = new HashSet<Long>();
    for (var slot : NativeStoreCustody.slots(w, destination))
      physical.add(slot.entity().getPos().asLong());
    var journal = journal(w);
    for (String id : journal.ids()) {
      var record = journal.get(id);
      NativeCustody.require(record);
      if (!NativeCustody.terminal(record)
          && physical.contains(record.getCompound("destination").getLong("pos")))
        throw new IllegalArgumentException(
            "Garden output has retained native delivery; wait for custody to settle in both chest halves");
    }
  }

  // Supply observation must not open/create/migrate a WAL or issue authority.
  static boolean observedIssued(ServerWorld w, JsonObject order) {
    var journal=JOURNALS.get(w);return journal!=null&&!FAILED.containsKey(w)&&issued(journal,order);
  }

  /** Checked WAL authority serializes new milling debits while output remains unresolved.
   * Include horizontal neighbours conservatively: a split/unloaded double chest can
   * be restored before paid delivery. This reserves no public inventory slots. */
  static void millingOutputAvailable(ServerWorld w, JsonObject order) {
    var target=BlockPos.fromLong(order.get("destination").getAsLong());
    var journal=journal(w);
    for(String id:journal.ids()){
      if(id.equals(order.get("id").getAsString()))continue;
      var r=journal.get(id);NativeCustody.require(r);
      if(!r.getString("recipe").equals(BakerRecipe.MILL)||NativeCustody.terminal(r))continue;
      var owed=BlockPos.fromLong(r.getCompound("destination").getLong("pos"));
      if(owed.getY()==target.getY()&&owed.getManhattanDistance(target)<=1)
        throw new IllegalArgumentException("Shared flour output has unresolved checked milling custody; restore/finish that batch before another debit");
    }
  }

  static void begin(ServerWorld w, JsonObject order, int output) {
    var journal = journal(w);
    String id = order.get("id").getAsString();
    if (!issued(journal, order))
      throw new IllegalArgumentException(
          "Existing native custody operation; waiting for reconciliation");
    if(order.get("service").getAsString().equals("storekeeper_sort")) {
      var move=StorekeeperService.validate(w, order, (WorkerEntity)w.getEntity(UUID.fromString(order.get("staff").getAsString())));
      if(move==null||move.output()!=output)throw new IllegalArgumentException("Storekeeper walking or output changed; no goods extracted");
    }
    // Revalidate at the actual new-debit boundary, including plans prepared
    // before another Gardener acquired checked WAL authority. No yield follows.
    if (order.has("gardenDemand") && order.get("gardenDemand").getAsBoolean())
      ServiceEngine.ready(w, order);
    if(order.get("service").getAsString().equals(BakerRecipe.MILL))millingOutputAvailable(w,order);
    var adapter = new NativeStoreCustody(w, id, journal);
    try {
      var record =
          adapter.prepare(
              BlockPos.fromLong(order.get("source").getAsLong()),
              order.get("slot").getAsInt(),
              BlockPos.fromLong(order.get("destination").getAsLong()),
              output, order.get("service").getAsString().equals("storekeeper_sort"));
      if (BakerRecipe.service(order.get("service").getAsString())) {
        ServiceEngine.ready(w, order);
        if(order.get("service").getAsString().equals(BakerRecipe.MILL)) MillerService.ready(w,order,true,true); else BakerService.ready(w, order, true);
        BakerRecipe.prepareBatch(w, record, order.get("service").getAsString());
      }
      if(order.get("service").getAsString().equals(ClerkRecipe.ID)){ServiceEngine.ready(w,order);ClerkService.ready(w,order);ClerkRecipe.prepare(w,record,id,order.get("clerkText").getAsString());}
      if(HerbalRecipe.supports(order.get("service").getAsString())){
        ServiceEngine.ready(w,order);HerbalistService.ready(w,order,true);
        HerbalRecipe.prepare(w,record,order.get("service").getAsString());
      }
      if(order.get("service").getAsString().equals(TailorRecipe.ID)){ServiceEngine.ready(w,order);TailorService.ready(w,order,true);TailorRecipe.prepare(w,record,order);}

      NativeCustody.begin(id, record, journal::put, adapter);
    } catch (IOException ex) {
      throw fail(w, ex);
    }
  }

  /** Seven paid-work turns per maintenance turn, each fairly rotated within its class. */
  static List<String> schedulingOrder(Map<String,net.minecraft.nbt.NbtCompound> records,int turn) {
    var active=new ArrayList<String>();var maintenance=new ArrayList<String>();var waiting=new ArrayList<String>();
    for(String id:records.keySet().stream().sorted().toList()){
      var r=records.get(id);
      if(PantryCustody.is(r)&&PantryRecovery.awaitingDelegate(r,records::get))waiting.add(id);
      else if(!NativeCustody.terminal(r)||PantryRecovery.pending(r))active.add(id);
      else maintenance.add(id);
    }
    boolean serviceMaintenance=!maintenance.isEmpty()&&(active.isEmpty()||Math.floorMod(turn,8)==7);
    var first=serviceMaintenance?maintenance:active;var second=serviceMaintenance?active:maintenance;
    long index=active.isEmpty()||maintenance.isEmpty()?turn:serviceMaintenance?Math.floorDiv(turn,8):(long)turn-Math.floorDiv((long)turn+1,8);
    if(!first.isEmpty())Collections.rotate(first,-(int)Math.floorMod(index,first.size()));
    var result=new ArrayList<String>(first);result.addAll(second);result.addAll(waiting);return result;
  }

  static void reconcile(ServerWorld w) {
    var journal = journal(w);
    boolean advanced = false;
    for (String id : journal.reservations()) {
      boolean needed = SettlementState.get(w).serviceOrders.asList().stream()
          .filter(ServiceEngine::supported).map(com.google.gson.JsonElement::getAsJsonObject)
          .anyMatch(o -> o.get("version").getAsInt() == 2
              && o.get("id").getAsString().equals(id)
              && !ServiceOrders.TERMINAL.contains(o.get("state").getAsString()));
      if (!needed) {
        try { journal.retire(id); } catch (IOException ex) { throw fail(w, ex); }
        advanced = true;
        break;
      }
    }
    var observed=new LinkedHashMap<String,net.minecraft.nbt.NbtCompound>();
    for(String id:journal.ids()){var r=journal.get(id);if(r!=null)observed.put(id,r);}
    int turn=CURSOR.getOrDefault(w,0);var ids=schedulingOrder(observed,turn);
    CURSOR.put(w,turn==Integer.MAX_VALUE?0:turn+1);
    for (String id : ids) {
      var r = journal.get(id);if(r==null)continue;
      var order =
          SettlementState.get(w).serviceOrders.asList().stream()
              .filter(ServiceEngine::supported)
              .map(com.google.gson.JsonElement::getAsJsonObject)
              .filter(o -> o.get("id").getAsString().equals(id))
              .findFirst()
              .orElse(null);
      if(PantryCustody.is(r)) {
        // Keep the one-step budget for the child that can actually advance.
        // The parent's unchanged ownership guard still rechecks before any write.
        if(!advanced&&!PantryRecovery.awaitingDelegate(r,journal)) {
          advanced=true;
          try { PantryCustody.reconcile(w,id,r); }
          catch(IOException | IllegalArgumentException ex) { status(w,order,"prepared","Pantry custody retained: "+ex.getMessage()); }
        }
        continue;
      }
      if (!NativeCustody.terminal(r) && !advanced) {
        advanced = true;
        try {
          // Decode before ANY write, even if the next phase would retire the payload.
          NativeStoreCustody.payload(w, r);
          if (r.contains("recipe") && r.getString("phase").equals("owned")
              && !r.getBoolean("returning")
              && !(order != null && order.has("cancelRequested") && order.get("cancelRequested").getAsBoolean())) {
            if (order == null) throw new IllegalArgumentException("Production order missing; preserve custody and restore order or cancel");
            ServiceEngine.ready(w, order);
            // A paid Miller can be displaced while its station/output is
            // unavailable. Request approach again without starting a new debit;
            // the same attendance check still gates publishing retained flour.
            if(TailorCustodyProtocol.present(r)){if(!r.contains("tailorDelivery"))TailorService.ready(w,order,true);} else if(HerbalRecipe.supports(r.getString("recipe"))) HerbalistService.ready(w,order,false); else if(r.getString("recipe").equals(BakerRecipe.MILL)) MillerService.ready(w,order,false,false); else BakerService.ready(w, order, true);
          }
          if(r.contains("clerk")&&r.getString("phase").equals("owned")&&!r.getBoolean("returning")&&!(order!=null&&order.has("cancelRequested")&&order.get("cancelRequested").getAsBoolean())){
            if(order==null)throw new IllegalArgumentException("Clerk order missing; preserve custody and restore the order or cancel");
            ServiceEngine.ready(w,order);ClerkService.ready(w,order);
          }
          NativeCustody.recover(
              id,
              r,
              order != null
                  && order.has("cancelRequested")
                  && order.get("cancelRequested").getAsBoolean(),
              journal::put,
              new NativeStoreCustody(w, id, journal));
          r = journal.get(id);
        } catch (IOException ex) {
          throw fail(w, ex);
        } catch (IllegalArgumentException ex) {
          status(w, order, "prepared", ex.getMessage());
          continue;
        } catch (RuntimeException ex) {
          throw fail(w, ex);
        }
      }
      if (NativeCustody.terminal(r) && !advanced) {
        advanced = true;
        try {
          new NativeStoreCustody(w, id, journal).retire(r);
        } catch (IllegalArgumentException ex) {
          // Retained bounded history, not an IO fault. Load original chunks to renew capacity.
        } catch (IOException ex) { throw fail(w, ex); }
      }
      if (order == null) continue; // Archived JSON is not recreated; WAL remains authoritative.
      if (r.getString("phase").equals("done"))
        status(
            w,
            order,
            r.getBoolean("returning") ? "cancelled" : "completed",
            r.getBoolean("returning")
                ? "Native stack returned with checked physical receipt"
                : r.contains("clerk") ? "Writing supplies paid; ledger copy bundle delivered; checked receipt" : TailorCustodyProtocol.present(r) ? TailorRecipe.design(r).receipt()+(r.contains("tailorDelivery")?"; delivered to selected "+r.getCompound("tailorDelivery").getString("kind")+" at "+BlockPos.fromLong(r.getCompound("tailorDelivery").getLong("at")).toShortString():"; legacy local output")+"; checked native receipt" : HerbalRecipe.supports(r.getString("recipe")) ? "Clinic demand fulfilled: paid native recipe kit delivered; checked receipt" : r.contains("recipe") ? "Processing completed: exact recipe paid and output delivered; checked receipt" : "Delivered one whole native stack; physical receipt confirmed");

      else if (r.getString("phase").equals("aborted"))
        status(
            w,
            order,
            "cancelled",
            "Source debit did not persist; no replay. Inspect source and create a new order if"
                + " wanted");
      else
        status(
            w,
            order,
            "prepared",
            "Native custody "
                + r.getString("phase")
                + "; waiting for checked physical receipt/capacity");
    }
  }

  private static void status(ServerWorld w, JsonObject order, String state, String reason) {
    if (order == null
        || order.get("state").getAsString().equals(state)
            && order.get("reason").getAsString().equals(reason)) return;
    var next = order.deepCopy();
    next.addProperty("state", state);
    next.addProperty("reason", reason);
    ServiceEngine.save(w, next);
  }

  private ServiceCustody() {}
}
