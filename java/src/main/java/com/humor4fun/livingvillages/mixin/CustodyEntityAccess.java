package com.humor4fun.livingvillages.mixin;

import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.storage.ChunkDataAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ServerEntityManager.class)
public interface CustodyEntityAccess {
  @Accessor("dataAccess")
  ChunkDataAccess<?> livingVillages$custodyData();

  /** Pinned 1.21.1 trySave schedules one native entity chunk; consumer never unloads entities. */
  @Invoker("trySave")
  boolean livingVillages$saveEntityChunk(long chunk, java.util.function.Consumer<net.minecraft.entity.Entity> afterSave);
}
