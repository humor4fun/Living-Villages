package com.humor4fun.livingvillages.mixin;

import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
public abstract class GraveHopperMixin {
  // Hoppers ignore player pickup delay. Staging custody must cover them too.
  @Inject(
      method = "extract(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/entity/ItemEntity;)Z",
      at = @At("HEAD"),
      cancellable = true)
  private static void livingVillages$guardRelease(
      Inventory target, ItemEntity item, CallbackInfoReturnable<Boolean> ci) {
    com.humor4fun.livingvillages.GraveService.guard(item);
    if (item.getCommandTags().contains("living_villages:grave_staging")) ci.setReturnValue(false);
  }
}
