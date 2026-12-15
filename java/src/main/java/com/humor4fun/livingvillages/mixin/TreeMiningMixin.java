package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.TreeFelling;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(AbstractBlock.class)
public abstract class TreeMiningMixin {
  @Inject(method = "calcBlockBreakingDelta", at = @At("RETURN"), cancellable = true)
  private void livingVillages$wholeTreeTime(
      BlockState state,
      PlayerEntity player,
      BlockView world,
      BlockPos pos,
      CallbackInfoReturnable<Float> ci) {
    if (player.getMainHandStack().getItem() instanceof AxeItem && TreeFelling.natural(world, pos))
      ci.setReturnValue(ci.getReturnValue() / 3F);
  }
}
