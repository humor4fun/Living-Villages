package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import net.minecraft.util.collection.IdList;
import net.minecraft.world.chunk.PalettedContainer;
import org.junit.jupiter.api.Test;

class RoutePaletteTest {
  // Canonical synthetic IDs exercise the actual native storage/palette/codec implementations
  // without a Minecraft registry bootstrap or a server. Production uses the same helper with
  // the pinned BlockState codec and BLOCK_STATE provider.
  static final class ObservedPalette extends PalettedContainer<Integer> {
    int resizes;
    ObservedPalette(IdList<Integer> ids) {
      super(ids, ids.get(0), PaletteProvider.BLOCK_STATE);
    }
    @Override
    public int onResize(int bits, Integer state) {
      resizes++;
      return super.onResize(bits, state);
    }
  }

  @Test
  void writableNativeAfterimageResizesItselfAtEveryPaletteBoundaryWithoutTouchingSource() {
    var ids = new IdList<Integer>();
    for (int i = 0; i < 512; i++) ids.add(i);
    Codec<Integer> canonicalIds = Codec.INT.xmap(ids::get, ids::getRawId);
    var codec = PalettedContainer.createPalettedContainerCodec(
        ids, canonicalIds, PalettedContainer.PaletteProvider.BLOCK_STATE, ids.get(0));
    for (int boundary : new int[] {16, 32, 64, 256}) {
      var source = new ObservedPalette(ids);
      for (int i = 0; i < boundary; i++)
        source.set(i & 15, i >> 8, (i >> 4) & 15, ids.get(i));
      var before = new Integer[4096];
      for (int i = 0; i < before.length; i++)
        before[i] = source.get(i & 15, i >> 8, (i >> 4) & 15);
      source.resizes = 0;
      var detached = RoutePaletteCopy.writable(codec, source);
      var added = ids.get(boundary);
      detached.set(0, 0, 0, added); // The old copy() path routes this resize to source and fails.
      assertSame(added, detached.get(0, 0, 0), "New native state at boundary " + boundary);
      assertEquals(0, source.resizes, "No original/live palette resize before admission");
      for (int i = 0; i < before.length; i++) {
        assertSame(before[i], source.get(i & 15, i >> 8, (i >> 4) & 15));
        if (i != 0) assertSame(before[i], detached.get(i & 15, i >> 8, (i >> 4) & 15));
      }
    }
  }
}
