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
  static final AttachmentType<NbtCompound> ORIGIN = AttachmentRegistry.createPersistent(
      Identifier.of("living_villages:clearing_generated"),NbtCompound.CODEC);
  static void initialize() {
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_GENERATE.register((w,chunk)->{
      // Native generation event, not CHUNK_LOAD, inhabited time, matching a seed,
      // matching stone, or the absence of a placement marker.
      var target=(AttachmentTarget)chunk;target.setAttached(ORIGIN,generated(target.getAttached(ORIGIN)));chunk.setNeedsSaving(true);
    });
  }
  static NbtCompound generated(NbtCompound previous) {
    // Pinned Fabric fires CHUNK_LOAD before CHUNK_GENERATE. Preserve every
    // mutation already recorded by earlier load listeners; never bless their edits.
    if(previous!=null&&previous.contains("version")&&previous.getInt("version")!=2)return previous;
    var proof=previous==null?new NbtCompound():previous.copy();proof.putInt("version",2);proof.putBoolean("generated",true);
    if(!proof.contains("sections"))proof.put("sections",new NbtCompound());return proof;
  }
  public static void changed(ServerWorld w,net.minecraft.world.chunk.WorldChunk physical,BlockPos at) {
    ClearingAccess.changed(w,at);
    ClearingFrontier.changed(w,at);
    var chunk=(AttachmentTarget)physical;var origin=chunk.getAttached(ORIGIN);
    chunk.setAttached(ORIGIN,remember(origin,at)); // An old/load-time mutation is not a generation receipt.
  }
  static boolean natural(ServerWorld w,BlockPos at) {
    if(!w.isChunkLoaded(at)||placedAt(w,at))return false;
    var proof=((AttachmentTarget)w.getWorldChunk(at)).getAttached(ORIGIN);
    return proof!=null&&proof.getInt("version")==2&&proof.getBoolean("generated")&&!protectedIn(proof,at);
  }
  static String unknown(BlockPos at) {
    return "Unknown pre-tracking or changed terrain at "+at.toShortString()+"; preserve it. Inspect/remove that obstruction manually, cancel and resurvey. Loading an old chunk never certifies it as natural";
  }
  static String structureReason(ServerWorld w,BlockPos at) {
    if(!w.isChunkLoaded(at))return "Load frozen source before inspecting native structure ownership";
    var chunk=w.getWorldChunk(at);
    for(var start:chunk.getStructureStarts().values())if(start!=null&&start.hasChildren()&&start.getBoundingBox().contains(at))return "Preserve the native generated structure at "+at.toShortString();
    for(var entry:chunk.getStructureReferences().entrySet())for(long packed:entry.getValue()) {
      var startAt=new net.minecraft.util.math.ChunkPos(packed);var probe=new BlockPos(startAt.getStartX(),at.getY(),startAt.getStartZ());
      if(!w.isChunkLoaded(probe))return "Load referenced native structure-start chunk "+startAt.x+", "+startAt.z+" to inspect exact foreign bounds";
      var start=w.getWorldChunk(probe).getStructureStart(entry.getKey());
      if(start==null||!start.hasChildren())return "Referenced native structure bounds unavailable; preserve the frozen source";
      if(start.getBoundingBox().contains(at))return "Preserve the native generated structure at "+at.toShortString();
    }
    return null;
  }
  static NbtCompound remember(NbtCompound previous,BlockPos at) {
    var next=previous==null?new NbtCompound():previous.copy();
    // Existing conservative legacy markers remain effective; new writes never promote
    // a heavily edited chunk to an irreversible whole-chunk lock at 8192 placements.
    if(next.contains("version")&&next.getInt("version")!=2)return next;
    if(next.contains("sections")&&!next.contains("sections",10))return next;
    next.putInt("version",2);var sections=next.getCompound("sections").copy();String section=Integer.toString(at.getY()>>4);
    long[] old=sections.contains(section)?sections.getLongArray(section):new long[64];if(old.length!=64)return next;
    var bits=old.clone();int index=((at.getY()&15)<<8)|((at.getZ()&15)<<4)|(at.getX()&15);bits[index>>>6]|=1L<<(index&63);sections.putLongArray(section,bits);next.put("sections",sections);return next;
  }
  public static void placed(ServerWorld w,BlockPos at) {
    ClearingAccess.changed(w,at);ClearingFrontier.changed(w,at);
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
