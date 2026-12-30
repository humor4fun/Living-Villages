package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Source-first native producer. Player controls remain gated until native recovery gates pass. */
final class ClearingHarvest {
  static final boolean VERIFIED = false;
  static final class Wait extends IOException { Wait(String reason) { super(reason); } }
  static final String PENDING = "Native clearing verification pending; no destructive work has started";
  private final ServerWorld world;
  private final ClearingJournal journal;
  private final CustodyJournal.IOHook hook;
  private boolean failed;

  ClearingHarvest(ServerWorld world, ClearingJournal journal, CustodyJournal.IOHook hook) throws IOException {
    this.world = world; this.journal = journal; this.hook = hook;
    ClearingToolIssue.reservations(world, journal);ClearingRecovery.install(world,journal);
  }

  String begin(UUID order, WorkerEntity worker, BlockPos source, String expected,
      BlockPos output, Class<? extends Item> toolType) throws IOException {
    requireThread();
    requireMineIdle(worker);
    if(ClearingRecovery.pending(world))throw new Wait("Reconcile retained private native afterimages before another harvest");
    if (!RouteNativeCustody.packAvailable(worker)) throw new Wait("Native route custody holds this worker pack");
    if (worker.getWorld() != world || !worker.isAlive() || worker.isRemoved() || !Set.of("miner", "lumberjack").contains(worker.role()))
      throw new IOException("Assign a living loaded Miner or Lumberjack");
    if (!world.isChunkLoaded(source) || !NativeCatalog.encode(world.getBlockState(source)).equals(expected)
        || world.getBlockEntity(source) != null || ClearingProtection.placedAt(world, source))
      throw new IOException("Frozen harvest face changed or is player-owned");
    if(!worker.role().equals(toolType==AxeItem.class?"lumberjack":"miner"))throw new IOException("Assign the frozen cell’s correct equipped Miner or Lumberjack");
    var state = world.getBlockState(source);
    safeFace(world, worker, source);
    // The actual empty destination is reserved before debit; a living worker walks
    // the checked return route before public admission instead of an eight-block plot cut.
    int slot = -1;
    for (int i = 0; i < worker.pack().size(); i++) {
      var tool = worker.pack().getStack(i);
      if (!FactionCustody.reserved(worker.pack(), i) && toolType.isInstance(tool.getItem())
          && (!tool.isDamageable() || tool.getDamage() < tool.getMaxDamage())
          && (!state.isToolRequired() || tool.isSuitableFor(state))) { slot = i; break; }
    }
    if (slot < 0) throw new IOException("Supply an intact real " + toolType.getSimpleName() + " of the correct harvest tier");
    var destination = ClearingStoreAdmission.address(world, output);
    var original=NativeStoreCustody.persist(world,source);
    if(!GraveDisk.chunk(world,new ChunkPos(source),false).equals(original))throw new IOException("Original native source preimage did not survive force/readback");
    var id = journal.issue(order, worker.getUuid(),
        new ClearingJournal.BlockPosData(source.asLong(), expected), slot,
        (NbtCompound) worker.pack().getStack(slot).encode(world.getRegistryManager()), destination);
    ClearingToolIssue.reservations(world, journal);
    return id;
  }

  private static void requireMineIdle(WorkerEntity worker)throws Wait {
    if(MineCustody.pending(worker))throw new Wait("Finish the retained Miner order before a new clearing tool or source debit; original journals are preserved");
    if(WorkerMining.ordered(worker))throw new Wait("Finish or explicitly clear the old Miner order before plot clearing");
    if(worker.work.getBoolean("timberDelivery")||worker.work.contains("renewRoot"))throw new Wait("Complete the timber delivery and Arborist request before plot clearing");
  }

