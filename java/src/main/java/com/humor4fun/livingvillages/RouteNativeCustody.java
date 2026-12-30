package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

/**
 * Explicit #217 adapter: exact pack transformation, then optional checked whole-stack depot
 * delivery, including an original Explorer book's projected final report components.
 */
final class RouteNativeCustody implements RoutePersistence.Physical {
  private final CustodyJournal.IOHook hook;
  static final String RECEIPTS = "living_villages:route_pack_receipts";
  private static final Map<ServerWorld, Map<String, CustodyJournal>> journals = new WeakHashMap<>();

  static Path path(ServerWorld w, String id) {
    UUID.fromString(id);
    return w.getServer()
        .getSavePath(WorldSavePath.ROOT)
        .resolve("living_villages/route-custody")
        .resolve(w.getRegistryKey().getValue().getNamespace())
        .resolve(w.getRegistryKey().getValue().getPath())
        .resolve(id + ".nbt");
  }

  static CustodyJournal journal(ServerWorld w, String id, boolean create) throws IOException {
    var file = path(w, id);
    if (!create
        && (!Files.isRegularFile(file)
            || !Files.isRegularFile(file.resolveSibling(file.getFileName() + ".initialized"))))
      throw new IOException(
          "Route native custody WAL missing; restore coherent journal/entity/chunk backup");
    var all = journals.computeIfAbsent(w, k -> new HashMap<>());
    if (!all.containsKey(id)){var journal=new CustodyJournal(file);journal.observe((token,r)->ClerkSources.custody(w,"route-pack",id,r.contains("clerkTown")?r.getString("clerkTown"):ClerkSources.UNATTRIBUTED,token,r));all.put(id,journal);}
    return all.get(id);
  }

  static boolean packAvailable(WorkerEntity worker) {
    for (String key : worker.routePackReceipts.getKeys())
      if (key.endsWith("/debit")
          && !worker.routePackReceipts.contains(key.substring(0, key.length() - 6) + "/credit"))
        return false;
    return true;
  }

  static void initialize() {
    RouteStoreCustody.initialize();
    RoutePersistence.physical = new RouteNativeCustody();
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register(
        (w, chunk) -> {
          try {
            RoutePersistence.loaded(w, chunk.getPos());
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.debug("Route WAL loading waits", ex);
          }
        });
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_WORLD_TICK.register(
        w -> {
          try {
            RoutePersistence.recover(w);
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.debug("Route recovery waits", ex);
          }
        });
  }

  @Override
  public boolean committed(ServerWorld w, String id) {
    try {
      var file = path(w, id);
      if (!Files.exists(file)
          && !Files.exists(file.resolveSibling(file.getFileName() + ".initialized"))) return false;
      var entry = RouteCustodyIdentity.lookup(file, id);
      RouteCustodyIdentity.recoverable(entry);
      if (entry == null) return false;
      if (entry.legacy()) return entry.record().getString("phase").equals("done");
      var journal = journal(w, id, false);
      var r = entry.record();
      var adapter = new Adapter(w, id, journal, hook);
      for (int phase = 0; phase < 4 && !NativeCustody.terminal(r); phase++) {
        NativeCustody.recover(entry.operation(), r, false, journal::put, adapter);
        entry = RouteCustodyIdentity.lookup(file, id);
        r = entry.record();
      }
      return r.getString("phase").equals("done");
    } catch (IOException ex) {
      throw new IllegalArgumentException("Native route custody waits: " + ex.getMessage(), ex);
    }
  }

  @Override
  public boolean aborted(ServerWorld w, String id) {
    try {
      var file = path(w, id);
      if (!Files.exists(file)
          && !Files.exists(file.resolveSibling(file.getFileName() + ".initialized"))) return true;
      var entry = RouteCustodyIdentity.lookup(file, id);
      RouteCustodyIdentity.recoverable(entry);
      return entry == null || entry.record().getString("phase").equals("aborted");
    } catch (IOException ex) {
      throw new IllegalArgumentException("Native route journal unavailable", ex);
    }
  }

