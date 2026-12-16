package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.*;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldChunk.class)
public abstract class GraveRemovalMixin {
  @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
  private void livingVillages$preserveLegacySource(
      BlockPos pos, BlockState next, boolean moved, CallbackInfoReturnable<BlockState> ci) {
    var chunk = (WorldChunk) (Object) this;
    if (chunk.getWorld() instanceof ServerWorld w
        && chunk.getBlockEntity(pos) instanceof GraveBlockEntity grave
        && !next.isOf(grave.getCachedState().getBlock())
        && !GraveService.mayRemove(w, grave)) ci.setReturnValue(null);
  }
}
