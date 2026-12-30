package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.storage.StorageIoWorker;

/** Same-live recovery of a private native write; ordinary saves cannot erase an accepted result. */
public final class ClearingRecovery {
  private record Pending(BlockPos at,BlockState before,NbtCompound rewards,NbtCompound address,ItemStack item,NbtCompound receipt,boolean restored) {}
  private static final Map<ServerWorld,Set<String>> WRITING=new WeakHashMap<>();
  private static final Map<ServerWorld,Map<String,Pending>> PENDING=new WeakHashMap<>();
  private static final Map<ServerWorld,ClearingJournal> AUTHORITIES=new WeakHashMap<>();
  private static final ThreadLocal<String> OWNER=new ThreadLocal<>();
  @FunctionalInterface interface IOCall<T>{T run()throws IOException;}
  static <T>T owned(String id,IOCall<T> call)throws IOException{var old=OWNER.get();OWNER.set(id);try{return call.run();}finally{OWNER.set(old);}}
  private static final ThreadLocal<Boolean> RAW=ThreadLocal.withInitial(()->false);
  private static final ThreadLocal<BlockPos> PUBLISH=new ThreadLocal<>();
  static NbtCompound raw(Supplier<NbtCompound> call){boolean previous=RAW.get();RAW.set(true);try{return call.get();}finally{RAW.set(previous);}}
  static void source(ServerWorld w,String id,BlockPos at,BlockState before,NbtCompound rewards){WRITING.computeIfAbsent(w,key->new HashSet<>()).add(id);PENDING.computeIfAbsent(w,key->new HashMap<>()).put(id,new Pending(at.toImmutable(),before,rewards.copy(),null,null,null,false));}
  static void output(ServerWorld w,String id,BlockPos at,NbtCompound address,ItemStack item,NbtCompound receipt){WRITING.computeIfAbsent(w,key->new HashSet<>()).add(id);PENDING.computeIfAbsent(w,key->new HashMap<>()).put(id,new Pending(at.toImmutable(),null,null,address.copy(),item.copy(),receipt.copy(),false));}
  static void written(ServerWorld w,String id){var writing=WRITING.get(w);if(writing!=null)writing.remove(id);}
  static void published(ServerWorld w,String id){written(w,id);var all=PENDING.get(w);if(all!=null)all.remove(id);}
  static void install(ServerWorld w,ClearingJournal journal) throws IOException {
    AUTHORITIES.put(w,journal);var all=PENDING.computeIfAbsent(w,key->new HashMap<>());
    for(String id:journal.ids()) {
      var r=journal.get(id);var at=BlockPos.fromLong(r.getLong("source"));
      if(r.getString("phase").equals("evaluated")&&r.getBoolean("attempted"))all.putIfAbsent(id,new Pending(at,NativeCatalog.state(r.getString("before")),r.getCompound("rewards").copy(),null,null,null,true));
      if(r.getString("phase").equals("settling")&&r.contains("admission",10)) {
        int index=r.getInt("admitted");var loot=r.getCompound("rewards").getList("loot",10);
        if(index<loot.size()){
          var item=ItemStack.fromNbt(w.getRegistryManager(),loot.getCompound(index)).orElseThrow();var proof=new NbtCompound();proof.putString("operation",id);proof.putInt("index",index);proof.put("payload",item.encode(w.getRegistryManager()));
          var address=r.getCompound("admission");all.putIfAbsent(id+":"+index,new Pending(BlockPos.fromLong(address.getLong("pos")),null,null,address.copy(),item,proof,true));
        }
      }
      if(r.getString("phase").equals("settling")&&r.contains("toolAdmission",10)&&!r.getBoolean("toolSettled")) {
        var item=ItemStack.fromNbt(w.getRegistryManager(),r.getCompound("toolAdmissionPayload")).orElseThrow();var proof=new NbtCompound();proof.putString("operation",id);proof.putString("kind","tool");proof.put("payload",item.encode(w.getRegistryManager()));
        var address=r.getCompound("toolAdmission");all.putIfAbsent(id+":tool",new Pending(BlockPos.fromLong(address.getLong("pos")),null,null,address.copy(),item,proof,true));
      }
    }
  }
  static boolean originalSource(ServerWorld w,BlockPos at,BlockState expected) throws IOException {
    var physical=disk(w,at);
    try{ClearingAfterimage.remove(physical,at,NbtHelper.fromBlockState(expected));return w.getBlockState(at).equals(expected)&&!ClearingProtection.placedAt(w,at)&&w.getBlockEntity(at)==null;}
    catch(IOException foreign){return false;}
  }
  static boolean pending(ServerWorld w){return !PENDING.getOrDefault(w,Map.of()).isEmpty();}
  static NbtCompound disk(ServerWorld w,BlockPos at) throws IOException {
    try{((StorageIoWorker)w.getChunkManager().getChunkIoWorker()).completeAll(true).join();}
    catch(java.util.concurrent.CompletionException ex){throw new IOException("Native chunk queue did not drain; preserve pending clearing image",ex);}
    return GraveDisk.chunk(w,new ChunkPos(at),false);
  }
  static boolean publishAir(ServerWorld w,BlockPos at) {
    var previous=PUBLISH.get();PUBLISH.set(at);try{return w.setBlockState(at,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);}finally{PUBLISH.set(previous);}
  }
  public static boolean mayChange(ServerWorld w,BlockPos at) { return mayChange(w,null,at); }
  public static boolean mayChange(net.minecraft.world.chunk.WorldChunk chunk,BlockPos at) {
    return !(chunk.getWorld() instanceof ServerWorld w)||mayChange(w,chunk,at);
  }
  private static boolean mayChange(ServerWorld w,net.minecraft.world.chunk.WorldChunk chunk,BlockPos at) {
    if(at.equals(PUBLISH.get()))return true;
    var authority=AUTHORITIES.get(w);if(authority!=null&&!authority.capacity(at.asLong(),-1).isEmpty())return false;
    var all=PENDING.get(w);if(all==null)return true;
    for(var e:all.entrySet())if(e.getValue().at.equals(at)&&!e.getKey().equals(OWNER.get())&&!(chunk==null?publicReceipt(w,e.getKey(),e.getValue()):publicReceipt(chunk,e.getKey(),e.getValue())))return false;
    return true;
  }
  static boolean reserved(net.minecraft.inventory.Inventory inventory,int slot) {
    if(!(inventory instanceof net.minecraft.block.entity.BlockEntity block)||!(block.getWorld() instanceof ServerWorld w))return false;
    var journal=AUTHORITIES.get(w);if(journal==null)return false;
    // A foreign item which arrived before the reservation committed remains withdrawable.
    if(!inventory.getStack(slot).isEmpty())return false;
    for(var capacity:journal.capacity(block.getPos().asLong(),slot)) {
      if(capacity.owner().equals(OWNER.get()))continue;
      var receipts=((AttachmentTarget)w.getWorldChunk(block.getPos())).getAttached(ClearingStoreAdmission.RECEIPTS);
      String credit=capacity.owner()+":"+(capacity.proof().contains("kind")?"tool":Integer.toString(capacity.proof().getInt("index")));
      if(receipts==null||!receipts.getCompound(credit).equals(capacity.proof()))return true;
    }
    return false;
  }
  private static boolean publicReceipt(ServerWorld w,String id,Pending p) {
    if(!w.isChunkLoaded(p.at))return false;
    return publicReceipt(w.getWorldChunk(p.at),id,p);
  }
  static boolean exactPublicReceipt(NbtCompound all,String id,NbtCompound expected) {
    if(all==null||!all.contains(id))return false;
    if(!all.contains(id,10)||!all.getCompound(id).equals(expected))
      throw new IllegalStateException("Live clearing receipt differs from retained native proof; preserve both before ordinary save");
    return true;
  }
  private static boolean publicReceipt(net.minecraft.world.chunk.WorldChunk chunk,String id,Pending p) {
    if(!chunk.getPos().equals(new ChunkPos(p.at)))throw new IllegalArgumentException("Receipt is from a different native chunk");
    var all=((AttachmentTarget)chunk).getAttached(p.before!=null?ClearingAfterimage.ESCROW:ClearingStoreAdmission.RECEIPTS);
    var expected=p.before!=null?sourceReceipt(p.at,p.before,p.rewards):p.receipt;
    return exactPublicReceipt(all,id,expected)&&(p.before==null||p.restored||chunk.getBlockState(p.at).isAir());
  }
  /** Native serializer hook: only the owned face/credit is projected into the current image. */
  public static NbtCompound project(ServerWorld w,net.minecraft.world.chunk.WorldChunk chunk,NbtCompound current) {
    if(RAW.get())return current;
    var all=PENDING.get(w);if(all==null||all.isEmpty())return current;
    try {
      var result=current;
      for(var entry:List.copyOf(all.entrySet())) {
        var p=entry.getValue();if(!chunk.getPos().equals(new ChunkPos(p.at))||publicReceipt(chunk,entry.getKey(),p))continue;
        var physical=disk(w,p.at);String id=entry.getKey();
        if(p.before!=null) {
          var expected=sourceReceipt(p.at,p.before,p.rewards);
          var proof=ClearingAfterimage.escrow(physical);
          if(!proof.contains(id)){if(!WRITING.getOrDefault(w,Set.of()).contains(id))published(w,id);continue;} // Drained queue: no accepted private debit to project.
          if(!proof.getCompound(id).equals(expected))throw new IOException("Native private source receipt differs");
          if(!w.getBlockState(p.at).equals(p.before)||ClearingProtection.placedAt(w,p.at))throw new IOException("Foreign source edit conflicts with retained private proof");
          result=ClearingAfterimage.image(result,id,p.at,p.before,p.rewards);ClearingAfterimage.geometry(w,chunk,p.at,result);
        } else {
          var proof=physical.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID);
          if(!proof.contains(id)){if(!WRITING.getOrDefault(w,Set.of()).contains(id))published(w,id);continue;}
          if(!proof.getCompound(id).equals(p.receipt))throw new IOException("Native private output receipt differs");
          result=NativeStoreCustody.creditImage(w,p.at,result,p.address.getInt("slot"),p.item,ClearingStoreAdmission.ID,id,p.receipt);
        }
      }
      return result;
    }catch(IOException ex){throw new IllegalStateException("Ordinary save must preserve pending native clearing afterimages",ex);}
  }
  static NbtCompound sourceReceipt(BlockPos at,BlockState before,NbtCompound rewards){var expected=rewards.copy();expected.putLong("source",at.asLong());expected.put("before",NbtHelper.fromBlockState(before));expected.putInt("version",1);return expected;}
  static boolean recoverSource(ServerWorld w,String id,BlockPos at,BlockState before,NbtCompound rewards) throws IOException {
    var physical=disk(w,at);var proof=ClearingAfterimage.escrow(physical);if(!proof.contains(id)){published(w,id);return false;}
    var expected=sourceReceipt(at,before,rewards);if(!proof.getCompound(id).equals(expected))throw new IOException("Forced source receipt differs");
    var live=((AttachmentTarget)w.getWorldChunk(at)).getAttached(ClearingAfterimage.ESCROW);
    if(live!=null&&live.contains(id)) {
      if(!live.getCompound(id).equals(expected))throw new IOException("Live source receipt differs");
      if(!PENDING.getOrDefault(w,Map.of()).containsKey(id)||PENDING.get(w).get(id).restored||w.getBlockState(at).isAir()){published(w,id);return true;}
    }
    if(!w.getBlockState(at).equals(before)||ClearingProtection.placedAt(w,at)||w.getBlockEntity(at)!=null)throw new IOException("Foreign source edit must not be overwritten during recovery");
    if(ClearingApproach.supportOccupied(w,at))throw new ClearingHarvest.Wait("Move living occupants off the retained private source face before publication; its legitimate escrow remains owned");
    // Re-stage against the entire CURRENT live chunk, preserving unrelated newer edits.
    var chunk=w.getWorldChunk(at);var baseline=raw(()->ChunkSerializer.serialize(w,chunk));var staged=ClearingAfterimage.image(baseline,id,at,before,rewards);ClearingAfterimage.geometry(w,chunk,at,staged);
    NativeStoreCustody.persistSnapshot(w,at,staged,ClearingAfterimage.unchanged(w,at,baseline,(a,b)->{}));
    if(!GraveDisk.chunk(w,new ChunkPos(at),false).equals(staged))throw new IOException("Recovered source image differs from forced bytes");
    ((AttachmentTarget)chunk).setAttached(ClearingAfterimage.ESCROW,ClearingAfterimage.escrow(staged).copy());
    if(!publishAir(w,at))throw new IOException("Recovered native source publication failed");published(w,id);return true;
  }
  static void recoverOutput(ServerWorld w,String id) throws IOException {
    var all=PENDING.get(w);var p=all==null?null:all.get(id);if(p==null)return;
    owned(p.receipt.getString("operation"),()->{recoverOutputOwned(w,id);return null;});
  }
  private static void recoverOutputOwned(ServerWorld w,String id) throws IOException {
    var all=PENDING.get(w);var p=all==null?null:all.get(id);if(p==null||p.before!=null)return;if(publicReceipt(w,id,p)){published(w,id);return;}
    var physical=disk(w,p.at);var proof=physical.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID);
    if(!proof.contains(id)){published(w,id);return;}
    if(!proof.getCompound(id).equals(p.receipt))throw new IOException("Forced private collector receipt differs");
    var adapter=new NativeStoreCustody(w,"unused",ServiceCustody.journal(w));var original=adapter.slot(p.address);NbtCompound destination=null;
    for(int slot=0;slot<original.inventory().size();slot++)if(original.inventory().getStack(slot).isEmpty()&&!FactionCustody.reserved(original.inventory(),slot)){destination=p.address.copy();destination.putInt("slot",slot);break;}
    if(destination==null)throw new ClearingHarvest.Wait("Free output capacity to publish the retained private native credit");
    var chunk=w.getWorldChunk(p.at);var baseline=raw(()->ChunkSerializer.serialize(w,chunk));var staged=NativeStoreCustody.creditImage(w,p.at,baseline,destination.getInt("slot"),p.item,ClearingStoreAdmission.ID,id,p.receipt);
    NativeStoreCustody.persistSnapshot(w,p.at,staged,ClearingAfterimage.unchanged(w,p.at,baseline,(a,b)->{}));
    if(!GraveDisk.chunk(w,new ChunkPos(p.at),false).equals(staged))throw new IOException("Recovered collector image differs from forced bytes");
    ((AttachmentTarget)chunk).setAttached(ClearingStoreAdmission.RECEIPTS,staged.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).copy());
    original.inventory().setStack(destination.getInt("slot"),p.item.copy());original.inventory().markDirty();published(w,id);
  }
  private ClearingRecovery() {}
}
