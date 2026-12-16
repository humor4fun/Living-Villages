package com.humor4fun.livingvillages.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.entity.SectionedEntityCache;
import net.minecraft.world.storage.ChunkDataAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerEntityManager.class)
public interface RouteEntityManagerAccessor {
  @Accessor("dataAccess")
  ChunkDataAccess<Entity> livingVillages$routeDataAccess();

  @Accessor("cache")
  SectionedEntityCache<Entity> livingVillages$routeEntityCache();
}
