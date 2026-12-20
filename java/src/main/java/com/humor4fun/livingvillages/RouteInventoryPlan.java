package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

/**
 * Complete original native stacks, including tool wear and output placement, planned before WAL.
 */
final class RouteInventoryPlan {
  record Change(String address, Inventory inventory, NbtCompound before, NbtCompound after) {}

  static SimpleInventory copy(Inventory source) {
    var copy = new SimpleInventory(source.size());
    for (int i = 0; i < source.size(); i++) copy.setStack(i, source.getStack(i).copy());
    return copy;
  }

  static NbtCompound snapshot(ServerWorld world, Inventory source) {
    var items = DefaultedList.ofSize(source.size(), ItemStack.EMPTY);
    for (int i = 0; i < source.size(); i++) items.set(i, source.getStack(i).copy());
    var nbt = new NbtCompound();
    nbt.putInt("size", source.size());
    Inventories.writeNbt(nbt, items, world.getRegistryManager());
    return nbt;
  }

  static List<Change> plan(
      ServerWorld w,
      WorkerEntity worker,
      Map<String, Integer> cost,
      boolean wear,
      Inventory output,
      BlockPos outputAt,
      int slot) {
    return plan(w,worker,cost,wear,output,outputAt,slot,null,null);
  }

  static List<Change> plan(ServerWorld w,WorkerEntity worker,Map<String,Integer> cost,boolean wear,
      Inventory output,BlockPos outputAt,int slot,String reportId,String reportPayload) {
    FactionCustody.requireIdle(worker);
    if (!RouteNativeCustody.packAvailable(worker))
      throw new IllegalArgumentException("Original route pack is privately held; finish recovery first");
    var pack = copy(worker.pack());
    WorkerRoutes.supplies(pack, cost);
    for (var e : cost.entrySet())
      NativeInventories.take(pack, WorkerRoutes.item(e.getKey()), e.getValue());
    if (wear) {
      var tool = WorkerEngine.tool(worker, ShovelItem.class, Blocks.DIRT.getDefaultState());
      if (!tool.isEmpty())
        for (int i = 0; i < worker.pack().size(); i++)
          if (worker.pack().getStack(i) == tool) {
            var after = pack.getStack(i);
            if (after.isDamageable()) {
              if (after.getDamage() + 1 >= after.getMaxDamage()) pack.setStack(i, ItemStack.EMPTY);
              else after.setDamage(after.getDamage() + 1);
            }
            break;
          }
    }
    if(reportPayload!=null){var books=ExplorerExpeditions.books(pack,reportId);if(books.size()!=1)throw new IllegalArgumentException("Restore exactly one original native report book before writing");int reportSlot=books.get(0);pack.setStack(reportSlot,ExplorerReport.updatedBook(pack.getStack(reportSlot),reportPayload));}
    var changes = new ArrayList<Change>();
    if (output != null) {
      var target = copy(output);
      var moving = pack.getStack(slot);
      int empty = -1;
      for (int i = 0; i < target.size(); i++)
        if (!FactionCustody.reserved(output, i)
            && target.getStack(i).isEmpty() && moving.getCount() <= target.getMaxCount(moving)) {
          empty = i;
          break;
        }
      if (moving.isEmpty() || empty < 0)
        throw new IllegalArgumentException(
            "Starter chest needs an empty native slot; original kit remains in custody");
      target.setStack(empty, moving.copy());
      pack.setStack(slot, ItemStack.EMPTY);
      changes.add(
          new Change(
              "store:" + outputAt.asLong(), output, snapshot(w, output), snapshot(w, target)));
    }
    changes.addFirst(
        new Change(
            "worker:" + worker.getUuidAsString(),
            worker.pack(),
            snapshot(w, worker.pack()),
            snapshot(w, pack)));
    return changes;
  }
}
