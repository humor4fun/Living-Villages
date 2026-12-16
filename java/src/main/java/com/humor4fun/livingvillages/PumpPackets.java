package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** One loaded native carrier per controller; prepared handoffs never replay on restart. */
public final class PumpPackets {
  public static void initialize() {
    DurablePumpPackets.initialize();
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register(
        w -> {
          if (w.getTime() % 20 == 0) {
            try {
              flushCompleted(w);
            } catch (RuntimeException ex) {
              LivingVillages.LOGGER.warn(
                  "Packet receipt flush paused; native custody and intents preserved", ex);
            }
          }
        });
  }

  static NbtCompound requireRecord(NbtElement value) {
    if (!(value instanceof NbtCompound r)
        || !r.contains("version", 3)
        || (r.getInt("version") != 1 && r.getInt("version") != 2)
        || !r.contains("controller", 4)
        || !r.contains("location", 4)
        || !r.containsUuid("carrier")
        || !r.contains("direction", 8)
        || Direction.byName(r.getString("direction")) == null
        || !r.contains("intent", 8)
        || !Set.of("", "extract", "arrival").contains(r.getString("intent")))
      throw new IllegalStateException(
          "Unsupported native packet registry; saved metadata preserved, no handoff replayed");
    if (DurablePumpPackets.v2(r)) DurablePumpPackets.require(r);
    return r;
  }

  static NbtCompound requireRecord(ServerWorld w, NbtElement value) {
    var r = requireRecord(value);
    if (DurablePumpPackets.v2(r)) {
      try {
        DurablePumpPackets.payload(w, r);
      } catch (RuntimeException ex) {
        throw new IllegalStateException(
            "Invalid exact native packet payload; preserve saved journal and repair its record",
            ex);
      }
    }
    return r;
  }

  static void validateController(ServerWorld w, BlockPos controller) {
    record(w, controller);
  }

  private static String refusal(IllegalStateException ex) {
    return "Waiting: "
        + ex.getMessage()
        + "; preserve saved journal and repair unsupported packet data";
  }

  private static NbtCompound record(ServerWorld w, BlockPos controller) {
    PacketJournal.load(w);
    if (SettlementState.get(w).unsupportedPacketRegistry())
      throw new IllegalStateException("Unsupported saved packet registry; preserve world metadata");
    NbtCompound found = null;
    for (NbtElement e : SettlementState.get(w).pumpPackets) {
      NbtCompound r = requireRecord(w, e);
      if (r.getLong("controller") == controller.asLong()) found = r;
    }
    return found;
  }

  public static String describe(ServerWorld w, BlockPos controller) {
    try {
      return describeValidated(w, controller);
    } catch (IllegalStateException ex) {
      return refusal(ex);
    }
  }

  private static String describeValidated(ServerWorld w, BlockPos controller) {
    var r = record(w, controller);
    return r == null
        ? null
        : r.getString("status")
            + " · packet "
            + r.getUuid(DurablePumpPackets.v2(r) ? "packet" : "carrier")
            + " at "
            + BlockPos.fromLong(r.getLong("location")).toShortString();
  }

  static void observe(ServerWorld w, PumpPacketEntity p) {
    NbtCompound r;
    try {
      r = record(w, p.controller);
    } catch (IllegalStateException ex) {
      p.status = "Waiting: " + ex.getMessage() + "; repair saved registry before review";
      if (w.getBlockEntity(p.controller) instanceof MachineBlockEntity m) m.status = p.status;
      return;
    }
    if (r != null && DurablePumpPackets.v2(r)) {
      if (r.getUuid("carrier").equals(p.getUuid())) {
        r.putString("status", p.status);
        if (w.getBlockEntity(p.controller) instanceof MachineBlockEntity m)
          m.status = describe(w, p.controller);
      }
      return;
    }
    if (r != null && r.getUuid("carrier").equals(p.getUuid())) {
      r.putString("status", p.status);
      r.putLong("location", p.getBlockPos().asLong());
      SettlementState.get(w).markDirty();
      if (w.getBlockEntity(p.controller) instanceof MachineBlockEntity m)
        m.status = describe(w, p.controller);
    }
  }

  static PumpPacketEntity carrier(ServerWorld w, BlockPos at) {
    var r = record(w, at);
    if (r != null && DurablePumpPackets.v2(r)) return DurablePumpPackets.carrier(w, r);
    return r != null && w.getEntity(r.getUuid("carrier")) instanceof PumpPacketEntity p ? p : null;
  }

  static int admission(Inventory to, ItemStack item) {
    for (boolean empty : new boolean[] {false, true})
      for (int i = 0; i < to.size(); i++) {
        var old = to.getStack(i);
        if (empty
            ? !old.isEmpty()
            : old.isEmpty() || !ItemStack.areItemsAndComponentsEqual(old, item)) continue;
        if ((old.isEmpty() ? 0 : old.getCount())
            < Math.min(item.getMaxCount(), to.getMaxCount(item))) return i;
      }
    return -1;
  }

