package com.humor4fun.livingvillages;

import com.humor4fun.livingvillages.mixin.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.*;

/** Actual worker entity-file debit into private opaque tool escrow, not a fabricated tool. */
final class ClearingToolIssue {
  static final String KEY = "living_villages:clearing_tools";
  private static final ThreadLocal<Boolean> INSPECTING = ThreadLocal.withInitial(() -> false);
  private static final Map<ServerWorld, Map<UUID, Set<Integer>>> RESERVED = new WeakHashMap<>();
  private static final Map<ServerWorld, ClearingJournal> AUTHORITIES = new WeakHashMap<>();

  static boolean reserved(WorkerEntity worker, int slot) {
    return worker.getWorld() instanceof ServerWorld w
        && RESERVED.getOrDefault(w, Map.of()).getOrDefault(worker.getUuid(), Set.of()).contains(slot);
  }

  static boolean busy(WorkerEntity worker) {
    if (!(worker.getWorld() instanceof ServerWorld w)) return false;
    if(ClearingOrders.ownsCrew(w,worker.getUuid()))return true;
    var authority = AUTHORITIES.get(w); if (authority == null) return false;
    for (String id : authority.ids()) {
      var r = authority.get(id);
      if (r.getUuid("worker").equals(worker.getUuid()) && !Set.of("done", "aborted").contains(r.getString("phase"))) return true;
    }
    return false;
  }

  static void reservations(ServerWorld w, ClearingJournal journal) {
    AUTHORITIES.put(w, journal);
    var next = new HashMap<UUID, Set<Integer>>();
    for (String id : journal.ids()) {
      var r = journal.get(id);
      if (r.getString("phase").equals("issued"))
        next.computeIfAbsent(r.getUuid("worker"), k -> new HashSet<>()).add(r.getInt("toolSlot"));
    }
    RESERVED.put(w, next);
  }

  static NbtCompound prune(ServerWorld w, NbtCompound old) {
    var authority = AUTHORITIES.get(w); if (authority == null) return old;
    var next = old.copy();
    for (String id : old.getKeys()) if (authority.retired(id.endsWith("/return") ? id.substring(0, id.length()-7) : id)) next.remove(id);
    return next; // Private inert replicas never recreate public tools, including after retirement.
  }

  // Never accept StorageIoWorker's pending cache as an independent native receipt.
  static NbtCompound saved(ServerWorld w, ChunkPos at) throws IOException {
    var manager=((RouteWorldEntityAccessor)w).livingVillages$routeEntityManager();var access=((RouteEntityManagerAccessor)manager).livingVillages$routeDataAccess();
    if(!(access instanceof EntityChunkDataAccess))throw new IOException("Unsupported native entity queue");
    try{((RouteEntityStorageAccessor)access).livingVillages$routeEntityStorage().completeAll(true).join();}
    catch(java.util.concurrent.CompletionException ex){throw new IOException("Native entity queue did not drain; preserve uncertain tool issuance",ex);}
    return GraveDisk.chunk(w, at, true);
  }

  enum Outcome { NOT_STARTED, ORIGINAL_PUBLIC, PRIVATE, RETURNED, RETIRED, UNAVAILABLE }
  record Evidence(Outcome outcome, NbtCompound participant) {}

  static Evidence evidence(ServerWorld w, String id, NbtCompound r) throws IOException {
    if (!r.getBoolean("issueStarted") && (r.contains("issueStarted", 1) || !r.contains("toolChunk", 4))) return new Evidence(Outcome.NOT_STARTED, new NbtCompound());
    if (!r.contains("toolChunk", 4)) throw new IOException("Started issuance has no native participant address");
    var image = saved(w, new ChunkPos(r.getLong("toolChunk")));
    NbtCompound entity = null;
    for (var raw : image.getList("Entities", 10)) {
      var n = (NbtCompound) raw;
      if (n.containsUuid("UUID") && n.getUuid("UUID").equals(r.getUuid("worker"))) {
        if (entity != null) throw new IOException("Duplicate physical worker identity");
        entity = n;
      }
    }
    if (entity == null) return new Evidence(Outcome.UNAVAILABLE, new NbtCompound());
    return classify(w, id, r, entity);
  }

