package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import org.junit.jupiter.api.*;

class StorekeeperTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.createGameVersion();
    Bootstrap.initialize();
  }

  @Test
  void nativeComponentCompatibilityAndCapacityChooseMergeBeforeEmptySlot() {
    var inv = new SimpleInventory(3);
    var item = new ItemStack(Items.WHEAT, 8);
    inv.setStack(1, new ItemStack(Items.WHEAT, 40));
    assertEquals(1, StorekeeperService.output(inv, item, true));
    assertEquals(0, StorekeeperService.output(inv, item, false));
    inv.getStack(1).set(DataComponentTypes.CUSTOM_NAME, Text.literal("Different owner"));
    assertEquals(0, StorekeeperService.output(inv, item, true));
    inv.setStack(0, new ItemStack(Items.STONE, 64));
    inv.setStack(2, new ItemStack(Items.STONE, 64));
    assertEquals(-1, StorekeeperService.output(inv, item, true));
    var tool = new ItemStack(Items.DIAMOND_PICKAXE);
    tool.setDamage(3);
    inv.setStack(1, tool.copy());
    assertEquals(-1, StorekeeperService.output(inv, tool, true));
  }

  @Test
  void categoriesDescribeActualNativeInputs() {
    assertEquals("food", StorekeeperService.category("minecraft:wheat"));
    assertEquals("equipment", StorekeeperService.category("minecraft:iron_pickaxe"));
    assertEquals("wood", StorekeeperService.category("minecraft:oak_log"));
    assertEquals("metal", StorekeeperService.category("minecraft:iron_ingot"));
  }

  @Test
  void crossChunkMergeInputAndCancellationAuthorityCannotChangeAfterDebit() throws Exception {
    var directory = java.nio.file.Files.createTempDirectory("lv-merge-authority-");
    var journal = new CustodyJournal(directory.resolve("wal.nbt"));
    var id = journal.issue();
    var source = new net.minecraft.nbt.NbtCompound();
    source.putLong("pos", 1);
    source.putInt("slot", 0);
    source.putUuid("store", new java.util.UUID(0, 1));
    var destination = source.copy();
    destination.putLong("pos", 16);
    destination.putUuid("store", new java.util.UUID(0, 2));
    var input = new net.minecraft.nbt.NbtCompound();
    input.putString("id", "minecraft:wheat");
    input.putInt("count", 8);
    var record = NativeCustody.prepared(source, destination, input);
    record.put("sortInput", input.copy());
    var base = input.copy();
    base.putInt("count", 40);
    record.put("sortMerge", base);
    record.put("sortBase", destination.copy());
    journal.put(id, record);
    var edited = record.copy();
    edited.putString("phase", "owned");
    edited.getCompound("sortMerge").putInt("count", 41);
    assertThrows(java.io.IOException.class, () -> journal.put(id, edited));
    var cancelled = record.copy();
    cancelled.putString("phase", "owned");
    cancelled.putBoolean("sortBaseSkipped", true);
    cancelled.putBoolean("returning", true);
    journal.put(id, cancelled);
    var resumed = cancelled.copy();
    resumed.putString("phase", "admit");
    resumed.put("admission", source.copy());
    resumed.putBoolean("sortBaseSkipped", false);
    assertThrows(java.io.IOException.class, () -> journal.put(id, resumed));
    assertEquals(cancelled, new CustodyJournal(directory.resolve("wal.nbt")).get(id));
    var second = journal.issue();
    journal.put(second, record);
    var owned = record.copy();
    owned.putString("phase", "owned");
    journal.put(second, owned);
    var late = owned.copy();
    late.putString("phase", "admit");
    late.put("admission", source.copy());
    late.putBoolean("sortBaseSkipped", true);
    late.putBoolean("returning", true);
    assertThrows(java.io.IOException.class, () -> journal.put(second, late));
  }
}
