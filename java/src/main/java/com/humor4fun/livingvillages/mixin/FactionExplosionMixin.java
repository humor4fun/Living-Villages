package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import com.humor4fun.livingvillages.NativeHostileSites;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractBlock.class)
public abstract class FactionExplosionMixin {
  @Inject(method = "onExploded", at = @At("HEAD"), cancellable = true)
  private void faction$explode(
      BlockState state,
      World world,
      BlockPos at,
      Explosion explosion,
      java.util.function.BiConsumer<ItemStack, BlockPos> drops,
      CallbackInfo ci) {
    if (FactionCustody.removalPending(world, at) || NativeHostileSites.removalPending(world, at)) ci.cancel();
  }
}
