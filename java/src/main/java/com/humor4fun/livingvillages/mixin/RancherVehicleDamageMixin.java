package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.vehicle.VehicleEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VehicleEntity.class)
public abstract class RancherVehicleDamageMixin {
  @Inject(method="damage",at=@At("HEAD"),cancellable=true)
  private void rancher$retainOriginalCart(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci){if(RancherService.locked((VehicleEntity)(Object)this))ci.setReturnValue(false);}
}
