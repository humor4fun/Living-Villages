package com.humor4fun.livingvillages;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

public class CustodyGameTests implements FabricGameTest {
  private static ItemStack keepsake(net.minecraft.server.world.ServerWorld w) {
    var s = new ItemStack(Items.DIAMOND_PICKAXE);
    s.setDamage(47);
    s.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Family tool"));
    var custom = new NbtCompound();
    custom.putString("foreign:addon", "opaque native data");
    s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
    s.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        3);
    return s;
  }

  private static CustodyJournal journal() throws Exception {
    return new CustodyJournal(
        Files.createTempDirectory("lv-custody-native-").resolve("journal.nbt"));
  }

  private static Inventory reconstructed(
      net.minecraft.server.world.ServerWorld w, BlockPos at, NbtCompound chunk) {
    for (var e : chunk.getList("block_entities", 10)) {
      var n = (NbtCompound) e;
      if (n.getInt("x") == at.getX() && n.getInt("y") == at.getY() && n.getInt("z") == at.getZ())
        return (Inventory)
            BlockEntity.createFromNbt(at, w.getBlockState(at), n, w.getRegistryManager());
    }
    throw new AssertionError("Saved physical inventory missing");
  }

  private static void reloadParticipant(
      net.minecraft.server.world.ServerWorld world, BlockPos at, NbtCompound saved) {
    var fresh = (BlockEntity) reconstructed(world, at, saved);
    world.removeBlockEntity(at);
    world.addBlockEntity(fresh);
    var receipts =
        saved
            .getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
            .getCompound(NativeStoreCustody.RECEIPTS_ID)
            .copy();
    ((AttachmentTarget) world.getWorldChunk(at)).setAttached(NativeStoreCustody.RECEIPTS, receipts);
  }

  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      batchId = "custody-escape",
      tickLimit = 400)
  public void custodyPlayerAndHopperCannotEscapeStagedCreditOnAnyProofFailureOrReplayAfterPickup(
      TestContext c) throws Exception {
    var world = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(50000);
    var b = a.east(32);
    var recipientAt = b.east(32);
    var hopperAt = b.down();
    for (var at : List.of(a, b, recipientAt)) {
      world.getChunk(at);
      world.setBlockState(at, Blocks.BARREL.getDefaultState());
    }
    world.setBlockState(hopperAt, Blocks.HOPPER.getDefaultState());
    var journal = journal();
    for (String stage : List.of("write", "sync", "directory-force", "read", "success"))
      for (boolean after : List.of(false, true)) {
        var source = NativeInventories.at(world, a);
        var output = NativeInventories.at(world, b);
        var recipient = NativeInventories.at(world, recipientAt);
        var hopper = (net.minecraft.block.entity.HopperBlockEntity) world.getBlockEntity(hopperAt);
        source.clear();
        output.clear();
        recipient.clear();
        hopper.clear();
        var player = c.createMockCreativeServerPlayerInWorld();
        player.getInventory().clear();
        var expected = keepsake(world);
        source.setStack(0, expected.copy());
        String id = journal.issue();
        var normal = new NativeStoreCustody(world, id, journal);
        NativeCustody.begin(id, normal.prepare(a, 0, b, 0), journal::put, normal);
        NativeCustody.recover(id, journal.get(id), false, journal::put, normal);
        var playerFile =
            Files.createTempDirectory("custody-third-player-").resolve("inventory.nbt");
        var fired = new java.util.concurrent.atomic.AtomicBoolean();
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var guarded =
            new NativeStoreCustody(
                world,
                id,
                journal,
                (name, post) -> {
                  attempts.incrementAndGet();
                  // Deliberately force actual native collection reentrantly at every IO boundary.
                  // Production performs this whole call on the server thread without yielding.
                  var taken = output.removeStack(0);
                  player.getInventory().insertStack(taken);
                  net.minecraft.block.entity.HopperBlockEntity.extract(world, hopper);
                  for (int slot = 0; slot < hopper.size(); slot++) {
                    var stack = hopper.removeStack(slot);
                    if (!stack.isEmpty()) recipient.setStack(slot, stack);
                  }
                  var savedPlayer = new NbtCompound();
                  savedPlayer.put("Inventory", player.getInventory().writeNbt(new NbtList()));
                  CustodyJournal.write(playerFile, savedPlayer);
                  NativeStoreCustody.persist(world, recipientAt);
                  c.assertTrue(
                      player.getInventory().isEmpty() && recipient.isEmpty() && hopper.isEmpty(),
                      "Player/hopper cannot acquire unproven native credit, even on failure");
                  c.assertTrue(
                      output.isEmpty(), "Proof boundaries contain no live/public admission stack");
                  if (name.equals(stage) && post == after && fired.compareAndSet(false, true))
                    throw new java.io.IOException("Injected target proof " + name);
                });
        boolean failed = false;
        try {
          NativeCustody.recover(id, journal.get(id), false, journal::put, guarded);
        } catch (java.io.IOException expectedFailure) {
          failed = true;
        }
        c.assertTrue(
            attempts.get() > 0, "Collection was attempted BETWEEN admission intent and proof");
        c.assertEquals(failed, !stage.equals("success"), "Requested target IO outcome exercised");
        if (failed)
          c.assertTrue(
              output.isEmpty(), "IO failure leaves private custody; never an unproven public item");
        else {
          c.assertTrue(
              ItemStack.areEqual(expected, output.getStack(0)),
              "Successful proof publishes exact native payload");
          // Ordinary real hopper pickup is allowed after durable proof, before WAL done.
          c.assertTrue(
              net.minecraft.block.entity.HopperBlockEntity.extract(world, hopper),
              "Post-proof normal native pickup stays accessible");
          recipient.setStack(0, hopper.removeStack(0));
          recipient.markDirty();
          NativeStoreCustody.persist(world, b);
          NativeStoreCustody.persist(world, recipientAt);
        }
        var sourceDisk = NativeStoreCustody.persist(world, a);
        // Read independently saved target; do NOT save its empty live state over a staged credit.
        var raw = world.getChunkManager().getChunkIoWorker();
        if (!(raw instanceof net.minecraft.world.storage.StorageIoWorker worker))
          throw new AssertionError("Unsupported native worker");
        worker.completeAll(true).join();
        var outputDisk = worker.readChunkData(new ChunkPos(b)).join().orElseThrow();
        var recipientDisk = NativeStoreCustody.persist(world, recipientAt);
        reloadParticipant(world, a, sourceDisk);
        reloadParticipant(world, b, outputDisk);
        reloadParticipant(world, recipientAt, recipientDisk);
        // Fresh independent player inventory NBT and journal objects, not live store reuse.
        var freshPlayer = c.createMockCreativeServerPlayerInWorld();
        freshPlayer.getInventory().clear();
        freshPlayer
            .getInventory()
            .readNbt(CustodyJournal.read(playerFile).getList("Inventory", 10));
        try {
          for (int restart = 0; restart < 6; restart++) {
            var fresh = new CustodyJournal(journal.path());
            NativeCustody.recover(
                id, fresh.get(id), false, fresh::put, new NativeStoreCustody(world, id, fresh));
            journal = fresh;
          }
          int count = 0;
          for (var inv :
              List.of(
                  NativeInventories.at(world, a),
                  NativeInventories.at(world, b),
                  NativeInventories.at(world, recipientAt),
                  freshPlayer.getInventory()))
            for (int slot = 0; slot < inv.size(); slot++) {
              var stack = inv.getStack(slot);
              if (!stack.isEmpty()) {
                c.assertTrue(
                    ItemStack.areEqual(expected, stack),
                    "Every surviving native component remains exact");
                count += stack.getCount();
              }
            }
          c.assertEquals(
              count,
              1,
              "Source/target/third/player conservation after independent saves and repeated fresh"
                  + " recovery");
          c.assertEquals(
              journal.get(id).getString("phase"),
              "done",
              "One durable admission, no replayed completed output");
        } finally {
          freshPlayer.discard();
          player.discard();
        }
      }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody-io", tickLimit = 400)
  public void custodyActualChunkIoFailuresReconstructNewParticipantsAndJournalAtEveryBoundary(
      TestContext c) throws Exception {
    var world = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1)).east(40000);
    var b = a.east(3);
    world.getChunk(a);
    world.getChunk(b);
    world.setBlockState(a, Blocks.BARREL.getDefaultState());
    world.setBlockState(b, Blocks.BARREL.getDefaultState());
    var journal = journal();
    for (String side : List.of("source", "admission"))
      for (String stage : List.of("write", "sync", "directory-force", "read"))
        for (boolean after : List.of(false, true)) {
          var source = NativeInventories.at(world, a);
          var output = NativeInventories.at(world, b);
          source.clear();
          output.clear();
          var expected = keepsake(world);
          source.setStack(0, expected.copy());
          String id = journal.issue();
          var normal = new NativeStoreCustody(world, id, journal);
          var record = normal.prepare(a, 0, b, 0);
          NativeCustody.begin(id, record, journal::put, normal);
          if (side.equals("admission")) {
            NativeCustody.recover(id, journal.get(id), false, journal::put, normal);
          }
          var fired = new java.util.concurrent.atomic.AtomicBoolean();
          var failing =
              new NativeStoreCustody(
                  world,
                  id,
                  journal,
                  (name, post) -> {
                    if (name.equals(stage) && post == after && fired.compareAndSet(false, true))
                      throw new java.io.IOException("Injected checked physical chunk " + name);
                  });
          boolean failed = false;
          try {
            NativeCustody.recover(id, journal.get(id), false, journal::put, failing);
          } catch (java.io.IOException expectedFailure) {
            failed = true;
          }
          c.assertTrue(
              failed && fired.get(),
              "Actual checked chunk boundary must fail, never authorize retirement");
          c.assertTrue(
              !NativeCustody.terminal(journal.get(id)), "IO failure retains journal payload");
          // Persist independently in both orders, then rebuild all native participants and WAL.
          NbtCompound sourceDisk, outputDisk;
          if (after) {
            sourceDisk = NativeStoreCustody.persist(world, a);
            outputDisk = NativeStoreCustody.persist(world, b);
          } else {
            outputDisk = NativeStoreCustody.persist(world, b);
            sourceDisk = NativeStoreCustody.persist(world, a);
          }
          reloadParticipant(world, a, sourceDisk);
          reloadParticipant(world, b, outputDisk);
          journal = new CustodyJournal(journal.path());
          for (int restart = 0; restart < 6; restart++) {
            var fresh = new CustodyJournal(journal.path());
            NativeCustody.recover(
                id, fresh.get(id), false, fresh::put, new NativeStoreCustody(world, id, fresh));
            journal = fresh;
          }
          c.assertTrue(
              NativeInventories.at(world, a).isEmpty(),
              "Reconstructed source remains debited once");
          c.assertTrue(
              ItemStack.areEqual(expected, NativeInventories.at(world, b).getStack(0)),
              "New native inventories retain exact metadata across checked IO failures");
          c.assertEquals(
              journal.get(id).getString("phase"), "done", "Repeated reconstruction completes once");
        }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody", tickLimit = 400)
  public void custodyPhysicalChunkDiskReconstructionAcrossBorderPreservesExactComponents(
      TestContext c) throws Exception {
    var w = c.getWorld();
    var base = c.getAbsolutePos(new BlockPos(1, 2, 1)).east(10000);
    // Real two distinct chunk records, independent of structure placement alignment.
    var a = new BlockPos((base.getX() & ~15) + 15, base.getY(), base.getZ());
    var b = a.east();
    w.getChunk(a);
    w.getChunk(b);
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var source = NativeInventories.at(w, a);
    var output = NativeInventories.at(w, b);
    var item = keepsake(w);
    source.setStack(0, item.copy());
    source.markDirty();
    var j = journal();
    String id = j.issue();
    var adapter = new NativeStoreCustody(w, id, j);
    var record = adapter.prepare(a, 0, b, 0);
    NativeCustody.begin(id, record, j::put, adapter);
    NativeCustody.recover(
        id, j.get(id), false, j::put,
        adapter); // Checked durable source debit before output can be admitted.
    var savedSource = NativeStoreCustody.persist(w, a);
    var restoredSource = reconstructed(w, a, savedSource);
    c.assertTrue(
        restoredSource != source && restoredSource.isEmpty(),
        "NEW inventory from actual saved chunk has source debit");
    c.assertTrue(
        savedSource
            .getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
            .getCompound(NativeStoreCustody.RECEIPTS_ID)
            .contains(id + "/debit"),
        "Source receipt co-saved with actual physical inventory");
    // Both chunk save orders while independent journal reloads use new object graphs.
    for (boolean sourceFirst : new boolean[] {true, false}) {
      if (sourceFirst) {
        NativeStoreCustody.persist(w, a);
        NativeStoreCustody.persist(w, b);
      } else {
        NativeStoreCustody.persist(w, b);
        NativeStoreCustody.persist(w, a);
      }
      if (!NativeCustody.terminal(j.get(id)))
        NativeCustody.recover(id, j.get(id), false, j::put, new NativeStoreCustody(w, id, j));
    }
    for (int n = 0; n < 5; n++)
      NativeCustody.recover(id, j.get(id), false, j::put, new NativeStoreCustody(w, id, j));
    var savedOutput = NativeStoreCustody.persist(w, b);
    var restoredOutput = reconstructed(w, b, savedOutput);
    c.assertTrue(
        restoredOutput != output && ItemStack.areEqual(item, restoredOutput.getStack(0)),
        "Named enchanted damaged custom components survive disk chunk reconstruction");
    c.assertEquals(
        j.get(id).getString("phase"),
        "done",
        "Output receipt verified before durable owner retired");
    // Freely accessible output is consumed by ordinary native removeStack, like player/hopper take.
    output.removeStack(0);
    output.markDirty();
    NativeStoreCustody.persist(w, b);
    for (int n = 0; n < 5; n++)
      NativeCustody.recover(id, j.get(id), false, j::put, new NativeStoreCustody(w, id, j));
    c.assertTrue(output.isEmpty(), "Completed output is never replayed after native removal");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody", tickLimit = 400)
  public void custodyDoubleChestPhysicalHalvesAliasesAndReplacementFailClosed(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1)).east(20000);
    var b = a.east();
    var dest = a.south(3);
    w.getChunk(a);
    w.getChunk(b);
    w.getChunk(dest);
    var chest = Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH);
    w.setBlockState(a, chest.with(ChestBlock.CHEST_TYPE, net.minecraft.block.enums.ChestType.LEFT));
    w.setBlockState(
        b, chest.with(ChestBlock.CHEST_TYPE, net.minecraft.block.enums.ChestType.RIGHT));
    w.setBlockState(dest, Blocks.BARREL.getDefaultState());
    var slots = NativeStoreCustody.slots(w, a);
    c.assertEquals(slots.size(), 54, "Resolve real double chest physical halves");
    var physical = slots.get(30);
    physical.inventory().setStack(physical.index(), keepsake(w));
    var j = journal();
    String id = j.issue();
    var adapter = new NativeStoreCustody(w, id, j);
    boolean alias = false;
    try {
      adapter.prepare(a, 30, b, 0);
    } catch (IllegalArgumentException expected) {
      alias = true;
    }
    c.assertTrue(alias, "Reject both aliases of real double chest");
    var r = adapter.prepare(a, 30, dest, 0);
    c.assertEquals(
        r.getCompound("source").getLong("pos"),
        physical.entity().getPos().asLong(),
        "Source receipt binds actual owning half");
    NativeCustody.begin(id, r, j::put, adapter);
    NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    c.assertTrue(
        physical.inventory().getStack(physical.index()).isEmpty(),
        "Only selected physical source slot debited");
    // Replacing with an identical vanilla block has a different incarnation, never guessed equal.
    w.setBlockState(dest, Blocks.AIR.getDefaultState());
    w.setBlockState(dest, Blocks.BARREL.getDefaultState());
    boolean replaced = false;
    try {
      NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    } catch (IllegalArgumentException expected) {
      replaced = true;
    }
    c.assertTrue(
        replaced && j.get(id).getString("phase").equals("owned"),
        "Replaced output leaves exact durable payload owned");
    NativeCustody.recover(id, j.get(id), true, j::put, adapter);
    NativeCustody.recover(id, j.get(id), true, j::put, adapter);
    c.assertTrue(
        ItemStack.areEqual(keepsake(w), physical.inventory().getStack(0)),
        "Cancel returns exact native payload to original physical source half");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody", tickLimit = 400)
  public void custodyEditedSourceFullOutputAndMissingJournalNeverGuessOrOverwrite(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1)).east(30000);
    var b = a.east(3);
    w.getChunk(a);
    w.getChunk(b);
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var source = NativeInventories.at(w, a);
    var output = NativeInventories.at(w, b);
    source.setStack(0, keepsake(w));
    var j = journal();
    String id = j.issue();
    var adapter = new NativeStoreCustody(w, id, j);
    var r = adapter.prepare(a, 0, b, 0);
    // Changed components are not equality by item id; never debit the replacement.
    j.put(id, r);
    var edited = keepsake(w);
    edited.setDamage(48);
    source.setStack(0, edited);
    boolean refused = false;
    try {
      adapter.debit(r);
    } catch (IllegalArgumentException expected) {
      refused = true;
    }
    c.assertTrue(
        refused && ItemStack.areEqual(source.getStack(0), edited),
        "Component edit refuses debit without destructive guesses");
    NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    c.assertEquals(
        j.get(id).getString("phase"), "aborted", "Unsaved source debit aborts without replay");
    String next = j.issue();
    adapter = new NativeStoreCustody(w, next, j);
    r = adapter.prepare(a, 0, b, 0);
    NativeCustody.begin(next, r, j::put, adapter);
    NativeCustody.recover(next, j.get(next), false, j::put, adapter);
    for (int n = 0; n < output.size(); n++) output.setStack(n, new ItemStack(Items.DIAMOND, 64));
    boolean full = false;
    try {
      NativeCustody.recover(next, j.get(next), false, j::put, adapter);
    } catch (IllegalArgumentException expected) {
      full = true;
    }
    c.assertTrue(
        full && j.get(next).getString("phase").equals("owned"),
        "Full output preserves durable native owner");
    c.assertEquals(
        output.getStack(0).getCount(), 64, "Player items remain accessible and untouched");
    output.setStack(4, ItemStack.EMPTY);
    NativeCustody.recover(next, j.get(next), false, j::put, adapter);
    NativeCustody.recover(next, j.get(next), false, j::put, adapter);
    c.assertTrue(
        ItemStack.areEqual(edited, output.getStack(4)),
        "Recovery uses freshly empty capacity without replacing player items");
    // Missing operation on an unrelated journal cannot silently claim receipts from this store.
    var missing = journal();
    boolean orphan = false;
    try {
      new NativeStoreCustody(w, "unrelated", missing).prepare(a, 0, b, 0);
    } catch (IllegalStateException expected) {
      orphan = true;
    }
    c.assertTrue(orphan, "Missing journal operation with physical receipts refuses new handoff");
    c.complete();
  }
  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody-retire", tickLimit = 2000)
  public void custodyOverTwiceLifetimeLimitReclaimsActualReceiptsAndRejectsStaleNativeOrders(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1));
    var b = a.east(17);
    w.getChunk(a); w.getChunk(b);
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var foreign = new NbtCompound(); foreign.putString("foreign:chunk", "preserved");
    ((AttachmentTarget) w.getWorldChunk(a)).setAttached(NativeStoreCustody.IDENTITY, foreign);
    var item = keepsake(w);
    var file = journal().path();
    String[] first = {null};
    for (int iteration = 0; iteration < 520; iteration++) {
      final int n = iteration;
      c.runAtTick(n + 1, () -> {
        try {
          var j = new CustodyJournal(file);
          var input = NativeInventories.at(w, a);
          var output = NativeInventories.at(w, b);
          input.setStack(0, item.copy()); input.markDirty();
          String id = j.issue(); if (first[0] == null) first[0] = id;
          var adapter = new NativeStoreCustody(w, id, j);
          var original = adapter.prepare(a, 0, b, 0);
          NativeCustody.begin(id, original, j::put, adapter);
          boolean cancel = n % 2 == 1;
          for (int step = 0; step < 3; step++)
            NativeCustody.recover(id, j.get(id), cancel, j::put, adapter);
          c.assertTrue(NativeCustody.terminal(j.get(id)), "Terminal transfer before cleanup");
          var recipient = cancel ? input : output;
          var saved = NativeStoreCustody.persist(w, cancel ? a : b);
          c.assertTrue(ItemStack.areEqual(item, reconstructed(w, cancel ? a : b, saved).getStack(0)),
              "Actual serialized exact native payload conserved");
          recipient.removeStack(0); recipient.markDirty();
          NativeStoreCustody.persist(w, cancel ? a : b);
          adapter.retire(j.get(id));
          j = new CustodyJournal(j.path());
          c.assertTrue(j.ids().isEmpty() && j.reservations().isEmpty(), "WAL remains bounded");
          c.assertTrue(Files.size(j.path()) < 1024, "Physical journal stays bounded");
          for (var at : List.of(a, b)) {
            var snapshot = NativeStoreCustody.persist(w, at);
            c.assertTrue(snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
                .getCompound(NativeStoreCustody.RECEIPTS_ID).isEmpty(), "Physical receipts reclaimed");
            if (at.equals(a))
              c.assertTrue(snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY)
                  .getCompound("living_villages:custody_store").equals(foreign),
                  "Unrelated native chunk metadata preserved");
            reloadParticipant(w, at, snapshot);
          }
          // Both a recent prepared record and the first retired ID must fail BEFORE debit.
          for (String stale : List.of(first[0], id)) {
            var staleJson = new com.google.gson.JsonObject();
            staleJson.addProperty("version", 2); staleJson.addProperty("id", stale);
            c.assertFalse(ServiceCustody.issued(j, staleJson), "Independently restored service JSON has no checked admission");
            boolean rejected = false;
            try { NativeCustody.begin(stale, original, j::put, new NativeStoreCustody(w, stale, j)); }
            catch (java.io.IOException expected) { rejected = true; }
            c.assertTrue(rejected, "Retired ID cannot debit or output after fresh reconstruction");
          }
          c.assertTrue(input.isEmpty() && output.isEmpty(), "No replay after recipient pickup");
          if (n == 519) c.complete();
        } catch (Exception ex) { throw new RuntimeException(ex); }
      });
    }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody-retire-io", tickLimit = 2000)
  public void custodyRetirementEveryActualChunkBoundaryPreservesPayloadAndResumes(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1));
    var b = a.east(17);
    w.getChunk(a); w.getChunk(b);
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var j = journal();
    var item = keepsake(w);
    for (int participant = 1; participant <= 2; participant++)
      for (String stage : List.of("write", "sync", "directory-force", "read"))
        for (boolean after : List.of(false, true)) {
          NativeInventories.at(w, a).setStack(0, item.copy());
          String id = j.issue();
          var normal = new NativeStoreCustody(w, id, j);
          var original = normal.prepare(a, 0, b, 0);
          NativeCustody.begin(id, original, j::put, normal);
          for (int step = 0; step < 3; step++) NativeCustody.recover(id, j.get(id), false, j::put, normal);
          final int targetParticipant = participant;
          var count = new java.util.concurrent.atomic.AtomicInteger();
          var failing = new NativeStoreCustody(w, id, j, (name, post) -> {
            if (stage.equals(name) && post == after && count.incrementAndGet() == targetParticipant)
              throw new java.io.IOException("terminal cleanup proof fault");
          });
          boolean rejected = false;
          try { failing.retire(j.get(id)); } catch (java.io.IOException expected) { rejected = true; }
          c.assertTrue(rejected && j.get(id) != null, "Uncertain cleanup retains terminal authority");
          for (var at : List.of(a, b)) {
            var snapshot = ((net.minecraft.world.storage.StorageIoWorker) w.getChunkManager().getChunkIoWorker()).readChunkData(new ChunkPos(at)).join().orElseThrow();
            reloadParticipant(w, at, snapshot);
          }
          j = new CustodyJournal(j.path());
          new NativeStoreCustody(w, id, j).retire(j.get(id));
          var saved = NativeStoreCustody.persist(w, b);
          c.assertTrue(ItemStack.areEqual(item, reconstructed(w, b, saved).getStack(0)), "Cleanup never touches native output");
          NativeInventories.at(w, b).removeStack(0);
          NativeStoreCustody.persist(w, b);
          c.assertTrue(j.get(id) == null, "Retry reclaims terminal authority");
        }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody-unloaded", tickLimit = 400)
  public void custodyUnloadedTerminalChunksRetainBoundedHistoryAndNeverForceLoad(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var j = journal();
    var far = new BlockPos(20000000, 64, 20000000);
    c.assertFalse(w.isChunkLoaded(far), "Fixture receipt chunk starts unloaded");
    var address = new NbtCompound();
    address.putLong("pos", far.asLong()); address.putInt("slot", 0); address.putUuid("store", UUID.randomUUID());
    String id = j.issue();
    var r = NativeCustody.prepared(address, address, (NbtCompound) keepsake(w).encode(w.getRegistryManager()));
    j.put(id, r); r.putString("phase", "aborted"); r.remove("payload"); j.put(id, r);
    boolean held = false;
    try { new NativeStoreCustody(w, id, j).retire(j.get(id)); }
    catch (IllegalArgumentException expected) { held = true; }
    c.assertTrue(held && j.get(id) != null, "Unloaded terminal receipt authority remains retained");
    c.assertFalse(w.isChunkLoaded(far), "Maintenance never force loads or guesses receipt absence");
    for (int n = 1; n < CustodyJournal.LIMIT; n++) j.issue();
    boolean full = false;
    try { j.issue(); } catch (IllegalArgumentException expected) { full = true; }
    c.assertTrue(full && j.ids().size() + j.reservations().size() == 256, "Bounded capacity refuses safely");
    for (String reservation : j.reservations()) j.retire(reservation);
    c.assertTrue(j.reserved(j.issue()), "Capacity refusal does not poison a healthy writer");
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "custody-unissued", tickLimit = 400)
  public void custodyProductionBeginRefusesValidUnissuedVersionTwoBeforeNativeMutation(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var a = c.getAbsolutePos(new BlockPos(1, 2, 1));
    var b = c.getAbsolutePos(new BlockPos(3, 2, 1));
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var original = keepsake(w);
    NativeInventories.at(w, a).setStack(0, original.copy());
    var order = com.google.gson.JsonParser.parseString("""
        {"version":2,"id":"never-issued-v2-production","village":"town","staff":"staff",
         "role":"storekeeper","service":"native_delivery","definition":1,"source":0,
         "destination":1,"slot":0,"progress":2,"state":"prepared","reason":"Native handoff prepared"}
        """).getAsJsonObject();
    order.addProperty("source", a.asLong());
    order.addProperty("destination", b.asLong());
    var before = order.deepCopy();
    c.assertTrue(ServiceEngine.supported(order), "Version2 JSON is valid scheduling data");
    var journal = ServiceCustody.journal(w);
    var ids = journal.ids();
    var reservations = journal.reservations();
    boolean refused = false;
    try { ServiceCustody.begin(w, order, 0); }
    catch (IllegalArgumentException expected) { refused = true; }
    c.assertTrue(refused, "Actual production handoff requires checked issuance, not valid JSON alone");
    c.assertTrue(ItemStack.areEqual(original, NativeInventories.at(w, a).getStack(0)), "Unissued order cannot debit native supplies");
    c.assertTrue(NativeInventories.at(w, b).isEmpty(), "Unissued order cannot publish output");
    c.assertTrue(ids.equals(journal.ids()) && reservations.equals(journal.reservations()), "Refusal never writes authority");
    c.assertTrue(before.equals(order), "Unissued JSON remains unchanged");
    c.complete();
  }

  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      batchId = "storekeeper-merge",
      tickLimit = 600)
  public void storekeeperSameChunkMergeEveryExtractionAndAdmissionFaultRestartAndThirdRecipient(
      TestContext c) throws Exception {
    var w = c.getWorld();
    for (String phase : List.of("extract", "owned"))
      for (String boundary : List.of("write", "sync", "directory-force", "read", "success"))
        for (boolean after : List.of(false, true)) {
          // Both physical stores MUST live in one chunk: this is the atomic two-input debit
          // boundary.
          var near = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(90000);
          var chunk = new ChunkPos(near);
          var a = new BlockPos(chunk.getStartX() + 2, near.getY(), chunk.getStartZ() + 2);
          var b = a.east(4);
          var third = b.south(4);
          w.getChunk(a);
          for (var at : List.of(a, b, third)) w.setBlockState(at, Blocks.BARREL.getDefaultState());
          var from = NativeInventories.at(w, a);
          var to = NativeInventories.at(w, b);
          var recipient = NativeInventories.at(w, third);
          var input = new ItemStack(Items.WHEAT, 8);
          input.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Seed reserve"));
          var custom = new NbtCompound();
          custom.putString("foreign:owner", "retain opaque data");
          input.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
          var old = input.copyWithCount(40);
          from.setStack(0, input.copy());
          to.setStack(0, old.copy());
          var file = Files.createTempDirectory("lv-sort-restart-").resolve("wal.nbt");
          var j = new CustodyJournal(file);
          var id = j.issue();
          var adapter = new NativeStoreCustody(w, id, j);
          var r = adapter.prepare(a, 0, b, 0, true);
          NativeCustody.begin(id, r, j::put, adapter);
          c.assertTrue(
              from.getStack(0).isEmpty() && to.getStack(0).isEmpty(),
              "Both merge inputs private before first proof");
          if (phase.equals("owned")) NativeCustody.recover(id, j.get(id), false, j::put, adapter);
          var fault =
              new NativeStoreCustody(
                  w,
                  id,
                  j,
                  (name, edge) -> {
                    if (name.equals(boundary) && edge == after)
                      throw new java.io.IOException("Injected merge " + boundary);
                  });
          try {
            NativeCustody.recover(id, j.get(id), false, j::put, fault);
          } catch (java.io.IOException expected) {
          }
          // A public player/hopper can never collect either unproven merged input.
          c.assertTrue(from.getStack(0).isEmpty(), "Source input never exposed on proof failure");
          if (!boundary.equals("success") || phase.equals("extract"))
            c.assertTrue(to.getStack(0).isEmpty(), "No public merged item before credit proof");
          var disk =
              ((net.minecraft.world.storage.StorageIoWorker) w.getChunkManager().getChunkIoWorker())
                  .readChunkData(new ChunkPos(a))
                  .join()
                  .orElseThrow();
          reloadParticipant(w, a, disk);
          reloadParticipant(w, b, disk);
          j = new CustodyJournal(file);
          adapter = new NativeStoreCustody(w, id, j);
          for (int n = 0; n < 8 && !NativeCustody.terminal(j.get(id)); n++)
            NativeCustody.recover(id, j.get(id), false, j::put, adapter);
          from = NativeInventories.at(w, a);
          to = NativeInventories.at(w, b);
          boolean aborted = j.get(id).getString("phase").equals("aborted");
          c.assertTrue(
              aborted
                  ? ItemStack.areEqual(from.getStack(0), input)
                      && ItemStack.areEqual(to.getStack(0), old)
                  : from.getStack(0).isEmpty()
                      && ItemStack.areEqual(to.getStack(0), input.copyWithCount(48)),
              "Restart has exactly original pair OR one native merged stack");
          if (!aborted) {
            recipient.setStack(0, to.removeStack(0));
            NativeStoreCustody.persist(w, third);
            NativeStoreCustody.persist(w, b);
            j = new CustodyJournal(file);
            adapter = new NativeStoreCustody(w, id, j);
            NativeCustody.recover(id, j.get(id), false, j::put, adapter);
            c.assertTrue(
                to.getStack(0).isEmpty() && recipient.getStack(0).getCount() == 48,
                "Third recipient pickup never replays completed merge");
          }
          adapter.retire(j.get(id));
        }
    c.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "storekeeper-merge")
  public void storekeeperMergeRejectsMetadataChangesCrossChunkInputsAndFullOutputRetainsCustody(
      TestContext c) throws Exception {
    var w = c.getWorld();
    var near = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(100000);
    var chunk = new ChunkPos(near);
    var a = new BlockPos(chunk.getStartX() + 2, near.getY(), chunk.getStartZ() + 2);
    var b = a.east(4);
    var remote = a.east(32);
    for (var at : List.of(a, b, remote)) {
      w.getChunk(at);
      w.setBlockState(at, Blocks.BARREL.getDefaultState());
    }
    var from = NativeInventories.at(w, a);
    var to = NativeInventories.at(w, b);
    var j = journal();
    String id = j.issue();
    var adapter = new NativeStoreCustody(w, id, j);
    var input = new ItemStack(Items.WHEAT, 8);
    from.setStack(0, input.copy());
    var named = input.copyWithCount(40);
    named.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Other owner"));
    to.setStack(0, named);
    boolean rejected = false;
    try {
      adapter.prepare(a, 0, b, 0, true);
    } catch (IllegalArgumentException expected) {
      rejected = true;
    }
    c.assertTrue(
        rejected && from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 40,
        "Different names never merge");
    to.setStack(0, input.copyWithCount(40));
    var r = adapter.prepare(a, 0, b, 0, true);
    to.setStack(0, input.copyWithCount(39));
    rejected = false;
    try {
      NativeCustody.begin(id, r, j::put, adapter);
    } catch (IllegalArgumentException expected) {
      rejected = true;
    }
    c.assertTrue(
        rejected && from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 39,
        "Player edit before debit leaves both actual inputs intact");
    NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    adapter.retire(j.get(id));
    NativeInventories.at(w, remote).setStack(0, named.copy());
    rejected = false;
    try {
      adapter.prepare(a, 0, remote, 0, true);
    } catch (IllegalArgumentException expected) {
      rejected = true;
    }
    c.assertTrue(rejected, "Incompatible cross-chunk native components fail before any debit");
    to.setStack(0, input.copyWithCount(40));
    id = j.issue();
    adapter = new NativeStoreCustody(w, id, j);
    r = adapter.prepare(a, 0, b, 0, true);
    NativeCustody.begin(id, r, j::put, adapter);
    NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    for (int n = 0; n < 27; n++) to.setStack(n, new ItemStack(Items.STONE, 64));
    rejected = false;
    try {
      NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    } catch (IllegalArgumentException expected) {
      rejected = true;
    }
    c.assertTrue(
        rejected && j.get(id).getString("phase").equals("owned"),
        "Full public output retains exact combined native custody");
    to.setStack(2, ItemStack.EMPTY);
    for (int n = 0; n < 5 && !NativeCustody.terminal(j.get(id)); n++)
      NativeCustody.recover(id, j.get(id), false, j::put, adapter);
    c.assertTrue(
        to.getStack(2).getCount() == 48 && to.getStack(0).isOf(Items.STONE),
        "Fresh empty slot accepts retained merge without overwriting player edits");
    adapter.retire(j.get(id));
    c.complete();
  }

  private static NbtCompound disk(net.minecraft.server.world.ServerWorld w, BlockPos at) {
    return ((net.minecraft.world.storage.StorageIoWorker) w.getChunkManager().getChunkIoWorker())
        .readChunkData(new ChunkPos(at))
        .join()
        .orElseThrow();
  }

  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      batchId = "storekeeper-cross",
      tickLimit = 1200)
  public void storekeeperCrossChunkBoundaryMergeEveryIoFaultIndependentReloadAndThirdRecipient(
      TestContext c) throws Exception {
    var w = c.getWorld();
    for (String phase : List.of("source", "base", "admission"))
      for (String boundary : List.of("write", "sync", "directory-force", "read", "success"))
        for (boolean after : List.of(false, true)) {
          var near = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(120000);
          var chunk = new ChunkPos(near);
          var a = new BlockPos(chunk.getStartX() + 15, near.getY(), chunk.getStartZ() + 4);
          var b = a.east();
          var third = b.east(32);
          for (var at : List.of(a, b, third)) {
            w.getChunk(at);
            w.setBlockState(at, Blocks.BARREL.getDefaultState());
            NativeInventories.at(w, at).clear();
          }
          var input = new ItemStack(Items.WHEAT, 8);
          input.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Boundary reserve"));
          var custom = new NbtCompound();
          custom.putString("foreign:owner", "opaque native cross-chunk components");
          input.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(custom));
          input.addEnchantment(
              w.getRegistryManager()
                  .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
                  .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
              2);
          var from = NativeInventories.at(w, a);
          var to = NativeInventories.at(w, b);
          from.setStack(0, input.copy());
          to.setStack(0, input.copyWithCount(40));
          for (int n = 1; n < 27; n++) to.setStack(n, new ItemStack(Items.STONE, 64));
          c.assertTrue(
              StorekeeperService.output(to, input, true) == 0,
              "x15/x16 full destination has compatible merge space before empty-slot search");
          NativeStoreCustody.persist(w, third);
          var path = Files.createTempDirectory("lv-cross-merge-").resolve("wal.nbt");
          var j = new CustodyJournal(path);
          String id = j.issue();
          var adapter = new NativeStoreCustody(w, id, j);
          var r = adapter.prepare(a, 0, b, 0, true);
          NativeCustody.begin(id, r, j::put, adapter);
          c.assertTrue(
              from.getStack(0).isEmpty()
                  && to.getStack(0).getCount() == 40
                  && NativeStoreCustody.payload(w, j.get(id)).getCount() == 8,
              "Initial WAL owns source8 only; public base40 is not fabricated ownership");
          if (phase.equals("admission"))
            NativeCustody.recover(id, j.get(id), false, j::put, adapter);
          var hits = new int[] {0};
          int occurrence = phase.equals("base") ? 2 : 1;
          var fault =
              new NativeStoreCustody(
                  w,
                  id,
                  j,
                  (name, edge) -> {
                    if (name.equals(boundary) && edge == after && ++hits[0] == occurrence)
                      throw new java.io.IOException(
                          "Injected cross merge " + phase + " " + boundary);
                  });
          try {
            NativeCustody.recover(id, j.get(id), false, j::put, fault);
          } catch (java.io.IOException expected) {
          }
          c.assertTrue(from.getStack(0).isEmpty(), "No source remainder can escape failed proof");
          c.assertTrue(
              to.getStack(0).isEmpty()
                  || to.getStack(0).getCount() == 40
                  || boundary.equals("success")
                      && phase.equals("admission")
                      && to.getStack(0).getCount() == 48,
              "Only original public base or fully proven combined stack is visible");
          if (phase.equals("admission") && !boundary.equals("success")) {
            var recipient = NativeInventories.at(w, third);
            NativeInventories.move(to, recipient, 0, 64);
            NativeInventories.move(from, recipient, 0, 64);
            c.assertTrue(
                recipient.getStack(0).isEmpty(),
                "Actual third-recipient native pickup cannot escape unproven inputs/credit");
            NativeStoreCustody.persist(w, third);
          }
          var sourceDisk = disk(w, a);
          var targetDisk = disk(w, b);
          // Reconstruct physical participants independently, in both save/load orders.
          if (after) {
            reloadParticipant(w, b, targetDisk);
            reloadParticipant(w, a, sourceDisk);
          } else {
            reloadParticipant(w, a, sourceDisk);
            reloadParticipant(w, b, targetDisk);
          }
          j = new CustodyJournal(path);
          adapter = new NativeStoreCustody(w, id, j);
          for (int n = 0; n < 10 && !NativeCustody.terminal(j.get(id)); n++)
            NativeCustody.recover(id, j.get(id), false, j::put, adapter);
          from = NativeInventories.at(w, a);
          to = NativeInventories.at(w, b);
          boolean aborted = j.get(id).getString("phase").equals("aborted");
          c.assertTrue(
              aborted
                  ? ItemStack.areEqual(from.getStack(0), input)
                      && ItemStack.areEqual(to.getStack(0), input.copyWithCount(40))
                  : from.getStack(0).isEmpty()
                      && ItemStack.areEqual(to.getStack(0), input.copyWithCount(48)),
              "Restart yields original pair or exactly one compatible native48, no"
                  + " loss/duplication");
          for (int n = 1; n < 27; n++)
            c.assertTrue(
                to.getStack(n).isOf(Items.STONE) && to.getStack(n).getCount() == 64,
                "Full unrelated public slots stay intact");
          if (!aborted) {
            var recipient = NativeInventories.at(w, third);
            recipient.setStack(0, to.removeStack(0));
            NativeStoreCustody.persist(w, b);
            NativeStoreCustody.persist(w, third);
            j = new CustodyJournal(path);
            adapter = new NativeStoreCustody(w, id, j);
            NativeCustody.recover(id, j.get(id), false, j::put, adapter);
            c.assertTrue(
                to.getStack(0).isEmpty()
                    && ItemStack.areEqual(recipient.getStack(0), input.copyWithCount(48)),
                "Third recipient pickup cannot replay combined credit");
          }
          adapter.retire(j.get(id));
          c.assertTrue(
              j.get(id) == null,
              "Terminal cleanup retires all source/base/credit receipts without moving goods");
        }
    c.complete();
  }

  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      batchId = "storekeeper-cross",
      tickLimit = 400)
  public void storekeeperCrossChunkPlayerEditsAndCancellationRespectEachActualInput(TestContext c)
      throws Exception {
    var w = c.getWorld();
    var near = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(130000);
    var chunk = new ChunkPos(near);
    var a = new BlockPos(chunk.getStartX() + 15, near.getY(), chunk.getStartZ() + 4);
    var b = a.east();
    var third = b.east(32);
    for (var at : List.of(a, b, third)) {
      w.getChunk(at);
      w.setBlockState(at, Blocks.BARREL.getDefaultState());
      NativeInventories.at(w, at).clear();
    }
    var from = NativeInventories.at(w, a);
    var to = NativeInventories.at(w, b);
    var input = new ItemStack(Items.WHEAT, 8);
    var j = journal();
    for (boolean extractBase : List.of(false, true)) {
      from.clear();
      to.clear();
      NativeInventories.at(w, third).clear();
      from.setStack(0, input.copy());
      to.setStack(0, input.copyWithCount(40));
      String id = j.issue();
      var adapter = new NativeStoreCustody(w, id, j);
      var r = adapter.prepare(a, 0, b, 0, true);
      NativeCustody.begin(id, r, j::put, adapter);
      if (extractBase) NativeCustody.recover(id, j.get(id), false, j::put, adapter);
      // Player/hopper edits are ordinary inventory reads/writes, never locks or synthetic errors.
      if (!extractBase) NativeInventories.move(to, NativeInventories.at(w, third), 0, 64);
      to.setStack(0, new ItemStack(Items.DIAMOND, 7));
      NativeStoreCustody.persist(w, b);
      NativeStoreCustody.persist(w, third);
      if (!extractBase) {
        boolean waited = false;
        try {
          NativeCustody.recover(id, j.get(id), false, j::put, adapter);
        } catch (IllegalArgumentException expected) {
          waited = true;
        }
        c.assertTrue(
            waited && j.get(id).getString("phase").equals("extract"),
            "Edited original base cannot become stale-count merge authority");
      }
      var path = j.path();
      var savedSource = disk(w, a);
      var savedTarget = disk(w, b);
      reloadParticipant(w, a, savedSource);
      reloadParticipant(w, b, savedTarget);
      j = new CustodyJournal(path);
      adapter = new NativeStoreCustody(w, id, j);
      from = NativeInventories.at(w, a);
      to = NativeInventories.at(w, b);
      for (int n = 0; n < 8 && !NativeCustody.terminal(j.get(id)); n++)
        NativeCustody.recover(id, j.get(id), true, j::put, adapter);
      c.assertTrue(
          extractBase
              ? NativeInventories.at(w, third).getStack(0).isEmpty()
              : NativeInventories.at(w, third).getStack(0).getCount() == 40,
          "Original public base remains with its third recipient when never extracted");
      c.assertTrue(
          from.getStack(0).getCount() == (extractBase ? 48 : 8)
              && to.getStack(0).isOf(Items.DIAMOND)
              && to.getStack(0).getCount() == 7,
          "Cancel returns exactly extracted inputs and preserves player edits");
      adapter.retire(j.get(id));
    }
    c.complete();
  }
}
