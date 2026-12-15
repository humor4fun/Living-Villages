package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

public final class WorkerForestry {
  public static void plant(ServerWorld w, JsonObject town, WorkerEntity worker) {
    int search = worker.work.getInt("search");
    BlockPos center = SettlementRuntime.pos(town);
    for (int n = 0; n < 8; n++) {
      double angle = (search + n) * 2.39996;
      int radius = 24 + (search + n) % 9 * 4;
      BlockPos p =
          WorkerEngine.surface(
              w, center.add((int) (Math.cos(angle) * radius), 0, (int) (Math.sin(angle) * radius)));
      if (p == null || WorkerEngine.blocked(w, p, worker) || !w.getBlockState(p).isAir()) continue;
      for (int slot = 0; slot < worker.pack().size(); slot++) {
        var seed = worker.pack().getStack(slot);
        if (!NativeInventories.ordinary(seed)
            || !(seed.getItem() instanceof BlockItem item)
            || !(item.getBlock() instanceof SaplingBlock) && !seed.isOf(Items.MANGROVE_PROPAGULE))
          continue;
        var sapling = item.getBlock().getDefaultState();
        if (!sapling.canPlaceAt(w, p)) continue;
        if (!WorkerEngine.go(worker, p)) return;
        seed.decrement(1);
        w.setBlockState(p, sapling, Block.NOTIFY_ALL);
        worker.work.putInt("search", search + n + 1);
        WorkerEngine.status(worker, "Planting new woodland");
        return;
      }
    }
    worker.work.putInt("search", search + 8);
    throw new IllegalArgumentException("Needs a sapling and clear supported planting space");
  }

  public static void cut(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (!worker.work.contains("tree")) {
      int search = worker.work.getInt("search");
      BlockPos center = SettlementRuntime.pos(town);
      for (int n = 0; n < 12; n++) {
        double angle = (search + n) * 2.39996;
        int radius = 12 + (search + n) % 16 * 3;
        BlockPos sample =
            center.add((int) (Math.cos(angle) * radius), 0, (int) (Math.sin(angle) * radius));
        for (int y = -4; y <= 10; y++) {
          BlockPos p = sample.up(y);
          if (!w.isChunkLoaded(p)
              || WorkerEngine.blocked(w, p, worker)
              || !TreeFelling.natural(w, p)) continue;
          var logs = TreeFelling.logs(w, p);
          if (logs.isEmpty()) continue;
          long[] values = logs.stream().mapToLong(BlockPos::asLong).toArray();
          worker.work.putLongArray("tree", values);
          worker.work.putInt("treeCursor", 0);
          worker.work.putInt("search", search + n + 1);
          return;
        }
      }
      worker.work.putInt("search", search + 12);
      throw new IllegalArgumentException("No safe natural tree in the loaded survey");
    }
    long[] logs = worker.work.getLongArray("tree");
    int cursor = worker.work.getInt("treeCursor");
    if (cursor >= logs.length) {
      worker.work.remove("tree");
      return;
    }
    BlockPos p = BlockPos.fromLong(logs[cursor]);
    if (!w.isChunkLoaded(p)) throw new IllegalArgumentException("Tree is unloaded");
    var b = w.getBlockState(p);
    if (!b.isIn(BlockTags.LOGS)) {
      worker.work.putInt("treeCursor", cursor + 1);
      return;
    }
    BlockPos
        root =
            Arrays.stream(logs)
                .mapToObj(BlockPos::fromLong)
                .min(Comparator.comparingInt(BlockPos::getY))
                .orElseThrow(),
        approach = null;
    for (Direction d : Direction.Type.HORIZONTAL) {
      var at = WorkerEngine.surface(w, root.offset(d));
      if (at != null) {
        approach = at;
        break;
      }
    }
    if (approach == null) throw new IllegalArgumentException("Tree approach is blocked");
    if (!WorkerEngine.go(worker, approach)) return;
    ItemStack axe = WorkerEngine.tool(worker, AxeItem.class, b);
    if (axe.isEmpty()) throw new IllegalArgumentException("Supply an axe");
    if (p.equals(root)) {
      String wood =
          Registries.BLOCK
              .getId(b.getBlock())
              .getPath()
              .replace("stripped_", "")
              .replace("_log", "");
      Block stump = VillageBlocks.STUMPS.get(wood);
      if (stump == null) throw new IllegalArgumentException("Unknown stump wood is preserved");
      if (WorkerEngine.blocked(w, p, worker))
        throw new IllegalArgumentException("Protected tree base");
      w.setBlockState(p, stump.getDefaultState(), Block.NOTIFY_ALL);
    } else WorkerEngine.harvest(w, worker, p, axe);
    worker.work.putInt("treeCursor", cursor + 1);
    WorkerEngine.status(worker, "Cutting timber; a stump remains");
  }

  private WorkerForestry() {}
}
