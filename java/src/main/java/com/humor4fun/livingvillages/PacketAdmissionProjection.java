package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.*;

/**
 * Private admission after-images, visible ONLY to chunk serialization, never Inventory reads.
 * Installed for one synchronous flush section and removed even when IO/proof fails.
 */
public final class PacketAdmissionProjection {
  public static final String PROOF_KEY = "living_villages:packet_admission_proofs";

  record Pending(
      DurablePumpPackets.Slot slot, ItemStack before, ItemStack after, String key, UUID attempt) {}

  private static final Map<ServerWorld, List<Pending>> pending = new WeakHashMap<>();

  static Pending stage(ServerWorld w, DurablePumpPackets.Slot slot, ItemStack item, String key) {
    var before = slot.inventory().getStack(slot.index()).copy();
    var after = before.isEmpty() ? item.copy() : before.copy();
    if (!before.isEmpty()) after.increment(1);
    var p = new Pending(slot, before, after, key, UUID.randomUUID());
    pending.computeIfAbsent(w, k -> new ArrayList<>()).add(p);
    return p;
  }

  static void clear(ServerWorld w) {
    pending.remove(w);
  }

  public static void serialize(ServerWorld w, Chunk chunk, NbtCompound root) {
    for (var p : pending.getOrDefault(w, List.of())) {
      if (!chunk.getPos().equals(new net.minecraft.util.math.ChunkPos(p.slot().pos()))) continue;
      if (w.getBlockEntity(p.slot().pos()) != p.slot().inventory()
          || !ItemStack.areEqual(p.slot().inventory().getStack(p.slot().index()), p.before()))
        throw new IllegalStateException(
            "Admission store changed during serialization; private custody retained");
      NbtCompound target = null;
      for (var e : root.getList("block_entities", 10)) {
        var be = (NbtCompound) e;
        if (BlockPos.fromLong(p.slot().pos().asLong())
            .equals(new BlockPos(be.getInt("x"), be.getInt("y"), be.getInt("z")))) {
          target = be;
          break;
        }
      }
      if (target == null)
        throw new IllegalStateException("Native store absent from chunk after-image");
      var encoded = new NbtCompound();
      var items = DefaultedList.ofSize(1, ItemStack.EMPTY);
      items.set(0, p.after());
      Inventories.writeNbt(encoded, items, w.getRegistryManager());
      var value = encoded.getList("Items", 10).getCompound(0).copy();
      value.putByte("Slot", (byte) p.slot().index());
      var slots = target.getList("Items", 10);
      slots.removeIf(e -> ((NbtCompound) e).getByte("Slot") == p.slot().index());
      slots.add(value);
      target.put("Items", slots);
      var proofs = root.getCompound(PROOF_KEY);
      proofs.putUuid(p.key(), p.attempt());
      root.put(PROOF_KEY, proofs);
    }
  }

  /**
   * On actual restart the saved public inventory already contains the credited item. Convert its
   * co-recorded proof into the ordinary persistent chunk receipt before consumers can tick.
   */
  public static void deserialize(AttachmentTarget target, NbtCompound root) {
    if (!root.contains(PROOF_KEY)) return;
    if (!root.contains(PROOF_KEY, 10))
      throw new IllegalStateException("Unsupported admission proofs; preserve chunk");
    var old = target.getAttached(DurablePumpPackets.RECEIPTS);
    var receipts = old == null ? new NbtCompound() : old.copy();
    for (var key : root.getCompound(PROOF_KEY).getKeys()) {
      if (!root.getCompound(PROOF_KEY).containsUuid(key))
        throw new IllegalStateException("Invalid admission proof; preserve chunk");
      receipts.putBoolean(key, true);
    }
    target.setAttached(DurablePumpPackets.RECEIPTS, receipts);
  }

  static boolean saved(ServerWorld w, Pending p) {
    var collector = new net.minecraft.nbt.scanner.NbtCollector();
    w.getChunkManager()
        .getChunkIoWorker()
        .scanChunk(new net.minecraft.util.math.ChunkPos(p.slot().pos()), collector)
        .join();
    return collector.getRoot() instanceof NbtCompound root
        && root.getCompound(PROOF_KEY).containsUuid(p.key())
        && root.getCompound(PROOF_KEY).getUuid(p.key()).equals(p.attempt());
  }

  static boolean publish(ServerWorld w, Pending p) {
    if (!w.isChunkLoaded(p.slot().pos())
        || w.getBlockEntity(p.slot().pos()) != p.slot().inventory()
        || !ItemStack.areEqual(p.slot().inventory().getStack(p.slot().index()), p.before()))
      return false;
    try {
      p.slot().inventory().setStack(p.slot().index(), p.after().copy());
      p.slot().inventory().markDirty();
    } catch (RuntimeException ex) {
      // Only vanilla chest/barrel slots are accepted. If a setter wrote then threw, that item
      // already has checked durable proof; retain the receipt so it can never be re-admitted.
      if (ItemStack.areEqual(p.slot().inventory().getStack(p.slot().index()), p.after()))
        DurablePumpPackets.receipt(w, p.slot().pos(), p.key(), true);
      throw ex;
    }
    DurablePumpPackets.receipt(w, p.slot().pos(), p.key(), true);
    return true;
  }

  private PacketAdmissionProjection() {}
}
