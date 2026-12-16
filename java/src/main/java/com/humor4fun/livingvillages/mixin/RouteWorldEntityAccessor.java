package com.humor4fun.livingvillages.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.server.world.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerWorld.class)
public interface RouteWorldEntityAccessor {
  @Accessor("entityManager")
  ServerEntityManager<Entity> livingVillages$routeEntityManager();
}
