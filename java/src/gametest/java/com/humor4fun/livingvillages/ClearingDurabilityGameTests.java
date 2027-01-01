package com.humor4fun.livingvillages;

import java.nio.file.Files;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Negative evidence only: physical custody outside an unreceipted harvest's recovery view. */
public class ClearingDurabilityGameTests implements FabricGameTest {
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "clearing-durability")
  public void retainedNativeHarvestWithoutOriginalEntityNeedsPhysicalReceipt(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var ore = c.getAbsolutePos(new BlockPos(2, 2, 2));
    var hopperAt = c.getAbsolutePos(new BlockPos(5, 2, 5));
    // Use distinct physical chunks, as in existing checked-custody tests.
    var collectorAt = hopperAt.add(32, 0, 0);
    w.getChunk(collectorAt);
    w.setBlockState(ore, Blocks.DIAMOND_ORE.getDefaultState());
    w.setBlockState(hopperAt, Blocks.HOPPER.getDefaultState());
    w.setBlockState(collectorAt, Blocks.BARREL.getDefaultState());
    var hopper = (HopperBlockEntity) w.getBlockEntity(hopperAt);
    var collector = (Inventory) w.getBlockEntity(collectorAt);
    hopper.clear();
    collector.clear();
    var emptyCollectorDisk = NativeStoreCustody.persist(w, collectorAt);
    var snapshots = Files.createTempDirectory("lv-clearing-native-");
    var emptyFile = snapshots.resolve("collector-old.nbt");
    var retainedFile = snapshots.resolve("collector-new.nbt");
    CustodyJournal.write(emptyFile, emptyCollectorDisk);
    var state = w.getBlockState(ore);
    var tool = new ItemStack(Items.DIAMOND_PICKAXE);
    var drops = Block.getDroppedStacks(state, w, ore, null, null, tool);
    c.assertTrue(drops.size() == 1 && drops.get(0).isOf(Items.DIAMOND), "Native ore loot");
    w.setBlockState(ore, Blocks.AIR.getDefaultState());
    var original = new ItemEntity(w, hopperAt.getX() + .5, hopperAt.getY() + 1,
        hopperAt.getZ() + .5, drops.get(0));
    w.spawnEntity(original);
    // Actual native hopper pickup; possession is not inferred from a count or JSON record.
    c.assertTrue(HopperBlockEntity.extract(hopper, original), "Native hopper collected harvest");
    c.assertFalse(original.isAlive(), "Original harvest entity no longer exists");
    var transferred = hopper.removeStack(0);
    c.assertTrue(transferred.isOf(Items.DIAMOND), "Physical collector has the harvested stack");
    collector.setStack(0, transferred);
    var retainedCollectorDisk = NativeStoreCustody.persist(w, collectorAt);
    CustodyJournal.write(retainedFile, retainedCollectorDisk);
    NativeStoreCustody.persist(w, hopperAt);
    NativeStoreCustody.persist(w, ore);
    for (int restart = 0; restart < 2; restart++) {
      var lost = reconstruct(c, collectorAt, CustodyJournal.read(emptyFile));
      var retained = reconstruct(c, collectorAt, CustodyJournal.read(retainedFile));
      c.assertTrue(lost != collector && retained != collector, "Fresh native block entities");
      c.assertTrue(lost.isEmpty(), "Old independently saved collector owns no result");
      c.assertTrue(ItemStack.areEqual(transferred, retained.getStack(0)),
          "New saved collector retains exact native harvest after entity removal");
      c.assertTrue(hopper.isEmpty() && w.getBlockState(ore).isAir(),
          "Local recovery view is identical for old and new collector selections");
      // Retrying an unreceipted credit here would create a second diamond;
      // abandoning the old-collector selection would leave none. This tests
      // the ambiguity, not a successful recovery implementation or Bedrock IO.
    }
    Files.delete(emptyFile);
    Files.delete(retainedFile);
    Files.delete(snapshots);
    w.setBlockState(collectorAt, Blocks.AIR.getDefaultState());
    c.complete();
  }

  private static Inventory reconstruct(TestContext c, BlockPos at, NbtCompound chunk) {
    for (var entry : chunk.getList("block_entities", 10)) {
      var n = (NbtCompound) entry;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
        return (Inventory) BlockEntity.createFromNbt(at, Blocks.BARREL.getDefaultState(), n,
            c.getWorld().getRegistryManager());
    }
    throw new AssertionError("Saved native collector missing");
  }
}
