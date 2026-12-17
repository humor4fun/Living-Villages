package com.humor4fun.livingvillages.mixin;
import com.humor4fun.livingvillages.ClearingRecovery;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
// Fabric's priority-1000 serializer writes persistent attachments at RETURN.
// Project afterwards, in place, without cancelling any serializer callbacks.
@Mixin(value=ChunkSerializer.class,priority=500)
public abstract class ClearingChunkSerializerMixin {
  @Inject(method="serialize",at=@At("RETURN"))
  private static void livingVillages$preservePrivateClearing(ServerWorld w,net.minecraft.world.chunk.Chunk chunk,CallbackInfoReturnable<NbtCompound> ci){
    if(!(chunk instanceof WorldChunk live))return;
    var current=ci.getReturnValue();var projected=ClearingRecovery.project(w,live,current);
    if(projected==current)return;
    for(String key:java.util.Set.copyOf(current.getKeys()))current.remove(key);
    for(String key:projected.getKeys())current.put(key,projected.get(key).copy());
  }
}
