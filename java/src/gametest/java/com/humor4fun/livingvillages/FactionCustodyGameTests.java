package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.component.*;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.*;
import net.minecraft.text.Text;

/** Independent native NBT files, new inventory objects on every simulated restart. */
public class FactionCustodyGameTests implements FabricGameTest {
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeComponentImagesRecoverEveryIndependentSaveOrder(TestContext context)
      throws Exception {
    var lookup = context.getWorld().getRegistryManager();
    var expected = new ItemStack(Items.DIAMOND_PICKAXE);
    expected.setDamage(37);
    expected.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Named enchanted native cargo"));
    expected.addEnchantment(
        lookup.getWrapperOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 3);
    var unknown = new NbtCompound();
    unknown.putByteArray("mod:opaque", new byte[] {0, -1, 3, 127});
    unknown.putString("mod:name", "Ω full payload");
    expected.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(unknown));
    var directory = Files.createTempDirectory("lv-native-custody-");
    class Image implements CustodySteps.Endpoint {
      final Path path;
      final boolean source;
      final SimpleInventory inventory = new SimpleInventory(3);
      boolean receipt;

      Image(Path path, boolean source) throws IOException {
        this.path = path;
        this.source = source;
        var n = FactionCustody.decode(Files.readAllBytes(path));
        FactionCustody.restore(inventory, n.getCompound("inventory"), lookup);
        receipt = n.getBoolean("receipt");
      }

      public boolean applied() {
        return receipt;
      }

      public boolean saved() throws IOException {
        return FactionCustody.decode(Files.readAllBytes(path)).getBoolean("receipt");
      }

      public void apply() {
        context.assertTrue(!receipt, "No duplicate native endpoint application");
        if (source) {
          context.assertTrue(
              ItemStack.areEqual(expected, inventory.getStack(0)),
              "Native source identity before debit");
          inventory.setStack(0, ItemStack.EMPTY);
        } else {
          context.assertTrue(inventory.isEmpty(), "Native destination must still be empty");
          inventory.setStack(0, expected.copy());
        }
        receipt = true;
      }

      public void flush() throws IOException {
        var n = new NbtCompound();
        n.put("inventory", FactionCustody.inventoryNbt(inventory, lookup));
        n.putBoolean("receipt", receipt);
        CustodyFile.write(path, FactionCustody.encode(n), CustodyFile.NONE);
      }
    }
    // Includes every WAL prefix crossed with independently old/new source and destination files.
    // Reversing physical endpoint types exercises both source-before-carrier and
    // carrier-before-target.
    for (String direction : List.of("container-to-pack", "pack-to-container"))
      for (int next = 0; next <= 2; next++)
        for (boolean debit : List.of(false, true))
          for (boolean credit : List.of(false, true)) {
            Path source = directory.resolve("source.nbt"),
                target = directory.resolve("target.nbt"),
                wal = directory.resolve("wal.nbt");
            for (boolean first : List.of(true, false)) {
              var inv = new SimpleInventory(3);
              if (first ? !debit : credit) inv.setStack(0, expected.copy());
              var root = new NbtCompound();
              root.put("inventory", FactionCustody.inventoryNbt(inv, lookup));
              root.putBoolean("receipt", first ? debit : credit);
              CustodyFile.write(
                  first ? source : target, FactionCustody.encode(root), CustodyFile.NONE);
            }
            var intent = new NbtCompound();
            intent.putInt("next", next);
            intent.put("payload", FactionCustody.stackNbt(expected, lookup));
            CustodyFile.write(wal, FactionCustody.encode(intent), CustodyFile.NONE);
            boolean possible = (!credit || debit) && (next == 0 || debit) && (next < 2 || credit);
            try {
              CustodySteps.run(
                  next,
                  true,
                  List.of(new Image(source, true), new Image(target, false)),
                  new CustodySteps.Journal() {
                    public void advance(int value) throws IOException {
                      var n = FactionCustody.decode(Files.readAllBytes(wal));
                      n.putInt("next", value);
                      CustodyFile.write(wal, FactionCustody.encode(n), CustodyFile.NONE);
                    }

                    public void retire() throws IOException {
                      var n = FactionCustody.decode(Files.readAllBytes(wal));
                      n.putBoolean("retired", true);
                      CustodyFile.write(wal, FactionCustody.encode(n), CustodyFile.NONE);
                    }
                  });
              context.assertTrue(
                  possible, "Invalid native save-prefix combination must fail closed");
            } catch (IOException ex) {
              context.assertTrue(
                  !possible,
                  "Valid independent native snapshots must recover: "
                      + direction
                      + "/"
                      + next
                      + "/"
                      + debit
                      + "/"
                      + credit);
              continue;
            }
            var from = new Image(source, true);
            var to = new Image(target, false);
            context.assertTrue(
                from.inventory.isEmpty() != to.inventory.isEmpty(),
                "Exactly one native persisted owner");
            context.assertTrue(
                ItemStack.areEqual(
                    expected,
                    from.inventory.isEmpty()
                        ? to.inventory.getStack(0)
                        : from.inventory.getStack(0)),
                "Full named/damaged/enchanted/custom component identity after fresh native reload");
            var saved = FactionCustody.decode(Files.readAllBytes(wal));
            var restored = new SimpleInventory(1);
            FactionCustody.restore(restored, saved.getCompound("payload"), lookup);
            context.assertTrue(
                ItemStack.areEqual(expected, restored.getStack(0)),
                "WAL retains registry-aware native payload without a JSON codec");
          }
    try (var paths = Files.walk(directory)) {
      for (var p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
    }
    context.complete();
  }

