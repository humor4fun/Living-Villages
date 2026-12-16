package com.humor4fun.livingvillages;

import net.minecraft.block.*;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.chunk.PalettedContainer;

/** Writable private palette graph; never inherit a live native resize listener. */
final class MoatPaletteCopy {
  static final com.mojang.serialization.Codec<PalettedContainer<BlockState>> CODEC =
    PalettedContainer.createPalettedContainerCodec(Block.STATE_IDS,BlockState.CODEC,
      PalettedContainer.PaletteProvider.BLOCK_STATE,Blocks.AIR.getDefaultState());

  static PalettedContainer<BlockState> independent(PalettedContainer<BlockState> live){
    // Native PalettedContainer.copy() may retain the original resize listener.
    // Decode constructs a new container/palette/storage/listener graph; owned NBT
    // also keeps input arrays out of the live graph. No pending-PR helper needed.
    var encoded=CODEC.encodeStart(NbtOps.INSTANCE,live).getOrThrow();
    return CODEC.parse(NbtOps.INSTANCE,encoded.copy()).getOrThrow();
  }
  private MoatPaletteCopy(){}
}
