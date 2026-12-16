package com.humor4fun.livingvillages.mixin;

import com.humor4fun.livingvillages.RouteChunkReceipts;
import net.minecraft.nbt.*;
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
public abstract class RouteChunkSerializerMixin {
  @Inject(method = "serialize", at = @At("RETURN"))
  private static void save(ServerWorld world, Chunk chunk, CallbackInfoReturnable<NbtCompound> ci) {
    var list = new NbtList();
    for (String id : RouteChunkReceipts.of(chunk)) list.add(NbtString.of(id));
    ci.getReturnValue().put("living_villages:route_receipts", list);
  }

  @Inject(method = "deserialize", at = @At("RETURN"))
  private static void load(
      ServerWorld world,
      PointOfInterestStorage poi,
      StorageKey key,
      ChunkPos pos,
      NbtCompound nbt,
      CallbackInfoReturnable<ProtoChunk> ci) {
    var receipts = RouteChunkReceipts.of(ci.getReturnValue());
    for (var id : nbt.getList("living_villages:route_receipts", 8)) receipts.add(id.asString());
  }
}
