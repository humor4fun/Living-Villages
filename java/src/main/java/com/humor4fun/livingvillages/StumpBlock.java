package com.humor4fun.livingvillages;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;

public final class StumpBlock extends Block {
  private static final VoxelShape SHAPE =
      VoxelShapes.union(
          Block.createCuboidShape(0, 0, 0, 16, 3, 16),
          Block.createCuboidShape(1, 3, 1, 15, 12, 15));

  public StumpBlock(Settings settings) {
    super(settings);
  }

  @Override
  protected VoxelShape getOutlineShape(
      BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
    return SHAPE;
  }
}
