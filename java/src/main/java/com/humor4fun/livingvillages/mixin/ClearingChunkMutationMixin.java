package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.ClearingScan;
import com.humor4fun.livingvillages.ClearingRecovery;
import com.humor4fun.livingvillages.ClearingProtection;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldChunk.class)
public abstract class ClearingChunkMutationMixin {
  @Inject(method="setBlockState",at=@At("HEAD"),cancellable=true)
  private void livingVillages$preservePrivateFace(BlockPos at,BlockState next,boolean moved,CallbackInfoReturnable<BlockState> ci){
    var chunk=(WorldChunk)(Object)this;if(chunk.getWorld() instanceof ServerWorld w&&!ClearingRecovery.mayChange(chunk,at))ci.setReturnValue(null);
  }
  @Inject(method="setBlockState",at=@At("RETURN"))
  private void livingVillages$invalidateInspectedCell(BlockPos at,BlockState next,boolean moved,CallbackInfoReturnable<BlockState> ci){
    var old=ci.getReturnValue();var chunk=(WorldChunk)(Object)this;
    if(old!=null&&!old.equals(next)&&chunk.getWorld() instanceof ServerWorld w){ClearingScan.changed(w,at);ClearingProtection.changed(w,chunk,at);}
  }
}
