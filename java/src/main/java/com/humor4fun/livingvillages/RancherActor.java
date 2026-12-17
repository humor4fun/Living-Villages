package com.humor4fun.livingvillages;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Synchronous survival interaction context, never spawned or added to a player list.
 * Native Cow/Sheep/Animal interaction owns transformations; the real cart owns
 * every input and all returned native stacks before/after this bounded call.
 */
final class RancherActor extends PlayerEntity {
  RancherActor(ServerWorld world,BlockPos at) {
    super(world,at,0,new GameProfile(UUID.randomUUID(),"Rancher"));
  }
  @Override public boolean isSpectator(){return false;}
  @Override public boolean isCreative(){return false;}
}
