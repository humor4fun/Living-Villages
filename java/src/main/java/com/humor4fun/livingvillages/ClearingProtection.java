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
  static NbtCompound remember(NbtCompound previous,BlockPos at) {
    var next=previous==null?new NbtCompound():previous.copy();
    // Existing conservative legacy markers remain effective; new writes never promote
    // a heavily edited chunk to an irreversible whole-chunk lock at 8192 placements.
    if(next.contains("version")&&next.getInt("version")!=2)return next;
    next.putInt("version",2);var sections=next.getCompound("sections").copy();String section=Integer.toString(at.getY()>>4);
    long[] old=sections.contains(section)?sections.getLongArray(section):new long[64];if(old.length!=64)return next;
    var bits=old.clone();int index=((at.getY()&15)<<8)|((at.getZ()&15)<<4)|(at.getX()&15);bits[index>>>6]|=1L<<(index&63);sections.putLongArray(section,bits);next.put("sections",sections);return next;
  }
  public static void placed(ServerWorld w,BlockPos at) {
    var chunk=(AttachmentTarget)w.getWorldChunk(at);chunk.setAttached(PLACED,remember(chunk.getAttached(PLACED),at));w.getWorldChunk(at).setNeedsSaving(true);
  }
  static boolean protectedIn(NbtCompound r,BlockPos at) {
    if(r==null)return false;if(r.getBoolean("all")||r.getBoolean(Long.toString(at.asLong())))return true;
    if(!r.contains("version"))return false; // Legacy exact-coordinate entries above still apply.
    if(r.getInt("version")!=2||!r.contains("sections",10))return true;
    String key=Integer.toString(at.getY()>>4);var sections=r.getCompound("sections");if(!sections.contains(key))return false;
    long[] bits=sections.getLongArray(key);if(bits.length!=64)return true;
    int index=((at.getY()&15)<<8)|((at.getZ()&15)<<4)|(at.getX()&15);return (bits[index>>>6]&(1L<<(index&63)))!=0;
  }
  static boolean placedAt(ServerWorld w,BlockPos at) {
    return !w.isChunkLoaded(at)||protectedIn(((AttachmentTarget)w.getWorldChunk(at)).getAttached(PLACED),at);
  }
  private ClearingProtection() {}
}
