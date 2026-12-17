package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.PublicDropPublication;
import net.minecraft.block.entity.HopperBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
public abstract class PublicDropHopperMixin {
  @Inject(method="extract(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/entity/ItemEntity;)Z",at=@At("HEAD"),cancellable=true)
  private static void publicDrops$extract(Inventory target,ItemEntity item,CallbackInfoReturnable<Boolean> ci) {
    if(!PublicDropPublication.mayCollect(item))ci.setReturnValue(false);
  }
}
