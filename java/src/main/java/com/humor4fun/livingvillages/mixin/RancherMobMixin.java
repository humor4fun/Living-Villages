package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AnimalEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEntity.class)
public abstract class RancherMobMixin {
  @Inject(method="tick",at=@At("HEAD"),cancellable=true)
  private void rancher$holdAnimalSaveDomain(CallbackInfo ci){if((Object)this instanceof AnimalEntity animal&&RancherService.locked(animal))ci.cancel();}
}
