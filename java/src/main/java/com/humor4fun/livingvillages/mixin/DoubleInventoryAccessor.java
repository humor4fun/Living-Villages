package com.humor4fun.livingvillages.mixin;

import net.minecraft.inventory.DoubleInventory;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DoubleInventory.class)
public interface DoubleInventoryAccessor {
  @Accessor("first")
  Inventory livingVillages$first();

  @Accessor("second")
  Inventory livingVillages$second();
}
