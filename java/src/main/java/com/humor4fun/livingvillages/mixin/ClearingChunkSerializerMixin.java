package com.humor4fun.livingvillages.mixin;
import com.humor4fun.livingvillages.ClearingRecovery;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ChunkSerializer.class)
public abstract class ClearingChunkSerializerMixin {
  @Inject(method="serialize",at=@At("RETURN"),cancellable=true)
  private static void livingVillages$preservePrivateClearing(ServerWorld w,net.minecraft.world.chunk.Chunk chunk,CallbackInfoReturnable<NbtCompound> ci){if(chunk instanceof WorldChunk live)ci.setReturnValue(ClearingRecovery.project(w,live,ci.getReturnValue()));}
}
