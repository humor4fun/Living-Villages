package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native AI still chooses mating and creates the real offspring and cooldowns. */
@Mixin(AnimalEntity.class)
public abstract class RancherBreedingMixin {
  @Inject(method="breed(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/AnimalEntity;)V",at=@At("HEAD"),cancellable=true)
  private void rancher$headroom(ServerWorld world,AnimalEntity mate,CallbackInfo ci){
    var animal=(AnimalEntity)(Object)this;
    try{if(!RancherService.permitBirth(animal,mate))ci.cancel();}catch(RuntimeException ex){RancherService.hookFailure(animal,ex);ci.cancel();}
  }
  @Redirect(method="breed(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/entity/passive/AnimalEntity;)V",at=@At(value="INVOKE",target="Lnet/minecraft/server/world/ServerWorld;spawnEntityAndPassengers(Lnet/minecraft/entity/Entity;)V"))
  private void rancher$nativeBirth(ServerWorld world,Entity child,ServerWorld original,AnimalEntity mate){
    world.spawnEntityAndPassengers(child);
    var animal=(AnimalEntity)(Object)this;
    try{RancherService.born(world,animal,mate,child);}catch(RuntimeException ex){RancherService.hookFailure(animal,ex);}
  }
}