  static Evidence classify(ServerWorld w, String id, NbtCompound r, NbtCompound entity) throws IOException {
    var receipts = entity.getCompound(KEY);
    if (receipts.contains(id + "/return")) {
      if (!receipts.getCompound(id + "/return").equals(r.getCompound("returnTool"))) throw new IOException("Returned tool receipt differs");
      return new Evidence(Outcome.RETURNED, entity.copy());
    }
    var pack = new SimpleInventory(18);
    FactionCustody.restore(pack, entity.getCompound("living_villages:pack"), w.getRegistryManager());
    if (receipts.contains(id)) {
      if (!receipts.getCompound(id).equals(r.getCompound("tool")) || !pack.getStack(r.getInt("toolSlot")).isEmpty())
        throw new IOException("Native issued tool has conflicting public/escrow state");
      return new Evidence(Outcome.PRIVATE, entity.copy());
    }
    var exact = ItemStack.fromNbt(w.getRegistryManager(), r.getCompound("tool")).orElseThrow();
    if (ItemStack.areEqual(pack.getStack(r.getInt("toolSlot")), exact)) return new Evidence(Outcome.ORIGINAL_PUBLIC, entity.copy());
    return new Evidence(Outcome.UNAVAILABLE, entity.copy()); // Absence/counts never prove a debit.
  }

  static NbtCompound participant(NbtCompound image, UUID worker) throws IOException {
    NbtCompound found = null;
    for (var e : image.getList("Entities", 10)) {
      var n = (NbtCompound) e;
      if (n.containsUuid("UUID") && n.getUuid("UUID").equals(worker)) {
        if (found != null) throw new IOException("Duplicate physical worker identity");
        found = n;
      }
    }
    if (found == null) throw new IOException("Original physical worker absent; preserve tool issuance");
    return found;
  }

