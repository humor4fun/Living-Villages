package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import com.humor4fun.livingvillages.NativeHostileSites;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Refuse removal BEFORE native breakBlock emits drops. Inventory reads stay completely normal. */
@Mixin(World.class)
public abstract class FactionBreakMixin {
  @Inject(
      method = "breakBlock(Lnet/minecraft/util/math/BlockPos;ZLnet/minecraft/entity/Entity;I)Z",
      at = @At("HEAD"),
      cancellable = true)
  private void faction$break(
      BlockPos pos, boolean drop, Entity entity, int depth, CallbackInfoReturnable<Boolean> cir) {
    if (FactionCustody.removalPending((World) (Object) this, pos) || NativeHostileSites.removalPending((World) (Object) this, pos)) cir.setReturnValue(false);
  }
}
