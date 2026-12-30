package com.humor4fun.livingvillages;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.block.*;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.*;

/** Bend zero preserves the original pillar axis, including the legacy Y default. */
public final class PipeBlock extends PillarBlock {
  private static final MapCodec<PipeBlock> CODEC = createCodec(PipeBlock::new);
  private static final VoxelShape X = Block.createCuboidShape(0, 5, 5, 16, 11, 11);
  private static final VoxelShape Y = Block.createCuboidShape(5, 0, 5, 11, 16, 11);
  private static final VoxelShape Z = Block.createCuboidShape(5, 5, 0, 11, 11, 16);

  public static final IntProperty BEND = IntProperty.of("bend", 0, 12);
  // Same numbering as the Bedrock property and both model exporters.
  static final List<Direction> ORDER = List.of(Direction.DOWN, Direction.UP, Direction.WEST,
      Direction.EAST, Direction.NORTH, Direction.SOUTH);
  static final List<List<Direction>> ELBOWS = orientations();

  private static List<List<Direction>> orientations() {
    var pairs = new ArrayList<List<Direction>>();
    for (var first : ORDER)
      for (var second : ORDER)
        if (ORDER.indexOf(first) / 2 < ORDER.indexOf(second) / 2)
          pairs.add(List.of(first, second));
    return List.copyOf(pairs);
  }

