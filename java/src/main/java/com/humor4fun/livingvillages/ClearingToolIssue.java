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
  private static final Map<ServerWorld, Map<UUID, Set<Integer>>> RESERVED = new WeakHashMap<>();
  private static final Map<ServerWorld, ClearingJournal> AUTHORITIES = new WeakHashMap<>();

  static boolean reserved(WorkerEntity worker, int slot) {
    return worker.getWorld() instanceof ServerWorld w
        && RESERVED.getOrDefault(w, Map.of()).getOrDefault(worker.getUuid(), Set.of()).contains(slot);
  }

  static boolean busy(WorkerEntity worker) {
    if (!(worker.getWorld() instanceof ServerWorld w)) return false;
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
    for (String id : old.getKeys()) if (authority.retired(id)) next.remove(id);
    return next; // Private inert replicas never recreate public tools, including after retirement.
  }

  private static ChunkPosKeyedStorage storage(ServerWorld w) throws IOException {
    var manager = ((CustodyWorldAccess) w).livingVillages$custodyEntities();
    var access = ((CustodyEntityAccess) manager).livingVillages$custodyData();
    if (!(access instanceof EntityChunkDataAccess)) throw new IOException("Unsupported worker native storage");
    return ((CustodyStorageAccess) access).livingVillages$custodyStorage();
  }

  static NbtCompound saved(ServerWorld w, ChunkPos at) throws IOException {
    try { return storage(w).read(at).join().orElseThrow(() -> new IOException("Original worker chunk save missing")); }
    catch (java.util.concurrent.CompletionException ex) { throw new IOException("Worker save read failed", ex); }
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
    if (!w.getServer().isOnThread() || worker.getWorld() != w || !worker.isAlive() || worker.isRemoved()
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
    RouteEntityIO.persist(w, worker, (name, after) -> checked.boundary("worker-baseline-" + name, after));
    var confirmed = RouteEntityIO.persist(w, worker,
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
    var escrow = confirmed.getCompound(KEY).copy();
    if (!escrow.getCompound(id).equals(r.getCompound("tool"))) throw new IOException("Saved exact tool escrow proof differs");
    if (!ItemStack.areEqual(worker.pack().getStack(slot), exact) || !worker.isAlive()
        || !worker.getChunkPos().equals(at)) throw new IOException("Worker changed during tool proof; restart before reconciliation");
    worker.clearingTools = escrow.copy();
    worker.pack().setStack(slot, ItemStack.EMPTY);
    r.putString("phase", "tool"); journal.put(id, r); reservations(w, journal);
  }

  private static Map<UUID, NbtCompound> liveImages(ServerWorld w, ChunkPos at) {
    var manager = ((RouteWorldEntityAccessor) w).livingVillages$routeEntityManager();
    var result = new HashMap<UUID, NbtCompound>();
    ((RouteEntityManagerAccessor) manager).livingVillages$routeEntityCache().getTrackingSections(at.toLong())
        .flatMap(section -> section.stream()).forEach(entity -> {
          var raw = new NbtCompound();
          if (entity.saveNbt(raw) && result.put(entity.getUuid(), raw) != null) throw new IllegalStateException("Duplicate native entity identity");
        });
    return result;
  }

  /** Read the actual pinned entity file even when the original live entity is unavailable. */
  static boolean receipt(ServerWorld w, String id, NbtCompound r) throws IOException {
    if (!r.contains("toolChunk", 4)) return false;
    var image = saved(w, new ChunkPos(r.getLong("toolChunk")));
    var entity = participant(image, r.getUuid("worker"));
    if (!entity.getCompound(KEY).contains(id)) return false;
    if (!entity.getCompound(KEY).getCompound(id).equals(r.getCompound("tool"))) throw new IOException("Native tool receipt differs");
    return true;
  }

  private ClearingToolIssue() {}
}
