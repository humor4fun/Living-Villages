package com.humor4fun.livingvillages;

import java.util.function.Function;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Resolve the entire straight route before any native inventory mutation. */
public final class PipeRoutes {
  public static final int MAX_PIPES = 128;

  public enum Kind {
    PIPE,
    INVENTORY,
    BLOCKED
  }

  public record Cell(Kind kind, Direction.Axis axis) {}

  public static BlockPos destination(
      Function<BlockPos, Cell> read, BlockPos start, Direction direction) {
    BlockPos p = start;
    for (int count = 0; ; count++, p = p.offset(direction)) {
      Cell cell = read.apply(p);
      if (cell == null)
        throw new IllegalStateException("Pipe route unloaded; items remain in the source");
      if (cell.kind() == Kind.INVENTORY) return p;
      if (cell.kind() != Kind.PIPE)
        throw new IllegalStateException(
            "Straight pipe route broken; connect its end to a chest or barrel");
      if (cell.axis() != direction.getAxis())
        throw new IllegalStateException(
            "Pipe ports misaligned; sneak-use an empty hand to rotate old pipes into a straight"
                + " line");
      if (count >= MAX_PIPES)
        throw new IllegalStateException("Straight pipe route exceeds 128 segments");
    }
  }

  private PipeRoutes() {}
}
