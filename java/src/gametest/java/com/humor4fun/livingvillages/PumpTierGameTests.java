package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.*;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class PumpTierGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pump_tiers")
  public void allEightRecipesCraftExactlyOneTierWithNoFreePriorPumpRemainders(TestContext c) {
    var w=c.getWorld();
    Item[] materials={Items.IRON_INGOT,Items.IRON_INGOT,Items.IRON_BLOCK,Items.GOLD_INGOT,Items.GOLD_BLOCK,Items.DIAMOND,Items.DIAMOND_BLOCK};
    for(int tier=1;tier<=8;tier++) {
      var grid=new ArrayList<ItemStack>(); for(int i=0;i<9;i++)grid.add(ItemStack.EMPTY);
      if(tier==1) {
        for(int slot:new int[]{0,2,3,5,6,8})grid.set(slot,new ItemStack(Items.IRON_INGOT));
        grid.set(1,new ItemStack(Items.REDSTONE)); grid.set(7,new ItemStack(Items.REDSTONE));grid.set(4,new ItemStack(Items.PISTON));
      } else if(tier==8) {
        for(int slot:new int[]{0,1,3,4})grid.set(slot,new ItemStack(VillageBlocks.PUMPS[6]));
      } else {
        for(int slot=0;slot<9;slot++)grid.set(slot,new ItemStack(slot==4?VillageBlocks.PUMPS[tier-2].asItem():tier%2==0&&slot%2==1?Items.REDSTONE:materials[tier-1]));
      }
      var input=CraftingRecipeInput.create(3,3,grid);
      var recipe=w.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,w).orElseThrow();
      var result=recipe.value().craft(input,w.getRegistryManager());
      c.assertTrue(result.isOf(VillageBlocks.PUMPS[tier-1].asItem())&&result.getCount()==1,"Exact tier "+tier+" output");
      c.assertTrue(recipe.value().getRemainder(input).stream().allMatch(ItemStack::isEmpty),"No prior pumps refunded");
      // Omitting any occupied slot must refuse the upgrade (especially each of four tier7s).
      for(int slot=0;slot<9;slot++)if(!grid.get(slot).isEmpty()) {
        var incomplete=new ArrayList<>(grid);incomplete.set(slot,ItemStack.EMPTY);
        c.assertTrue(!recipe.value().matches(CraftingRecipeInput.create(3,3,incomplete),w),"No missing ingredient accepted at tier "+tier+" slot "+slot);
      }
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pump_tiers")
  public void nativeTickTravelPinnedTierReloadWaitMergeAndReturnConserveComponents(TestContext c) {
    var w=c.getWorld();var pump=c.getAbsolutePos(new BlockPos(3,4,3));var source=pump.west();var end=pump.east(4);
    int[] speeds={1,2,3,5,6,8,10,15};
    for(int tier=1;tier<=8;tier++) {
      w.setBlockState(source,Blocks.BARREL.getDefaultState());w.setBlockState(end,Blocks.BARREL.getDefaultState());
      for(int i=1;i<4;i++)w.setBlockState(pump.east(i),VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS,Direction.Axis.X));
      w.setBlockState(pump,VillageBlocks.PUMPS[tier-1].getDefaultState().with(MachineBlock.FACING,Direction.EAST));
      var from=NativeInventories.at(w,source);var to=NativeInventories.at(w,end);from.clear();to.clear();
      var item=new ItemStack(Items.GOLD_INGOT,4);item.set(DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Tier heirloom"));
      var opaque=new NbtCompound();opaque.putIntArray("foreign",new int[]{4,8,15});item.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(opaque));item.set(DataComponentTypes.MAX_STACK_SIZE,16);
      from.setStack(0,item.copy());to.setStack(7,item.copyWithCount(15));
      ((MachineBlockEntity)w.getBlockEntity(pump)).cycle(w);PumpPackets.flushCompleted(w);
      var p=PumpPackets.carrier(w,pump);c.assertEquals(from.getStack(0).getCount(),3,"Always exactly one native item extracted");
      p.tick();c.assertEquals(p.distanceUnits,speeds[tier-1],"One production entity tick uses tier speed");
      var r=record(w,pump);
      c.assertEquals(r.getInt("pumpTier"),tier,"Captured tier saved in authoritative WAL");
      // Force a journal checkpoint/load and a replacement projection from exact retained authority.
      PacketJournal.checkpoint(w);p.discard();var reloaded=PumpPackets.carrier(w,pump);
      c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Fractional progress survives projection reload");
      c.assertTrue(ItemStack.areEqual(reloaded.item,item.copyWithCount(1)),"Opaque native payload survives");
      w.setBlockState(pump.east(2),Blocks.AIR.getDefaultState());
      for(int tick=0;tick<20;tick++)reloaded.tick();
      c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Broken route waits without accruing distance");
      w.setBlockState(pump.east(2),VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS,Direction.Axis.X));
      int newTier=tier==8?1:8;
      w.setBlockState(pump,VillageBlocks.PUMPS[newTier-1].getDefaultState().with(MachineBlock.FACING,Direction.NORTH));
      reloaded.tick();c.assertEquals(reloaded.distanceUnits,speeds[tier-1],"Saved arrow required after controller change");
      w.setBlockState(pump,w.getBlockState(pump).with(MachineBlock.FACING,Direction.EAST));
      for(int tick=2;tick<=Math.min(20,80/speeds[tier-1]);tick++) {
        reloaded.tick();c.assertEquals(reloaded.distanceUnits,tick*speeds[tier-1],"Every native tick retains original speed");
        c.assertTrue(Math.abs(reloaded.getX()-(pump.getX()+.5+tick*speeds[tier-1]/20.0))<.000001,"Measured native carrier position");
        c.assertEquals(reloaded.item.getCount(),1,"Speed never batches items");
      }
      for(int tick=0;tick<100&&PumpPackets.describe(w,pump)!=null;tick++){reloaded.tick();PumpPackets.flushCompleted(w);}
      c.assertTrue(PumpPackets.describe(w,pump)==null,"Native delivery completes");
      c.assertTrue(ItemStack.areEqual(to.getStack(7),item.copyWithCount(16)),"Compatible native destination merges before empty slots");c.assertTrue(to.getStack(0).isEmpty(),"Empty slot not preferred");
      to.clear();((MachineBlockEntity)w.getBlockEntity(pump)).cycle(w);PumpPackets.flushCompleted(w);var returning=PumpPackets.carrier(w,pump);
      c.assertEquals(returning.tier,newTier,"Next item adopts new tier");returning.tick();PumpPackets.requestReturn(w,pump);
      for(int tick=0;tick<100&&PumpPackets.describe(w,pump)!=null;tick++){returning.tick();PumpPackets.flushCompleted(w);}
      c.assertTrue(ItemStack.areEqual(from.getStack(0),item.copyWithCount(3)),"Return conserves all source items and metadata");c.assertTrue(to.isEmpty(),"Return never credits output");
      c.assertTrue(((MachineBlockEntity)w.getBlockEntity(pump)).pumpPaused,"Return pauses before another extraction");
      w.setBlockState(pump,Blocks.AIR.getDefaultState());
    }
    c.complete();
  }
  private static NbtCompound record(net.minecraft.server.world.ServerWorld w,BlockPos pump) {
    for(var e:SettlementState.get(w).pumpPackets)if(((NbtCompound)e).getLong("controller")==pump.asLong())return (NbtCompound)e;
    throw new AssertionError("Missing native tier packet record");
  }
}
