package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BannerPatterns;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.*;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.*;

/** Authored native assertions; no passing execution is implied by registration. */
public class TailorGameTests implements FabricGameTest {
  private static JsonObject order(TailorRecipe.Design design){var o=new JsonObject();var c=new JsonObject();c.addProperty("kind",design.kind());c.addProperty("color",design.color());c.addProperty("pattern",design.pattern());o.add("commission",c);return o;}
  private static ItemStack ingredients(TailorRecipe.Design design){
    return ingredients(design,Items.BUNDLE);
  }
  private static ItemStack ingredients(TailorRecipe.Design design,Item carrier){
    var list=new ArrayList<ItemStack>();TailorRecipe.inputs(design).forEach((id,count)->list.add(new ItemStack(TailorRecipe.item(id),count)));
    var b=new ItemStack(carrier);b.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(list));b.set(DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Tailor custody"));return b;
  }
  private static void stores(TestContext c,BlockPos a,BlockPos b){for(var p:List.of(a,b)){c.getWorld().getChunk(p);c.getWorld().setBlockState(p,Blocks.AIR.getDefaultState());c.getWorld().setBlockState(p,Blocks.BARREL.getDefaultState());((AttachmentTarget)c.getWorld().getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());}}
  private static CustodyJournal journal()throws Exception{return new CustodyJournal(Files.createTempDirectory("lv-tailor-").resolve("journal.nbt"));}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-output",tickLimit=400)
  public void tailorExactNativeBannerLayersAndBedColorsSurviveNativeCodec(TestContext c){
    var w=c.getWorld();
    for(String color:TailorRecipe.COLORS)for(String pattern:List.of("plain","white_cross","black_border")){
      var design=new TailorRecipe.Design("banner",color,pattern);var paid=TailorRecipe.transform(w,design,ingredients(design));
      var decoded=ItemStack.fromNbt(w.getRegistryManager(),paid.encode(w.getRegistryManager())).orElseThrow();
      c.assertTrue(ItemStack.areEqual(paid,decoded),"Exact native bundle codec preserves banner components and owner metadata");
      var out=decoded.get(DataComponentTypes.BUNDLE_CONTENTS).get(0);c.assertTrue(out.isOf(TailorRecipe.item("minecraft:"+color+"_banner")),"Real requested base color");
      var layers=out.get(DataComponentTypes.BANNER_PATTERNS).layers();c.assertEquals(layers.size(),pattern.equals("plain")?0:1,"Exact native pattern layer count");
      if(!pattern.equals("plain")){
        var expected=pattern.equals("white_cross")?BannerPatterns.CROSS:BannerPatterns.BORDER;
        c.assertTrue(layers.get(0).pattern().matchesKey(expected),"Real native registry pattern key, never receipt text");
        c.assertEquals(layers.get(0).color(),pattern.equals("white_cross")?DyeColor.WHITE:DyeColor.BLACK,"Real native layer dye");
      }
      var bed=TailorRecipe.transform(w,new TailorRecipe.Design("bed",color,"plain"),ingredients(new TailorRecipe.Design("bed",color,"plain")));
      c.assertTrue(bed.get(DataComponentTypes.BUNDLE_CONTENTS).get(0).isOf(TailorRecipe.item("minecraft:"+color+"_bed")),"Real native matching bed");
    }
    var bandage=TailorRecipe.output(w,new TailorRecipe.Design("bandage","white","plain"));c.assertTrue(bandage.isOf(VillageBlocks.BANDAGE)&&bandage.getCount()==2&&!bandage.contains(DataComponentTypes.FOOD),"Defined native bandage is material only");c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-custody",tickLimit=400)
  public void tailorWholeBundleCheckedReloadFullOutputAndCollectionNeverReplay(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(101000);var b=a.east(32);stores(c,a,b);
    var design=new TailorRecipe.Design("banner","red","white_cross");var request=order(design);var original=ingredients(design);NativeInventories.at(w,a).setStack(0,original.copy());
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),request);
    NativeCustody.begin(id,record,j::put,adapter);NativeCustody.recover(id,j.get(id),false,j::put,adapter);
    for(int n=0;n<27;n++)NativeInventories.at(w,b).setStack(n,new ItemStack(Items.STONE,64));
    try{NativeCustody.recover(id,j.get(id),false,j::put,adapter);throw new AssertionError("Full output accepted");}catch(IllegalArgumentException expected){}
    c.assertEquals(j.get(id).getString("phase"),"owned","Paid bundle remains in checked native authority");
    var sourceDisk=NativeStoreCustody.persist(w,a);var targetDisk=NativeStoreCustody.persist(w,b);CustodyGameTests.reloadParticipant(w,b,targetDisk);CustodyGameTests.reloadParticipant(w,a,sourceDisk);
    j=new CustodyJournal(j.path());NativeInventories.at(w,b).setStack(0,ItemStack.EMPTY);
    for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
    var paid=NativeInventories.at(w,b).removeStack(0);c.assertTrue(ItemStack.areEqual(paid,TailorRecipe.transform(w,design,original)),"Real native paid patterned output and metadata delivered exactly");
    var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();c.assertTrue(player.getInventory().insertStack(paid),"Actual player collects native paid bundle");
    NativeStoreCustody.persist(w,b);j=new CustodyJournal(j.path());for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
    c.assertTrue(NativeInventories.at(w,b).getStack(0).isEmpty()&&NativeInventories.at(w,a).isEmpty(),"Collected batch never recreated");new NativeStoreCustody(w,id,j).retire(j.get(id));player.discard();c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-cancel",tickLimit=400)
  public void tailorCancellationRestoresExactOpaqueBundleAndRejectsDesignMutation(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(102000);var b=a.east(32);stores(c,a,b);
    var design=new TailorRecipe.Design("textile","blue","plain");var original=ingredients(design);var custom=new NbtCompound();custom.putString("foreign:opaque","preserve");original.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(custom));NativeInventories.at(w,a).setStack(0,original.copy());
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);NativeCustody.begin(id,TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design)),j::put,adapter);
    NativeCustody.recover(id,j.get(id),true,j::put,adapter);var before=j.get(id);var changed=before.copy();changed.putString("textileColor","red");
    try{j.put(id,changed);throw new AssertionError("Changed design accepted");}catch(java.io.IOException expected){}c.assertTrue(j.get(id).equals(before),"Failed edit preserves exact checked bytes");
    for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),true,j::put,adapter);
    c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,a).getStack(0),original),"Cancellation returns all original inputs and opaque native metadata");c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Cancellation creates no goods");adapter.retire(j.get(id));c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-policy",tickLimit=400)
  public void tailorProductionEngineRequiresRealHousedActorLoomAndMatchingBundle(TestContext c) throws Exception {
    var w=c.getWorld();var callback=new AtomicReference<Runnable>();
    // Pre-register once, before setup/spawn. Never add native tick callbacks from another callback.
    c.runAtEveryTick(()->{var step=callback.get();if(step!=null)step.run();});
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(103000);var b=a.east(4);var station=a.add(2,0,1);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();var acquired=new LinkedHashSet<ChunkPos>();
    for(var center:List.of(new ChunkPos(a),new ChunkPos(b)))for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
      var pos=new ChunkPos(center.x+x,center.z+z);tickets.putIfAbsent(pos,w.getForcedChunks().contains(pos.toLong()));
    }
    var staff=VillageEntities.WORKER.create(w);staff.role("tailor");staff.refreshPositionAndAngles(a.getX()+2.5,a.getY(),a.getZ()+.5,0,0);
    var town=JsonParser.parseString("{\"id\":\"tailor-test\",\"residents\":[],\"completed\":[],\"stores\":[]}").getAsJsonObject();
    var state=SettlementState.get(w);var trace=new JsonArray();var phase=new AtomicReference<>("setup");
    var finished=new AtomicBoolean();var spawned=new AtomicBoolean();
    Runnable cleanup=()->{
      if(!finished.compareAndSet(false,true))return;
      Throwable problem=null;
      try {
        for(Runnable action:List.<Runnable>of(
            ()->state.serviceOrders.asList().removeIf(e->e.isJsonObject()&&town.get("id").equals(e.getAsJsonObject().get("village"))),
            ()->state.towns.remove(town),staff::discard,state::markDirty)) {
          try{action.run();}catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
        }
      } finally {
        for(var pos:acquired)try{w.setChunkForced(pos.x,pos.z,false);}
          catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
      }
      if(problem instanceof Error error)throw error;
      if(problem instanceof RuntimeException error)throw error;
    };
    try {
      NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
      NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
      stores(c,a,b);
      var design=new TailorRecipe.Design("banner","red","white_cross");NativeInventories.at(w,a).setStack(0,ingredients(design));
      for(int x=-1;x<=7;x++)for(int z=-2;z<=2;z++){
        w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());
        if(!a.add(x,0,z).equals(a)&&!a.add(x,0,z).equals(b))w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());
        w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());
      }
      w.setBlockState(station,Blocks.LOOM.getDefaultState());
      staff.work.putLong("station",station.asLong());staff.work.putString("stationType","minecraft:loom");staff.work.putLong("store",a.asLong());
      var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","tailor");resident.addProperty("slot","tailor--workshop_home:0");
      resident.addProperty("bed",a.add(-1,0,0).asLong());w.setBlockState(a.add(-1,0,0),Blocks.RED_BED.getDefaultState());town.getAsJsonArray("residents").add(resident);town.getAsJsonArray("stores").add(b.asLong());
      var building=JsonParser.parseString("{\"file\":\"tailor--workshop_home\",\"x\":0,\"y\":0,\"z\":0,\"workplaces\":[{\"role\":\"tailor\",\"slot\":0,\"stationType\":\"minecraft:loom\",\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();
      building.addProperty("x",a.getX());building.addProperty("y",a.getY());building.addProperty("z",a.getZ());town.getAsJsonArray("completed").add(building);
      state.towns.add(town);phase.set("native ticking/spawn readiness");
      callback.set(()->{
        if(finished.get())return;
        try {
          c.assertTrue(c.getTick()<160,"Bounded native actor readiness: "+phase.get()+trace.toString());
          if(!spawned.get()){
            if(tickets.keySet().stream().anyMatch(pos->!w.shouldTickEntity(pos.getStartPos())||!w.getChunkManager().isTickingFutureReady(pos.toLong())))return;
            c.assertTrue(w.spawnEntity(staff),"Native spawn must accept Tailor");spawned.set(true);return;
          }
          if(w.getEntity(staff.getUuid())!=staff)return;
          phase.set("tracked live service execution");
          c.assertTrue(staff.isAlive()&&w.getEntity(staff.getUuid())==staff&&w.shouldTickEntity(staff.getBlockPos()),"Same live UUID actor is ticking before policy steps");
          var order=new AtomicReference<>(ServiceEngine.enqueue(w,town,staff,0,TailorRecipe.ID,null,null,false,order(design).getAsJsonObject("commission")));
          trace.add(order.get().deepCopy());
          for(int i=0;i<3;i++){
            phase.set("order step "+i);
            ServiceOrders.step(order.get(),()->ServiceEngine.ready(w,order.get()),o->ServiceEngine.prepare(w,o),o->{ServiceEngine.save(w,o);order.set(o);});
            trace.add(order.get().deepCopy());
            c.assertEquals(order.get().get("progress").getAsInt(),Math.min(i+1,2),"Real order progress: "+order.get());
            c.assertEquals(order.get().get("state").getAsString(),i<2?"working":"prepared","Real order state/reason: "+order.get());
          }
          phase.set("checked custody reconciliation");for(int i=0;i<12;i++)ServiceCustody.reconcile(w);
          c.assertTrue(NativeInventories.at(w,a).isEmpty(),"Whole original bundle is paid exactly once");
          c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,b).getStack(0),TailorRecipe.transform(w,design,ingredients(design))),"Production engine delivers the actual native patterned bundle");
          NativeInventories.at(w,a).setStack(0,ingredients(design));
          var second=ServiceEngine.enqueue(w,town,staff,0,TailorRecipe.ID,null,null,false,order(design).getAsJsonObject("commission"));trace.add(second.deepCopy());
          phase.set("broken station guard");w.setBlockState(station,Blocks.AIR.getDefaultState());
          var waiting=ServiceOrders.step(second,()->ServiceEngine.ready(w,second),o->ServiceEngine.prepare(w,o),o->ServiceEngine.save(w,o));trace.add(waiting.deepCopy());
          c.assertEquals(waiting.get("state").getAsString(),"waiting","Broken tailor pauses safely");
          w.setBlockState(station,Blocks.LOOM.getDefaultState());resident.remove("bed");
          phase.set("housing and role guards");
          try{TailorService.ready(w,second,true);throw new AssertionError("Unhoused Tailor accepted");}catch(IllegalArgumentException expected){}
          resident.addProperty("bed",a.add(-1,0,0).asLong());staff.role("farmer");
          try{ServiceEngine.ready(w,second);throw new AssertionError("Wrong staff accepted");}catch(IllegalArgumentException expected){}
          staff.role("tailor");NativeInventories.at(w,b).clear();
          phase.set("input interference guard");
          var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);
          var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design));
          NativeInventories.at(w,a).setStack(0,new ItemStack(Items.CARROT,9));
          try{NativeCustody.begin(id,record,j::put,adapter);throw new AssertionError("Edited input accepted");}catch(IllegalArgumentException expected){}
          NativeCustody.recover(id,j.get(id),false,j::put,adapter);c.assertEquals(j.get(id).getString("phase"),"aborted","Interference never guesses another debit");adapter.retire(j.get(id));
          phase.set("dead/unloaded staff guard");staff.discard();
          try{ServiceEngine.ready(w,second);throw new AssertionError("Unloaded/dead Tailor accepted");}catch(IllegalArgumentException expected){}
          cleanup.run();c.complete();
        }catch(Throwable failure){
          try{LivingVillages.LOGGER.error("Tailor policy before cleanup: {} {}",phase.get(),trace,failure);}
          catch(RuntimeException|Error diagnostic){if(diagnostic!=failure)failure.addSuppressed(diagnostic);}
          try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=failure)failure.addSuppressed(fault);}
          if(failure instanceof Error error)throw error;if(failure instanceof RuntimeException error)throw error;throw new RuntimeException(failure);
        }
      });
    }catch(RuntimeException|Error setupFailure){
      try{LivingVillages.LOGGER.error("Tailor policy setup: {} {}",phase.get(),trace,setupFailure);}
      catch(RuntimeException|Error diagnostic){if(diagnostic!=setupFailure)setupFailure.addSuppressed(diagnostic);}
      try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=setupFailure)setupFailure.addSuppressed(fault);}
      throw setupFailure;
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-proof",tickLimit=400)
  public void tailorNativeProofFaultsReloadActualIndependentFilesWithoutEscapingPaidOutput(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(104000);var b=a.east(32);
    for(String side:List.of("source","admission"))for(String boundary:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
      stores(c,a,b);var design=new TailorRecipe.Design("banner","blue","black_border");var original=ingredients(design);NativeInventories.at(w,a).setStack(0,original.copy());
      // Initial persisted participants are independent of later faulted writes.
      NativeStoreCustody.persist(w,a);NativeStoreCustody.persist(w,b);
      var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design));NativeCustody.begin(id,record,j::put,adapter);
      if(side.equals("admission"))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
      var fired=new AtomicBoolean();var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var fault=new NativeStoreCustody(w,id,j,(name,post)->{
        if(side.equals("admission")){
          player.getInventory().insertStack(NativeInventories.at(w,b).removeStack(0));
          c.assertTrue(player.getInventory().isEmpty(),"Unproved native patterned output cannot be collected at any checked IO boundary");
        }
        if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("Tailor physical proof fault");
      });
      try{NativeCustody.recover(id,j.get(id),false,j::put,fault);}catch(java.io.IOException expected){}
      c.assertTrue(fired.get(),"Actual selected physical IO fault executed");
      var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
      var sourceDisk=io.readChunkData(new ChunkPos(a)).join().orElseThrow();var targetDisk=io.readChunkData(new ChunkPos(b)).join().orElseThrow();
      // No save of the faulted live after-state to manufacture a recovery receipt.
      CustodyGameTests.reloadParticipant(w,a,sourceDisk);CustodyGameTests.reloadParticipant(w,b,targetDisk);j=new CustodyJournal(j.path());
      for(int n=0;n<5;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
      var from=NativeInventories.at(w,a).getStack(0);var to=NativeInventories.at(w,b).getStack(0);
      c.assertTrue(ItemStack.areEqual(from,original)&&to.isEmpty()||from.isEmpty()&&ItemStack.areEqual(to,TailorRecipe.transform(w,design,original)),"Exactly one original unpaid or native paid patterned bundle after independent reload");
      var before=to.copy();for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));c.assertTrue(ItemStack.areEqual(before,NativeInventories.at(w,b).getStack(0)),"Restart never duplicates output");new NativeStoreCustody(w,id,j).retire(j.get(id));player.discard();
    }c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-carrier-craft",tickLimit=400)
  public void tailorCarrierRealRecipeAndNativeInventoryClicksWorkWithoutBundleExperiment(TestContext c){
    var w=c.getWorld();
    var baseline=net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES;
    c.assertTrue(baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA),"Baseline contains vanilla");
    c.assertTrue(!baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE)&&!baseline.contains(net.minecraft.resource.featuretoggle.FeatureFlags.TRADE_REBALANCE),"Baseline excludes both experimental flags");
    c.assertEquals(baseline,net.minecraft.resource.featuretoggle.FeatureFlags.DEFAULT_ENABLED_FEATURES,"Pinned default features equal vanilla baseline");
    c.assertEquals(w.getEnabledFeatures(),baseline,"Actual GameTest world has exactly baseline features; no experiments enabled");
    // The pinned Items.BUNDLE registration itself requires only vanilla. Use the real native
    // ToggleableFeature default method with an explicitly experimental, unregistered fixture.
    // Constructing a new Item in a running test would allocate an intrusive registry entry.
    var experimental=new net.minecraft.resource.featuretoggle.ToggleableFeature(){
      public net.minecraft.resource.featuretoggle.FeatureSet getRequiredFeatures(){return net.minecraft.resource.featuretoggle.FeatureSet.of(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE);}
    };
    c.assertTrue(experimental.getRequiredFeatures().contains(net.minecraft.resource.featuretoggle.FeatureFlags.BUNDLE)&&!experimental.getRequiredFeatures().isSubsetOf(baseline),"Deliberately gated control really requires the excluded bundle flag");
    c.assertTrue(!experimental.isEnabled(baseline),"Native feature gate rejects experimental control under baseline");
    c.assertTrue(VillageBlocks.TAILOR_CARRIER.getRequiredFeatures().isSubsetOf(baseline),"Actual carrier requirements fit baseline");
    c.assertTrue(VillageBlocks.TAILOR_CARRIER.isEnabled(net.minecraft.resource.featuretoggle.FeatureFlags.VANILLA_FEATURES),"Carrier enabled in a normal feature set");
    c.assertTrue(VillageBlocks.TAILOR_CARRIER.isEnabled(w.getEnabledFeatures()),"Carrier enabled in the actual baseline world");
    var grid=net.minecraft.recipe.input.CraftingRecipeInput.create(3,2,List.of(new ItemStack(Items.STRING),ItemStack.EMPTY,new ItemStack(Items.STRING),new ItemStack(Items.LEATHER),ItemStack.EMPTY,new ItemStack(Items.LEATHER)));
    var entry=w.getRecipeManager().getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING,grid,w).orElseThrow();
    c.assertEquals(entry.id(),net.minecraft.util.Identifier.of(LivingVillages.ID,"tailor_carrier"),"Actual loaded survival recipe selected");
    var carrier=entry.value().craft(grid,w.getRegistryManager());c.assertTrue(carrier.isOf(VillageBlocks.TAILOR_CARRIER)&&carrier.getCount()==1,"Actual native crafting result is one paid-recipe carrier");
    c.assertTrue(carrier.get(DataComponentTypes.BUNDLE_CONTENTS).isEmpty(),"Recipe returns empty native storage, no free textile ingredients");
    var player=c.createMockCreativeServerPlayerInWorld();var supplies=new net.minecraft.inventory.SimpleInventory(2);supplies.setStack(0,new ItemStack(Items.RED_WOOL,3));supplies.setStack(1,new ItemStack(Items.OAK_PLANKS,3));
    var item=carrier.getItem();
    for(int slot=0;slot<2;slot++)c.assertTrue(item.onStackClicked(carrier,new net.minecraft.screen.slot.Slot(supplies,slot,0,0),net.minecraft.util.ClickType.RIGHT,player),"Inherited native inventory insertion handles a real supply slot");
    c.assertTrue(supplies.isEmpty(),"Real input slots moved into carrier by native clicks");
    var original=carrier.copy();var paid=TailorRecipe.transform(w,new TailorRecipe.Design("bed","red","plain"),carrier);c.assertTrue(ItemStack.areEqual(original,carrier),"Detached production never mutates original carrier");
    c.assertTrue(paid.isOf(VillageBlocks.TAILOR_CARRIER),"Finished goods retain supplied crafted carrier identity");
    c.assertTrue(paid.getItem().onStackClicked(paid,new net.minecraft.screen.slot.Slot(supplies,0,0,0),net.minecraft.util.ClickType.RIGHT,player),"Inherited native unpacking handles finished goods");
    c.assertTrue(supplies.getStack(0).isOf(Items.RED_BED)&&supplies.getStack(0).getCount()==1,"Real requested bed is available in the player's inventory slot");
    c.assertTrue(paid.get(DataComponentTypes.BUNDLE_CONTENTS).isEmpty(),"Unpacking removes actual contents instead of copying");player.discard();c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-carrier-policy",tickLimit=400)
  public void tailorCraftedCarrierProductionEngineUsesNormalWorldPath(TestContext c) throws Exception {
    var w=c.getWorld();var callback=new AtomicReference<Runnable>();
    // Pre-register once, before setup/spawn. Never add native tick callbacks from another callback.
    c.runAtEveryTick(()->{var step=callback.get();if(step!=null)step.run();});
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(107000);var b=a.east(4);var station=a.add(2,0,1);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();var acquired=new LinkedHashSet<ChunkPos>();
    for(var center:List.of(new ChunkPos(a),new ChunkPos(b)))for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
      var pos=new ChunkPos(center.x+x,center.z+z);tickets.putIfAbsent(pos,w.getForcedChunks().contains(pos.toLong()));
    }
    var staff=VillageEntities.WORKER.create(w);staff.role("tailor");staff.refreshPositionAndAngles(a.getX()+2.5,a.getY(),a.getZ()+.5,0,0);
    var town=JsonParser.parseString("{\"id\":\"tailor-carrier-test\",\"residents\":[],\"completed\":[],\"stores\":[]}").getAsJsonObject();
    var state=SettlementState.get(w);var trace=new JsonArray();var phase=new AtomicReference<>("setup");
    var finished=new AtomicBoolean();var spawned=new AtomicBoolean();
    Runnable cleanup=()->{
      if(!finished.compareAndSet(false,true))return;
      Throwable problem=null;
      try {
        for(Runnable action:List.<Runnable>of(
            ()->state.serviceOrders.asList().removeIf(e->e.isJsonObject()&&town.get("id").equals(e.getAsJsonObject().get("village"))),
            ()->state.towns.remove(town),staff::discard,state::markDirty)) {
          try{action.run();}catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
        }
      } finally {
        for(var pos:acquired)try{w.setChunkForced(pos.x,pos.z,false);}
          catch(RuntimeException|Error fault){if(problem==null)problem=fault;else if(problem!=fault)problem.addSuppressed(fault);}
      }
      if(problem instanceof Error error)throw error;
      if(problem instanceof RuntimeException error)throw error;
    };
    try {
      NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
      NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
      stores(c,a,b);
      var design=new TailorRecipe.Design("banner","red","white_cross");NativeInventories.at(w,a).setStack(0,ingredients(design,VillageBlocks.TAILOR_CARRIER));
      for(int x=-1;x<=7;x++)for(int z=-2;z<=2;z++){
        w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());
        if(!a.add(x,0,z).equals(a)&&!a.add(x,0,z).equals(b))w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());
        w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());
      }
      w.setBlockState(station,Blocks.LOOM.getDefaultState());
      staff.work.putLong("station",station.asLong());staff.work.putString("stationType","minecraft:loom");staff.work.putLong("store",a.asLong());
      var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","tailor");resident.addProperty("slot","tailor--workshop_home:0");
      resident.addProperty("bed",a.add(-1,0,0).asLong());w.setBlockState(a.add(-1,0,0),Blocks.RED_BED.getDefaultState());town.getAsJsonArray("residents").add(resident);town.getAsJsonArray("stores").add(b.asLong());
      var building=JsonParser.parseString("{\"file\":\"tailor--workshop_home\",\"x\":0,\"y\":0,\"z\":0,\"workplaces\":[{\"role\":\"tailor\",\"slot\":0,\"stationType\":\"minecraft:loom\",\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();
      building.addProperty("x",a.getX());building.addProperty("y",a.getY());building.addProperty("z",a.getZ());town.getAsJsonArray("completed").add(building);
      state.towns.add(town);phase.set("native ticking/spawn readiness");
      callback.set(()->{
        if(finished.get())return;
        try {
          c.assertTrue(c.getTick()<160,"Bounded native actor readiness: "+phase.get()+trace.toString());
          if(!spawned.get()){
            if(tickets.keySet().stream().anyMatch(pos->!w.shouldTickEntity(pos.getStartPos())||!w.getChunkManager().isTickingFutureReady(pos.toLong())))return;
            c.assertTrue(w.spawnEntity(staff),"Native spawn must accept Tailor");spawned.set(true);return;
          }
          if(w.getEntity(staff.getUuid())!=staff)return;
          phase.set("tracked live service execution");
          c.assertTrue(staff.isAlive()&&w.getEntity(staff.getUuid())==staff&&w.shouldTickEntity(staff.getBlockPos()),"Same live UUID actor is ticking before policy steps");
          var order=new AtomicReference<>(ServiceEngine.enqueue(w,town,staff,0,TailorRecipe.ID,null,null,false,order(design).getAsJsonObject("commission")));
          trace.add(order.get().deepCopy());
          for(int i=0;i<3;i++){
            phase.set("order step "+i);
            ServiceOrders.step(order.get(),()->ServiceEngine.ready(w,order.get()),o->ServiceEngine.prepare(w,o),o->{ServiceEngine.save(w,o);order.set(o);});
            trace.add(order.get().deepCopy());
            c.assertEquals(order.get().get("progress").getAsInt(),Math.min(i+1,2),"Real order progress: "+order.get());
            c.assertEquals(order.get().get("state").getAsString(),i<2?"working":"prepared","Real order state/reason: "+order.get());
          }
          phase.set("checked custody reconciliation");for(int i=0;i<12;i++)ServiceCustody.reconcile(w);
          c.assertTrue(NativeInventories.at(w,a).isEmpty(),"Whole original bundle is paid exactly once");
          c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,b).getStack(0),TailorRecipe.transform(w,design,ingredients(design,VillageBlocks.TAILOR_CARRIER))),"Production engine delivers the actual native patterned bundle");
          NativeInventories.at(w,a).setStack(0,ingredients(design,VillageBlocks.TAILOR_CARRIER));
          var second=ServiceEngine.enqueue(w,town,staff,0,TailorRecipe.ID,null,null,false,order(design).getAsJsonObject("commission"));trace.add(second.deepCopy());
          phase.set("broken station guard");w.setBlockState(station,Blocks.AIR.getDefaultState());
          var waiting=ServiceOrders.step(second,()->ServiceEngine.ready(w,second),o->ServiceEngine.prepare(w,o),o->ServiceEngine.save(w,o));trace.add(waiting.deepCopy());
          c.assertEquals(waiting.get("state").getAsString(),"waiting","Broken tailor pauses safely");
          w.setBlockState(station,Blocks.LOOM.getDefaultState());resident.remove("bed");
          phase.set("housing and role guards");
          try{TailorService.ready(w,second,true);throw new AssertionError("Unhoused Tailor accepted");}catch(IllegalArgumentException expected){}
          resident.addProperty("bed",a.add(-1,0,0).asLong());staff.role("farmer");
          try{ServiceEngine.ready(w,second);throw new AssertionError("Wrong staff accepted");}catch(IllegalArgumentException expected){}
          staff.role("tailor");NativeInventories.at(w,b).clear();
          phase.set("input interference guard");
          var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);
          var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design));
          NativeInventories.at(w,a).setStack(0,new ItemStack(Items.CARROT,9));
          try{NativeCustody.begin(id,record,j::put,adapter);throw new AssertionError("Edited input accepted");}catch(IllegalArgumentException expected){}
          NativeCustody.recover(id,j.get(id),false,j::put,adapter);c.assertEquals(j.get(id).getString("phase"),"aborted","Interference never guesses another debit");adapter.retire(j.get(id));
          phase.set("dead/unloaded staff guard");staff.discard();
          try{ServiceEngine.ready(w,second);throw new AssertionError("Unloaded/dead Tailor accepted");}catch(IllegalArgumentException expected){}
          cleanup.run();c.complete();
        }catch(Throwable failure){
          try{LivingVillages.LOGGER.error("Tailor policy before cleanup: {} {}",phase.get(),trace,failure);}
          catch(RuntimeException|Error diagnostic){if(diagnostic!=failure)failure.addSuppressed(diagnostic);}
          try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=failure)failure.addSuppressed(fault);}
          if(failure instanceof Error error)throw error;if(failure instanceof RuntimeException error)throw error;throw new RuntimeException(failure);
        }
      });
    }catch(RuntimeException|Error setupFailure){
      try{LivingVillages.LOGGER.error("Tailor policy setup: {} {}",phase.get(),trace,setupFailure);}
      catch(RuntimeException|Error diagnostic){if(diagnostic!=setupFailure)setupFailure.addSuppressed(diagnostic);}
      try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=setupFailure)setupFailure.addSuppressed(fault);}
      throw setupFailure;
    }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-carrier-proof",tickLimit=400)
  public void tailorCraftedCarrierNativeProofFaultsKeepOriginalIdentityAndComponents(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(108000);var b=a.east(32);
    for(String side:List.of("source","admission"))for(String boundary:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
      stores(c,a,b);var design=new TailorRecipe.Design("banner","blue","black_border");var original=ingredients(design,VillageBlocks.TAILOR_CARRIER);NativeInventories.at(w,a).setStack(0,original.copy());
      // Initial persisted participants are independent of later faulted writes.
      NativeStoreCustody.persist(w,a);NativeStoreCustody.persist(w,b);
      var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design));NativeCustody.begin(id,record,j::put,adapter);
      if(side.equals("admission"))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
      var fired=new AtomicBoolean();var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var fault=new NativeStoreCustody(w,id,j,(name,post)->{
        if(side.equals("admission")){
          player.getInventory().insertStack(NativeInventories.at(w,b).removeStack(0));
          c.assertTrue(player.getInventory().isEmpty(),"Unproved native patterned output cannot be collected at any checked IO boundary");
        }
        if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("Tailor physical proof fault");
      });
      try{NativeCustody.recover(id,j.get(id),false,j::put,fault);}catch(java.io.IOException expected){}
      c.assertTrue(fired.get(),"Actual selected physical IO fault executed");
      var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
      var sourceDisk=io.readChunkData(new ChunkPos(a)).join().orElseThrow();var targetDisk=io.readChunkData(new ChunkPos(b)).join().orElseThrow();
      // No save of the faulted live after-state to manufacture a recovery receipt.
      CustodyGameTests.reloadParticipant(w,a,sourceDisk);CustodyGameTests.reloadParticipant(w,b,targetDisk);j=new CustodyJournal(j.path());
      for(int n=0;n<5;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
      var from=NativeInventories.at(w,a).getStack(0);var to=NativeInventories.at(w,b).getStack(0);
      c.assertTrue(ItemStack.areEqual(from,original)&&to.isEmpty()||from.isEmpty()&&ItemStack.areEqual(to,TailorRecipe.transform(w,design,original)),"Exactly one original unpaid or native paid patterned bundle after independent reload");
      var before=to.copy();for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));c.assertTrue(ItemStack.areEqual(before,NativeInventories.at(w,b).getStack(0)),"Restart never duplicates output");new NativeStoreCustody(w,id,j).retire(j.get(id));player.discard();
    }c.complete();
  }  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-carrier-cancel",tickLimit=400)
  public void tailorCraftedCarrierCancellationRestoresExactOpaquePayload(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(109000);var b=a.east(32);stores(c,a,b);
    var design=new TailorRecipe.Design("textile","blue","plain");var original=ingredients(design,VillageBlocks.TAILOR_CARRIER);var custom=new NbtCompound();custom.putString("foreign:opaque","preserve");original.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(custom));NativeInventories.at(w,a).setStack(0,original.copy());
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);NativeCustody.begin(id,TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order(design)),j::put,adapter);
    NativeCustody.recover(id,j.get(id),true,j::put,adapter);var before=j.get(id);var changed=before.copy();changed.putString("textileColor","red");
    try{j.put(id,changed);throw new AssertionError("Changed design accepted");}catch(java.io.IOException expected){}c.assertTrue(j.get(id).equals(before),"Failed edit preserves exact checked bytes");
    for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),true,j::put,adapter);
    c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,a).getStack(0),original),"Cancellation returns all original inputs and opaque native metadata");c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Cancellation creates no goods");adapter.retire(j.get(id));c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-carrier-custody",tickLimit=400)
  public void tailorCraftedCarrierCheckedReloadFullOutputAndCollectionNeverReplay(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(110000);var b=a.east(32);stores(c,a,b);
    var design=new TailorRecipe.Design("banner","red","white_cross");var request=order(design);var original=ingredients(design,VillageBlocks.TAILOR_CARRIER);NativeInventories.at(w,a).setStack(0,original.copy());
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var record=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),request);
    NativeCustody.begin(id,record,j::put,adapter);NativeCustody.recover(id,j.get(id),false,j::put,adapter);
    for(int n=0;n<27;n++)NativeInventories.at(w,b).setStack(n,new ItemStack(Items.STONE,64));
    try{NativeCustody.recover(id,j.get(id),false,j::put,adapter);throw new AssertionError("Full output accepted");}catch(IllegalArgumentException expected){}
    c.assertEquals(j.get(id).getString("phase"),"owned","Paid bundle remains in checked native authority");
    var sourceDisk=NativeStoreCustody.persist(w,a);var targetDisk=NativeStoreCustody.persist(w,b);CustodyGameTests.reloadParticipant(w,b,targetDisk);CustodyGameTests.reloadParticipant(w,a,sourceDisk);
    j=new CustodyJournal(j.path());NativeInventories.at(w,b).setStack(0,ItemStack.EMPTY);
    for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
    var paid=NativeInventories.at(w,b).removeStack(0);c.assertTrue(ItemStack.areEqual(paid,TailorRecipe.transform(w,design,original)),"Real native paid patterned output and metadata delivered exactly");
    var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();c.assertTrue(player.getInventory().insertStack(paid),"Actual player collects native paid bundle");
    NativeStoreCustody.persist(w,b);j=new CustodyJournal(j.path());for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
    c.assertTrue(NativeInventories.at(w,b).getStack(0).isEmpty()&&NativeInventories.at(w,a).isEmpty(),"Collected batch never recreated");new NativeStoreCustody(w,id,j).retire(j.get(id));player.discard();c.complete();
  }


}
