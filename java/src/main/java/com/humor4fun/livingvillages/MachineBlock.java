package com.humor4fun.livingvillages;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

public final class MachineBlock extends BlockWithEntity {
  public static final DirectionProperty FACING = Properties.FACING;
  private static final MapCodec<MachineBlock> CODEC = createCodec(MachineBlock::new);

  public MachineBlock(Settings settings) {
    super(settings);
    setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
  }

  @Override
  protected MapCodec<? extends BlockWithEntity> getCodec() {
    return CODEC;
  }

  @Override
  protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
    builder.add(FACING);
  }

  @Override
  public BlockState getPlacementState(ItemPlacementContext context) {
    return getDefaultState().with(FACING, context.getSide());
  }

  @Override
  public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
    return new MachineBlockEntity(pos, state);
  }

  @Override
  protected BlockRenderType getRenderType(BlockState state) {
    return BlockRenderType.MODEL;
  }

  @Override
  public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
      World w, BlockState s, BlockEntityType<T> type) {
    return w.isClient
        ? null
        : validateTicker(type, VillageBlocks.MACHINE_ENTITY, MachineBlockEntity::tick);
  }

  @Override
  protected ActionResult onUse(
      BlockState s, World w, BlockPos p, PlayerEntity player, BlockHitResult hit) {
    if (!w.isClient && w.getBlockEntity(p) instanceof MachineBlockEntity machine) {
      if (s.isOf(VillageBlocks.PUMP)) {
        if (player.isSneaking())
          w.setBlockState(p, s.with(FACING, hit.getSide()), Block.NOTIFY_ALL);
        player.sendMessage(
            Text.literal(
                "Pump output: " + w.getBlockState(p).get(FACING).getName() + "\n" + machine.status),
            false);
      } else player.openHandledScreen(machine);
    }
    return ActionResult.SUCCESS;
  }

  @Override
  protected void onStateReplaced(
      BlockState s, World w, BlockPos p, BlockState next, boolean moved) {
    if (!s.isOf(next.getBlock())) {
      if (w.getBlockEntity(p) instanceof MachineBlockEntity machine)
        ItemScatterer.spawn(w, p, machine);
      if (w instanceof ServerWorld sw) MachineBlockEntity.removeZone(sw, p);
    }
    super.onStateReplaced(s, w, p, next, moved);
  }
}
