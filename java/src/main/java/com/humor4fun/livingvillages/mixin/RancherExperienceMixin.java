package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native mating XP belongs to the same unproven physical region as its child. */
@Mixin(ExperienceOrbEntity.class)
public abstract class RancherExperienceMixin {
  @Inject(method="tick",at=@At("HEAD"),cancellable=true)
  private void rancher$holdXp(CallbackInfo ci){if(RancherService.locked((ExperienceOrbEntity)(Object)this))ci.cancel();}
  @Inject(method="onPlayerCollision",at=@At("HEAD"),cancellable=true)
  private void rancher$holdXpPickup(PlayerEntity player,CallbackInfo ci){if(RancherService.locked((ExperienceOrbEntity)(Object)this))ci.cancel();}
}
