package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Read-only native claim/price primitives. This is not a paid-fill admission adapter. */
public final class MoatClaims {
  public static final int VERSION = 1;
  public enum Mode { DRY, WATER, LAVA }
  public enum Problem { UNLOADED, FOREIGN_FLUID, BLOCKED }
  public record CellProblem(BlockPos at, Problem problem) {}
  public record Claim(String id, BlockPos origin, List<BlockPos> cells, String migration, long revision) {
    public Claim {
      if (id == null || !id.matches("[-\\w:]{1,160}") || origin == null || cells == null
          || cells.isEmpty() || cells.size() > 16384 || revision < 0
          || migration == null || !Set.of("legacy-uncredited", "commissioned-dry").contains(migration))
        throw new IllegalArgumentException("Unsupported moat claim; preserve saved record");
      origin = origin.toImmutable();
      cells = cells.stream().map(BlockPos::toImmutable).toList();
      if (new HashSet<>(cells).size() != cells.size())
        throw new IllegalArgumentException("Duplicate moat cells");
    }
  }

  public static int cost(Mode mode, int cells) {
    if (mode == null || cells < 1 || cells > 16384)
      throw new IllegalArgumentException("Invalid moat mode or fillable-cell count");
    return switch (mode) { case DRY -> 0; case WATER -> 2; case LAVA -> (cells + 19) / 20; };
  }

  // Whole filled native vessels will be retained in escrow: no empty vessel is
  // issued at debit. Never turn a guessed type/count/JSON record into a refund.
  public static boolean filledVessel(ItemStack stack, Mode mode) {
    return stack != null && stack.getCount() == 1 && switch (mode) {
      case WATER -> stack.isOf(Items.WATER_BUCKET);
      case LAVA -> stack.isOf(Items.LAVA_BUCKET);
      case DRY -> false;
    };
  }

  public static NbtCompound encode(Claim claim) {
    var n = new NbtCompound();
    n.putInt("version", VERSION);
    n.putString("id", claim.id());
    n.putLong("origin", claim.origin().asLong());
    n.putLongArray("cells", claim.cells().stream().mapToLong(BlockPos::asLong).toArray());
    n.putInt("fillableCount", claim.cells().size());
    n.putString("migration", claim.migration());
    n.putLong("revision", claim.revision());
    return n;
  }

  public static Claim decode(NbtCompound n) {
    if (!n.contains("version", 3) || n.getInt("version") != VERSION
        || !n.contains("id", 8) || !n.contains("origin", 4) || !n.contains("cells", 12)
        || !n.contains("fillableCount", 3) || !n.contains("migration", 8) || !n.contains("revision", 4)
        || n.getInt("fillableCount") != n.getLongArray("cells").length)
      throw new IllegalArgumentException("Unsupported moat claim; preserve saved record");
    return new Claim(n.getString("id"), BlockPos.fromLong(n.getLong("origin")),
        Arrays.stream(n.getLongArray("cells")).mapToObj(BlockPos::fromLong).toList(),
        n.getString("migration"), n.getLong("revision"));
  }

  // There is intentionally no inferred ownership from equality or a fluid type.
  // An ABA-aware chunk mutation receipt adapter must supply that separately.
  public static List<CellProblem> inspectLegacy(ServerWorld world, Claim claim) {
    var problems = new ArrayList<CellProblem>();
    for (var at : claim.cells()) {
      if (!world.isChunkLoaded(at)) { problems.add(new CellProblem(at, Problem.UNLOADED)); continue; }
      var block = world.getBlockState(at);
      if (block.isAir()) continue;
      problems.add(new CellProblem(at, block.isOf(Blocks.WATER) || block.isOf(Blocks.LAVA)
          ? Problem.FOREIGN_FLUID : Problem.BLOCKED));
    }
    return List.copyOf(problems);
  }

  private MoatClaims() {}
}
