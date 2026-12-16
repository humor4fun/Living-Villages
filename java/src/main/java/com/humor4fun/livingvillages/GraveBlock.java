package com.humor4fun.livingvillages;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.*;
import net.minecraft.world.*;

public final class GraveBlock extends BlockWithEntity {
  public static final MapCodec<GraveBlock> CODEC = createCodec(GraveBlock::new);

  public GraveBlock(Settings s) {
    super(s);
  }

  @Override
  protected MapCodec<? extends BlockWithEntity> getCodec() {
    return CODEC;
  }

  @Override
  public BlockEntity createBlockEntity(BlockPos p, BlockState s) {
    return new GraveBlockEntity(p, s);
  }

  @Override
  protected BlockRenderType getRenderType(BlockState s) {
    return BlockRenderType.MODEL;
  }

  @Override
  protected VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos p, ShapeContext c) {
    return VoxelShapes.union(
        Block.createCuboidShape(2, 0, 2, 14, 3, 14), Block.createCuboidShape(4, 3, 6, 12, 15, 10));
  }

  @Override
  protected ActionResult onUse(
      BlockState s, World w, BlockPos p, PlayerEntity player, BlockHitResult hit) {
    if (!w.isClient && w.getBlockEntity(p) instanceof GraveBlockEntity g)
      player.sendMessage(
          Text.literal(
              g.owner
                  + "\n"
                  + g.death
                  + "\n"
                  + (g.ready
                      ? "Break the stone to release its stored items."
                      : "Inventory recovery is still finishing.")),
          false);
    return ActionResult.SUCCESS;
  }

  @Override
  protected void onStateReplaced(
      BlockState s, World w, BlockPos p, BlockState next, boolean moved) {
    if (!s.isOf(next.getBlock())
        && w instanceof net.minecraft.server.world.ServerWorld sw
        && w.getBlockEntity(p) instanceof GraveBlockEntity grave) GraveService.displaced(sw, grave);
    super.onStateReplaced(s, w, p, next, moved);
  }
}
