package com.humor4fun.livingvillages;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import net.minecraft.world.storage.StorageIoWorker;

/** Actual native source/tool/store adapters. Authored tests are not passing server evidence. */
public class ClearingSourceGameTests implements FabricGameTest {
  private static NbtCompound read(net.minecraft.server.world.ServerWorld w, BlockPos at) {
    return ((StorageIoWorker) w.getChunkManager().getChunkIoWorker()).readChunkData(new ChunkPos(at)).join().orElseThrow();
  }

  private static Inventory inventory(TestContext c, BlockPos at, NbtCompound image) {
    for (var raw : image.getList("block_entities", 10)) {
      var n = (NbtCompound) raw;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
        return (Inventory) BlockEntity.createFromNbt(at, Blocks.BARREL.getDefaultState(), n, c.getWorld().getRegistryManager());
    }
    throw new AssertionError("Actual saved physical store missing");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="clearing-source", tickLimit=400)
  public void privateSourceAfterimageContainsExactSilkLootAndWearWhileForeignInventorySurvives(TestContext c) throws Exception {
    var w = c.getWorld(); var at = c.getAbsolutePos(new BlockPos(3,2,3)); var foreign = at.east();
    w.setBlockState(at, Blocks.DIAMOND_ORE.getDefaultState()); w.setBlockState(foreign, Blocks.BARREL.getDefaultState());
    var keepsake = new ItemStack(Items.DIAMOND_AXE); keepsake.setDamage(31); keepsake.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Foreign family axe"));
    ((Inventory) w.getBlockEntity(foreign)).setStack(0, keepsake);
    var owned = new ItemStack(Items.DIAMOND_PICKAXE); owned.setDamage(7);
    owned.addEnchantment(w.getRegistryManager().getWrapperOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH),1);
    var rewards = ClearingAfterimage.rewards(w, at, w.getBlockState(at), owned, c.createMockPlayer(GameMode.SURVIVAL));
    var loot = ItemStack.fromNbt(w.getRegistryManager(), rewards.getList("loot",10).getCompound(0)).orElseThrow();
    c.assertTrue(loot.isOf(Items.DIAMOND_ORE), "Real native Silk Touch loot");
    var worn = ItemStack.fromNbt(w.getRegistryManager(), rewards.getCompound("toolAfter")).orElseThrow();
    c.assertEquals(worn.getDamage(),8,"Exactly one native mining-tool use");
    c.assertEquals(owned.getDamage(),7,"Native input stack is unchanged; wear evaluates on the escrow copy");
    var probes = new int[1];
    ClearingAfterimage.commit(w,"clearing:9991",at,Blocks.DIAMOND_ORE.getDefaultState(),rewards,(stage,after)->{
      probes[0]++;
      c.assertTrue(w.getBlockState(at).isOf(Blocks.DIAMOND_ORE),"No source publication at IO/proof boundaries");
      var escrow = ((AttachmentTarget)w.getWorldChunk(at)).getAttached(ClearingAfterimage.ESCROW);
      c.assertTrue(escrow==null||!escrow.contains("clearing:9991"),"Escrow stays private before proof");
    });
    c.assertTrue(probes[0]>=8&&w.getBlockState(at).isAir(),"Checked source image published after native proof");
    var file = Files.createTempFile("lv-clearing-source-",".nbt"); CustodyJournal.write(file,read(w,at));
    for(int restart=0;restart<2;restart++) {
      var fresh = CustodyJournal.read(file);
      c.assertTrue(ClearingAfterimage.escrow(fresh).getCompound("clearing:9991").getList("loot",10).equals(rewards.getList("loot",10)),"Exact native escrow survived saved NBT reconstruction");
      c.assertTrue(ItemStack.areEqual(keepsake,inventory(c,foreign,fresh).getStack(0)),"Fresh foreign native inventory is preserved");
    }
    Files.delete(file); c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
  public void durableForeignEditBeforeSourceWriteIsNeverReplacedByStaleWholeChunkAfterimage(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var foreign=at.east();
    w.setBlockState(at,Blocks.STONE.getDefaultState());w.setBlockState(foreign,Blocks.DIRT.getDefaultState());
    var rewards=ClearingAfterimage.rewards(w,at,w.getBlockState(at),new ItemStack(Items.IRON_PICKAXE),c.createMockPlayer(GameMode.SURVIVAL));
    boolean[] changed={false};
    try {
      ClearingAfterimage.commit(w,"clearing:9993",at,w.getBlockState(at),rewards,(name,after)->{
        if(name.equals("write")&&!after){w.setBlockState(foreign,Blocks.GLASS.getDefaultState());NativeStoreCustody.persist(w,foreign);changed[0]=true;}
      });throw new AssertionError("Foreign durable edit was not detected");
    }catch(java.io.IOException expected){c.assertTrue(changed[0],"Native durable foreign edit actually executed");}
    c.assertTrue(w.getBlockState(at).isOf(Blocks.STONE)&&w.getBlockState(foreign).isOf(Blocks.GLASS),"No live source or foreign overwrite");
    var saved=read(w,at);
    c.assertFalse(ClearingAfterimage.escrow(saved).contains("clearing:9993"),"Stale source afterimage never replaced the newer native file");
    // Requiring the old foreign state in this saved snapshot must fail; it really contains glass.
    boolean refused=false;try{ClearingAfterimage.remove(saved,foreign,NbtHelper.fromBlockState(Blocks.DIRT.getDefaultState()));}catch(java.io.IOException expected){refused=true;}
    c.assertTrue(refused,"Actual independently read native snapshot preserves foreign glass");c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
  public void eachSourceNativeWriteSyncReadFailureExposesNeitherLiveAirNorPublicLoot(TestContext c) throws Exception {
    var w=c.getWorld(); var at=c.getAbsolutePos(new BlockPos(3,2,3));
    for(String stage:List.of("write","sync","directory-force","read")) for(boolean after:List.of(false,true)) {
      w.setBlockState(at,Blocks.STONE.getDefaultState());
      ((AttachmentTarget)w.getWorldChunk(at)).setAttached(ClearingAfterimage.ESCROW,new NbtCompound());
      NativeStoreCustody.persist(w,at);
      var reward=ClearingAfterimage.rewards(w,at,w.getBlockState(at),new ItemStack(Items.IRON_PICKAXE),c.createMockPlayer(GameMode.SURVIVAL));
      boolean[] fired={false};
      try { ClearingAfterimage.commit(w,"clearing:9992",at,w.getBlockState(at),reward,(name,post)->{
        if(stage.equals(name)&&post==after){fired[0]=true;throw new java.io.IOException("injected");}
      }); throw new AssertionError("Native failure boundary did not fail"); }
      catch(java.io.IOException expected){c.assertTrue(fired[0],"Actual requested native boundary fired");}
      c.assertTrue(w.getBlockState(at).isOf(Blocks.STONE),"Unproven source change is not live");
      c.assertTrue(((AttachmentTarget)w.getWorldChunk(at)).getAttached(ClearingAfterimage.ESCROW).isEmpty(),"No private escrow published on failed native proof");
      // The saved image can contain the private source debit; its co-saved escrow is
      // the recovery participant. Do not call that a successful public harvest.
      var saved=read(w,at);var escrow=ClearingAfterimage.escrow(saved);
      c.assertTrue(!escrow.contains("clearing:9992")||escrow.getCompound("clearing:9992").getList("loot",10).equals(reward.getList("loot",10)),"Any persisted debit carries its exact native escrow");
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
  public void nativeToolTierWornToolLastUseAndFullRealOutputNeverSilentlyRemoveSource(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var output=at.east(3);
    w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());
    var actor=c.createMockPlayer(GameMode.SURVIVAL);
    for(var item:List.of(new ItemStack(Items.WOODEN_PICKAXE),new ItemStack(Items.DIAMOND_PICKAXE))){
      if(item.isOf(Items.DIAMOND_PICKAXE))item.setDamage(item.getMaxDamage());
      boolean refused=false;try{ClearingAfterimage.rewards(w,at,w.getBlockState(at),item,actor);}catch(java.io.IOException expected){refused=true;}
      c.assertTrue(refused&&w.getBlockState(at).isOf(Blocks.DIAMOND_ORE),"Weak/worn native tool leaves valuable ore intact");
    }
    var lastUse=new ItemStack(Items.DIAMOND_PICKAXE);lastUse.setDamage(lastUse.getMaxDamage()-1);
    var rewards=ClearingAfterimage.rewards(w,at,w.getBlockState(at),lastUse,actor);
    c.assertFalse(rewards.contains("toolAfter"),"Native last use breaks the private tool; no replacement tool is invented");
    c.assertTrue(!rewards.getList("loot",10).isEmpty(),"The legitimate final native use still yields ore loot");
    var store=(Inventory)w.getBlockEntity(output);for(int slot=0;slot<store.size();slot++)store.setStack(slot,new ItemStack(Items.COBBLESTONE,64));
    boolean full=false;try{ClearingStoreAdmission.address(w,output);}catch(java.io.IOException expected){full=true;}
    c.assertTrue(full&&w.getBlockState(at).isOf(Blocks.DIAMOND_ORE),"Real full storage rejects admission before source harvest");
    for(int slot=0;slot<store.size();slot++)c.assertTrue(store.getStack(slot).isOf(Items.COBBLESTONE)&&store.getStack(slot).getCount()==64,"Full output contents remain intact");
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-0",tickLimit=400)
  public void equippedNativeWorkerToolOreAndCollectedStoreSettleAcrossFreshWalObjectsThenRetire(TestContext c) throws Exception {
    var w=c.getWorld();var base=c.getAbsolutePos(new BlockPos(3,2,3));
    var source=new BlockPos((base.getX()>>4)*16+15,base.getY(),base.getZ());var output=source.east(2);var collectorAt=output.east(32);
    w.getChunk(source);w.getChunk(output);w.getChunk(collectorAt);
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(source.west().down(),Blocks.STONE.getDefaultState());
    w.setBlockState(source.west(),Blocks.AIR.getDefaultState());w.setBlockState(source.west().up(),Blocks.AIR.getDefaultState());
    w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(collectorAt,Blocks.BARREL.getDefaultState());
    var collector=(Inventory)w.getBlockEntity(collectorAt);collector.clear();((Inventory)w.getBlockEntity(output)).clear();
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.role("miner");w.spawnEntity(worker);
    var nativeTool=new ItemStack(Items.DIAMOND_PICKAXE);nativeTool.setDamage(12);nativeTool.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Commission tool"));
    var opaque=new NbtCompound();opaque.putByteArray("foreign:payload",new byte[]{1,-1,37});
    nativeTool.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));worker.pack().setStack(0,nativeTool);
    var file=Files.createTempDirectory("lv-clearing-producer-").resolve("wal.nbt");var order=UUID.randomUUID();
    var journal=new ClearingJournal(file,(n,p)->{});journal.authorize(order,Map.of(source.asLong(),NativeCatalog.encode(w.getBlockState(source))));
    var backend=new ClearingHarvest(w,journal,(n,p)->{});String id=backend.begin(order,worker,source,NativeCatalog.encode(w.getBlockState(source)),output,PickaxeItem.class);
    worker.setAiDisabled(true);
    boolean[] complete={false};int[] turns={0};
    c.runAtEveryTick(()->{
      if(complete[0])return;
      try {
        c.assertTrue(++turns[0]<300,"Bounded native clearing fixture settles or reports failure");
        var current=new ClearingJournal(file,(n,p)->{});var active=new ClearingHarvest(w,current,(n,p)->{});
        try { active.step(id,false,!current.get(id).getString("phase").equals("issued")); }
        catch(ClearingHarvest.Wait waiting){return;} // Real native entity data must finish loading.
        if(!current.get(id).getString("phase").equals("issued")&&!current.get(id).getBoolean("toolReturned"))c.assertTrue(worker.pack().getStack(0).isEmpty(),"Real equipped tool privately issued, not fabricated");
        var store=(Inventory)w.getBlockEntity(output);
        for(int slot=0;slot<store.size();slot++)if(!store.getStack(slot).isEmpty()){
          var stack=store.removeStack(slot);int free=-1;for(int i=0;i<collector.size();i++)if(collector.getStack(i).isEmpty()){free=i;break;}
          c.assertTrue(free>=0,"Collector capacity");collector.setStack(free,stack);NativeStoreCustody.persist(w,collectorAt);
        }
        if(!current.get(id).getString("phase").equals("done"))return;
        c.assertTrue(w.getBlockState(source).isAir(),"Approved native ore debit published");
        var saved=NativeStoreCustody.persist(w,collectorAt);var fresh=inventory(c,collectorAt,saved);int diamonds=0,tools=0;
        var expectedTool=ItemStack.fromNbt(w.getRegistryManager(),current.get(id).getCompound("rewards").getCompound("toolAfter")).orElseThrow();
        for(int i=0;i<fresh.size();i++) {var stack=fresh.getStack(i);if(stack.isOf(Items.DIAMOND))diamonds+=stack.getCount();if(ItemStack.areEqual(stack,expectedTool))tools++;}
        var savedWorker=ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid());
        var pack=new net.minecraft.inventory.SimpleInventory(18);FactionCustody.restore(pack,savedWorker.getCompound("living_villages:pack"),w.getRegistryManager());
        c.assertTrue(diamonds==1&&tools==0&&expectedTool.getDamage()==13&&ItemStack.areEqual(pack.getStack(0),expectedTool),"Fresh forced native collector/worker files retain loot and exact opaque worn tool in its original slot");
        c.assertTrue(savedWorker.getCompound(ClearingToolIssue.KEY).getCompound(id+"/return").equals(expectedTool.encode(w.getRegistryManager())),"Actual native returned receipt, beyond matching counts");
        var destination=current.get(id).getCompound("output");active.retire(id);
        var restarted=new ClearingJournal(file,(n,p)->{});c.assertTrue(restarted.retired(id),"Checked monotonic retirement");
        boolean refused=false;try{restarted.issue(order,worker.getUuid(),new ClearingJournal.BlockPosData(source.asLong(),"minecraft:diamond_ore"),0,(NbtCompound)nativeTool.encode(w.getRegistryManager()),destination);}catch(java.io.IOException expected){refused=true;}
        c.assertTrue(refused,"Stale source/order projection never reissues collected harvest");
        complete[0]=true;worker.discard();w.setBlockState(output,Blocks.AIR.getDefaultState());w.setBlockState(collectorAt,Blocks.AIR.getDefaultState());c.complete();
      }catch(Exception ex){throw new RuntimeException(ex);}
    });
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-1",tickLimit=400)
  public void interruptedToolProofThenRemovedWorkerSettlesExactOriginalToolWithoutHarvest(TestContext c) throws Exception {
    departedTool(c,true,"discard");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-2",tickLimit=400)
  public void removalBeforeToolProofDebitsRealToolBeforeOriginalEntityDisappears(TestContext c) throws Exception {
    departedTool(c,false,"discard");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-3",tickLimit=400)
  public void nativeWorkerDeathReturnsOriginalToolToCheckedRecipientBeforeCancellationCompletes(TestContext c) throws Exception {
    departedTool(c,false,"death");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-4",tickLimit=400)
  public void issuedToolSurvivesNativeUnloadedRemovalReasonAndCancellation(TestContext c) throws Exception {
    departedTool(c,false,"unloaded");
  }

  private void departedTool(TestContext c, boolean interrupt, String reason) throws Exception {
    var w=c.getWorld();var source=c.getAbsolutePos(new BlockPos(3,2,3));var output=source.east(3);
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());
    w.setBlockState(source.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(source.west(),Blocks.AIR.getDefaultState());w.setBlockState(source.west().up(),Blocks.AIR.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(true);w.spawnEntity(worker);
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(19);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Never replace this tool"));worker.pack().setStack(0,exact.copy());
    var file=Files.createTempDirectory("lv-clearing-departure-").resolve("wal.nbt");var order=UUID.randomUUID();var j=new ClearingJournal(file,(a,b)->{});
    j.authorize(order,Map.of(source.asLong(),NativeCatalog.encode(w.getBlockState(source))));
    var fault=new ClearingHarvest(w,j,(name,after)->{if(interrupt&&name.equals("tool-forced-proof")&&after)throw new java.io.IOException("interrupt after actual forced tool bytes");});
    var id=fault.begin(order,worker,source,NativeCatalog.encode(w.getBlockState(source)),output,PickaxeItem.class);boolean[] removed={false},done={false};int[] turns={0};
    c.runAtEveryTick(()->{
      if(done[0])return;
      try {
        c.assertTrue(++turns[0]<300,"Bounded departure settlement");
        if(!removed[0]) {
          try { RouteEntityIO.validate(w,worker); } catch(java.io.IOException loading){return;}
          if(reason.equals("unloaded"))fault.step(id,false,false);
          if(interrupt)try { fault.step(id,false,false);throw new AssertionError("Required actual tool proof fault did not fire"); }
          catch(ClearingHarvest.Wait loading){return;}
          catch(java.io.IOException injected){c.assertTrue(injected.getMessage().contains("interrupt"),"Exact native proof interrupted");}
          if(reason.equals("death"))worker.kill();
          else if(reason.equals("unloaded"))worker.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
          else worker.discard();
          removed[0]=true;
          if(!reason.equals("death"))c.assertTrue(w.getEntity(worker.getUuid())==null,"Original native worker actually removed");
        }
        var fresh=new ClearingJournal(file,(a,b)->{});var backend=new ClearingHarvest(w,fresh,(a,b)->{});backend.step(id,true,true);
        if(!fresh.get(id).getString("phase").equals("done")||w.getEntity(worker.getUuid())!=null)return;
        c.assertTrue(w.getBlockState(source).isOf(Blocks.DIAMOND_ORE),"Cancellation/death before source proof preserves native ore");
        var physical=GraveDisk.chunk(w,new ChunkPos(output),false);var pack=inventory(c,output,physical);int copies=0;
        for(int slot=0;slot<pack.size();slot++)if(ItemStack.areEqual(pack.getStack(slot),exact))copies++;
        c.assertEquals(copies,1,"Forced physical native recipient retains exactly the original opaque unworn tool without original entity");
        c.assertTrue(physical.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":tool"),"Actual independent retained recipient receipt");
        backend.retire(id);done[0]=true;c.complete();
      }catch(ClearingHarvest.Wait loading){ /* Native entity file must be fully loaded first. */ }
      catch(Exception ex){throw new RuntimeException(ex);}
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-5",tickLimit=500)
  public void exactOpaqueToolReturnsAndIsReissuedAcrossTwoNativeOreCells(TestContext c) throws Exception { twoCells(c,false); }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-6",tickLimit=500)
  public void nativeLastTwoUsesBreakToolOnlyAfterSecondProvenCell(TestContext c) throws Exception { twoCells(c,true); }

  private void twoCells(TestContext c, boolean breaks) throws Exception {
    var w=c.getWorld();var first=c.getAbsolutePos(new BlockPos(3,2,3));var second=first.north();var output=first.east(3);
    for(var at:List.of(first,second))w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());
    w.setBlockState(first.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(first.west(),Blocks.AIR.getDefaultState());w.setBlockState(first.west().up(),Blocks.AIR.getDefaultState());
    w.setBlockState(output,Blocks.BARREL.getDefaultState());var store=(Inventory)w.getBlockEntity(output);store.clear();
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(first.getX()-.5,first.getY(),first.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(true);w.spawnEntity(worker);
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(breaks?exact.getMaxDamage()-2:12);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Same two-cell tool"));worker.pack().setStack(0,exact.copy());
    var file=Files.createTempDirectory("lv-clearing-two-cells-").resolve("wal.nbt");var order=UUID.randomUUID();var j=new ClearingJournal(file,(a,b)->{});var cells=new LinkedHashMap<Long,String>();
    cells.put(first.asLong(),NativeCatalog.encode(w.getBlockState(first)));cells.put(second.asLong(),NativeCatalog.encode(w.getBlockState(second)));j.authorizeBatch(order,"unchanged-two-cell-design",0,cells);
    int[] cursor={0},turns={0};String[] active={null};boolean[] done={false};
    c.runAtEveryTick(()->{
      if(done[0])return;
      try {
        c.assertTrue(++turns[0]<400,"Bounded two-cell native fixture");
        var fresh=new ClearingJournal(file,(a,b)->{});var backend=new ClearingHarvest(w,fresh,(a,b)->{});
        if(active[0]==null) {
          var at=cursor[0]==0?first:second;
          active[0]=backend.begin(order,worker,at,NativeCatalog.encode(w.getBlockState(at)),output,PickaxeItem.class);
          if(cursor[0]==1)c.assertTrue(ItemStack.areEqual(ItemStack.fromNbt(w.getRegistryManager(),fresh.get(active[0]).getCompound("tool")).orElseThrow(),worker.pack().getStack(0)),"Second operation issues the exact previously returned native payload");
        }
        backend.step(active[0],false,true);var r=fresh.get(active[0]);
        if(!r.getString("phase").equals("done"))return;
        c.assertEquals(fresh.plan(order).getInt("progress"),cursor[0],"Native recipient settled before cursor authority advances");
        fresh.advance(active[0]);backend.retire(active[0]);active[0]=null;cursor[0]++;
        var restarted=new ClearingJournal(file,(a,b)->{});c.assertEquals(restarted.plan(order).getInt("progress"),cursor[0],"Fresh checked native cursor");
        if(cursor[0]==1){c.assertEquals(worker.pack().getStack(0).getDamage(),exact.getDamage()+1,"One native use, returned for reuse");return;}
        c.assertTrue(w.getBlockState(first).isAir()&&w.getBlockState(second).isAir(),"Both independently proven native source debits");
        var physical=GraveDisk.chunk(w,new ChunkPos(output),false);var saved=inventory(c,output,physical);int diamonds=0;for(int slot=0;slot<saved.size();slot++)if(saved.getStack(slot).isOf(Items.DIAMOND))diamonds+=saved.getStack(slot).getCount();
        c.assertEquals(diamonds,2,"Actual forced native output retains both results");
        if(breaks)c.assertTrue(worker.pack().getStack(0).isEmpty(),"Actual postMine breaks tool on second final use, no replacement fabricated");
        else {var expected=exact.copy();expected.setDamage(exact.getDamage()+2);c.assertTrue(ItemStack.areEqual(worker.pack().getStack(0),expected),"Exact original components and two native uses retained");}
        done[0]=true;worker.discard();c.complete();
      }catch(ClearingHarvest.Wait loading){ }
      catch(Exception ex){throw new RuntimeException(ex);}
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-orders",tickLimit=600)
  public void frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign(TestContext c) throws Exception {
    var w=c.getWorld();var source=c.getAbsolutePos(new BlockPos(3,2,3));var trunk=source.north(4);var output=source.east(3);
    for(int x=-16;x<=16;x+=16)for(int z=-16;z<=16;z+=16)w.getChunk(trunk.add(x,0,z));
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());((Inventory)w.getBlockEntity(output)).clear();
    w.setBlockState(trunk.down(),Blocks.DIRT.getDefaultState());for(int y=0;y<3;y++)w.setBlockState(trunk.up(y),Blocks.JUNGLE_LOG.getDefaultState());
    for(var d:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST))w.setBlockState(trunk.up(2).offset(d),Blocks.JUNGLE_LEAVES.getDefaultState().with(LeavesBlock.DISTANCE,1).with(LeavesBlock.PERSISTENT,false));
    var cocoa=trunk.east();w.setBlockState(cocoa,Blocks.COCOA.getDefaultState().with(CocoaBlock.AGE,2).with(CocoaBlock.FACING,Direction.WEST));
    var tree=TreeFelling.survey(w,trunk,p->false);c.assertTrue(tree!=null&&tree.attachments().contains(cocoa),"Actual recognized native tree includes valuable mature cocoa");
    var town=new com.google.gson.JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.add("stores",new com.google.gson.JsonArray());town.getAsJsonArray("stores").add(output.asLong());
    var miner=VillageEntities.WORKER.create(w);var logger=VillageEntities.WORKER.create(w);
    for(var pair:List.of(new Object[]{miner,source.west(),"miner"},new Object[]{logger,trunk.west(),"lumberjack"})){
      var worker=(WorkerEntity)pair[0];var at=(BlockPos)pair[1];w.setBlockState(at.down(),Blocks.STONE.getDefaultState());w.setBlockState(at,Blocks.AIR.getDefaultState());w.setBlockState(at.up(),Blocks.AIR.getDefaultState());worker.refreshPositionAndAngles(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);worker.role((String)pair[2]);worker.membership(town);worker.setAiDisabled(true);w.spawnEntity(worker);
    }
    miner.pack().setStack(0,new ItemStack(Items.DIAMOND_PICKAXE));logger.pack().setStack(0,new ItemStack(Items.DIAMOND_AXE));
    var all=new ArrayList<BlockPos>();all.add(source);for(var group:List.of(tree.attachments(),tree.leaves(),tree.logs()))all.addAll(group);
    var job=new com.google.gson.JsonObject();job.addProperty("phase","funding");job.addProperty("x",source.getX());job.addProperty("y",source.getY()-1);job.addProperty("z",source.getZ());job.addProperty("layoutSeed",971);job.addProperty("clearingRequired",true);job.add("palette",new com.google.gson.JsonObject());
    var template=new com.google.gson.JsonObject();var blocks=new com.google.gson.JsonArray();var before=new com.google.gson.JsonArray();var palette=new com.google.gson.JsonArray();var frozen=new com.google.gson.JsonArray();
    for(var at:all){var cell=new com.google.gson.JsonArray();cell.add(at.getX()-source.getX());cell.add(at.getY()-source.getY()+1);cell.add(at.getZ()-source.getZ());cell.add(0);blocks.add(cell);before.add(palette.size());palette.add(NativeCatalog.encode(w.getBlockState(at)));
      var f=new com.google.gson.JsonObject();var p=new com.google.gson.JsonObject();p.addProperty("x",at.getX());p.addProperty("y",at.getY());p.addProperty("z",at.getZ());f.add("at",p);f.addProperty("before",NativeCatalog.encode(w.getBlockState(at)));f.addProperty("kind",at.equals(source)?"terrain":"tree");f.addProperty("tool",at.equals(source)?"pickaxe":"axe");frozen.add(f);}
    template.add("blocks",blocks);job.add("template",template);job.add("before",before);job.add("beforePalette",palette);town.add("job",job);var design=template.deepCopy();
    var o=new com.google.gson.JsonObject();o.addProperty("schema",1);o.addProperty("id",UUID.randomUUID().toString());o.addProperty("binding",ClearingOrders.binding(town));o.addProperty("reviewComplete",true);o.addProperty("surveyCursor",blocks.size());o.addProperty("cursor",0);o.addProperty("state","approved");o.addProperty("reason","Native fixture approval");o.addProperty("cancel",false);o.add("operation",com.google.gson.JsonNull.INSTANCE);o.add("cells",frozen);o.add("batches",new com.google.gson.JsonArray());o.addProperty("batchIndex",0);
    var origin=new com.google.gson.JsonObject();origin.addProperty("x",source.getX());origin.addProperty("y",source.getY()-1);origin.addProperty("z",source.getZ());o.add("origin",origin);var crew=new com.google.gson.JsonObject();crew.addProperty("miner",miner.getUuidAsString());crew.addProperty("lumberjack",logger.getUuidAsString());o.add("crew",crew);town.add("clearing",o);
    boolean[] done={false};int[] turns={0};var seen=new HashSet<UUID>();
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(++turns[0]<500,"Bounded native high-level order fixture");ClearingOrders.stepNative(w,town,o,true);
      if(!o.get("operation").isJsonNull()){var r=ClearingOrders.journal(w).get(o.get("operation").getAsString());seen.add(r.getUuid("worker"));}
      c.assertTrue(template.equals(design)&&job.get("layoutSeed").getAsInt()==971,"Original commissioned design and seed unchanged throughout clearing");
      if(!o.get("state").getAsString().equals("clear"))return;
      c.assertTrue(seen.contains(miner.getUuid())&&seen.contains(logger.getUuid()),"Both assigned native crews performed their own operations");
      c.assertFalse(job.has("clearingRequired"),"Only completed clear proof releases original construction gate");
      int cocoaBeans=0;var nativeStore=inventory(c,output,GraveDisk.chunk(w,new ChunkPos(output),false));for(int n=0;n<nativeStore.size();n++)if(nativeStore.getStack(n).isOf(Items.COCOA_BEANS))cocoaBeans+=nativeStore.getStack(n).getCount();c.assertTrue(cocoaBeans>=3,"Actual native mature cocoa harvest retained before supporting logs removed");
      done[0]=true;miner.discard();logger.discard();c.complete();
    }catch(ClearingHarvest.Wait loading){}catch(Exception ex){throw new RuntimeException(ex);}});
  }


}
