package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.PublicDropPublication;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ItemEntity.class)
public abstract class PublicDropItemMixin {
  @Inject(method="tick",at=@At("HEAD"))
  private void publicDrops$tick(CallbackInfo ci) { PublicDropPublication.guard((ItemEntity)(Object)this); }
  @Inject(method="cannotPickup",at=@At("HEAD"),cancellable=true)
  private void publicDrops$pickup(CallbackInfoReturnable<Boolean> ci) {
    if(!PublicDropPublication.mayCollect((ItemEntity)(Object)this))ci.setReturnValue(true);
  }
  @Inject(method="onPlayerCollision",at=@At("HEAD"),cancellable=true)
  private void publicDrops$collision(PlayerEntity player,CallbackInfo ci) {
    if(!PublicDropPublication.mayCollect((ItemEntity)(Object)this))ci.cancel();
  }
}