  static void safeFace(ServerWorld w, WorkerEntity worker, BlockPos at) throws IOException {
    if(worker.getWorld()!=w||!worker.isAlive()||worker.isRemoved()||!Set.of("miner","lumberjack").contains(worker.role()))throw new Wait("Load the living equipped clearing worker before native action");
    safeSource(w,worker,at);
    if(!ClearingApproach.visibleNow(w,worker,at))throw new Wait("Reach an exposed native face with line of sight; preserve occupied supports and provide dry supported headroom");
  }
  static void safeSource(ServerWorld w,WorkerEntity worker,BlockPos at)throws IOException {
    safeSource(w,worker,at,false);
  }
  static void safeSource(ServerWorld w,WorkerEntity worker,BlockPos at,boolean approaching)throws IOException {
    if(!w.isChunkLoaded(at)||at.getY()<=w.getBottomY()||!w.getBlockState(at).getFluidState().isEmpty()||w.getBlockEntity(at)!=null)throw new Wait("Load a dry frozen face above the world floor");
    if(!ClearingProtection.natural(w,at))throw new Wait(ClearingProtection.unknown(at));
    safeOwnership(w,worker,at);
    if(ClearingApproach.supportOccupied(w,at,approaching?worker:null))throw new Wait("Move living occupants off this support before excavation");
    for(Direction d:Direction.values()){var p=at.offset(d);if(!w.isChunkLoaded(p)||!w.getBlockState(p).getFluidState().isEmpty()||w.getBlockState(p).getBlock() instanceof FallingBlock)throw new Wait("Harvest stops before liquids, loose material or unloaded neighbors");}
  }

  static void safeOwnership(ServerWorld w,WorkerEntity worker,BlockPos at)throws IOException {
    String structure=ClearingProtection.structureReason(w,at);if(structure!=null)throw new Wait(structure);
    com.google.gson.JsonObject own=null;
    for(var value:SettlementState.get(w).towns){var town=value.getAsJsonObject();if(town.get("id").getAsString().equals(worker.settlement()))own=town;}
    if(FactionCustody.removalPending(w,at)||SettlementRuntime.protectedAt(w,at,own)||MachineBlockEntity.protectedAt(w,at)||WorkerEngine.sites(w,at,worker))throw new Wait("Player/foreign building, equipment or another crew protects the work face");
  }

  private void requireThread() throws IOException {
    if (failed || !journal.healthy() || !world.getServer().isOnThread()) throw new IOException("Clearing IO failed or thread unavailable; preserve journals and restart after repair");
  }

  private void qualifyAccess(String id,WorkerEntity worker,net.minecraft.util.math.BlockPos source)throws IOException {
    var r=journal.get(id);var status=ClearingAccess.prepare(world,worker,r.getUuid("order"),journal,source,BlockPos.fromLong(r.getCompound("output").getLong("pos")));
    if(status!=ClearingAccess.Status.READY)throw new Wait(status==ClearingAccess.Status.CHECKING?"Checking safe return and remaining work before native debit":"Keep this support; restore remaining access or cancel to settle the original tool");
  }
  private void requireAccess(String id,WorkerEntity worker,BlockPos source)throws Wait {
    var r=journal.get(id);ClearingAccess.requireReady(world,worker,r.getUuid("order"),journal,source,BlockPos.fromLong(r.getCompound("output").getLong("pos")));
  }