  static void issue(ServerWorld w, WorkerEntity worker, String id, ClearingJournal journal,
      CustodyJournal.IOHook hook) throws IOException {
    var r = journal.get(id);
    if (!r.getString("phase").equals("issued") || !r.getUuid("worker").equals(worker.getUuid())) throw new IOException("Tool issuance requires original fresh authority");
    if (!w.getServer().isOnThread() || worker.getWorld() != w || worker.isRemoved()
        || !w.isChunkLoaded(worker.getBlockPos())) throw new IOException("Load a living equipped worker");
    int slot = r.getInt("toolSlot");
    var exact = ItemStack.fromNbt(w.getRegistryManager(), r.getCompound("tool")).orElseThrow();
    if (exact.isEmpty() || exact.getCount() > exact.getMaxCount() || !exact.encode(w.getRegistryManager()).equals(r.getCompound("tool")))
      throw new IOException("Unsupported exact native tool payload; source untouched");
    if (!ItemStack.areEqual(worker.pack().getStack(slot), exact)) throw new IOException("Equipped native tool changed before issuance");
    r.putLong("toolChunk", worker.getChunkPos().toLong());
    journal.put(id, r); reservations(w, journal);
    var at = worker.getChunkPos();
    var manager = ((CustodyWorldAccess) w).livingVillages$custodyEntities();
    if (!manager.isLoaded(at.toLong())) throw new ClearingHarvest.Wait("Worker entity chunk is still loading; no tool debit");
    if (!RouteNativeCustody.packAvailable(worker)) throw new ClearingHarvest.Wait("Native route custody holds this pack; finish it before clearing");
    RouteEntityIO.validate(w, worker);
    var liveBefore = liveImages(w, at);
    CustodyJournal.IOHook checked = (name, after) -> {
      hook.boundary(name, after);
      if (!liveImages(w, at).equals(liveBefore)) throw new IOException("Native worker chunk changed during private tool proof; preserve foreign edits");
    };
    // The actual mainline serializer enumerates the complete loaded section cache,
    // uses native saveNbt, clears the native empty-chunk cache and checks all IO.
    RouteEntityIO.persistPhysical(w, worker, (name, after) -> checked.boundary("worker-baseline-" + name, after), null);
    r.putBoolean("issueStarted", true); journal.put(id, r);
    var confirmed = RouteEntityIO.persistPhysical(w, worker,
        (name, after) -> checked.boundary("worker-" + name, after), entity -> {
          var pack = new SimpleInventory(18);
          FactionCustody.restore(pack, entity.getCompound("living_villages:pack"), w.getRegistryManager());
          if (!ItemStack.areEqual(pack.getStack(slot), exact)) throw new IllegalStateException("Native worker tool preimage differs; no debit");
          pack.setStack(slot, ItemStack.EMPTY);
          entity.put("living_villages:pack", FactionCustody.inventoryNbt(pack, w.getRegistryManager()));
          var next = entity.getCompound(KEY).copy();
          if (next.contains(id) || next.getSize() >= ClearingJournal.LIMIT) throw new IllegalStateException("Worker private escrow occupied");
          next.put(id, r.getCompound("tool").copy()); entity.put(KEY, next);
        });
    var forced = participant(saved(w, at), worker.getUuid());
    if (!forced.equals(confirmed)) throw new IOException("Forced native worker bytes differ from tool afterimage");
    checked.boundary("tool-forced-proof", true);
    var escrow = confirmed.getCompound(KEY).copy();
    if (!escrow.getCompound(id).equals(r.getCompound("tool"))) throw new IOException("Saved exact tool escrow proof differs");
    if (!ItemStack.areEqual(worker.pack().getStack(slot), exact)
        || !worker.getChunkPos().equals(at)) throw new IOException("Worker changed during tool proof; restart before reconciliation");
    worker.clearingTools = escrow.copy();
    worker.pack().setStack(slot, ItemStack.EMPTY);
    r.put("toolProof", forced.copy()); r.putString("phase", "tool"); journal.put(id, r); reservations(w, journal);
  }

  private static Map<UUID, NbtCompound> liveImages(ServerWorld w, ChunkPos at) {
    var manager = ((RouteWorldEntityAccessor) w).livingVillages$routeEntityManager();
    var result = new HashMap<UUID, NbtCompound>();
    boolean previous = INSPECTING.get(); INSPECTING.set(true);
    try {
    ((RouteEntityManagerAccessor) manager).livingVillages$routeEntityCache().getTrackingSections(at.toLong())
        .flatMap(section -> section.stream()).forEach(entity -> {
          var raw = new NbtCompound();
          if (entity.saveNbt(raw) && result.put(entity.getUuid(), raw) != null) throw new IllegalStateException("Duplicate native entity identity");
        });
    return result;
    } finally { INSPECTING.set(previous); }
  }

