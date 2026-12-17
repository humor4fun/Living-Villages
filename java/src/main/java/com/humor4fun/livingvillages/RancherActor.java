package com.humor4fun.livingvillages;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Synchronous survival interaction context, never spawned or added to a player list.
 * Native Cow/Sheep/Animal interaction owns transformations; the real saved custody entity owns
 * its actual native inventory throughout this bounded call and any recovery.
 */
class RancherActor extends PlayerEntity {
  RancherActor(ServerWorld world,BlockPos at) {
    this(world,at,UUID.randomUUID());
  }
  RancherActor(ServerWorld world,BlockPos at,UUID identity){super(world,at,0,new GameProfile(identity,"Rancher"));}
  @Override public boolean isSpectator(){return false;}
  @Override public boolean isCreative(){return false;}
}
