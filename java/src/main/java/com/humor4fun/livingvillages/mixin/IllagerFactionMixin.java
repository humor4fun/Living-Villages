package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.WorkerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.IllagerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native illagers recognize managed pillagers without captains, teams or item-based conversion. */
@Mixin(IllagerEntity.class)
public abstract class IllagerFactionMixin {
  @Inject(
      method = "canTarget(Lnet/minecraft/entity/LivingEntity;)Z",
      at = @At("HEAD"),
      cancellable = true)
  private void livingVillages$canTarget(LivingEntity other, CallbackInfoReturnable<Boolean> cir) {
    if (other instanceof com.humor4fun.livingvillages.CaravanCrewEntity
        || other instanceof com.humor4fun.livingvillages.CaravanPackEntity
        || other instanceof WorkerEntity worker && worker.hostile()) cir.setReturnValue(false);
  }

  @Inject(method = "isTeammate", at = @At("HEAD"), cancellable = true)
  private void livingVillages$teammate(Entity other, CallbackInfoReturnable<Boolean> cir) {
    if (other instanceof WorkerEntity worker && worker.hostile()) cir.setReturnValue(true);
  }
}
