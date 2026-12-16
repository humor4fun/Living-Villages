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
}
