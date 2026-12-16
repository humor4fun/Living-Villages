package com.humor4fun.livingvillages;

import java.util.Set;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WrapperProtoChunk;

/** Receipts serialize inside the same native chunk NBT as the corresponding terrain edits. */
public interface RouteChunkReceipts {
  Set<String> livingVillages$routeReceipts();

  Set<String> livingVillages$routeUnprovenReceipts();

  static Set<String> unproven(Chunk chunk) {
    if (chunk instanceof WrapperProtoChunk wrapper) chunk = wrapper.getWrappedChunk();
    return ((RouteChunkReceipts) chunk).livingVillages$routeUnprovenReceipts();
  }

  static Set<String> of(Chunk chunk) {
    if (chunk instanceof WrapperProtoChunk wrapper) chunk = wrapper.getWrappedChunk();
    return ((RouteChunkReceipts) chunk).livingVillages$routeReceipts();
  }
}
