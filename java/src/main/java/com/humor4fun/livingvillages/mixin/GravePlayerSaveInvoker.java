package com.humor4fun.livingvillages.mixin;

import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerManager.class)
public interface GravePlayerSaveInvoker {
  @Invoker("savePlayerData")
  void livingVillages$saveGraveSource(ServerPlayerEntity player);
}
