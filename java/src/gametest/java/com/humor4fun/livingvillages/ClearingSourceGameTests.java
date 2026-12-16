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

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-source",tickLimit=400)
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
        if(!current.get(id).getString("phase").equals("issued"))c.assertTrue(worker.pack().getStack(0).isEmpty(),"Real equipped tool privately issued, not fabricated");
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
        c.assertTrue(diamonds==1&&tools==1&&expectedTool.getDamage()==13,"Fresh physical collector retains exactly the native ore loot and full opaque worn tool; no original item entity is needed");
        var destination=current.get(id).getCompound("output");active.retire(id);
        var restarted=new ClearingJournal(file,(n,p)->{});c.assertTrue(restarted.retired(id),"Checked monotonic retirement");
        boolean refused=false;try{restarted.issue(order,worker.getUuid(),new ClearingJournal.BlockPosData(source.asLong(),"minecraft:diamond_ore"),0,(NbtCompound)nativeTool.encode(w.getRegistryManager()),destination);}catch(java.io.IOException expected){refused=true;}
        c.assertTrue(refused,"Stale source/order projection never reissues collected harvest");
        complete[0]=true;worker.discard();w.setBlockState(output,Blocks.AIR.getDefaultState());w.setBlockState(collectorAt,Blocks.AIR.getDefaultState());c.complete();
      }catch(Exception ex){throw new RuntimeException(ex);}
    });
  }
}
