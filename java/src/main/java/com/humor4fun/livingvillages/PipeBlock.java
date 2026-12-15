package com.humor4fun.livingvillages;

import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.*;
import net.minecraft.world.BlockView;

public final class PipeBlock extends Block {
  private static final VoxelShape SHAPE =
      VoxelShapes.union(
          Block.createCuboidShape(5, 0, 5, 11, 16, 11),
          Block.createCuboidShape(0, 5, 5, 16, 11, 11),
          Block.createCuboidShape(5, 5, 0, 11, 11, 16));

  public PipeBlock(Settings settings) {
    super(settings);
  }

  @Override
  protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
    return SHAPE;
  }
}
