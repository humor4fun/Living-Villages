package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.entity.damage.DamageSource;

@Mixin(ItemEntity.class)
public abstract class RancherItemMixin {
  @Inject(method="tryMerge(Lnet/minecraft/entity/ItemEntity;)V",at=@At("HEAD"),cancellable=true)
  private void rancher$keepLayingIdentity(ItemEntity other,CallbackInfo ci){
    if(RancherService.locked((ItemEntity)(Object)this)||RancherService.locked(other)||((AttachmentTarget)this).getAttached(RancherService.EGG)!=null||((AttachmentTarget)other).getAttached(RancherService.EGG)!=null)ci.cancel();
  }
  @Inject(method="tick",at=@At("HEAD"),cancellable=true)
  private void rancher$holdPhysicalItem(CallbackInfo ci){if(RancherService.locked((ItemEntity)(Object)this))ci.cancel();}
  @Inject(method="onPlayerCollision",at=@At("HEAD"),cancellable=true)
  private void rancher$holdPickup(PlayerEntity player,CallbackInfo ci){if(RancherService.locked((ItemEntity)(Object)this))ci.cancel();}
  @Inject(method="damage",at=@At("HEAD"),cancellable=true)
  private void rancher$holdItemDamage(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci){if(RancherService.locked((ItemEntity)(Object)this))ci.setReturnValue(false);}
}
