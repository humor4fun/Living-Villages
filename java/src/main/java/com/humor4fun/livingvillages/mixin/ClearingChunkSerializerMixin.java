package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.ClearingRecovery;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;

/** Project the actual completed serializer result, after every original callback. */
@Mixin(value=ChunkSerializer.class,priority=500)
public abstract class ClearingChunkSerializerMixin {
  @WrapMethod(method="serialize")
  private static NbtCompound livingVillages$preservePrivateClearing(
      ServerWorld w,Chunk chunk,Operation<NbtCompound> original){
    // No early return/cancellation: Fabric attachments, route receipts and other
    // serializers run to completion before we bind their actual returned image.
    var current=original.call(w,chunk);
    return chunk instanceof WorldChunk live?ClearingRecovery.project(w,live,current):current;
  }
}
