package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Native read-only preview evidence only; NOT proof of paid fill/refund custody. */
public class MoatGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,tickLimit=40,batchId="moat-commission")
  public void moatDryCommissionPreservesNativeOrnamentalWaterAndBridge(TestContext c) {
    var template=com.google.gson.JsonParser.parseString("""
      {"palette":["minecraft:water","minecraft:oak_planks","minecraft:air"],
       "blocks":[[0,0,0,0],[1,0,0,1],[2,0,0,0]],"layoutSeed":79,
       "moatBasin":{"version":1,"fillableCount":1,"migration":"legacy-uncredited","cells":[[0,0,0]]}}
      """).getAsJsonObject();
    var w=c.getWorld();var at=c.getAbsolutePos(new BlockPos(2,2,2));
    w.setBlockState(at,Blocks.WATER.getDefaultState(),3);
    w.setBlockState(at.east(),Blocks.OAK_PLANKS.getDefaultState(),3);
    w.setBlockState(at.east(2),Blocks.WATER.getDefaultState(),3);
    MoatControls.dryCommission(template);
    for(var e:template.getAsJsonArray("blocks")){
      var p=e.getAsJsonArray();var name=template.getAsJsonArray("palette").get(p.get(3).getAsInt()).getAsString();
      w.setBlockState(at.add(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt()),
          name.equals("minecraft:air")?Blocks.AIR.getDefaultState():name.equals("minecraft:water")?Blocks.WATER.getDefaultState():Blocks.OAK_PLANKS.getDefaultState(),3);
    }
    c.assertTrue(w.getBlockState(at).isAir(),"Only the declared new basin commissions dry");
    c.assertTrue(w.getBlockState(at.east()).isOf(Blocks.OAK_PLANKS),"Bridge fixture stays intact");
    c.assertTrue(w.getBlockState(at.east(2)).isOf(Blocks.WATER),"Ornamental water outside the basin stays water");
    c.complete();
  }
  private static Inventory reconstructed(net.minecraft.server.world.ServerWorld w, BlockPos at, NbtCompound saved) {
    for (var e : saved.getList("block_entities", 10)) {
      var n = (NbtCompound)e;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
        return (Inventory)BlockEntity.createFromNbt(at, w.getBlockState(at), n, w.getRegistryManager());
    }
    throw new AssertionError("Missing saved native inventory");
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200)
  public void moatPreviewPreservesNativeComponentsAndForeignSourceFlowAndIndependentStores(TestContext c) throws Exception {
    var w = c.getWorld();
    var at = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(120000);
    var source = at.west(32);
    var collector = at.east(32);
    for (var p : List.of(at, source, collector)) w.getChunk(p);
    for (var p : List.of(source, collector)) w.setBlockState(p, Blocks.BARREL.getDefaultState());
    w.setBlockState(at.down(), Blocks.STONE_BRICKS.getDefaultState());
    var playerBlock = at.south();
    var flowing = at.south(2);
    var exterior = at.south(3);
    w.setBlockState(playerBlock, Blocks.DIAMOND_BLOCK.getDefaultState());
    w.setBlockState(at, Blocks.WATER.getDefaultState());
    w.setBlockState(flowing, Blocks.LAVA.getDefaultState().with(FluidBlock.LEVEL, 5));
    w.setBlockState(exterior, Blocks.LAVA.getDefaultState());
    var vessel = new ItemStack(Items.LAVA_BUCKET);
    vessel.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Exact original vessel"));
    var custom = new NbtCompound();custom.putString("foreign:component", "preserve opaque value");
    vessel.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
    NativeInventories.at(w, source).setStack(0, vessel.copy());
    c.assertTrue(w.getBlockState(at).isOf(Blocks.WATER) && w.getFluidState(at).isStill(),
        "Fixture water remains an unconverted native source before snapshots");
    c.assertTrue(w.getBlockState(flowing).isOf(Blocks.LAVA)
        && w.getBlockState(flowing).get(FluidBlock.LEVEL) == 5 && !w.getFluidState(flowing).isStill(),
        "Fixture level-five lava remains native flowing fluid before snapshots");
    c.assertTrue(w.getBlockState(exterior).isOf(Blocks.LAVA) && w.getFluidState(exterior).isStill(),
        "Exterior lava remains an unconverted native source before snapshots");
    var sourceSaved = NativeStoreCustody.persist(w, source);
    var worldSaved = NativeStoreCustody.persist(w, at);
    var collectorSaved = NativeStoreCustody.persist(w, collector);
    var claim = new MoatClaims.Claim("moat:native", at.down(), List.of(at,playerBlock,flowing), "legacy-uncredited", 0);
    var before = MoatClaims.encode(claim);
    var problems = MoatClaims.inspectLegacy(w, MoatClaims.decode(before));
    c.assertEquals(problems.size(), 3, "Native sources, flowing lava and player blocks are all unowned");
    c.assertEquals(problems.get(0).at(), at, "Water source problem stays at its claimed cell");
    c.assertEquals(problems.get(0).problem(), MoatClaims.Problem.FOREIGN_FLUID, "No legacy water credit");
    c.assertEquals(problems.get(1).at(), playerBlock, "Player obstruction stays between the native fluids");
    c.assertEquals(problems.get(1).problem(), MoatClaims.Problem.BLOCKED, "Player diamond preserved");
    c.assertEquals(problems.get(2).at(), flowing, "Flow problem stays at its claimed cell");
    c.assertEquals(problems.get(2).problem(), MoatClaims.Problem.FOREIGN_FLUID, "Flow is not guessed owned");
    c.assertTrue(ItemStack.areEqual(reconstructed(w,source,sourceSaved).getStack(0), vessel), "Real bucket components survive independent native source serialization");
    c.assertTrue(reconstructed(w,collector,collectorSaved).isEmpty(), "Preview issues no filled or empty vessels");
    c.assertEquals(NativeStoreCustody.persist(w,at), worldSaved, "No fluid/world snapshot changes during preview");
    c.assertTrue(w.getBlockState(exterior).isOf(Blocks.LAVA), "Exterior player lava untouched");
    c.assertEquals(MoatClaims.encode(claim), before, "No invented ownership in saved claim");
    for (var p : List.of(at,playerBlock,flowing,exterior,source,collector,at.down())) w.setBlockState(p,Blocks.AIR.getDefaultState());
    c.complete();
  }
}
