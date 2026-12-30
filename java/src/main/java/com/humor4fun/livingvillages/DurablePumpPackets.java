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
        && (root.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
                .getCompound(ATTACHMENT_ID)
                .getBoolean(key)
            || root.getCompound(PacketAdmissionProjection.PROOF_KEY).containsUuid(key));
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

  private static java.util.List<BlockPos> path(NbtCompound r) {
    if (r.contains("route") && !r.contains("route", 12) || r.getBoolean("pinned") && !r.contains("route"))
      throw new IllegalStateException("Invalid saved route type; preserve WAL custody");
    return PipeRoutes.pinned(BlockPos.fromLong(r.getLong("controller")),
        Direction.byName(r.getString("direction")), BlockPos.fromLong(r.getLong("destination")),
        r.contains("route") ? r.getLongArray("route") : null);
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
        || (r.contains("admissionAttempt") && !r.containsUuid("admissionAttempt"))
        || (r.contains("admissionProtocol")
            && (!r.contains("admissionProtocol", 3) || r.getInt("admissionProtocol") != 1))
        || !r.getCompound("payload").contains("Items", 9)
        || r.getCompound("payload").getList("Items", 10).size() != 1
        || !Set.of("extract", "transit", "arrival").contains(r.getString("phase"))
        || (r.getString("phase").equals("arrival") && !r.contains("output", 4)))
      throw new IllegalStateException("Invalid native WAL record; preserve custody");
    var cells = path(r);
    int length = cells.size() - 1, progress = r.getInt("progress");
    if(r.contains("pumpTier")) { if(!r.contains("pumpTier",3)) throw new IllegalStateException("Invalid pump tier type"); PumpTiers.speed(r.getInt("pumpTier")); }
    if(r.contains("distanceUnits") && (!r.contains("distanceUnits",3)||r.getInt("distanceUnits")<0||r.getInt("distanceUnits")>length*20||r.getInt("distanceUnits")/20!=progress)) throw new IllegalStateException("Invalid native packet distance");
    var phase = r.getString("phase");
    if (progress < 0
        || progress > length
        || !cells.get(progress).equals(BlockPos.fromLong(r.getLong("location")))
        || !(phase.equals("transit") ? "" : phase).equals(r.getString("intent"))
        || (phase.equals("extract") && progress != 0))
      throw new IllegalStateException("Invalid native WAL route/intent; preserve saved record");
  }

  static void inject(
      ServerWorld w, BlockPos controller, Direction direction, java.util.List<BlockPos> path) {
    var destination = path.getLast();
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
    r.putBoolean("pinned", true);
    r.putLongArray("route", path.stream().mapToLong(BlockPos::asLong).toArray());
    r.putLong("location", controller.asLong());
    r.putString("direction", direction.getName());
    r.putString("phase", "extract");
    r.putString("intent", "extract");
    r.putInt("progress", 0);
    r.putInt("distanceUnits",0);
    r.putInt("pumpTier",VillageBlocks.pumpTier(w.getBlockState(controller)));
    r.putInt("admissionProtocol", 1);
    r.putString("status", "Waiting for durable source receipt; packet has not departed");
    payload(w, r, source.inventory().getStack(source.index()).copyWithCount(1));
    state.pumpPackets.add(r);
    PacketJournal.checkpoint(w); // native exact write-ahead snapshot, before any debit
    // Vanilla inventory mutation and attachment update run synchronously on the server thread.
    // Chunk serialization cannot interleave these operations. Receipt survives block destruction.
    p.item = source.inventory().removeStack(source.index(), 1);
    source.inventory().markDirty();
    receipt(w, source.pos(), key(r, "extract"), true);
    if (w.getBlockEntity(controller) instanceof MachineBlockEntity m) m.freshExtraction = true;
    // Initialize only this fresh private projection from the captured WAL before
    // exposing it. A controller replacement must never retime retained custody.
    // The write-ahead snapshot, native debit and receipt above keep their order.
    hydrate(w, r, p);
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
    p.path = path(r);
    p.progress = r.getInt("progress");
    p.distanceUnits = r.contains("distanceUnits",3)?r.getInt("distanceUnits"):p.progress*20;
    p.tier = r.contains("pumpTier",3)?r.getInt("pumpTier"):1;
    p.returning = r.getBoolean("returning");
    p.phase = r.getString("phase");
    p.status = r.getString("status");
    p.item = payload(w, r);
    p.setPosition(p.transitPosition());
  }

  static void step(ServerWorld w, NbtCompound r, PumpPacketEntity p) {
    hydrate(w, r, p);
    if (!r.getString("phase").equals("transit")) return;
    if (!r.getString("intent").isEmpty())
      throw new IllegalStateException("Unrecognized prepared intent; preserve WAL custody");
    int length = p.path.size() - 1;
    if (length < 1
        || length > 129
        || p.progress < 0
        || p.progress > length) throw new IllegalStateException("Invalid pinned WAL route");
    PumpPackets.route(w, p);
    if (p.returning ? p.distanceUnits > 0 : p.distanceUnits < length*20) {
      p.distanceUnits = PumpTiers.advance(p.distanceUnits,length,p.tier,p.returning);
      p.progress = p.distanceUnits/20;
      p.setPosition(p.transitPosition());
      r.putInt("distanceUnits",p.distanceUnits);
      r.putInt("progress", p.progress);
      r.putLong("location", p.path.get(p.progress).asLong());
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
    // Stage intent only. In particular the tick10 step must NOT expose a public item before
    // the tick20 flush. A private serialized after-image will be proved before live publication.
    r.putInt("admissionProtocol", 1);
    r.putString("phase", "arrival");
    r.putString("intent", "arrival");
    r.putLong("output", output.pos().asLong());
    r.putString("status", "Private arrival waiting for checked durable admission proof");
    PacketJournal.checkpoint(w);
    p.phase = "arrival";
    p.status = r.getString("status");
  }

  static void stageLegacy(ServerWorld w, NbtCompound r, PumpPacketEntity p) {
    PumpPackets.requireRecord(w, r);
    if (p.item.getCount() != 1)
      throw new IllegalStateException("Preserve conflicting legacy native custody");
    var legacy =
        r
            .copy(); // Keep every prior journal field; only a valid retained native transit can
                     // upgrade.
    r.put("legacyRecord", legacy);
    r.putInt("version", 2);
    r.putUuid("packet", p.getUuid());
    r.putLong("source", p.controller.offset(p.direction.getOpposite()).asLong());
    r.putLong("destination", p.destination.asLong());
    r.putLong("location", p.path.get(p.progress).asLong());
    r.putInt("progress", p.progress);
    r.putInt("distanceUnits",p.distanceUnits);
    r.putInt("pumpTier",p.tier);
    r.putBoolean("returning", p.returning);
    r.putInt("admissionProtocol", 1);
    r.putString("phase", "arrival");
    r.putString("intent", "arrival");
    r.putLong(
        "output",
        (p.returning ? p.controller.offset(p.direction.getOpposite()) : p.destination).asLong());
    r.putString("status", "Retained legacy item staged privately for checked admission");
    payload(w, r, p.item);
    PacketJournal.checkpoint(w);
    p.journalVersion = 2;
    p.phase = "arrival";
    p.status = r.getString("status");
  }

  interface AdmissionProof {
    default void beforeSave(ServerWorld w) {}

    default void save(ServerWorld w) {
      w.getChunkManager().save(true);
    }

    default void afterSave(ServerWorld w) {}

    default boolean proved(ServerWorld w, BlockPos at, String key) {
      return savedReceipt(w, at, key);
    }
  }

  // Fault/consumer probes exercise the production flush section; never installed by gameplay.
  static final Map<ServerWorld, AdmissionProof> proofTests = new WeakHashMap<>();
  private static final AdmissionProof NATIVE_PROOF = new AdmissionProof() {};

  static boolean flush(ServerWorld w) {
    var state = SettlementState.get(w);
    // Validate the entire versioned registry before any projection/lease/checkpoint mutation.
    for (var e : state.pumpPackets) PumpPackets.requireRecord(w, e);
    var checks = new ArrayList<NbtCompound>();
    var privateArrivals = new IdentityHashMap<NbtCompound, PacketAdmissionProjection.Pending>();
    var reserved = new HashSet<BlockPos>();
    boolean transit = false;
    var proof = proofTests.getOrDefault(w, NATIVE_PROOF);
    try {
      for (var e : state.pumpPackets) {
        var r = (NbtCompound) e;
        if (!v2(r)) continue;
        var phase = r.getString("phase");
        if (phase.equals("transit")) {
          transit = true;
          if (!(w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p) || p.isRemoved())
            carrier(w, r);
          continue;
        }
        var at = BlockPos.fromLong(r.getLong(phase.equals("extract") ? "source" : "output"));
        if (!w.isChunkLoaded(at)) continue;
        if (phase.equals("extract") || receipt(w, at, key(r, "arrival"))) {
          checks.add(r);
          continue;
        }
        if (r.getInt("admissionProtocol") != 1) {
          r.putString(
              "status",
              "Legacy unproved public arrival is ambiguous; preserve native WAL, no replay");
          continue;
        }
        // An arrival without a live receipt remains PRIVATE. Never infer ownership from absence
        // of a disk receipt after a credit has been made collectible.
        var p = carrier(w, r);
        if (p == null) continue;
        hydrate(w, r, p);
        try {
          PumpPackets.route(w, p);
        } catch (IllegalStateException waiting) {
          r.putString("status", waiting.getMessage());
          continue;
        }
        var slot =
            admission(
                w,
                p.returning ? p.controller.offset(p.direction.getOpposite()) : p.destination,
                p.item);
        if (slot == null) {
          r.putString("status", "Output full; exact native arrival remains private");
          continue;
        }
        // Bound a batch to one staged delta per physical inventory, avoiding competing
        // after-images.
        if (!reserved.add(slot.pos())) continue;
        r.putLong("output", slot.pos().asLong());
        var staged = PacketAdmissionProjection.stage(w, slot, p.item, key(r, "arrival"));
        r.putUuid("admissionAttempt", staged.attempt());
        privateArrivals.put(r, staged);
        checks.add(r);
      }
      if (checks.isEmpty()) {
        if (transit) PacketJournal.checkpoint(w);
        return false;
      }
      PacketJournal.checkpoint(w); // Rebind a changed physical chest half before creating an image.
      for (var r : checks) {
        if (r.getBoolean("returning")
            && w.getBlockEntity(BlockPos.fromLong(r.getLong("controller")))
                instanceof MachineBlockEntity m) {
          m.pumpPaused = true;
          m.markDirty();
        }
        var at =
            BlockPos.fromLong(
                r.getLong(r.getString("phase").equals("extract") ? "source" : "output"));
        w.getWorldChunk(at).setNeedsSaving(true);
      }
      proof.beforeSave(w);
      proof.save(w); // One bounded batch; only serialized images contain new credits.
      proof.afterSave(w);
      for (var r : checks) {
        var phase = r.getString("phase");
        var at = BlockPos.fromLong(r.getLong(phase.equals("extract") ? "source" : "output"));
        var staged = privateArrivals.get(r);
        if (staged != null) {
          if (!proof.proved(w, at, key(r, "arrival"))
              || !PacketAdmissionProjection.saved(w, staged)) {
            r.putString(
                "status", "Admission proof failed; item remains private, repair storage and retry");
            continue;
          }
          // Consumers saw only the old inventory throughout save/readback, including on failure.
          // With proof now checked, publish exactly this after-image without yielding a tick.
          if (!PacketAdmissionProjection.publish(w, staged)) {
            r.putString(
                "status",
                "Store changed during proof; private arrival waits for a new checked image");
            continue;
          }
        } else if (receipt(w, at, key(r, phase)) && !proof.proved(w, at, key(r, phase))) {
          r.putString("status", "Receipt proof unavailable; preserve custody and repair storage");
          continue;
        }
        if (phase.equals("extract") && receipt(w, at, key(r, phase))) {
          r.putString("phase", "transit");
          r.putString("intent", "");
          r.putString("status", "One native item injected; source receipt durable");
          PacketJournal.checkpoint(w);
          if (w.getBlockEntity(BlockPos.fromLong(r.getLong("controller"))) instanceof MachineBlockEntity m) {
            if (m.freshExtraction) PumpAnimation.pulse(w, r, 1);
            m.freshExtraction = false;
          }
        } else {
          // Uncommitted extraction leaves the original source owner. Admission is retired ONLY
          // after a saved loaded receipt, or this flush's checked proof and live publication.
          ClerkSources.packet(w,r,r.getBoolean("returning")?"cancelled":"committed");
          state.pumpPackets.remove(r);
          PacketJournal.checkpoint(w);
          if (w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p) p.discard();
          cleanup(w, r);
          if (phase.equals("arrival") && staged != null && !r.getBoolean("returning"))
            PumpAnimation.pulse(w, r, 2);
        }
      }
      return true;
    } catch (RuntimeException ex) {
      for (var r : privateArrivals.keySet())
        if (state.pumpPackets.contains(r)
            && !receipt(w, BlockPos.fromLong(r.getLong("output")), key(r, "arrival")))
          r.putString(
              "status",
              "Admission IO/proof failed; exact cargo stays private. Repair storage before retry: "
                  + ex.getMessage());
      throw ex;
    } finally {
      // Failure before write, after write, readback or acknowledgment never leaves provisional
      // cargo in any public live slot. Removing a failed image may overwrite its saved credit
      // on a later ordinary save; the same WAL snapshot remains private until proof/publication.
      PacketAdmissionProjection.clear(w);
    }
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
