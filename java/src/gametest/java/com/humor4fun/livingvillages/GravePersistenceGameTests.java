package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.*;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.storage.*;

/** Faults and independent native save files are reconstructed, not live-object round trips. */
public class GravePersistenceGameTests implements FabricGameTest {
  private static ItemStack heirloom(String label) {
    var item = new ItemStack(Items.DIAMOND_SWORD);
    item.setDamage(37);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal(label));
    var custom = new NbtCompound();
    custom.putString("external", "opaque native data");
    custom.putLongArray("nested", new long[] {Long.MIN_VALUE, 0, Long.MAX_VALUE});
    item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
    return item;
  }

  private static NbtCompound staged(ServerWorld w, BlockPos p, List<ItemStack> items) {
    var r = new NbtCompound();
    r.putString("token", UUID.randomUUID().toString());
    r.putString("name", "File test");
    r.putString("dimension", w.getRegistryKey().getValue().toString());
    r.putLong("death", p.asLong());
    r.putString("phase", "staging");
    r.putLong("drop", p.asLong());
    r.putLong("marker", p.asLong());
    r.putString("markerDimension", w.getRegistryKey().getValue().toString());
    r.putString("releaseDimension", w.getRegistryKey().getValue().toString());
    r.put("payload", GraveService.payload(w, items));
    var ids = new NbtCompound();
    for (int i = 0; i < items.size(); i++) ids.putUuid("item" + i, UUID.randomUUID());
    r.put("entities", ids);
    return r;
  }

  private static void nativeRegion(ServerWorld w, Path folder, ChunkPos pos, NbtCompound root)
      throws IOException {
    Files.createDirectories(folder);
    try (var region =
        new RegionFile(
            new StorageKey("grave-test", w.getRegistryKey(), "entities"),
            folder.resolve("r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca"),
            folder,
            true)) {
      try (var out = region.getChunkOutputStream(pos)) {
        NbtIo.writeCompound(root, out);
      }
      region.sync();
    }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void independentPlayerMarkerEntityAndWalFilesConserveEveryNativeComponent(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    var pos = new ChunkPos(p);
    var items =
        List.of(
            heirloom("Disk matrix heirloom"),
            new ItemStack(Items.DIAMOND_HELMET),
            new ItemStack(Items.SHIELD));
    var root =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    for (int count = 0; count <= 3; count++)
      for (boolean oldMarker : new boolean[] {false, true}) {
        var folder = root.resolve(count + "-" + oldMarker);
        Files.createDirectories(folder);
        var r = staged(w, p, items);
        var wal = folder.resolve("graves.nbt");
        new GraveJournal(wal).put(r);
        var source = new NbtCompound();
        source.putString("living_villages:death_token", r.getString("token"));
        source.put("Inventory", new NbtList());
        NbtIo.writeCompressed(source, folder.resolve("player.dat"));
        var marker = new NbtCompound();
        marker.putBoolean("journalOwned", true);
        marker.putString("token", r.getString("token"));
        marker.putString("journalGeneration", r.getString("generation"));
        marker.put(
            "Items",
            oldMarker ? r.getCompound("payload").getList("Items", 10).copy() : new NbtList());
        if (oldMarker) NbtIo.writeCompressed(marker, folder.resolve("marker.dat"));
        var entities = new NbtList();
        for (int i = 0; i < count; i++) {
          var e =
              new ItemEntity(
                  w, p.getX() + .5, p.getY() + .2, p.getZ() + .5, items.get(i).copy(), 0, 0, 0);
          e.setUuid(r.getCompound("entities").getUuid("item" + i));
          e.addCommandTag(GraveService.GUARD);
          e.addCommandTag(GraveService.LEASE + r.getString("token") + "/" + i);
          e.addCommandTag(GraveService.GENERATION + r.getString("generation"));
          e.setPickupDelayInfinite();
          e.setNeverDespawn();
          e.setNoGravity(true);
          e.setInvulnerable(true);
          var nbt = new NbtCompound();
          e.saveNbt(nbt);
          entities.add(nbt);
        }
        var chunk = new NbtCompound();
        chunk.putIntArray("Position", new int[] {pos.x, pos.z});
        chunk.put("Entities", entities);
        nativeRegion(w, folder.resolve("entities"), pos, chunk);
        for (int replay = 0; replay < 4; replay++) {
          var fresh = new GraveJournal(wal);
          var retained = fresh.record(r.getString("token"));
          var disk = GraveDisk.region(folder.resolve("entities"), pos);
          c.assertTrue(
              GraveService.sourceReceipt(
                  GraveJournal.read(folder.resolve("player.dat")), r.getString("token")),
              "Cleared source receipt survives independently");
          c.assertTrue(
              retained.getCompound("payload").equals(r.getCompound("payload")),
              "All native payload components survive independent saves");
          boolean proved = GraveService.persistedEntities(w, retained, disk, true);
          c.assertEquals(
              proved, count == 3, "Every UUID and component must be forced/read before handoff");
          var decoded = net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
          net.minecraft.inventory.Inventories.readNbt(
              retained.getCompound("payload"), decoded, w.getRegistryManager());
          for (int slot = 0; slot < items.size(); slot++) {
            int owners = ItemStack.areEqual(items.get(slot), decoded.get(slot)) ? 1 : 0;
            for (var element : disk.getList("Entities", 10)) {
              var e = (NbtCompound) element;
              if (!e.getList("Tags", 8).contains(NbtString.of(GraveService.GUARD))
                  && ItemStack.areEqual(
                      items.get(slot),
                      ItemStack.fromNbt(w.getRegistryManager(), e.getCompound("Item"))
                          .orElse(ItemStack.EMPTY))) owners++;
            }
            c.assertEquals(
                owners,
                1,
                "Exactly one recoverable WAL or public native owner per complete component stack");
          }
          c.assertTrue(
              retained.getString("phase").equals("staging"),
              "Missing entity/old marker never retires WAL payload");
        }
        if (count == 3) {
          var fresh = new GraveJournal(wal);
          r.putString(
              "nativeProof", GraveService.proof(GraveDisk.region(folder.resolve("entities"), pos)));
          r.putString("phase", "native");
          fresh.put(r);
          c.assertFalse(
              GraveService.persistedEntities(
                  w, r, GraveDisk.region(folder.resolve("entities"), pos), false),
              "Guarded disk entities prevent retirement after a separately committed WAL");
          // The intermediate committed phase STILL owns payloads. Missing final
          // candidates cannot be skipped, even after a prior stage proof.
          for (int candidates = 0; candidates <= 3; candidates++) {
            var publicRoot = chunk.copy();
            var publicItems = new NbtList();
            for (int slot = 0; slot < candidates; slot++) {
              var e = ((NbtCompound) entities.get(slot)).copy();
              e.putBoolean("Invulnerable", false);
              e.putBoolean("NoGravity", false);
              e.putShort("Age", (short) 0);
              e.putShort("PickupDelay", (short) 10);
              var tags = e.getList("Tags", 8).copy();
              tags.removeIf(t -> t.asString().equals(GraveService.GUARD));
              tags.add(NbtString.of(GraveService.RELEASED));
              e.put("Tags", tags);
              publicItems.add(e);
            }
            publicRoot.put("Entities", publicItems);
            nativeRegion(w, folder.resolve("entities"), pos, publicRoot);
            var persisted = GraveDisk.region(folder.resolve("entities"), pos);
            c.assertEquals(
                GraveService.persistedEntities(w, r, persisted, false),
                candidates == 3,
                "Native-intent replay requires every final UUID/component; missing entities never"
                    + " retire WAL");
            if (candidates != 3) {
              c.assertTrue(
                  new GraveJournal(wal)
                      .record(r.getString("token"))
                      .getCompound("payload")
                      .equals(r.getCompound("payload")),
                  "Partial entity persistence retains ALL native components after fresh reopen");
              continue;
            }
            for (var boundary : GraveJournal.Boundary.values()) {
              var retireFile = folder.resolve("retire-" + boundary + ".nbt");
              Files.copy(wal, retireFile);
              var fail =
                  new GraveJournal(
                      retireFile,
                      b -> {
                        if (b == boundary) throw new IOException("injected retirement " + b);
                      });
              try {
                fail.remove(r.getString("token"));
                throw new AssertionError("Expected retirement IO failure");
              } catch (IOException expected) {
              }
              for (int replay = 0; replay < 3; replay++) {
                var restarted = new GraveJournal(retireFile);
                var reserve = restarted.record(r.getString("token"));
                try (var ignored = override(w, restarted)) {
                  for (int slot = 0; slot < 3; slot++) {
                    var projected = new ItemEntity(w, 0, 0, 0, ItemStack.EMPTY);
                    projected.readNbt((NbtCompound) publicItems.get(slot));
                    GraveService.guard(projected);
                    boolean privateProjection =
                        projected.getCommandTags().contains(GraveService.GUARD);
                    c.assertEquals(
                        privateProjection,
                        reserve != null,
                        "Fresh WAL chooses private reserve or committed native ownership after"
                            + " either rename outcome");
                    int owners = privateProjection ? 0 : 1;
                    if (reserve != null) {
                      var exact =
                          net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
                      net.minecraft.inventory.Inventories.readNbt(
                          reserve.getCompound("payload"), exact, w.getRegistryManager());
                      if (ItemStack.areEqual(items.get(slot), exact.get(slot))) owners++;
                    }
                    c.assertTrue(
                        ItemStack.areEqual(items.get(slot), projected.getStack()),
                        "Native entity retains every component through retirement replay");
                    c.assertEquals(
                        owners,
                        1,
                        "Retirement IO failure/repeated reopen never loses or duplicates an owner");
                    var hopper = new net.minecraft.inventory.SimpleInventory(5);
                    boolean collected =
                        net.minecraft.block.entity.HopperBlockEntity.extract(hopper, projected);
                    c.assertEquals(
                        collected,
                        reserve == null,
                        "Hopper behavior is ordinary only after durable handoff");
                    if (collected)
                      c.assertTrue(
                          ItemStack.areEqual(items.get(slot), hopper.getStack(0)),
                          "Native admission keeps exact item components");
                  }
                }
              }
            }
          }
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void finalEntityForceFailureNeverEnablesPickupAndMissingCandidatesReplay(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
    w.setBlockState(p.up(), Blocks.AIR.getDefaultState());
    w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
    var g = (GraveBlockEntity) w.getBlockEntity(p);
    var items = List.of(heirloom("Final-force replay"), new ItemStack(Items.SHIELD));
    var folder =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    var file = folder.resolve("graves.nbt");
    var store = initial(w, file);
    var r = staged(w, p, items);
    store.put(r);
    g.token = r.getString("token");
    g.journalGeneration = r.getString("generation");
    g.journalOwned = true;
    g.ready = true;
    try (var ignored = override(w, store)) {
      GraveDisk.BEFORE_FORCE.set(
          path -> {
            if (path.getParent().getFileName().toString().equals("entities")
                && store.record(r.getString("token")).getString("phase").equals("native"))
              throw new IOException("injected final entity-file force failure");
          });
      try {
        c.assertFalse(
            GraveService.release(w, g), "Unverified final entity bytes cannot hand off custody");
      } finally {
        GraveDisk.BEFORE_FORCE.remove();
      }
      var reopened = new GraveJournal(file);
      var retained = reopened.record(r.getString("token"));
      c.assertTrue(
          retained != null && retained.getString("phase").equals("native"),
          "Intermediate checked intent retains complete WAL custody");
      c.assertTrue(
          retained.getCompound("payload").equals(r.getCompound("payload")),
          "No component erased by entity IO failure");
      for (int slot = 0; slot < items.size(); slot++) {
        var e = (ItemEntity) w.getEntity(r.getCompound("entities").getUuid("item" + slot));
        c.assertTrue(
            e != null && e.getCommandTags().contains(GraveService.GUARD),
            "Failed final save leaves live projection guarded");
        c.assertFalse(
            net.minecraft.block.entity.HopperBlockEntity.extract(
                new net.minecraft.inventory.SimpleInventory(5), e),
            "No hopper credit during failed handoff");
        e.discard();
      }
      // Reopen disk authority, clear the failed-process latch by installing a
      // fresh instance, and supply NO old live entity/projection as evidence.
      try (var restart = override(w, new GraveJournal(file))) {
        c.assertTrue(
            GraveService.release(w, g),
            "Native-intent restart rebuilds every missing UUID before checked retirement");
        c.assertTrue(
            new GraveJournal(file).record(r.getString("token")) == null,
            "Only verified release candidates permit WAL retirement");
        for (int slot = 0; slot < items.size(); slot++) {
          var e = (ItemEntity) w.getEntity(r.getCompound("entities").getUuid("item" + slot));
          c.assertTrue(
              e != null && ItemStack.areEqual(items.get(slot), e.getStack()),
              "Exactly one complete native stack resumes after missing projection replay");
          var hopper = new net.minecraft.inventory.SimpleInventory(5);
          c.assertTrue(
              net.minecraft.block.entity.HopperBlockEntity.extract(hopper, e),
              "Normal hopper behavior starts after durable retirement");
          c.assertTrue(
              ItemStack.areEqual(items.get(slot), hopper.getStack(0)),
              "Native pickup conserves every component");
        }
      }
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void legacyOutboxRequiresPlayerReceiptAndRetiredChunksCannotReadopt(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    var state = SettlementState.get(w);
    var oldPending = state.pendingGraves;
    try {
      for (String phase : List.of("reserved", "captured"))
        for (boolean debitSaved : new boolean[] {false, true}) {
          var player = c.createMockCreativeServerPlayerInWorld();
          player.getInventory().clear();
          var original = heirloom("Legacy-" + phase + "-" + debitSaved);
          String token = UUID.randomUUID().toString();
          player.getInventory().setStack(0, original.copy());
          ((GraveOwner) player).livingVillages$deathToken("");
          if (debitSaved) {
            player.getInventory().clear();
            ((GraveOwner) player).livingVillages$deathToken(token);
          }
          ((com.humor4fun.livingvillages.mixin.GravePlayerSaveInvoker)
                  w.getServer().getPlayerManager())
              .livingVillages$saveGraveSource(player);
          var legacy = new NbtCompound();
          legacy.putUuid("owner", player.getUuid());
          legacy.putString("name", "Legacy source");
          legacy.putString("token", token);
          legacy.putString("phase", phase);
          legacy.putLong("death", p.asLong());
          legacy.putLong("target", p.asLong());
          legacy.putString("dimension", w.getRegistryKey().getValue().toString());
          legacy.put("payload", GraveService.payload(w, List.of(original)));
          state.pendingGraves = new NbtList();
          state.pendingGraves.add(legacy);
          w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
          w.setBlockState(p.up(), Blocks.AIR.getDefaultState());
          w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
          var g = (GraveBlockEntity) w.getBlockEntity(p);
          g.ready = true;
          g.token = token;
          g.setStack(0, original.copy());
          var stale = g.createNbt(w.getRegistryManager());
          var file =
              w.getServer()
                  .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
                  .resolve("grave-io-tests/" + UUID.randomUUID() + "/graves.nbt");
          var store = new GraveJournal(file);
          try (var ignored = override(w, store)) {
            GraveService.recover(w);
            c.assertTrue(
                GraveService.release(w, g),
                "Known legacy phase resolves from actual saved player receipt");
            for (int replay = 0; replay < 3; replay++) {
              // Independently saved pre-upgrade chunk NBT lacks new projection flags.
              w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
              g = (GraveBlockEntity) w.getBlockEntity(p);
              g.readNbt(stale, w.getRegistryManager());
              c.assertTrue(
                  GraveService.release(w, g),
                  "Retired legacy token disposes stale marker without re-capturing payload");
              int sourceOwners =
                  ItemStack.areEqual(original, player.getInventory().getStack(0)) ? 1 : 0;
              int publicOwners =
                  w.getEntitiesByType(
                          net.minecraft.entity.EntityType.ITEM,
                          e -> ItemStack.areEqual(original, e.getStack()))
                      .size();
              c.assertEquals(
                  sourceOwners + publicOwners,
                  1,
                  "Both old outbox phases, both player-save orders and repeated stale chunks retain"
                      + " exactly one complete owner");
              var reopened = new GraveJournal(file);
              c.assertTrue(
                  reopened.record(token) == null
                      && reopened.snapshot().getCompound("legacy").getBoolean(token),
                  "Legacy cancellation/retirement keeps durable replay tombstone");
            }
            for (var e :
                w.getEntitiesByType(
                    net.minecraft.entity.EntityType.ITEM,
                    entity -> ItemStack.areEqual(original, entity.getStack()))) {
              var hopper = new net.minecraft.inventory.SimpleInventory(5);
              c.assertTrue(
                  net.minecraft.block.entity.HopperBlockEntity.extract(hopper, e),
                  "Legacy release resumes ordinary hopper semantics");
              c.assertTrue(
                  ItemStack.areEqual(original, hopper.getStack(0)),
                  "No native component altered during compatibility recovery");
            }
          }
        }
    } finally {
      state.pendingGraves = oldPending;
    }
    c.complete();
  }

  @SuppressWarnings("unchecked")
  private static NbtCompound actualCandidate(ItemEntity entity) throws Exception {
    var field = GraveService.class.getDeclaredField("CANDIDATES");
    field.setAccessible(true);
    var scope = (ThreadLocal<Set<UUID>>) field.get(null);
    var prior = scope.get();
    scope.set(Set.of(entity.getUuid()));
    try {
      var data = new NbtCompound();
      if (!entity.saveNbt(data)) throw new AssertionError("Native candidate serialization failed");
      return data;
    } finally {
      scope.set(prior);
    }
  }

  private static void saveInventory(
      ServerWorld w, net.minecraft.inventory.Inventory inventory, Path file) throws IOException {
    var items = new ArrayList<ItemStack>();
    for (int i = 0; i < inventory.size(); i++) items.add(inventory.getStack(i).copy());
    NbtIo.writeCompressed(GraveService.payload(w, items), file);
    GraveJournal.force(file);
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void unguardedNativeCandidatesStayPrivateThroughWalFailureAndThirdSave(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    for (String failure : List.of("missing", "corrupt", "generation")) {
      var folder =
          w.getServer()
              .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
              .resolve("grave-io-tests/" + UUID.randomUUID());
      var file = folder.resolve("graves.nbt");
      var store = initial(w, file);
      var item = heirloom("Unguarded candidate " + failure);
      var r = staged(w, p, List.of(item));
      store.put(r);
      var entity =
          new ItemEntity(w, p.getX() + .5, p.getY() + .2, p.getZ() + .5, item.copy(), 0, 0, 0);
      entity.setUuid(r.getCompound("entities").getUuid("item0"));
      entity.addCommandTag(GraveService.GUARD);
      entity.addCommandTag(GraveService.LEASE + r.getString("token") + "/0");
      entity.addCommandTag(GraveService.GENERATION + r.getString("generation"));
      entity.setPickupDelayInfinite();
      entity.setNeverDespawn();
      entity.setInvulnerable(true);
      entity.setNoGravity(true);
      var guarded = new NbtCompound();
      entity.saveNbt(guarded);
      var stageRoot = new NbtCompound();
      stageRoot.putIntArray("Position", new int[] {new ChunkPos(p).x, new ChunkPos(p).z});
      var list = new NbtList();
      list.add(guarded);
      stageRoot.put("Entities", list);
      nativeRegion(w, folder.resolve("entities"), new ChunkPos(p), stageRoot);
      var receipt = GraveDisk.region(folder.resolve("entities"), new ChunkPos(p));
      c.assertTrue(
          GraveService.persistedEntities(w, r, receipt, true),
          "Fixture starts with a real checked native stage");
      r.putString("phase", "native");
      r.putString("nativeProof", GraveService.proof(receipt));
      store.put(r);
      var candidate = actualCandidate(entity);
      c.assertFalse(
          candidate.getList("Tags", 8).contains(NbtString.of(GraveService.GUARD)),
          "Actual native serialization removes GUARD from public-looking candidate NBT");
      c.assertTrue(
          candidate.getList("Tags", 8).contains(NbtString.of(GraveService.RELEASED)),
          "Actual candidate stamp is present");
      NbtIo.writeCompressed(candidate, folder.resolve("candidate.nbt"));
      byte[] goodWal = Files.readAllBytes(file);
      Path opened = file;
      if (failure.equals("missing")) Files.delete(file);
      else if (failure.equals("corrupt")) Files.write(file, new byte[] {1, 2, 3, 4});
      else {
        opened = folder.resolve("other-generation.nbt");
        initial(w, opened);
      }
      final Path failedPath = opened;
      for (int replay = 0; replay < 3; replay++) {
        var receiver = new net.minecraft.inventory.SimpleInventory(5);
        var loaded = new ItemEntity(w, 0, 0, 0, ItemStack.EMPTY);
        loaded.readNbt(GraveJournal.read(folder.resolve("candidate.nbt")));
        c.assertFalse(
            loaded.getCommandTags().contains(GraveService.GUARD),
            "Restart begins from actual candidate bytes without GUARD");
        var prior = GraveService.JOURNAL_OPENER.get();
        try (var ignored = override(w, null)) {
          GraveService.JOURNAL_OPENER.set(path -> new GraveJournal(failedPath));
          c.assertFalse(
              net.minecraft.block.entity.HopperBlockEntity.extract(receiver, loaded),
              "Actual native hopper cannot admit ownership-uncertain candidate after " + failure);
          c.assertTrue(
              loaded.getCommandTags().contains(GraveService.GUARD),
              "Failure restores authoritative privacy, not only pickup delay");
          c.assertTrue(
              ItemStack.areEqual(item, loaded.getStack()) && receiver.isEmpty(),
              "Opaque components remain private; recipient gets no copy");
          var visitor = c.createMockPlayer(GameMode.SURVIVAL);
          visitor.getInventory().clear();
          loaded.onPlayerCollision(visitor);
          c.assertTrue(
              visitor.getInventory().isEmpty(),
              "Normal native player collision also cannot take uncertain candidate");
          var ordinary = new ItemEntity(w, 0, 0, 0, new ItemStack(Items.BREAD, 2));
          var publicStore = new net.minecraft.inventory.SimpleInventory(5);
          c.assertTrue(
              net.minecraft.block.entity.HopperBlockEntity.extract(publicStore, ordinary),
              "Ownership failure does not lock ordinary native items or public inventories");
          c.assertEquals(
              publicStore.getStack(0).getCount(),
              2,
              "Normal hopper admission remains available during grave IO failure");
          saveInventory(w, receiver, folder.resolve("third-save.nbt"));
          var savedItem = new NbtCompound();
          loaded.saveNbt(savedItem);
          NbtIo.writeCompressed(savedItem, folder.resolve("guarded-restart.nbt"));
        } finally {
          GraveService.JOURNAL_OPENER.set(prior);
        }
        c.assertTrue(
            GraveJournal.read(folder.resolve("third-save.nbt")).getList("Items", 10).isEmpty(),
            "Independent third recipient save contains ZERO captured copies");
        c.assertTrue(
            GraveJournal.read(folder.resolve("guarded-restart.nbt"))
                .getList("Tags", 8)
                .contains(NbtString.of(GraveService.GUARD)),
            "Privacy survives its own separate entity save");
      }
      Files.write(file, goodWal);
      GraveJournal.force(file);
      try (var restored = override(w, new GraveJournal(file))) {
        w.setBlockState(p.down(), Blocks.STONE.getDefaultState());
        w.setBlockState(p.up(), Blocks.AIR.getDefaultState());
        w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
        var g = (GraveBlockEntity) w.getBlockEntity(p);
        g.token = r.getString("token");
        g.journalGeneration = r.getString("generation");
        g.journalOwned = true;
        g.ready = true;
        c.assertTrue(
            GraveService.release(w, g),
            "Restored ACTIVE WAL recreates only its one missing UUID after recipient saved empty");
        c.assertEquals(
            w.getEntitiesByType(
                    net.minecraft.entity.EntityType.ITEM,
                    e -> ItemStack.areEqual(item, e.getStack()))
                .size(),
            1,
            "Exactly one complete public owner after restore; no third-inventory duplicate");
        for (int replay = 0; replay < 3; replay++) {
          GraveService.recover(w);
          c.assertEquals(
              w.getEntitiesByType(
                      net.minecraft.entity.EntityType.ITEM,
                      e -> ItemStack.areEqual(item, e.getStack()))
                  .size(),
              1,
              "Repeated restored recovery never emits a second opaque stack");
        }
        var released = (ItemEntity) w.getEntity(r.getCompound("entities").getUuid("item0"));
        var receiver = new net.minecraft.inventory.SimpleInventory(5);
        c.assertTrue(
            net.minecraft.block.entity.HopperBlockEntity.extract(receiver, released),
            "Verified retirement restores normal native hopper behavior");
        c.assertTrue(
            ItemStack.areEqual(item, receiver.getStack(0)),
            "Normal native admission retains every component");
      }
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void checkedAbortBeforeDebitPreservesChangedSourceAndSavedRecipient(TestContext c)
      throws Exception {
    var w = c.getWorld();
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(false, w.getServer());
    var old = c.createMockCreativeServerPlayerInWorld();
    old.changeGameMode(GameMode.SURVIVAL);
    old.getInventory().clear();
    var item = heirloom("Checked pre-debit abort");
    old.getInventory().setStack(0, item.copy());
    old.getInventory().setStack(1, new ItemStack(Items.BREAD, 3));
    ((GraveOwner) old).livingVillages$deathToken("");
    var dest = c.getAbsolutePos(new BlockPos(4, 3, 2));
    w.setBlockState(dest, Blocks.CHEST.getDefaultState());
    var recipient = NativeInventories.at(w, dest);
    recipient.clear();
    var folder =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    var file = folder.resolve("graves.nbt");
    initial(w, file);
    var changed = new java.util.concurrent.atomic.AtomicBoolean();
    var token = new java.util.concurrent.atomic.AtomicReference<String>();
    var store =
        new GraveJournal(
            file,
            b -> {
              if (b == GraveJournal.Boundary.DIRECTORY_FORCE
                  && changed.compareAndSet(false, true)) {
                var records = GraveJournal.read(file).getCompound("records");
                token.set(records.getKeys().iterator().next());
                c.assertEquals(
                    NativeInventories.move(old.getInventory(), recipient, 0, 1),
                    1,
                    "Native source interference transfers exact stack before any grave debit");
                ((com.humor4fun.livingvillages.mixin.GravePlayerSaveInvoker)
                        w.getServer().getPlayerManager())
                    .livingVillages$saveGraveSource(old);
                var saved = GraveDisk.player(w, old.getUuid());
                c.assertFalse(
                    GraveService.sourceReceipt(saved, token.get()),
                    "No debit token has been assigned before checked abort");
                w.getChunkManager().save(true);
                NbtIo.writeCompressed(
                    GraveDisk.chunk(w, new ChunkPos(dest), false),
                    folder.resolve("recipient-chunk.nbt"));
              }
            });
    try (var ignored = override(w, store)) {
      old.onDeath(w.getDamageSources().generic());
      c.assertTrue(
          changed.get() && new GraveJournal(file).record(token.get()) == null,
          "Reservation abort is durably committed BEFORE any debit");
      var next = c.createMockCreativeServerPlayerInWorld();
      next.copyFrom(old, false);
      c.assertTrue(
          next.getInventory().getStack(0).isEmpty(),
          "Checked abort never restores obsolete snapshot over the actual changed source");
      c.assertEquals(
          next.getInventory().getStack(1).getCount(),
          3,
          "Actual retained source survives native death/respawn");
      c.assertTrue(
          ItemStack.areEqual(item, recipient.getStack(0)),
          "Separately saved recipient retains full opaque native stack");
      for (int replay = 0; replay < 3; replay++)
        try (var restart = override(w, new GraveJournal(file))) {
          GraveService.recover(w);
          c.assertTrue(
              GraveService.record(w, token.get()) == null,
              "Repeated restart cannot resurrect a checked-aborted reservation");
          var third = GraveJournal.read(folder.resolve("recipient-chunk.nbt"));
          int owners = 0;
          for (var element : third.getList("block_entities", 10)) {
            var be = (NbtCompound) element;
            if (be.getInt("x") != dest.getX()
                || be.getInt("y") != dest.getY()
                || be.getInt("z") != dest.getZ()) continue;
            var slots = net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
            net.minecraft.inventory.Inventories.readNbt(be, slots, w.getRegistryManager());
            for (var stack : slots) if (ItemStack.areEqual(item, stack)) owners++;
          }
          c.assertEquals(
              owners,
              1,
              "Independent third save has exactly one owner, and WAL contributes zero copies");
        }
    }
    c.complete();
  }

  @SuppressWarnings("unchecked")
  private static AutoCloseable override(ServerWorld w, GraveJournal journal) throws Exception {
    var field = GraveService.class.getDeclaredField("JOURNALS");
    field.setAccessible(true);
    var map = (Map<MinecraftServer, GraveJournal>) field.get(null);
    var previous = map.put(w.getServer(), journal);
    var errors = GraveService.class.getDeclaredField("FAILED");
    errors.setAccessible(true);
    var failed = (Set<MinecraftServer>) errors.get(null);
    boolean wasFailed = failed.remove(w.getServer());
    return () -> {
      if (previous == null) map.remove(w.getServer());
      else map.put(w.getServer(), previous);
      failed.remove(w.getServer());
      if (wasFailed) failed.add(w.getServer());
    };
  }

  private static GraveJournal initial(ServerWorld w, Path file) throws Exception {
    var store = new GraveJournal(file);
    var root = store.snapshot();
    for (var level : w.getServer().getWorlds())
      root.getCompound("imports").putBoolean(level.getRegistryKey().getValue().toString(), true);
    store.commit(root);
    return store;
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void failedLegacyWalWriteVetoesRemovalBeforeNativeSourceChanges(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    var folder =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    var file = folder.resolve("graves.nbt");
    initial(w, file);
    var failing =
        new GraveJournal(
            file,
            b -> {
              if (b == GraveJournal.Boundary.DIRECTORY_FORCE)
                throw new IOException("injected failed legacy WAL directory force");
            });
    w.setBlockState(p, VillageBlocks.GRAVE.getDefaultState());
    var g = (GraveBlockEntity) w.getBlockEntity(p);
    var item = heirloom("Vetoed source");
    g.ready = true;
    g.setStack(0, item.copy());
    try (var ignored = override(w, failing)) {
      c.assertFalse(
          w.setBlockState(p, Blocks.AIR.getDefaultState()),
          "Failed durable adoption must veto BEFORE replacement");
      c.assertTrue(w.getBlockEntity(p) == g, "Native marker still owns the source");
      c.assertTrue(
          ItemStack.areEqual(item, g.getStack(0)),
          "Every component remains on the sole accessible legacy source");
      var disk = new GraveJournal(file).snapshot().getCompound("records");
      c.assertEquals(
          disk.getKeys().size(), 1, "Atomic rename may persist only a reserved legacy snapshot");
      c.assertTrue(
          disk.getCompound(disk.getKeys().iterator().next()).getString("phase").equals("legacy"),
          "No unproved projection or collectible handoff");
    }
    g.ready = false;
    g.clear();
    w.removeBlock(p, false);
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "grave-persistence")
  public void failedPlayerProofKeepsDebitPrivateAcrossRecipientSaveAndRestart(TestContext c)
      throws Exception {
    var w = c.getWorld();
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(false, w.getServer());
    var old = c.createMockCreativeServerPlayerInWorld();
    old.changeGameMode(GameMode.SURVIVAL);
    old.getInventory().clear();
    var item = heirloom("Ambiguous player debit");
    var shield = new ItemStack(Items.SHIELD);
    old.getInventory().setStack(0, item.copy());
    old.getInventory().setStack(40, shield.copy());
    old.experienceLevel = 19;
    old.experienceProgress = .625F;
    old.totalExperience = 777;
    var p = c.getAbsolutePos(new BlockPos(2, 3, 2));
    old.refreshPositionAndAngles(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
    var chestPos = p.east(3);
    w.setBlockState(chestPos, Blocks.CHEST.getDefaultState());
    var recipient = NativeInventories.at(w, chestPos);
    recipient.clear();
    var folder =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    var file = folder.resolve("graves.nbt");
    var store = initial(w, file);
    var debitBytes = new java.util.concurrent.atomic.AtomicReference<byte[]>();
    var actualPlayerFile =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.PLAYERDATA)
            .resolve(old.getUuid() + ".dat");
    try (var ignored = override(w, store)) {
      GraveDisk.BEFORE_FORCE.set(
          path -> {
            if (path.equals(actualPlayerFile)) {
              var records = store.snapshot().getCompound("records");
              var r = records.getCompound(records.getKeys().iterator().next());
              var saved = GraveJournal.read(path);
              c.assertTrue(
                  GraveService.sourceReceipt(saved, r.getString("token"))
                      && saved.getList("Inventory", 10).isEmpty(),
                  "Real native player.dat already contains the successful debit/token before"
                      + " verification fails");
              GraveJournal.force(path);
              GraveJournal.forceDirectory(path.getParent());
              debitBytes.set(Files.readAllBytes(path));
              throw new IOException("injected proof failure AFTER durable native debit");
            }
          });
      try {
        old.onDeath(w.getDamageSources().generic());
      } finally {
        GraveDisk.BEFORE_FORCE.remove();
      }
      c.assertTrue(
          debitBytes.get() != null, "The regression must reach debit-success then proof failure");
      c.assertTrue(
          old.getInventory().isEmpty(), "An ambiguous debit NEVER restores public captured stacks");
      var next = c.createMockCreativeServerPlayerInWorld();
      next.copyFrom(old, false);
      c.assertTrue(next.getInventory().isEmpty(), "Respawn does not publish a private WAL copy");
      c.assertEquals(next.experienceLevel, 19, "XP levels stay with the owner");
      c.assertEquals(next.experienceProgress, .625F, "Fractional XP stays exact");
      c.assertEquals(next.totalExperience, 777, "Total native XP stays exact");
      c.assertEquals(
          NativeInventories.move(next.getInventory(), recipient, 0, 64),
          0,
          "UI/native inventory transfer cannot export the captured sword");
      c.assertEquals(
          NativeInventories.move(next.getInventory(), recipient, 40, 64),
          0,
          "Offhand cannot escape into a separately saved chest");
      next.getInventory().setStack(1, new ItemStack(Items.BREAD, 3));
      c.assertEquals(
          NativeInventories.move(next.getInventory(), recipient, 1, 3),
          3,
          "Private captured custody does not lock normal player inventory/store access");
      w.getChunkManager().save(true);
      var thirdSave = GraveDisk.chunk(w, new ChunkPos(chestPos), false);
      NbtIo.writeCompressed(thirdSave, folder.resolve("recipient-chunk.nbt"));
      String token = ((GraveOwner) old).livingVillages$deathToken();
      var retained = new GraveJournal(file).record(token);
      c.assertTrue(
          retained != null && retained.getString("phase").equals("capture"),
          "Unconfirmed debit keeps its private reservation and token");
      var exact = net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
      net.minecraft.inventory.Inventories.readNbt(
          retained.getCompound("payload"), exact, w.getRegistryManager());
      c.assertTrue(
          ItemStack.areEqual(item, exact.get(0)) && ItemStack.areEqual(shield, exact.get(40)),
          "Private custody preserves every component and offhand");
      // Restore the independently saved successful-debit player file, not live objects.
      Files.write(actualPlayerFile, debitBytes.get());
      GraveJournal.force(actualPlayerFile);
      for (int replay = 0; replay < 3; replay++) {
        try (var restart = override(w, new GraveJournal(file))) {
          GraveService.recover(w);
          var r = new GraveJournal(file).record(token);
          c.assertTrue(
              r != null && r.getString("phase").equals("grave"),
              "Fresh restart promotes only the actually saved debit receipt");
          var diskChest = GraveJournal.read(folder.resolve("recipient-chunk.nbt"));
          boolean recipientFound = false;
          for (var element : diskChest.getList("block_entities", 10)) {
            var be = (NbtCompound) element;
            if (be.getInt("x") == chestPos.getX()
                && be.getInt("y") == chestPos.getY()
                && be.getInt("z") == chestPos.getZ()) {
              recipientFound = true;
              var slots = net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
              net.minecraft.inventory.Inventories.readNbt(be, slots, w.getRegistryManager());
              for (var stack : slots)
                c.assertFalse(
                    ItemStack.areEqual(item, stack) || ItemStack.areEqual(shield, stack),
                    "Independent third save received ZERO ambiguous captured copies");
              c.assertTrue(
                  slots.get(0).isOf(Items.BREAD) && slots.get(0).getCount() == 3,
                  "Ordinary source/store transfer persists independently");
            }
          }
          c.assertTrue(
              recipientFound, "Independent third save must actually contain the recipient chest");
          var owned = net.minecraft.util.collection.DefaultedList.ofSize(54, ItemStack.EMPTY);
          net.minecraft.inventory.Inventories.readNbt(
              r.getCompound("payload"), owned, w.getRegistryManager());
          c.assertTrue(
              ItemStack.areEqual(item, owned.get(0)) && ItemStack.areEqual(shield, owned.get(40)),
              "Repeated recovery keeps exactly one complete WAL owner per captured stack");
        }
      }
    }
    // The temp WAL is the fixture authority; remove only its non-owning marker.
    if (w.getBlockEntity(p) instanceof GraveBlockEntity g) {
      g.journalOwned = false;
      g.adoptionReceipt = "";
      g.ready = false;
      g.clear();
      w.removeBlock(p, false);
    }
    c.complete();
  }
}
