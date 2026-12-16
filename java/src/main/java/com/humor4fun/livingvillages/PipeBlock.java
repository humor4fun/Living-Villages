package com.humor4fun.livingvillages;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.*;

/** A native pillar axis is also the complete routing contract: two opposite ports. */
public final class PipeBlock extends PillarBlock {
  private static final MapCodec<PipeBlock> CODEC = createCodec(PipeBlock::new);
  private static final VoxelShape X = Block.createCuboidShape(0, 5, 5, 16, 11, 11);
  private static final VoxelShape Y = Block.createCuboidShape(5, 0, 5, 11, 16, 11);
  private static final VoxelShape Z = Block.createCuboidShape(5, 5, 0, 11, 11, 16);

  public PipeBlock(Settings settings) {
    super(settings); // Missing legacy axis properties retain the native Y default.
  }

  @Override
  public MapCodec<? extends PillarBlock> getCodec() {
    return CODEC;
  }

  @Override
  protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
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
      if (w.setBlockState(p, s.with(AXIS, axis), Block.NOTIFY_ALL))
        player.sendMessage(
            Text.literal(
                "Pipe axis: "
                    + axis.getName().toUpperCase(java.util.Locale.ROOT)
                    + ". Only the two end ports connect; rebuild old branches as separate straight"
                    + " runs."),
            false);
    }
    return ActionResult.SUCCESS;
  }
}
