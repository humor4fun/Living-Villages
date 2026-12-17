package com.humor4fun.livingvillages;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;

/** Native marker identity and visible inscription occupy the same chunk record. */
public final class HostileMarkerBlock extends BlockWithEntity {
  public static final MapCodec<HostileMarkerBlock> CODEC = createCodec(HostileMarkerBlock::new);
  public HostileMarkerBlock(Settings settings) { super(settings); }
  @Override protected MapCodec<? extends BlockWithEntity> getCodec() { return CODEC; }
  @Override public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return new HostileMarkerBlockEntity(pos, state); }
  @Override protected BlockRenderType getRenderType(BlockState state) { return BlockRenderType.MODEL; }
}
