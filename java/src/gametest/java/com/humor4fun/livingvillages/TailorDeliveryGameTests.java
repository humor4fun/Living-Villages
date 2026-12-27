package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Real navigation/native WAL assertions. Authored cases, not execution evidence. */
public class TailorDeliveryGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-delivery",tickLimit=800)
  public void physicalTailorWalkAdmitsExactPatternedNativeCarrierOnlyAfterArrival(TestContext c)throws Exception{route(c,"arrival");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-delivery-full",tickLimit=800)
  public void fullChangedEndpointAndNativeJournalReloadRetainOnePaidCarrier(TestContext c)throws Exception{route(c,"full");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-delivery-cancel",tickLimit=800)
  public void transitCancellationRequiresPhysicalReturnBeforeCheckedOriginalAdmission(TestContext c)throws Exception{route(c,"cancel");}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-delivery-staff",tickLimit=800)
  public void deadNativeStaffGateRetainsCheckedBatchUntilSameActorRestored(TestContext c)throws Exception{route(c,"staff");}

  private static void route(TestContext c,String mode)throws Exception{
    var w=c.getWorld();var callback=new AtomicReference<Runnable>();
    c.runAtEveryTick(()->{var step=callback.get();if(step!=null)step.run();});
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(mode.equals("arrival")?111000:mode.equals("full")?112000:mode.equals("cancel")?113000:114000);
    var station=a.add(2,0,1);var staff=VillageEntities.WORKER.create(w);staff.role("tailor");staff.refreshPositionAndAngles(a.getX()+2.5,a.getY(),a.getZ()+.5,0,0);
    String townId="tailor-route-"+mode;var town=JsonParser.parseString("{\"residents\":[],\"completed\":[],\"stores\":[]}").getAsJsonObject();town.addProperty("id",townId);
    town.addProperty("x",a.getX());town.addProperty("y",a.getY());town.addProperty("z",a.getZ());
    town.addProperty("paused",true);town.addProperty("bank",0);town.addProperty("age",0);town.addProperty("builder","");town.addProperty("last",w.getTime());
    var sourceBuilding=JsonParser.parseString("{\"file\":\"tailor--workshop_home.json.gz\",\"workplaces\":[{\"role\":\"tailor\",\"slot\":0,\"stationType\":\"minecraft:loom\",\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();
    sourceBuilding.addProperty("x",a.getX());sourceBuilding.addProperty("y",a.getY());sourceBuilding.addProperty("z",a.getZ());town.getAsJsonArray("completed").add(sourceBuilding);
    var template=NativeCatalog.template(NativeCatalog.byFile("doctor--clinic.json.gz"));var local=template.getAsJsonArray("containers").get(0).getAsJsonObject();
    var b=a.east(24);var clinic=new JsonObject();clinic.addProperty("file","doctor--clinic.json.gz");clinic.addProperty("x",b.getX()-local.get("x").getAsInt());clinic.addProperty("y",b.getY()-local.get("y").getAsInt());clinic.addProperty("z",b.getZ()-local.get("z").getAsInt());town.getAsJsonArray("completed").add(clinic);
    var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","tailor");resident.addProperty("slot","tailor--workshop_home.json.gz:0");resident.addProperty("bed",a.west().asLong());town.getAsJsonArray("residents").add(resident);
    var target=TailorDelivery.destinations(town).stream().filter(d->d.get("kind").getAsString().equals("clinic")&&d.get("at").getAsLong()==b.asLong()).findFirst().orElseThrow();
    var order=new JsonObject();order.addProperty("village",townId);order.addProperty("staff",staff.getUuidAsString());order.addProperty("destination",b.asLong());order.add("delivery",target);
    var design=new JsonObject();design.addProperty("kind","banner");design.addProperty("color","blue");design.addProperty("pattern","black_border");order.add("commission",design);
    var original=new ItemStack(VillageBlocks.TAILOR_CARRIER);original.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Delivered native owner"));
    var opaque=new NbtCompound();opaque.putString("foreign:opaque","retain all native components");original.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));
    var keepsake=new ItemStack(Items.WHITE_WOOL);keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Unspent personal wool"));
    original.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.BLUE_WOOL,6),new ItemStack(Items.STICK),new ItemStack(Items.BLACK_DYE),keepsake)));
    var paid=TailorRecipe.transform(w,TailorRecipe.design(order),original);
    var expectedTarget=new ArrayList<ItemStack>();for(int n=0;n<27;n++)expectedTarget.add(ItemStack.EMPTY);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();var acquired=new LinkedHashSet<ChunkPos>();
    for(int x=-1;x<=2;x++)for(int z=-1;z<=1;z++){var cp=new ChunkPos(new ChunkPos(a).x+x,new ChunkPos(a).z+z);tickets.put(cp,w.getForcedChunks().contains(cp.toLong()));}
    var began=new AtomicBoolean();var finished=new AtomicBoolean();var spawned=new AtomicBoolean();var cancelled=new AtomicBoolean();var challenged=new AtomicBoolean();var reloaded=new AtomicBoolean();var capacityBlocked=new AtomicBoolean();var travelled=new AtomicBoolean();var first=new AtomicLong(-1);var start=staff.getPos();
    Runnable cleanup=()->{
      if(!finished.compareAndSet(false,true))return;
      Throwable problem=null;
      try {
        for(Runnable action:List.<Runnable>of(()->SettlementState.get(w).towns.remove(town),staff::discard)) {
          try{action.run();}catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
        }
      } finally {
        for(var cp:acquired)try{w.setChunkForced(cp.x,cp.z,false);}
          catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
      }
      if(problem instanceof Error error)throw error;
      if(problem instanceof RuntimeException error)throw error;
    };
    try {
      var path=Files.createTempDirectory("lv-tailor-route-").resolve("journal.nbt");var journal=new AtomicReference<>(new CustodyJournal(path));var id=journal.get().issue();
      NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
      NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
      for(int x=-2;x<=28;x++)for(int z=-3;z<=3;z++){w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());}
      w.setBlockState(a,Blocks.BARREL.getDefaultState());w.setBlockState(b,Blocks.BARREL.getDefaultState());w.setBlockState(a.west(),Blocks.RED_BED.getDefaultState());w.setBlockState(station,Blocks.LOOM.getDefaultState());
      NativeInventories.at(w,a).setStack(0,original.copy());staff.work.putLong("station",station.asLong());SettlementState.get(w).towns.add(town);
      callback.set(()->{
      if(finished.get())return;
      try{
        c.assertTrue(c.getTick()<740,"Physical route must finish without teleporting worker or items");
        if(!began.get()){
          if(!spawned.get()){
            if(tickets.keySet().stream().anyMatch(pos->!w.shouldTickEntity(pos.getStartPos())||!w.getChunkManager().isTickingFutureReady(pos.toLong())))return;
            if(!staff.isRemoved()&&w.shouldTickEntity(a)){
              c.assertTrue(w.spawnEntity(staff),"Native spawn must accept Tailor route actor");spawned.set(true);
            }
            return;
          }
          if(w.getEntity(staff.getUuid())!=staff)return;
          TailorService.ready(w,order,true);ServiceEngine.store(w,a,staff);
          var adapter=new NativeStoreCustody(w,id,journal.get());var r=adapter.prepare(a,0,b,0);TailorRecipe.prepare(w,r,order);NativeCustody.begin(id,r,journal.get()::put,adapter);began.set(true);return;
        }
        var r=journal.get().get(id);var before=r.copy();
        if(r.getString("phase").equals("owned")){
          c.assertTrue(NativeInventories.at(w,a).isEmpty(),"Exactly one whole source debit");
          if(first.get()<0)first.set(c.getTick());
          if(!reloaded.getAndSet(true))journal.set(new CustodyJournal(path));
          if(mode.equals("staff")&&!challenged.getAndSet(true)){
            staff.setHealth(0);try{TailorDelivery.arrival(w,r,false);throw new AssertionError("Dead native actor admitted a carrier");}catch(IllegalArgumentException expected){}
            c.assertTrue(journal.get().get(id).equals(before)&&NativeInventories.at(w,b).isEmpty(),"Dead staff cannot publish or rewrite private paid credit");
            // Explicit fixture restoration of the SAME entity, not service healing/replacement.
            staff.setHealth(staff.getMaxHealth());
          }
          if(staff.getPos().squaredDistanceTo(start)<16){
            c.assertTrue(java.util.stream.IntStream.range(0,27).allMatch(n->ItemStack.areEqual(NativeInventories.at(w,b).getStack(n),expectedTarget.get(n))),"No remote admission while actor is still at loom; exact native destination preimage retained");

          }
          if(mode.equals("full")&&!challenged.getAndSet(true)){
            clinic.addProperty("x",clinic.get("x").getAsInt()+1);
            try{TailorDelivery.arrival(w,r,false);throw new AssertionError("Changed target accepted");}catch(IllegalArgumentException expected){}
            clinic.addProperty("x",clinic.get("x").getAsInt()-1);
            for(int n=0;n<27;n++){var stone=new ItemStack(Items.STONE,64);NativeInventories.at(w,b).setStack(n,stone);expectedTarget.set(n,stone.copy());}
          }
          if(mode.equals("full")&&capacityBlocked.get()){NativeInventories.at(w,b).setStack(0,ItemStack.EMPTY);expectedTarget.set(0,ItemStack.EMPTY);}
          if(staff.getPos().squaredDistanceTo(start)>36){travelled.set(true);if(mode.equals("cancel"))cancelled.set(true);}
        }
        try{NativeCustody.recover(id,journal.get().get(id),cancelled.get(),journal.get()::put,new NativeStoreCustody(w,id,journal.get()));}catch(IllegalArgumentException waiting){if(mode.equals("full")&&waiting.getMessage().toLowerCase().contains("full"))capacityBlocked.set(true);c.assertTrue(journal.get().get(id).equals(before),"Waiting cannot rewrite or duplicate paid native authority");}
        r=journal.get().get(id);
        if(r.getString("phase").equals("done")){
          c.assertTrue(travelled.get(),"Real native navigation moved the same worker away from loom before delivery/return");if(mode.equals("full"))c.assertTrue(capacityBlocked.get(),"Actual full endpoint admission was refused before capacity was cleared");
          var endpoint=cancelled.get()?a:b;var actual=NativeInventories.at(w,endpoint).getStack(0);
          c.assertTrue(ItemStack.areEqual(actual,cancelled.get()?original:paid),"Exact native metadata, unused item and black-border layer reach only the chosen/return endpoint");
          if(mode.equals("full"))c.assertTrue(java.util.stream.IntStream.range(1,27).allMatch(n->ItemStack.areEqual(NativeInventories.at(w,b).getStack(n),expectedTarget.get(n))),"Admission preserves all 26 untouched native capacity-blocking stacks");
          c.assertTrue(staff.getBlockPos().isWithinDistance(endpoint,5),"Real live Tailor reached native admission endpoint");
          NativeInventories.at(w,endpoint).removeStack(0);for(int n=0;n<3;n++)NativeCustody.recover(id,r,false,journal.get()::put,new NativeStoreCustody(w,id,journal.get()));
          c.assertTrue(NativeInventories.at(w,endpoint).getStack(0).isEmpty(),"Collected output never replays after terminal recovery");new NativeStoreCustody(w,id,journal.get()).retire(r);cleanup.run();c.complete();
        }
      }catch(Throwable ex){
        try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=ex)ex.addSuppressed(fault);}
        // GameTest catches its native failure exception; an Error here escapes the repeating
        // task runner and can crash the entire server, concealing the other route results.
        var failure=new GameTestException("Tailor route "+mode+" failed: "+ex);
        failure.initCause(ex);throw failure;
      }
      });
    }catch(Exception|Error setupFailure){
      try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=setupFailure)setupFailure.addSuppressed(fault);}
      throw setupFailure;
    }
  }
}
