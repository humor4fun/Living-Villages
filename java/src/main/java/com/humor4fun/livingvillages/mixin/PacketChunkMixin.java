package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.PacketAdmissionProjection;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.*;
import net.minecraft.world.poi.PointOfInterestStorage;
import net.minecraft.world.storage.StorageKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public abstract class PacketChunkMixin {
  @Inject(method = "serialize", at = @At("RETURN"))
  private static void serializePacket(
      ServerWorld world, Chunk chunk, CallbackInfoReturnable<NbtCompound> cir) {
    PacketAdmissionProjection.serialize(world, chunk, cir.getReturnValue());
  }

  @Inject(method = "deserialize", at = @At("RETURN"))
  private static void deserializePacket(
      ServerWorld world,
      PointOfInterestStorage poi,
      StorageKey key,
      ChunkPos pos,
      NbtCompound root,
      CallbackInfoReturnable<ProtoChunk> cir) {
    PacketAdmissionProjection.deserialize(
        (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) cir.getReturnValue(), root);
  }
}
