package com.humor4fun.livingvillages;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Commit notifications are optional presentation; no custody writes or replay. */
final class PumpAnimation {
  static void pulse(ServerWorld w, NbtCompound record, int pose) {
    try {
      var at = BlockPos.fromLong(record.getLong("controller"));
      if (!w.isChunkLoaded(at)) return;
      var state = w.getBlockState(at);
      if (state.isOf(VillageBlocks.PUMP)
          && state.get(MachineBlock.FACING) == Direction.byName(record.getString("direction"))
          && w.getBlockEntity(at) instanceof MachineBlockEntity machine)
        machine.pumpStroke(w, pose);
    } catch (RuntimeException ignored) {
      // A visual update cannot fail a committed native operation.
    }
  }

  private PumpAnimation() {}
}
