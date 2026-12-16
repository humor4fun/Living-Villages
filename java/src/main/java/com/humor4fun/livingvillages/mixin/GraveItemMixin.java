package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.GraveService;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class GraveItemMixin {
  @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
  private void livingVillages$saveReleaseCandidate(
      net.minecraft.nbt.NbtCompound nbt, CallbackInfo ci) {
    GraveService.serializeCandidate((ItemEntity) (Object) this, nbt);
  }

  @Inject(method = "cannotPickup", at = @At("HEAD"))
  private void livingVillages$guardPickup(
      org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) {
    GraveService.guard((ItemEntity) (Object) this);
  }

  @Inject(method = "onPlayerCollision", at = @At("HEAD"))
  private void livingVillages$guardCollision(
      net.minecraft.entity.player.PlayerEntity player, CallbackInfo ci) {
    GraveService.guard((ItemEntity) (Object) this);
  }

  @Inject(method = "tick", at = @At("HEAD"))
  private void livingVillages$guardProjection(CallbackInfo ci) {
    GraveService.guard((ItemEntity) (Object) this);
  }
}
