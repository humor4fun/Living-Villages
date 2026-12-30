package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;

/**
 * A world edit and the worker's pack are in different native save regions.
 * First seal the real input on its original carrier. The edited chunk owns
 * the operation UUID, so even a replacement air block cannot authorize loot.
 * An uncertain save stops work. Recovery never repeats the world edit.
 */
final class MineCustody {
  private static final String KEY="mineHold";
  private static final String ID="living_villages:mine_edits";
  private static final AttachmentType<NbtCompound> RECEIPTS =
      AttachmentRegistry.createPersistent(Identifier.of(ID), NbtCompound.CODEC);
  private static final Set<ServerWorld> failed=Collections.newSetFromMap(new WeakHashMap<>());
  static void initialize() {}

  static boolean pending(WorkerEntity worker) {
    return worker.work.contains(KEY);
  }

  static NbtCompound ledger(ServerWorld w, BlockPos at) {
    WorkerMining.require(w.isChunkLoaded(at), "Load the original mine chunk to settle its native receipt");
    var saved=((AttachmentTarget)w.getWorldChunk(at)).getAttached(RECEIPTS);
    if (saved==null) return new NbtCompound();
    WorkerMining.require(saved.getSize()<=64,"Preserve the original mine receipt table");
    return saved.copy();
  }