  @Override
  public void commit(ServerWorld w, String id, List<RouteInventoryPlan.Change> changes) {
    try {
      var workerChange = changes.getFirst();
      var uuid = UUID.fromString(workerChange.address().substring("worker:".length()));
      var worker = WorkerRoutes.worker(w, uuid.toString());
      RouteEntityIO.validate(w, worker);
      var file = path(w, id);
      if (Files.exists(file) || Files.exists(file.resolveSibling(file.getFileName() + ".initialized")))
        throw new IOException("Native route intent already exists; recover its original identity");
      var source = new NbtCompound();
      source.putLong("pos", worker.getBlockPos().asLong());
      source.putUuid("store", uuid);
      source.putInt("slot", 0);
      source.putString("kind", "worker-pack");
      var destination = source.copy();
      destination.putString("kind", "route-payment");
      var payload = new NbtCompound();
      payload.put("before", workerChange.before().copy());
      payload.put("after", workerChange.after().copy());
      if (changes.size() > 1) {
        if(changes.size()!=2)throw new IOException("Unsupported multiple native depot changes");
        var output = changes.get(1);
        var at = BlockPos.fromLong(Long.parseLong(output.address().substring("store:".length())));
        var before = decode(w, workerChange.before());
        var after = decode(w, workerChange.after());
        ItemStack moving = ItemStack.EMPTY;
        for (int slot = 0; slot < before.size(); slot++)
          if (!ItemStack.areEqual(before.getStack(slot), after.getStack(slot))) {
            if (!moving.isEmpty()
                || before.getStack(slot).isEmpty()
                || !after.getStack(slot).isEmpty())
              throw new IOException("Unsupported mixed payment and depot output");
            moving = before.getStack(slot).copy();
          }
        if (moving.isEmpty()) throw new IOException("Depot admission has no original native stack");
        // The book may receive its final report revision in this very transaction. Carry the
        // checked post-image, recomputed from the original; never discard it for the old pages.
        moving=RouteInventoryPlan.deliveryStack(w,output,moving);
        var nativeStore = new RouteStoreCustody(w, id, hook);
        NativeStoreCustody.Slot chosen = null;
        for (var candidate : NativeStoreCustody.slots(w, at))
          if (!FactionCustody.reserved(candidate.inventory(), candidate.index())
              && candidate.inventory().getStack(candidate.index()).isEmpty()
              && moving.getCount() <= candidate.inventory().getMaxCount(moving)) {
            chosen = candidate;
            break;
          }
        if (chosen == null)
          throw new IllegalArgumentException(
              "Starter store needs one empty native slot; kit remains preserved");
        destination = nativeStore.address(chosen);
        payload.put("moving", moving.encode(w.getRegistryManager()));
        NativeStoreCustody.persist(
            w, chosen.entity().getPos()); // Pin the actual physical half/incarnation before intent.
      }
      // Capacity/incarnation checks and pinning do not create an empty ambiguous authority file.
      var journal = journal(w, id, true);
      var record = NativeCustody.prepared(source, destination, payload);
      record.putString("clerkTown",worker.settlement());
      RouteCustodyIdentity.begin(
          journal, id, record, new Adapter(w, id, journal, hook));
      if (!committed(w, id))
        throw new IOException("Native route custody aborted before durable payment");
    } catch (IOException ex) {
      throw new IllegalArgumentException(
          "Checked native route intent failed: " + ex.getMessage(), ex);
    }
  }

  static SimpleInventory decode(ServerWorld w, NbtCompound nbt) {
    int size = nbt.getInt("size");
    if (size < 1 || size > 54)
      throw new IllegalArgumentException("Unsupported native route inventory size");
    var items = DefaultedList.ofSize(size, ItemStack.EMPTY);
    Inventories.readNbt(nbt, items, w.getRegistryManager());
    var out = new SimpleInventory(size);
    for (int i = 0; i < size; i++) out.setStack(i, items.get(i));
    if (!RouteInventoryPlan.snapshot(w, out).equals(nbt))
      throw new IllegalArgumentException(
          "Unsupported native route inventory components; preserve raw WAL");
    return out;
  }

  static final class Adapter implements NativeCustody.Adapter {
    final ServerWorld w;
    final String id;
    final RouteStoreCustody stores;
    final CustodyJournal.IOHook hook;

    Adapter(ServerWorld w, String id, CustodyJournal journal, CustodyJournal.IOHook hook) {
      this.w = w;
      this.id = id;
      this.hook = hook;
      stores = new RouteStoreCustody(w, id, hook);
    }

    WorkerEntity worker(NbtCompound r) {
      return WorkerRoutes.worker(w, r.getCompound("source").getUuid("store").toString());
    }

