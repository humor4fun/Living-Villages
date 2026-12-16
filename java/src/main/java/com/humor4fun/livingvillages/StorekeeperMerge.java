package com.humor4fun.livingvillages;

import java.io.IOException;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

/**
 * Native two-input merges: same-chunk atomic debit, or ordered checked cross-chunk extraction.
 * Cross-chunk payload initially owns only the source. A separate base receipt proves that the
 * destination's entire compatible input has left public storage before combined admission.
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
          || !ItemStack.areItemsAndComponentsEqual(input, old)
          || input.getCount() + old.getCount()
              > Math.min(input.getMaxCount(), to.inventory().getMaxCount(input)))
        throw new IllegalArgumentException(
            "Merge requires metadata-compatible whole stacks with native capacity");
      combined.increment(old.getCount());
    }
    boolean cross =
        !old.isEmpty()
            && !new ChunkPos(from.entity().getPos()).equals(new ChunkPos(to.entity().getPos()));
    var record =
        NativeCustody.prepared(
            source,
            destination,
            (NbtCompound) (cross ? input : combined).encode(w.getRegistryManager()));
    if (cross) record.put("sortBase", destination.copy());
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
    if(FactionCustody.reserved(to.inventory(),to.index()))throw new IllegalArgumentException("Merge base has pending faction custody; no base debit permitted");
    var a = decode(w, r.getCompound("sortInput"));
    var b = decode(w, r.getCompound("sortMerge"));
    var combined = a.copyWithCount(a.getCount() + b.getCount());
    if (from.entity() == to.entity()
        || !ItemStack.areItemsAndComponentsEqual(a, b)
        || combined.getCount() > combined.getMaxCount()
        || !ItemStack.areEqual(
            r.contains("sortBase", 10) ? a : combined, NativeStoreCustody.payload(w, r))
        || !ItemStack.areEqual(to.inventory().getStack(to.index()), b))
      throw new IllegalArgumentException("Sorting inputs changed; original supplies untouched");
  }

  static void debit(NativeStoreCustody adapter, NbtCompound r) {
    if (!r.contains("sortMerge", 10) || r.contains("sortBase", 10)) return;
    var to = adapter.slot(r.getCompound("destination"));
    to.inventory().setStack(to.index(), ItemStack.EMPTY);
    to.inventory().markDirty();
  }

  static void own(ServerWorld w, NativeStoreCustody adapter, NbtCompound r, boolean cancel)
      throws IOException {
    if (!r.contains("sortBase", 10)) return;
    NativeCustody.requireAddress(r.getCompound("sortBase"));
    if (!r.getCompound("sortBase").equals(r.getCompound("destination")))
      throw new IOException("Invalid sorting base identity; preserve WAL");
    if (adapter.receipt(r, "sortBase")) {
      adapter.prove(r, "sortBase");
      return;
    }
    // Cancellation before the second debit returns ONLY the source input. This decision
    // and returning=true are checked together in the owned WAL transition.
    if (cancel) {
      r.putBoolean("sortBaseSkipped", true);
      return;
    }
    var to = adapter.slot(r.getCompound("sortBase"));
    if(FactionCustody.reserved(to.inventory(),to.index()))throw new IllegalArgumentException("Merge base has pending faction custody; original source retained privately");
    var base = decode(w, r.getCompound("sortMerge"));
    if (!ItemStack.areEqual(to.inventory().getStack(to.index()), base))
      throw new IllegalArgumentException(
          "Merge base edited; original source remains private. Cancel to return only source input");
    adapter.extractBase(r, to);
    adapter.prove(r, "sortBase");
  }

  static ItemStack cargo(ServerWorld w, NativeStoreCustody adapter, NbtCompound r) {
    var input = NativeStoreCustody.payload(w, r);
    if (!r.contains("sortBase", 10)) return input;
    if (r.getBoolean("sortBaseSkipped")) {
      if (!r.getBoolean("returning"))
        throw new IllegalStateException("Skipped sorting input may only return to source");
      return input;
    }
    if (!adapter.receipt(r, "source") || !adapter.receipt(r, "sortBase"))
      throw new IllegalStateException(
          "Both native merge extraction receipts required before admission");
    var base = decode(w, r.getCompound("sortMerge"));
    if (!ItemStack.areItemsAndComponentsEqual(input, base)
        || input.getCount() + base.getCount() > input.getMaxCount())
      throw new IllegalStateException("Invalid native merge composition; preserve WAL");
    return input.copyWithCount(input.getCount() + base.getCount());
  }

  private StorekeeperMerge() {}
}
