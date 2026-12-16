package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class QuarryGameTests implements FabricGameTest {
  private MachineBlockEntity site(TestContext c,BlockPos corner) {
    var w=c.getWorld();
    for(int x=0;x<5;x++)for(int z=0;z<5;z++)
      if(x==0||x==4||z==0||z==4) w.setBlockState(corner.add(x,0,z),VillageBlocks.FRAME.getDefaultState());
    w.setBlockState(corner,VillageBlocks.QUARRY.getDefaultState());
    w.setBlockState(corner.west(),Blocks.BARREL.getDefaultState());
    for(int x=1;x<4;x++)for(int z=1;z<4;z++)for(int y=-2;y<=-1;y++)w.setBlockState(corner.add(x,y,z),Blocks.STONE.getDefaultState());
    var machine=(MachineBlockEntity)w.getBlockEntity(corner);
    machine.setStack(0,new ItemStack(Items.COAL,2));return machine;
  }
  private ItemStack bits(int n) {
    var s=new ItemStack(VillageBlocks.DRILL_BIT,n);
    s.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Reusable family bits"));
    var opaque=new NbtCompound();opaque.putString("othermod:payload","preserved exactly");
    s.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));return s;
  }
  private MachineBlockEntity reload(TestContext c,MachineBlockEntity old) {
    var w=c.getWorld();var at=old.getPos();var saved=old.createNbtWithIdentifyingData(w.getRegistryManager());
    var fresh=(MachineBlockEntity)BlockEntity.createFromNbt(at,w.getBlockState(at),saved,w.getRegistryManager());
    w.removeBlockEntity(at);w.addBlockEntity(fresh);return fresh;
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void nativeRecipeAlternatesFourPipesAndRedstoneAroundDiamondBlock(TestContext c) {
    var grid=new ArrayList<ItemStack>();
    for(int i=0;i<9;i++)grid.add(new ItemStack(i==4?Items.DIAMOND_BLOCK:i%2==0?VillageBlocks.PIPE.asItem():Items.REDSTONE));
    var input=CraftingRecipeInput.create(3,3,grid);
    var recipe=c.getWorld().getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,c.getWorld());
    c.assertTrue(recipe.isPresent(),"Native alternating recipe loads");
    var result=recipe.orElseThrow().value().craft(input,c.getWorld().getRegistryManager());
    c.assertTrue(result.isOf(VillageBlocks.DRILL_BIT)&&result.getCount()==1,"Exactly one reusable bit");
    grid.set(0,new ItemStack(Items.REDSTONE));
    c.assertTrue(c.getWorld().getRecipeManager().getFirstMatch(RecipeType.CRAFTING,CraftingRecipeInput.create(3,3,grid),c.getWorld()).isEmpty(),"Incorrect alternating pattern rejected");
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void nativeTimingZeroThroughSixExcessAndRemovalReusePreserveMetadata(TestContext c) {
    var w=c.getWorld();var corner=c.getAbsolutePos(new BlockPos(1,3,1));
    for(int n=0;n<=8;n++) {
      var m=site(c,corner);var value=bits(Math.max(1,n));if(n>0)m.setStack(9,value.copy());
      int duration=MachineBlockEntity.excavationTicks(n);
      c.assertEquals(duration,Math.max(10,40-n*5),"2s base, quarter-second reductions, six-bit cap");
      var output=NativeInventories.at(w,corner.west());var target=corner.add(1,-1,1);
      for(int t=5;t<duration;t+=5) {m.cycle(w);c.assertTrue(output.isEmpty(),"No early public credit");}
      c.assertTrue(w.getBlockState(target).isAir()&&m.drillAt.equals(target),"Visual drill points at actually removed block");
      m.cycle(w);c.assertEquals(NativeInventories.count(output,Items.COBBLESTONE),1,"One native harvest after full cycle");
      if(n>0) {
        c.assertTrue(ItemStack.areEqual(m.getStack(9),value),"No bit consumption or metadata reconstruction");
        m=reload(c,m);c.assertTrue(ItemStack.areEqual(m.getStack(9),value),"Native NBT retains all excess and opaque metadata");
        var removed=m.removeStack(9);c.assertEquals(m.drillBits(),0,"Normal inventory removal disables bits");
        m.setStack(9,removed);c.assertEquals(m.drillBits(),n,"Same bits reusable");
      }
      w.setBlockState(corner,Blocks.AIR.getDefaultState());
      w.setBlockState(corner.west(),Blocks.AIR.getDefaultState());
    }
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="quarry")
  public void harvestReloadFullOutputPlayerEditsFuelAndBrokenEquipmentPauseSafely(TestContext c) {
    var w=c.getWorld();var corner=c.getAbsolutePos(new BlockPos(1,3,1));var m=site(c,corner);
    m.setStack(9,bits(64));m.cycle(w);
    var target=corner.add(1,-1,1);c.assertTrue(w.getBlockState(target).isAir(),"Native extraction succeeded");
    var output=NativeInventories.at(w,corner.west());
    for(int i=0;i<output.size();i++)output.setStack(i,new ItemStack(Items.DIRT,64));
    m=reload(c,m);m.cycle(w);c.assertTrue(m.liftTicks>=0,"Full output holds saved native harvest");
    c.assertEquals(m.getStack(9).getCount(),64,"Excess bits preserved");
    w.setBlockState(target,Blocks.GLASS.getDefaultState());output.clear();m.cycle(w);
    c.assertTrue(output.isEmpty()&&w.getBlockState(target).isOf(Blocks.GLASS),"Player edit preserved; held harvest not rerolled");
    w.setBlockState(target,Blocks.AIR.getDefaultState());
    w.setBlockState(corner.east(),Blocks.AIR.getDefaultState());m.cycle(w);c.assertTrue(output.isEmpty(),"Broken frame pauses retained work");
    w.setBlockState(corner.east(),VillageBlocks.FRAME.getDefaultState());m.cycle(w);
    c.assertEquals(NativeInventories.count(output,Items.COBBLESTONE),1,"Saved harvest delivered exactly once");
    m.quarryPaused=true;m=reload(c,m);int pausedCursor=m.cursor;m.cycle(w);
    c.assertTrue(m.quarryPaused&&m.cursor==pausedCursor,"Player pause survives native reload");m.quarryPaused=false;
    m.setStack(9,ItemStack.EMPTY);m.setStack(0,ItemStack.EMPTY);m.energy=0;
    int cursor=m.cursor;m.cycle(w);c.assertEquals(m.cursor,cursor,"Fuel exhaustion pauses without extraction");
    // Historical saves have exactly nine fuel cells. They must retain slot 8.
    m.setStack(8,new ItemStack(Items.CHARCOAL,3));var nbt=m.createNbtWithIdentifyingData(w.getRegistryManager());
    nbt.remove("quarryHarvest");nbt.remove("liftTicks");nbt.remove("harvestOutput");nbt.remove("drillAt");
    var legacy=(MachineBlockEntity)BlockEntity.createFromNbt(corner,w.getBlockState(corner),nbt,w.getRegistryManager());
    c.assertEquals(legacy.getStack(8).getCount(),3,"All historical fuel indices preserved");
    c.assertEquals(legacy.drillBits(),0,"Legacy default is zero bits");
    c.complete();
  }
}
