package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import com.humor4fun.livingvillages.NativeHostileSites;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldChunk.class)
public abstract class FactionChunkMutationMixin {
  @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
  private void faction$replace(
      BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
    if (FactionCustody.removalPending(((WorldChunk) (Object) this).getWorld(), pos) || NativeHostileSites.removalPending(((WorldChunk) (Object) this).getWorld(), pos))
      cir.setReturnValue(null);
  }
  @Inject(method = "setBlockState", at = @At("RETURN"))
  private void hostile$retire(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
    if(cir.getReturnValue()!=null)NativeHostileSites.removed(((WorldChunk)(Object)this).getWorld(),pos);
  }

}
