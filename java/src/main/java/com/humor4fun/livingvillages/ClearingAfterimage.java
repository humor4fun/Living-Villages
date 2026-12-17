package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;

/** Detached, one-cell native source debit + exact opaque escrow in the SAME chunk image. */
final class ClearingAfterimage {
  static final String ID = "living_villages:clearing_escrow";
  static final AttachmentType<NbtCompound> ESCROW =
      AttachmentRegistry.createPersistent(Identifier.of(ID), NbtCompound.CODEC);
  static final int LIMIT = 128;

  static void initialize() {}

  /** Pure native-NBT palette edit. No live chunk, registry index, or backup replacement. */
  static NbtCompound remove(NbtCompound original, BlockPos at, NbtCompound expected) throws IOException {
    if (original.getInt("xPos") != at.getX() >> 4 || original.getInt("zPos") != at.getZ() >> 4)
      throw new IOException("Source image is from a different chunk");
    var result = original.copy();
    NbtCompound section = null;
    for (var entry : result.getList("sections", 10)) {
      var n = (NbtCompound) entry;
      if (n.getByte("Y") == at.getY() >> 4) {
        if (section != null) throw new IOException("Duplicate source section");
        section = n;
      }
    }
    if (section == null || !section.contains("block_states", 10))
      throw new IOException("Source section has no native block palette");
    var states = section.getCompound("block_states");
    try {
      // The actual mainline native codec creates a writable palette with its own
      // resize listener. Never mutate a live palette or assume a storage bit width.
      var decoded = RouteTerrainAdmission.STATES.parse(NbtOps.INSTANCE, states).getOrThrow();
      if (!NbtHelper.fromBlockState(decoded.get(at.getX() & 15, at.getY() & 15, at.getZ() & 15)).equals(expected))
        throw new IOException("Frozen source state changed; preserve foreign edit");
      decoded.set(at.getX() & 15, at.getY() & 15, at.getZ() & 15, Blocks.AIR.getDefaultState());
      var encoded = (NbtCompound) RouteTerrainAdmission.STATES.encodeStart(NbtOps.INSTANCE, decoded).getOrThrow();
      var preserved = states.copy(); preserved.put("palette", encoded.get("palette").copy());
      if (encoded.contains("data")) preserved.put("data", encoded.get("data").copy()); else preserved.remove("data");
      section.put("block_states", preserved);
    } catch (RuntimeException unsupported) { throw new IOException("Unsupported native source palette; preserve raw section", unsupported); }
    // Production commit recomputes native heightmaps using a detached WorldChunk.
    result.putBoolean("isLightOn", false);
    return result;
  }

