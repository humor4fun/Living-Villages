package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.FactionCustody;
import com.humor4fun.livingvillages.NativeHostileSites;
import net.minecraft.server.network.*;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerInteractionManager.class)
public abstract class FactionPlayerBreakMixin {
  @Shadow protected net.minecraft.server.world.ServerWorld world;
  @Shadow @Final protected ServerPlayerEntity player;

  @Inject(method = "tryBreakBlock", at = @At("HEAD"), cancellable = true)
  private void faction$break(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
    if (NativeHostileSites.removalPending(world, pos)) {
      player.sendMessage(net.minecraft.text.Text.literal("Victory monument save is pending; removal will resume after its physical receipt is verified."), false);
      cir.setReturnValue(false);
      return;
    }
    if(!com.humor4fun.livingvillages.ClearingRecovery.mayChange(world,pos)) {
      player.sendMessage(net.minecraft.text.Text.literal("Clearing harvest is awaiting settlement. Free output space or read Clearing order status before changing this block."),false);cir.setReturnValue(false);return;
    }
    if (FactionCustody.removalPending(world, pos)) {
      player.sendMessage(
          net.minecraft.text.Text.literal(
              "Pending faction transfer: other storage slots are usable; recover this transfer"
                  + " before removing its container."),
          false);
      cir.setReturnValue(false);
    }
  }
}
