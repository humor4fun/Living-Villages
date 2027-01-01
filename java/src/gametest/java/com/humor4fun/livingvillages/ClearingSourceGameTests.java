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
  /** Controlled fixture precondition only; NOT evidence that a player-built test ore was world-generated. */
  static BlockPos fixtureNatural(net.minecraft.server.world.ServerWorld w,BlockPos at) {
    var target=(AttachmentTarget)w.getWorldChunk(at);var previous=target.getAttached(ClearingProtection.ORIGIN);var origin=previous==null?new NbtCompound():previous.copy();origin.putInt("version",2);origin.putBoolean("generated",true);
    var sections=origin.getCompound("sections").copy();String section=Integer.toString(at.getY()>>4);var bits=sections.contains(section)?sections.getLongArray(section):new long[64];int index=((at.getY()&15)<<8)|((at.getZ()&15)<<4)|(at.getX()&15);bits[index>>>6]&=~(1L<<(index&63));sections.putLongArray(section,bits);origin.put("sections",sections);target.setAttached(ClearingProtection.ORIGIN,origin);return at;
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-miner-custody",tickLimit=400)
  public void retainedNativeMineReceiptExcludesClearingAndClearingExcludesNewMineDebit(TestContext c) throws Exception {
    var w=c.getWorld();var feet=c.getAbsolutePos(new BlockPos(3,2,3));var mine=feet.east();var face=feet.north();var output=feet.south(2);
    var worker=VillageEntities.WORKER.create(w);var chunks=new ClearingFixtureJobs.Chunks(w,feet,mine,face,output);
    try {
    w.setBlockState(feet.down(),Blocks.STONE.getDefaultState());w.setBlockState(feet,Blocks.AIR.getDefaultState());w.setBlockState(feet.up(),Blocks.AIR.getDefaultState());
    w.setBlockState(mine,Blocks.IRON_ORE.getDefaultState());w.setBlockState(face,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());fixtureNatural(w,face);
    worker.role("miner");worker.setAiDisabled(true);worker.refreshPositionAndAngles(feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,0);
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(17);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Retained mine original"));worker.pack().setStack(0,exact.copy());
    // A second legitimate tool must not let a different producer bypass the held first one.
    worker.pack().setStack(1,new ItemStack(Items.DIAMOND_PICKAXE));c.assertTrue(w.spawnEntity(worker),"Actual native collision worker registered");
    var journal=new ClearingJournal(Files.createTempDirectory("lv-mine-clearing-collision-").resolve("wal.nbt"),(name,after)->{});
    var order=UUID.randomUUID();journal.authorize(order,Map.of(face.asLong(),NativeCatalog.encode(w.getBlockState(face))));var backend=new ClearingHarvest(w,journal,(name,after)->{});
    boolean[] done={false};int[] ticks={0};String[] clearing={null};
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(++ticks[0]<300,"Bounded real Miner/clearing collision settlement");
      if(clearing[0]==null){
        try{RouteEntityIO.validate(w,worker);}catch(java.io.IOException loading){return;}
        var state=w.getBlockState(mine);var drops=Block.getDroppedStacks(state,w,mine,null,worker,worker.pack().getStack(0));
        try{MineCustody.edit(w,worker,mine,state,Blocks.AIR.getDefaultState(),worker.pack().getStack(0),drops,true,()->{throw new IllegalArgumentException("Owned receipt interruption");});throw new AssertionError("Native mine cutpoint did not execute");}
        catch(IllegalArgumentException cut){if(!"Owned receipt interruption".equals(cut.getMessage()))throw cut;}
        c.assertTrue(MineCustody.pending(worker)&&w.getBlockState(mine).isAir(),"Real checked mine debit and retained native carrier receipt exist");
        var held=worker.work.copy();var pack=FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager());var receipts=MineCustody.ledger(w,mine);
        c.assertTrue(receipts.containsUuid(worker.getUuidAsString())&&receipts.getUuid(worker.getUuidAsString()).equals(held.getCompound("mineHold").getUuid("operation")),"Actual source receipt binds original worker and operation");
        c.assertTrue(GraveDisk.chunk(w,new ChunkPos(mine),false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound("living_villages:mine_edits").equals(receipts),"Independent native source file retains the exact mine operation receipt");
        c.assertTrue(ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid()).getCompound("living_villages:work").equals(held),"Independent native entity region retains the original pending carrier journal");
        collisionRefused(()->ClearingOrders.requireCrewAvailable(worker),"retained Miner");
        boolean refused=false;try{backend.begin(order,worker,face,NativeCatalog.encode(w.getBlockState(face)),output,PickaxeItem.class);}catch(ClearingHarvest.Wait busy){refused=busy.getMessage().contains("retained Miner");}
        c.assertTrue(refused&&journal.ids().isEmpty(),"Pending native mine refuses clearing before any operation/tool issuance");
        collisionRefused(()->worker.role("citizen"),"mine");worker.role("miner");
        c.assertTrue(worker.work.equals(held)&&FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager()).equals(pack)&&MineCustody.ledger(w,mine).equals(receipts)&&w.getBlockState(face).isOf(Blocks.DIAMOND_ORE),"Refused assignment, role and harvest preserve exact held pack, source receipt and foreign face");
        var expected=held.getCompound("mineHold").getCompound("after").copy();MineCustody.recover(w,worker);
        c.assertTrue(!MineCustody.pending(worker)&&FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager()).equals(expected)&&MineCustody.ledger(w,mine).isEmpty(),"Original mine recovery remains reachable and returns exact native loot/wear once");
        // Saved producer assignments also survive without a currently in-flight debit.
        var settledWork=worker.work.copy();
        worker.work.putLong("site",feet.asLong());worker.work.putString("excavate","minecraft:iron_ore");worker.work.putInt("cursor",0);
        collisionRefused(()->ClearingOrders.requireCrewAvailable(worker),"old Miner order");collisionRefused(()->worker.role("citizen"),"old Miner order");
        boolean ordered=false;try{backend.begin(order,worker,face,NativeCatalog.encode(w.getBlockState(face)),output,PickaxeItem.class);}catch(ClearingHarvest.Wait heldOrder){ordered=heldOrder.getMessage().contains("old Miner order");}
        c.assertTrue(ordered&&journal.ids().isEmpty(),"Unfinished Miner order cannot be silently reassigned into construction");
        worker.work.putInt("cursor",1);ClearingOrders.requireCrewAvailable(worker);worker.work=settledWork.copy();
        for(String key:List.of("timberDelivery","renewRoot")){
          if(key.equals("timberDelivery"))worker.work.putBoolean(key,true);else worker.work.putLong(key,face.asLong());
          var forestry=worker.work.copy();var originalPack=FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager());
          collisionRefused(()->ClearingOrders.requireCrewAvailable(worker),"timber delivery");collisionRefused(()->worker.role("citizen"),"timber delivery");
          boolean retained=false;try{backend.begin(order,worker,face,NativeCatalog.encode(w.getBlockState(face)),output,PickaxeItem.class);}catch(ClearingHarvest.Wait assigned){retained=assigned.getMessage().contains("timber delivery");}
          c.assertTrue(retained&&journal.ids().isEmpty()&&worker.work.equals(forestry)&&FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager()).equals(originalPack)&&w.getBlockState(face).isOf(Blocks.DIAMOND_ORE),"Saved delivery or renewal assignment survives refusal without a new harvest or debit");
          worker.work=settledWork.copy();
        }
        ClearingOrders.requireCrewAvailable(worker);
        clearing[0]=backend.begin(order,worker,face,NativeCatalog.encode(w.getBlockState(face)),output,PickaxeItem.class);
        var before=FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager());
        collisionRefused(()->WorkerMining.commission(w,new com.google.gson.JsonObject(),worker,feet),"plot clearing");
        collisionRefused(()->MineCustody.edit(w,worker,mine,Blocks.AIR.getDefaultState(),Blocks.AIR.getDefaultState(),worker.pack().getStack(0),List.of(),true),"plot clearing");
        c.assertTrue(!MineCustody.pending(worker)&&FactionCustody.inventoryNbt(worker.pack(),w.getRegistryManager()).equals(before)&&w.getBlockState(face).isOf(Blocks.DIAMOND_ORE),"Accepted clearing authority refuses both new mine entrypoints without debit");
        boolean roleRefused=false;try{worker.role("citizen");}catch(IllegalArgumentException busy){roleRefused=true;}c.assertTrue(roleRefused,"Native clearing authority also protects role reassignment");
      }
      try{backend.step(clearing[0],true,false);}catch(ClearingHarvest.Wait loading){return;}
      if(!journal.get(clearing[0]).getString("phase").equals("aborted"))return;
      backend.retire(clearing[0]);journal.finishOrder(order);worker.role("citizen");
      c.assertTrue(!ClearingToolIssue.busy(worker)&&w.getBlockState(face).isOf(Blocks.DIAMOND_ORE)&&worker.pack().getStack(0).getDamage()==18,"Cancellation releases only clearing authority without extra tool wear or terrain debit");
      done[0]=true;worker.discard();chunks.close();c.complete();
    }catch(Throwable failure){done[0]=true;try{if(MineCustody.pending(worker))MineCustody.recover(w,worker);if(clearing[0]!=null)backend.step(clearing[0],true,false);}catch(Throwable cleanup){failure.addSuppressed(cleanup);}finally{worker.discard();chunks.close();}throw new RuntimeException(failure);}});
    }catch(Exception|Error failure){worker.discard();try{chunks.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}throw failure;}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-cancel-reopen",tickLimit=500)
  public void committedCancelReopensWithFalseCallerAndReturnsOriginalToolWithoutHarvest(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var output=at.east(2);
    var worker=VillageEntities.WORKER.create(w);var chunks=new ClearingFixtureJobs.Chunks(w,at,output);
    try {
      for(int x=-2;x<=3;x++)for(int z=-2;z<=2;z++){
        var feet=at.add(x,0,z);w.setBlockState(feet.down(),Blocks.STONE.getDefaultState());w.setBlockState(feet,Blocks.AIR.getDefaultState());w.setBlockState(feet.up(),Blocks.AIR.getDefaultState());
      }
      w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());fixtureNatural(w,at);
      worker.refreshPositionAndAngles(at.getX()-.5,at.getY(),at.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(true);c.assertTrue(w.spawnEntity(worker),"Actual cancellation worker registered");
      var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(18);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Original cancelled escrow tool"));
      var opaque=new NbtCompound();opaque.putByteArray("foreign:cancel-tool",new byte[]{-1,0,24,89});exact.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));worker.pack().setStack(0,exact.copy());
      var file=Files.createTempDirectory("lv-cancel-reopen-").resolve("wal.nbt");boolean[] armed={false},cut={false},done={false};int[] turns={0};
      var journal=new ClearingJournal[]{new ClearingJournal(file,(name,after)->{if(armed[0]&&name.equals("committed-read")&&after){armed[0]=false;cut[0]=true;throw new java.io.IOException("Owned durable cancellation cutpoint");}})};
      var order=UUID.randomUUID();journal[0].authorize(order,Map.of(at.asLong(),NativeCatalog.encode(w.getBlockState(at))));
      var backend=new ClearingHarvest[]{new ClearingHarvest(w,journal[0],(name,after)->{})};String id=backend[0].begin(order,worker,at,NativeCatalog.encode(w.getBlockState(at)),output,PickaxeItem.class);
      c.runAtEveryTick(()->{if(done[0])return;try{
        c.assertTrue(++turns[0]<400,"Bounded real cancellation WAL reopen fixture");
        if(!cut[0]){
          try{RouteEntityIO.validate(w,worker);}catch(java.io.IOException loading){return;}
          if(!journal[0].get(id).getString("phase").equals("evaluated")){backend[0].step(id,false,false);return;}
          c.assertTrue(worker.pack().getStack(0).isEmpty(),"Original tool really privately issued before cancellation");
          c.assertTrue(ItemStack.fromNbt(w.getRegistryManager(),journal[0].get(id).getCompound("rewards").getCompound("toolAfter")).orElseThrow().getDamage()==19,"Native evaluation staged real mining wear, not yet a source debit or public worn tool");
          var nativeWorker=ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid());
          c.assertTrue(nativeWorker.getCompound(ClearingToolIssue.KEY).getCompound(id).equals(exact.encode(w.getRegistryManager())),"Forced native private tool receipt, not matching counts alone");
          armed[0]=true;
          try{backend[0].step(id,true,false);throw new AssertionError("Committed cancellation cutpoint not reached");}
          catch(java.io.IOException fault){if(!"Owned durable cancellation cutpoint".equals(fault.getMessage()))throw fault;}
          journal[0]=new ClearingJournal(file,(name,after)->{});backend[0]=new ClearingHarvest(w,journal[0],(name,after)->{});
          c.assertTrue(cut[0]&&journal[0].get(id).getBoolean("cancelRequested")&&journal[0].get(id).getString("phase").equals("evaluated"),"Cancellation committed before old caller control could save");
        }
        backend[0].step(id,false,true); // Simulate unchanged/older town JSON saying not cancelled.
        var r=journal[0].get(id);c.assertTrue(r.getBoolean("cancelRequested")&&!r.getBoolean("harvested")&&w.getBlockState(at).isOf(Blocks.DIAMOND_ORE),"Saved cancellation prevents any new native source debit despite false caller");
        var store=(Inventory)w.getBlockEntity(output);for(int slot=0;slot<store.size();slot++)c.assertTrue(store.getStack(slot).isEmpty(),"Unaccepted evaluated loot is never public harvest");
        if(!r.getString("phase").equals("done"))return;
        c.assertTrue(ItemStack.areEqual(exact,worker.pack().getStack(0)),"Original unworn opaque tool returned once; evaluated wear discarded");
        var saved=ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid());
        c.assertTrue(saved.getCompound(ClearingToolIssue.KEY).getCompound(id+"/return").equals(exact.encode(w.getRegistryManager())),"Forced native return receipt retains original exact tool");
        var pack=new net.minecraft.inventory.SimpleInventory(18);FactionCustody.restore(pack,saved.getCompound("living_villages:pack"),w.getRegistryManager());c.assertTrue(ItemStack.areEqual(exact,pack.getStack(0)),"Independent native returned tool remains physically present");
        backend[0].step(id,false,true);c.assertTrue(ItemStack.areEqual(exact,worker.pack().getStack(0)),"Repeated false caller never repeats tool return");
        backend[0].retire(id);journal[0].finishOrder(order);done[0]=true;worker.discard();chunks.close();c.complete();
      }catch(ClearingHarvest.Wait loading){}catch(Throwable failure){done[0]=true;try{backend[0].step(id,true,true);}catch(Throwable cleanup){failure.addSuppressed(cleanup);}finally{worker.discard();chunks.close();}throw new RuntimeException(failure);}});
    }catch(Exception|Error failure){worker.discard();try{chunks.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}throw failure;}
  }

  private static void collisionRefused(Runnable action,String reason){
    try{action.run();}catch(IllegalArgumentException expected){if(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains(reason.toLowerCase(java.util.Locale.ROOT)))return;throw expected;}
    throw new AssertionError("Expected native custody refusal: "+reason);
  }

  private static NbtCompound read(net.minecraft.server.world.ServerWorld w, BlockPos at) {
    return ((StorageIoWorker) w.getChunkManager().getChunkIoWorker()).readChunkData(new ChunkPos(at)).join().orElseThrow();
  }

  /** Whole-chunk preservation cases need a distinct neighbor in THAT participant image. */
  private static BlockPos sameParticipantNeighbor(BlockPos at) {
    return (at.getX()&15)==15?at.west():at.east();
  }

  private static Inventory inventory(TestContext c, BlockPos at, NbtCompound image) {
    c.assertTrue(image.contains("xPos",3)&&image.contains("zPos",3)&&image.getInt("xPos")== (at.getX()>>4)&&image.getInt("zPos")== (at.getZ()>>4),"Saved native inventory image must belong to its actual collector chunk");
    for (var raw : image.getList("block_entities", 10)) {
      var n = (NbtCompound) raw;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
        return (Inventory) BlockEntity.createFromNbt(at, Blocks.BARREL.getDefaultState(), n, c.getWorld().getRegistryManager());
    }
    throw new AssertionError("Actual saved physical store missing");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE, batchId="clearing-source", tickLimit=400)
  public void privateSourceAfterimageContainsExactSilkLootAndWearWhileForeignInventorySurvives(TestContext c) throws Exception {
    var w = c.getWorld(); var at = c.getAbsolutePos(new BlockPos(3,2,3)); var foreign=sameParticipantNeighbor(at);
    try(var chunks=new ClearingFixtureJobs.Chunks(w,at,foreign)){
    c.assertTrue(new ChunkPos(at).equals(new ChunkPos(foreign))&&!at.equals(foreign),"Foreign preservation witness belongs to the same native source image");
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
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
  public void durableForeignEditBeforeSourceWriteIsNeverReplacedByStaleWholeChunkAfterimage(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var foreign=sameParticipantNeighbor(at);
    try(var chunks=new ClearingFixtureJobs.Chunks(w,at,foreign)){
    c.assertTrue(new ChunkPos(at).equals(new ChunkPos(foreign))&&!at.equals(foreign),"Foreign preservation witness belongs to the same native source image");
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
    // Positive native palette validation prevents an unrelated wrong-chunk/read
    // error from masquerading as proof that the newer foreign glass survived.
    ClearingAfterimage.remove(saved,foreign,NbtHelper.fromBlockState(Blocks.GLASS.getDefaultState())); // Unpublished copy only.
    boolean refused=false;try{ClearingAfterimage.remove(saved,foreign,NbtHelper.fromBlockState(Blocks.DIRT.getDefaultState()));}catch(java.io.IOException expected){refused=true;}
    c.assertTrue(refused,"Actual independently read native snapshot preserves foreign glass");ClearingRecovery.recoverSource(w,"clearing:9993",at,Blocks.STONE.getDefaultState(),rewards);c.complete();
    }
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
      ClearingRecovery.recoverSource(w,"clearing:9992",at,Blocks.STONE.getDefaultState(),reward);
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
  public void nativeToolTierWornToolLastUseAndFullRealOutputNeverSilentlyRemoveSource(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var output=at.east(2);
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
    // getChunk alone is not a ticket across native ticks. Own every participant
    // and the worker's bounded neighboring approach chunks until terminal proof.
    var requiredChunks=new LinkedHashSet<ChunkPos>();
    for(var at:List.of(source,output,collectorAt)){var center=new ChunkPos(at);for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)requiredChunks.add(new ChunkPos(center.x+dx,center.z+dz));}
    var acquired=new LinkedHashSet<ChunkPos>();
    Runnable release=()->{for(var chunk:acquired)w.setChunkForced(chunk.x,chunk.z,false);acquired.clear();};
    WorkerEntity worker=VillageEntities.WORKER.create(w);
    try {
    for(var chunk:requiredChunks){if(!w.getForcedChunks().contains(chunk.toLong())){acquired.add(chunk);w.setChunkForced(chunk.x,chunk.z,true);}w.getChunk(chunk.getStartPos());}
    c.assertTrue(List.of(source,output,collectorAt).stream().allMatch(w::isChunkLoaded),"All actual source/entity/output/collector participants are held loaded by fixture tickets");
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(source.west().down(),Blocks.STONE.getDefaultState());
    w.setBlockState(source.west(),Blocks.AIR.getDefaultState());w.setBlockState(source.west().up(),Blocks.AIR.getDefaultState());
    w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(collectorAt,Blocks.BARREL.getDefaultState());
    var collector=(Inventory)w.getBlockEntity(collectorAt);collector.clear();((Inventory)w.getBlockEntity(output)).clear();
    worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.role("miner");w.spawnEntity(worker);
    var nativeTool=new ItemStack(Items.DIAMOND_PICKAXE);nativeTool.setDamage(12);nativeTool.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Commission tool"));
    var opaque=new NbtCompound();opaque.putByteArray("foreign:payload",new byte[]{1,-1,37});
    nativeTool.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));worker.pack().setStack(0,nativeTool);
    var file=Files.createTempDirectory("lv-clearing-producer-").resolve("wal.nbt");var order=UUID.randomUUID();
    var journal=new ClearingJournal(file,(n,p)->{});journal.authorize(order,Map.of(source.asLong(),NativeCatalog.encode(w.getBlockState(source))));
    var backend=new ClearingHarvest(w,journal,(n,p)->{});String id=backend.begin(order,worker,fixtureNatural(w,source),NativeCatalog.encode(w.getBlockState(source)),output,PickaxeItem.class);
    worker.setAiDisabled(false);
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
          var admission=((AttachmentTarget)w.getWorldChunk(output)).getAttached(ClearingStoreAdmission.RECEIPTS);
          c.assertTrue(admission!=null&&!admission.isEmpty(),"Actual collected loot retains its native public admission receipt");
          var savedOutput=NativeStoreCustody.persist(w,output);
          c.assertTrue(savedOutput.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).equals(admission),"Ordinary save after physical collection retains exact native admission metadata before cursor commit");
          c.assertTrue(GraveDisk.chunk(w,new ChunkPos(output),false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).equals(admission),"Independent forced region still holds the collected receipt after items moved to the real collector");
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
        complete[0]=true;try{ClearingFrontier.reset(worker);worker.discard();w.setBlockState(output,Blocks.AIR.getDefaultState());w.setBlockState(collectorAt,Blocks.AIR.getDefaultState());}finally{release.run();}c.complete();
      }catch(Exception|Error ex){complete[0]=true;try{ClearingFrontier.reset(worker);worker.discard();}finally{release.run();}throw new RuntimeException(ex);}
    });
    }catch(Exception|Error setupFailure){try{ClearingFrontier.reset(worker);worker.discard();}finally{release.run();}throw setupFailure;}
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
    var w=c.getWorld();var source=c.getAbsolutePos(new BlockPos(3,2,3));var output=source.east(2);
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());
    w.setBlockState(source.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(source.west(),Blocks.AIR.getDefaultState());w.setBlockState(source.west().up(),Blocks.AIR.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(false);w.spawnEntity(worker);
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(19);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Never replace this tool"));worker.pack().setStack(0,exact.copy());
    var file=Files.createTempDirectory("lv-clearing-departure-").resolve("wal.nbt");var order=UUID.randomUUID();var j=new ClearingJournal(file,(a,b)->{});
    j.authorize(order,Map.of(source.asLong(),NativeCatalog.encode(w.getBlockState(source))));
    var fault=new ClearingHarvest(w,j,(name,after)->{if(interrupt&&name.equals("tool-forced-proof")&&after)throw new java.io.IOException("interrupt after actual forced tool bytes");});
    var id=fault.begin(order,worker,fixtureNatural(w,source),NativeCatalog.encode(w.getBlockState(source)),output,PickaxeItem.class);boolean[] removed={false},done={false};int[] turns={0};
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
    var w=c.getWorld();var first=c.getAbsolutePos(new BlockPos(3,2,3));var second=first.north();var output=first.east(2);
    for(var at:List.of(first,second))w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());
    w.setBlockState(first.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(first.west(),Blocks.AIR.getDefaultState());w.setBlockState(first.west().up(),Blocks.AIR.getDefaultState());
    w.setBlockState(output,Blocks.BARREL.getDefaultState());var store=(Inventory)w.getBlockEntity(output);store.clear();
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(first.getX()-.5,first.getY(),first.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(false);w.spawnEntity(worker);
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
          active[0]=backend.begin(order,worker,fixtureNatural(w,at),NativeCatalog.encode(w.getBlockState(at)),output,PickaxeItem.class);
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

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-worker-orders",tickLimit=2000)
  public void frozenOrderUsesBothCrewsRetainsTreeAttachmentsAndResumesOnlyOriginalDesign(TestContext c) throws Exception {
    var w=c.getWorld();var source=c.getAbsolutePos(new BlockPos(3,2,3));var trunk=source.north(4);var output=source.east(2);
    var town=new com.google.gson.JsonObject();var miner=VillageEntities.WORKER.create(w);var logger=VillageEntities.WORKER.create(w);
    // The actual translated tree can lie north of the GameTest's ticketed chunk.
    // A one-time getChunk does not retain entity ticking for either walking crew.
    var chunks=new ClearingFixtureJobs.Chunks(w,source,trunk,output);
    try {
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());((Inventory)w.getBlockEntity(output)).clear();
    w.setBlockState(trunk.down(),Blocks.DIRT.getDefaultState());for(int y=0;y<3;y++)w.setBlockState(trunk.up(y),Blocks.JUNGLE_LOG.getDefaultState());
    for(var d:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST))w.setBlockState(trunk.up(2).offset(d),Blocks.JUNGLE_LEAVES.getDefaultState().with(LeavesBlock.DISTANCE,1).with(LeavesBlock.PERSISTENT,false));
    var cocoa=trunk.east();w.setBlockState(cocoa,Blocks.COCOA.getDefaultState().with(CocoaBlock.AGE,2).with(CocoaBlock.FACING,Direction.WEST));
    var tree=TreeFelling.survey(w,trunk,p->false);c.assertTrue(tree!=null&&tree.attachments().contains(cocoa),"Actual recognized native tree includes valuable mature cocoa");
    town.addProperty("id",UUID.randomUUID().toString());
    town.addProperty("x",source.getX());town.addProperty("y",source.getY());town.addProperty("z",source.getZ());town.addProperty("name","Native clearing fixture");town.addProperty("builder","");town.addProperty("paused",true);
    town.addProperty("project",NativeCatalog.find("cottage","parlor").get("file").getAsString());town.add("completed",new com.google.gson.JsonArray());town.add("residents",new com.google.gson.JsonArray());town.add("credit",new com.google.gson.JsonObject());
    town.add("stores",new com.google.gson.JsonArray());town.getAsJsonArray("stores").add(output.asLong());
    for(var pair:List.of(new Object[]{miner,source.west(),"miner"},new Object[]{logger,trunk.west(),"lumberjack"})){
      var worker=(WorkerEntity)pair[0];var at=(BlockPos)pair[1];w.setBlockState(at.down(),Blocks.STONE.getDefaultState());w.setBlockState(at,Blocks.AIR.getDefaultState());w.setBlockState(at.up(),Blocks.AIR.getDefaultState());worker.refreshPositionAndAngles(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);worker.role((String)pair[2]);worker.membership(town);worker.setAiDisabled(false);w.spawnEntity(worker);
    }
    miner.pack().setStack(0,new ItemStack(Items.DIAMOND_PICKAXE));logger.pack().setStack(0,new ItemStack(Items.DIAMOND_AXE));
    var all=new ArrayList<BlockPos>();all.add(source);for(var group:List.of(tree.attachments(),tree.leaves(),tree.logs()))all.addAll(group.stream().sorted(Comparator.comparingInt(BlockPos::getY).reversed().thenComparingLong(BlockPos::asLong)).toList());
    for(int x=-3;x<=5;x++)for(int z=-6;z<=2;z++){var floor=source.add(x,-1,z);if(w.getBlockState(floor).isAir())w.setBlockState(floor,Blocks.STONE.getDefaultState());}
    for(var at:all)fixtureNatural(w,at);
    var designOrigin=source.add(-1,-1,-5);
    var job=new com.google.gson.JsonObject();job.addProperty("phase","funding");job.addProperty("x",designOrigin.getX());job.addProperty("y",designOrigin.getY());job.addProperty("z",designOrigin.getZ());job.addProperty("layoutSeed",971);job.addProperty("clearingRequired",true);job.add("palette",new com.google.gson.JsonObject());
    var template=new com.google.gson.JsonObject();var blocks=new com.google.gson.JsonArray();var before=new com.google.gson.JsonArray();var palette=new com.google.gson.JsonArray();var frozen=new com.google.gson.JsonArray();
    for(var at:all){var cell=new com.google.gson.JsonArray();cell.add(at.getX()-designOrigin.getX());cell.add(at.getY()-designOrigin.getY());cell.add(at.getZ()-designOrigin.getZ());cell.add(0);blocks.add(cell);before.add(palette.size());palette.add(NativeCatalog.encode(w.getBlockState(at)));
      var f=new com.google.gson.JsonObject();var p=new com.google.gson.JsonObject();p.addProperty("x",at.getX());p.addProperty("y",at.getY());p.addProperty("z",at.getZ());f.add("at",p);f.addProperty("before",NativeCatalog.encode(w.getBlockState(at)));f.addProperty("kind",at.equals(source)?"terrain":"tree");f.addProperty("tool",at.equals(source)?"pickaxe":"axe");if(!at.equals(source)){f.addProperty("tree",trunk.asLong());f.addProperty("rank",all.indexOf(at)-1);}frozen.add(f);}
    template.addProperty("width",3);template.addProperty("height",4);template.addProperty("depth",6);
    template.add("blocks",blocks);job.add("template",template);job.add("before",before);job.add("beforePalette",palette);town.add("job",job);var design=template.deepCopy();
    var o=new com.google.gson.JsonObject();o.addProperty("schema",1);o.addProperty("id",UUID.randomUUID().toString());o.addProperty("binding",ClearingOrders.binding(town));o.addProperty("reviewComplete",true);o.addProperty("surveyCursor",blocks.size());o.addProperty("cursor",0);o.addProperty("state","approved");o.addProperty("reason","Native fixture approval");o.addProperty("cancel",false);o.add("operation",com.google.gson.JsonNull.INSTANCE);o.add("cells",frozen);o.add("batches",new com.google.gson.JsonArray());o.addProperty("batchIndex",0);
    var origin=new com.google.gson.JsonObject();origin.addProperty("x",designOrigin.getX());origin.addProperty("y",designOrigin.getY());origin.addProperty("z",designOrigin.getZ());o.add("origin",origin);var crew=new com.google.gson.JsonObject();crew.addProperty("miner",miner.getUuidAsString());crew.addProperty("lumberjack",logger.getUuidAsString());o.add("crew",crew);town.add("clearing",o);ClearingFixtureJobs.publish(c,town,miner,logger);
    boolean[] done={false};int[] turns={0};var seen=new HashSet<UUID>();
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(++turns[0]<1800,"Bounded native high-level order fixture");
      for(var participant:List.of(source,trunk,output))c.assertTrue(w.isChunkLoaded(participant)&&w.getForcedChunks().contains(new ChunkPos(participant).toLong()),"Owned ore/tree/store chunks remain loaded and ticketed throughout real crew walking");
      ClearingOrders.stepNative(w,town,o,true);
      if(turns[0]%100==0)LivingVillages.LOGGER.info("LV_CLEARING_ORDER_PROGRESS turn={} state={} reason={} op={} miner={} logger={} loggerTicking={}",turns[0],o.get("state"),o.get("reason"),o.get("operation"),miner.getPos(),logger.getPos(),w.shouldTickEntity(logger.getBlockPos()));
      if(!o.get("operation").isJsonNull()){var r=ClearingOrders.journal(w).get(o.get("operation").getAsString());seen.add(r.getUuid("worker"));}
      c.assertTrue(template.equals(design)&&job.get("layoutSeed").getAsInt()==971,"Original commissioned design and seed unchanged throughout clearing");
      if(!o.get("state").getAsString().equals("clear"))return;
      c.assertTrue(seen.contains(miner.getUuid())&&seen.contains(logger.getUuid()),"Both assigned native crews performed their own operations");
      c.assertFalse(job.has("clearingRequired"),"Only completed clear proof releases original construction gate");
      int cocoaBeans=0;var nativeStore=inventory(c,output,GraveDisk.chunk(w,new ChunkPos(output),false));for(int n=0;n<nativeStore.size();n++)if(nativeStore.getStack(n).isOf(Items.COCOA_BEANS))cocoaBeans+=nativeStore.getStack(n).getCount();c.assertTrue(cocoaBeans>=3,"Actual native mature cocoa harvest retained before supporting logs removed");
      var cold=net.minecraft.nbt.NbtIo.readCompressed(GraveDisk.dimension(w).resolve("data/living_villages.dat"),NbtSizeTracker.ofUnlimitedBytes()).getCompound("data");
      var restored=SettlementState.read(cold,w.getRegistryManager());boolean found=false;for(var value:restored.towns){var t=value.getAsJsonObject();if(t.get("id").equals(town.get("id"))){found=true;c.assertEquals(t.getAsJsonObject("job").get("template"),design,"Actual forced native town retains original commissioned template");}}
      c.assertTrue(found,"Actual native settlement file contains the registered commissioned town");
      done[0]=true;try{ClearingFixtureJobs.cleanup(w,town,miner,logger);}finally{chunks.close();}c.complete();
    }catch(ClearingHarvest.Wait loading){}catch(Exception|Error ex){done[0]=true;
      LivingVillages.LOGGER.error("LV_CLEARING_ORDER_FAILURE clearing={} miner={} logger={} treeLoaded={} treeTicketed={} loggerTicking={}",o,miner.getPos(),logger.getPos(),w.isChunkLoaded(trunk),w.getForcedChunks().contains(new ChunkPos(trunk).toLong()),w.shouldTickEntity(logger.getBlockPos()));
      try{throw ClearingFixtureJobs.failed(w,town,ex,miner,logger);}finally{chunks.close();}}});
    }catch(Exception|Error failure){try{throw ClearingFixtureJobs.failed(w,town,failure,miner,logger);}finally{chunks.close();}}
  }


  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-live-approved",tickLimit=4000)
  public void normalWorldTicksReviewApproveCancelPackedOutputThenHarvestNativeOre(TestContext c)throws Exception {
    var w=c.getWorld();var source=c.getAbsolutePos(new BlockPos(3,2,3));var output=source.east(2);var foreign=source.south(2);
    var town=new com.google.gson.JsonObject();var worker=VillageEntities.WORKER.create(w);var chunks=new ClearingFixtureJobs.Chunks(w,source,output,foreign);
    var player=c.createMockCreativeServerPlayerInWorld();
    player.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+2.5,0,0);
    try{
      for(int x=-1;x<=3;x++)for(int z=-1;z<=2;z++){var feet=source.add(x,0,z);w.setBlockState(feet.down(),Blocks.STONE.getDefaultState());for(int y=0;y<=2;y++)w.setBlockState(feet.up(y),Blocks.AIR.getDefaultState());}
      w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());fixtureNatural(w,source);w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(foreign,Blocks.GLASS.getDefaultState());
      var store=(Inventory)w.getBlockEntity(output);for(int n=0;n<store.size();n++)store.setStack(n,new ItemStack(Items.COBBLESTONE,64));
      town.addProperty("id",UUID.randomUUID().toString());town.addProperty("x",source.getX());town.addProperty("y",source.getY());town.addProperty("z",source.getZ());town.addProperty("name","Private approved clearing");
      town.add("stores",new com.google.gson.JsonArray());town.getAsJsonArray("stores").add(output.asLong());
      var job=new com.google.gson.JsonObject();job.addProperty("phase","funding");job.addProperty("layoutSeed",971);job.addProperty("clearingRequired",true);job.addProperty("x",source.getX()-1);job.addProperty("y",source.getY()-1);job.addProperty("z",source.getZ()-1);job.add("palette",new com.google.gson.JsonObject());
      var template=new com.google.gson.JsonObject();template.addProperty("width",3);template.addProperty("height",2);template.addProperty("depth",2);
      template.add("blocks",com.google.gson.JsonParser.parseString("[[1,1,1,0]]"));job.add("template",template);job.add("before",com.google.gson.JsonParser.parseString("[0]"));job.add("beforePalette",com.google.gson.JsonParser.parseString("[\"minecraft:diamond_ore\"]"));town.add("job",job);
      var design=template.deepCopy();worker.role("miner");worker.membership(town);worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.setAiDisabled(false);w.spawnEntity(worker);
      var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(12);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Live approved original"));worker.pack().setStack(0,exact.copy());
      ClearingFixtureJobs.publish(c,town,worker);town.addProperty("paused",false);
      c.assertTrue(ClearingOrders.enabled(w,town),"Production approved clearing enabled without fixture authority");
      c.assertTrue(ClearingOrders.enabled(w,town),"Authoritative registered town enabled");c.assertFalse(ClearingOrders.enabled(w,town.deepCopy()),"Copied/foreign registration cannot borrow activation");
      var registrations=SettlementState.get(w).towns;int registration=-1;for(int n=0;n<registrations.size();n++)if(registrations.get(n)==town){registration=n;break;}
      c.assertTrue(registration>=0,"Published fixture uses actual world registration");
      // Model replacement by a deserialized registration without a process cache.
      var restored=com.google.gson.JsonParser.parseString(town.toString()).getAsJsonObject();
      try{registrations.set(registration,restored);c.assertFalse(ClearingOrders.enabled(w,town),"Stale registration cannot borrow replacement authority");c.assertTrue(ClearingOrders.enabled(w,restored),"Fresh deserialized authoritative registration enabled");}
      finally{registrations.set(registration,town);}
      ClearingOrders.review(player,town);boolean[] done={false},approved={false},cancelled={false},released={false};int[] turns={0},packedTicks={0};
      c.runAtEveryTick(()->{if(done[0])return;try{
        c.assertTrue(++turns[0]<3800,"Bounded normal-tick approved clearing");var o=town.getAsJsonObject("clearing");
        c.assertTrue(template.equals(design)&&job.get("layoutSeed").getAsInt()==971,"Original commissioned design unchanged");
        if(!o.get("reviewComplete").getAsBoolean())return;
        if(!approved[0]){ClearingOrders.approve(player,town,worker.getUuid());approved[0]=true;return;}
        if(!released[0]){
          c.assertTrue(w.getBlockState(source).isOf(Blocks.DIAMOND_ORE)&&ItemStack.areEqual(exact,worker.pack().getStack(0)),"Packed storage never spends native tool or terrain");
          for(int n=0;n<store.size();n++)c.assertTrue(store.getStack(n).isOf(Items.COBBLESTONE)&&store.getStack(n).getCount()==64,"Real packed inventory preserved");
          if(!cancelled[0]){if(++packedTicks[0]<100)return;ClearingOrders.cancel(player,town);cancelled[0]=true;return;}
          if(ClearingOrders.hasNativeObligations(w,town))return;
          store.setStack(25,ItemStack.EMPTY);store.setStack(26,ItemStack.EMPTY);released[0]=true;approved[0]=false;ClearingOrders.review(player,town);return;
        }
        if(!o.get("state").getAsString().equals("clear"))return;
        town.addProperty("paused",true);
        c.assertTrue(w.getBlockState(source).isAir()&&!job.has("clearingRequired"),"Normal world scheduler releases construction only after physical clearing");
        var physical=GraveDisk.chunk(w,new ChunkPos(output),false);var saved=inventory(c,output,physical);int diamonds=0;for(int n=0;n<saved.size();n++)if(saved.getStack(n).isOf(Items.DIAMOND))diamonds+=saved.getStack(n).getCount();c.assertEquals(diamonds,1,"One actual native diamond in forced storage");
        for(int n=0;n<25;n++)c.assertTrue(saved.getStack(n).isOf(Items.COBBLESTONE)&&saved.getStack(n).getCount()==64,"Foreign packed slots unchanged");
        var worn=exact.copy();worn.setDamage(13);c.assertTrue(ItemStack.areEqual(worn,worker.pack().getStack(0)),"Exact real tool returned with one native use");
        var entity=ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid());var pack=new net.minecraft.inventory.SimpleInventory(18);FactionCustody.restore(pack,entity.getCompound("living_villages:pack"),w.getRegistryManager());c.assertTrue(ItemStack.areEqual(worn,pack.getStack(0)),"Forced native carrier physically retains worn tool");
        ClearingAfterimage.remove(GraveDisk.chunk(w,new ChunkPos(foreign),false),foreign,NbtHelper.fromBlockState(Blocks.GLASS.getDefaultState()));
        player.discard();c.assertTrue(ClearingOrders.enabled(w,town),"Production gate remains enabled after fixture cleanup");done[0]=true;try{ClearingFixtureJobs.cleanup(w,town,worker);c.assertFalse(ClearingOrders.enabled(w,town),"Removed registration loses native authority");}finally{chunks.close();}c.complete();
      }catch(Exception|Error ex){done[0]=true;player.discard();try{throw ClearingFixtureJobs.failed(w,town,ex,worker);}finally{chunks.close();}}});
    }catch(Exception|Error ex){player.discard();try{throw ClearingFixtureJobs.failed(w,town,ex,worker);}finally{chunks.close();}}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-live-source",tickLimit=500)
  public void ordinarySaveAfterPrivateSourceFailureRetainsEscrowAndNewerForeignEditUntilSafeRetry(TestContext c) throws Exception { sameLiveFailure(c,true); }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-live-collector",tickLimit=500)
  public void ordinarySaveAfterPrivateCollectorFailureRetainsExactlyOneCreditAndForeignInventory(TestContext c) throws Exception { sameLiveFailure(c,false); }

  private void sameLiveFailure(TestContext c,boolean sourceFault) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var output=at.east(2);
    // Exercise an unrelated newer edit in the SAME native participant image,
    // even when the GameTest's translated source and output straddle a chunk.
    var participant=sourceFault?at:output;var foreign=(participant.getZ()&15)==15?participant.north():participant.south();
    c.assertTrue(new ChunkPos(participant).equals(new ChunkPos(foreign))&&!foreign.equals(at)&&!foreign.equals(output),"Foreign fixture edit shares the selected source/collector chunk but never its owned face");
    w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(at.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(at.west(),Blocks.AIR.getDefaultState());w.setBlockState(at.west().up(),Blocks.AIR.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(foreign,Blocks.DIRT.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(at.getX()-.5,at.getY(),at.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(false);w.spawnEntity(worker);
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(17);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Same-live native tool"));worker.pack().setStack(0,exact.copy());
    var file=Files.createTempDirectory("lv-clearing-live-").resolve("wal.nbt");var order=UUID.randomUUID();var j=new ClearingJournal(file,(a,b)->{});j.authorize(order,Map.of(at.asLong(),NativeCatalog.encode(w.getBlockState(at))));
    boolean[] injected={false},done={false};int[] turns={0};var fault=new ClearingHarvest(w,j,(name,after)->{if(!injected[0]&&after&&name.equals(sourceFault?"source-forced-proof":"collector-forced-proof")){injected[0]=true;throw new java.io.IOException("actual same-live private prefix");}});
    String id=fault.begin(order,worker,fixtureNatural(w,at),NativeCatalog.encode(w.getBlockState(at)),output,PickaxeItem.class);
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(++turns[0]<400,"Bounded same-live reconciliation fixture");
      if(!injected[0]) {
        try{fault.step(id,false,false);}catch(ClearingHarvest.Wait loading){return;}catch(java.io.IOException ex){c.assertTrue(injected[0],"Actual private native boundary failed");
          var accepted=GraveDisk.chunk(w,new ChunkPos(participant),false);
          boolean acceptedProof=sourceFault?ClearingAfterimage.escrow(accepted).contains(id):accepted.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":0");
          LivingVillages.LOGGER.info("LV_CLEARING_LIVE_BINDING sourceFault={} source={} output={} participantChunk={} foreignChunk={} acceptedProof={}",sourceFault,at,output,new ChunkPos(participant),new ChunkPos(foreign),acceptedProof);
          c.assertTrue(acceptedProof,"Injected forced native boundary already retains the exact participant receipt before ordinary save");
          var acceptedCopy=accepted.copy();var authorityBefore=j.get(id);
          CustodyJournal.write(file.resolveSibling("authority-before-save.nbt"),authorityBefore);
          CustodyJournal.write(file.resolveSibling("accepted-private.nbt"),accepted);
          w.setBlockState(foreign,Blocks.GLASS.getDefaultState());
          // Inspect the actual ordinary serializer result BEFORE another native
          // writer or fresh production/WAL object can replace its receipt.
          var ordinaryImage=net.minecraft.world.ChunkSerializer.serialize(w,w.getWorldChunk(participant));
          CustodyJournal.write(file.resolveSibling("ordinary-image.nbt"),ordinaryImage);
          boolean serializedProof=sourceFault?ClearingAfterimage.escrow(ordinaryImage).contains(id):ordinaryImage.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":0");
          LivingVillages.LOGGER.info("LV_CLEARING_ORDINARY_IMAGE sourceFault={} serializedProof={} retainedImages={}",sourceFault,serializedProof,file.getParent());
          c.assertTrue(serializedProof,"Completed ordinary serializer retains accepted private receipt before any subsequent write or producer restart");
          var ordinarySaved=NativeStoreCustody.persist(w,foreign);var cold=GraveDisk.chunk(w,new ChunkPos(foreign),false);
          CustodyJournal.write(file.resolveSibling("ordinary-forced.nbt"),cold);
          c.assertTrue(ordinarySaved.equals(cold)&&accepted.equals(acceptedCopy)&&j.get(id).equals(authorityBefore),"Ordinary saved/forced image agrees, prior proof is not a mutable alias, and native journal authority did not advance");
          if(sourceFault)c.assertTrue(ClearingAfterimage.escrow(cold).contains(id),"Ordinary native save preserves accepted private source escrow");
          else c.assertTrue(cold.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":0"),"Ordinary native save preserves private collector credit");
          c.assertTrue(w.getBlockState(foreign).isOf(Blocks.GLASS),"Foreign live edit remains unchanged");
          return;
        }
        return;
      }
      var fresh=new ClearingJournal(file,(a,b)->{});var backend=new ClearingHarvest(w,fresh,(a,b)->{});backend.step(id,false,true);var r=fresh.get(id);if(!r.getString("phase").equals("done"))return;
      c.assertTrue(w.getBlockState(at).isAir()&&w.getBlockState(foreign).isOf(Blocks.GLASS),"Recovery removes only the accepted source; foreign edit survives");
      var saved=GraveDisk.chunk(w,new ChunkPos(output),false);var actual=inventory(c,output,saved);int diamonds=0;for(int slot=0;slot<actual.size();slot++)if(actual.getStack(slot).isOf(Items.DIAMOND))diamonds+=actual.getStack(slot).getCount();
      c.assertEquals(diamonds,1,"Exactly one actual forced native ore result");c.assertTrue(saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":0"),"Retained native recipient receipt, beyond matching counts");
      var expected=exact.copy();expected.setDamage(18);c.assertTrue(ItemStack.areEqual(worker.pack().getStack(0),expected),"Exact original native tool receives one wear and returns");
      boolean coldForeignPreserved=false;try{ClearingAfterimage.remove(GraveDisk.chunk(w,new ChunkPos(foreign),false),foreign,NbtHelper.fromBlockState(Blocks.DIRT.getDefaultState()));}catch(java.io.IOException expectedForeign){coldForeignPreserved=true;}c.assertTrue(coldForeignPreserved,"Actual cold native image retains newer foreign glass");
      backend.retire(id);fresh.finishOrder(order);done[0]=true;worker.discard();c.complete();
    }catch(ClearingHarvest.Wait loading){}catch(Exception ex){throw new RuntimeException(ex);}});
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-bounded-final",tickLimit=400)
  public void largeFinalPlotScanRestartsAfterAnAlreadyInspectedNativeCellChanges(TestContext c) throws Exception {
    var w=c.getWorld();var origin=c.getAbsolutePos(new BlockPos(4096,2,0));var town=new com.google.gson.JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("x",origin.getX());town.addProperty("y",origin.getY());town.addProperty("z",origin.getZ());town.addProperty("name","Bounded final fixture");town.addProperty("builder","");town.addProperty("paused",true);town.addProperty("project",NativeCatalog.find("cottage","parlor").get("file").getAsString());town.add("completed",new com.google.gson.JsonArray());town.add("residents",new com.google.gson.JsonArray());town.add("credit",new com.google.gson.JsonObject());
    var blocks=new com.google.gson.JsonArray();var before=new com.google.gson.JsonArray();for(int x=0;x<130;x++){var at=origin.add(x,1,0);w.getChunk(at);w.setBlockState(at,Blocks.AIR.getDefaultState());var cell=new com.google.gson.JsonArray();cell.add(x);cell.add(1);cell.add(0);cell.add(0);blocks.add(cell);before.add(0);}
    var template=new com.google.gson.JsonObject();template.addProperty("width",130);template.addProperty("height",2);template.addProperty("depth",1);template.add("blocks",blocks);var job=new com.google.gson.JsonObject();job.addProperty("phase","funding");job.addProperty("x",origin.getX());job.addProperty("y",origin.getY());job.addProperty("z",origin.getZ());job.addProperty("clearingRequired",true);job.add("template",template);job.add("before",before);var palette=new com.google.gson.JsonArray();palette.add(NativeCatalog.encode(Blocks.AIR.getDefaultState()));job.add("beforePalette",palette);town.add("job",job);try(var fixture=ClearingFixtureJobs.publish(c,town)) {
    var o=new com.google.gson.JsonObject();o.addProperty("schema",1);o.addProperty("id",UUID.randomUUID().toString());o.addProperty("binding",ClearingOrders.binding(town));o.addProperty("reviewComplete",true);o.addProperty("surveyCursor",130);o.addProperty("cursor",0);o.addProperty("cancel",false);o.addProperty("reason","Bounded native final check");o.add("cells",new com.google.gson.JsonArray());o.add("batches",new com.google.gson.JsonArray());o.add("operation",com.google.gson.JsonNull.INSTANCE);o.add("crew",new com.google.gson.JsonObject());var p=new com.google.gson.JsonObject();p.addProperty("x",origin.getX());p.addProperty("y",origin.getY());p.addProperty("z",origin.getZ());o.add("origin",p);o.addProperty("state","settling");town.add("clearing",o);
    c.assertTrue(ClearingOrders.finishClear(w,town,o),"One bounded native scan turn");c.assertEquals(o.get("clearCursor").getAsInt(),32,"Only first 32 actual cells inspected");
    w.setBlockState(origin.up(),Blocks.DIAMOND_BLOCK.getDefaultState());boolean stopped=false;try{ClearingOrders.finishClear(w,town,o);}catch(ClearingHarvest.Wait foreign){stopped=true;}
    c.assertTrue(stopped&&job.has("clearingRequired")&&w.getBlockState(origin.up()).isOf(Blocks.DIAMOND_BLOCK),"Already inspected foreign native edit invalidates scan and is never overwritten");
    w.setBlockState(origin.up(),Blocks.AIR.getDefaultState());for(int n=0;n<4;n++){ClearingOrders.finishClear(w,town,o);c.assertFalse(o.get("state").getAsString().equals("clear"),"Whole immutable design must be inspected, across multiple turns");}
    ClearingOrders.finishClear(w,town,o);c.assertEquals(o.get("state").getAsString(),"clear","Only complete unchanged native scan opens construction gate");
    }c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-native-player",tickLimit=400)
  public void actualNativePlayerPlacementProtectsOreAndRootedTreeWithColdSectionBits(TestContext c) throws Exception {
    var w=c.getWorld();var ore=c.getAbsolutePos(new BlockPos(3,2,3));var root=ore.north(5);var output=ore.east(3);var player=c.createMockCreativeServerPlayerInWorld();
    for(var pair:List.of(new Object[]{ore,Blocks.DIAMOND_ORE},new Object[]{root,Blocks.OAK_LOG})) {
      var at=(BlockPos)pair[0];var block=(Block)pair[1];w.setBlockState(at,Blocks.AIR.getDefaultState());w.setBlockState(at.down(),Blocks.DIRT.getDefaultState());player.refreshPositionAndAngles(at.getX()-1.5,at.getY(),at.getZ()+.5,0,0);
      var stack=new ItemStack(block);player.getInventory().setStack(0,stack);var hit=new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(at.down()).add(0,.5,0),Direction.UP,at.down(),false);
      var placed=stack.useOnBlock(new ItemUsageContext(player,net.minecraft.util.Hand.MAIN_HAND,hit));c.assertTrue(placed.isAccepted()&&w.getBlockState(at).isOf(block),"Actual native player/BlockItem placement occurred");
      NativeStoreCustody.persist(w,at);var cold=GraveDisk.chunk(w,new ChunkPos(at),false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound("living_villages:clearing_placed");
      c.assertTrue(ClearingProtection.protectedIn(cold,at),"Actual forced native section bit records this placed face");
    }
    for(int y=1;y<=3;y++)w.setBlockState(root.up(y),Blocks.OAK_LOG.getDefaultState());for(var direction:Direction.Type.HORIZONTAL)w.setBlockState(root.up(3).offset(direction),Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT,false));
    c.assertTrue(TreeFelling.survey(w,root)==null,"Rooted canopy cannot authorize player-placed timber");
    w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(ore.west(),Blocks.AIR.getDefaultState());w.setBlockState(ore.west().up(),Blocks.AIR.getDefaultState());w.setBlockState(ore.west().down(),Blocks.STONE.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(ore.getX()-.5,ore.getY(),ore.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(false);w.spawnEntity(worker);var tool=new ItemStack(Items.DIAMOND_PICKAXE);tool.setDamage(19);worker.pack().setStack(0,tool.copy());
    var file=Files.createTempDirectory("lv-protected-native-placement-").resolve("wal.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(ore.asLong(),NativeCatalog.encode(w.getBlockState(ore))));var backend=new ClearingHarvest(w,j,(a,b)->{});
    boolean refused=false;try{backend.begin(order,worker,ore,NativeCatalog.encode(w.getBlockState(ore)),output,PickaxeItem.class);}catch(java.io.IOException protectedFace){refused=true;}
    c.assertTrue(refused&&j.ids().isEmpty()&&ItemStack.areEqual(tool,worker.pack().getStack(0))&&w.getBlockState(ore).isOf(Blocks.DIAMOND_ORE),"No native tool issuance or player-block removal");worker.discard();player.discard();c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-capacity",tickLimit=500)
  public void nativeCapacityHoldsEmptySlotsAndForeignFillCancelsWithoutTerrainOrToolDebit(TestContext c) throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));var output=at.east(2);
    w.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(at.west().down(),Blocks.STONE.getDefaultState());w.setBlockState(at.west(),Blocks.AIR.getDefaultState());w.setBlockState(at.west().up(),Blocks.AIR.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(at.getX()-.5,at.getY(),at.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(false);w.spawnEntity(worker);var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(23);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Capacity cancellation original"));worker.pack().setStack(0,exact.copy());
    var file=Files.createTempDirectory("lv-capacity-").resolve("wal.nbt");var j=new ClearingJournal(file,(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(at.asLong(),NativeCatalog.encode(w.getBlockState(at))));boolean[] injected={false},done={false};int[] turns={0};var store=(Inventory)w.getBlockEntity(output);
    var backend=new ClearingHarvest(w,j,(name,after)->{if(name.equals("write")&&!after&&!injected[0]){
      c.assertTrue(FactionCustody.reserved(store,0)&&FactionCustody.reserved(store,1)&&!FactionCustody.reserved(store,2),"Only real checked empty slots reserved before native source write");
      c.assertFalse(ClearingRecovery.mayChange(w,output),"Reserved native store cannot be removed");
      store.setStack(0,new ItemStack(Items.GOLD_INGOT));store.markDirty();injected[0]=true;
      c.assertFalse(FactionCustody.reserved(store,0),"Foreign fill remains withdrawable and cannot be overwritten");
    }});
    String id=backend.begin(order,worker,fixtureNatural(w,at),NativeCatalog.encode(w.getBlockState(at)),output,PickaxeItem.class);
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(++turns[0]<400,"Bounded native reservation cancellation");backend.step(id,injected[0],false);
      if(!injected[0])return;
      c.assertTrue(w.getBlockState(at).isOf(Blocks.DIAMOND_ORE)&&store.getStack(0).isOf(Items.GOLD_INGOT),"Unaccepted source and foreign physical output remain intact");
      if(!j.get(id).getString("phase").equals("done"))return;
      c.assertTrue(ItemStack.areEqual(exact,worker.pack().getStack(0)),"Original exact unworn tool returned after cancellation");
      c.assertTrue(!FactionCustody.reserved(store,1)&&ClearingRecovery.mayChange(w,output),"Cancellation releases unused physical capacity");
      NativeStoreCustody.persist(w,output);c.assertTrue(inventory(c,output,GraveDisk.chunk(w,new ChunkPos(output),false)).getStack(0).isOf(Items.GOLD_INGOT),"Foreign item remains in actual cold native recipient");
      backend.retire(id);j.finishOrder(order);done[0]=true;worker.discard();c.complete();
    }catch(ClearingHarvest.Wait expectedCapacityInterference){}catch(Exception ex){throw new RuntimeException(ex);}});
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-entity-dispatch",tickLimit=400)
  public void entityPersistenceDispatchRetainsOrdinaryWritesAndRequiresPhysicalWorkerProof(TestContext c) {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));w.setBlockState(at.down(),Blocks.STONE.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);worker.setAiDisabled(true);worker.refreshPositionAndAngles(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);worker.role("miner");
    var exact=new ItemStack(Items.DIAMOND_PICKAXE);exact.setDamage(17);exact.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Entity dispatch exact tool"));worker.pack().setStack(0,exact.copy());
    c.assertTrue(w.spawnEntity(worker),"Worker actually registered for native persistence");
    var item=new net.minecraft.entity.ItemEntity(w,at.getX()+1.5,at.getY(),at.getZ()+.5,exact.copy(),0,0,0);c.assertTrue(w.spawnEntity(item),"Native item actually registered");
    c.runAtTick(2,()->{try {
      var ordinary=new ArrayList<String>();var normal=RouteEntityIO.persist(w,worker,(name,after)->ordinary.add(name+":"+after));
      c.assertTrue(normal.containsUuid("UUID")&&normal.getUuid("UUID").equals(worker.getUuid()),"Ordinary worker checked receipt retains actual identity");
      c.assertTrue(ordinary.contains("entity-write:true")&&ordinary.contains("entity-sync:true")&&ordinary.contains("entity-directory-force:true")&&ordinary.contains("entity-read:true"),"Ordinary writes retain every original durability boundary");
      c.assertFalse(ordinary.stream().anyMatch(x->x.startsWith("entity-region-force-read:")),"Ordinary worker does not silently opt into the physical path");
      boolean[] injected={false};
      try {RouteEntityIO.persistPhysical(w,worker,(name,after)->{if(name.equals("entity-region-force-read")&&!after){injected[0]=true;throw new java.io.IOException("physical dispatch proof fault");}},null);throw new AssertionError("Physical proof boundary bypassed");}
      catch(java.io.IOException expected){c.assertTrue(injected[0],"Actual physical proof failure propagates before a successful receipt");}
      var physical=new ArrayList<String>();var saved=RouteEntityIO.persistPhysical(w,worker,(name,after)->physical.add(name+":"+after),nbt->nbt.putString("living_villages:dispatch_test","physical"));
      c.assertEquals(physical.stream().filter(x->x.equals("entity-region-force-read:false")).count(),1L,"Physical guard entered exactly once");
      c.assertEquals(physical.stream().filter(x->x.equals("entity-region-force-read:true")).count(),1L,"Physical guard completed exactly once");
      c.assertTrue(ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid()).equals(saved)&&saved.getString("living_villages:dispatch_test").equals("physical"),"Returned detached worker image equals independently forced native bytes");
      var image=new NbtCompound();c.assertTrue(item.saveNbt(image),"Actual native item serializes");image.putString("living_villages:dispatch_test","item");var itemEvents=new ArrayList<String>();
      var itemReceipt=RouteEntityIO.admitItem(w,item,image,(name,after)->itemEvents.add(name+":"+after));
      c.assertTrue(itemEvents.contains("entity-read:true")&&itemEvents.contains("entity-directory-force:true")&&!itemEvents.stream().anyMatch(x->x.startsWith("entity-region-force-read:")),"Item admission retains ordinary checked IO; typed physical publication remains its caller obligation");
      c.assertTrue(itemReceipt.equals(image)&&ClearingToolIssue.participant(GraveDisk.chunk(w,item.getChunkPos(),true),item.getUuid()).equals(itemReceipt),"Exact typed item image retained in real physical entity region");
      c.assertTrue(ItemStack.areEqual(ItemStack.fromNbt(w.getRegistryManager(),itemReceipt.getCompound("Item")).orElseThrow(),exact)&&ItemStack.areEqual(worker.pack().getStack(0),exact),"Native item metadata and live worker tool are unchanged");
      c.complete();
    }catch(Exception ex){throw new RuntimeException(ex);}finally{worker.discard();item.discard();}});
  }


  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-receipt-identity",tickLimit=400)
  public void mismatchedLiveReceiptCannotEraseAcceptedNativeCollectorAndCorrectRecoveryRemainsPossible(TestContext c)throws Exception {
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(3,2,3));w.setBlockState(at,Blocks.BARREL.getDefaultState());
    var store=(Inventory)w.getBlockEntity(at);store.clear();var address=ClearingStoreAdmission.address(w,at);var chunk=(AttachmentTarget)w.getWorldChunk(at);
    String operation="clearing:9223372036854775000",id=operation+":0";var item=new ItemStack(Items.DIAMOND);item.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Exact private native receipt result"));
    var proof=new NbtCompound();proof.putString("operation",operation);proof.putInt("index",0);proof.put("payload",item.encode(w.getRegistryManager()));
    boolean injected=false;try{ClearingStoreAdmission.admit(w,id,address,item,proof,(name,after)->{if(after&&name.equals("collector-forced-proof"))throw new java.io.IOException("owned receipt identity cutpoint");});}catch(java.io.IOException fault){if(!fault.getMessage().equals("owned receipt identity cutpoint"))throw fault;injected=true;}
    c.assertTrue(injected&&store.isEmpty(),"Real checked collector proof exists before public native inventory publication");
    var accepted=ClearingRecovery.disk(w,at);c.assertTrue(accepted.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).getCompound(id).equals(proof),"Actual forced private receipt contains the exact native payload");
    var prior=chunk.getAttached(ClearingStoreAdmission.RECEIPTS);var foreign=prior==null?new NbtCompound():prior.copy();var mismatch=proof.copy();mismatch.putInt("index",1);foreign.put(id,mismatch);chunk.setAttached(ClearingStoreAdmission.RECEIPTS,foreign);
    boolean repaired=false;try{
    boolean refused=false;try{NativeStoreCustody.persist(w,at);}catch(IllegalStateException unsupported){if(!unsupported.getMessage().contains("Live clearing receipt differs"))throw unsupported;refused=true;}
    c.assertTrue(refused&&store.isEmpty(),"Mismatched same-ID live proof fails before ordinary save or speculative credit");
    c.assertTrue(ClearingRecovery.disk(w,at).equals(accepted)&&chunk.getAttached(ClearingStoreAdmission.RECEIPTS).equals(foreign),"Accepted native file and foreign live metadata both remain unchanged on refusal");
    if(prior==null)chunk.removeAttached(ClearingStoreAdmission.RECEIPTS);else chunk.setAttached(ClearingStoreAdmission.RECEIPTS,prior);
    repaired=true;ClearingRecovery.recoverOutput(w,id);c.assertTrue(ItemStack.areEqual(store.getStack(address.getInt("slot")),item),"Corrected native participant settles the original opaque result once");
    var retained=ClearingRecovery.disk(w,at);c.assertTrue(retained.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).getCompound(id).equals(proof),"Actual corrected collector file retains exact receipt after recovery");
    c.complete();
    }catch(Exception|Error failure){
      // Restore only this fixture's deliberate bad live entry; retain original
      // files and settle its actual accepted stack to avoid poisoning later cases.
      if(!repaired){if(prior==null)chunk.removeAttached(ClearingStoreAdmission.RECEIPTS);else chunk.setAttached(ClearingStoreAdmission.RECEIPTS,prior);}
      try{ClearingRecovery.recoverOutput(w,id);}catch(Exception|Error cleanup){failure.addSuppressed(cleanup);}throw failure;
    }
  }
}