  /** Ordinary saves may not overwrite an interrupted, proven private afterimage. */
  static void protectSave(WorkerEntity worker, NbtCompound entity) {
    if (INSPECTING.get() || !(worker.getWorld() instanceof ServerWorld w)) return;
    var authority = AUTHORITIES.get(w); if (authority == null) return;
    try {
      for (String id : authority.ids()) {
        var r = authority.get(id);
        if (!r.getUuid("worker").equals(worker.getUuid())) continue;
        boolean issued = r.getString("phase").equals("issued") && r.getBoolean("issueStarted");
        boolean returning = r.getBoolean("returnAttempted") && !r.getBoolean("toolReturned");
        if (!issued && !returning) continue;
        if (returning && entity.getCompound(KEY).contains(id + "/return")) {
          if (!entity.getCompound(KEY).getCompound(id + "/return").equals(r.getCompound("returnTool"))) throw new IOException("Published return receipt differs");
          continue; // Already public: collection/use is legitimate and must never be undone.
        }
        var proof = evidence(w, id, r);
        if (proof.outcome() == Outcome.PRIVATE && issued || proof.outcome() == Outcome.RETURNED && returning) {
          // Project only the owned slot/receipt, never the rest of the entity/foreign pack.
          var pack = new SimpleInventory(18); FactionCustody.restore(pack, entity.getCompound("living_villages:pack"), w.getRegistryManager());
          int slot = r.getInt("toolSlot"); var current = pack.getStack(slot);
          var expected = ItemStack.fromNbt(w.getRegistryManager(), r.getCompound(issued ? "tool" : "returnTool")).orElseThrow();
          if (!current.isEmpty() && !ItemStack.areEqual(current, expected)) throw new IOException("Foreign tool in uncertain owned slot");
          pack.setStack(slot, issued ? ItemStack.EMPTY : expected);
          entity.put("living_villages:pack", FactionCustody.inventoryNbt(pack, w.getRegistryManager()));
          var receipts = entity.getCompound(KEY).copy();
          receipts.put(issued ? id : id + "/return", r.getCompound(issued ? "tool" : "returnTool").copy()); entity.put(KEY, receipts);
        } else if (proof.outcome() == Outcome.UNAVAILABLE) throw new IOException("Uncertain native participant cannot be overwritten by an ordinary save");
      }
    } catch (IOException ex) { throw new IllegalStateException("Preserve uncertain clearing entity evidence", ex); }
  }

  /** Reconcile an interrupted debit before death drops, removal, cancellation or restart. */
  static Outcome recover(ServerWorld w, String id, ClearingJournal journal) throws IOException {
    if (journal.retired(id)) return Outcome.RETIRED;
    var r = journal.get(id); var proof = evidence(w, id, r);
    if (proof.outcome() == Outcome.PRIVATE) {
      var live = w.getEntity(r.getUuid("worker"));
      if (live instanceof WorkerEntity worker) {
        var tool = ItemStack.fromNbt(w.getRegistryManager(), r.getCompound("tool")).orElseThrow();
        var publicTool = worker.pack().getStack(r.getInt("toolSlot"));
        if (!publicTool.isEmpty() && !ItemStack.areEqual(publicTool, tool)) throw new IOException("Foreign tool occupies issued slot; never overwrite it");
        worker.pack().setStack(r.getInt("toolSlot"), ItemStack.EMPTY);
        worker.clearingTools = proof.participant().getCompound(KEY).copy();
      }
      r.put("toolProof", proof.participant()); r.putString("phase", "tool"); journal.put(id, r); reservations(w, journal);
    }
    return proof.outcome();
  }

  static void departing(WorkerEntity worker, boolean terminal) {
    if (!(worker.getWorld() instanceof ServerWorld w)) return;
    var authority = AUTHORITIES.get(w); if (authority == null) return;
    try {
      for (String id : authority.ids()) {
        var r = authority.get(id);
        if (!r.getUuid("worker").equals(worker.getUuid())) continue;
        if (r.getString("phase").equals("issued")) {
          var outcome = recover(w, id, authority);
          if (outcome == Outcome.UNAVAILABLE) throw new IOException("Uncertain native tool participant; removal cannot discard its evidence");
          if (outcome == Outcome.ORIGINAL_PUBLIC || outcome == Outcome.NOT_STARTED) {
            if (!terminal) continue;
            // A discarded entity does not necessarily drop its inventory. Debit the
            // actual reserved tool to checked private native custody before either death
            // drops or removal can make that original public participant disappear.
            issue(w, worker, id, authority, (name, after) -> {});
          }
        }
        r = authority.get(id);
        if (r.getBoolean("returnAttempted") && !r.getBoolean("toolReturned")) {
          var exact = ItemStack.fromNbt(w.getRegistryManager(), r.getCompound("returnTool")).orElseThrow();
          if (!returnTool(w, id, authority, exact, (a,b) -> {})) {
            r = authority.get(id); r.remove("returnAttempted"); authority.put(id, r);
          }
        }
        r = authority.get(id);
        if (terminal && !Set.of("done", "aborted").contains(r.getString("phase"))) {
          r.putBoolean("departed", true); authority.put(id, r);
        }
      }
      reservations(w, authority);
    } catch (IOException ex) { throw new IllegalStateException("Cannot discard uncertain clearing native evidence", ex); }
  }

