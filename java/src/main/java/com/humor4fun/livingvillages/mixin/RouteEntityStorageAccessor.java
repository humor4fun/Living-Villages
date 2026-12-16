package com.humor4fun.livingvillages.mixin;

import net.minecraft.world.storage.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityChunkDataAccess.class)
public interface RouteEntityStorageAccessor {
  @Accessor("emptyChunks")
  it.unimi.dsi.fastutil.longs.LongSet livingVillages$routeEmptyEntityChunks();

  @Accessor("storage")
  ChunkPosKeyedStorage livingVillages$routeEntityStorage();
}
