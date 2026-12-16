package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.nbt.scanner.NbtCollector;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;

/**
 * V2: WAL owns the native payload; entities are private, replaceable location projections.
 * Inventory mutation + receipt share ONE chunk NBT record. Entity saves are never commit evidence.
 */
final class DurablePumpPackets {
  static final String ATTACHMENT_ID = "living_villages:packet_receipts";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ATTACHMENT_ID), NbtCompound.CODEC);

  enum Decision {
    SOURCE_OWNS,
    PACKET_OWNS,
    OUTPUT_OWNS
  }

  static Decision resolve(String phase, boolean applied) {
    if (!phase.equals("extract") && !phase.equals("arrival"))
      throw new IllegalStateException("Unknown handoff phase");
    return phase.equals("extract")
        ? (applied ? Decision.PACKET_OWNS : Decision.SOURCE_OWNS)
        : (applied ? Decision.OUTPUT_OWNS : Decision.PACKET_OWNS);
  }

  static void initialize() {
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.LOAD.register(
        (server, w) -> {
          try {
            PacketJournal.load(w);
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.error(
                "Packet WAL unavailable; repair storage before transport", ex);
          }
        });
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register(
        (w, chunk) -> {
          try {
            PacketJournal.load(w);
            var active = new HashSet<String>();
            for (var e : SettlementState.get(w).pumpPackets) {
              var r = PumpPackets.requireRecord(w, e);
              if (v2(r)) active.add(r.getUuid("packet").toString());
            }
            var target = (AttachmentTarget) chunk;
            var old = target.getAttached(RECEIPTS);
            if (old == null) return;
            var next = old.copy();
            for (var key : old.getKeys()) if (!active.contains(key.split("/")[0])) next.remove(key);
            if (!next.equals(old)) target.setAttached(RECEIPTS, next);
          } catch (RuntimeException ex) {
            LivingVillages.LOGGER.warn("Packet receipt cleanup paused; metadata preserved", ex);
          }
        });
  }

  record Slot(Inventory inventory, int index, BlockPos pos) {}

  static List<Slot> slots(ServerWorld w, BlockPos pos) {
    var all = NativeInventories.at(w, pos);
    if (all == null) throw new IllegalStateException("Load/restore original store");
    var parts = new ArrayList<BlockPos>();
    parts.add(pos);
    if (all instanceof DoubleInventory doubleInventory) {
      for (var d : Direction.Type.HORIZONTAL) {
        var at = pos.offset(d);
        if (w.getBlockEntity(at) instanceof Inventory part && doubleInventory.isPart(part))
          parts.add(at);
      }
    }
    var result = new ArrayList<Slot>();
    for (var at : parts) {
      if (!(w.getBlockEntity(at) instanceof Inventory part))
        throw new IllegalStateException("Unsupported native store");
      for (int i = 0; i < part.size(); i++) result.add(new Slot(part, i, at.toImmutable()));
    }
    if (result.size() != all.size())
      throw new IllegalStateException("Load both native chest halves");
    return result;
  }

  static Slot admission(ServerWorld w, BlockPos at, ItemStack item) {
    var slots = slots(w, at);
    for (boolean empty : new boolean[] {false, true})
      for (var slot : slots) {
        var inv = slot.inventory();
        var old = inv.getStack(slot.index());
        if (empty
            ? !old.isEmpty()
            : old.isEmpty() || !ItemStack.areItemsAndComponentsEqual(old, item)) continue;
        if (old.getCount() < Math.min(item.getMaxCount(), inv.getMaxCount(item))) return slot;
      }
    return null;
  }

  static String key(NbtCompound r, String phase) {
    return r.getUuid("packet") + "/" + phase;
  }

  static boolean receipt(ServerWorld w, BlockPos at, String key) {
    if (!w.isChunkLoaded(at))
      throw new IllegalStateException("Load receipt chunk at " + at.toShortString());
    var nbt = ((AttachmentTarget) w.getWorldChunk(at)).getAttached(RECEIPTS);
    return nbt != null && nbt.getBoolean(key);
  }

  static void receipt(ServerWorld w, BlockPos at, String key, boolean value) {
    var chunk = (AttachmentTarget) w.getWorldChunk(at);
    var old = chunk.getAttached(RECEIPTS);
    var next = old == null ? new NbtCompound() : old.copy();
    if (value) next.putBoolean(key, true);
    else next.remove(key);
    chunk.setAttached(RECEIPTS, next);
  }

  static boolean savedReceipt(ServerWorld w, BlockPos at, String key) {
    var collector = new NbtCollector();
    w.getChunkManager().getChunkIoWorker().scanChunk(new ChunkPos(at), collector).join();
    return collector.getRoot() instanceof NbtCompound root
        && root.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
            .getCompound(ATTACHMENT_ID)
            .getBoolean(key);
  }

  static void payload(ServerWorld w, NbtCompound r, ItemStack item) {
    var list = DefaultedList.ofSize(1, ItemStack.EMPTY);
    list.set(0, item.copy());
    var nbt = new NbtCompound();
    Inventories.writeNbt(nbt, list, w.getRegistryManager());
    r.put("payload", nbt);
  }

  static ItemStack payload(ServerWorld w, NbtCompound r) {
    var list = DefaultedList.ofSize(1, ItemStack.EMPTY);
    Inventories.readNbt(r.getCompound("payload"), list, w.getRegistryManager());
    if (list.get(0).getCount() != 1)
      throw new IllegalStateException("Invalid exact native WAL payload; preserve journal");
    return list.get(0);
  }

  static boolean v2(NbtCompound r) {
    return r.getInt("version") == 2;
  }

  static void require(NbtCompound r) {
    if (r.getInt("version") != 2
        || !r.containsUuid("packet")
        || !r.contains("source", 4)
        || !r.contains("destination", 4)
        || !r.contains("payload", 10)
        || !r.contains("progress", 3)
        || !r.contains("phase", 8)
        || !r.contains("status", 8)
        || (r.contains("returning") && !r.contains("returning", 1))
        || !r.getCompound("payload").contains("Items", 9)
        || r.getCompound("payload").getList("Items", 10).size() != 1
        || !Set.of("extract", "transit", "arrival").contains(r.getString("phase"))
        || (r.getString("phase").equals("arrival") && !r.contains("output", 4)))
      throw new IllegalStateException("Invalid native WAL record; preserve custody");
    var controller = BlockPos.fromLong(r.getLong("controller"));
    var destination = BlockPos.fromLong(r.getLong("destination"));
    var direction = Direction.byName(r.getString("direction"));
    int length = controller.getManhattanDistance(destination), progress = r.getInt("progress");
    var phase = r.getString("phase");
    if (direction == null
        || length < 1
        || length > 129
        || progress < 0
        || progress > length
        || !controller.offset(direction, length).equals(destination)
        || !controller.offset(direction, progress).equals(BlockPos.fromLong(r.getLong("location")))
        || !(phase.equals("transit") ? "" : phase).equals(r.getString("intent"))
        || (phase.equals("extract") && progress != 0))
      throw new IllegalStateException("Invalid native WAL route/intent; preserve saved record");
  }

  static void inject(
      ServerWorld w, BlockPos controller, Direction direction, BlockPos destination) {
    var state = SettlementState.get(w);
    Slot source = null;
    var sourcePos = controller.offset(direction.getOpposite());
    for (var slot : slots(w, sourcePos)) {
      var item = slot.inventory().getStack(slot.index());
      if (!item.isEmpty() && admission(w, destination, item) != null) {
        source = slot;
        break;
      }
    }
    if (source == null) throw new IllegalStateException("Source empty or output full");
    var p = new PumpPacketEntity(VillageEntities.PUMP_PACKET, w);
    p.controller = controller.toImmutable();
    p.destination = destination.toImmutable();
    p.direction = direction;
    p.journalVersion = 2;
    p.setPosition(Vec3d.ofCenter(controller));
    var r = new NbtCompound();
    r.putInt("version", 2);
    r.putUuid("packet", UUID.randomUUID());
    r.putUuid("carrier", p.getUuid());
    r.putLong("controller", controller.asLong());
    r.putLong("source", source.pos().asLong());
    r.putLong("destination", destination.asLong());
    r.putLong("location", controller.asLong());
    r.putString("direction", direction.getName());
    r.putString("phase", "extract");
    r.putString("intent", "extract");
    r.putInt("progress", 0);
    r.putString("status", "Waiting for durable source receipt; packet has not departed");
    payload(w, r, source.inventory().getStack(source.index()).copyWithCount(1));
    state.pumpPackets.add(r);
    PacketJournal.checkpoint(w); // native exact write-ahead snapshot, before any debit
    // Vanilla inventory mutation and attachment update run synchronously on the server thread.
    // Chunk serialization cannot interleave these operations. Receipt survives block destruction.
    p.item = source.inventory().removeStack(source.index(), 1);
    source.inventory().markDirty();
    receipt(w, source.pos(), key(r, "extract"), true);
    p.phase = "prepared";
    p.status = r.getString("status");
    if (!w.spawnEntity(p)) r.putString("status", "Native projection missing; WAL custody retained");
  }

  static PumpPacketEntity carrier(ServerWorld w, NbtCompound r) {
    PumpPackets.requireRecord(w, r); // Before UUID access, lease rotation or checkpoint.
    if (w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p && !p.isRemoved()) return p;
    var at = BlockPos.fromLong(r.getLong("location"));
    if (!w.isChunkLoaded(at)) return null;
    // Registry UUID is the lease. Rotate the projection lease before replacing it; a late-loaded
    // old entity cannot hand off an item. Stable packet UUID and native WAL payload do not change.
    var p = new PumpPacketEntity(VillageEntities.PUMP_PACKET, w);
    p.journalVersion = 2;
    r.putUuid("carrier", p.getUuid());
    PacketJournal.checkpoint(w);
    hydrate(w, r, p);
    if (!w.spawnEntity(p)) return null;
    return p;
  }

  static void hydrate(ServerWorld w, NbtCompound r, PumpPacketEntity p) {
    PumpPackets.requireRecord(w, r);
    p.controller = BlockPos.fromLong(r.getLong("controller"));
    p.destination = BlockPos.fromLong(r.getLong("destination"));
    p.direction = Direction.byName(r.getString("direction"));
    p.progress = r.getInt("progress");
    p.returning = r.getBoolean("returning");
    p.phase = r.getString("phase");
    p.status = r.getString("status");
    p.item = payload(w, r);
    p.setPosition(Vec3d.ofCenter(BlockPos.fromLong(r.getLong("location"))));
  }

  static void step(ServerWorld w, NbtCompound r, PumpPacketEntity p) {
    hydrate(w, r, p);
    if (!r.getString("phase").equals("transit")) return;
    if (!r.getString("intent").isEmpty())
      throw new IllegalStateException("Unrecognized prepared intent; preserve WAL custody");
    int length = p.controller.getManhattanDistance(p.destination);
    if (length < 1
        || length > 129
        || !p.controller.offset(p.direction, length).equals(p.destination)
        || p.progress < 0
        || p.progress > length) throw new IllegalStateException("Invalid pinned WAL route");
    PumpPackets.route(w, p);
    if (p.returning ? p.progress > 0 : p.progress < length) {
      p.progress += p.returning ? -1 : 1;
      p.setPosition(Vec3d.ofCenter(p.controller.offset(p.direction, p.progress)));
      r.putInt("progress", p.progress);
      r.putLong("location", p.getBlockPos().asLong());
      p.status = "Native packet " + p.progress + "/" + length;
      r.putString("status", p.status);
      return;
    }
    var output =
        admission(
            w,
            p.returning ? p.controller.offset(p.direction.getOpposite()) : p.destination,
            p.item);
    if (output == null)
      throw new IllegalStateException("Output full; exact native custody waits at end port");
    r.putString("phase", "arrival");
    r.putString("intent", "arrival");
    r.putLong("output", output.pos().asLong());
    r.putString("status", "Waiting for durable admission receipt");
    PacketJournal.checkpoint(w);
    var old = output.inventory().getStack(output.index());
    var after = old.isEmpty() ? p.item.copy() : old.copy();
    if (!old.isEmpty()) after.increment(1);
    output.inventory().setStack(output.index(), after);
    output.inventory().markDirty();
    receipt(w, output.pos(), key(r, "arrival"), true);
    // Payload snapshot remains in the WAL until the destination's own chunk receipt is durable.
    p.item = ItemStack.EMPTY;
    p.phase = "arrival";
    p.status = r.getString("status");
  }

  static boolean flush(ServerWorld w) {
    var state = SettlementState.get(w);
    var pending = new ArrayList<NbtCompound>();
    boolean transit = false;
    for (var e : state.pumpPackets) {
      var r = PumpPackets.requireRecord(w, e);
      if (!v2(r)) continue;
      require(r);
      var phase = r.getString("phase");
      if (phase.equals("transit")) {
        transit = true;
        if (!(w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p) || p.isRemoved())
          carrier(w, r);
        continue;
      }
      var at = BlockPos.fromLong(r.getLong(phase.equals("extract") ? "source" : "output"));
      if (!w.isChunkLoaded(at)) continue;
      pending.add(r);
    }
    if (pending.isEmpty()) {
      if (transit) PacketJournal.checkpoint(w);
      return false;
    }
    for (var r : pending)
      if (r.getBoolean("returning")
          && w.getBlockEntity(BlockPos.fromLong(r.getLong("controller")))
              instanceof MachineBlockEntity m) {
        m.pumpPaused = true;
        m.markDirty();
      }
    // Once per world/second, bounded by the 64 active packet cap. No entity flush is assumed.
    for (var r : pending) {
      var phase = r.getString("phase");
      var at = BlockPos.fromLong(r.getLong(phase.equals("extract") ? "source" : "output"));
      w.getWorldChunk(at).setNeedsSaving(true); // Retry a previous chunk IO failure too.
    }
    w.getChunkManager().save(true);
    for (var r : pending) {
      var phase = r.getString("phase");
      var at = BlockPos.fromLong(r.getLong(phase.equals("extract") ? "source" : "output"));
      if (receipt(w, at, key(r, phase)) && !savedReceipt(w, at, key(r, phase)))
        throw new IllegalStateException(
            "Chunk receipt not confirmed after flush; retain native WAL");
      var decision = resolve(phase, receipt(w, at, key(r, phase)));
      if (phase.equals("extract") && decision == Decision.PACKET_OWNS) {
        r.putString("phase", "transit");
        r.putString("intent", "");
        r.putString("status", "One native item injected; source receipt durable");
        PacketJournal.checkpoint(w);
      } else if (phase.equals("arrival") && decision == Decision.PACKET_OWNS) {
        // The admission chunk did not save. Re-arm retained WAL custody; no already-saved credit
        // can exist without its receipt, even if the store was edited or destroyed afterwards.
        r.putString("phase", "transit");
        r.putString("intent", "");
        r.remove("output");
        r.putString("status", "Unsaved admission recovered; native WAL item retained");
        PacketJournal.checkpoint(w);
      } else {
        // Extraction without receipt never committed: source owns its original item. Arrival
        // with receipt committed: output owns it. In either case the private replica is obsolete.
        state.pumpPackets.remove(r);
        PacketJournal.checkpoint(w);
        if (w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p) p.discard();
        cleanup(w, r);
      }
    }
    return true;
  }

  static void cleanup(ServerWorld w, NbtCompound r) {
    for (String phase : new String[] {"extract", "arrival"}) {
      String field = phase.equals("extract") ? "source" : "output";
      if (r.contains(field, 4)) {
        var at = BlockPos.fromLong(r.getLong(field));
        if (w.isChunkLoaded(at)) receipt(w, at, key(r, phase), false);
      }
    }
  }

  private DurablePumpPackets() {}
}
