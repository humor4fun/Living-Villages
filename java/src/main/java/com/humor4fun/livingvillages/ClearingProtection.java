package com.humor4fun.livingvillages;

import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Conservative persistent placement provenance; never infers ownership from matching counts. */
public final class ClearingProtection {
  static final AttachmentType<NbtCompound> PLACED = AttachmentRegistry.createPersistent(
      Identifier.of("living_villages:clearing_placed"), NbtCompound.CODEC);
  static void initialize() {}
  public static void placed(ServerWorld w, BlockPos at) {
    var chunk = (AttachmentTarget) w.getWorldChunk(at);
    var previous = chunk.getAttached(PLACED);
    var next = previous == null ? new NbtCompound() : previous.copy();
    if (next.getSize() >= 8192) next.putBoolean("all", true);
    else next.putBoolean(Long.toString(at.asLong()), true);
    chunk.setAttached(PLACED, next);
    w.getWorldChunk(at).setNeedsSaving(true);
  }
  static boolean placedAt(ServerWorld w, BlockPos at) {
    if (!w.isChunkLoaded(at)) return true;
    var r = ((AttachmentTarget) w.getWorldChunk(at)).getAttached(PLACED);
    return r != null && (r.getBoolean("all") || r.getBoolean(Long.toString(at.asLong())));
  }
  private ClearingProtection() {}
}
