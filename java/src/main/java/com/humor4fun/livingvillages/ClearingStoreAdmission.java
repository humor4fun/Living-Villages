package com.humor4fun.livingvillages;

import java.io.IOException;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkSerializer;

/** Clearing producer credits use the actual checked custody image builder, with their own receipts. */
final class ClearingStoreAdmission {
  static final String ID = "living_villages:clearing_admissions";
  static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ID), NbtCompound.CODEC);

  static void initialize() {}

  static boolean received(ServerWorld w, BlockPos at, String id, NbtCompound proof) throws IOException {
    if (!w.isChunkLoaded(at)) throw new ClearingHarvest.Wait("Load original admission chunk");
    ClearingRecovery.recoverOutput(w,id);
    var all = ((AttachmentTarget) w.getWorldChunk(at)).getAttached(RECEIPTS);
    if (all == null || !all.contains(id)) return false;
    if (!all.getCompound(id).equals(proof)) throw new IOException("Admission receipt differs; preserve native data");
    return true;
  }

  static NbtCompound address(ServerWorld w, BlockPos at) throws IOException {
    var slots = NativeStoreCustody.slots(w, at);
    // Establish an actual persistent physical store incarnation through the existing adapter.
    var adapter = new NativeStoreCustody(w, "unused", ServiceCustody.journal(w));
    for (var slot : slots) if (slot.inventory().getStack(slot.index()).isEmpty()
        && !FactionCustody.reserved(slot.inventory(), slot.index())) {
      var address = adapter.address(slot);
      NativeStoreCustody.persist(w, slot.entity().getPos());
      return address;
    }
    throw new IOException("Output needs an empty real chest/barrel slot");
  }

  static void admit(ServerWorld w, String id, NbtCompound address, ItemStack exact,
      NbtCompound proof, CustodyJournal.IOHook hook) throws IOException {
    ClearingRecovery.owned(proof.getString("operation"),()->{admitOwned(w,id,address,exact,proof,hook);return null;});
  }
  private static void admitOwned(ServerWorld w,String id,NbtCompound address,ItemStack exact,NbtCompound proof,CustodyJournal.IOHook hook)throws IOException {
    if (!w.getServer().isOnThread()) throw new IOException("Admission requires server thread");
    var adapter = new NativeStoreCustody(w, "unused", ServiceCustody.journal(w));
    var slot = adapter.slot(address);
    var at = slot.entity().getPos();
    if (received(w, at, id, proof)) return; // Collected physical output never replays.
    if (!slot.inventory().getStack(slot.index()).isEmpty()
        || FactionCustody.reserved(slot.inventory(), slot.index())
        || exact.getCount() > slot.inventory().getMaxCount(exact)) throw new IOException("Output changed or full; retain exact private harvest");
    var baseline = ClearingRecovery.raw(()->ChunkSerializer.serialize(w, w.getWorldChunk(at)));
    var snapshot = NativeStoreCustody.creditImage(w, at, baseline, slot.index(), exact, ID, id, proof);
    ClearingRecovery.output(w,id,at,address,exact,proof);NbtCompound saved;
    try{saved=NativeStoreCustody.persistSnapshot(w, at, snapshot, ClearingAfterimage.unchanged(w, at, baseline, hook));}finally{ClearingRecovery.written(w,id);}
    ClearingAfterimage.unchanged(w,at,baseline,hook).boundary("collector-forced-proof",false);
    if (!GraveDisk.chunk(w, new ChunkPos(at), false).equals(snapshot)) throw new IOException("Forced native region bytes differ from clearing afterimage");
    ClearingAfterimage.unchanged(w,at,baseline,hook).boundary("collector-forced-proof",true);
    if (!saved.equals(snapshot)) throw new IOException("Output native afterimage readback differs");
    if (!ClearingRecovery.raw(()->ChunkSerializer.serialize(w, w.getWorldChunk(at))).equals(baseline)) throw new IOException("Output chunk changed during proof; restart before reconciliation");
    // The credit receipt is physical chunk metadata, surviving item collection or a broken store.
    var receipts = snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ID);
    ((AttachmentTarget) w.getWorldChunk(at)).setAttached(RECEIPTS, receipts.copy());
    slot.inventory().setStack(slot.index(), exact.copy());
    slot.inventory().markDirty();ClearingRecovery.published(w,id);
  }

  private ClearingStoreAdmission() {}
}
