package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class FactionGameTests implements FabricGameTest {
  private JsonObject camp(TestContext context) {
    var w = context.getWorld();
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var t = new JsonObject();
    for (int x=-10; x<=10; x++) for (int z=-10; z<=10; z++) {
      w.setBlockState(at.add(x,-1,z), Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
      w.setBlockState(at.add(x,0,z), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
      w.setBlockState(at.add(x,1,z), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    }
    t.addProperty("id", UUID.randomUUID().toString());
    t.addProperty("faction", "pillager");
    t.addProperty("name", "Native hostile fixture");
    t.addProperty("defeated", false);
    t.addProperty("x", at.getX());
    t.addProperty("y", at.getY());
    t.addProperty("z", at.getZ());
    t.addProperty("builder", "");
    t.addProperty("paused", false);
    t.addProperty("age", 0L);
    t.addProperty("project", NativeCatalog.find("cottage", "parlor").get("file").getAsString());
    for (String key : List.of("residents", "completed", "founders", "stores"))
      t.add(key, new JsonArray());
    t.add("credit", new JsonObject());
    SettlementState.get(w).towns.add(t);
    return t;
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void patrolsDoNotFoundButOutpostClusterCreatesOnePersistentForeman(TestContext c) {
    var w = c.getWorld();
    var at = c.getAbsolutePos(new BlockPos(1, 2, 1));
    for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)w.setBlockState(at.add(x,-1,z),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
    var existing = SettlementState.get(w).towns.deepCopy();
    SettlementState.get(w).towns = new JsonArray();
    var actors = new ArrayList<PillagerEntity>();
    for (int i = 0; i < 3; i++) {
      var p = EntityType.PILLAGER.create(w);
      p.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
      w.spawnEntity(p);
      actors.add(p);
    }
    c.assertTrue(NativeFactions.discover(w, at) == null, "A patrol cannot found a town");
    for (int x = -4; x <= 4; x += 4)
      for (int z = -4; z <= 4; z += 4)
        for (int y : new int[] {1, 9})
          w.setBlockState(
              at.add(x, y, z), Blocks.DARK_OAK_PLANKS.getDefaultState(), Block.FORCE_STATE);
    var t = NativeFactions.discover(w, at);
    c.assertTrue(t != null && NativeFactions.hostile(t), "Real outpost cluster discovered");
    String id = t.get("builder").getAsString();
    var foreman = (WorkerEntity) w.getEntity(UUID.fromString(id));
    c.assertTrue(
        foreman != null && foreman.hostile() && foreman.role().equals("builder"),
        "Real native hostile foreman");
    c.assertTrue(
        !actors.get(0).canTarget(foreman) && actors.get(0).isTeammate(foreman),
        "Native pillagers recognize managed allies");
    c.assertTrue(
        NativeFactions.discover(w, at) == null, "Repeated discovery cannot duplicate founders");
    var loaded =
        SettlementState.read(
            SettlementState.get(w).writeNbt(new NbtCompound(), w.getRegistryManager()),
            w.getRegistryManager());
    var copy = loaded.towns.get(0).getAsJsonObject();
    c.assertEquals(copy.get("builder").getAsString(), id, "Restart retains exact foreman UUID");
    // A missing entity lookup is not evidence of death.
    foreman.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
    c.assertTrue(
        SettlementRuntime.builder(w, copy) == null && !NativeFactions.defeated(copy),
        "Unload neither replaces nor defeats foreman");
    c.assertEquals(
        copy.getAsJsonArray("founders").size(), 3, "Founders remain saved through unload");
    for (var p : actors) p.discard();
    SettlementState.get(w).towns = existing;
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void paidHostileConstructionNeedsForemanToolAndKeepsStyledCompletion(TestContext c) {
    var w = c.getWorld();
    var t = camp(c);
    var at = SettlementRuntime.pos(t);
    var foreman = (WorkerEntity) SettlementRuntime.builder(w, t);
    var template =
        JsonParser.parseString(
                """
                {"width":2,"depth":3,"height":2,"entry":{"x":0,"y":1,"z":0},
                 "beds":[{"x":0,"y":1,"z":1}],"workplaces":[],"containers":[],
                 "sourcePalette":{"theme":"pillager_v1"},
                 "palette":["minecraft:gray_wool","living_villages:pillager_standard",
                  "minecraft:gray_bed[facing=south,occupied=false,part=foot]",
                  "minecraft:gray_bed[facing=south,occupied=false,part=head]"],
                 "blocks":[[0,0,0,0],[1,0,0,1],[0,0,1,0],[0,0,2,0],[0,1,1,2],[0,1,2,3]]}
                """)
            .getAsJsonObject();
    template.addProperty("nativeSnapshot", 1);
    var job = new JsonObject();
    job.addProperty("phase", "building");
    job.addProperty("cursor", 0);
    job.addProperty("x", at.getX());
    job.addProperty("y", at.getY());
    job.addProperty("z", at.getZ());
    job.add("project", NativeCatalog.find("cottage", "parlor").deepCopy());
    job.add("template", template);
    job.add("palette", new JsonObject());
    job.add("before", JsonParser.parseString("[0,0,0,0,0,0]"));
    job.add("beforePalette", JsonParser.parseString("[\"minecraft:air\"]"));
    t.add("job", job);
    w.setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(at.east(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    for (int z = 1; z <= 2; z++)
      for (int y = 0; y <= 1; y++)
        w.setBlockState(at.add(0, y, z), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    SettlementRuntime.build(w, t);
    c.assertEquals(job.get("cursor").getAsInt(), 0, "No free construction without an intact tool");
    foreman.pack().setStack(0, new ItemStack(Items.IRON_AXE));
    SettlementRuntime.build(w, t);
    SettlementRuntime.build(w, t);
    SettlementRuntime.build(w, t);
    c.assertTrue(w.getBlockState(at).isOf(Blocks.GRAY_WOOL), "Actual styled wool placed");
    c.assertEquals(
        net.minecraft.registry.Registries.BLOCK
            .getId(w.getBlockState(at.east()).getBlock())
            .toString(),
        "living_villages:pillager_standard",
        "Actual decorative standard placed");
    c.assertTrue(
        !t.has("job") && t.getAsJsonArray("completed").size() == 1,
        "Paid journal finishes one building");
    c.assertEquals(
        t.getAsJsonArray("completed")
            .get(0)
            .getAsJsonObject()
            .getAsJsonObject("sourcePalette")
            .get("theme")
            .getAsString(),
        "pillager_v1",
        "Completion pins appearance");
    c.assertTrue(foreman.pack().getStack(0).getDamage() > 0, "Real construction tool wears");
    SettlementPopulation.recruit(w, t, w.getTime() + 400);
    c.assertEquals(
        t.getAsJsonArray("residents").size(),
        1,
        "Intact constructed bed recruits a native resident");
    var member =
        (WorkerEntity)
            w.getEntity(
                UUID.fromString(
                    t.getAsJsonArray("residents")
                        .get(0)
                        .getAsJsonObject()
                        .get("uuid")
                        .getAsString()));
    c.assertTrue(
        member.hostile() && member.settlement().equals(t.get("id").getAsString()),
        "Recruit saves hostile membership");
    member.discard();
    var player = c.createMockCreativeServerPlayerInWorld();
    boolean rejected = false;
    try {
      SettlementRuntime.deliver(player, t);
    } catch (IllegalArgumentException ex) {
      rejected = ex.getMessage().contains("read-only");
    }
    c.assertTrue(rejected, "Direct hostile funding command rejected");
    SettlementState.get(w).towns.remove(t);
    foreman.discard();
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void deathOnlyDefeatAndNativeMembershipPackSurviveReload(TestContext c) {
    var w = c.getWorld();
    var t = camp(c);
    var foreman = (WorkerEntity) SettlementRuntime.builder(w, t);
    String founder = UUID.randomUUID().toString();
    t.getAsJsonArray("founders").add(founder);
    ItemStack keepsake = new ItemStack(Items.DIAMOND_AXE);
    keepsake.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Founder's axe"));
    foreman.pack().setStack(0, keepsake);
    NbtCompound nbt = new NbtCompound();
    foreman.writeCustomDataToNbt(nbt);
    var restored = VillageEntities.PILLAGER_BUILDER.create(w);
    restored.readCustomDataFromNbt(nbt);
    c.assertTrue(
        restored.hostile()
            && restored.settlement().equals(t.get("id").getAsString())
            && ItemStack.areEqual(keepsake, restored.pack().getStack(0)),
        "Native membership and item components survive reload");
    NativeFactions.death(w, foreman.getUuidAsString());
    c.assertTrue(!NativeFactions.defeated(t), "Remaining founder prevents premature defeat");
    NativeFactions.death(w, founder);
    c.assertTrue(!NativeFactions.defeated(t), "Surviving spawn site still prevents defeat");
    for (var e : NativeHostileSites.sites(t)) {
      var site = net.minecraft.util.math.BlockPos.fromLong(e.getAsJsonObject().get("pos").getAsLong());
      w.setBlockState(site, Blocks.AIR.getDefaultState());
      NativeHostileSites.broken(w, site, null);
    }
    c.assertTrue(NativeFactions.defeated(t), "Final death plus every destroyed site defeats camp");
    c.assertTrue(
        SettlementRuntime.builder(w, t) == null, "Defeated camp cannot spawn a replacement");
    SettlementState.get(w).towns.remove(t);
    foreman.discard();
    restored.discard();
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeCargoKeepsComponentsAndInterruptedHandoffNeverReplays(TestContext c) {
    var w = c.getWorld();
    var t = camp(c);
    var worker = (WorkerEntity) SettlementRuntime.builder(w, t);
    var at = SettlementRuntime.pos(t);
    var sourceAt = at.west();
    var outputAt = at.add(3, 0, 0);
    w.setBlockState(sourceAt, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(outputAt, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    var from = NativeInventories.at(w, sourceAt);
    var to = NativeInventories.at(w, outputAt);
    var cargo = new ItemStack(Items.IRON_AXE);
    cargo.setDamage(7);
    cargo.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Cargo identity"));
    cargo.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        3);
    var extension = new NbtCompound();
    extension.putString("modded:data", "Full native components survive");
    cargo.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
        net.minecraft.component.type.NbtComponent.of(extension));
    from.setStack(0, cargo.copy());
    c.assertTrue(
        NativeTransport.handoff(w, worker, from, sourceAt, worker.pack(), null, 0, true),
        "Checked native extraction into physical pack");
    c.assertTrue(
        from.isEmpty() && ItemStack.areEqual(cargo, worker.pack().getStack(0)) && to.isEmpty(),
        "Named/damaged/enchanted cargo stays physically carried before arrival");
    c.assertTrue(
        worker.work.getBoolean("cargoLoaded") && !worker.custodyReceipts.getKeys().isEmpty(),
        "Entity receipt co-serializes pack and travel state");
    c.assertTrue(
        NativeTransport.handoff(w, worker, worker.pack(), null, to, outputAt, 0, false),
        "Checked native unload after travel");
    c.assertTrue(
        worker.pack().isEmpty() && ItemStack.areEqual(cargo, to.getStack(0)),
        "Exact native metadata unloaded once");
    worker.work.putBoolean("handoffUncertain", true);
    from.setStack(0, cargo.copy());
    boolean paused = false;
    try {
      NativeTransport.handoff(w, worker, from, sourceAt, worker.pack(), null, 0, false);
    } catch (IllegalArgumentException ex) {
      paused = true;
    }
    c.assertTrue(
        paused
            && ItemStack.areEqual(cargo, from.getStack(0))
            && ItemStack.areEqual(cargo, to.getStack(0)),
        "Legacy ambiguous records are retained without replay");
    SettlementState.get(w).towns.remove(t);
    worker.discard();
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void factionRoadConsumesSuppliesAndGuardedNativeConvoyDeliversActualCargo(TestContext c) {
    var w = c.getWorld();
    var town = camp(c);
    var at = SettlementRuntime.pos(town);
    var target = camp(c);
    target.addProperty("x", at.getX() + 24);
    var enemy = camp(c);
    enemy.addProperty("faction", "friendly");
    enemy.remove("defeated");
    enemy.addProperty("x", at.getX() + 12);
    c.assertTrue(
        NativeTransport.destination(w, town) == target,
        "Roads select same faction even with nearer enemy");
    var worker = VillageEntities.PILLAGER_RESIDENT.create(w);
    worker.membership(town);
    worker.role("road_builder");
    worker.refreshPositionAndAngles(at.getX() + 1, at.getY(), at.getZ(), 0, 0);
    w.spawnEntity(worker);
    for (int x = 0; x < 25; x++) {
      w.setBlockState(at.add(x, -1, 0), Blocks.DIRT.getDefaultState(), Block.FORCE_STATE);
      w.setBlockState(at.add(x, 0, 0), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
      w.setBlockState(at.add(x, 1, 0), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    }
    NativeTransport.road(w, town, target, worker);
    c.assertTrue(
        w.getBlockState(at.east().down()).isOf(Blocks.DIRT),
        "No free road without supplies and tool");
    worker.pack().setStack(0, new ItemStack(Items.IRON_SHOVEL));
    worker.pack().setStack(1, new ItemStack(Items.COBBLESTONE, 3));
    NativeTransport.road(w, town, target, worker);
    c.assertTrue(
        w.getBlockState(at.east().down()).isOf(Blocks.COBBLESTONE), "Real road tile placed");
    c.assertEquals(worker.pack().getStack(1).getCount(), 2, "Road consumes actual masonry");
    c.assertTrue(worker.pack().getStack(0).getDamage() > 0, "Road tool wears");
    // Short, complete native route fixture exercises real storage and carried cargo.
    target.addProperty("x", at.getX() + 4);
    var route = town.getAsJsonObject("route");
    route.addProperty("ready", true);
    var stores = town.getAsJsonArray("stores");
    stores.add(at.west().asLong());
    target.getAsJsonArray("stores").add(at.add(4, 0, 0).asLong());
    w.setBlockState(at.west(), Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(at.add(4, 0, 0), Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    var source = NativeInventories.at(w, at.west());
    var output = NativeInventories.at(w, at.add(4, 0, 0));
    source.setStack(0, new ItemStack(Items.BREAD, 9));
    worker.role("trader");
    worker.pack().clear();
    worker.work.putString("routeTarget", target.get("id").getAsString());
    NativeTransport.convoy(w, town, target, worker);
    c.assertEquals(source.getStack(0).getCount(), 9, "No convoy without a supplied guard");
    var guard = VillageEntities.PILLAGER_RESIDENT.create(w);
    guard.membership(town);
    guard.role("caravan_guard");
    guard.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    guard.pack().setStack(0, new ItemStack(Items.IRON_SWORD));
    w.spawnEntity(guard);
    var r = new JsonObject();
    r.addProperty("uuid", guard.getUuidAsString());
    r.addProperty("bed", at.asLong());
    town.getAsJsonArray("residents").add(r);
    NativeTransport.convoy(w, town, target, worker);
    c.assertTrue(
        source.isEmpty() && worker.pack().getStack(0).getCount() == 9,
        "Real cargo leaves source and enters saved trader pack");
    NativeTransport.convoy(w, town, target, worker); // visit saved route tile
    worker.refreshPositionAndAngles(at.getX() + 4, at.getY(), at.getZ(), 0, 0);
    NativeTransport.convoy(w, town, target, worker);
    NativeTransport.convoy(w, town, target, worker);
    c.assertTrue(
        worker.pack().isEmpty()
            && output.getStack(0).isOf(Items.BREAD)
            && output.getStack(0).getCount() == 9,
        "Guarded same-faction cargo delivered once");
    target.addProperty("defeated", true);
    c.assertTrue(!NativeFactions.compatible(town, target), "Defeat disables new route/convoy work");
    SettlementState.get(w).towns.remove(town);
    SettlementState.get(w).towns.remove(target);
    SettlementState.get(w).towns.remove(enemy);
    worker.discard();
    guard.discard();
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void hostileFundingConsumesRealOrdinaryPackSuppliesOnly(TestContext c) {
    var w = c.getWorld();
    var town = camp(c);
    var foreman = (WorkerEntity) SettlementRuntime.builder(w, town);
    NativeFactions.fund(w, town);
    c.assertEquals(
        SettlementRuntime.credit(town, "minecraft:oak_log"), 0, "No ambient hostile supplies");
    foreman.pack().setStack(0, new ItemStack(Items.OAK_LOG, 3));
    var keepsake = new ItemStack(Items.OAK_LOG, 4);
    keepsake.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Preserved stock"));
    foreman.pack().setStack(1, keepsake);
    NativeFactions.fund(w, town);
    c.assertEquals(
        SettlementRuntime.credit(town, "minecraft:oak_log"),
        3,
        "Only real ordinary logs fund construction");
    c.assertTrue(
        foreman.pack().getStack(0).isEmpty()
            && ItemStack.areEqual(keepsake, foreman.pack().getStack(1)),
        "Supply debit preserves named native items");
    NativeFactions.fund(w, town);
    c.assertEquals(
        SettlementRuntime.credit(town, "minecraft:oak_log"),
        3,
        "No replay and no free additional credit");
    SettlementState.get(w).towns.remove(town);
    foreman.discard();
    c.complete();
  }
}
