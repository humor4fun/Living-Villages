package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.util.UUID;
import net.minecraft.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/**
 * Restart harness reads independently written native source-chunk, WAL and entity files. No old
 * live inventory, entity, ItemStack or registry compound is reused after the boundary.
 */
class PacketPersistenceTest {
  @TempDir Path dir;
  static RegistryWrapper.WrapperLookup lookup;

  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
    lookup = BuiltinRegistries.createWrapperLookup();
  }

  static ItemStack tool() {
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(51);
    item.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Family tool"));
    var opaque = new NbtCompound();
    opaque.putString("unrecognized-addon", "exact native payload");
    item.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(opaque));
    item.addEnchantment(
        lookup.getWrapperOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 2);
    return item;
  }

  static NbtCompound inventory(ItemStack item) {
    var list = DefaultedList.ofSize(1, ItemStack.EMPTY);
    list.set(0, item.copy());
    var root = new NbtCompound();
    Inventories.writeNbt(root, list, lookup);
    return root;
  }

  static ItemStack item(NbtCompound root) {
    var list = DefaultedList.ofSize(1, ItemStack.EMPTY);
    Inventories.readNbt(root, list, lookup);
    return list.get(0);
  }

  static void receipt(NbtCompound chunk, String key) {
    var receipts = new NbtCompound();
    receipts.putBoolean(key, true);
    var attachments = new NbtCompound();
    attachments.put(DurablePumpPackets.ATTACHMENT_ID, receipts);
    chunk.put("fabric:attachments", attachments);
  }

  static boolean applied(NbtCompound chunk, String key) {
    return chunk
        .getCompound("fabric:attachments")
        .getCompound(DurablePumpPackets.ATTACHMENT_ID)
        .getBoolean(key);
  }

  @Test
  void extractionRestartsFromEveryIndependentSourceCarrierSaveOrderAndIntentBoundary()
      throws Exception {
    for (boolean sourceSaved : new boolean[] {false, true})
      for (boolean carrierSaved : new boolean[] {false, true})
        for (boolean intentCleared : new boolean[] {false, true}) {
          // Clearing intent before a saved source receipt is forbidden by the production barrier.
          if (intentCleared && !sourceSaved) continue;
          var id = UUID.randomUUID().toString();
          var expected = tool();
          var source = inventory(sourceSaved ? ItemStack.EMPTY : expected);
          if (sourceSaved) receipt(source, id + "/extract");
          var wal = inventory(expected);
          wal.putString("phase", intentCleared ? "transit" : "extract");
          var entity = inventory(carrierSaved ? expected : ItemStack.EMPTY);
          // Include source-first, carrier-first and neither/both writes; commit actual files.
          var sourceFile = dir.resolve("source.nbt");
          var carrierFile = dir.resolve("entity.nbt");
          var walFile = dir.resolve("wal.nbt");
          PacketJournal.write(walFile, wal);
          if (carrierSaved) {
            PacketJournal.write(carrierFile, entity);
            PacketJournal.write(sourceFile, source);
          } else {
            PacketJournal.write(sourceFile, source);
            PacketJournal.write(carrierFile, entity);
          }
          source = null;
          entity = null;
          wal = null;
          expected = null;
          var restoredSource = PacketJournal.read(sourceFile);
          var restoredWal = PacketJournal.read(walFile);
          var restoredEntity = PacketJournal.read(carrierFile);
          var owner =
              intentCleared
                  ? DurablePumpPackets.Decision.PACKET_OWNS
                  : DurablePumpPackets.resolve("extract", applied(restoredSource, id + "/extract"));
          var owned =
              owner == DurablePumpPackets.Decision.PACKET_OWNS
                  ? item(restoredWal)
                  : item(restoredSource);
          assertTrue(ItemStack.areEqual(tool(), owned));
          assertEquals(
              1,
              item(restoredSource).getCount()
                  + (owner == DurablePumpPackets.Decision.PACKET_OWNS ? 1 : 0));
          // Independently saved carrier payload is deliberately NOT another owner/commit proof.
          assertEquals(carrierSaved ? 1 : 0, item(restoredEntity).getCount());
          assertEquals(owner, DurablePumpPackets.resolve("extract", sourceSaved));
        }
  }

  @Test
  void arrivalAndReturnRestartsUseInventoryChunkReceiptNeverCarrierEmptiness() throws Exception {
    for (boolean outputSaved : new boolean[] {false, true})
      for (boolean emptyCarrierSaved : new boolean[] {false, true}) {
        var output = inventory(outputSaved ? tool() : ItemStack.EMPTY);
        if (outputSaved) receipt(output, "p/arrival");
        PacketJournal.write(dir.resolve("wal.nbt"), inventory(tool()));
        PacketJournal.write(dir.resolve("output.nbt"), output);
        PacketJournal.write(
            dir.resolve("entity.nbt"), inventory(emptyCarrierSaved ? ItemStack.EMPTY : tool()));
        output = null;
        var out = PacketJournal.read(dir.resolve("output.nbt"));
        var wal = PacketJournal.read(dir.resolve("wal.nbt"));
        var owner = DurablePumpPackets.resolve("arrival", applied(out, "p/arrival"));
        var owned = owner == DurablePumpPackets.Decision.OUTPUT_OWNS ? item(out) : item(wal);
        assertTrue(ItemStack.areEqual(tool(), owned));
        assertEquals(
            1, item(out).getCount() + (owner == DurablePumpPackets.Decision.PACKET_OWNS ? 1 : 0));
        // This is also the return protocol: the admission chunk is the source store's chunk.
        assertEquals(owner, DurablePumpPackets.resolve("arrival", outputSaved));
      }
  }

  @Test
  void abandonedTemporaryWriteKeepsPreviousCommittedNativeJournal() throws Exception {
    var committed = dir.resolve("wal.nbt");
    PacketJournal.write(committed, inventory(tool()));
    var pending = committed.resolveSibling("wal.nbt.pending");
    Files.write(pending, new byte[] {1, 2, 3});
    assertTrue(ItemStack.areEqual(tool(), item(PacketJournal.read(committed))));
    assertThrows(java.io.IOException.class, () -> PacketJournal.read(pending));
  }
}
