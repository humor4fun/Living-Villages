package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;

public class SettlementGameTests implements FabricGameTest {
  private static JsonObject town(BlockPos at) {
    JsonObject t = new JsonObject();
    t.addProperty("id", UUID.randomUUID().toString());
    t.addProperty("x", at.getX());
    t.addProperty("y", at.getY());
    t.addProperty("z", at.getZ());
    t.addProperty("name", "Parity fixture");
    t.addProperty("builder", "");
    t.addProperty("paused", true);
    t.addProperty("project", NativeCatalog.find("cottage", "parlor").get("file").getAsString());
    t.add("completed", new JsonArray());
    t.add("residents", new JsonArray());
    t.add("credit", new JsonObject());
    return t;
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void oldNativeSnapshotAndPaidRecoveryPreserveAnExistingNamedInventory(
      TestContext context) {
    var world = context.getWorld();
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var t = town(at);
    t.addProperty("layoutSeed", 4294967295L);
    t.getAsJsonObject("credit").addProperty("minecraft:oak_log", 17);
    JsonObject template =
        JsonParser.parseString(
                "{\"width\":2,\"depth\":1,\"height\":1,\"entry\":{\"x\":0,\"y\":1,\"z\":0},\"beds\":[],\"workplaces\":[],\"containers\":[],\"palette\":[\"minecraft:stone\",\"minecraft:chest\"],\"blocks\":[[0,0,0,0],[1,0,0,1]]}")
            .getAsJsonObject();
    JsonObject job = new JsonObject();
    job.addProperty("phase", "building");
    job.addProperty("cursor", 0);
    job.addProperty("x", at.getX());
    job.addProperty("y", at.getY());
    job.addProperty("z", at.getZ());
    job.add("project", NativeCatalog.find("cottage", "parlor").deepCopy());
    job.add("template", template);
    job.add(
        "palette",
        JsonParser.parseString(
            "{\"wood\":\"oak\",\"stone\":\"minecraft:cobblestone\",\"ground\":\"minecraft:grass_block\",\"leaves\":\"minecraft:oak_leaves\"}"));
    job.add("before", JsonParser.parseString("[0,0]"));
    job.add("beforePalette", JsonParser.parseString("[\"minecraft:air\"]"));
    t.add("job", job);
    // Simulate native chunks saved before the journal cursor: adopt placed cells.
    world.setBlockState(at, Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
    world.setBlockState(at.east(), Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    var chest = (ChestBlockEntity) world.getBlockEntity(at.east());
    var keepsake = new ItemStack(Items.DIAMOND_AXE);
    keepsake.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Old village keepsake"));
    chest.setStack(0, keepsake.copy());
    SettlementState saved = new SettlementState();
    saved.towns.add(t);
    var loaded =
        SettlementState.read(
                saved.writeNbt(new net.minecraft.nbt.NbtCompound(), world.getRegistryManager()),
                world.getRegistryManager())
            .towns
            .get(0)
            .getAsJsonObject();
    context.assertEquals(
        loaded.getAsJsonObject("job").get("template"),
        template,
        "Old geometry is read from its full saved snapshot");
    SettlementRuntime.build(world, loaded);
    context.assertEquals(
        loaded.getAsJsonObject("job").get("phase").getAsString(),
        "finishing",
        "Paid journal resumes without regeneration");
    context.assertEquals(
        loaded.getAsJsonObject("credit").get("minecraft:oak_log").getAsInt(),
        17,
        "Paid recovery cannot debit credit twice");
    context.assertTrue(
        ItemStack.areEqual(keepsake, chest.getStack(0)),
        "Native named inventory survives recovery");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void builderMayorAndVanillaVillagerUseTheDocumentedInteractionPaths(TestContext context) {
    var world = context.getWorld();
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var t = town(at);
    var builder = VillageEntities.WORKER.create(world);
    builder.role("builder");
    builder.addCommandTag("living_villages.builder");
    builder.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    world.spawnEntity(builder);
    t.addProperty("builder", builder.getUuidAsString());
    SettlementState.get(world).towns.add(t);
    var player = context.createMockCreativeServerPlayerInWorld();
    player.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    context.assertEquals(
        SettlementControls.interact(player, builder, Hand.MAIN_HAND),
        net.minecraft.util.ActionResult.SUCCESS,
        "Normal builder interaction opens projects");
    player.setSneaking(true);
    context.assertEquals(
        SettlementControls.interact(player, builder, Hand.MAIN_HAND),
        net.minecraft.util.ActionResult.PASS,
        "Idle builder sneak leaves native interaction available");
    JsonObject pending = new JsonObject();
    pending.addProperty("status", "Fixture project status");
    t.add("job", pending);
    for (String phase :
        List.of(
            "generating",
            "survey",
            "pricing",
            "funding",
            "walking",
            "building",
            "finishing",
            "stocking")) {
      pending.addProperty("phase", phase);
      boolean active = Set.of("walking", "building", "finishing", "stocking").contains(phase);
      context.assertEquals(
          SettlementControls.interact(player, builder, Hand.MAIN_HAND),
          active ? net.minecraft.util.ActionResult.SUCCESS : net.minecraft.util.ActionResult.PASS,
          "Builder sneak path follows physical pending phase " + phase);
    }
    t.remove("job");
    var mayor = VillageEntities.WORKER.create(world);
    mayor.role("mayor");
    mayor.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    context.assertEquals(
        SettlementControls.interact(player, mayor, Hand.MAIN_HAND),
        net.minecraft.util.ActionResult.SUCCESS,
        "Mayor sneak opens settlement controls");
    var citizen = net.minecraft.entity.EntityType.VILLAGER.create(world);
    citizen.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    context.assertEquals(
        SettlementControls.interact(player, citizen, Hand.MAIN_HAND),
        net.minecraft.util.ActionResult.SUCCESS,
        "Vanilla villager sneak opens controls");
    player.setSneaking(false);
    context.assertEquals(
        SettlementControls.interact(player, mayor, Hand.MAIN_HAND),
        net.minecraft.util.ActionResult.SUCCESS,
        "Mayor normal interaction opens workforce controls");
    SettlementState.get(world).towns.remove(t);
    builder.discard();
    player.discard();
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void sharedSurveyAndRealToolFixturesAgreeWithNativeAdapters(TestContext context)
      throws Exception {
    JsonObject fixtures;
    try (var stream =
        SettlementGameTests.class.getResourceAsStream(
            "/data/living_villages/catalog/control-fixtures.json")) {
      fixtures =
          JsonParser.parseString(
                  new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
              .getAsJsonObject();
    }
    for (JsonElement e : fixtures.getAsJsonArray("plots")) {
      var f = e.getAsJsonObject();
      JsonObject template = new JsonObject(), entry = new JsonObject();
      template.add("terrain", f.get("terrain"));
      entry.add("y", f.get("entry"));
      template.add("entry", entry);
      context.assertEquals(
          NativePlots.allowed(
              NativeCatalog.state(f.get("state").getAsString()),
              template,
              f.get("y").getAsInt(),
              f.get("z").getAsInt()),
          f.get("expected").getAsBoolean(),
          "Shared survey fixture " + f);
    }
    for (JsonElement e : fixtures.getAsJsonArray("spacing")) {
      var f = e.getAsJsonObject();
      var a = f.getAsJsonObject("origin");
      var other = f.getAsJsonObject("other");
      var origin =
          new BlockPos(a.get("x").getAsInt(), a.get("y").getAsInt(), a.get("z").getAsInt());
      JsonObject building = new JsonObject();
      building.add("x", other.get("x"));
      building.add("y", other.get("y"));
      building.add("z", other.get("z"));
      building.add("w", f.getAsJsonObject("otherPlan").get("width"));
      building.add("d", f.getAsJsonObject("otherPlan").get("depth"));
      JsonArray towns = new JsonArray(), empty = new JsonArray(), foreign = new JsonArray();
      foreign.add(building);
      JsonObject ownTown = new JsonObject(), otherTown = new JsonObject();
      ownTown.add("completed", empty);
      otherTown.add("completed", foreign);
      towns.add(ownTown);
      towns.add(otherTown);
      context.assertEquals(
          NativePlots.collidesWithCompleted(towns, origin, f.getAsJsonObject("plan")),
          f.get("expected").getAsBoolean(),
          "Shared spacing includes foreign settlements and ignores vertical separation " + f);
    }
    for (JsonElement e : fixtures.getAsJsonArray("heights")) {
      var f = e.getAsJsonObject();
      JsonObject template = new JsonObject();
      template.add("height", f.get("height"));
      context.assertEquals(
          NativePlots.heightAllowed(
              new BlockPos(0, f.get("y").getAsInt(), 0),
              template,
              f.get("bottom").getAsInt(),
              f.get("top").getAsInt()),
          f.get("expected").getAsBoolean(),
          "Shared exclusive world-top fixture " + f);
    }
    var worker = VillageEntities.WORKER.create(context.getWorld());
    for (JsonElement e : fixtures.getAsJsonArray("tools")) {
      var f = e.getAsJsonObject();
      worker.pack().clear();
      var tool =
          new ItemStack(
              net.minecraft.registry.Registries.ITEM.get(
                  net.minecraft.util.Identifier.of(f.get("item").getAsString())));
      worker.pack().setStack(0, tool);
      Class<? extends Item> kind =
          f.get("kind").getAsString().equals("shovel") ? ShovelItem.class : PickaxeItem.class;
      boolean usable =
          !WorkerEngine.tool(worker, kind, NativeCatalog.state(f.get("block").getAsString()))
              .isEmpty();
      context.assertEquals(
          usable, f.get("expected").getAsBoolean(), "Shared real-tool fixture " + f);
    }
    worker.pack().clear();
    var named = new ItemStack(Items.DIAMOND_PICKAXE);
    named.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Player keepsake"));
    worker.pack().setStack(0, named);
    context.assertTrue(
        WorkerEngine.tool(worker, PickaxeItem.class, Blocks.DIAMOND_ORE.getDefaultState())
            .isEmpty(),
        "Named player equipment stays protected");
    context.assertTrue(
        ItemStack.areEqual(named, worker.pack().getStack(0)),
        "Tool inspection changes no native components");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeSurveyRulesMatchBasementsHillsidesAndProtectedFootprints(TestContext context) {
    JsonObject template =
        JsonParser.parseString("{\"terrain\":\"flat\",\"entry\":{\"y\":1}}").getAsJsonObject();
    context.assertTrue(
        NativePlots.allowed(Blocks.GRASS_BLOCK.getDefaultState(), template, 0, 0),
        "Ground is natural");
    context.assertFalse(
        NativePlots.allowed(Blocks.AIR.getDefaultState(), template, 0, 0),
        "Floating foundation is rejected");
    context.assertFalse(
        NativePlots.allowed(Blocks.STONE.getDefaultState(), template, 2, 3),
        "Flat plans cannot cut terrain above their ground");
    template.addProperty("terrain", "hillside");
    context.assertTrue(
        NativePlots.allowed(Blocks.STONE.getDefaultState(), template, 2, 3),
        "Hillside rear terrain is excavatable");
    context.assertFalse(
        NativePlots.allowed(Blocks.STONE.getDefaultState(), template, 2, 1),
        "Hillside entrance stays clear");
    template.addProperty("terrain", "basement");
    template.getAsJsonObject("entry").addProperty("y", 5);
    context.assertTrue(
        NativePlots.allowed(Blocks.STONE.getDefaultState(), template, 4, 0),
        "Basement cuts below its entry");
    context.assertFalse(
        NativePlots.allowed(Blocks.CHEST.getDefaultState(), template, 4, 0),
        "Inventories are not terrain");
    context.complete();
  }
}
