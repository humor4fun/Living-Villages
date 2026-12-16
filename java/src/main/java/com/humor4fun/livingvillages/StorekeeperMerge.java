package com.humor4fun.livingvillages;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

/**
 * Two-input merge extraction is atomic ONLY inside one native serialized chunk. Both inputs leave
 * public inventories synchronously before any checked IO. The existing source receipt proves both
 * debits in that single chunk snapshot. Admission still requires an EMPTY slot and publishes only
 * after checked proof.
 */
final class StorekeeperMerge {
  static NbtCompound prepare(
      ServerWorld w,
      NativeStoreCustody.Slot from,
      NativeStoreCustody.Slot to,
      NbtCompound source,
      NbtCompound destination,
      boolean allowed) {
    var input = from.inventory().getStack(from.index());
    var old = to.inventory().getStack(to.index());
    var combined = input.copy();
    if (!old.isEmpty()) {
      if (!allowed
          || !new ChunkPos(from.entity().getPos()).equals(new ChunkPos(to.entity().getPos()))
          || !ItemStack.areItemsAndComponentsEqual(input, old)
          || input.getCount() + old.getCount()
              > Math.min(input.getMaxCount(), to.inventory().getMaxCount(input)))
        throw new IllegalArgumentException(
            "Merge requires compatible whole stacks in one loaded chunk; otherwise clear an empty"
                + " slot");
      combined.increment(old.getCount());
    }
    var record =
        NativeCustody.prepared(
            source, destination, (NbtCompound) combined.encode(w.getRegistryManager()));
    if (!old.isEmpty()) {
      record.put("sortInput", input.encode(w.getRegistryManager()));
      record.put("sortMerge", old.encode(w.getRegistryManager()));
    }
    return record;
  }

  static ItemStack source(ServerWorld w, NbtCompound r) {
    return r.contains("sortInput", 10)
        ? decode(w, r.getCompound("sortInput"))
        : NativeStoreCustody.payload(w, r);
  }

  private static ItemStack decode(ServerWorld w, NbtCompound n) {
    var s = ItemStack.fromNbt(w.getRegistryManager(), n).orElseThrow();
    if (s.isEmpty()
        || s.getCount() > s.getMaxCount()
        || !s.encode(w.getRegistryManager()).equals(n))
      throw new IllegalArgumentException(
          "Unsupported native sorting input; preserve custody record");
    return s;
  }

  static void validate(ServerWorld w, NativeStoreCustody adapter, NbtCompound r) {
    if (!r.contains("sortInput") && !r.contains("sortMerge")) return;
    if (!r.contains("sortInput", 10) || !r.contains("sortMerge", 10))
      throw new IllegalArgumentException("Incomplete sorting custody; preserve record");
    var from = adapter.slot(r.getCompound("source"));
    var to = adapter.slot(r.getCompound("destination"));
    var a = decode(w, r.getCompound("sortInput"));
    var b = decode(w, r.getCompound("sortMerge"));
    var combined = a.copyWithCount(a.getCount() + b.getCount());
    if (!new ChunkPos(from.entity().getPos()).equals(new ChunkPos(to.entity().getPos()))
        || from.entity() == to.entity()
        || !ItemStack.areItemsAndComponentsEqual(a, b)
        || combined.getCount() > combined.getMaxCount()
        || !ItemStack.areEqual(combined, NativeStoreCustody.payload(w, r))
        || !ItemStack.areEqual(to.inventory().getStack(to.index()), b))
      throw new IllegalArgumentException("Sorting inputs changed; original supplies untouched");
  }

  static void debit(NativeStoreCustody adapter, NbtCompound r) {
    if (!r.contains("sortMerge", 10)) return;
    var to = adapter.slot(r.getCompound("destination"));
    to.inventory().setStack(to.index(), ItemStack.EMPTY);
    to.inventory().markDirty();
  }

  private StorekeeperMerge() {}
}