  @Override
  protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
    super.appendProperties(builder);
    builder.add(BEND);
  }

  static List<Direction> ports(BlockState state) {
    int bend = state.get(BEND);
    if (bend != 0) return ELBOWS.get(bend - 1);
    return ORDER.stream().filter(d -> d.getAxis() == state.get(AXIS)).toList();
  }

  private static boolean joins(BlockState s, Direction toward) {
    if (s.isOf(VillageBlocks.PIPE)) return ports(s).contains(toward);
    if (VillageBlocks.isPump(s)) return s.get(MachineBlock.FACING) == toward;
    return s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock;
  }

  private record Tip(BlockPos pos, Direction side, BlockState next) {}

  private static List<Tip> tips(World world, BlockPos at, Direction.Axis filter, boolean remove) {
    var tips = new ArrayList<Tip>();
    for (var side : ORDER) {
      if (filter != null && side.getAxis() != filter) continue;
      var pos = at.offset(side);
      if (!world.isChunkLoaded(pos)) {
        if (filter == null && !remove) return List.of();
        continue;
      }
      var state = world.getBlockState(pos);
      var target = side.getOpposite();
      if (!state.isOf(VillageBlocks.PIPE)) {
        if (!remove && joins(state, target)) tips.add(new Tip(pos, side, null));
        continue;
      }
      var ports = ports(state);
      if (remove && (state.get(BEND) == 0 || !ports.contains(target))) continue;
      var used = new ArrayList<Direction>();
      boolean unknown = false;
      for (var port : ports) {
        if (port == target) continue;
        var neighbor = pos.offset(port);
        if (!world.isChunkLoaded(neighbor)) unknown = true;
        else if (joins(world.getBlockState(neighbor), port.getOpposite())) used.add(port);
      }
      if (unknown && filter == null && !remove) return List.of();
      if (unknown || used.size() == 2) continue;
      if (!remove && ports.contains(target)) {
        tips.add(new Tip(pos, side, null)); // Already aligned, preserve the original state.
        continue;
      }
      if (used.isEmpty() && (remove || state.get(BEND) != 0)) continue;
      var keep = used.isEmpty() ? target : used.get(0);
      int bend = 0;
      if (!remove && keep.getAxis() != target.getAxis()) {
        var pair = ORDER.indexOf(keep) < ORDER.indexOf(target)
            ? List.of(keep, target) : List.of(target, keep);
        bend = ELBOWS.indexOf(pair) + 1;
      }
      tips.add(new Tip(pos, side, state.with(AXIS, keep.getAxis()).with(BEND, bend)));
    }
    return tips;
  }

  @Override
  public BlockState getPlacementState(ItemPlacementContext ctx) {
    var face = ctx.getSide();
    var at = ctx.getBlockPos();
    var world = ctx.getWorld();
    var axis = face.getAxis();
    if (!world.getBlockState(at.offset(face.getOpposite())).isOf(this)) {
      var candidates = tips(world, at, null, false);
      if (candidates.stream().map(t -> t.side().getAxis()).distinct().count() == 1)
        axis = candidates.get(0).side().getAxis();
    }
    return getDefaultState().with(AXIS, axis).with(BEND, 0);
  }

  static final class PipeItem extends BlockItem {
    PipeItem(Block block) {
      super(block, new Item.Settings());
    }

    @Override
    protected boolean place(ItemPlacementContext ctx, BlockState state) {
      var world = ctx.getWorld();
      var at = ctx.getBlockPos();
      var support = at.offset(ctx.getSide().getOpposite());
      boolean clicked = world.getBlockState(support).isOf(getBlock());
      if (!super.place(ctx, state)) return false;
      if (world instanceof ServerWorld && world.getBlockState(at).equals(state)) {
        var candidates = tips(world, at, clicked ? state.get(AXIS) : null, false);
        if (clicked || candidates.stream().map(t -> t.side().getAxis()).distinct().count() == 1)
          for (var tip : candidates)
            if (tip.next() != null) world.setBlockState(tip.pos(), tip.next(), Block.NOTIFY_ALL);
      }
      return true;
    }
  }

  @Override
  protected void onStateReplaced(BlockState state, World world, BlockPos at, BlockState next, boolean moved) {
    if (world instanceof ServerWorld && !next.isOf(this) && !moved)
      for (var tip : tips(world, at, null, true))
        if (ports(state).contains(tip.side())) world.setBlockState(tip.pos(), tip.next(), Block.NOTIFY_ALL);
    super.onStateReplaced(state, world, at, next, moved);
  }

  public PipeBlock(Settings settings) {
    super(settings); // Missing legacy axis properties retain the native Y default.
  }

  @Override
  public MapCodec<? extends PillarBlock> getCodec() {
    return CODEC;
  }

  @Override
  protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
    if (s.get(BEND) != 0) {
      VoxelShape shape = Block.createCuboidShape(5, 5, 5, 11, 11, 11);
      for (var d : ports(s)) {
        int x = d.getOffsetX(), y = d.getOffsetY(), z = d.getOffsetZ();
        shape = VoxelShapes.union(shape, Block.createCuboidShape(
            5 + Math.min(0, x * 5), 5 + Math.min(0, y * 5), 5 + Math.min(0, z * 5),
            11 + Math.max(0, x * 5), 11 + Math.max(0, y * 5), 11 + Math.max(0, z * 5)));
      }
      return shape;
    }
    return switch (s.get(AXIS)) {
      case X -> X;
      case Y -> Y;
      case Z -> Z;
    };
  }

  @Override
  protected VoxelShape getCollisionShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
    return getOutlineShape(s, w, p, c);
  }

  @Override
  protected ActionResult onUse(
      BlockState s, World w, BlockPos p, PlayerEntity player, BlockHitResult hit) {
    if (!player.isSneaking() || !player.getMainHandStack().isEmpty()) return ActionResult.PASS;
    if (!w.isClient) {
      Direction.Axis axis =
          switch (s.get(AXIS)) {
            case Y -> Direction.Axis.X;
            case X -> Direction.Axis.Z;
            case Z -> Direction.Axis.Y;
          };
      if (w.setBlockState(p, s.with(AXIS, axis).with(BEND, 0), Block.NOTIFY_ALL))
        player.sendMessage(
            Text.literal(
                "Pipe axis: "
                    + axis.getName().toUpperCase(java.util.Locale.ROOT)
                    + ". Click an open tip to turn it or bridge two offset"
                    + " tips."),
            false);
    }
    return ActionResult.SUCCESS;
  }
}