  public static void inject(
      ServerWorld w,
      BlockPos controller,
      Direction facing,
      Inventory from,
      Inventory to,
      BlockPos destination) {
    if (record(w, controller) != null) return;
    if (SettlementState.get(w).pumpPackets.size() >= 64)
      throw new IllegalStateException("World packet limit reached; recover existing packets first");
    DurablePumpPackets.inject(w, controller, facing, destination);
  }

  static Inventory route(ServerWorld w, PumpPacketEntity p) {
    if (!w.isChunkLoaded(p.controller)
        || !w.getBlockState(p.controller).isOf(VillageBlocks.PUMP)
        || w.getBlockState(p.controller).get(MachineBlock.FACING) != p.direction)
      throw new IllegalStateException("Replace original pump and restore its arrow");
    if (p.returning) {
      for (int n = 1; n < p.controller.getManhattanDistance(p.destination); n++) {
        var at = p.controller.offset(p.direction, n);
        if (!w.isChunkLoaded(at)
            || !w.getBlockState(at).isOf(VillageBlocks.PIPE)
            || w.getBlockState(at).get(PipeBlock.AXIS) != p.direction.getAxis())
          throw new IllegalStateException("Repair pinned pipe ports before returning packet");
      }
      var source = NativeInventories.at(w, p.controller.offset(p.direction.getOpposite()));
      if (source == null)
        throw new IllegalStateException(
            "Restore original source store to receive returned custody");
      return source;
    }
    var end =
        PipeRoutes.destination(
            at -> {
              if (!w.isChunkLoaded(at)) return null;
              var block = w.getBlockState(at);
              if (block.isOf(VillageBlocks.PIPE))
                return new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, block.get(PipeBlock.AXIS));
              return new PipeRoutes.Cell(
                  NativeInventories.at(w, at) != null
                      ? PipeRoutes.Kind.INVENTORY
                      : PipeRoutes.Kind.BLOCKED,
                  null);
            },
            p.controller.offset(p.direction),
            p.direction);
    if (!end.equals(p.destination))
      throw new IllegalStateException(
          "Repair pinned route to original output; packet will not reroute");
    return NativeInventories.at(w, end);
  }

  static void step(ServerWorld w, PumpPacketEntity p) {
    if (p.journalVersion == 2) {
      var r = record(w, p.controller);
      if (r == null || !r.getUuid("carrier").equals(p.getUuid())) {
        p.discard();
        return;
      }
      DurablePumpPackets.step(w, r, p);
      return;
    }
    int length = p.controller.getManhattanDistance(p.destination);
    if (length < 1
        || length > 129
        || !p.controller.offset(p.direction, length).equals(p.destination)
        || p.progress < 0
        || p.progress > length)
      throw new IllegalStateException("Invalid saved packet route; preserve native custody");
    var durable = record(w, p.controller);
    if (durable == null || !durable.getUuid("carrier").equals(p.getUuid()))
      throw new IllegalStateException("Custody registry mismatch; preserve native packet");
    if (!durable.getString("intent").isEmpty() && !p.phase.equals("completed")) {
      if (durable.getString("intent").equals("arrival") && p.item.isEmpty()) {
        p.phase = "completed";
      } else {
        p.phase = "paused";
        p.status =
            "Prepared native intent uncertain; inspect stores and review retained custody; no"
                + " replay";
        return;
      }
    }
    if (p.phase.equals("completed")) return;
    if (p.phase.equals("prepared") || p.phase.equals("arrival")) {
      if (p.phase.equals("arrival") && p.item.isEmpty()) {
        p.phase = "completed";
        return;
      }
      p.phase = "paused";
      p.status =
          "Native handoff uncertain; no replay. Inspect stores, then use original pump to review"
              + " retained custody";
      return;
    }
    if (!p.phase.equals("transit")) return;
    if (p.item.getCount() != 1)
      throw new IllegalStateException("Expected one native item; never fabricate a replacement");
    var output = route(w, p);
    var expected = p.controller.offset(p.direction, p.progress);
    if (!p.getBlockPos().equals(expected))
      throw new IllegalStateException("Carrier location changed; repair recorded packet location");
    if (p.returning ? p.progress > 0 : p.progress < length) {
      p.progress += p.returning ? -1 : 1;
      p.setPosition(Vec3d.ofCenter(p.controller.offset(p.direction, p.progress)));
      p.status = "Native packet " + p.progress + "/" + length;
      return;
    }
    int slot = admission(output, p.item);
    if (slot < 0)
      throw new IllegalStateException("Output full; one native item waits at the end port");
    var before = output.getStack(slot).copy();
    var after = before.isEmpty() ? p.item.copy() : before.copy();
    if (!before.isEmpty()) after.increment(1);
    durable.putString("intent", "arrival");
    PacketJournal.checkpoint(w);
    p.phase = "arrival";
    // Consume private custody before the vanilla setter. On a setter failure,
    // distinguish before/after synchronously; never infer a replay on reload.
    var held = p.item;
    p.item = ItemStack.EMPTY;
    try {
      output.setStack(slot, after);
      output.markDirty();
    } catch (RuntimeException ex) {
      if (ItemStack.areEqual(output.getStack(slot), before)) p.item = held;
      else if (!ItemStack.areEqual(output.getStack(slot), after)) {
        p.item = held;
        p.phase = "paused";
      }
      throw ex;
    }
    p.phase = "completed";
    p.status =
        p.returning
            ? "Native item returned; pump paused"
            : "One native item delivered; awaiting durable receipt";
  }

  static void flushCompleted(ServerWorld w) {
    PacketJournal.load(w);
    var state = SettlementState.get(w);
    if (state.unsupportedPacketRegistry()) return;
    boolean nativeFlushed = DurablePumpPackets.flush(w);
    var completed = new ArrayList<PumpPacketEntity>();
    for (NbtElement e : state.pumpPackets) {
      var r = requireRecord(e);
      if (DurablePumpPackets.v2(r)) continue;
      var entity = w.getEntity(r.getUuid("carrier"));
      if (entity instanceof PumpPacketEntity p && p.phase.equals("completed") && p.item.isEmpty())
        completed.add(p);
    }
    if (completed.isEmpty()) return;
    // At most one native flush per world/second, batched across completed packets.
    // The prepared receipt survives until native stores and carriers are flushed.
    if (!nativeFlushed) w.getChunkManager().save(true);
    var removed = new ArrayList<NbtCompound>();
    state.pumpPackets.removeIf(
        e -> {
          var r = (NbtCompound) e;
          boolean done = completed.stream().anyMatch(p -> p.getUuid().equals(r.getUuid("carrier")));
          if (done) removed.add(r);
          return done;
        });
    try {
      PacketJournal.checkpoint(w);
    } catch (RuntimeException ex) {
      for (var r : removed) state.pumpPackets.add(r);
      throw ex;
    }
    for (var p : completed) p.discard();
  }

  static Direction savedDirection(ServerWorld w, BlockPos at) {
    var r = record(w, at);
    if (r == null) return null;
    var direction = Direction.byName(r.getString("direction"));
    if (direction != null) return direction;
    var p = carrier(w, at);
    return p == null ? null : p.direction;
  }

  static void controllerRemoved(ServerWorld w, BlockPos at) {
    String detail = "";
    try {
      if (record(w, at) == null) return;
    } catch (IllegalStateException ex) {
      detail = " Saved registry needs repair; native custody remains retained.";
    }
    for (var player : w.getPlayers())
      if (player.squaredDistanceTo(Vec3d.ofCenter(at)) <= 4096)
        player.sendMessage(
            net.minecraft.text.Text.literal(
                "Pump packet journal retained. Replace pump at "
                    + at.toShortString()
                    + " with its saved arrow, repair pipes and review custody."
                    + detail),
            false);
  }

  public static String requestReturn(ServerWorld w, BlockPos at) {
    try {
      return requestReturnValidated(w, at);
    } catch (IllegalStateException ex) {
      return refusal(ex);
    }
  }

  private static String requestReturnValidated(ServerWorld w, BlockPos at) {
    var p = carrier(w, at);
    if (p == null) return "Load saved packet before requesting return";
    if (!p.phase.equals("transit") || p.item.getCount() != 1)
      return "Review uncertain intent before return";
    p.returning = true;
    var r = record(w, at);
    if (DurablePumpPackets.v2(r)) {
      r.putBoolean("returning", true);
      PacketJournal.checkpoint(w);
    }
    if (w.getBlockEntity(at) instanceof MachineBlockEntity m) {
      m.pumpPaused = true;
      m.markDirty();
    }
    return "Return requested; repair pinned pipes and source store. Pump pauses after return";
  }

  public static String review(ServerWorld w, BlockPos controller) {
    try {
      return reviewValidated(w, controller);
    } catch (IllegalStateException ex) {
      return refusal(ex);
    }
  }

  private static String reviewValidated(ServerWorld w, BlockPos controller) {
    var r = record(w, controller);
    if (r == null) return "No native packet needs recovery";
    if (DurablePumpPackets.v2(r)) {
      DurablePumpPackets.require(r);
      return "Native WAL custody retained; load receipt chunks and repair pinned route. "
          + r.getString("status");
    }
    var entity = w.getEntity(r.getUuid("carrier"));
    if (!(entity instanceof PumpPacketEntity p))
      return "Load saved carrier location; never replace missing native custody";
    if (p.phase.equals("paused") || p.phase.equals("prepared") || p.phase.equals("arrival")) {
      if (p.item.isEmpty()) {
        p.phase = "completed";
        flushCompleted(w);
        return "Empty native intent acknowledged; no handoff replayed";
      }
      if (p.item.getCount() != 1) return "Preserve conflicting native custody; do not restart";
      r.putString("intent", "");
      PacketJournal.checkpoint(w);
      p.phase = "transit";
      return "Retained native item acknowledged for a new admission attempt";
    }
    return p.status;
  }

  private PumpPackets() {}
}
