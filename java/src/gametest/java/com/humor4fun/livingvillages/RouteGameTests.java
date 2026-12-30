package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class RouteGameTests implements FabricGameTest {
  private static final class FixtureScope {
    final Set<String> towns = new HashSet<>();
    final Set<UUID> entities = new HashSet<>();
  }
  private static final ThreadLocal<FixtureScope> FIXTURE = new ThreadLocal<>();

  /** Synchronous scenarios clean up explicit ownership, never a whole global registry. */
  @Override
  public void invokeTestMethod(TestContext c, java.lang.reflect.Method method) {
    var w = c.getWorld();
    var state = SettlementState.get(w);
    var scope = new FixtureScope();
    FIXTURE.set(scope);
    try {
      FabricGameTest.super.invokeTestMethod(c, method);
    } catch (RuntimeException | Error failure) {
      var owned = new JsonArray();
      for (var e : state.towns)
        if (scope.towns.contains(e.getAsJsonObject().get("id").getAsString())) owned.add(e);
      LivingVillages.LOGGER.error("Route test {} failed before cleanup; owned towns={}",
          method.getName(), owned, failure);
      throw failure;
    } finally {
      try {
        for (var e : new ArrayList<>(state.towns.asList()))
          if (scope.towns.contains(e.getAsJsonObject().get("id").getAsString())) {
            NativeBlueprints.unload(e.getAsJsonObject());
            state.towns.remove(e);
          }
        for (String key : List.of("trails", "sites", "roads", "teams")) {
          var rows = WorkerRoutes.rows(w, key);
          for (var e : new ArrayList<>(rows.asList()))
            if (scope.towns.contains(e.getAsJsonObject().get("from").getAsString())) rows.remove(e);
        }
        for (var id : scope.entities) {
          var entity = w.getEntity(id);
          if (entity != null) entity.discard();
        }
        // Retain checked WALs, native files and receipts. Unrelated towns/entities, including
        // preexisting unloaded ones that arrived during the case, are never removed.
        state.markDirty();
      } finally {
        FIXTURE.remove();
      }
    }
  }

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
    FIXTURE.get().towns.add(t.get("id").getAsString());
    SettlementState.get(c.getWorld()).towns.add(t);
    return t;
  }

  static WorkerEntity person(TestContext c, JsonObject town, BlockPos at, String role) {
    var a = VillageEntities.WORKER.create(c.getWorld());
    a.role(role);
    a.membership(town);
    a.setPersistent();
    a.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    FIXTURE.get().entities.add(a.getUuid());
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
    c.assertTrue(WorkerRoutes.ownsDuty(c.getWorld(), town, a),
        "Explicit route work takes precedence over automatic faction dry-road duties");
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
  public void detachedTerrainUsesNativePalettesSignsContainersAndFencePhysics(TestContext c) {
    var w = c.getWorld();
    var anchor = c.getAbsolutePos(new BlockPos(3, 3, 3));
    var p = new BlockPos((anchor.getX() & ~15) + 8, anchor.getY(), (anchor.getZ() & ~15) + 8);
    ground(c, p, 4);
    var existing = p.west(2);
    w.setBlockState(existing, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
    var oldStore = NativeInventories.at(w, existing);
    var keepsake = new ItemStack(Items.DIAMOND_AXE);
    keepsake.setDamage(19);
    keepsake.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Existing player equipment"));
    oldStore.setStack(0, keepsake.copy());
    var edits = new JsonArray();
    edits.add(WorkerRoutes.edit(w, p, Blocks.OAK_FENCE));
    edits.add(WorkerRoutes.edit(w, p.east(), Blocks.COBBLESTONE));
    var marker = WorkerRoutes.edit(w, p.south(2), Blocks.OAK_SIGN);
    var lines = new JsonArray();
    lines.add("Surveyed route");
    lines.add("Native after-image");
    marker.add("lines", lines);
    edits.add(marker);
    edits.add(WorkerRoutes.edit(w, p.north(2), Blocks.CHEST));
    var id = UUID.randomUUID().toString();
    var planned = RouteTerrainAdmission.states(w, edits);
    var prepared =
        RouteTerrainAdmission.prepare(
            w,
            w.getWorldChunk(p),
            edits.asList().stream().map(JsonElement::getAsJsonObject).toList(),
            planned,
            id);
    c.assertTrue(
        w.getBlockState(p).isAir() && w.getBlockEntity(p.south(2)) == null,
        "Private native section/BE construction publishes no block or callback");
    c.assertTrue(
        !RouteChunkReceipts.of(w.getWorldChunk(p)).contains(id),
        "No private receipt leaks to the live chunk");
    c.assertTrue(
        planned.get(p).get(FenceBlock.EAST),
        "Native fence connection uses the detached neighboring support");
    c.assertTrue(
        prepared.snapshot().getList("block_entities", 10).size() >= 3,
        "Native existing and planned block entities are encoded together");
    try {
      RouteTerrainAdmission.admit(w, prepared, id, (name, after) -> {});
    } catch (java.io.IOException ex) {
      throw new AssertionError(ex);
    }
    c.assertTrue(
        w.getBlockState(p).get(FenceBlock.EAST),
        "Published fencing keeps native connected collision geometry");
    var sign = (net.minecraft.block.entity.SignBlockEntity) w.getBlockEntity(p.south(2));
    c.assertEquals(
        sign.getFrontText().getMessage(0, false).getString(),
        "Surveyed route",
        "Actual native sign text survives private admission");
    c.assertTrue(sign.isWaxed(), "Native survey sign remains waxed");
    c.assertTrue(
        NativeInventories.at(w, p.north(2)) != null, "Admitted depot is a usable native container");
    c.assertTrue(
        ItemStack.areEqual(keepsake, oldStore.getStack(0)),
        "Existing player storage/components remain accessible and intact");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
  public void terrainAdmissionFaultsCannotMintBlocksThroughAnIndependentThirdRecipient(
      TestContext c) {
    var w = c.getWorld();
    var anchor = c.getAbsolutePos(new BlockPos(3, 3, 3));
    var p = new BlockPos((anchor.getX() & ~15) + 8, anchor.getY(), (anchor.getZ() & ~15) + 8);
    var town = town(c, p);
    var player = c.createMockCreativeServerPlayerInWorld();
    FIXTURE.get().entities.add(player.getUuid());
    player.interactionManager.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
    for (String boundary : List.of("write", "sync", "directory-force", "read"))
      for (boolean after : new boolean[] {false, true}) {
        ground(c, p, 4);
        player.getInventory().clear();
        player.setStackInHand(
            net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        player.refreshPositionAndAngles(p.getX() + 1.5, p.getY(), p.getZ() + .5, 0, 0);
        var actor = person(c, town, p, "road_builder");
        actor.pack().setStack(0, new ItemStack(Items.COBBLESTONE, 3));
        actor.pack().setStack(1, new ItemStack(Items.IRON_SHOVEL));
        actor.pack().setStack(2, new ItemStack(Items.IRON_PICKAXE));
        var road = road(c, town, actor, p);
        try {
          var targetBefore = NativeStoreCustody.persist(w, p);
          var before = RoutePersistence.capture(SettlementState.get(w));
          road.addProperty("cursor", 1);
          var next = RoutePersistence.capture(SettlementState.get(w));
          RoutePersistence.restore(SettlementState.get(w), before);
          var edits = new JsonArray();
          for (var at : List.of(p.down(), p.north().down(), p.south().down()))
            edits.add(WorkerRoutes.edit(w, at, Blocks.COBBLESTONE));
          var record =
              RouteJournal.prepare(
                  RoutePersistence.disk(w), edits, before, next, road.get("id").getAsString());
          RoutePersistence.record(w, record);
          var id = record.get("id").getAsString();
          var plan =
              RouteInventoryPlan.plan(w, actor, Map.of("cobblestone", 3), true, null, null, -1);
          RouteJournal.commit(
              RoutePersistence.disk(w), record, () -> new RouteNativeCustody().commit(w, id, plan));
          var recipientFile =
              w.getServer()
                  .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
                  .resolve("route-test-recipients")
                  .resolve(id + ".dat");
          CustodyJournal.createDirectoriesChecked(recipientFile.getParent());
          boolean[] consumed = {false};
          try {
            RoutePersistence.terrain(
                w,
                record,
                (name, atAfter) -> {
                  if (!name.equals(boundary) || atAfter != after) return;
                  var prior =
                      w
                          .getEntitiesByClass(
                              net.minecraft.entity.ItemEntity.class,
                              new Box(p.down()).expand(2),
                              e -> true)
                          .stream()
                          .map(net.minecraft.entity.Entity::getUuid)
                          .collect(java.util.stream.Collectors.toSet());
                  c.assertTrue(
                      player.interactionManager.tryBreakBlock(p.down()),
                      "Real survival player/native break runs while target admission is unproved");
                  for (var dropped :
                      w.getEntitiesByClass(
                          net.minecraft.entity.ItemEntity.class,
                          new Box(p.down()).expand(2),
                          e -> !prior.contains(e.getUuid()))) {
                    c.assertTrue(
                        player.getInventory().insertStack(dropped.getStack()),
                        "Native drops enter the third participant's actual inventory");
                    c.assertTrue(
                        dropped.getStack().isEmpty(),
                        "Native pickup fully consumes each physical item entity");
                    dropped.discard();
                  }
                  // Test-only checked save of the full native player record. It is a different
                  // file/IO domain,
                  // and cannot force the target region. This does not add/certify a production
                  // player adapter.
                  var recipient =
                      net.minecraft.nbt.NbtHelper.putDataVersion(
                          player.writeNbt(new net.minecraft.nbt.NbtCompound()));
                  CustodyJournal.write(recipientFile, recipient);
                  consumed[0] = true;
                  var third = new net.minecraft.entity.player.PlayerInventory(player);
                  third.readNbt(CustodyJournal.read(recipientFile).getList("Inventory", 10));
                  c.assertEquals(
                      NativeInventories.count(third, Items.DIRT),
                      1,
                      "The real before-image can still be mined and saved; no world lock");
                  c.assertEquals(
                      NativeInventories.count(third, Items.COBBLESTONE),
                      0,
                      "No unproved route output is available to a native third consumer");
                  c.assertTrue(
                      !RouteChunkReceipts.of(w.getWorldChunk(p)).contains(id),
                      "No RAM receipt masquerades as target durability");
                  throw new java.io.IOException(
                      "injected terrain admission " + boundary + " " + after);
                });
            throw new AssertionError("Expected target admission failure");
          } catch (IllegalArgumentException expected) {
            c.assertTrue(
                expected.getCause() instanceof java.io.IOException,
                "Production terrain IO failure reached");
          }
          c.assertTrue(
              consumed[0], "Third recipient was actually consumed/saved before the target proof");
          // Independently restore the ACTUAL old target file/no receipt, while retaining the saved
          // third participant and paid native WAL. This is the original duplication counterexample.
          NativeStoreCustody.persistSnapshot(w, p, targetBefore, (name, atAfter) -> {});
          var raw =
              (net.minecraft.world.storage.StorageIoWorker) w.getChunkManager().getChunkIoWorker();
          var saved = raw.readChunkData(new ChunkPos(p)).join().orElseThrow();
          var restored =
              net.minecraft.world.ChunkSerializer.deserialize(
                  w,
                  w.getPointOfInterestStorage(),
                  new net.minecraft.world.storage.StorageKey(
                      "third-recipient-restart", w.getRegistryKey(), "chunk"),
                  new ChunkPos(p),
                  saved.copy());
          var live = w.getWorldChunk(p);
          RouteChunkReceipts.of(live).clear();
          RouteChunkReceipts.of(live).addAll(RouteChunkReceipts.of(restored));
          for (var at : List.of(p.down(), p.north().down(), p.south().down()))
            w.setBlockState(at, restored.getBlockState(at), Block.FORCE_STATE);
          c.assertEquals(
              RouteCustodyIdentity.lookup(RouteNativeCustody.path(w, id), id).record().getString("phase"),
              "done",
              "Independent native source payment is already proved");
          var reopened =
              new RouteJournal.Files(((RouteJournal.Files) RoutePersistence.disk(w)).directory());
          var restart =
              reopened.read().stream()
                  .filter(r -> r.get("id").getAsString().equals(id))
                  .findFirst()
                  .orElseThrow();
          RoutePersistence.recover(w, restart);
          RoutePersistence.recover(w, restart);
          var third = new net.minecraft.entity.player.PlayerInventory(player);
          third.readNbt(CustodyJournal.read(recipientFile).getList("Inventory", 10));
          int terrain = 0;
          for (var at : List.of(p.down(), p.north().down(), p.south().down()))
            if (w.getBlockState(at).isOf(Blocks.COBBLESTONE)) terrain++;
          c.assertEquals(
              terrain + NativeInventories.count(third, Items.COBBLESTONE),
              3,
              "Three paid materials produce exactly three blocks across independent"
                  + " target/WAL/recipient restarts");
          c.assertEquals(
              NativeInventories.count(actor.pack(), Items.COBBLESTONE),
              0,
              "Recovery never recharges or refunds the original invoice");
          c.assertEquals(
              WorkerRoutes.rows(w, "roads").asList().stream()
                  .map(JsonElement::getAsJsonObject)
                  .filter(r -> r.get("id").getAsString().equals(road.get("id").getAsString()))
                  .findFirst().orElseThrow().get("cursor").getAsInt(),
              1,
              "The paid cursor commits once after actual terrain proof");
          // Normal public mining after admission remains available and keeps the co-saved receipt.
          player.getInventory().clear();
          player.setStackInHand(
              net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
          c.assertTrue(
              player.interactionManager.tryBreakBlock(p.down()),
              "Proved route blocks remain freely mineable");
          for (var dropped :
              w.getEntitiesByClass(
                  net.minecraft.entity.ItemEntity.class,
                  new Box(p.down()).expand(2),
                  e -> e.getStack().isOf(Items.COBBLESTONE))) {
            player.getInventory().insertStack(dropped.getStack());
            if (dropped.getStack().isEmpty()) dropped.discard();
          }
          CustodyJournal.write(
              recipientFile,
              net.minecraft.nbt.NbtHelper.putDataVersion(
                  player.writeNbt(new net.minecraft.nbt.NbtCompound())));
          NativeStoreCustody.persist(w, p);
          RoutePersistence.recover(w, restart);
          RoutePersistence.recover(w, restart);
          var finalThird = new net.minecraft.entity.player.PlayerInventory(player);
          finalThird.readNbt(CustodyJournal.read(recipientFile).getList("Inventory", 10));
          c.assertTrue(
              w.getBlockState(p.down()).isAir(),
              "Repeated recovery preserves a player's post-admission break");
          c.assertEquals(
              NativeInventories.count(finalThird, Items.COBBLESTONE),
              1,
              "Proved public mining admits one original output, never another replay");
          int remaining = 0;
          for (var at : List.of(p.down(), p.north().down(), p.south().down()))
            if (w.getBlockState(at).isOf(Blocks.COBBLESTONE)) remaining++;
          c.assertEquals(
              remaining + NativeInventories.count(finalThird, Items.COBBLESTONE),
              3,
              "Normal physics/player access conserves all three paid route outputs");
        } catch (java.io.IOException ex) {
          throw new AssertionError(ex);
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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
          var operation = RouteCustodyIdentity.begin(journal, id, intent, clean);
          NativeCustody.recover(operation, journal.get(operation), false, journal::put, clean);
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
            NativeCustody.recover(operation, journal.get(operation), false, journal::put, failing);
            throw new AssertionError("Expected private return failure");
          } catch (java.io.IOException expected) {
            c.assertTrue(
                actor.pack().isEmpty(),
                "No unproven remainder is exposed to players after failed native return");
          }
          var otherStoreAt = p.east(3);
          w.setBlockState(otherStoreAt, Blocks.CHEST.getDefaultState(), Block.FORCE_STATE);
          var otherStore = NativeInventories.at(w, otherStoreAt);
          otherStore.setStack(0, new ItemStack(Items.EMERALD, 2));
          fails(c, () -> FactionCustody.transfer(w, actor, otherStore, otherStoreAt,
              actor.pack(), null, 0, false), "route recovery");
          c.assertEquals(NativeInventories.count(otherStore, Items.EMERALD), 2,
              "Faction transfer cannot consume public stock into a privately held route pack");
          c.assertTrue(actor.pack().isEmpty() && !FactionCustody.busy(actor),
              "Rejected crossing creates neither public output nor a second pending protocol");
          var bytes = savedActor(c, actor);
          actor.discard();
          var restored = VillageEntities.WORKER.create(w);
          restored.readNbt(bytes);
          c.assertTrue(
              w.spawnEntity(restored),
              "Fresh entity reconstructs actual before/after return receipt");
          var reopened = new CustodyJournal(RouteNativeCustody.path(w, id));
          c.assertEquals(RouteCustodyIdentity.lookup(RouteNativeCustody.path(w, id), id).operation(),
              operation, "Fresh native WAL retains the checked route/issued identity");
          var restarted = new RouteNativeCustody.Adapter(w, id, reopened, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(operation, reopened.get(operation), false, reopened::put, restarted);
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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
          var operation = RouteCustodyIdentity.begin(
              journal, id, NativeCustody.prepared(source(actor), destination, payload), clean);
          NativeCustody.recover(operation, journal.get(operation), false, journal::put, clean);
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
            NativeCustody.recover(operation, journal.get(operation), false, journal::put, failing);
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
          c.assertEquals(RouteCustodyIdentity.lookup(RouteNativeCustody.path(w, id), id).operation(),
              operation, "Fresh native WAL retains the checked route/issued identity");
          var restarted = new RouteNativeCustody.Adapter(w, id, reopened, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(operation, reopened.get(operation), false, reopened::put, restarted);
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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
          var operation = RouteCustodyIdentity.begin(journal, id, intent, adapter);
          try {
            NativeCustody.recover(operation, journal.get(operation), false, journal::put, adapter);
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
          c.assertEquals(RouteCustodyIdentity.lookup(RouteNativeCustody.path(w, id), id).operation(),
              operation, "Fresh native WAL retains the checked route/issued identity");
          var clean = new RouteNativeCustody.Adapter(w, id, restarted, (name, atAfter) -> {});
          for (int phase = 0; phase < 4; phase++)
            NativeCustody.recover(operation, restarted.get(operation), false, restarted::put, clean);
          boolean paid = restarted.get(operation).getString("phase").equals("done");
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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
    // A Pioneer unload is a generic route action, not a Road Builder duty reservation.
    var order = WorkerRoutes.record(town.get("id").getAsString());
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
  public void roadInspectionsFavorObservedDamageAndRotate(TestContext c) {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(3, 3, 3));
    ground(c,p,4);
    var town = town(c,p);
    var first = person(c,town,p,"road_builder");
    var second = person(c,town,p.south(3),"road_builder");
    var quiet = road(c,town,first,p);
    var busy = road(c,town,second,p.south(3));
    first.pack().setStack(0,new ItemStack(Items.COBBLESTONE,3));
    second.pack().setStack(0,new ItemStack(Items.COBBLESTONE,3));
    WorkerRoutes.pave(w,first,quiet,p,0,false);
    WorkerRoutes.pave(w,second,busy,p.south(3),0,false);
    quiet.addProperty("ready",true);
    busy.addProperty("ready",true);
    var actor = person(c,town,p.south(3),"miner");
    var routes = List.of(quiet,busy);
    RoadPatrol.observe(w,first,routes);
    RoadPatrol.observe(w,first,routes);
    c.assertTrue(!busy.has("traffic"), "Standing still cannot report a pass");
    var cell=p.south(3).down();
    w.setBlockState(cell, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(p.down(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    RoadPatrol.inspect(w,quiet);
    RoadPatrol.inspect(w,busy);
    c.assertTrue(quiet.has("damageAt") && busy.has("damageAt"),"Loaded receipts locate both breaks");
    actor.refreshPositionAndAngles(cell.getX()+1.5, p.getY(), cell.getZ()+.5, 0, 0);
    RoadPatrol.observeAt(w, first, routes, w.getTime()+20);
    c.assertEquals(RoadPatrol.count(busy,"traffic"),1,"Walking to the next saved cell earns a pass");
    var restored = JsonParser.parseString(busy.toString()).getAsJsonObject();
    var options = List.of(quiet,restored);
    c.assertTrue(RoadPatrol.choose(options,0,true)==restored,"Busy damage gets first inspection");
    c.assertTrue(RoadPatrol.choose(options,3,true)==quiet,"Quiet damage receives a protected turn");
    c.assertTrue(RoadPatrol.choose(options,0,false)==quiet,"Rotating order respects the player's choice");
    var order = RoadPatrol.dispatch(w,town,first,quiet);
    c.assertTrue(order==busy,"Assigned crew goes to the busiest damaged order first");
    var concurrent = RoadPatrol.dispatch(w,town,second,busy);
    c.assertTrue(concurrent==quiet,"A second builder takes the open order");
    var repairer = first;
    repairer.refreshPositionAndAngles(cell.getX()+.5, p.getY(), cell.getZ()+.5, 0, 0);
    fails(c,()->WorkerRoutes.audit(w,repairer,busy),"ordinary cobblestone");
    c.assertTrue(w.getBlockState(cell).isAir(),"Unfunded damage waits");
    repairer.pack().setStack(0,new ItemStack(Items.COBBLESTONE,2));
    WorkerRoutes.audit(w,repairer,busy);
    c.assertTrue(w.getBlockState(cell).isOf(Blocks.DIRT_PATH),"Crew restores its paid missing floor");
    c.assertEquals(NativeInventories.count(repairer.pack(),Items.COBBLESTONE),1,"One missing cell paid once");
    WorkerRoutes.audit(w,repairer,busy);
    c.assertEquals(NativeInventories.count(repairer.pack(),Items.COBBLESTONE),1,"No duplicate repair debit");
    w.setBlockState(cell, Blocks.DIRT.getDefaultState(), Block.FORCE_STATE);
    fails(c,()->WorkerRoutes.audit(w,repairer,busy),"preserved");
    c.assertTrue(w.getBlockState(cell).isOf(Blocks.DIRT),"Ordinary placed dirt is also protected");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "routes")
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
    FIXTURE.get().towns.add(team.get("id").getAsString()); // This team owns the future camp.
    c.assertTrue(SettlementRuntime.nearest(w, p, 160) == null,
        "Loaded founding fixture must be isolated from all unrelated settlements");
    WorkerRoutes.team(w, source, leader, team);
    WorkerRoutes.team(w, source, leader, team);
    var blocker = town(c, p.east(13));
    int stockBefore = NativeInventories.count(leader.pack(), Items.COBBLESTONE);
    var packBefore = RouteInventoryPlan.snapshot(w, leader.pack());
    fails(c, () -> WorkerRoutes.team(w, source, leader, team), "nearby settlement");
    c.assertEquals(NativeInventories.count(leader.pack(), Items.COBBLESTONE), stockBefore,
        "Proximity refusal does not charge founding stock");
    c.assertEquals(RouteInventoryPlan.snapshot(w, leader.pack()), packBefore,
        "Proximity refusal preserves every founding-kit/tool component");
    c.assertEquals(source.getAsJsonArray("residents").size(), people,
        "Proximity refusal does not migrate any real worker");
    SettlementState.get(w).towns.remove(blocker); // Only this case's deliberate obstruction.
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
    for (var member : camp.getAsJsonArray("residents")) {
      var resident = WorkerRoutes.worker(w, member.getAsJsonObject().get("uuid").getAsString());
      WorkerRoutes.reconcileMembership(w, camp, resident);
      c.assertEquals(resident.settlement(), camp.get("id").getAsString(),
          "Migrated entity keeps the camp's faction membership after home reconciliation");
      c.assertFalse(resident.hostile(), "Friendly migrants retain their faction");
    }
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
