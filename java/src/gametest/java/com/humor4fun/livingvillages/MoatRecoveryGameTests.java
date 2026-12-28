package com.humor4fun.livingvillages;

import java.nio.file.Files;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.util.math.*;

/** Actual checked IO/independent native source, collector and recipient snapshots; authored NOT_RUN. */
public class MoatRecoveryGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="moat-return-io",tickLimit=300)
  public void moatCollectorProofFaultsReopenOriginalPayloadWithoutTouchingServiceReceiptDomain(TestContext c){run(c,0,true);}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="moat-return-collected",tickLimit=300)
  public void moatCollectedRefundRecipientSaveAndWalReopenNeverReissuesOriginals(TestContext c){run(c,1,false);}

  private static void run(TestContext c,int lane,boolean faults){
    var at=c.getAbsolutePos(new BlockPos(1,5,1)).east(360000+lane*1000);
    MoatFixtureBootstrap.ticking(c,List.of(at,at.east(64),at.east(128)),()->exercise(c,at,faults));
  }

  private static void reload(net.minecraft.server.world.ServerWorld w,BlockPos p,NbtCompound saved){
    CustodyGameTests.reloadParticipant(w,p,saved);
    ((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.MOAT_RECEIPTS,
      saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(NativeStoreCustody.MOAT_RECEIPTS_ID).copy());
  }

  private static void exercise(TestContext c,BlockPos at,boolean faults)throws Exception{
    var w=c.getWorld();var collector=at.east(64);var recipient=at.east(128);
    for(var mode:List.of(MoatClaims.Mode.WATER,MoatClaims.Mode.LAVA)){
      var boundaries=faults?List.of("write","sync","directory-force","read"):List.of("none");
      for(String boundary:boundaries)for(boolean after:faults?List.of(false,true):List.of(false)){
        for(var p:List.of(at,collector,recipient))w.setBlockState(p,Blocks.BARREL.getDefaultState());
        var originals=new ArrayList<ItemStack>();
        for(int n=0;n<2;n++){
          var item=new ItemStack(mode==MoatClaims.Mode.WATER?Items.WATER_BUCKET:Items.LAVA_BUCKET);
          item.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Moat recovery original "+mode+" "+n));
          var opaque=new NbtCompound();opaque.putString("foreign:raw","must survive "+n);opaque.putIntArray("foreign:array",new int[]{0,255,-1});
          item.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));
          item.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,new WritableBookContentComponent(List.of(new RawFilteredPair<String>("native raw",Optional.of("filtered")))));
          NativeInventories.at(w,at).setStack(n,item.copy());originals.add(item.copy());
        }
        // Existing default/Tailor service receipt domain must remain byte-exact.
        var service=new NbtCompound();service.putString("foreign-domain-sentinel","untouched");
        var sourceChunk=(AttachmentTarget)w.getWorldChunk(at);var collectorChunk=(AttachmentTarget)w.getWorldChunk(collector);
        sourceChunk.setAttached(NativeStoreCustody.RECEIPTS,service.copy());collectorChunk.setAttached(NativeStoreCustody.RECEIPTS,service.copy());
        var path=Files.createTempDirectory("lv-moat-collector-proof-").resolve("buckets.nbt");
        var journal=new CustodyJournal(path);var nativeCustody=new MoatBucketCustody(w,journal);
        NativeStoreCustody.persist(w,at);NativeStoreCustody.persist(w,collector);
        var buckets=nativeCustody.prepare(at,collector,mode,40);c.assertEquals(buckets.size(),2,"Water2 and forty-cell lava2 actual native cost");
        nativeCustody.begin(buckets);c.assertTrue(nativeCustody.owned(buckets),"Each source proved before any public moat fill");
        var committedSource=NativeStoreCustody.persist(w,at);var fired=new java.util.concurrent.atomic.AtomicBoolean();
        if(faults){
          // First step commits the chosen output in the WAL and privately proves
          // credit. Both before/after physical faults must expose no live item.
          var faulted=new MoatBucketCustody(w,journal,(name,post)->{
            if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("collector "+boundary+" "+after);
          });
          try{faulted.refund(buckets,false);throw new AssertionError("Expected collector proof interruption");}
          catch(java.io.IOException expected){c.assertTrue(fired.get(),"Actual selected native IO fault reached");}
          c.assertTrue(NativeInventories.at(w,collector).isEmpty(),"Failed private credit proof never exposes live unproven bucket");
        }
        // Reread each ACTUAL disk participant independently, never serialize an
        // empty live collector over a privately committed credit before reload.
        var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
        var collectorSaved=io.readChunkData(new ChunkPos(collector)).join().orElseThrow();
        reload(w,at,committedSource);
        reload(w,collector,collectorSaved);
        var restarted=new MoatBucketCustody(w,new CustodyJournal(path));
        boolean done=false;for(int n=0;n<16&&!done;n++)done=restarted.refund(buckets,false);
        c.assertTrue(done,"All checked native refund phases finish after WAL/physical reread");
        // A failed first admission can reconcile one step later than the second
        // vessel. Fresh-capacity selection may therefore reverse physical slots;
        // identity follows each original's checked terminal admission, not n.
        var refundSlots=new ArrayList<Integer>();var distinctSlots=new HashSet<Integer>();
        var completed=new CustodyJournal(path);
        for(int n=0;n<2;n++){
          var record=completed.get(buckets.getCompound(n).getString("id"));
          c.assertTrue(record!=null&&record.getString("phase").equals("done")&&record.contains("admission",10),
              "Original "+n+" needs its own checked terminal admission: "+mode+"/"+boundary+"/"+after);
          var admission=record.getCompound("admission");int slot=admission.getInt("slot");
          c.assertTrue(admission.getLong("pos")==collector.asLong()&&slot>=0
              &&slot<NativeInventories.at(w,collector).size()&&distinctSlots.add(slot),
              "Each original must have a distinct checked slot in its physical collector");
          refundSlots.add(slot);
        }
        for(int n=0;n<2;n++){
          var actual=NativeInventories.at(w,collector).removeStack(refundSlots.get(n));
          c.assertTrue(ItemStack.areEqual(actual,originals.get(n)),"Exact native original includes custom and raw/filtered components");
          NativeInventories.at(w,recipient).setStack(n,actual); // separate, real native recipient inventory
        }
        var recipientSaved=NativeStoreCustody.persist(w,recipient);var emptyCollector=NativeStoreCustody.persist(w,collector);
        reload(w,collector,emptyCollector);reload(w,recipient,recipientSaved);
        var reopened=new MoatBucketCustody(w,new CustodyJournal(path));
        for(int n=0;n<4;n++)c.assertTrue(reopened.refund(buckets,false),"Terminal collector receipt prevents repeated refund");
        c.assertTrue(NativeInventories.at(w,at).isEmpty()&&NativeInventories.at(w,collector).isEmpty(),"No filled/empty vessel duplication in old source or collected output");
        for(int n=0;n<2;n++)c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,recipient).getStack(n),originals.get(n)),"Independent recipient save remains exact after repeated requests");
        c.assertEquals(sourceChunk.getAttached(NativeStoreCustody.RECEIPTS),service,"Moat source debit never edits default service/Tailor domain");
        c.assertEquals(collectorChunk.getAttached(NativeStoreCustody.RECEIPTS),service,"Moat collector admission never edits default service/Tailor domain");
        reopened.retire(buckets);
        for(var p:List.of(at,collector,recipient))w.setBlockState(p,Blocks.AIR.getDefaultState());
      }
    }
  }
}