  /** Checked credit back into the original empty native slot; retained receipt survives reuse. */
  static boolean returnTool(ServerWorld w, String id, ClearingJournal journal, ItemStack exact,
      CustodyJournal.IOHook hook) throws IOException {
    var r = journal.get(id);
    if (r.getBoolean("toolReturned")) return true;
    if (r.getBoolean("returnAttempted")) {
      var proof = evidence(w, id, r);
      if (proof.outcome() == Outcome.RETURNED) {
        var live = w.getEntity(r.getUuid("worker"));
        if (live instanceof WorkerEntity worker) {
          int slot = r.getInt("toolSlot"); var current = worker.pack().getStack(slot);
          if (!worker.clearingTools.contains(id + "/return")) {
            if (!current.isEmpty()) throw new IOException("Foreign tool during uncertain return reconciliation");
            worker.pack().setStack(slot, exact.copy());
            worker.clearingTools.put(id + "/return", r.getCompound("returnTool").copy());
          } else if (!worker.clearingTools.getCompound(id + "/return").equals(r.getCompound("returnTool"))) throw new IOException("Published return receipt differs");
        }
        r.put("returnProof", proof.participant()); r.putBoolean("toolReturned", true); journal.put(id, r);
        return true;
      }
      if (proof.outcome() == Outcome.UNAVAILABLE) throw new ClearingHarvest.Wait("Load retained returning worker evidence before choosing another recipient");
    }
    var actor = w.getEntity(r.getUuid("worker"));
    if(!(actor instanceof WorkerEntity)&&!r.getBoolean("departed")&&!r.getBoolean("cancelRequested"))throw new ClearingHarvest.Wait("Load the living assigned worker to reuse its exact native tool; cancel to settle elsewhere");
    if (!(actor instanceof WorkerEntity worker) || !worker.isAlive() || worker.isRemoved() || r.getBoolean("departed")) return false;
    int slot = r.getInt("toolSlot");
    if (!worker.pack().getStack(slot).isEmpty()) return false; // Never overwrite a foreign tool.
    var before = liveImages(w, worker.getChunkPos());
    RouteEntityIO.persistPhysical(w, worker, (name, after) -> {
      hook.boundary("return-baseline-" + name, after);
      if (!liveImages(w, worker.getChunkPos()).equals(before)) throw new IOException("Foreign worker edit before tool return");
    }, null);
    r.put("returnTool", exact.encode(w.getRegistryManager())); r.putBoolean("returnAttempted", true);
    r.putLong("toolChunk", worker.getChunkPos().toLong()); journal.put(id, r);
    var confirmed = RouteEntityIO.persistPhysical(w, worker, (name, after) -> {
      hook.boundary("return-" + name, after);
      if (!liveImages(w, worker.getChunkPos()).equals(before)) throw new IOException("Foreign worker edit during tool return");
    }, entity -> {
      var pack = new SimpleInventory(18); FactionCustody.restore(pack, entity.getCompound("living_villages:pack"), w.getRegistryManager());
      if (!pack.getStack(slot).isEmpty()) throw new IllegalStateException("Native return slot occupied");
      pack.setStack(slot, exact.copy()); entity.put("living_villages:pack", FactionCustody.inventoryNbt(pack, w.getRegistryManager()));
      var receipts = entity.getCompound(KEY).copy(); receipts.put(id + "/return", exact.encode(w.getRegistryManager())); entity.put(KEY, receipts);
    });
    var physical = participant(saved(w, worker.getChunkPos()), worker.getUuid());
    if (!physical.equals(confirmed)) throw new IOException("Forced native return bytes differ");
    worker.clearingTools = confirmed.getCompound(KEY).copy(); worker.pack().setStack(slot, exact.copy());
    r.put("returnProof", physical); r.putBoolean("toolReturned", true); journal.put(id, r); return true;
  }

  private ClearingToolIssue() {}
}
