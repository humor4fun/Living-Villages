package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class RouteGameTests implements FabricGameTest {
  static JsonObject town(TestContext c, BlockPos at) {
    var t = new JsonObject();
    t.addProperty("id", UUID.randomUUID().toString());
    t.addProperty("name", "Route fixture");
    t.addProperty("x", at.getX());
    t.addProperty("y", at.getY());
    t.addProperty("z", at.getZ());
    t.addProperty("builder", "");
    t.addProperty("paused", true);
    t.addProperty("workersPaused", true);
    t.addProperty("bank", 0L);
    t.addProperty("age", 0L);
    t.addProperty("last", c.getWorld().getTime());
    t.addProperty("project", NativeCatalog.find("cottage", null).get("file").getAsString());
    t.add("credit", new JsonObject());
    t.add("completed", new JsonArray());
    t.add("residents", new JsonArray());
    SettlementState.get(c.getWorld()).towns.add(t);
    return t;
  }

  static WorkerEntity person(TestContext c, JsonObject town, BlockPos at, String role) {
    var a = VillageEntities.WORKER.create(c.getWorld());
    a.role(role);
    a.setPersistent();
    a.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    c.getWorld().spawnEntity(a);
    var r = new JsonObject();
    r.addProperty("uuid", a.getUuidAsString());
    r.addProperty("role", role);
    r.addProperty("manual", true);
    var bed = at.add(20 + town.getAsJsonArray("residents").size() * 2, 0, 0);
    c.getWorld()
        .setBlockState(
            bed,
            Blocks.WHITE_BED
                .getDefaultState()
                .with(BedBlock.PART, net.minecraft.block.enums.BedPart.FOOT)
                .with(BedBlock.FACING, Direction.SOUTH),
            Block.FORCE_STATE);
    c.getWorld()
        .setBlockState(
            bed.south(),
            Blocks.WHITE_BED
                .getDefaultState()
                .with(BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD)
                .with(BedBlock.FACING, Direction.SOUTH),
            Block.FORCE_STATE);
    r.addProperty("bed", bed.asLong());
    town.getAsJsonArray("residents").add(r);
    return a;
  }

  static void ground(TestContext c, BlockPos p, int radius) {
    var w = c.getWorld();
    for (int x = -radius; x <= radius; x++)
      for (int z = -radius; z <= radius; z++) {
        var q = p.add(x, 0, z);
        w.setBlockState(q.down(), Blocks.GRASS_BLOCK.getDefaultState(), Block.FORCE_STATE);
        for (int y = 0; y < 10; y++)
          w.setBlockState(q.up(y), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
      }
  }

  static JsonObject road(TestContext c, JsonObject town, WorkerEntity a, BlockPos at) {
    var r = WorkerRoutes.record(town.get("id").getAsString());
    r.addProperty("staff", a.getUuidAsString());
    r.addProperty("to", UUID.randomUUID().toString());
    r.addProperty("goal", at.east(40).asLong());
    r.addProperty("cursor", 0);
    r.addProperty("audit", 0);
    r.addProperty("level", 0);
    r.addProperty("ready", false);
    var pts = new JsonArray();
    pts.add(at.asLong());
    pts.add(at.east().asLong());
    r.add("points", pts);
    r.add("tiles", new JsonArray());
    WorkerRoutes.rows(c.getWorld(), "roads").add(r);
    return r;
  }

  static void fails(TestContext c, Runnable action, String reason) {
    try {
      action.run();
      throw new AssertionError("Expected waiting: " + reason);
    } catch (IllegalArgumentException ex) {
      c.assertTrue(ex.getMessage().contains(reason), ex.getMessage());
    }
  }

  static net.minecraft.nbt.NbtCompound savedActor(TestContext c, WorkerEntity actor) {
    var manager =
        ((com.humor4fun.livingvillages.mixin.RouteWorldEntityAccessor) c.getWorld())
            .livingVillages$routeEntityManager();
    var access =
        ((com.humor4fun.livingvillages.mixin.RouteEntityManagerAccessor) manager)
            .livingVillages$routeDataAccess();
    var storage =
        ((com.humor4fun.livingvillages.mixin.RouteEntityStorageAccessor) access)
            .livingVillages$routeEntityStorage();
    return storage
        .read(new ChunkPos(actor.getBlockPos()))
        .join()
        .orElseThrow()
        .getList("Entities", 10)
        .stream()
        .map(e -> (net.minecraft.nbt.NbtCompound) e)
        .filter(e -> e.containsUuid("UUID") && e.getUuid("UUID").equals(actor.getUuid()))
        .findFirst()
        .orElseThrow()
        .copy();
  }

  static net.minecraft.nbt.NbtCompound source(WorkerEntity actor) {
    var source = new net.minecraft.nbt.NbtCompound();
    source.putLong("pos", actor.getBlockPos().asLong());
    source.putUuid("store", actor.getUuid());
    source.putInt("slot", 0);
    source.putString("kind", "worker-pack");
    return source;
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void detachedWorkerReturnFaultsNeverExposeUnprovenPackRemainders(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 3);
    var town = town(c, p);
    for (String boundary :
        List.of("entity-write", "entity-sync", "entity-directory-force", "entity-read"))
      for (boolean after : new boolean[] {false, true}) {
        var actor = person(c, town, p, "road_builder");
        actor.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 4));
        try {
          var before = RoutePersistence.capture(SettlementState.get(w));
          var route =
              RouteJournal.prepare(RoutePersistence.disk(w), new JsonArray(), before, before);
          RoutePersistence.record(w, route);
          String id = route.get("id").getAsString();
          var journal = new CustodyJournal(RouteNativeCustody.path(w, id));
          var planned =
              RouteInventoryPlan.plan(w, actor, Map.of("cobblestone", 3), false, null, null, -1)
                  .getFirst();
          var payload = new net.minecraft.nbt.NbtCompound();
          payload.put("before", planned.before());
          payload.put("after", planned.after());
          var destination = source(actor);
          destination.putString("kind", "route-payment");
          var intent = NativeCustody.prepared(source(actor), destination, payload);
          var clean = new RouteNativeCustody.Adapter(w, id, journal, (name, atAfter) -> {});
          NativeCustody.begin(id, intent, journal::put, clean);
          NativeCustody.recover(id, journal.get(id), false, journal::put, clean);
          var failing =
              new RouteNativeCustody.Adapter(
                  w,
                  id,
                  journal,
                  (name, atAfter) -> {
                    if (name.equals(boundary) && atAfter == after)
                      throw new java.io.IOException("injected private return");
                  });
          try {
            NativeCustody.recover(id, journal.get(id), false, journal::put, failing);
            throw new AssertionError("Expected private return failure");
          } catch (java.io.IOException expected) {
            c.assertTrue(
                actor.pack().isEmpty(),
                "No unproven remainder is exposed to players after failed native return");
          }
          var bytes = savedActor(c, actor);
          actor.discard();
          var restored = VillageEntities.WORKER.create(w);
          restored.readNbt(bytes);
          c.assertTrue(
              w.spawnEntity(restored),
              "Fresh entity reconstructs actual before/after return receipt");
          var reopened = new CustodyJournal(RouteNativeCustody.path(w, id));
          var restarted = new RouteNativeCustody.Adapter(w, id, reopened, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(id, reopened.get(id), false, reopened::put, restarted);
          c.assertEquals(
              NativeInventories.count(restored.pack(), Items.COBBLESTONE),
              1,
              "One proven original remainder returns once");
          RoutePersistence.recover(w, route);
          RoutePersistence.recover(w, route);
          c.assertEquals(
              NativeInventories.count(restored.pack(), Items.COBBLESTONE),
              1,
              "Repeated route restart cannot mint another remainder");
        } catch (java.io.IOException ex) {
          throw new AssertionError(ex);
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void detachedDepotFaultsKeepOutputPrivateAndPreservePlayerEdits(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 4);
    var town = town(c, p);
    for (String boundary : List.of("write", "sync", "directory-force", "read"))
      for (boolean after : new boolean[] {false, true}) {
        var actor = person(c, town, p, "pioneer");
        var axe = new ItemStack(Items.IRON_AXE);
        axe.setDamage(9);
        axe.set(
            net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
            net.minecraft.text.Text.literal("Original detached kit"));
        actor.pack().setStack(0, axe.copy());
        var depot = p.west(3);
        w.setBlockState(depot, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        w.setBlockState(depot, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
        var output = NativeInventories.at(w, depot);
        try {
          var before = RoutePersistence.capture(SettlementState.get(w));
          var route =
              RouteJournal.prepare(RoutePersistence.disk(w), new JsonArray(), before, before);
          RoutePersistence.record(w, route);
          var id = route.get("id").getAsString();
          var journal = new CustodyJournal(RouteNativeCustody.path(w, id));
          var store = new RouteStoreCustody(w, id, (name, atAfter) -> {});
          var destination = store.address(NativeStoreCustody.slots(w, depot).getFirst());
          NativeStoreCustody.persist(w, depot);
          var plan =
              RouteInventoryPlan.plan(w, actor, Map.of(), false, output, depot, 0).getFirst();
          var payload = new net.minecraft.nbt.NbtCompound();
          payload.put("before", plan.before());
          payload.put("after", plan.after());
          payload.put("moving", axe.encode(w.getRegistryManager()));
          var clean = new RouteNativeCustody.Adapter(w, id, journal, (name, atAfter) -> {});
          NativeCustody.begin(
              id, NativeCustody.prepared(source(actor), destination, payload), journal::put, clean);
          NativeCustody.recover(id, journal.get(id), false, journal::put, clean);
          var failing =
              new RouteNativeCustody.Adapter(
                  w,
                  id,
                  journal,
                  (name, atAfter) -> {
                    if (name.equals(boundary) && atAfter == after)
                      throw new java.io.IOException("injected private depot");
                  });
          try {
            NativeCustody.recover(id, journal.get(id), false, journal::put, failing);
            throw new AssertionError("Expected depot failure");
          } catch (java.io.IOException expected) {
            c.assertTrue(
                output.isEmpty(),
                "Failed private native credit exposes no stack to players or hoppers");
          }
          var raw =
              (net.minecraft.world.storage.StorageIoWorker) w.getChunkManager().getChunkIoWorker();
          var bytes = raw.readChunkData(new ChunkPos(depot)).join().orElseThrow();
          var saved =
              bytes.getList("block_entities", 10).stream()
                  .map(e -> (net.minecraft.nbt.NbtCompound) e)
                  .filter(
                      e ->
                          e.getInt("x") == depot.getX()
                              && e.getInt("y") == depot.getY()
                              && e.getInt("z") == depot.getZ())
                  .findFirst()
                  .orElseThrow();
          var reconstructed =
              net.minecraft.block.entity.BlockEntity.createFromNbt(
                  depot, w.getBlockState(depot), saved.copy(), w.getRegistryManager());
          w.getWorldChunk(depot).addBlockEntity(reconstructed);
          ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) w.getWorldChunk(depot))
              .setAttached(
                  RouteStoreCustody.RECEIPTS,
                  bytes
                      .getCompound(
                          net.fabricmc.fabric.api.attachment.v1.AttachmentTarget.NBT_ATTACHMENT_KEY)
                      .getCompound(RouteStoreCustody.ID)
                      .copy());
          var restored = NativeInventories.at(w, depot);
          restored.setStack(
              1, new ItemStack(Items.EMERALD, 3)); // Public stores remain editable during recovery.
          var reopened = new CustodyJournal(RouteNativeCustody.path(w, id));
          var restarted = new RouteNativeCustody.Adapter(w, id, reopened, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(id, reopened.get(id), false, reopened::put, restarted);
          c.assertTrue(
              ItemStack.areEqual(axe, restored.getStack(0)),
              "Exact original kit arrives once after actual independent native reconstruction");
          c.assertEquals(
              NativeInventories.count(restored, Items.EMERALD),
              3,
              "Concurrent player store additions survive private admission");
          RoutePersistence.recover(w, route);
          RoutePersistence.recover(w, route);
          int copies = 0;
          for (int slot = 0; slot < restored.size(); slot++)
            if (ItemStack.areEqual(axe, restored.getStack(slot))) copies++;
          c.assertEquals(
              copies, 1, "One original native kit stack exists after repeated admission recovery");
        } catch (java.io.IOException ex) {
          throw new AssertionError(ex);
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeTerrainIoFaultsReplayOnlyFromActualSavedChunkReceipts(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    var town = town(c, p);
    for (String boundary : List.of("write", "sync", "directory-force", "read"))
      for (boolean after : new boolean[] {false, true}) {
        ground(c, p, 3);
        var actor = person(c, town, p, "road_builder");
        actor.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 3));
        var road = road(c, town, actor, p);
        try {
          NativeStoreCustody.persist(w, p); // Actual before-image saved independently of route WAL.
          var before = RoutePersistence.capture(SettlementState.get(w));
          road.addProperty("cursor", 1);
          var next = RoutePersistence.capture(SettlementState.get(w));
          RoutePersistence.restore(SettlementState.get(w), before);
          var edits = new JsonArray();
          edits.add(WorkerRoutes.edit(w, p.down(), Blocks.DIRT_PATH));
          var record =
              RouteJournal.prepare(
                  RoutePersistence.disk(w), edits, before, next, road.get("id").getAsString());
          RoutePersistence.record(w, record);
          var id = record.get("id").getAsString();
          var inventory =
              RouteInventoryPlan.plan(w, actor, Map.of("cobblestone", 3), true, null, null, -1);
          RouteJournal.commit(
              RoutePersistence.disk(w),
              record,
              () -> new RouteNativeCustody().commit(w, id, inventory));
          try {
            RoutePersistence.terrain(
                w,
                record,
                (name, atAfter) -> {
                  if (name.equals(boundary) && atAfter == after)
                    throw new java.io.IOException("injected terrain " + boundary);
                });
            throw new AssertionError("Expected terrain IO failure");
          } catch (IllegalArgumentException expected) {
            c.assertTrue(
                expected.getCause() instanceof java.io.IOException,
                "Actual terrain IO fault reached");
          }
          c.assertEquals(
              road.get("cursor").getAsInt(),
              0,
              "Failed terrain proof cannot advance cached route state");
          var raw = w.getChunkManager().getChunkIoWorker();
          c.assertTrue(
              raw instanceof net.minecraft.world.storage.StorageIoWorker,
              "Pinned native terrain worker");
          var saved =
              ((net.minecraft.world.storage.StorageIoWorker) raw)
                  .readChunkData(new ChunkPos(p))
                  .join()
                  .orElseThrow();
          var recreated =
              net.minecraft.world.ChunkSerializer.deserialize(
                  w,
                  w.getPointOfInterestStorage(),
                  new net.minecraft.world.storage.StorageKey(
                      "route-restart", w.getRegistryKey(), "chunk"),
                  new ChunkPos(p),
                  saved.copy());
          // Reconstruct ONLY this fixture's cell and receipt from the real file, with the
          // entity/WAL left independent.
          var live = w.getWorldChunk(p);
          RouteChunkReceipts.of(live).clear();
          RouteChunkReceipts.of(live).addAll(RouteChunkReceipts.of(recreated));
          RouteChunkReceipts.unproven(live).clear();
          if (RouteChunkReceipts.of(live).contains(id)) RouteChunkReceipts.unproven(live).add(id);
          w.setBlockState(p.down(), recreated.getBlockState(p.down()), Block.FORCE_STATE);
          RoutePersistence.recover(w, record);
          RoutePersistence.recover(w, record);
          c.assertEquals(
              road.get("cursor").getAsInt(),
              1,
              "Restart repairs missing terrain or adopts its co-saved receipt exactly once");
          c.assertEquals(
              NativeInventories.count(actor.pack(), Items.COBBLESTONE),
              0,
              "Independent terrain recovery never recharges native payment");
          c.assertTrue(
              w.getBlockState(p.down()).isOf(Blocks.DIRT_PATH),
              "Native terrain and route state converge");
        } catch (java.io.IOException ex) {
          throw new AssertionError(ex);
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeEntityIoFaultsReconstructIndependentPackAndWalStates(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 3);
    var town = town(c, p);
    for (String boundary :
        List.of("entity-write", "entity-sync", "entity-directory-force", "entity-read"))
      for (boolean after : new boolean[] {false, true}) {
        var actor = person(c, town, p, "road_builder");
        actor.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 4));
        var tool = new ItemStack(Items.IRON_SHOVEL);
        tool.setDamage(13);
        if (after)
          tool.set(
              net.minecraft.component.DataComponentTypes.UNBREAKABLE,
              new net.minecraft.component.type.UnbreakableComponent(true));
        var opaque = new net.minecraft.nbt.NbtCompound();
        opaque.putString("origin", "original route tool");
        tool.set(
            net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
            net.minecraft.component.type.NbtComponent.of(opaque));
        actor.pack().setStack(1, tool);
        try {
          RouteEntityIO.persist(
              w, actor, (name, atAfter) -> {}); // Real independently saved source BEFORE intent.
          var before = RoutePersistence.capture(SettlementState.get(w));
          var route =
              RouteJournal.prepare(RoutePersistence.disk(w), new JsonArray(), before, before);
          RoutePersistence.record(w, route);
          String id = route.get("id").getAsString();
          var source = new net.minecraft.nbt.NbtCompound();
          source.putLong("pos", p.asLong());
          source.putUuid("store", actor.getUuid());
          source.putInt("slot", 0);
          source.putString("kind", "worker-pack");
          var sink = source.copy();
          sink.putString("kind", "route-payment");
          var change =
              RouteInventoryPlan.plan(w, actor, Map.of("cobblestone", 3), true, null, null, -1)
                  .getFirst();
          var payload = new net.minecraft.nbt.NbtCompound();
          payload.put("before", change.before());
          payload.put("after", change.after());
          var journal = new CustodyJournal(RouteNativeCustody.path(w, id));
          var intent = NativeCustody.prepared(source, sink, payload);
          var adapter =
              new RouteNativeCustody.Adapter(
                  w,
                  id,
                  journal,
                  (name, atAfter) -> {
                    if (name.equals(boundary) && atAfter == after)
                      throw new java.io.IOException("injected " + boundary);
                  });
          NativeCustody.begin(id, intent, journal::put, adapter);
          try {
            NativeCustody.recover(id, journal.get(id), false, journal::put, adapter);
            throw new AssertionError("Expected IO failure");
          } catch (java.io.IOException expected) {
            c.assertTrue(
                expected.getMessage().contains("injected"), "Actual entity IO fault reached");
          }
          var manager =
              ((com.humor4fun.livingvillages.mixin.RouteWorldEntityAccessor) w)
                  .livingVillages$routeEntityManager();
          var access =
              ((com.humor4fun.livingvillages.mixin.RouteEntityManagerAccessor) manager)
                  .livingVillages$routeDataAccess();
          var storage =
              ((com.humor4fun.livingvillages.mixin.RouteEntityStorageAccessor) access)
                  .livingVillages$routeEntityStorage();
          var saved = storage.read(new ChunkPos(actor.getBlockPos())).join().orElseThrow();
          var uuid = actor.getUuid();
          var savedActor =
              saved.getList("Entities", 10).stream()
                  .map(e -> (net.minecraft.nbt.NbtCompound) e)
                  .filter(e -> e.containsUuid("UUID") && e.getUuid("UUID").equals(uuid))
                  .findFirst()
                  .orElseThrow();
          actor.discard();
          var reconstructed = VillageEntities.WORKER.create(w);
          reconstructed.readNbt(savedActor.copy());
          c.assertTrue(
              w.spawnEntity(reconstructed),
              "A fresh worker object reconstructs the actual entity-region file without another"
                  + " UUID");
          var restarted = new CustodyJournal(RouteNativeCustody.path(w, id));
          var clean = new RouteNativeCustody.Adapter(w, id, restarted, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(id, restarted.get(id), false, restarted::put, clean);
          boolean paid = restarted.get(id).getString("phase").equals("done");
          c.assertEquals(
              NativeInventories.count(reconstructed.pack(), Items.COBBLESTONE),
              paid ? 1 : 4,
              "Source payment follows the independent native receipt, never a second debit");
          var actualTool = reconstructed.pack().getStack(1);
          var expectedTool = tool.copy();
          expectedTool.setDamage(paid && !after ? 14 : 13);
          c.assertTrue(
              ItemStack.areEqual(actualTool, expectedTool),
              "Original opaque components and tool wear survive the same physical entity receipt");
          RoutePersistence.recover(w, route);
          RoutePersistence.recover(w, route);
          c.assertEquals(
              NativeInventories.count(reconstructed.pack(), Items.COBBLESTONE),
              paid ? 1 : 4,
              "Repeated route recovery cannot duplicate or replay payment");
        } catch (java.io.IOException ex) {
          throw new AssertionError(ex);
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void kitOutputAndWorkerPackReconstructFromSeparateActualNativeFiles(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 4);
    var town = town(c, p);
    var actor = person(c, town, p, "pioneer");
    var keepsake = new ItemStack(Items.IRON_AXE);
    keepsake.setDamage(21);
    keepsake.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Founder's original axe"));
    keepsake.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        2);
    actor.pack().setStack(0, keepsake.copy());
    var depot = p.west(3);
    w.setBlockState(depot, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    var output = NativeInventories.at(w, depot);
    var order = road(c, town, actor, p);
    WorkerRoutes.action(w, order, actor, Map.of(), new JsonArray(), () -> {}, output, depot, 0);
    try {
      var source = RouteEntityIO.persist(w, actor, (name, after) -> {});
      var newActor = VillageEntities.WORKER.create(w);
      newActor.readNbt(source.copy());
      c.assertTrue(
          newActor.pack().isEmpty(),
          "The actual independent entity region proves original kit removal");
      var chunk = NativeStoreCustody.persist(w, depot);
      var block =
          chunk.getList("block_entities", 10).stream()
              .map(e -> (net.minecraft.nbt.NbtCompound) e)
              .filter(
                  e ->
                      e.getInt("x") == depot.getX()
                          && e.getInt("y") == depot.getY()
                          && e.getInt("z") == depot.getZ())
              .findFirst()
              .orElseThrow();
      var recreated =
          net.minecraft.block.entity.BlockEntity.createFromNbt(
              depot, w.getBlockState(depot), block.copy(), w.getRegistryManager());
      c.assertTrue(
          recreated instanceof net.minecraft.inventory.Inventory,
          "Real independent chunk inventory reconstructs");
      var admitted = (net.minecraft.inventory.Inventory) recreated;
      c.assertTrue(
          ItemStack.areEqual(keepsake, admitted.getStack(0)),
          "Named enchanted damaged kit is byte-equivalent after independent container"
              + " reconstruction");
      // Taking or breaking the output after durable admission must not recreate the kit.
      output.clear();
      w.setBlockState(depot, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
      RoutePersistence.recover(w);
      RoutePersistence.recover(w);
      c.assertTrue(
          actor.pack().isEmpty() && w.getBlockState(depot).isAir(),
          "Completed output consumption/destruction cannot replay a delivery");
    } catch (java.io.IOException ex) {
      throw new AssertionError(ex);
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void terrainReceiptRoundTripsInsideTheActualNativeChunk(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 3);
    var t = town(c, p);
    var a = person(c, t, p, "road_builder");
    var r = road(c, t, a, p);
    a.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 3));
    WorkerRoutes.pave(w, a, r, p, 0, false);
    var chunk = w.getChunk(p);
    var bytes = net.minecraft.world.ChunkSerializer.serialize(w, chunk);
    var saved = bytes.getList("living_villages:route_receipts", 8);
    c.assertTrue(!saved.isEmpty(), "Actual native chunk NBT includes terrain payment receipts");
    var reconstructed =
        net.minecraft.world.ChunkSerializer.deserialize(
            w,
            w.getPointOfInterestStorage(),
            new net.minecraft.world.storage.StorageKey(
                "route-fixture", w.getRegistryKey(), "chunk"),
            chunk.getPos(),
            bytes.copy());
    c.assertEquals(
        RouteChunkReceipts.of(reconstructed),
        RouteChunkReceipts.of(chunk),
        "Receipt and terrain share the same reconstructable disk state");
    w.setBlockState(p.down(), Blocks.DIAMOND_BLOCK.getDefaultState(), Block.FORCE_STATE);
    try {
      for (var record : RoutePersistence.disk(w).read())
        if (RouteChunkReceipts.of(chunk).contains(record.get("id").getAsString()))
          RoutePersistence.terrain(w, record);
    } catch (java.io.IOException ex) {
      throw new AssertionError(ex);
    }
    c.assertTrue(
        w.getBlockState(p.down()).isOf(Blocks.DIAMOND_BLOCK),
        "A recorded edit cannot replay over subsequent player changes");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void explorerMakesOnlyANarrowLoadedNaturalTrail(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 5);
    var t = town(c, p);
    var a = person(c, t, p, "explorer");
    a.pack().setStack(0, new ItemStack(Items.IRON_SHOVEL));
    WorkerRoutes.explore(w, t, a);
    var trail =
        WorkerRoutes.rows(w, "trails").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(r -> r.get("staff").getAsString().equals(a.getUuidAsString()))
            .findFirst()
            .orElseThrow();
    c.assertEquals(trail.getAsJsonArray("points").size(), 2, "Exactly one bounded trail step");
    var next = BlockPos.fromLong(trail.getAsJsonArray("points").get(1).getAsLong());
    c.assertTrue(
        w.getBlockState(next.down()).isOf(Blocks.DIRT_PATH), "Trail converts natural soil");
    int paths = 0;
    for (int x = -1; x <= 1; x++)
      for (int z = -1; z <= 1; z++)
        if (w.getBlockState(p.add(x, -1, z)).isOf(Blocks.DIRT_PATH)) paths++;
    c.assertEquals(paths, 1, "Explorer never widens or bridges");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void suppliedRoadWidensAndKeepsPlayerChestAndNamedSupplies(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 5);
    var t = town(c, p);
    var a = person(c, t, p, "road_builder");
    var r = road(c, t, a, p);
    var named = new ItemStack(Items.COBBLESTONE, 3);
    named.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Keepsake"));
    a.pack().setStack(0, named);
    fails(c, () -> WorkerRoutes.pave(w, a, r, p, 0, false), "ordinary cobblestone");
    c.assertTrue(ItemStack.areEqual(named, a.pack().getStack(0)), "Named supplies not consumed");
    a.pack().setStack(1, new ItemStack(Items.COBBLESTONE, 3));
    w.setBlockState(p.north(), Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    fails(c, () -> WorkerRoutes.pave(w, a, r, p, 0, false), "preserved");
    c.assertEquals(
        NativeInventories.count(a.pack(), Items.COBBLESTONE), 3, "Obstruction spends nothing");
    w.setBlockState(p.north(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    WorkerRoutes.pave(w, a, r, p, 0, false);
    for (var q : List.of(p, p.north(), p.south()))
      c.assertTrue(w.getBlockState(q.down()).isOf(Blocks.DIRT_PATH), "Three-wide supplied road");
    c.assertEquals(
        NativeInventories.count(a.pack(), Items.COBBLESTONE), 0, "Real road supply debit");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void roadUpgradesRepairAirAndPauseAtInterference(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 4);
    var town = town(c, p);
    var a = person(c, town, p, "road_builder");
    var r = road(c, town, a, p);
    a.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 12));
    WorkerRoutes.pave(w, a, r, p, 0, false);
    r.addProperty("ready", true);
    WorkerRoutes.upgrade(w, town, r.get("id").getAsString(), 1);
    WorkerRoutes.pave(w, a, r, p, 0, true);
    c.assertTrue(
        w.getBlockState(p.down()).isOf(Blocks.COBBLESTONE),
        "Real upgrade order changes the surface");
    w.setBlockState(p.north().down(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    // Air left by a broken road is recoverable, while changed player construction is not.
    r.addProperty("audit", 0);
    WorkerRoutes.audit(w, a, r);
    w.setBlockState(p.south().down(), Blocks.DIAMOND_BLOCK.getDefaultState(), Block.FORCE_STATE);
    fails(c, () -> WorkerRoutes.pave(w, a, r, p, 0, true), "preserved");
    c.assertTrue(
        w.getBlockState(p.south().down()).isOf(Blocks.DIAMOND_BLOCK),
        "Player repair interference remains intact");
    var distant = new BlockPos(29000000, 80, 29000000);
    c.assertTrue(!w.isChunkLoaded(distant), "Unloaded fixture is not ticketed");
    fails(c, () -> WorkerRoutes.loaded(w, distant), "unloaded");
    c.assertTrue(!w.isChunkLoaded(distant), "Checking a route never forces chunks");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void aDeadOrMissingTeammatePausesWithSurvivingKit(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 2);
    var town = town(c, p);
    var leader = person(c, town, p, "pioneer");
    var member = person(c, town, p, "farmer");
    leader.pack().setStack(0, new ItemStack(Items.IRON_AXE));
    var team = WorkerRoutes.record(town.get("id").getAsString());
    team.addProperty("leader", leader.getUuidAsString());
    var members = new JsonArray();
    members.add(member.getUuidAsString());
    team.add("members", members);
    member.kill();
    fails(c, () -> WorkerRoutes.team(w, town, leader, team), "dead, missing or unloaded");
    c.assertEquals(
        NativeInventories.count(leader.pack(), Items.IRON_AXE),
        1,
        "Surviving original equipment is retained");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void uncertainNativeHandoffSurvivesReloadWithoutReplay(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 3);
    var t = town(c, p);
    var a = person(c, t, p, "road_builder");
    var r = road(c, t, a, p);
    a.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 9));
    r.add("prepared", new JsonObject());
    var state = SettlementState.get(w);
    var loaded =
        SettlementState.read(
            state.writeNbt(new net.minecraft.nbt.NbtCompound(), w.getRegistryManager()),
            w.getRegistryManager());
    var restored =
        WorkerRoutes.find(loaded.routes.getAsJsonArray("roads"), r.get("id").getAsString());
    fails(
        c,
        () ->
            WorkerRoutes.action(
                w, restored, a, Map.of("cobblestone", 3), new JsonArray(), () -> {}),
        "will not replay");
    c.assertEquals(
        NativeInventories.count(a.pack(), Items.COBBLESTONE), 9, "Uncertain debit cannot replay");
    c.assertTrue(
        w.getBlockState(p.down()).isOf(Blocks.GRASS_BLOCK), "Uncertain edit cannot replay");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void guardedBridgeUsesRealSuppliesAndSteppedApproaches(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 5);
    var t = town(c, p);
    var a = person(c, t, p, "road_builder");
    var r = road(c, t, a, p);
    r.getAsJsonArray("points").remove(1);
    var b = new JsonObject();
    b.addProperty("from", p.asLong());
    b.addProperty("dx", 1);
    b.addProperty("dz", 0);
    b.addProperty("length", 8);
    b.addProperty("toY", p.getY());
    b.addProperty("built", 0);
    b.addProperty("verify", 9);
    r.add("bridge", b);
    a.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 16));
    a.pack().setStack(1, new ItemStack(Items.OAK_LOG, 4));
    WorkerRoutes.bridge(w, a, r);
    WorkerRoutes.bridge(w, a, r);
    c.assertTrue(w.getBlockState(p.north(2)).isOf(Blocks.COBBLESTONE), "Guarded abutment");
    c.assertTrue(
        w.getBlockState(p.east().up().north(2).up()).isOf(Blocks.OAK_FENCE),
        "Continuous raised edge guard");
    c.assertTrue(w.getBlockState(p.east()).isOf(Blocks.COBBLESTONE), "Approach rises one block");
    c.assertEquals(
        NativeInventories.count(a.pack(), Items.COBBLESTONE), 0, "Two real bridge supply debits");
    c.assertEquals(NativeInventories.count(a.pack(), Items.OAK_LOG), 0, "Bridge timber consumed");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void pioneerTransfersExistingWorkersAndKitExactlyOnce(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c, p, 5);
    var source = town(c, p.west(200));
    var leader = person(c, source, p, "pioneer");
    for (String role : List.of("farmer", "lumberjack", "miner", "arborist"))
      person(c, source, p, role);
    for (var e : RouteRules.KIT.entrySet()) {
      int n = e.getValue();
      while (n > 0) {
        int batch = Math.min(n, WorkerRoutes.item(e.getKey()).getMaxCount());
        NativeInventories.add(
            leader.pack(), List.of(new ItemStack(WorkerRoutes.item(e.getKey()), batch)));
        n -= batch;
      }
    }
    var trail = WorkerRoutes.record(source.get("id").getAsString());
    trail.addProperty("staff", UUID.randomUUID().toString());
    trail.addProperty("complete", true);
    trail.addProperty("goal", p.asLong());
    var pts = new JsonArray();
    pts.add(p.asLong());
    trail.add("points", pts);
    WorkerRoutes.rows(w, "trails").add(trail);
    var site = WorkerRoutes.record(source.get("id").getAsString());
    site.addProperty("at", p.asLong());
    site.addProperty("index", 0);
    site.addProperty("trail", trail.get("id").getAsString());
    site.addProperty("marked", true);
    site.addProperty("marker", p.east(2).asLong());
    w.setBlockState(p.east(2), Blocks.OAK_SIGN.getDefaultState(), Block.FORCE_STATE);
    WorkerRoutes.rows(w, "sites").add(site);
    int people = source.getAsJsonArray("residents").size();
    WorkerRoutes.send(w, source, leader, site.get("id").getAsString());
    var team =
        WorkerRoutes.rows(w, "teams").asList().stream()
            .map(JsonElement::getAsJsonObject)
            .filter(r -> r.get("leader").getAsString().equals(leader.getUuidAsString()))
            .findFirst()
            .orElseThrow();
    WorkerRoutes.team(w, source, leader, team);
    WorkerRoutes.team(w, source, leader, team);
    WorkerRoutes.team(w, source, leader, team);
    var camp = WorkerRoutes.find(SettlementState.get(w).towns, team.get("id").getAsString());
    c.assertTrue(camp != null, "Camp is founded from a stable token");
    var durableCampSnapshot = new SettlementState();
    durableCampSnapshot.towns.add(source.deepCopy());
    durableCampSnapshot.towns.add(camp.deepCopy());
    durableCampSnapshot.routes = SettlementState.get(w).routes.deepCopy();
    durableCampSnapshot.routeReceipts = SettlementState.get(w).routeReceipts.deepCopy();
    var reconstructed =
        SettlementState.read(
            durableCampSnapshot.writeNbt(
                new net.minecraft.nbt.NbtCompound(), w.getRegistryManager()),
            w.getRegistryManager());
    var reloadedCamp = WorkerRoutes.find(reconstructed.towns, camp.get("id").getAsString());
    c.assertEquals(reloadedCamp, camp, "Actual founded camp survives native save/reconstruct/read");
    SettlementPopulation.validate(reloadedCamp);
    for (var e : reloadedCamp.getAsJsonArray("residents")) {
      var r = e.getAsJsonObject();
      c.assertTrue(
          r.has("migration") && !r.has("bed"),
          "Migrants have explicit unhoused provenance, no invented home reservation");
      c.assertEquals(
          r.getAsJsonObject("migration").get("team"),
          camp.get("foundingToken"),
          "Team identity survives reload");
    }

    c.assertEquals(source.getAsJsonArray("residents").size(), 0, "Existing residents leave source");
    c.assertEquals(
        camp.getAsJsonArray("residents").size(), people, "Real UUIDs transfer without spawning");
    for (int i = 0; i < 24 && WorkerRoutes.reserved(w, leader.getUuidAsString()); i++)
      WorkerRoutes.team(w, camp, leader, team);
    c.assertTrue(
        !WorkerRoutes.reserved(w, leader.getUuidAsString()), "Completed team releases reservation");
    var depot = NativeInventories.at(w, p.west(3));
    c.assertEquals(
        NativeInventories.count(depot, Items.WATER_BUCKET), 2, "Real equipment deposited");
    c.assertEquals(
        NativeInventories.count(depot, Items.BREAD), 16, "Remaining real food deposited");
    c.assertEquals(
        camp.getAsJsonObject("credit").get("minecraft:cobblestone").getAsInt(),
        128,
        "Founding stock funded once");
    fails(c, () -> WorkerRoutes.send(w, source, leader, site.get("id").getAsString()), "pioneer");
    c.assertEquals(
        SettlementState.get(w).towns.asList().stream()
            .filter(e -> e.getAsJsonObject().get("id").equals(camp.get("id")))
            .count(),
        1L,
        "No duplicate camp");
    c.complete();
  }
}
