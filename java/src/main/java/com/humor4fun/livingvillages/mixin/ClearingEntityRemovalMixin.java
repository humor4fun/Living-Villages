package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.WorkerEntity;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Covers native setRemoved callers, including the entity manager's direct unload path. */
@Mixin(Entity.class)
public abstract class ClearingEntityRemovalMixin {
  @Inject(method = "setRemoved", at = @At("HEAD"))
  private void livingVillages$settleClearingBeforeDeparture(Entity.RemovalReason reason, CallbackInfo ci) {
    if ((Object) this instanceof WorkerEntity worker) worker.prepareClearingRemoval(reason);
  }
}
