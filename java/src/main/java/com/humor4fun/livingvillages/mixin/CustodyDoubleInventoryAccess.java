package com.humor4fun.livingvillages.mixin;

import net.minecraft.inventory.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DoubleInventory.class)
public interface CustodyDoubleInventoryAccess {
  @Accessor("first")
  Inventory livingVillages$custodyFirst();

  @Accessor("second")
  Inventory livingVillages$custodySecond();
}
