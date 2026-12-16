package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
public abstract class FactionHopperMixin {
  @Inject(method = "canInsert", at = @At("HEAD"), cancellable = true)
  private static void faction$insert(
      Inventory target,
      ItemStack stack,
      int slot,
      Direction side,
      CallbackInfoReturnable<Boolean> cir) {
    if (FactionCustody.reserved(target, slot)) cir.setReturnValue(false);
  }

  @Inject(method = "canExtract", at = @At("HEAD"), cancellable = true)
  private static void faction$extract(
      Inventory target,
      Inventory source,
      ItemStack stack,
      int slot,
      Direction side,
      CallbackInfoReturnable<Boolean> cir) {
    if (FactionCustody.reserved(source, slot)) cir.setReturnValue(false);
  }
}
