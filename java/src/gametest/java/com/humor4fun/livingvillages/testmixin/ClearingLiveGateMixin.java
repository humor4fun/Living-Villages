package com.humor4fun.livingvillages.testmixin;

import com.google.gson.JsonObject;
import com.humor4fun.livingvillages.ClearingLivePermit;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Registered by living_villages_test only, never the release mod. */
@Mixin(targets="com.humor4fun.livingvillages.ClearingOrders",remap=false)
public abstract class ClearingLiveGateMixin {
  @Inject(method="enabled",at=@At("HEAD"),cancellable=true,remap=false)
  private static void fixtureOnly(ServerWorld world,JsonObject town,CallbackInfoReturnable<Boolean> result){
    if(ClearingLivePermit.matches(world,town))result.setReturnValue(true);
  }
}
