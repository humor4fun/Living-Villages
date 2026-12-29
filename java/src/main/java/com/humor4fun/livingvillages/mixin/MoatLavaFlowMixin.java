package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.MoatWorld;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.*;
import net.minecraft.util.math.*;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lava overrides flow and can convert foreign water before calling super.flow. */
@Mixin(LavaFluid.class)
public abstract class MoatLavaFlowMixin {
  @Inject(method="flow",at=@At("HEAD"),cancellable=true)
  private void moat$foreignWater(WorldAccess world,BlockPos pos,BlockState state,Direction direction,FluidState fluid,CallbackInfo ci){
    if(MoatWorld.rejectFlow(world,pos,direction))ci.cancel();
  }
}
