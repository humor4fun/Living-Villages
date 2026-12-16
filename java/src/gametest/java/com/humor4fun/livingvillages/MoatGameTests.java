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
    w.setBlockState(at, Blocks.WATER.getDefaultState());
    w.setBlockState(at.south(), Blocks.LAVA.getDefaultState().with(FluidBlock.LEVEL, 5));
    w.setBlockState(at.south(2), Blocks.DIAMOND_BLOCK.getDefaultState());
    var exterior = at.north();
    w.setBlockState(exterior, Blocks.LAVA.getDefaultState());
    var vessel = new ItemStack(Items.LAVA_BUCKET);
    vessel.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Exact original vessel"));
    var custom = new NbtCompound();custom.putString("foreign:component", "preserve opaque value");
    vessel.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
    NativeInventories.at(w, source).setStack(0, vessel.copy());
    var sourceSaved = NativeStoreCustody.persist(w, source);
    var worldSaved = NativeStoreCustody.persist(w, at);
    var collectorSaved = NativeStoreCustody.persist(w, collector);
    var claim = new MoatClaims.Claim("moat:native", at.down(), List.of(at,at.south(),at.south(2)), "legacy-uncredited", 0);
    var before = MoatClaims.encode(claim);
    var problems = MoatClaims.inspectLegacy(w, MoatClaims.decode(before));
    c.assertEquals(problems.size(), 3, "Native sources, flowing lava and player blocks are all unowned");
    c.assertEquals(problems.get(0).problem(), MoatClaims.Problem.FOREIGN_FLUID, "No legacy water credit");
    c.assertEquals(problems.get(1).problem(), MoatClaims.Problem.FOREIGN_FLUID, "Flow is not guessed owned");
    c.assertEquals(problems.get(2).problem(), MoatClaims.Problem.BLOCKED, "Player diamond preserved");
    c.assertTrue(ItemStack.areEqual(reconstructed(w,source,sourceSaved).getStack(0), vessel), "Real bucket components survive independent native source serialization");
    c.assertTrue(reconstructed(w,collector,collectorSaved).isEmpty(), "Preview issues no filled or empty vessels");
    c.assertEquals(NativeStoreCustody.persist(w,at), worldSaved, "No fluid/world snapshot changes during preview");
    c.assertTrue(w.getBlockState(exterior).isOf(Blocks.LAVA), "Exterior player lava untouched");
    c.assertEquals(MoatClaims.encode(claim), before, "No invented ownership in saved claim");
    for (var p : List.of(at,at.south(),at.south(2),exterior,source,collector,at.down())) w.setBlockState(p,Blocks.AIR.getDefaultState());
    c.complete();
  }
}
