package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

class MoatClaimsTest {
  @Test void exactCostsIncludeFortyLavaCellsReturningTwoVessels() {
    for (int n : new int[] {1,19,20,21,39,40,41,16384}) {
      assertEquals(0, MoatClaims.cost(MoatClaims.Mode.DRY, n));
      assertEquals(2, MoatClaims.cost(MoatClaims.Mode.WATER, n));
      assertEquals((n + 19) / 20, MoatClaims.cost(MoatClaims.Mode.LAVA, n));
    }
    assertThrows(IllegalArgumentException.class, () -> MoatClaims.cost(MoatClaims.Mode.LAVA, 0));
    assertThrows(IllegalArgumentException.class, () -> MoatClaims.cost(MoatClaims.Mode.LAVA, 16385));
  }

  @Test void versionedClaimRoundTripsWithoutInventingLegacyPaidOwnership() {
    var cells = new ArrayList<BlockPos>();
    for (int n = 0; n < 40; n++) cells.add(new BlockPos(n, -20, 3));
    var claim = new MoatClaims.Claim("moat:old", new BlockPos(0,-21,3), cells, "legacy-uncredited", 0);
    cells.clear();
    var saved = MoatClaims.encode(claim);
    assertEquals(claim, MoatClaims.decode(saved));
    assertEquals(40, claim.cells().size());
    assertFalse(saved.contains("paid"));
    assertFalse(saved.contains("payload"));
    var raw = saved.copy();
    raw.putInt("version", 2);
    var original = raw.copy();
    var future = raw;
    assertThrows(IllegalArgumentException.class, () -> MoatClaims.decode(future));
    assertEquals(original, raw);
    raw = saved.copy();
    raw.putInt("fillableCount", 39);
    var corrupt = raw;
    assertThrows(IllegalArgumentException.class, () -> MoatClaims.decode(corrupt));
    assertThrows(IllegalArgumentException.class, () -> new MoatClaims.Claim(
        "moat:duplicate", BlockPos.ORIGIN, List.of(BlockPos.ORIGIN, BlockPos.ORIGIN), "legacy-uncredited", 0));
  }
}
