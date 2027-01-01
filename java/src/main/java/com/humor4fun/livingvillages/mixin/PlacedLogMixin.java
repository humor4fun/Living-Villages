package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.TreeFelling;
import net.minecraft.block.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Block.class)
public abstract class PlacedLogMixin {
  @Inject(method = "onPlaced", at = @At("TAIL"))
  private void livingVillages$rememberPlacedLog(
      World world,
      BlockPos pos,
      BlockState state,
      LivingEntity placer,
      ItemStack stack,
      CallbackInfo ci) {
    if (placer instanceof PlayerEntity player) TreeFelling.placed(world, pos, player, state);
    if (placer instanceof PlayerEntity && world instanceof net.minecraft.server.world.ServerWorld server)
      com.humor4fun.livingvillages.ClearingProtection.placed(server, pos);
  }
}
