package com.humor4fun.livingvillages;

import java.util.*;
import java.util.function.Function;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** Resolve the entire ordered route before any native inventory mutation. */
public final class PipeRoutes {
  public static final int MAX_PIPES = 128;

  public enum Kind {
    PIPE,
    INVENTORY,
    BLOCKED
  }

  public record Cell(Kind kind, Direction.Axis axis, List<Direction> ports) {
    public Cell(Kind kind, Direction.Axis axis) {
      this(kind, axis, null);
    }

    Direction exit(Direction travel) {
      if (ports == null && axis == travel.getAxis()) return travel;
      if (ports != null && ports.contains(travel.getOpposite()))
        return ports.get(0) == travel.getOpposite() ? ports.get(1) : ports.get(0);
      throw new IllegalStateException("Pipe ports misaligned; sneak-use an empty hand to rotate");
    }
  }

  public static BlockPos destination(
      Function<BlockPos, Cell> read, BlockPos start, Direction direction) {
    return trace(read, start, direction).getLast();
  }

  static List<BlockPos> trace(Function<BlockPos, Cell> read, BlockPos start, Direction direction) {
    var controller = start.offset(direction.getOpposite());
    var path = new ArrayList<BlockPos>();
    path.add(controller);
    var seen = new HashSet<BlockPos>();
    seen.add(controller);
    seen.add(controller.offset(direction.getOpposite()));
    for (BlockPos p = start; ; p = p.offset(direction)) {
      if (!seen.add(p)) throw new IllegalStateException("Pipe loop or source return");
      Cell cell = read.apply(p);
      if (cell == null)
        throw new IllegalStateException("Pipe route unloaded; items remain in the source");
      path.add(p.toImmutable());
      if (cell.kind() == Kind.INVENTORY) return List.copyOf(path);
      if (cell.kind() != Kind.PIPE)
        throw new IllegalStateException("Pipe route broken; connect its end to a chest or barrel");
      direction = cell.exit(direction);
      if (path.size() > MAX_PIPES + 1)
        throw new IllegalStateException("Pipe route exceeds 128 segments");
    }
  }

  // Legacy journals only encoded a destination and the original pump direction.
  static List<BlockPos> pinned(BlockPos origin, Direction direction, BlockPos end, long[] saved) {
    if (direction == null) throw new IllegalStateException("Missing pump arrow");
    int length = saved == null ? origin.getManhattanDistance(end) : saved.length - 1;
    if (length < 1 || length > MAX_PIPES + 1)
      throw new IllegalStateException("Invalid packet path length");
    var cells = new ArrayList<BlockPos>();
    var seen = new HashSet<BlockPos>();
    seen.add(origin.offset(direction.getOpposite()));
    for (int i = 0; i <= length; i++) {
      var pos = saved == null ? origin.offset(direction, i) : BlockPos.fromLong(saved[i]);
      if (!seen.add(pos) || i > 0 && cells.getLast().getManhattanDistance(pos) != 1)
        throw new IllegalStateException("Invalid packet path step");
      cells.add(pos);
    }
    if (!cells.getFirst().equals(origin) || !cells.get(1).equals(origin.offset(direction))
        || !cells.getLast().equals(end))
      throw new IllegalStateException("Invalid pinned packet endpoints");
    return List.copyOf(cells);
  }

  private PipeRoutes() {}
}
