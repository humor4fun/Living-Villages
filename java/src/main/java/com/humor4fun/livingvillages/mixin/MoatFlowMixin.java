package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.MoatWorld;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowableFluid.class)
public abstract class MoatFlowMixin {
  @Inject(method="flow",at=@At("HEAD"),cancellable=true)
  private void moat$contain(WorldAccess world,BlockPos pos,BlockState state,Direction direction,FluidState fluid,CallbackInfo ci){
    if(MoatWorld.rejectFlow(world,pos,direction))ci.cancel();
  }
  @Redirect(method="flow",at=@At(value="INVOKE",target="Lnet/minecraft/world/WorldAccess;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;I)Z"))
  private boolean moat$flow(WorldAccess receiver,BlockPos at,BlockState after,int flags,
      WorldAccess world,BlockPos pos,BlockState state,Direction direction,FluidState fluid){
    return MoatWorld.flowWrite(receiver,at,after,flags,pos.offset(direction.getOpposite()));
  }
  @Redirect(method="onScheduledTick",at=@At(value="INVOKE",target="Lnet/minecraft/world/World;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;I)Z"))
  private boolean moat$tick(World receiver,BlockPos at,BlockState after,int flags){
    return MoatWorld.flowWrite(receiver,at,after,flags,at);
  }
}
