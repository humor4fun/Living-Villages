package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RancherService;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractMinecartEntity.class)
public abstract class RancherCartMixin {
  @Inject(method="tick",at=@At("HEAD"),cancellable=true)
  private void rancher$holdCartSaveDomain(CallbackInfo ci){if(RancherService.locked((AbstractMinecartEntity)(Object)this))ci.cancel();}
}
