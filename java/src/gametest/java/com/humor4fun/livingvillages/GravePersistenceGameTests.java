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
  public void failedPlayerForceRetainsInventoryThroughRealDeathAndRespawn(TestContext c)
      throws Exception {
    var w = c.getWorld();
    w.getGameRules().get(GameRules.KEEP_INVENTORY).set(false, w.getServer());
    var old = c.createMockCreativeServerPlayerInWorld();
    old.changeGameMode(GameMode.SURVIVAL);
    old.getInventory().clear();
    var item = heirloom("Player force failure");
    old.getInventory().setStack(0, item.copy());
    old.getInventory().setStack(40, new ItemStack(Items.SHIELD));
    old.experienceLevel = 19;
    old.experienceProgress = .625F;
    old.totalExperience = 777;
    var folder =
        w.getServer()
            .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("grave-io-tests/" + UUID.randomUUID());
    var file = folder.resolve("graves.nbt");
    var store = initial(w, file);
    try (var ignored = override(w, store)) {
      GraveDisk.BEFORE_FORCE.set(
          path -> {
            if (path.getFileName().toString().equals(old.getUuid() + ".dat"))
              throw new IOException("injected player-file force failure");
          });
      try {
        old.onDeath(w.getDamageSources().generic());
      } finally {
        GraveDisk.BEFORE_FORCE.remove();
      }
      c.assertTrue(
          ItemStack.areEqual(item, old.getInventory().getStack(0)),
          "Unconfirmed debit restores exact live source");
      var next = c.createMockCreativeServerPlayerInWorld();
      next.copyFrom(old, false);
      c.assertTrue(
          ItemStack.areEqual(item, next.getInventory().getStack(0))
              && next.getInventory().getStack(40).isOf(Items.SHIELD),
          "Actual respawn keeps native components/offhand after IO failure");
      c.assertEquals(next.experienceLevel, 19, "XP level is retained on failed capture");
      c.assertEquals(next.experienceProgress, .625F, "Fractional XP is retained on failed capture");
      var disk = new GraveJournal(file).snapshot().getCompound("records");
      var r = disk.getCompound(disk.getKeys().iterator().next());
      c.assertTrue(
          r.getString("phase").equals("capture"),
          "Unconfirmed player persistence cannot create a grave projection");
      // Emulate either independently persisted player version in fresh files.
      for (boolean cleared : new boolean[] {false, true}) {
        var player = new NbtCompound();
        player.putString("living_villages:death_token", cleared ? r.getString("token") : "");
        player.put(
            "Inventory",
            cleared ? new NbtList() : r.getCompound("payload").getList("Items", 10).copy());
        var path = folder.resolve("restart-" + cleared + ".dat");
        NbtIo.writeCompressed(player, path);
        var fresh = GraveJournal.read(path);
        boolean owns = GraveService.sourceReceipt(fresh, r.getString("token"));
        c.assertEquals(
            (fresh.getList("Inventory", 10).isEmpty() ? 0 : 1) + (owns ? 1 : 0),
            1,
            "Restart selects one durable player or WAL owner after either partial player save");
      }
    }
    c.complete();
  }
}
