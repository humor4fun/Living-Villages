package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

/** Native contracts: block tags/loot, component serialization and actual death hooks. */
public class HarvestRecoveryGameTests implements FabricGameTest {
  private static void tree(ServerWorld w, BlockPos p, Block log, Block leaf) {
    for (BlockPos at : BlockPos.iterate(p.add(-3, 0, -3), p.add(3, 6, 3)))
      w.setBlockState(at, Blocks.AIR.getDefaultState());
    w.setBlockState(p.down(), Blocks.DIRT.getDefaultState());
    for (int y = 0; y < 4; y++) w.setBlockState(p.up(y), log.getDefaultState());
    for (Direction d : Direction.Type.HORIZONTAL)
      w.setBlockState(p.up(3).offset(d), leaf.getDefaultState());
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "harvest-recovery")
  public void woodsHandsToolsLeavesAndStumps(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 2, 3));
    var player = c.createMockPlayer(GameMode.SURVIVAL);
    Block[] logs = {
      Blocks.OAK_LOG,
      Blocks.SPRUCE_LOG,
      Blocks.BIRCH_LOG,
      Blocks.JUNGLE_LOG,
      Blocks.ACACIA_LOG,
      Blocks.DARK_OAK_LOG,
      Blocks.MANGROVE_LOG,
      Blocks.CHERRY_LOG
    };
    Block[] leaves = {
      Blocks.OAK_LEAVES,
      Blocks.SPRUCE_LEAVES,
      Blocks.BIRCH_LEAVES,
      Blocks.JUNGLE_LEAVES,
      Blocks.ACACIA_LEAVES,
      Blocks.DARK_OAK_LEAVES,
      Blocks.MANGROVE_LEAVES,
      Blocks.CHERRY_LEAVES
    };
    for (int i = 0; i < logs.length; i++) {
      tree(w, p, logs[i], leaves[i]);
      c.assertTrue(TreeFelling.survey(w, p.up(2)) != null, "Upper logs find rooted " + logs[i]);
      player.getInventory().setStack(0, ItemStack.EMPTY);
      float hand = w.getBlockState(p).calcBlockBreakingDelta(player, w, p);
      var axe = new ItemStack(Items.DIAMOND_AXE);
      player.getInventory().setStack(0, axe);
      float tool = w.getBlockState(p).calcBlockBreakingDelta(player, w, p);
      c.assertTrue(tool > hand, "Native axe is faster than bare hands");
      if (i % 2 == 0) player.getInventory().setStack(0, ItemStack.EMPTY);
      boolean vanilla =
          PlayerBlockBreakEvents.BEFORE
              .invoker()
              .beforeBlockBreak(w, player, p, w.getBlockState(p), null);
      c.assertFalse(vanilla, "Whole-tree callback handles either hand");
      c.assertTrue(w.getBlockState(p).getBlock() instanceof StumpBlock, "Root becomes stump");
      c.assertTrue(w.getBlockState(p.up()).isAir(), "Upper logs harvested");
      Block leaf = leaves[i];
      var rewards =
          w.getEntitiesByType(
              EntityType.ITEM,
              e ->
                  e.getStack().isOf(leaf.asItem())
                      && e.squaredDistanceTo(p.getX(), p.getY(), p.getZ()) < 64);
      c.assertTrue(
          rewards.stream().mapToInt(e -> e.getStack().getCount()).sum() >= 4,
          "Every leaf grants its block");
      c.assertEquals(axe.getDamage(), i % 2 == 0 ? 0 : 1, "One native tool use per accepted tree");
      var stumpLoot =
          Block.getDroppedStacks(w.getBlockState(p), w, p, null, player, ItemStack.EMPTY);
      c.assertEquals(
          stumpLoot.stream().mapToInt(ItemStack::getCount).sum(), 2, "Stump gives two planks");
      w.getEntitiesByType(
              EntityType.ITEM, e -> e.squaredDistanceTo(p.getX(), p.getY(), p.getZ()) < 64)
          .forEach(e -> e.discard());
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "harvest-recovery")
  public void conservativeSurveyAndReloadedPlacement(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 2, 3));
    tree(w, p, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    w.setBlockState(p.east(), Blocks.OAK_PLANKS.getDefaultState());
    c.assertTrue(TreeFelling.survey(w, p) == null, "Construction touching trunk stays intact");
    w.setBlockState(p.east(), Blocks.AIR.getDefaultState());
    w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
    c.assertTrue(TreeFelling.survey(w, p) == null, "Solid construction footing is not soil");
    tree(w, p, Blocks.STRIPPED_OAK_LOG, Blocks.OAK_LEAVES);
    c.assertTrue(TreeFelling.survey(w, p) == null, "Stripped timber is ordinary native mining");
    tree(w, p, Blocks.CRIMSON_STEM, Blocks.NETHER_WART_BLOCK);
    c.assertTrue(TreeFelling.survey(w, p) == null, "Unsupported wood is preserved");
    tree(w, p, Blocks.OAK_LOG, Blocks.BIRCH_LEAVES);
    c.assertTrue(TreeFelling.survey(w, p) == null, "Foreign canopy is not evidence of a tree");
    tree(w, p, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    for (Direction d : Direction.Type.HORIZONTAL)
      w.setBlockState(
          p.up(3).offset(d),
          Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true));
    c.assertTrue(TreeFelling.survey(w, p) == null, "Player leaves are not natural canopy");
    tree(w, p, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    var town = new com.google.gson.JsonObject();
    var completed = new com.google.gson.JsonArray();
    var building = new com.google.gson.JsonObject();
    building.addProperty("x", p.getX());
    building.addProperty("y", p.getY());
    building.addProperty("z", p.getZ());
    building.addProperty("w", 1);
    building.addProperty("h", 5);
    building.addProperty("d", 1);
    completed.add(building);
    town.add("completed", completed);
    SettlementState.get(w).towns.add(town);
    try {
      c.assertTrue(TreeFelling.survey(w, p) == null, "Protected settlement timber is preserved");
    } finally {
      SettlementState.get(w).towns.remove(town);
    }
    var player = c.createMockPlayer(GameMode.SURVIVAL);
    TreeFelling.placed(w, p.up(2), player, w.getBlockState(p.up(2)));
    c.assertTrue(TreeFelling.survey(w, p) == null, "One placed branch blocks the entire survey");
    var state = SettlementState.get(w);
    var saved = state.writeNbt(new NbtCompound(), w.getRegistryManager());
    var restored = SettlementState.read(saved, w.getRegistryManager());
    c.assertTrue(
        restored.placedLogs.contains(new com.google.gson.JsonPrimitive(p.up(2).asLong())),
        "Placed timber survives saved state reload");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "harvest-recovery")
  public void graveOutboxInterferenceMetadataAndSafeRelease(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    var player = c.createMockCreativeServerPlayerInWorld();
    player.refreshPositionAndAngles(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
    player.getInventory().clear();
    var stack = new ItemStack(Items.DIAMOND_SWORD);
    stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Unique heirloom"));
    stack.setDamage(17);
    var data = new NbtCompound();
    data.putString("foreign-mod", "preserve me");
    stack.set(DataComponentTypes.CUSTOM_DATA, net.minecraft.component.type.NbtComponent.of(data));
    player.getInventory().setStack(0, stack.copy());
    player.getInventory().setStack(39, new ItemStack(Items.DIAMOND_HELMET));
    player.getInventory().setStack(40, new ItemStack(Items.SHIELD));
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(true, w.getServer());
    c.assertFalse(GraveService.capture(player), "Explicit keep-inventory keeps native items");
    c.assertTrue(
        ItemStack.areEqual(stack, player.getInventory().getStack(0)),
        "Keep rule changes no components");
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(false, w.getServer());
    // Block every initial materialization cell. Inventory must still get durable custody.
    for (BlockPos at : BlockPos.iterate(p.add(-4, 0, -4), p.add(4, 3, 4)))
      w.setBlockState(at, Blocks.STONE.getDefaultState());
    c.assertTrue(GraveService.capture(player), "Blocked placement still captures safely");
    var pending = SettlementState.get(w).pendingGraves;
    c.assertFalse(pending.isEmpty(), "Outbox waits for loaded safe space");
    var persisted = SettlementState.get(w).writeNbt(new NbtCompound(), w.getRegistryManager());
    c.assertFalse(
        SettlementState.read(persisted, w.getRegistryManager()).pendingGraves.isEmpty(),
        "Outbox survives reload");
    w.setBlockState(p, Blocks.AIR.getDefaultState());
    w.setBlockState(p.up(), Blocks.AIR.getDefaultState());
    pending.getCompound(0).putLong("target", p.east().asLong());
    pending.getCompound(0).putString("dimension", w.getRegistryKey().getValue().toString());
    GraveService.recover(w);
    c.assertFalse(
        pending.getCompound(0).contains("target"),
        "Interference retires the occupied target without overwriting it");
    GraveService.recover(w);
    var g = (GraveBlockEntity) w.getBlockEntity(p);
    c.assertTrue(g != null && g.ready, "Retry materializes captured payload");
    c.assertTrue(ItemStack.areEqual(stack, g.getStack(0)), "All native components retained");
    GraveService.recover(w);
    c.assertTrue(pending.isEmpty(), "Retired outbox cannot copy payload twice");
    // Non-player replacement (commands/wither/interference) returns native custody
    // to the persistent outbox rather than scattering into hazards.
    w.setBlockState(p, Blocks.AIR.getDefaultState());
    c.assertFalse(pending.isEmpty(), "Displaced stone returns its inventory to recovery");
    GraveService.recover(w);
    g = (GraveBlockEntity) w.getBlockEntity(p);
    c.assertTrue(
        g != null && ItemStack.areEqual(stack, g.getStack(0)),
        "Displacement restores exact native components");
    for (BlockPos at : BlockPos.iterate(p.add(-5, -3, -5), p.add(5, -1, 5)))
      w.setBlockState(at, Blocks.AIR.getDefaultState());
    c.assertFalse(GraveService.release(w, g), "No dry footing retains inventory");
    c.assertTrue(ItemStack.areEqual(stack, g.getStack(0)), "Unsafe release does not consume items");
    w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
    c.assertTrue(GraveService.release(w, g), "Dry supported platform permits native release");
    c.assertTrue(w.getBlockState(p).isAir(), "Stone is removed without a collectible block");
    c.assertEquals(
        w.getEntitiesByType(EntityType.ITEM, e -> ItemStack.areEqual(stack, e.getStack())).size(),
        1,
        "Exactly one native heirloom owner");
    GraveService.recover(w);
    c.assertEquals(
        w.getEntitiesByType(EntityType.ITEM, e -> ItemStack.areEqual(stack, e.getStack())).size(),
        1,
        "Recovery cannot re-emit released stack");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "harvest-recovery")
  public void stagedNativeReleaseCannotLeakThroughHoppersAndReload(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
    w.setBlockState(p.up(), Blocks.AIR.getDefaultState());
    w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
    var grave = (GraveBlockEntity) w.getBlockEntity(p);
    grave.ready = true;
    grave.token = UUID.randomUUID().toString();
    var heirloom = new ItemStack(Items.DIAMOND);
    heirloom.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Staged recovery heirloom"));
    grave.setStack(0, heirloom.copy());
    var id = UUID.randomUUID();
    grave.releasePlan.putLong("drop", p.asLong());
    grave.releasePlan.putString("phase", "staging");
    grave.releasePlan.putUuid("item0", id);
    var staged =
        new net.minecraft.entity.ItemEntity(
            w, p.getX() + .5, p.getY() + .2, p.getZ() + .5, heirloom.copy());
    staged.setUuid(id);
    staged.setPickupDelayInfinite();
    staged.setNeverDespawn();
    staged.setInvulnerable(true);
    staged.setNoGravity(true);
    staged.addCommandTag("living_villages:grave_staging");
    w.spawnEntity(staged);
    var hopper = new net.minecraft.inventory.SimpleInventory(5);
    c.assertFalse(
        net.minecraft.block.entity.HopperBlockEntity.extract(hopper, staged),
        "Hopper cannot steal a staged copy");
    c.assertTrue(hopper.isEmpty(), "Native staged ownership stays guarded");
    var saved = grave.createNbt(w.getRegistryManager());
    grave.readNbt(saved, w.getRegistryManager());
    c.assertTrue(GraveService.release(w, grave), "Reloaded release resumes its UUID receipt");
    c.assertEquals(
        w.getEntitiesByType(EntityType.ITEM, e -> ItemStack.areEqual(heirloom, e.getStack()))
            .size(),
        1,
        "Staged replay does not duplicate an item");
    c.assertFalse(staged.cannotPickup(), "Committed native item becomes collectible");
    c.assertFalse(
        staged.getCommandTags().contains("living_villages:grave_staging"),
        "Staging guard retires only after commit");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "harvest-recovery")
  public void deathKeepsExactExperienceWithoutGraveXpOrbs(TestContext c) {
    var w = c.getWorld();
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(false, w.getServer());
    var old = c.createMockCreativeServerPlayerInWorld();
    old.changeGameMode(GameMode.SURVIVAL);
    old.getInventory().clear();
    old.experienceLevel = 23;
    old.experienceProgress = .375F;
    old.totalExperience = 817;
    old.onDeath(w.getDamageSources().generic());
    var next = c.createMockCreativeServerPlayerInWorld();
    next.copyFrom(old, false);
    c.assertEquals(
        next.experienceLevel, 23, "All levels stay through respawn with empty inventory");
    c.assertEquals(next.experienceProgress, .375F, "Fractional progress stays exact");
    c.assertEquals(next.totalExperience, 817, "Native total stays exact");
    c.assertTrue(
        w.getEntitiesByType(EntityType.EXPERIENCE_ORB, e -> true).isEmpty(),
        "No duplicate death XP orbs");
    c.complete();
  }
}