  static void record(ServerWorld w, BlockPos at, NbtCompound entries) throws IOException {
    var chunk=w.getWorldChunk(at);
    ((AttachmentTarget)chunk).setAttached(RECEIPTS,entries);
    chunk.setNeedsSaving(true);
    var proof=NativeStoreCustody.persist(w,at);
    if (!proof.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ID).equals(entries))
      throw new IOException("Missing native mine chunk receipt");
  }

  static void verify(ServerWorld w, WorkerEntity worker) {
    WorkerMining.require(worker.isAlive() && !failed.contains(w),
        "Mine storage paused; preserve worker and chunks, repair storage and restart");
    for (int i=0;i<worker.pack().size();i++)
      WorkerMining.require(!FactionCustody.reserved(worker.pack(),i),"Finish reserved pack work before mining");
  }

  static void seal(ServerWorld w, WorkerEntity worker) throws IOException {
    var saved=RouteEntityIO.persist(w,worker,(name,after)->{});
    if (!saved.getCompound("living_villages:work").equals(worker.work)
        || !saved.getCompound("living_villages:pack").equals(FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager())))
      throw new IOException("Missing exact ore pack or receipt after checked native save");
  }

  static void edit(ServerWorld w,WorkerEntity worker,BlockPos at,BlockState before,
                   BlockState after,ItemStack input,List<ItemStack> drops,boolean wear) {
    edit(w,worker,at,before,after,input,drops,wear,()->{});
  }

  // The native regression cuts this exact path between the two checked saves.
  static void edit(ServerWorld w,WorkerEntity worker,BlockPos at,BlockState before,
                   BlockState after,ItemStack input,List<ItemStack> drops,boolean wear,Runnable afterReceipt) {
    WorkerMining.require(!ClearingToolIssue.busy(worker),"Cancel plot clearing and settle its retained native custody before starting another mine edit");
    verify(w,worker);
    WorkerMining.require(!TreeFelling.owned(w,at)&&WorkerMining.safe(w,worker,at).equals(before)
        &&worker.squaredDistanceTo(Vec3d.ofCenter(at))<=10.24,"Restore the original face within reach");
    var entries=ledger(w,at);
    String owner=worker.getUuidAsString();
    // A completed carrier image can outlive an interrupted retirement.
    // Only its original, now idle carrier may retire that stale UUID.
    WorkerMining.require(!pending(worker) && (entries.containsUuid(owner)||!entries.contains(owner)&&entries.getSize()<64),
        "Preserve existing mine custody before starting another turn");
    var pack=worker.pack();
    int slot=-1;
    for(int i=0;i<pack.size();i++)if(pack.getStack(i)==input)slot=i;
    WorkerMining.require(slot>=0&&!input.isEmpty(),"Original carried supply is missing");
    var beforePack=FactionCustody.inventoryNbt(pack,w.getRegistryManager());
    var plan=new SimpleInventory(pack.size());
    FactionCustody.restore(plan,beforePack,w.getRegistryManager());
    if (wear) plan.getStack(slot).damage(1,worker,net.minecraft.entity.EquipmentSlot.MAINHAND);
    else plan.getStack(slot).decrement(1);
    WorkerMining.require(NativeInventories.add(plan,drops),"Free pack capacity for ore and stone");
    var hold=new NbtCompound();
    hold.putUuid("operation",UUID.randomUUID());
    hold.putString("dimension",w.getRegistryKey().getValue().toString());
    hold.putLong("at",at.asLong());
    hold.put("before",beforePack);
    hold.put("after",FactionCustody.inventoryNbt(plan,w.getRegistryManager()));
    hold.put("source",NbtHelper.fromBlockState(before));
    hold.put("result",NbtHelper.fromBlockState(after));
    hold.putUuid("worker",worker.getUuid());
    try {
      RouteEntityIO.validate(w,worker);
      if(entries.contains(owner)){
        entries.remove(owner);
        record(w,at,entries);
      }
      worker.work.put(KEY,hold);
      pack.setStack(slot,ItemStack.EMPTY);
      hold.put("reserved",FactionCustody.inventoryNbt(pack,w.getRegistryManager()));
      seal(w,worker);
      WorkerMining.require(worker.isAlive() && WorkerMining.safe(w,worker,at).equals(before),
          "Mine face changed after reservation");
      if(!w.setBlockState(at,after,Block.NOTIFY_ALL))
        throw new IllegalArgumentException("Mine edit refused; keep the original face loaded");
      if(!w.getBlockState(at).equals(after))throw new IOException("Inspect changed native mine face");
      entries.putUuid(owner,hold.getUuid("operation"));
      record(w,at,entries);
      afterReceipt.run();
      settle(w,worker,hold,entries,true);
    } catch (IOException error) {
      failed.add(w);
      throw new IllegalArgumentException("Mine save interrupted; preserve original chunks and pack for restart",error);
    }
  }

  static void recover(ServerWorld w, WorkerEntity worker) {
    verify(w,worker);
    WorkerMining.require(pending(worker),"No retained mine receipt");
    var hold=worker.work.getCompound(KEY);
    WorkerMining.require(hold.containsUuid("operation")&&hold.containsUuid("worker")&&hold.getUuid("worker").equals(worker.getUuid())&&hold.contains("at",4)&&hold.contains("reserved",10)
        &&hold.contains("before",10)&&hold.contains("after",10)&&hold.contains("source",10)&&hold.contains("result",10),
        "Preserve unsupported mine journal");
    WorkerMining.require(hold.getString("dimension").equals(w.getRegistryKey().getValue().toString()),
        "Restore the original mine dimension");
    var at=BlockPos.fromLong(hold.getLong("at"));
    var entries=ledger(w,at);
    String owner=worker.getUuidAsString();
    boolean paid=entries.containsUuid(owner)&&entries.getUuid(owner).equals(hold.getUuid("operation"));
    WorkerMining.require(paid||!entries.contains(owner),"Different operation owns the mine face");
    WorkerMining.require(NbtHelper.fromBlockState(w.getBlockState(at)).equals(hold.getCompound(paid?"result":"source")),
        "Mine cell changed while interrupted; preserve the original pack and terrain");
    try {
      if (paid) record(w,at,entries);
      settle(w,worker,hold,entries,paid);
    } catch(IOException error) {
      failed.add(w);
      throw new IllegalArgumentException("Mine recovery needs original storage and a restart",error);
    }
  }

  private static void settle(ServerWorld w, WorkerEntity worker, NbtCompound hold,
                             NbtCompound entries, boolean paid) throws IOException {
    var lookup=w.getRegistryManager();
    WorkerMining.require(worker.isAlive()&&FactionCustody.inventoryNbt(worker.pack(),lookup).equals(hold.getCompound("reserved")),
        "Restore the original reserved pack; other items are preserved");
    FactionCustody.restore(worker.pack(),hold.getCompound(paid?"after":"before"),lookup);
    if (paid) WorkerMining.receipt(worker,BlockPos.fromLong(hold.getLong("at")),hold.getCompound("result"));
    worker.work.remove(KEY);
    seal(w,worker);
    if (paid) {
      entries.remove(worker.getUuidAsString());
      record(w,BlockPos.fromLong(hold.getLong("at")),entries);
    }
  }

  private MineCustody() {}
}