  /** One bounded physical phase. Restart never blindly repeats source removal or rerolls loot. */
  void step(String id, boolean cancel, boolean restart) throws IOException {
    requireThread();
    // An interrupted cancellation commit can outlive the caller's town/JSON save.
    // Reopened native authority must stop new work even if that caller says false.
    cancel=journal.requestCancellation(id,cancel);
    var r = journal.get(id);
    try {
      var source = BlockPos.fromLong(r.getLong("source"));
      var assigned=world.getEntity(r.getUuid("worker"));
      if(!cancel&&!r.getBoolean("cancelRequested")&&!r.getBoolean("departed")&&Set.of("issued","tool","evaluated").contains(r.getString("phase"))&&assigned instanceof WorkerEntity worker&&worker.isAlive()
          &&!worker.role().equals(decode(r.getCompound("tool")).getItem() instanceof AxeItem?"lumberjack":"miner"))throw new Wait("Restore the original equipped clearing role or cancel to settle native custody");
      switch (r.getString("phase")) {
        case "issued" -> {
          var outcome = ClearingToolIssue.recover(world, id, journal);
          if (outcome == ClearingToolIssue.Outcome.PRIVATE) return;
          if (outcome == ClearingToolIssue.Outcome.UNAVAILABLE) throw new Wait("Native tool issuance participant unavailable; load its retained region before settlement");
          var actor = world.getEntity(r.getUuid("worker"));
          if (cancel || r.getBoolean("departed") || actor instanceof WorkerEntity dead && !dead.isAlive()) {
            r.putString("phase", "aborted"); journal.put(id, r); ClearingToolIssue.reservations(world, journal); return;
          }
          if (!(actor instanceof WorkerEntity worker)) throw new Wait("Load original equipped worker");
          safeFace(world,worker,source);qualifyAccess(id,worker,source); // No native tool debit from an unsafe/occluded stand.
          if(!NativeCatalog.encode(world.getBlockState(source)).equals(r.getString("before"))||ClearingProtection.placedAt(world,source))throw new Wait("Frozen face changed before tool issuance; cancel safely");
          requireMineIdle(worker);
          String issuedRole=worker.role();
          ClearingToolIssue.issue(world, worker, id, journal, (name,after)->{
            hook.boundary(name,after);
            requireMineIdle(worker);
            if(!worker.role().equals(issuedRole))throw new Wait("Assigned clearing role changed during native tool proof");
            safeFace(world,worker,source);requireAccess(id,worker,source);if(!NativeCatalog.encode(world.getBlockState(source)).equals(journal.get(id).getString("before")))throw new Wait("Frozen target changed at private tool proof boundary");
          });
        }
        case "tool" -> {
          var actor = world.getEntity(r.getUuid("worker"));
          if (cancel || r.getBoolean("departed") || actor instanceof WorkerEntity dead && !dead.isAlive()) {
            r.putBoolean("harvested", false); r.putString("phase", "settling"); journal.put(id, r); return;
          }
          if (!(actor instanceof WorkerEntity)) throw new Wait("Assigned worker unloaded; load it or cancel to settle the private tool");
          requireMineIdle((WorkerEntity)actor);
          safeFace(world, (WorkerEntity) actor, source);qualifyAccess(id,(WorkerEntity)actor,source);
          var before = NativeCatalog.state(r.getString("before"));
          if (!world.getBlockState(source).equals(before) || ClearingProtection.placedAt(world, source))
            throw new Wait("Source changed after tool issuance; cancel to return the private tool");
          var owned = decode(r.getCompound("tool"));
          r.put("rewards", ClearingAfterimage.rewards(world, source, before, owned, (WorkerEntity) actor));
          r.putString("phase", "evaluated"); journal.put(id, r); // Random loot and wear evaluated ONCE.
        }
        case "evaluated" -> {
          if (!world.isChunkLoaded(source)) throw new Wait("Load frozen source chunk to inspect its receipt");
          if (r.getBoolean("attempted") && ClearingRecovery.recoverSource(world,id,source,NativeCatalog.state(r.getString("before")),r.getCompound("rewards"))) {
            verifySource(id, r); r.putBoolean("harvested", true); r.putString("phase", "source"); journal.put(id, r); return;
          }
          var currentActor=world.getEntity(r.getUuid("worker"));
          if (cancel||r.getBoolean("departed")||currentActor instanceof WorkerEntity dead&&!dead.isAlive()) {
            // No source debit survived; return the original privately issued tool. Tool remains privately owned;
            // return its ORIGINAL pre-wear payload, with no guessed harvest.
            r.putBoolean("harvested", false); r.putString("phase", "settling"); journal.put(id, r); return;
          }
          if(r.getBoolean("attempted")&&!ClearingRecovery.originalSource(world,source,NativeCatalog.state(r.getString("before"))))throw new Wait("Native source preimage changed; cancel without overwriting foreign edits");
          var actor = world.getEntity(r.getUuid("worker"));
          if (!(actor instanceof WorkerEntity worker) || !worker.isAlive()) throw new Wait("Assigned worker dead/unloaded; cancel to settle the issued tool");
          requireMineIdle(worker);
          safeFace(world, worker, source);qualifyAccess(id,worker,source);
          if (ClearingProtection.placedAt(world, source)) throw new Wait("Player replaced the work face; cancel without overwriting it");
          // Capacity is real and checked BEFORE accepting the terrain debit, even though
          // player interference can subsequently make settlement wait for fresh capacity.
          var payloads = payloads(r, true);
          var pinned = output(r.getCompound("output"));
          if(!r.contains("capacity",9)) {
            var slots=new NbtList();int required=payloads.size()+1;
            for(int slot=0;slot<pinned.inventory().size()&&slots.size()<required;slot++)if(pinned.inventory().getStack(slot).isEmpty()&&!FactionCustody.reserved(pinned.inventory(),slot)) {
              var address=r.getCompound("output").copy();address.putInt("slot",slot);address.putInt("index",slots.size());slots.add(address);
            }
            if(slots.size()!=required)throw new Wait("Output needs "+required+" empty real slots including safe tool cancellation capacity");
            r.put("capacity",slots);journal.put(id,r);
          }
          pinned=output(r.getCompound("output"));
          for(var raw:r.getList("capacity",10)){var held=(NbtCompound)raw;if(!pinned.inventory().getStack(held.getInt("slot")).isEmpty())throw new Wait("Reserved output changed before native debit; withdraw the foreign item or cancel");}
          var heldSlots=r.getList("capacity",10).copy();var destination=r.getCompound("output").copy();
          String harvestRole=worker.role();
          CustodyJournal.IOHook checked=(name,after)->{
            hook.boundary(name,after);
            requireMineIdle(worker);
            if(!worker.role().equals(harvestRole)||!worker.isAlive()||worker.isRemoved()||worker.getWorld()!=world||!world.isChunkLoaded(worker.getBlockPos()))throw new Wait("Assigned worker changed during native source proof");
            ClearingRecovery.owned(id,()->{safeFace(world,worker,source);return null;});requireAccess(id,worker,source);
            if(name.equals("write")&&!after) {
              var feet=worker.getBlockPos();if(!world.getBlockState(feet.down()).isSolidBlock(world,feet.down())||!world.getBlockState(feet).getCollisionShape(world,feet).isEmpty()||!world.getBlockState(feet.up()).getCollisionShape(world,feet.up()).isEmpty())throw new Wait("Worker access changed before native debit");
              var actual=output(destination);for(var raw:heldSlots)if(!actual.inventory().getStack(((NbtCompound)raw).getInt("slot")).isEmpty())throw new Wait("Reserved native output was interfered with before source debit");
            }
          };
          r.putBoolean("attempted", true); journal.put(id, r);
          ClearingAfterimage.commit(world, id, source, NativeCatalog.state(r.getString("before")), r.getCompound("rewards"), checked);
          r=journal.get(id);r.putBoolean("harvested", true); r.putString("phase", "source"); journal.put(id, r);
        }
        case "source" -> {
          verifySource(id, r); r.putString("phase", "settling"); journal.put(id, r);
        }
        case "settling" -> {
          // Retained escrow is not public stock. Carry it along a checked existing
          // route to the real reserved store. Death/cancel still settles custody.
          if(r.getBoolean("harvested")&&!cancel&&!r.getBoolean("cancelRequested")&&!r.getBoolean("departed")) {
            var actor=world.getEntity(r.getUuid("worker"));
            if(!(actor instanceof WorkerEntity worker))throw new Wait("Load original carrier to return retained harvest to storage");
            if(worker.isAlive()&&!ClearingFrontier.delivery(world,worker,id,BlockPos.fromLong(r.getCompound("output").getLong("pos"))))throw new Wait("Returning retained harvest by a loaded supported route; restore access to the reserved store");
          }
          var items = payloads(r, r.getBoolean("harvested"));
          int cursor = r.getInt("admitted");
          if (cursor >= items.size()) {
            var tool = remainingTool(r);
            if (!r.getBoolean("toolSettled")) {
              if (tool.isEmpty() || ClearingToolIssue.returnTool(world, id, journal, tool, hook)) {
                r = journal.get(id); r.putBoolean("toolSettled", true); journal.put(id, r); return;
              }
              // Dead/removed worker or occupied original slot: use the same checked public
              // recipient as loot. A separate stable ID prevents tool/loot index collisions.
              settleTool(id, r, tool); return;
            }
            r.putString("phase", "done"); journal.put(id, r); return;
          }
          ItemStack exact = items.get(cursor);
          var proof = new NbtCompound(); proof.putString("operation", id); proof.putInt("index", cursor);
          proof.put("payload", exact.encode(world.getRegistryManager()));
          String credit = id + ":" + cursor;
          var pinned = r.getCompound("output"); var at = BlockPos.fromLong(pinned.getLong("pos"));
          if (ClearingStoreAdmission.received(world, at, credit, proof)) {
            // Prove the actual retained chunk receipt even if the result was collected.
            var saved = NativeStoreCustody.persist(world, at);
            if (!saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).getCompound(credit).equals(proof))
              throw new IOException("Saved collected admission receipt missing");
            r.putInt("admitted", cursor + 1); r.remove("admission"); journal.put(id, r); return;
          }
          var slot = output(pinned);
          NbtCompound address = null;
          for (int i = 0; i < slot.inventory().size(); i++)
            if (slot.inventory().getStack(i).isEmpty() && available(id,slot.inventory(),i)) { address = pinned.copy(); address.putInt("slot", i); break; }
          if (address == null) throw new Wait("Output full; free an empty slot to settle retained harvest/tool");
          r.put("admission", address); journal.put(id, r);
          ClearingStoreAdmission.admit(world, credit, address, exact, proof, hook);
        }
        case "done", "aborted" -> { /* Bounded terminal history retained until checked retirement. */ }
        default -> throw new IOException("Unsupported clearing phase; preserve WAL");
      }
    } catch (Wait ex) { throw ex;
    } catch (IOException | RuntimeException ex) {
      // Public controls are gated while lifecycle/restart/retirement validation is pending.
      // No subsequent speculative source/credit attempt is allowed after an uncertain IO.
      failed = true; throw ex;
    }
  }

  private boolean available(String id,net.minecraft.inventory.Inventory inventory,int slot)throws IOException{return ClearingRecovery.owned(id,()->!FactionCustody.reserved(inventory,slot));}

  private NativeStoreCustody.Slot output(NbtCompound address) throws Wait {
    try { return new NativeStoreCustody(world, "unused", ServiceCustody.journal(world)).slot(address); }
    catch (IllegalArgumentException unavailable) { throw new Wait(unavailable.getMessage()); }
  }

  private List<ItemStack> payloads(NbtCompound r, boolean harvested) throws IOException {
    var result = new ArrayList<ItemStack>();
    if (harvested) {
      for (var raw : r.getCompound("rewards").getList("loot", 10)) result.add(decode((NbtCompound) raw));

    }
    return result;
  }


  private ItemStack remainingTool(NbtCompound r) throws IOException {
    if (!r.getBoolean("harvested")) return decode(r.getCompound("tool"));
    return r.getCompound("rewards").contains("toolAfter", 10) ? decode(r.getCompound("rewards").getCompound("toolAfter")) : ItemStack.EMPTY;
  }

  private void settleTool(String id, NbtCompound r, ItemStack exact) throws IOException {
    String credit = id + ":tool"; var at = BlockPos.fromLong(r.getCompound("output").getLong("pos"));
    var proof = new NbtCompound(); proof.putString("operation", id); proof.putString("kind", "tool"); proof.put("payload", exact.encode(world.getRegistryManager()));
    if (ClearingStoreAdmission.received(world, at, credit, proof)) {
      var physical = GraveDisk.chunk(world, new ChunkPos(at), false);
      if (!physical.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).getCompound(credit).equals(proof))
        throw new IOException("Forced native tool recipient receipt differs");
      r.putBoolean("toolSettled", true); r.putBoolean("toolInOutput", true); journal.put(id, r); return;
    }
    var pinned = r.getCompound("output"); var store = output(pinned);
    for (int slot = 0; slot < store.inventory().size(); slot++) {
      if (!store.inventory().getStack(slot).isEmpty() || !available(id,store.inventory(),slot)) continue;
      var address = pinned.copy(); address.putInt("slot", slot);
      r.put("toolAdmission",address.copy());r.put("toolAdmissionPayload",exact.encode(world.getRegistryManager()));journal.put(id,r);
      ClearingStoreAdmission.admit(world, credit, address, exact, proof, hook); return;
    }
    throw new Wait("Free an output slot to return the exact retained tool from the departed worker");
  }

  private ItemStack decode(NbtCompound raw) throws IOException {
    var item = ItemStack.fromNbt(world.getRegistryManager(), raw).orElseThrow();
    if (item.isEmpty() || item.getCount() > item.getMaxCount() || !item.encode(world.getRegistryManager()).equals(raw)) throw new IOException("Unsupported opaque native payload; retain custody");
    return item;
  }

  private void verifySource(String id, NbtCompound r) throws IOException {
    var at = BlockPos.fromLong(r.getLong("source"));
    if (!world.isChunkLoaded(at)) throw new Wait("Load original source escrow chunk");
    var saved=ClearingRecovery.disk(world,at);
    var receipt = ClearingAfterimage.escrow(saved).getCompound(id);
    var expected = r.getCompound("rewards").copy();
    expected.putLong("source", at.asLong()); expected.put("before", NbtHelper.fromBlockState(NativeCatalog.state(r.getString("before")))); expected.putInt("version", 1);
    if (!receipt.equals(expected)) throw new IOException("Source escrow/receipt differs; never overwrite terrain or replay output");
  }

  /** Bounded terminal maintenance. Receipts retire only after every public credit is terminal. */
  void retire(String id) throws IOException {
    requireThread(); var r = journal.get(id);
    if (!Set.of("done", "aborted").contains(r.getString("phase"))) throw new Wait("Settle native harvest before retiring history");
    if (r.getBoolean("harvested")) {
      var expected = r.getCompound("rewards").copy(); var at = BlockPos.fromLong(r.getLong("source"));
      expected.putLong("source", at.asLong()); expected.put("before", NbtHelper.fromBlockState(NativeCatalog.state(r.getString("before")))); expected.putInt("version", 1);
      cleanup(at, ClearingAfterimage.ID, ClearingAfterimage.ESCROW, id, expected);
    }
    if (r.getString("phase").equals("done")) {
      var items = payloads(r, r.getBoolean("harvested")); var at = BlockPos.fromLong(r.getCompound("output").getLong("pos"));
      for (int i = 0; i < items.size(); i++) {
        var proof = new NbtCompound(); proof.putString("operation", id); proof.putInt("index", i); proof.put("payload", items.get(i).encode(world.getRegistryManager()));
        cleanup(at, ClearingStoreAdmission.ID, ClearingStoreAdmission.RECEIPTS, id + ":" + i, proof);
      }
    }
    if (r.getBoolean("toolInOutput")) {
      var proof = new NbtCompound(); proof.putString("operation", id); proof.putString("kind", "tool"); proof.put("payload", remainingTool(r).encode(world.getRegistryManager()));
      cleanup(BlockPos.fromLong(r.getCompound("output").getLong("pos")), ClearingStoreAdmission.ID, ClearingStoreAdmission.RECEIPTS, id + ":tool", proof);
    }
    r.putBoolean("receiptsRetired", true); journal.put(id, r);
    journal.retire(id); ClearingToolIssue.reservations(world, journal);
  }

  private void cleanup(BlockPos at, String namespace, net.fabricmc.fabric.api.attachment.v1.AttachmentType<NbtCompound> type,
      String id, NbtCompound proof) throws IOException {
    if (!world.isChunkLoaded(at)) throw new Wait("Load original receipt chunks to renew bounded clearing capacity");
    var chunk = world.getWorldChunk(at); var baseline = net.minecraft.world.ChunkSerializer.serialize(world, chunk);
    var attachments = baseline.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
    var all = attachments.getCompound(namespace).copy();
    if (all.contains(id) && !all.getCompound(id).equals(proof)) throw new IOException("Retirement receipt differs; preserve foreign metadata");
    all.remove(id); attachments.put(namespace, all);
    var snapshot = baseline.copy(); snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY, attachments);
    if (!NativeStoreCustody.persistSnapshot(world, at, snapshot, ClearingAfterimage.unchanged(world, at, baseline, hook)).equals(snapshot)) throw new IOException("Receipt retirement readback differs");
    if (!net.minecraft.world.ChunkSerializer.serialize(world, chunk).equals(baseline)) throw new IOException("Receipt chunk changed during retirement proof");
    ((AttachmentTarget) chunk).setAttached(type, all);
    chunk.setNeedsSaving(true);
  }
}
