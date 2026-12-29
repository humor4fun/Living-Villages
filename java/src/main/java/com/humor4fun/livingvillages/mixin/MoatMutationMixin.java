package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.MoatWorld;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldChunk.class)
public abstract class MoatMutationMixin {
  @Inject(method="setBlockState",at=@At("HEAD"))
  private void moat$edit(BlockPos pos,BlockState state,boolean moved,CallbackInfoReturnable<BlockState> cir){
    MoatWorld.externalWrite(((WorldChunk)(Object)this).getWorld(),pos);
  }
}