  static NbtCompound escrow(NbtCompound image) {
    return image.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ID);
  }

  /** Only already privately owned tools may be evaluated. Original public pack is never worn here. */
  static NbtCompound rewards(ServerWorld w, BlockPos at, BlockState before,
      ItemStack ownedTool, net.minecraft.entity.LivingEntity actor) throws IOException {
    if (ownedTool.isEmpty() || before.isToolRequired() && !ownedTool.isSuitableFor(before)
        || ownedTool.isDamageable() && ownedTool.getDamage() >= ownedTool.getMaxDamage())
      throw new IOException("Supply an intact native tool of the appropriate harvest tier");
    var result = new NbtCompound();
    var drops = new NbtList();
    if (w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_TILE_DROPS))
      for (var stack : Block.getDroppedStacks(before, w, at, null, actor, ownedTool)) {
        var raw = stack.encode(w.getRegistryManager());
        var decoded = ItemStack.fromNbt(w.getRegistryManager(), raw).orElseThrow();
        if (!ItemStack.areEqual(decoded, stack) || !decoded.encode(w.getRegistryManager()).equals(raw))
          throw new IOException("Unsupported native loot components; source retained");
        drops.add(raw);
      }
    var worn = ownedTool.copy();
    worn.getItem().postMine(worn, w, before, at, actor);
    result.put("loot", drops);
    if (!worn.isEmpty()) result.put("toolAfter", worn.encode(w.getRegistryManager()));
    result.put("toolBefore", ownedTool.encode(w.getRegistryManager()));
    return result;
  }

  static NbtCompound image(NbtCompound baseline, String operation, BlockPos at,
      BlockState expected, NbtCompound exactRewards) throws IOException {
    if (!operation.matches("clearing:[1-9][0-9]*")) throw new IOException("Invalid clearing operation ID");
    var next = remove(baseline, at, NbtHelper.fromBlockState(expected));
    var attachments = next.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();
    if (attachments.contains(ID) && !attachments.contains(ID, 10)) throw new IOException("Unsupported clearing attachment");
    var all = attachments.getCompound(ID).copy();
    if (!all.contains(operation) && all.getSize() >= LIMIT) throw new IOException("Source escrow occupied; settle retained harvest first");
    var receipt = exactRewards.copy();
    receipt.putLong("source", at.asLong());
    receipt.put("before", NbtHelper.fromBlockState(expected));
    receipt.putInt("version", 1);
    if(all.contains(operation)&&!all.getCompound(operation).equals(receipt))throw new IOException("Existing source receipt differs");
    all.put(operation, receipt);
    attachments.put(ID, all);
    next.put(AttachmentTarget.NBT_ATTACHMENT_KEY, attachments);
    return next;
  }

  /** No public mutation before full native write/sync/directory-force/readback equality. */
  static void commit(ServerWorld w, String operation, BlockPos at, BlockState expected,
      NbtCompound exactRewards, CustodyJournal.IOHook hook) throws IOException {
    if (!w.getServer().isOnThread() || !w.isChunkLoaded(at)) throw new IOException("Load source on the server thread");
    if (!w.getBlockState(at).equals(expected) || w.getBlockEntity(at) != null
        || !expected.getFluidState().isEmpty() || at.getY() <= w.getBottomY())
      throw new IOException("Source protected, changed, wet or at world floor");
    var chunk = w.getWorldChunk(at);
    var baseline = ClearingRecovery.raw(()->ChunkSerializer.serialize(w, chunk));
    var staged = image(baseline, operation, at, expected, exactRewards);
    geometry(w, chunk, at, staged);
    ClearingRecovery.source(w,operation,at,expected,exactRewards);
    NbtCompound saved;
    try{saved=NativeStoreCustody.persistSnapshot(w, at, staged, unchanged(w, at, baseline, hook));}finally{ClearingRecovery.written(w,operation);}
    unchanged(w,at,baseline,hook).boundary("source-forced-proof",false);
    if (!GraveDisk.chunk(w, new ChunkPos(at), false).equals(staged)) throw new IOException("Forced native region bytes differ from clearing afterimage");
    unchanged(w,at,baseline,hook).boundary("source-forced-proof",true);
    if (!saved.equals(staged)) throw new IOException("Source afterimage proof differs; no live publication");
    if (!ClearingRecovery.raw(()->ChunkSerializer.serialize(w, chunk)).equals(baseline))
      throw new IOException("Live chunk changed during private source proof; preserve both for recovery");
    // No callback/IO/tick between the final comparison and this publication.
    ((AttachmentTarget) chunk).setAttached(ESCROW, escrow(staged).copy());
    if (!ClearingRecovery.publishAir(w,at))
      throw new IOException("Native source publication failed; saved escrow retains authority");
    ClearingRecovery.published(w,operation);
  }

  /** Native heightmaps/light use the same detached-section pattern now available on main. */
  static void geometry(ServerWorld w, net.minecraft.world.chunk.WorldChunk live, BlockPos at, NbtCompound staged) {
    var detached = new net.minecraft.world.chunk.WorldChunk(w, live.getPos());
    int touched = live.getSectionIndex(at.getY());
    for (int i = 0; i < live.getSectionArray().length; i++) {
      var section = live.getSection(i);
      detached.getSectionArray()[i] = new net.minecraft.world.chunk.ChunkSection(
          i == touched ? RouteTerrainAdmission.privateStates(section.getBlockStateContainer()) : section.getBlockStateContainer().copy(),
          section.getBiomeContainer());
    }
    detached.getSection(touched).setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, Blocks.AIR.getDefaultState());
    var types = EnumSet.noneOf(net.minecraft.world.Heightmap.Type.class);
    for (var entry : live.getHeightmaps()) types.add(entry.getKey());
    net.minecraft.world.Heightmap.populateHeightmaps(detached, types);
    var heights = staged.getCompound(ChunkSerializer.HEIGHTMAPS_KEY).copy();
    for (var type : types) heights.putLongArray(type.getName(), detached.getHeightmap(type).asLongArray());
    staged.put(ChunkSerializer.HEIGHTMAPS_KEY, heights);
    staged.putBoolean(ChunkSerializer.IS_LIGHT_ON_KEY, false);
    for (var entry : staged.getList(ChunkSerializer.SECTIONS_KEY, 10)) {
      ((NbtCompound) entry).remove(ChunkSerializer.BLOCK_LIGHT_KEY);
      ((NbtCompound) entry).remove(ChunkSerializer.SKY_LIGHT_KEY);
    }
  }

  static CustodyJournal.IOHook unchanged(ServerWorld w, BlockPos at, NbtCompound baseline, CustodyJournal.IOHook hook) {
    return (name, after) -> {
      hook.boundary(name, after);
      if (!w.isChunkLoaded(at) || !ClearingRecovery.raw(()->ChunkSerializer.serialize(w, w.getWorldChunk(at))).equals(baseline))
        throw new IOException("Live chunk changed at native proof boundary; do not overwrite foreign edits");
    };
  }

  private ClearingAfterimage() {}
}
