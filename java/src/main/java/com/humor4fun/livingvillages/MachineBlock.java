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
  public static final IntProperty STROKE = IntProperty.of("stroke", 0, 3);
  public static final DirectionProperty FACING = Properties.FACING;
  private static final MapCodec<MachineBlock> CODEC = createCodec(MachineBlock::new);

  public MachineBlock(Settings settings) {
    super(settings);
    setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH).with(STROKE, 0));
  }

  @Override
  protected MapCodec<? extends BlockWithEntity> getCodec() {
    return CODEC;
  }

  @Override
  protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
    builder.add(FACING, STROKE);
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
      if (VillageBlocks.isPump(s)) {
        try {
          PumpPackets.validateController((ServerWorld) w, p);
          if (!player.isSneaking()) {
            machine.pumpPaused = false;
            machine.markDirty();
            machine.status = PumpPackets.review((ServerWorld) w, p);
          }
          if (player.isSneaking() && PumpPackets.describe((ServerWorld) w, p) != null) {
            var saved = PumpPackets.savedDirection((ServerWorld) w, p);
            if (saved != null && s.get(FACING) != saved) {
              if (hit.getSide() == saved) {
                w.setBlockState(p, s.with(FACING, saved), Block.NOTIFY_ALL);
                machine.status = "Saved packet arrow restored";
              } else
                machine.status =
                    "Restore saved arrow " + saved.getName() + "; packet cannot reroute";
            } else machine.status = PumpPackets.requestReturn((ServerWorld) w, p);
          }
          if (player.isSneaking() && PumpPackets.describe((ServerWorld) w, p) == null)
            w.setBlockState(p, s.with(FACING, hit.getSide()), Block.NOTIFY_ALL);
        } catch (IllegalStateException ex) {
          machine.pumpPaused = true;
          machine.markDirty();
          machine.status = "Waiting: " + ex.getMessage() + "; repair saved registry before review";
        }
        player.sendMessage(
            Text.literal(
                "Pump tier " + VillageBlocks.pumpTier(w.getBlockState(p)) + " · " + PumpTiers.speed(VillageBlocks.pumpTier(w.getBlockState(p))) + " blocks/s · output: " + w.getBlockState(p).get(FACING).getName() + "\nClick an open pipe tip to turn it. Bridge offset tips from either side. Limit 128 pipes including turns. Repair the original route to resume cargo.\n" + machine.status),
            false);
      } else if(player.isSneaking()) {
        machine.quarryPaused=!machine.quarryPaused;
        machine.markDirty();
        player.sendMessage(Text.literal(machine.quarryPaused?"Quarry paused; retained harvest finishes recovery":"Quarry resumed"),false);
      } else {
        player.sendMessage(Text.literal("Quarry fuel: first row. Reusable Drill Bits: second-row first slot. 2 seconds minus 0.25 seconds per bit; six effective bits, 0.5-second minimum. Excess stays intact. Sneak-use empty-handed to pause/resume.\n"+machine.status),false);
        player.openHandledScreen(machine);
      }
    }
    return ActionResult.SUCCESS;
  }

  @Override
  protected void onStateReplaced(
      BlockState s, World w, BlockPos p, BlockState next, boolean moved) {
    if (!s.isOf(next.getBlock())) {
      if (w.getBlockEntity(p) instanceof MachineBlockEntity machine) {
        machine.scatterHarvest(w);
        ItemScatterer.spawn(w, p, machine);
      }
      if (w instanceof ServerWorld sw) {
        MachineBlockEntity.removeZone(sw, p);
        PumpPackets.controllerRemoved(sw, p);
      }
    }
    super.onStateReplaced(s, w, p, next, moved);
  }
}
