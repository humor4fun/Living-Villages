package com.humor4fun.livingvillages;

import com.google.gson.*;
import com.humor4fun.livingvillages.mixin.*;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.*;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.storage.*;

/** WAL + co-serialized native receipts. Actual carried inventories remain custody endpoints. */
public final class FactionCustody {
  static final String ATTACHMENT_ID = "living_villages:faction_custody";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ATTACHMENT_ID), NbtCompound.CODEC);
  private static final Map<ServerWorld, NbtCompound> roots = new WeakHashMap<>();
  private static final Set<ServerWorld> failed = Collections.newSetFromMap(new WeakHashMap<>());
  private static final ThreadLocal<Boolean> internal = ThreadLocal.withInitial(() -> false);

  static <T> T inside(Supplier<T> action) {
    boolean previous = internal.get();
    internal.set(true);
    try {
      return action.get();
    } finally {
      internal.set(previous);
    }
  }

  static Path path(ServerWorld w) {
    var id = w.getRegistryKey().getValue();
    return w.getServer()
        .getSavePath(WorldSavePath.ROOT)
        .resolve("living_villages/faction-custody")
        .resolve(id.getNamespace())
        .resolve(id.getPath() + ".nbt");
  }

  @FunctionalInterface
  interface IoFault {
    void at(String boundary, String key, String kind) throws IOException;
  }

  private static final Map<ServerWorld, IoFault> fixtureFaults = new WeakHashMap<>();

  private static void ioBoundary(ServerWorld world, String boundary, String key, String kind)
      throws IOException {
    var fault = fixtureFaults.get(world);
    if (fault != null) fault.at(boundary, key, kind);
  }

  /** Test-owned world fixture: real adapters still perform all non-injected native IO. */
  static AutoCloseable adapterFailureFixture(ServerWorld w, IoFault fault) throws IOException {
    var file = path(w);
    byte[] original = Files.exists(file) ? Files.readAllBytes(file) : null;
    var previous = roots.containsKey(w) ? roots.get(w).copy() : null;
    boolean wasFailed = failed.contains(w);
    if (fixtureFaults.containsKey(w)) throw new IllegalStateException("Nested faction IO fixture");
    fixtureFaults.put(w, fault);
    return () -> {
      fixtureFaults.remove(w);
      if (original == null) Files.deleteIfExists(file);
      else CustodyFile.write(file, original, CustodyFile.NONE);
      if (previous == null) roots.remove(w);
      else roots.put(w, previous);
      if (wasFailed) failed.add(w);
      else failed.remove(w);
    };
  }

  static byte[] encode(NbtCompound value) throws IOException {
    var bytes = new ByteArrayOutputStream();
    NbtIo.writeCompound(value, new DataOutputStream(bytes));
    if (bytes.size() > 16 * 1024 * 1024)
      throw new IOException("Custody WAL limit reached; preserve records");
    return bytes.toByteArray();
  }

  static NbtCompound decode(byte[] bytes) throws IOException {
    return NbtIo.readCompound(
        new DataInputStream(new ByteArrayInputStream(bytes)), NbtSizeTracker.of(16 * 1024 * 1024));
  }

  private static NbtCompound load(ServerWorld w) {
    if (failed.contains(w))
      throw new IllegalStateException(
          "Custody IO/receipt failure; repair storage and restart before resuming");
    if (roots.containsKey(w)) return roots.get(w);
    try {
      NbtCompound root;
      if (Files.exists(path(w))) root = decode(Files.readAllBytes(path(w)));
      else {
        root = new NbtCompound();
        root.putInt("version", 1);
        root.putString("system", "living_villages:faction_custody_v1");
        root.put("operations", new NbtList());
      }
      if (!root.contains("version", 3)
          || root.getInt("version") != 1
          || !(root.get("operations") instanceof NbtList ops)
          || (!ops.isEmpty() && ops.getHeldType() != 10))
        throw new IOException("Unsupported custody WAL");
      if (root.contains("system")
          && !root.getString("system").equals("living_villages:faction_custody_v1"))
        throw new IOException("Foreign custody namespace; preserve WAL");
      for (var entry : root.getList("operations", 10)) validate((NbtCompound) entry);
      roots.put(w, root);
      return root;
    } catch (IOException | RuntimeException ex) {
      failed.add(w);
      throw new IllegalStateException("Custody WAL unreadable; native data preserved", ex);
    }
  }

  private static void commit(ServerWorld w, NbtCompound next) throws IOException {
    next.putString("system", "living_villages:faction_custody_v1");
    CustodyFile.write(path(w), encode(next), CustodyFile.NONE);
    roots.put(w, next); // publish only after checked file + directory force/readback
  }

  static void validate(NbtCompound r) throws IOException {
    if (!r.containsUuid("id")
        || !r.containsUuid("actor")
        || !r.contains("actions", 9)
        || !r.contains("next", 3)
        || !r.contains("baseline", 1)
        || r.getList("actions", 10).size() < 2
        || r.getList("actions", 10).size() > 3
        || r.getInt("next") < 0
        || r.getInt("next") > r.getList("actions", 10).size())
      throw new IOException("Invalid native custody record");
    String first = r.getList("actions", 10).getCompound(0).getString("kind");
    if (!Set.of("pack", "inventory").contains(first))
      throw new IOException("Custody source must be a physical native inventory");
    for (var e : r.getList("actions", 10)) {
      var a = (NbtCompound) e;
      if (!Set.of("pack", "inventory", "credit", "surface", "route").contains(a.getString("kind")))
        throw new IOException("Unsupported native custody action");
      String kind = a.getString("kind");
      if (kind.equals("pack")
          && (!a.containsUuid("worker")
              || !a.contains("before", 10)
              || !a.contains("after", 10)
              || !a.contains("pos", 4))) throw new IOException("Invalid native pack record");
      if (kind.equals("inventory")
          && (!a.contains("pos", 4)
              || !a.contains("slot", 3)
              || a.getInt("slot") < 0
              || a.getInt("slot") >= 54
              || !a.contains("block", 8)
              || !a.contains("before", 10)
              || !a.contains("after", 10))) throw new IOException("Invalid native store record");
      if (Set.of("credit", "route").contains(kind))
        try {
          UUID.fromString(a.getString("town"));
        } catch (RuntimeException ex) {
          throw new IOException("Invalid saved town identity", ex);
        }
      if (kind.equals("credit")
          && (!a.contains("count", 3)
              || a.getInt("count") <= 0
              || a.getInt("count") > 65536
              || Identifier.tryParse(a.getString("resource")) == null))
        throw new IOException("Invalid native funding bill");
      if (kind.equals("surface") && (!a.contains("pos", 4) || !a.contains("before", 8)))
        throw new IOException("Invalid road surface receipt");
      if (kind.equals("route") && !a.contains("pos", 4))
        throw new IOException("Invalid road cursor receipt");
    }
  }

  private static NbtList operations(ServerWorld w) {
    return load(w).getList("operations", 10);
  }

  public static NbtCompound prune(ServerWorld w, NbtCompound receipts) {
    if (!roots.containsKey(w) || failed.contains(w)) return receipts;
    var active = new HashSet<String>();
    for (var e : roots.get(w).getList("operations", 10))
      active.add(((NbtCompound) e).getUuid("id").toString());
    var result = receipts.copy();
    for (var key : receipts.getKeys())
      if (key.matches("[0-9a-f-]{36}/[0-2]")
          && receipts.contains(key, 1)
          && receipts.getBoolean(key)
          && !active.contains(key.split("/")[0])) result.remove(key);
    return result;
  }

  static boolean pending(ServerWorld w, UUID worker) {
    return operations(w).stream()
        .map(e -> (NbtCompound) e)
        .anyMatch(r -> r.getUuid("actor").equals(worker));
  }

  /** Pure boundary query: native reads must never throw or hide their real ItemStacks. */
  public static boolean busy(WorkerEntity worker) {
    if (ClearingToolIssue.busy(worker)) return true;
    if (!(worker.getWorld() instanceof ServerWorld w)) return false;
    var root = roots.get(w);
    if (root == null) return failed.contains(w);
    for (var e : root.getList("operations", 10))
      if (((NbtCompound) e).getUuid("actor").equals(worker.getUuid())) return true;
    return false;
  }

  public static void requireIdle(WorkerEntity worker) {
    if (busy(worker))
      throw new IllegalArgumentException(
          "This worker's faction custody is paused; repair storage/restart before changing its"
              + " duty");
  }

  static boolean changed(NbtCompound action, int slot, RegistryWrapper.WrapperLookup lookup) {
    var before = DefaultedList.ofSize(18, ItemStack.EMPTY);
    var after = DefaultedList.ofSize(18, ItemStack.EMPTY);
    Inventories.readNbt(action.getCompound("before"), before, lookup);
    Inventories.readNbt(action.getCompound("after"), after, lookup);
    var beforeRoundTrip = new NbtCompound();
    var afterRoundTrip = new NbtCompound();
    Inventories.writeNbt(beforeRoundTrip, before, lookup);
    Inventories.writeNbt(afterRoundTrip, after, lookup);
    if (!beforeRoundTrip.equals(action.getCompound("before"))
        || !afterRoundTrip.equals(action.getCompound("after")))
      throw new IllegalStateException("Unsupported native private delta; preserve exact WAL");
    return FactionSlotPolicy.changed(before, after, slot, ItemStack::areEqual);
  }

  private static boolean reservedPackAction(
      NbtCompound action, int slot, RegistryWrapper.WrapperLookup lookup) {
    try {
      return changed(action, slot, lookup);
    } catch (RuntimeException unsupported) {
      return true;
    } // Safe refusal at the operation boundary, never from an inventory read.
  }

  public static boolean reserved(Inventory inventory, int slot) {
    if (inventory instanceof net.minecraft.entity.vehicle.ChestMinecartEntity cart
        && !RancherService.privateAccess() && RancherService.locked(cart)) return true;
    if (slot < 0 || slot >= inventory.size()) return false;
    if (inventory instanceof DoubleInventory) {
      var pair = (CustodyDoubleInventoryAccess) inventory;
      var first = pair.livingVillages$custodyFirst();
      return slot < first.size()
          ? reserved(first, slot)
          : reserved(pair.livingVillages$custodySecond(), slot - first.size());
    }
    if(ClearingRecovery.reserved(inventory,slot))return true;
    if(internal.get())return false;
    WorkerEntity worker = inventory instanceof FactionPackInventory pack ? pack.owner() : null;
    if (worker != null && ClearingToolIssue.reserved(worker, slot)) return true;
    ServerWorld world =
        worker != null && worker.getWorld() instanceof ServerWorld workerWorld
            ? workerWorld
            : inventory instanceof BlockEntity b && b.getWorld() instanceof ServerWorld blockWorld
                ? blockWorld
                : null;
    if (world == null || !roots.containsKey(world)) return false;
    for (var e : roots.get(world).getList("operations", 10))
      for (var entry : ((NbtCompound) e).getList("actions", 10)) {
        var a = (NbtCompound) entry;
        if (worker != null
            && a.getString("kind").equals("pack")
            && a.getUuid("worker").equals(worker.getUuid())
            && reservedPackAction(a, slot, world.getRegistryManager())) return true;
        if (inventory instanceof BlockEntity block
            && a.getString("kind").equals("inventory")
            && a.getLong("pos") == block.getPos().asLong()
            && a.getInt("slot") == slot) return true;
      }
    return false;
  }

  public static boolean removalPending(net.minecraft.world.World world, BlockPos at) {
    if(world instanceof ServerWorld clearingWorld&&!ClearingRecovery.mayChange(clearingWorld,at))return true;
    return factionRemovalPending(world,at);
  }
  public static boolean removalPending(net.minecraft.world.chunk.WorldChunk chunk,BlockPos at) {
    return !ClearingRecovery.mayChange(chunk,at)||factionRemovalPending(chunk.getWorld(),at);
  }
  private static boolean factionRemovalPending(net.minecraft.world.World world,BlockPos at) {
    if (internal.get() || !(world instanceof ServerWorld w) || !roots.containsKey(w)) return false;
    for (var e : roots.get(w).getList("operations", 10))
      for (var entry : ((NbtCompound) e).getList("actions", 10)) {
        var a = (NbtCompound) entry;
        if (Set.of("inventory", "surface").contains(a.getString("kind"))
            && a.getLong("pos") == at.asLong()) return true;
      }
    return false;
  }

  static void initialize() {
    ServerWorldEvents.LOAD.register(
        (server, w) -> {
          try {
            load(w);
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.error("Custody recovery blocked", ex);
          }
        });
    ServerTickEvents.START_WORLD_TICK.register(
        w -> {
          if (failed.contains(w)) return;
          try {
            var ids = operations(w).stream().map(e -> ((NbtCompound) e).getUuid("id")).toList();
            for (var id : ids) resume(w, id, true);
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.error("Custody recovery paused; WAL retained", ex);
          }
        });
  }

  static NbtCompound inventoryNbt(Inventory inventory, RegistryWrapper.WrapperLookup lookup) {
    var items = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
    for (int i = 0; i < items.size(); i++) items.set(i, inventory.getStack(i).copy());
    var out = new NbtCompound();
    Inventories.writeNbt(out, items, lookup);
    return out;
  }

  static void restore(Inventory inventory, NbtCompound data, RegistryWrapper.WrapperLookup lookup) {
    var items = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
    Inventories.readNbt(data, items, lookup);
    var roundTrip = new NbtCompound();
    Inventories.writeNbt(roundTrip, items, lookup);
    if (!roundTrip.equals(data))
      throw new IllegalStateException(
          "Native payload cannot round-trip exactly; restore original components/mods, preserve"
              + " WAL");
    for (int i = 0; i < items.size(); i++) inventory.setStack(i, items.get(i));
    inventory.markDirty();
  }

  static NbtCompound packAction(ServerWorld w, WorkerEntity worker, Inventory after) {
    var a = new NbtCompound();
    a.putString("kind", "pack");
    a.putUuid("worker", worker.getUuid());
    a.putLong("pos", worker.getBlockPos().asLong());
    a.put("before", inventoryNbt(worker.pack(), w.getRegistryManager()));
    a.put("after", inventoryNbt(after, w.getRegistryManager()));
    return a;
  }

  static SimpleInventory copy(ServerWorld w, Inventory inv) {
    var out = new SimpleInventory(inv.size());
    restore(out, inventoryNbt(inv, w.getRegistryManager()), w.getRegistryManager());
    return out;
  }

  record Slot(Inventory inventory, int index, BlockPos pos) {}

  static Slot slot(ServerWorld w, BlockPos at, Inventory combined, int index) {
    if (combined instanceof DoubleInventory) {
      var doubleInventory = (CustodyDoubleInventoryAccess) combined;
      var first = doubleInventory.livingVillages$custodyFirst();
      var part = index < first.size() ? first : doubleInventory.livingVillages$custodySecond();
      int physical = index < first.size() ? index : index - first.size();
      if (!(part instanceof BlockEntity block))
        throw new IllegalArgumentException("Unsupported double chest half");
      return new Slot(part, physical, block.getPos());
    }
    if (!(combined instanceof BlockEntity block))
      throw new IllegalArgumentException(
          "Custody requires a native chest/barrel or physical worker pack");
    return new Slot(combined, index, block.getPos());
  }

  static NbtCompound inventoryAction(ServerWorld w, Slot slot, ItemStack after) {
    var a = new NbtCompound();
    a.putString("kind", "inventory");
    a.putLong("pos", slot.pos().asLong());
    a.putInt("slot", slot.index());
    a.putString(
        "block",
        net.minecraft.registry.Registries.BLOCK
            .getId(w.getBlockState(slot.pos()).getBlock())
            .toString());
    a.put("before", stackNbt(slot.inventory().getStack(slot.index()), w.getRegistryManager()));
    a.put("after", stackNbt(after, w.getRegistryManager()));
    return a;
  }

  static NbtCompound stackNbt(ItemStack stack, RegistryWrapper.WrapperLookup lookup) {
    var inv = new SimpleInventory(1);
    inv.setStack(0, stack.copy());
    return inventoryNbt(inv, lookup);
  }

  static ItemStack stack(NbtCompound a, String key, RegistryWrapper.WrapperLookup lookup) {
    var inv = new SimpleInventory(1);
    restore(inv, a.getCompound(key), lookup);
    return inv.getStack(0);
  }

  static void transfer(
      ServerWorld w,
      WorkerEntity worker,
      Inventory from,
      BlockPos fromPos,
      Inventory to,
      BlockPos toPos,
      int index,
      boolean loadCargo) {
    if (pending(w, worker.getUuid()))
      throw new IllegalArgumentException("Finish saved native custody first");
    if (reserved(from, index))
      throw new IllegalArgumentException(
          "Source slot has pending faction custody; other slots remain usable");
    var item = from.getStack(index).copy();
    if (item.isEmpty()) throw new IllegalArgumentException("Source empty");
    int output = -1;
    for (int i = 0; i < to.size(); i++)
      if (!reserved(to, i) && to.getStack(i).isEmpty() && item.getCount() <= to.getMaxCount(item)) {
        output = i;
        break;
      }
    if (output < 0)
      throw new IllegalArgumentException(
          "Destination needs one empty native slot for this whole stack");
    var actions = new NbtList();
    if (from == worker.pack()) {
      var after = copy(w, from);
      after.setStack(index, ItemStack.EMPTY);
      actions.add(packAction(w, worker, after));
    } else actions.add(inventoryAction(w, slot(w, fromPos, from, index), ItemStack.EMPTY));
    if (to == worker.pack()) {
      var after = copy(w, to);
      after.setStack(output, item);
      var a = packAction(w, worker, after);
      if (loadCargo) {
        var work = worker.work.copy();
        work.putBoolean("cargoLoaded", true);
        work.putInt("routeCursor", 0);
        a.put("workAfter", work);
      }
      actions.add(a);
    } else actions.add(inventoryAction(w, slot(w, toPos, to, output), item));
    begin(w, worker, actions);
  }

  static void funding(
      ServerWorld w, JsonObject town, WorkerEntity worker, int slot, int count, String resource) {
    var after = copy(w, worker.pack());
    after.getStack(slot).decrement(count);
    var actions = new NbtList();
    actions.add(packAction(w, worker, after));
    var a = new NbtCompound();
    a.putString("kind", "credit");
    a.putString("town", town.get("id").getAsString());
    a.putString("resource", resource);
    a.putInt("count", count);
    actions.add(a);
    begin(w, worker, actions);
  }

  static void road(
      ServerWorld w, JsonObject town, WorkerEntity worker, BlockPos next, ItemStack tool) {
    var after = copy(w, worker.pack());
    NativeInventories.take(after, Items.COBBLESTONE, 1);
    for (int i = 0; i < worker.pack().size(); i++)
      if (worker.pack().getStack(i) == tool) {
        var replacement = after.getStack(i);
        replacement.setDamage(replacement.getDamage() + 1);
        if (replacement.getDamage() >= replacement.getMaxDamage())
          after.setStack(i, ItemStack.EMPTY);
        break;
      }
    var actions = new NbtList();
    actions.add(packAction(w, worker, after));
    var surface = new NbtCompound();
    surface.putString("kind", "surface");
    surface.putLong("pos", next.down().asLong());
    surface.putString("before", NativeCatalog.encode(w.getBlockState(next.down())));
    actions.add(surface);
    var route = new NbtCompound();
    route.putString("kind", "route");
    route.putString("town", town.get("id").getAsString());
    route.putLong("pos", next.asLong());
    actions.add(route);
    begin(w, worker, actions);
  }

  private static void begin(ServerWorld w, WorkerEntity worker, NbtList actions) {
    if (PantryCustody.busy(w,worker))throw new IllegalArgumentException("Worker pack has pending native pantry custody; finish recovery first");
    if (!RouteNativeCustody.packAvailable(worker))
      throw new IllegalArgumentException("Worker pack is privately held by route recovery; finish it first");
    load(w);
    var r = new NbtCompound();
    r.putUuid("id", UUID.randomUUID());
    r.putUuid("actor", worker.getUuid());
    r.putInt("next", 0);
    r.putBoolean("baseline", false);
    r.put("actions", actions);
    var root = load(w).copy();
    root.getList("operations", 10).add(r);
    try {
      validate(r);
      commit(w, root); // Retain exact native input even if the initial baseline flush fails.
      var source = actions.getCompound(0);
      resolve(w, source, r.getUuid("id") + "/0", false).flush();
      if (!baselineSaved(w, source))
        throw new IOException("Source preimage not durable; preserve WAL and native inputs");
      var ready = load(w).copy();
      for (var entry : ready.getList("operations", 10))
        if (((NbtCompound) entry).getUuid("id").equals(r.getUuid("id")))
          ((NbtCompound) entry).putBoolean("baseline", true);
      commit(
          w,
          ready); // Only a checked durable original owner permits cancellation of an unsaved debit.
      resume(w, r.getUuid("id"), false);
    } catch (IOException | RuntimeException ex) {
      failed.add(w);
      throw new IllegalStateException(
          "Custody commit failed; WAL and native receipts retained; repair/restart", ex);
    }
  }

  private static void resume(ServerWorld w, UUID id, boolean restart) {
    NbtCompound record = null;
    for (var e : operations(w))
      if (((NbtCompound) e).getUuid("id").equals(id)) record = (NbtCompound) e;
    if (record == null) return;
    var steps = new ArrayList<CustodySteps.Endpoint>();
    int index = 0;
    try {
      var source = record.getList("actions", 10).getCompound(0);
      if (!record.getBoolean("baseline")) {
        if (!baselineSaved(w, source))
          throw new IOException(
              "Initial source save ambiguous; exact WAL preimage retained for inspection");
        var cancelled = load(w).copy();
        var entries = cancelled.getList("operations", 10);
        for (int i = 0; i < entries.size(); i++)
          if (entries.getCompound(i).getUuid("id").equals(id)) {
            entries.remove(i);
            break;
          }
        commit(w, cancelled);
        return; // No native mutation was permitted before the baseline WAL commit.
      }
      for (var e : record.getList("actions", 10))
        steps.add(resolve(w, (NbtCompound) e, id + "/" + index++, restart));
      if (restart
          && record.getInt("next") == 0
          && !steps.get(0).saved()
          && !baselineSaved(w, source))
        throw new IOException(
            "Unconfirmed debit and changed original; preserve exact native WAL payload");
      CustodySteps.run(
          record.getInt("next"),
          restart,
          steps,
          new CustodySteps.Journal() {
            public void advance(int next) throws IOException {
              update(next, false);
            }

            public void retire() throws IOException {
              update(0, true);
            }

            private void update(int next, boolean remove) throws IOException {
              var root = load(w).copy();
              var list = root.getList("operations", 10);
              for (int i = 0; i < list.size(); i++)
                if (list.getCompound(i).getUuid("id").equals(id)) {
                  if (remove) list.remove(i);
                  else list.getCompound(i).putInt("next", next);
                  break;
                }
              commit(w, root);
            }
          });
    } catch (Unloaded ex) {
      /* Wait for the same physical endpoints; no lease replacement or instant cargo. */
    } catch (IOException | RuntimeException ex) {
      failed.add(w);
      throw new IllegalStateException(
          "Custody receipt/IO failure; retained journal requires repair/restart", ex);
    }
  }

  private static StorageIoWorker chunkIo(ServerWorld w) throws IOException {
    var rawWorker = w.getChunkManager().getChunkIoWorker();
    if (!(rawWorker instanceof StorageIoWorker worker))
      throw new IOException("Unsupported native chunk IO worker");
    return worker;
  }

  private static NbtCompound savedEntity(ServerWorld w, WorkerEntity person) throws IOException {
    var root =
        entityStorage(w)
            .read(person.getChunkPos())
            .join()
            .orElseThrow(() -> new IOException("Native entity chunk missing"));
    for (var e : root.getList("Entities", 10)) {
      var n = (NbtCompound) e;
      if (n.containsUuid("UUID") && n.getUuid("UUID").equals(person.getUuid())) return n;
    }
    throw new IOException("Native worker save missing; retain WAL");
  }

  private static boolean baselineSaved(ServerWorld w, NbtCompound source) throws IOException {
    if (source.getString("kind").equals("pack")) {
      var entity = w.getEntity(source.getUuid("worker"));
      if (!(entity instanceof WorkerEntity person)) throw new Unloaded();
      var actual = new SimpleInventory(18);
      restore(
          actual,
          savedEntity(w, person).getCompound("living_villages:pack"),
          w.getRegistryManager());
      var expected = new SimpleInventory(18);
      restore(expected, source.getCompound("before"), w.getRegistryManager());
      for (int slot = 0; slot < 18; slot++)
        if (changed(source, slot, w.getRegistryManager())
            && !ItemStack.areEqual(actual.getStack(slot), expected.getStack(slot))) return false;
      return true;
    }
    var at = BlockPos.fromLong(source.getLong("pos"));
    if (!w.isChunkLoaded(at)) throw new Unloaded();
    var block = w.getBlockEntity(at);
    if (!(block instanceof Inventory inventory))
      throw new IOException("Original source container missing");
    var root =
        chunkIo(w)
            .readChunkData(new ChunkPos(at))
            .join()
            .orElseThrow(() -> new IOException("Native source chunk missing"));
    for (var e : root.getList("block_entities", 10)) {
      var n = (NbtCompound) e;
      if (n.getInt("x") != at.getX() || n.getInt("y") != at.getY() || n.getInt("z") != at.getZ())
        continue;
      if (!n.getString("id")
          .equals(
              net.minecraft.registry.Registries.BLOCK_ENTITY_TYPE
                  .getId(block.getType())
                  .toString())) return false;
      var items = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
      Inventories.readNbt(n, items, w.getRegistryManager());
      return stackNbt(items.get(source.getInt("slot")), w.getRegistryManager())
          .equals(source.getCompound("before"));
    }
    throw new IOException("Native source container not saved; preserve WAL preimage");
  }

  private static class Unloaded extends RuntimeException {}

  private static JsonObject town(ServerWorld w, NbtCompound action) {
    for (var t : SettlementState.get(w).towns)
      if (t.getAsJsonObject().get("id").getAsString().equals(action.getString("town")))
        return t.getAsJsonObject();
    throw new Unloaded();
  }

  private static boolean townReceipt(JsonObject t, String key) {
    String field =
        t.has("factionCustodyReceipts") && t.getAsJsonObject("factionCustodyReceipts").has(key)
            ? "factionCustodyReceipts"
            : "custodyReceipts";
    if (!t.has(field) || !t.getAsJsonObject(field).has(key)) return false;
    var value = t.getAsJsonObject(field).get(key);
    if (!value.isJsonPrimitive()
        || !value.getAsJsonPrimitive().isBoolean()
        || !value.getAsBoolean())
      throw new IllegalStateException("Unsupported native town receipt; preserve WAL");
    return true;
  }

  private static void townReceiptWrite(ServerWorld w, JsonObject t, String key) {
    if (!t.has("factionCustodyReceipts")) t.add("factionCustodyReceipts", new JsonObject());
    var active = new HashSet<String>();
    for (var e : operations(w)) active.add(((NbtCompound) e).getUuid("id").toString());
    t.getAsJsonObject("factionCustodyReceipts")
        .entrySet()
        .removeIf(
            e ->
                e.getKey().matches("[0-9a-f-]{36}/[0-2]")
                    && e.getValue().isJsonPrimitive()
                    && e.getValue().getAsJsonPrimitive().isBoolean()
                    && e.getValue().getAsBoolean()
                    && !active.contains(e.getKey().split("/")[0]));
    t.getAsJsonObject("factionCustodyReceipts").addProperty(key, true);
  }

  static boolean entityReceipt(NbtCompound entity, String key) {
    var current = entity.getCompound("living_villages:faction_custody");
    if (current.contains(key)) return receipt(current, key);
    return receipt(
        entity.getCompound("living_villages:custody"),
        key); // Caller has already validated this faction WAL/UUID.
  }

  private static boolean receipt(NbtCompound receipts, String key) {
    if (!receipts.contains(key)) return false;
    if (!receipts.contains(key, 1) || !receipts.getBoolean(key))
      throw new IllegalStateException("Unsupported native custody receipt; preserve WAL");
    return true;
  }

  private static boolean chunkReceipt(ServerWorld w, BlockPos pos, String key) {
    var data = ((AttachmentTarget) w.getWorldChunk(pos)).getAttached(RECEIPTS);
    return data != null && receipt(data, key);
  }

  private static void chunkReceiptWrite(ServerWorld w, BlockPos pos, String key) {
    var chunk = (AttachmentTarget) w.getWorldChunk(pos);
    var old = chunk.getAttached(RECEIPTS);
    var next = old == null ? new NbtCompound() : prune(w, old);
    next.putBoolean(key, true);
    chunk.setAttached(RECEIPTS, next);
  }

  private static ChunkPosKeyedStorage entityStorage(ServerWorld w) {
    var manager = ((CustodyWorldAccess) w).livingVillages$custodyEntities();
    var data = ((CustodyEntityAccess) manager).livingVillages$custodyData();
    if (!(data instanceof EntityChunkDataAccess))
      throw new IllegalStateException("Unsupported native entity storage");
    return ((CustodyStorageAccess) data).livingVillages$custodyStorage();
  }

  private static CustodySteps.Endpoint resolve(
      ServerWorld w, NbtCompound action, String key, boolean restarting) {
    String kind = action.getString("kind");
    WorkerEntity worker = null;
    BlockPos pos = BlockPos.fromLong(action.getLong("pos"));
    JsonObject town = null;
    if (kind.equals("pack")) {
      Entity e = w.getEntity(action.getUuid("worker"));
      if (!(e instanceof WorkerEntity current)) throw new Unloaded();
      worker = current;
      pos = worker.getBlockPos();
    } else if (kind.equals("credit") || kind.equals("route")) town = town(w, action);
    else if (!w.isChunkLoaded(pos)) throw new Unloaded();
    final var person = worker;
    final var at = pos;
    final var settlement = town;
    return new CustodySteps.Endpoint() {
      public boolean applied() {
        return inside(
            () -> {
              if (kind.equals("pack"))
                return receipt(person.custodyReceipts, key)
                    || receipt(person.legacyFactionReceipts, key);
              if (settlement != null) return townReceipt(settlement, key);
              return chunkReceipt(w, at, key);
            });
      }

      public boolean saved() throws IOException {
        ioBoundary(w, "before-proof-read", key, kind);
        try {
          if (kind.equals("pack")) {
            var root =
                entityStorage(w)
                    .read(person.getChunkPos())
                    .join()
                    .orElseThrow(() -> new IOException("Native entity chunk missing"));
            for (var e : root.getList("Entities", 10)) {
              var n = (NbtCompound) e;
              if (n.containsUuid("UUID") && n.getUuid("UUID").equals(person.getUuid())) {
                if (n.contains("living_villages:faction_custody")
                    && !n.contains("living_villages:faction_custody", 10))
                  throw new IOException("Unsupported native worker receipt; preserve WAL");
                return entityReceipt(n, key);
              }
            }
            throw new IOException("Native worker save missing; retain exact WAL payload");
          }
          if (settlement != null) {
            var file = w.getServer().getSavePath(WorldSavePath.ROOT);
            // Persistent state is dimension-local; getSavePath(ROOT) alone is insufficient.
            var dimension =
                net.minecraft.world.dimension.DimensionType.getSaveDirectory(
                    w.getRegistryKey(), file);
            var saved =
                NbtIo.readCompressed(
                        dimension.resolve("data/living_villages.dat"),
                        NbtSizeTracker.ofUnlimitedBytes())
                    .getCompound("data");
            var text =
                saved.contains("townsData")
                    ? new String(
                        saved.getByteArray("townsData"), java.nio.charset.StandardCharsets.UTF_8)
                    : saved.getString("towns");
            var towns = JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("towns");
            for (var t : towns)
              if (t.getAsJsonObject().get("id").getAsString().equals(action.getString("town")))
                return townReceipt(t.getAsJsonObject(), key);
            throw new IOException("Saved native town missing");
          }
          var root =
              chunkIo(w)
                  .readChunkData(new ChunkPos(at))
                  .join()
                  .orElseThrow(() -> new IOException("Native inventory chunk missing"));
          var attachments = root.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY);
          if (attachments.contains(ATTACHMENT_ID) && !attachments.contains(ATTACHMENT_ID, 10))
            throw new IOException("Unsupported native chunk receipts; preserve WAL");
          return receipt(attachments.getCompound(ATTACHMENT_ID), key);
        } catch (java.util.concurrent.CompletionException ex) {
          throw new IOException("Native receipt read failed", ex);
        }
      }

      public void apply() {
        inside(
            () -> {
              if (kind.equals("pack")) {
                var before = new SimpleInventory(18);
                restore(before, action.getCompound("before"), w.getRegistryManager());
                var after = new SimpleInventory(18);
                restore(after, action.getCompound("after"), w.getRegistryManager());
                for (int slot = 0; slot < 18; slot++)
                  if (changed(action, slot, w.getRegistryManager())) {
                    if (!ItemStack.areEqual(person.pack().getStack(slot), before.getStack(slot)))
                      throw new IllegalStateException(
                          "Changed reserved carried slot; preserve WAL");
                  }
                for (int slot = 0; slot < 18; slot++)
                  if (changed(action, slot, w.getRegistryManager()))
                    person.pack().setStack(slot, after.getStack(slot).copy());
                if (action.contains("workAfter", 10)) {
                  var work = action.getCompound("workAfter");
                  if (work.contains("cargoLoaded"))
                    person.work.putBoolean("cargoLoaded", work.getBoolean("cargoLoaded"));
                  if (work.contains("routeCursor"))
                    person.work.putInt("routeCursor", work.getInt("routeCursor"));
                }
                person.custodyReceipts.putBoolean(key, true);
              } else if (kind.equals("inventory")) {
                if (!(w.getBlockEntity(at) instanceof Inventory inv)
                    || !net.minecraft.registry.Registries.BLOCK
                        .getId(w.getBlockState(at).getBlock())
                        .toString()
                        .equals(action.getString("block")))
                  throw new IllegalStateException("Restore original native store; WAL retained");
                int slot = action.getInt("slot");
                if (!ItemStack.areEqual(
                    inv.getStack(slot), stack(action, "before", w.getRegistryManager())))
                  throw new IllegalStateException("Changed native slot; preserve WAL");
                inv.setStack(slot, stack(action, "after", w.getRegistryManager()));
                inv.markDirty();
                chunkReceiptWrite(w, at, key);
              } else if (kind.equals("credit")) {
                String resource = action.getString("resource");
                settlement
                    .getAsJsonObject("credit")
                    .addProperty(
                        resource,
                        SettlementRuntime.credit(settlement, resource) + action.getInt("count"));
                townReceiptWrite(w, settlement, key);
              } else if (kind.equals("surface")) {
                if (restarting)
                  throw new IllegalStateException(
                      "Unconfirmed road surface after restart; inspect WAL/native tile before"
                          + " restitution, never replay material");
                if (!NativeCatalog.encode(w.getBlockState(at)).equals(action.getString("before"))
                    || w.getBlockEntity(at) != null)
                  throw new IllegalStateException("Changed road tile; WAL retained");
                w.setBlockState(at, Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL);
                chunkReceiptWrite(w, at, key);
              } else {
                var route = settlement.getAsJsonObject("route");
                route.getAsJsonArray("points").add(action.getLong("pos"));
                route.addProperty("cursor", action.getLong("pos"));
                townReceiptWrite(w, settlement, key);
              }
              return null;
            });
      }

      public void flush() throws IOException {
        ioBoundary(w, "before-flush", key, kind);
        if (kind.equals("pack")) {
          inside(
              () -> {
                ((CustodyWorldAccess) w).livingVillages$custodyEntities().flush();
                return null;
              });
          entityStorage(w).completeAll(true).join();
        } else if (settlement != null) {
          var file =
              net.minecraft.world.dimension.DimensionType.getSaveDirectory(
                      w.getRegistryKey(), w.getServer().getSavePath(WorldSavePath.ROOT))
                  .resolve("data/living_villages.dat");
          var state = SettlementState.get(w);
          state.markDirty();
          state.saveChecked(file.toFile(), w.getRegistryManager());
          try (var channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.force(true);
          }
          try (var directory = FileChannel.open(file.getParent(), StandardOpenOption.READ)) {
            directory.force(true);
          }
        } else {
          inside(
              () -> {
                w.getChunkManager().save(true);
                return null;
              });
          chunkIo(w).completeAll(true).join();
        }
        ioBoundary(w, "after-flush", key, kind);
      }
    };
  }

  private FactionCustody() {}
}
