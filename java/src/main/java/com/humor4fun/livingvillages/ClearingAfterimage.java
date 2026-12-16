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
    var palette = states.getList("palette", 10);
    if (palette.isEmpty() || palette.size() > 4096) throw new IOException("Unsupported source palette");
    int oldBits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
    long[] old = states.getLongArray("data");
    if (palette.size() > 1 && old.length != (4096 + 64 / oldBits - 1) / (64 / oldBits))
      throw new IOException("Invalid padded block-state data; preserve native section");
    int cell = (at.getY() & 15) * 256 + (at.getZ() & 15) * 16 + (at.getX() & 15);
    int[] values = new int[4096];
    for (int i = 0; i < 4096; i++) {
      values[i] = palette.size() == 1 ? 0 : (int) ((old[i / (64 / oldBits)] >>> ((i % (64 / oldBits)) * oldBits)) & ((1L << oldBits) - 1));
      if (values[i] >= palette.size()) throw new IOException("Invalid native palette index");
    }
    if (!palette.getCompound(values[cell]).equals(expected))
      throw new IOException("Frozen source state changed; never overwrite a foreign edit");
    var air = NbtHelper.fromBlockState(Blocks.AIR.getDefaultState());
    int airIndex = -1;
    for (int i = 0; i < palette.size(); i++) if (palette.getCompound(i).equals(air)) airIndex = i;
    if (airIndex < 0) {
      if (palette.size() >= 4096) throw new IOException("Source palette at native limit; no debit");
      airIndex = palette.size(); palette.add(air);
    }
    values[cell] = airIndex;
    int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
    long[] data = new long[(4096 + 64 / bits - 1) / (64 / bits)];
    for (int i = 0; i < 4096; i++) data[i / (64 / bits)] |= ((long) values[i]) << ((i % (64 / bits)) * bits);
    states.putLongArray("data", data);
    states.put("palette", palette);
    // Native loader recomputes missing heightmaps/light from the new source image.
    result.remove("Heightmaps");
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
    if (all.contains(operation) || all.getSize() >= LIMIT) throw new IOException("Source escrow occupied; settle retained harvest first");
    var receipt = exactRewards.copy();
    receipt.putLong("source", at.asLong());
    receipt.put("before", NbtHelper.fromBlockState(expected));
    receipt.putInt("version", 1);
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
    var baseline = ChunkSerializer.serialize(w, chunk);
    var staged = image(baseline, operation, at, expected, exactRewards);
    var saved = NativeStoreCustody.persistSnapshot(w, at, staged, unchanged(w, at, baseline, hook));
    if (!saved.equals(staged)) throw new IOException("Source afterimage proof differs; no live publication");
    if (!ChunkSerializer.serialize(w, chunk).equals(baseline))
      throw new IOException("Live chunk changed during private source proof; preserve both for recovery");
    // No callback/IO/tick between the final comparison and this publication.
    ((AttachmentTarget) chunk).setAttached(ESCROW, escrow(staged).copy());
    if (!w.setBlockState(at, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL))
      throw new IOException("Native source publication failed; saved escrow retains authority");
  }

  static CustodyJournal.IOHook unchanged(ServerWorld w, BlockPos at, NbtCompound baseline, CustodyJournal.IOHook hook) {
    return (name, after) -> {
      hook.boundary(name, after);
      if (!w.isChunkLoaded(at) || !ChunkSerializer.serialize(w, w.getWorldChunk(at)).equals(baseline))
        throw new IOException("Live chunk changed at native proof boundary; do not overwrite foreign edits");
    };
  }

  private ClearingAfterimage() {}
}
