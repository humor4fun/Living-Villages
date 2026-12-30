package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import net.minecraft.util.math.*;
import org.junit.jupiter.api.Test;

class PipeRoutesTest {
  private static final BlockPos START = new BlockPos(0, 64, 0);
  private static final PipeRoutes.Cell STORE = new PipeRoutes.Cell(PipeRoutes.Kind.INVENTORY, null);
  private static final PipeRoutes.Cell BLOCKED = new PipeRoutes.Cell(PipeRoutes.Kind.BLOCKED, null);

  @Test
  void allSixDirectionsUseOnlyTheirTwoAlignedPorts() {
    for (Direction d : Direction.values()) {
      var reads = new ArrayList<BlockPos>();
      var end = START.offset(d, 2);
      var result =
          PipeRoutes.destination(
              p -> {
                reads.add(p);
                return p.equals(end)
                    ? STORE
                    : new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, d.getAxis());
              },
              START,
              d);
      assertEquals(end, result);
      assertEquals(List.of(START, START.offset(d), end), reads);
    }
  }

  @Test
  void sideStoresAndLegacyLoopsNeverBecomeAnAlternativeRoute() {
    var cells = new HashMap<BlockPos, PipeRoutes.Cell>();
    cells.put(START, new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.X));
    cells.put(START.south(), new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.Z));
    cells.put(START.south().east(), new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.X));
    cells.put(START.east(), BLOCKED);
    cells.put(START.up(), STORE);
    var reads = new ArrayList<BlockPos>();
    assertThrows(
        IllegalStateException.class,
        () ->
            PipeRoutes.destination(
                p -> {
                  reads.add(p);
                  return cells.get(p);
                },
                START,
                Direction.EAST));
    assertEquals(List.of(START, START.east()), reads);
  }

  @Test
  void mismatchUnloadedAndBrokenRoutesPauseBeforeAnyEndpointIsReturned() {
    assertThrows(
        IllegalStateException.class,
        () ->
            PipeRoutes.destination(
                p -> new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.Z),
                START,
                Direction.EAST));
    assertThrows(
        IllegalStateException.class, () -> PipeRoutes.destination(p -> null, START, Direction.UP));
    assertThrows(
        IllegalStateException.class,
        () -> PipeRoutes.destination(p -> BLOCKED, START, Direction.NORTH));
  }

  @Test
  void boundIncludes128PipesAndOneEndStoreButRejectsThe129thPipe() {
    var end = START.east(PipeRoutes.MAX_PIPES);
    assertEquals(
        end,
        PipeRoutes.destination(
            p ->
                p.equals(end) ? STORE : new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.X),
            START,
            Direction.EAST));
    var reads = new ArrayList<BlockPos>();
    assertThrows(
        IllegalStateException.class,
        () ->
            PipeRoutes.destination(
                p -> {
                  reads.add(p);
                  return new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, Direction.Axis.X);
                },
                START,
                Direction.EAST));
    assertEquals(129, reads.size());
  }

  @Test
  void everyElbowPinsBothOrdersAndRejectsSideEntryAndCorruptHistory() {
    for (var in : Direction.values()) for (var out : Direction.values()) {
      if (in.getAxis() == out.getAxis()) continue;
      var cell = new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, null, List.of(in, out));
      var path = PipeRoutes.trace(at -> at.equals(START) ? cell : STORE, START, in.getOpposite());
      assertEquals(List.of(START.offset(in), START, START.offset(out)), path);
      assertEquals(path, PipeRoutes.pinned(path.getFirst(), in.getOpposite(), path.getLast(),
          path.stream().mapToLong(BlockPos::asLong).toArray()));
      assertThrows(IllegalStateException.class, () -> PipeRoutes.pinned(
          path.getFirst(), in.getOpposite(), path.getLast(), null));
      assertThrows(IllegalStateException.class, () -> cell.exit(in));
    }
  }

  @Test
  void consecutiveBendsCountTowardTheLimitEvenWhenTheEndpointIsClose() {
    for (int count : new int[] {128, 129}) {
      var cells = new HashMap<BlockPos, PipeRoutes.Cell>();
      var at = START;
      var travel = Direction.EAST;
      for (int i = 0; i < count; i++) {
        var exit = i % 2 == 0 ? Direction.UP : Direction.EAST;
        cells.put(at, new PipeRoutes.Cell(PipeRoutes.Kind.PIPE, null, List.of(travel.getOpposite(), exit)));
        at = at.offset(exit);
        travel = exit;
      }
      cells.put(at, STORE);
      if (count == 128) assertEquals(at, PipeRoutes.destination(cells::get, START, Direction.EAST));
      else assertThrows(IllegalStateException.class, () -> PipeRoutes.destination(cells::get, START, Direction.EAST));
    }
  }
}
