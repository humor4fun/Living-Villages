package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Exact native filled-vessel escrow. No empty vessels are issued. */
final class MoatBucketCustody {
  private final ServerWorld world;
  private final CustodyJournal journal;
  private final CustodyJournal.IOHook hook;

  MoatBucketCustody(ServerWorld world, CustodyJournal journal) {
    this(world, journal, (name, after) -> {});
  }

  MoatBucketCustody(ServerWorld world, CustodyJournal journal, CustodyJournal.IOHook hook) {
    this.world = world; this.journal = journal; this.hook = hook;
  }

  private NativeStoreCustody adapter(String id) {
    return new NativeStoreCustody(world, id, journal, hook, true);
  }

  // Prepare all inputs without debit. The caller must commit the returned IDs
  // in its checked world-operation WAL BEFORE begin(), and never call begin on
  // restart. Missing records on recovery mean unstarted, never a fresh debit.
  NbtList prepare(BlockPos source, BlockPos collector, MoatClaims.Mode mode, int cells)
      throws IOException {
    int needed = MoatClaims.cost(mode, cells);
    var result = new NbtList();
    if (needed == 0) return result;
    var slots = NativeStoreCustody.slots(world, source);
    var outputs = NativeStoreCustody.slots(world, collector);
    if (slots.stream().anyMatch(a -> outputs.stream().anyMatch(b -> a.entity() == b.entity())))
      throw new IllegalArgumentException("Choose separate supply and refund stores");
    var inputs = new ArrayList<Integer>();
    for (int i = 0; i < slots.size(); i++) {
      var slot = slots.get(i);
      if (MoatClaims.filledVessel(slot.inventory().getStack(slot.index()), mode)
          && !FactionCustody.reserved(slot.inventory(), slot.index())) inputs.add(i);
    }
    var capacity = new ArrayList<Integer>();
    for (int i = 0; i < outputs.size(); i++) {
      var slot = outputs.get(i);
      if (slot.inventory().getStack(slot.index()).isEmpty()
          && !FactionCustody.reserved(slot.inventory(), slot.index())) capacity.add(i);
    }
    if (inputs.size() < needed)
      throw new IllegalArgumentException("Supply store needs " + needed + " filled "
          + mode.name().toLowerCase(Locale.ROOT) + " buckets; found " + inputs.size());
    if (capacity.size() < needed)
      throw new IllegalArgumentException("Refund store needs " + needed + " empty slots");
    if (journal.ids().size() + journal.reservations().size() + needed > CustodyJournal.LIMIT)
      throw new IllegalArgumentException("Moat custody capacity full; load original stores to finish recovery");
    try {
      for (int n = 0; n < needed; n++) {
        String id = journal.issue();
        var entry = new NbtCompound();
        entry.putString("id", id);
        // Native prepare pins both physical store incarnations and preserves
        // the complete ItemStack codec, including unknown/custom components.
        result.add(entry);
        entry.put("intent", adapter(id).prepare(source, inputs.get(n), collector, capacity.get(n)));
      }
      return result;
    } catch (IOException | RuntimeException ex) {
      for (var e : result) {
        String id = ((NbtCompound)e).getString("id");
        if (journal.reserved(id)) journal.retire(id);
      }
      throw ex;
    }
  }

  void begin(NbtList buckets) throws IOException {
    for (var e : buckets) {
      var entry = (NbtCompound)e; String id = entry.getString("id");
      if (!journal.reserved(id) || journal.get(id) != null)
        throw new IOException("Moat extraction requires a fresh checked issuance");
      NativeCustody.begin(id, entry.getCompound("intent"), journal::put, adapter(id));
    }
  }

  // Prove every source removal independently before ANY public source/flow
  // cell may be admitted. An interrupted partial payment must be returned.
  boolean owned(NbtList buckets) throws IOException {
    boolean complete = true;
    for (var e : buckets) {
      String id = ((NbtCompound)e).getString("id");
      var r = journal.get(id);
      if (r == null) { complete = false; continue; }
      if (!NativeCustody.terminal(r)) NativeStoreCustody.payload(world, r);
      if (r.getString("phase").equals("extract")) {
        NativeCustody.recover(id, r, false, journal::put, adapter(id));
        r = journal.get(id);
      }
      if (!r.getString("phase").equals("owned")) complete = false;
    }
    return complete;
  }

  boolean refund(NbtList buckets, boolean cancelToSource) throws IOException {
    return refund(buckets,cancelToSource,null);
  }

  boolean refund(NbtList buckets, boolean cancelToSource, BlockPos recoveryStore) throws IOException {
    boolean done = true;
    for (var e : buckets) {
      String id = ((NbtCompound)e).getString("id");
      var r = journal.get(id);
      if (r == null) continue; // An unstarted/retired ID is never extracted again.
      if (!NativeCustody.terminal(r)) {
        NativeStoreCustody.payload(world, r); // decode before all recovery writes
        NativeCustody.recover(id, r, cancelToSource, journal::put, adapter(id).moatRecoveryStore(recoveryStore));
        r = journal.get(id);
      }
      if (!NativeCustody.terminal(r)) done = false;
    }
    return done;
  }

  // Caller commits its terminal world-operation phase before invoking cleanup.
  // Receipt cleanup and retirement are idempotent and never create a bucket.
  void retire(NbtList buckets) throws IOException {
    for (var e : buckets) {
      String id = ((NbtCompound)e).getString("id");
      var r = journal.get(id);
      if (r != null) adapter(id).retire(r);
      else if (journal.reserved(id)) journal.retire(id);
    }
  }
}
