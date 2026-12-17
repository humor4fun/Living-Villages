package com.humor4fun.livingvillages;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.chunk.PalettedContainer;

/** Native decoding gives a writable private palette its own resize listener. */
final class RoutePaletteCopy {
  static <T> PalettedContainer<T> writable(
      Codec<PalettedContainer<T>> codec, PalettedContainer<T> source) {
    var encoded = codec.encodeStart(NbtOps.INSTANCE, source).getOrThrow();
    return codec.parse(NbtOps.INSTANCE, encoded).getOrThrow();
  }

  private RoutePaletteCopy() {}
}
