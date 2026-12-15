package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

public final class WorkerMining {
  public static List<BlockPos> route(BlockPos start, String pattern) {
    List<BlockPos> points = new ArrayList<>();
    BlockPos p = start;
    points.add(p);
    for (int i = 0; i < 8; i++) {
      p = p.east().down();
      points.add(p);
    }
    int turn = 0;
    while (points.size() < 129) {
      for (int i = 0; i < 4 && points.size() < 129; i++) {
        p = p.east();
        points.add(p);
      }
      if (pattern.equals("straight")) continue;
      Direction side = (turn++ % 2 == 0 ? Direction.SOUTH : Direction.NORTH);
      int span = pattern.equals("gallery") ? 8 : 6;
      for (int i = 0; i < span && points.size() < 129; i++) {
        p = p.offset(side);
        points.add(p);
      }
      if (pattern.equals("gallery"))
        for (int i = 0; i < 4 && points.size() < 129; i++) {
          p = p.east();
          points.add(p);
        }
      for (int i = 0; i < span && points.size() < 129; i++) {
        p = p.offset(side.getOpposite());
        points.add(p);
      }
    }
    return points;
  }

  public static void step(ServerWorld w, JsonObject town, WorkerEntity worker) {
    BlockPos site = WorkerEngine.site(w, town, worker);
    int cursor = worker.work.getInt("cursor");
    if (cursor >= 128)
      throw new IllegalArgumentException(
          "Tunnel survey complete; clear the work order for a new mine");
    var route = route(site, worker.work.getString("pattern"));
    BlockPos previous = route.get(cursor), target = route.get(cursor + 1);
    if (!WorkerEngine.go(worker, previous)) return;
    for (BlockPos p : List.of(target, target.up(), target.down(), target.up(2)))
      if (!w.isChunkLoaded(p) || WorkerEngine.blocked(w, p, worker))
        throw new IllegalArgumentException("Mine reaches protected or unloaded terrain");
    if (!w.getBlockState(target.down()).isSolidBlock(w, target.down()))
      throw new IllegalArgumentException("Mine needs a supported walking floor");
    if (w.getBlockState(target.up(2)).getBlock() instanceof FallingBlock)
      throw new IllegalArgumentException("Stabilize the loose tunnel ceiling first");
    for (BlockPos p : List.of(target, target.up()))
      for (Direction d : Direction.values())
        if (!w.getBlockState(p.offset(d)).getFluidState().isEmpty())
          throw new IllegalArgumentException("Mine stops before liquids");
    if (cursor % 4 == 0 && worker.work.getInt("lit") != cursor + 1) {
      if (!w.getBlockState(previous).isAir())
        throw new IllegalArgumentException("Torch location changed");
      if (!NativeInventories.take(worker.pack(), Items.TORCH, 1))
        throw new IllegalArgumentException("Supply torches before extending the tunnel");
      w.setBlockState(previous, Blocks.TORCH.getDefaultState(), Block.NOTIFY_ALL);
      worker.work.putInt("lit", cursor + 1);
      return;
    }
    for (BlockPos p : List.of(target.up(), target)) {
      BlockState b = w.getBlockState(p);
      if (b.isAir()) continue;
      String id = Registries.BLOCK.getId(b.getBlock()).getPath();
      if (!b.isIn(BlockTags.BASE_STONE_OVERWORLD)
          && !b.isIn(BlockTags.DIRT)
          && !b.isOf(Blocks.GRAVEL)
          && !b.isOf(Blocks.SAND)
          && !id.endsWith("_ore"))
        throw new IllegalArgumentException("Miner preserves crafted or unknown material");
      Class<? extends Item> toolType =
          b.isIn(BlockTags.DIRT) || b.isOf(Blocks.GRAVEL) || b.isOf(Blocks.SAND)
              ? ShovelItem.class
              : PickaxeItem.class;
      ItemStack tool = WorkerEngine.tool(worker, toolType, b);
      if (tool.isEmpty())
        throw new IllegalArgumentException(
            "Supply the right tier of " + (toolType == PickaxeItem.class ? "pickaxe" : "shovel"));
      WorkerEngine.harvest(w, worker, p, tool);
      WorkerEngine.status(
          worker, "Excavating a lit " + worker.work.getString("pattern") + " tunnel");
      return;
    }
    worker.work.putInt("cursor", cursor + 1);
    WorkerEngine.status(worker, "Advancing through the supported tunnel");
  }

  private WorkerMining() {}
}