  private static com.google.gson.JsonObject fixtureTown(
      net.minecraft.server.world.ServerWorld w, WorkerEntity worker) {
    var t = new com.google.gson.JsonObject();
    t.addProperty("id", java.util.UUID.randomUUID().toString());
    t.addProperty("name", "Faction IO fixture");
    t.addProperty("x", worker.getBlockX());
    t.addProperty("y", worker.getBlockY());
    t.addProperty("z", worker.getBlockZ());
    t.addProperty("builder", worker.getUuidAsString());
    t.addProperty("project", NativeCatalog.find("cottage", "parlor").get("file").getAsString());
    t.addProperty("paused", true);
    t.addProperty("age", 0L);
    t.addProperty("last", w.getTime());
    t.addProperty("bank", 0L);
    t.add("residents", new com.google.gson.JsonArray());
    t.add("completed", new com.google.gson.JsonArray());
    t.add("stores", new com.google.gson.JsonArray());
    t.add("credit", new com.google.gson.JsonObject());
    SettlementState.get(w).towns.add(t);
    return t;
  }

  private static ItemStack exact(net.minecraft.server.world.ServerWorld w) {
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(37);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Private pending faction cargo"));
    item.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(RegistryKeys.ENCHANTMENT)
            .getOrThrow(Enchantments.UNBREAKING),
        3);
    var custom = new NbtCompound();
    custom.putByteArray("mod:opaque", new byte[] {0, -1, 3, 127});
    item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
    return item;
  }

  private static NbtCompound ownPersisted(
      net.minecraft.server.world.ServerWorld w, WorkerEntity worker) throws IOException {
    var root = FactionCustody.decode(Files.readAllBytes(FactionCustody.path(w)));
    for (var e : root.getList("operations", 10))
      if (((NbtCompound) e).getUuid("actor").equals(worker.getUuid()))
        return ((NbtCompound) e).copy();
    throw new AssertionError("Actual adapter failed to retain its native WAL record");
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void actualContainerAdmissionFailureLeavesHopperAndPublicSlotsSafe(TestContext c)
      throws Exception {
    containerFailure(c, "before-flush");
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void actualContainerReadbackFailureLeavesNativeInteractionsSafe(TestContext c)
      throws Exception {
    containerFailure(c, "before-proof-read");
  }

  private void containerFailure(TestContext c, String injectedBoundary) throws Exception {
    var w = c.getWorld();
    var at = c.getAbsolutePos(new net.minecraft.util.math.BlockPos(1, 2, 1));
    var worker = VillageEntities.WORKER.create(w);
    worker.role("trader");
    worker.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    worker.setPersistent();
    w.spawnEntity(worker);
    var town = fixtureTown(w, worker);
    var cargo = exact(w);
    worker.pack().setStack(0, cargo.copy());
    var outputAt = at.add(3, 0, 0);
    w.setBlockState(
        outputAt,
        net.minecraft.block.Blocks.CHEST.getDefaultState(),
        net.minecraft.block.Block.FORCE_STATE);
    var output = NativeInventories.at(w, outputAt);
    try (var fixture =
        FactionCustody.adapterFailureFixture(
            w,
            (boundary, key, kind) -> {
              if (boundary.equals(injectedBoundary)
                  && key.endsWith("/1")
                  && kind.equals("inventory"))
                throw new IOException("Injected actual output adapter IO failure");
            })) {
      boolean rejected = false;
      try {
        NativeTransport.handoff(w, worker, worker.pack(), null, output, outputAt, 0, false);
      } catch (IllegalStateException ex) {
        rejected = true;
      }
      c.assertTrue(
          rejected && ownPersisted(w, worker).getInt("next") == 1,
          "Real pack debit was checked before the actual container adapter failed");
      c.assertTrue(
          ItemStack.areEqual(cargo, output.getStack(0)) && !output.isEmpty(),
          "Native reads show the real provisional item, never fake EMPTY or throw");
      output.setStack(1, new ItemStack(Items.BREAD, 3));
      var player = c.createMockCreativeServerPlayerInWorld();
      c.assertTrue(
          !new net.minecraft.screen.slot.Slot(output, 0, 0, 0).canTakeItems(player)
              && new net.minecraft.screen.slot.Slot(output, 1, 0, 0).canTakeItems(player),
          "Only the pending public slot is reserved");
      var insertion = new ItemStack(Items.BREAD, 2);
      var leftover =
          net.minecraft.block.entity.HopperBlockEntity.transfer(
              null, output, insertion, net.minecraft.util.math.Direction.UP);
      c.assertTrue(
          leftover.isEmpty() && output.getStack(1).getCount() == 5,
          "Normal hopper insertion still serves unrelated public slots");
      var hopperAt = outputAt.down();
      w.setBlockState(
          hopperAt,
          net.minecraft.block.Blocks.HOPPER.getDefaultState(),
          net.minecraft.block.Block.FORCE_STATE);
      var hopper = (net.minecraft.block.entity.HopperBlockEntity) w.getBlockEntity(hopperAt);
      net.minecraft.block.entity.HopperBlockEntity.serverTick(
          w, hopperAt, w.getBlockState(hopperAt), hopper);
      net.minecraft.block.entity.HopperBlockEntity.extract(w, hopper);
      c.assertTrue(
          ItemStack.areEqual(cargo, output.getStack(0))
              && NativeInventories.count(hopper, Items.BREAD) > 0,
          "Normal native hopper tick/extraction skips pending cargo and moves unrelated bread");
      c.assertTrue(
          !w.breakBlock(outputAt, true)
              && w.getBlockState(outputAt).isOf(net.minecraft.block.Blocks.CHEST),
          "Native block break safely refuses BEFORE drops, without an inventory exception");
      c.assertTrue(
          !player.interactionManager.tryBreakBlock(outputAt),
          "Normal player block-break boundary safely refuses pending removal");
      var free = outputAt.add(3, 0, 0);
      w.setBlockState(
          free,
          net.minecraft.block.Blocks.CHEST.getDefaultState(),
          net.minecraft.block.Block.FORCE_STATE);
      NativeInventories.at(w, free).setStack(0, new ItemStack(Items.COAL));
      c.assertTrue(
          w.breakBlock(free, true), "Unrelated public containers are not locked by the IO failure");
      worker.tick();
      c.assertTrue(
          WorkerEngine.pauseForFactionCustody(worker),
          "Actual native worker tick and duty boundary pause safely");
      c.assertEquals(
          ownPersisted(w, worker).getInt("next"),
          1,
          "Hopper/player/AI interactions cannot advance or spend the ambiguous record");
    } finally {
      SettlementState.get(w).towns.remove(town);
      worker.discard();
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void actualEntityAdmissionFailureAndWorkerDeathKeepExactPrivateCustody(TestContext c)
      throws Exception {
    entityFailure(c, "before-flush");
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void actualEntityPostFlushFailureAndDeathRetainPrivateCustody(TestContext c)
      throws Exception {
    entityFailure(c, "after-flush");
  }

  private static NbtCompound sharedAddress(
      net.minecraft.server.world.ServerWorld w, net.minecraft.util.math.BlockPos at, int slot) {
    var target = (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) w.getBlockEntity(at);
    var identity = target.getAttached(NativeStoreCustody.IDENTITY);
    if (identity == null) {
      identity = new NbtCompound();
      identity.putUuid("id", java.util.UUID.randomUUID());
      target.setAttached(NativeStoreCustody.IDENTITY, identity);
    }
    var result = new NbtCompound();
    result.putLong("pos", at.asLong());
    result.putInt("slot", slot);
    result.putUuid("store", identity.getUuid("id"));
    return result;
  }

  private static void sharedCapacitySkipsFactionSlot(
      TestContext c, net.minecraft.util.math.BlockPos target) throws Exception {
    var w = c.getWorld();
    var input = target.add(0, 0, 3);
    w.setBlockState(
        input,
        net.minecraft.block.Blocks.BARREL.getDefaultState(),
        net.minecraft.block.Block.FORCE_STATE);
    NativeInventories.at(w, input).setStack(0, new ItemStack(Items.COAL));
    var dir = Files.createTempDirectory("lv-combined-custody-");
    try {
      var journal = new CustodyJournal(dir.resolve("generic.nbt"));
      var adapter = new NativeStoreCustody(w, java.util.UUID.randomUUID().toString(), journal);
      var destination = sharedAddress(w, target, 1);
      var original =
          NativeCustody.prepared(
              sharedAddress(w, input, 0),
              destination,
              (NbtCompound) new ItemStack(Items.COAL).encode(w.getRegistryManager()));
      var admitted = adapter.admission(original, false);
      c.assertTrue(
          admitted.getInt("slot") != 0,
          "Merged generic adapter skips an empty faction-reserved slot and selects other capacity");
      var blocked = original.copy();
      blocked.putString("phase", "admit");
      var reserved = destination.copy();
      reserved.putInt("slot", 0);
      blocked.put("admission", reserved);
      boolean refused = false;
      try {
        adapter.admit(blocked);
      } catch (IllegalArgumentException ex) {
        refused = true;
      }
      c.assertTrue(
          refused && NativeInventories.at(w, target).getStack(0).isEmpty(),
          "Merged checked generic admission refuses faction-private capacity before any"
              + " write/publication");
    } finally {
      try (var files = Files.walk(dir)) {
        for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
      }
      NativeInventories.at(w, input).clear();
      w.removeBlock(input, false);
    }
  }

  private void entityFailure(TestContext c, String injectedBoundary) throws Exception {
    var w = c.getWorld();
    var at = c.getAbsolutePos(new net.minecraft.util.math.BlockPos(1, 2, 1));
    var worker = VillageEntities.WORKER.create(w);
    worker.role("trader");
    worker.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    worker.setPersistent();
    w.spawnEntity(worker);
    var town = fixtureTown(w, worker);
    worker.pack().setStack(4, new ItemStack(Items.DIAMOND));
    var sourceAt = at.west();
    w.setBlockState(
        sourceAt,
        net.minecraft.block.Blocks.CHEST.getDefaultState(),
        net.minecraft.block.Block.FORCE_STATE);
    var source = NativeInventories.at(w, sourceAt);
    var cargo = exact(w);
    source.setStack(0, cargo.copy());
    try (var fixture =
        FactionCustody.adapterFailureFixture(
            w,
            (boundary, key, kind) -> {
              if (boundary.equals(injectedBoundary) && key.endsWith("/1") && kind.equals("pack"))
                throw new IOException("Injected actual entity adapter failure");
            })) {
      boolean rejected = false;
      try {
        NativeTransport.handoff(w, worker, source, sourceAt, worker.pack(), null, 0, true);
      } catch (IllegalStateException ex) {
        rejected = true;
      }
      c.assertTrue(
          rejected
              && source.getStack(0).isEmpty()
              && ItemStack.areEqual(cargo, worker.pack().getStack(0)),
          "Actual source chunk commit precedes provisional real entity pack");
      sharedCapacitySkipsFactionSlot(c, sourceAt);
      var player = c.createMockCreativeServerPlayerInWorld();
      c.assertTrue(
          !new net.minecraft.screen.slot.Slot(worker.pack(), 0, 0, 0).canTakeItems(player)
              && new net.minecraft.screen.slot.Slot(worker.pack(), 4, 0, 0).canTakeItems(player),
          "Pending pack delta is private; unrelated gear stays accessible");
      worker.tick();
      c.assertTrue(
          WorkerEngine.pauseForFactionCustody(worker),
          "Native worker AI does not read-throw after entity IO failure");
      if (injectedBoundary.equals("after-flush")) {
        var manager =
            ((com.humor4fun.livingvillages.mixin.CustodyWorldAccess) w)
                .livingVillages$custodyEntities();
        var access =
            ((com.humor4fun.livingvillages.mixin.CustodyEntityAccess) manager)
                .livingVillages$custodyData();
        var storage =
            ((com.humor4fun.livingvillages.mixin.CustodyStorageAccess) access)
                .livingVillages$custodyStorage();
        var disk = storage.read(worker.getChunkPos()).join().orElseThrow();
        boolean found = false;
        for (var entry : disk.getList("Entities", 10)) {
          var nativeImage = (NbtCompound) entry;
          if (!nativeImage.containsUuid("UUID")
              || !nativeImage.getUuid("UUID").equals(worker.getUuid())) continue;
          var reloaded = VillageEntities.WORKER.create(w);
          reloaded.readNbt(nativeImage);
          c.assertTrue(
              reloaded.getUuid().equals(worker.getUuid())
                  && ItemStack.areEqual(cargo, reloaded.pack().getStack(0)),
              "Actual entity-storage image reload retains native UUID and full components");
          c.assertTrue(
              FactionCustody.reserved(reloaded.pack(), 0)
                  && !FactionCustody.reserved(reloaded.pack(), 4),
              "Reloaded actual entity adapter retains only the pending slot reservation");
          reloaded.tick();
          reloaded.discard();
          found = true;
          break;
        }
        c.assertTrue(found, "Real native entity storage must contain the checked post-flush image");
      }
      var obstruction =
          net.minecraft.world.dimension.DimensionType.getSaveDirectory(
                  w.getRegistryKey(),
                  w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT))
              .resolve("data/living_villages.dat.pending");
      Files.createDirectory(obstruction);
      try {
        worker.damage(w.getDamageSources().genericKill(), Float.MAX_VALUE);
        c.assertTrue(
            SettlementState.get(w).isDirty(),
            "Actual native death save failure retains dirty state without crashing death");
      } finally {
        Files.delete(obstruction);
      }
      SettlementState.get(w).checkpoint(w);
      c.assertTrue(
          !worker.isAlive(), "Ordinary native death completes without guarded inventory exception");
      var drops =
          w.getEntitiesByClass(
              net.minecraft.entity.ItemEntity.class,
              new net.minecraft.util.math.Box(at).expand(4),
              e -> e.isAlive());
      c.assertTrue(
          drops.stream().noneMatch(e -> ItemStack.areItemsAndComponentsEqual(cargo, e.getStack())),
          "Private provisional cargo cannot escape as a duplicate native death drop");
      c.assertTrue(
          drops.stream().anyMatch(e -> e.getStack().isOf(Items.DIAMOND)),
          "Unrelated carried gear drops normally on actual native death");
      var saved = ownPersisted(w, worker);
      c.assertEquals(
          saved.getInt("next"), 1, "Verified source ownership remains recorded after death");
      var privateAfter = new net.minecraft.inventory.SimpleInventory(18);
      FactionCustody.restore(
          privateAfter,
          saved.getList("actions", 10).getCompound(1).getCompound("after"),
          w.getRegistryManager());
      c.assertTrue(
          ItemStack.areEqual(cargo, privateAfter.getStack(0)),
          "Actual adapter's persisted WAL retains the full named/damaged/enchanted/custom native"
              + " payload after death");
      c.assertTrue(
          town.get("builder").getAsString().isEmpty(),
          "Only actual native death releases faction membership");
    } finally {
      SettlementState.get(w).towns.remove(town);
      worker.discard();
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void actualTownCreditFailurePausesNativeFundingWithoutDoubleDebitOrCredit(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var at = c.getAbsolutePos(new net.minecraft.util.math.BlockPos(1, 2, 1));
    var foreman = VillageEntities.PILLAGER_BUILDER.create(w);
    foreman.role("builder");
    foreman.refreshPositionAndAngles(at.getX(), at.getY(), at.getZ(), 0, 0);
    foreman.setPersistent();
    w.spawnEntity(foreman);
    var town = fixtureTown(w, foreman);
    town.addProperty("faction", "pillager");
    town.addProperty("defeated", false);
    town.add("founders", new com.google.gson.JsonArray());
    foreman.membership(town);
    foreman.pack().setStack(0, new ItemStack(Items.OAK_LOG, 3));
    foreman.pack().setStack(5, exact(w));
    try (var fixture =
        FactionCustody.adapterFailureFixture(
            w,
            (boundary, key, kind) -> {
              if (boundary.equals("before-flush") && key.endsWith("/1") && kind.equals("credit"))
                throw new IOException("Injected actual native town-credit IO failure");
            })) {
      boolean rejected = false;
      try {
        NativeFactions.fund(w, town);
      } catch (IllegalStateException ex) {
        rejected = true;
      }
      c.assertTrue(
          rejected
              && foreman.pack().getStack(0).isEmpty()
              && SettlementRuntime.credit(town, "minecraft:oak_log") == 3,
          "Actual checked entity debit precedes the failed town save");
      c.assertTrue(
          WorkerEngine.pauseForFactionCustody(foreman),
          "Funding duty safely pauses, rather than throwing out of an engine inventory getter");
      var player = c.createMockCreativeServerPlayerInWorld();
      player.getInventory().setStack(9, new ItemStack(Items.OAK_LOG, 5));
      var screen =
          new net.minecraft.screen.GenericContainerScreenHandler(
              net.minecraft.screen.ScreenHandlerType.GENERIC_9X2,
              0,
              player.getInventory(),
              foreman.pack(),
              2);
      screen.onSlotClick(18, 0, net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, player);
      c.assertTrue(
          foreman.pack().getStack(0).isEmpty()
              && foreman.pack().getStack(1).isOf(Items.OAK_LOG)
              && foreman.pack().getStack(1).getCount() == 5
              && player.getInventory().getStack(9).isEmpty(),
          "Real player quick-move skips reserved slot without losing or cloning items");
      for (int i = 0; i < 3; i++) NativeFactions.fund(w, town);
      c.assertEquals(
          SettlementRuntime.credit(town, "minecraft:oak_log"),
          3,
          "Repeated actual funding calls cannot double credit");
      c.assertTrue(
          !FactionCustody.reserved(foreman.pack(), 5)
              && ItemStack.areEqual(exact(w), foreman.pack().getStack(5)),
          "Unrelated full-component native gear is neither locked nor consumed");
      c.assertEquals(
          ownPersisted(w, foreman).getInt("next"),
          1,
          "Actual native funding IO ambiguity stays in its own durable WAL");
    } finally {
      SettlementState.get(w).towns.remove(town);
      foreman.discard();
    }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void namespaceAndOpaqueLegacyWorkerDataRemainSeparate(TestContext c) {
    var w = c.getWorld();
    var worker = VillageEntities.WORKER.create(w);
    var data = new NbtCompound();
    worker.writeCustomDataToNbt(data);
    data.putString("living_villages:custody", "opaque legacy or future shared metadata");
    worker.readCustomDataFromNbt(data);
    var restored = new NbtCompound();
    worker.writeCustomDataToNbt(restored);
    c.assertEquals(
        restored.getString("living_villages:custody"),
        "opaque legacy or future shared metadata",
        "Feature namespace migration never reinterprets or drops unrelated legacy data");
    c.assertTrue(
        restored.contains("living_villages:faction_custody", 10),
        "New worker receipts use the feature-owned namespace");
    c.assertTrue(
        !FactionCustody.path(w).toString().contains("living_villages/custody/"),
        "Faction WAL cannot address shared foundation storage");
    worker.discard();
    c.complete();
  }
}
