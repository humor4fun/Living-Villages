package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.*;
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
          var tree = TreeFelling.survey(w, p);
          if (tree == null) continue;
          var logs = new ArrayList<>(tree.logs());
          logs.addAll(tree.leaves());
          logs.addAll(tree.attachments());
          if (logs.stream().anyMatch(at -> !w.getBlockState(at).getFluidState().isEmpty()))
            continue;
          long[] values = logs.stream().mapToLong(BlockPos::asLong).toArray();
          worker.work.putLongArray(
              "treeRoots", tree.roots().stream().mapToLong(BlockPos::asLong).toArray());
          worker.work.putString("treeWood", tree.wood());
          var signatures = new net.minecraft.nbt.NbtList();
          for (BlockPos at : logs)
            signatures.add(net.minecraft.nbt.NbtString.of(w.getBlockState(at).toString()));
          worker.work.put("treeSignatures", signatures);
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
    var expected = worker.work.getList("treeSignatures", 8);
    if (TreeFelling.owned(w, p) || WorkerEngine.blocked(w, p, worker))
      throw new IllegalArgumentException("Protected or player-placed tree face; timber preserved");
    if (expected.size() == logs.length
        ? !b.toString().equals(expected.getString(cursor))
        : TreeFelling.wood(b).isEmpty()) {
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
    boolean isRoot =
        worker.work.contains("treeRoots")
            ? Arrays.stream(worker.work.getLongArray("treeRoots"))
                .anyMatch(value -> value == p.asLong())
            : p.equals(root);
    if (isRoot) {
      String wood =
          worker.work.contains("treeWood")
              ? worker.work.getString("treeWood")
              : TreeFelling.wood(b);
      Block stump = VillageBlocks.STUMPS.get(wood);
      if (stump == null) throw new IllegalArgumentException("Unknown stump wood is preserved");
      if (WorkerEngine.blocked(w, p, worker))
        throw new IllegalArgumentException("Protected tree base");
      w.setBlockState(p, stump.getDefaultState(), Block.NOTIFY_ALL);
    } else if (b.isIn(BlockTags.LEAVES)) {
      var drops = new ArrayList<>(Block.getDroppedStacks(b, w, p, null, worker, ItemStack.EMPTY));
      drops.removeIf(item -> item.isOf(b.getBlock().asItem()));
      drops.add(new ItemStack(b.getBlock()));
      if (!NativeInventories.fits(worker.pack(), drops))
        throw new IllegalArgumentException("Carried pack is full; leaf rewards preserved");
      if (!w.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL))
        throw new IllegalArgumentException("Leaf resisted harvesting");
      NativeInventories.add(worker.pack(), drops);
      axe.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
    } else WorkerEngine.harvest(w, worker, p, axe);
    worker.work.putInt("treeCursor", cursor + 1);
    WorkerEngine.status(worker, "Cutting timber; a stump remains");
  }

  private WorkerForestry() {}
}
