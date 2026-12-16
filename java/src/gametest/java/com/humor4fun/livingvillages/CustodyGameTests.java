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
          String id = UUID.randomUUID().toString();
          var normal = new NativeStoreCustody(world, id, journal);
          var record = normal.prepare(a, 0, b, 0);
          NativeCustody.begin(id, record, journal::put, normal);
          if (side.equals("admission")) {
            NativeCustody.recover(id, journal.get(id), false, journal::put, normal);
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
    String id = UUID.randomUUID().toString();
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
    String id = UUID.randomUUID().toString();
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
    String id = UUID.randomUUID().toString();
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
    String next = UUID.randomUUID().toString();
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
}
