package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.PublicSpaces;
import com.humor4fun.livingvillages.FactionCustody;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only explosion destruction is intercepted. Ordinary player mining has no armor hook. */
@Mixin(AbstractBlock.class)
public abstract class PublicExplosionMixin {
  @Inject(method = "onExploded", at = @At("HEAD"), cancellable = true)
  private void publicSpaces$explode(BlockState state, World world, BlockPos at,
      Explosion explosion, java.util.function.BiConsumer<ItemStack, BlockPos> drops, CallbackInfo ci) {
    if (world instanceof ServerWorld server && !FactionCustody.removalPending(world,at)
        && PublicSpaces.protect(server, at, state, explosion)) ci.cancel();
  }
}
