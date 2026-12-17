package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.PublicBlastRecovery;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe successful replacement; never cancel ordinary mining or reserve a player's block. */
@Mixin(WorldChunk.class)
public abstract class PublicBlastMutationMixin {
  @Inject(method="setBlockState",at=@At("RETURN"))
  private void publicSpaces$changed(BlockPos at,BlockState state,boolean moved,CallbackInfoReturnable<BlockState> cir) {
    var before=cir.getReturnValue();
    if(before!=null&&!before.equals(state)&&((WorldChunk)(Object)this).getWorld() instanceof ServerWorld server)
      PublicBlastRecovery.changed(server,at);
  }
}
