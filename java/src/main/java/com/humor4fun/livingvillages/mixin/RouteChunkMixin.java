package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RouteChunkReceipts;
import java.util.*;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Chunk.class)
public abstract class RouteChunkMixin implements RouteChunkReceipts {
  @Unique private final Set<String> livingVillages$routeReceipts = new LinkedHashSet<>();

  @Unique private final Set<String> livingVillages$routeUnprovenReceipts = new LinkedHashSet<>();

  @Override
  public Set<String> livingVillages$routeUnprovenReceipts() {
    return livingVillages$routeUnprovenReceipts;
  }

  @Override
  public Set<String> livingVillages$routeReceipts() {
    return livingVillages$routeReceipts;
  }
}