    boolean output(NbtCompound r) {
      return !r.getCompound("destination").getString("kind").equals("route-payment");
    }

    NbtCompound workerReturn(NbtCompound r) {
      var address = r.getCompound("source").copy();
      address.putString("kind", "worker-return");
      return address;
    }

    boolean workerCredit(NbtCompound r) throws IOException {
      var receipts = worker(r).routePackReceipts;
      var key = id + "/credit";
      if (!receipts.contains(key)) return false;
      if (!receipts.getCompound(key).equals(workerReturn(r)))
        throw new IOException("Worker return receipt mismatch");
      return true;
    }

    @Override
    public boolean receipt(NbtCompound r, String side) throws IOException {
      if (side.equals("source")) {
        var receipts = worker(r).routePackReceipts;
        var key = id + "/debit";
        if (!receipts.contains(key)) return false;
        if (!receipts.getCompound(key).equals(r.getCompound("source")))
          throw new IOException("Worker pack receipt identity mismatch");
        return true;
      }
      return workerCredit(r) && (!output(r) || stores.receipt(r, side));
    }

    @Override
    public void debit(NbtCompound r) throws IOException {
      var worker = worker(r);
      if (worker.routePackReceipts.getSize() >= 4096)
        throw new IOException("Worker route receipt budget reached");
      if (!RouteInventoryPlan.snapshot(w, worker.pack())
          .equals(r.getCompound("payload").getCompound("before")))
        throw new IOException("Worker native components/count changed before payment");
      for (String key : worker.routePackReceipts.getKeys()) {
        String old = key.substring(0, key.lastIndexOf('/'));
        if (RouteCustodyIdentity.lookup(path(w, old), old) == null)
          throw new IOException("Orphan worker payment receipt; restore matching native WAL");
      }
      // Extract the whole original pack into private WAL custody. No unproven remainder/tool is
      // exposed on IO failure.
      worker.pack().clear();
      worker.routePackReceipts.put(id + "/debit", r.getCompound("source").copy());
      worker.pack().markDirty();
    }

    @Override
    public void prove(NbtCompound r, String side) throws IOException {
      if (!receipt(r, side))
        throw new IOException("Worker/source/admission receipt absent; keep exact private payload");
      var saved = RouteEntityIO.persist(w, worker(r), hook);
      String key = id + (side.equals("source") ? "/debit" : "/credit");
      if (!saved
          .getCompound(RECEIPTS)
          .getCompound(key)
          .equals(side.equals("source") ? r.getCompound("source") : workerReturn(r)))
        throw new IOException("Saved worker native receipt is not proven");
      if (!side.equals("source") && output(r)) stores.prove(r, side);
    }

    @Override
    public NbtCompound admission(NbtCompound r, boolean returning) throws IOException {
      if (returning)
        throw new IOException(
            "Route refund requires explicit native plan; no guessed compensation");
      if (output(r) && r.contains("admission", 10) && stores.receipt(r, "admission"))
        return r.getCompound("admission").copy();
      return output(r) ? stores.admission(r) : r.getCompound("destination").copy();
    }

    @Override
    public void admit(NbtCompound r) throws IOException {
      if (!workerCredit(r)) {
        var worker = worker(r);
        if (!worker.pack().isEmpty())
          throw new IOException(
              "Worker received unrelated items during private custody; preserve both originals");
        var after = r.getCompound("payload").getCompound("after");
        var restored = decode(w, after);
        var saved = RouteEntityIO.admit(w, worker, hook, id, after, workerReturn(r));
        if (!saved.getCompound(RECEIPTS).getCompound(id + "/credit").equals(workerReturn(r)))
          throw new IOException("Detached worker return receipt missing");
        // All checked IO/proof hooks completed. Publish native returned items once, on this server
        // thread.
        for (int slot = 0; slot < restored.size(); slot++)
          worker.pack().setStack(slot, restored.getStack(slot).copy());
        worker.routePackReceipts.put(id + "/credit", workerReturn(r));
        worker.pack().markDirty();
      }
      if (output(r)) stores.admit(r);
    }
  }

  RouteNativeCustody(){this((name,after)->{});}
  RouteNativeCustody(CustodyJournal.IOHook hook){this.hook=java.util.Objects.requireNonNull(hook);}
}
