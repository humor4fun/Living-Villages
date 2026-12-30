package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Exercise the live scheduler target and real inventory, terrain, loot and journal IO. */
public class MinerGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miner-native",tickLimit=400)
  public void singleCellOrderUsesOneBraceOneLightAndNativeLoot(TestContext c) {
    var w=c.getWorld();
    var site=c.getAbsolutePos(new BlockPos(3,3,3));
    var face=site.east();
    var store=site.west(3);
    w.setBlockState(store,Blocks.BARREL.getDefaultState());
    w.setBlockState(site.down(),Blocks.STONE.getDefaultState());
    w.setBlockState(face.down(),Blocks.STONE.getDefaultState());
    w.setBlockState(face,Blocks.DIAMOND_ORE.getDefaultState());
    w.setBlockState(face.up(2),Blocks.STONE.getDefaultState());
    var worker=VillageEntities.WORKER.create(w);
    worker.role("miner");
    worker.refreshPositionAndAngles(site.getX()+.5,site.getY(),site.getZ()+.5,0,0);
    w.spawnEntity(worker);
    worker.work.putLong("store",store.asLong());
    var town=new JsonObject();
    town.addProperty("x",site.getX());
    town.addProperty("y",site.getY());
    town.addProperty("z",site.getZ());
    town.addProperty("id",UUID.randomUUID().toString());
    var residents=new JsonArray();
    var resident=new JsonObject();
    resident.addProperty("uuid",worker.getUuidAsString());
    var bed=site.north(3);
    w.setBlockState(bed.down(),Blocks.STONE.getDefaultState());
    w.setBlockState(bed,Blocks.RED_BED.getDefaultState());
    resident.addProperty("bed",bed.asLong());
    residents.add(resident);
    town.add("residents",residents);
    worker.membership(town);
    var pack=worker.pack();
    pack.setStack(0,new ItemStack(Items.STONE_PICKAXE));
    pack.setStack(1,new ItemStack(Items.TORCH,2));
    pack.setStack(2,new ItemStack(Items.OAK_PLANKS,2));
    WorkerMining.commission(w,town,worker,site);
    w.setBlockState(face.north(),Blocks.WATER.getDefaultState());
    refuse(()->WorkerMining.step(w,town,worker),"unstable");
    if(!w.getBlockState(site).isAir())throw new AssertionError("Wet face spent supplies");
    w.setBlockState(face.north(),Blocks.AIR.getDefaultState());
    WorkerMining.step(w,town,worker);
    refuse(()->WorkerMining.step(w,town,worker),"pickaxe");
    if(!w.getBlockState(face).isOf(Blocks.DIAMOND_ORE)||pack.getStack(0).getDamage()!=0)
      throw new AssertionError("Weak pick destroyed ore or wore");
    pack.setStack(0,new ItemStack(Items.IRON_PICKAXE));
    var barrel=NativeInventories.at(w,store);
    for(int i=0;i<barrel.size();i++)barrel.setStack(i,new ItemStack(Items.STONE,64));
    refuse(()->WorkerMining.step(w,town,worker),"storage");
    if(!w.getBlockState(face).isOf(Blocks.DIAMOND_ORE)||pack.getStack(2).getCount()!=2)
      throw new AssertionError("Full depot changed the face or brace");
    barrel.setStack(0,ItemStack.EMPTY);
    WorkerMining.step(w,town,worker);
    WorkerMining.step(w,town,worker);
    if(!w.getBlockState(site).isOf(Blocks.TORCH)||!w.getBlockState(site.up(2)).isOf(Blocks.OAK_PLANKS)
        ||!w.getBlockState(face).isAir()||!w.getBlockState(face.down()).isOf(Blocks.STONE)
        ||NativeInventories.count(pack,Items.TORCH)!=1||NativeInventories.count(pack,Items.OAK_PLANKS)!=1
        ||NativeInventories.count(pack,Items.DIAMOND)!=1||pack.getStack(0).getDamage()!=1
        ||worker.work.getInt("oreCells")!=1||MineCustody.pending(worker))
      throw new AssertionError("Check commissioned native loot, bounds, receipts and wear");
    refuse(()->WorkerMining.step(w,town,worker),"complete");
    if(NativeInventories.count(pack,Items.DIAMOND)!=1)throw new AssertionError("Completed order paid twice");
    // Stop at a receipt boundary with the exact original wearer and tool.
    var cell=site.south();
    var old=Blocks.IRON_ORE.getDefaultState();
    w.setBlockState(cell,old);
    var loot=Block.getDroppedStacks(old,w,cell,null,worker,pack.getStack(0));
    refuse(()->MineCustody.edit(w,worker,cell,old,Blocks.AIR.getDefaultState(),pack.getStack(0),loot,true,
        ()->{throw new IllegalArgumentException("interrupt native credit");}),"interrupt native credit");
    if(!MineCustody.pending(worker)||!w.getBlockState(cell).isAir()
        ||NativeInventories.count(pack,Items.RAW_IRON)!=0)throw new AssertionError("Premature or missing native batch");
    var held=worker.work.copy();
    worker.work=held;
    w.setBlockState(cell,Blocks.EMERALD_BLOCK.getDefaultState());
    refuse(()->MineCustody.recover(w,worker),"changed");
    if(!w.getBlockState(cell).isOf(Blocks.EMERALD_BLOCK))throw new AssertionError("Player change overwritten");
    w.setBlockState(cell,Blocks.AIR.getDefaultState());
    MineCustody.recover(w,worker);
    if(MineCustody.pending(worker)||NativeInventories.count(pack,Items.RAW_IRON)!=1||pack.getStack(0).getDamage()!=2)
      throw new AssertionError("Original receipt did not close exactly once");
    refuse(()->MineCustody.recover(w,worker),"No retained");
    if(NativeInventories.count(pack,Items.RAW_IRON)!=1)throw new AssertionError("Repeated native delivery");
    c.complete();
  }

  private static void refuse(Runnable run,String reason) {
    try{run.run();}
    catch(IllegalArgumentException ex){
      if(ex.getMessage().contains(reason))return;
      throw ex;
    }
    throw new AssertionError("Expected mine pause for "+reason);
  }
}
