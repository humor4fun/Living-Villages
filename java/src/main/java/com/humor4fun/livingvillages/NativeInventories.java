package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.component.*;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public final class NativeInventories {
  public static boolean ordinary(ItemStack s) {
    return !s.isEmpty()
        && !s.contains(DataComponentTypes.CUSTOM_NAME)
        && s.getOrDefault(DataComponentTypes.LORE, LoreComponent.DEFAULT).lines().isEmpty()
        && !s.hasEnchantments();
  }

  public static Inventory at(ServerWorld w, BlockPos pos) {
    if (!w.isChunkLoaded(pos)) return null;
    BlockState s = w.getBlockState(pos);
    if (s.getBlock() instanceof ChestBlock chest) {
      if (s.get(ChestBlock.CHEST_TYPE) != net.minecraft.block.enums.ChestType.SINGLE)
        for (var d : net.minecraft.util.math.Direction.Type.HORIZONTAL)
          if (!w.isChunkLoaded(pos.offset(d))) return null;
      return ChestBlock.getInventory(chest, s, w, pos, true);
    }
    return w.getBlockEntity(pos) instanceof BarrelBlockEntity barrel ? barrel : null;
  }

  public static int count(Inventory inventory, Item item) {
    int n = 0;
    for (int i = 0; i < inventory.size(); i++) {
      if (FactionCustody.reserved(inventory, i)) continue;
      var s = inventory.getStack(i);
      if (s.isOf(item) && ordinary(s)) n += s.getCount();
    }
    return n;
  }

  public static int slot(Inventory inv, Item item) {
    for (int i = 0; i < inv.size(); i++)
      if (!FactionCustody.reserved(inv, i)
          && inv.getStack(i).isOf(item)
          && ordinary(inv.getStack(i))) return i;
    return -1;
  }

  public static boolean take(Inventory inv, Item item, int amount) {
    if (count(inv, item) < amount) return false;
    for (int i = 0; i < inv.size() && amount > 0; i++) {
      if (FactionCustody.reserved(inv, i)) continue;
      var s = inv.getStack(i);
      if (s.isOf(item) && ordinary(s)) {
        int n = Math.min(s.getCount(), amount);
        s.decrement(n);
        amount -= n;
      }
    }
    inv.markDirty();
    return true;
  }

  private static List<ItemStack> snapshot(Inventory inv) {
    List<ItemStack> items = new ArrayList<>();
    for (int i = 0; i < inv.size(); i++) items.add(inv.getStack(i).copy());
    return items;
  }

  private static ItemStack put(Inventory inventory, List<ItemStack> slots, ItemStack value) {
    ItemStack left = value.copy();
    for (boolean empty : new boolean[] {false, true})
      for (int i = 0; i < slots.size() && !left.isEmpty(); i++) {
        if (FactionCustody.reserved(inventory, i)) continue;
        var old = slots.get(i);
        if (empty
            ? !old.isEmpty()
            : old.isEmpty() || !ItemStack.areItemsAndComponentsEqual(old, left)) continue;
        int room = Math.min(64, left.getMaxCount()) - (old.isEmpty() ? 0 : old.getCount()),
            n = Math.min(room, left.getCount());
        if (n <= 0) continue;
        if (old.isEmpty()) slots.set(i, left.copyWithCount(n));
        else old.increment(n);
        left.decrement(n);
      }
    return left;
  }

  public static boolean fits(Inventory inv, List<ItemStack> items) {
    var slots = snapshot(inv);
    for (var item : items) if (!put(inv, slots, item).isEmpty()) return false;
    return true;
  }

  public static boolean add(Inventory inv, List<ItemStack> items) {
    var slots = snapshot(inv);
    for (var item : items) if (!put(inv, slots, item).isEmpty()) return false;
    for (int i = 0; i < slots.size(); i++)
      if (!FactionCustody.reserved(inv, i)) inv.setStack(i, slots.get(i));
    inv.markDirty();
    return true;
  }

  public static int move(Inventory from, Inventory to, int slot, int limit) {
    if (from == to || FactionCustody.reserved(from, slot)) return 0;
    ItemStack original = from.getStack(slot);
    if (original.isEmpty()) return 0;
    ItemStack moving = original.copyWithCount(Math.min(limit, original.getCount()));
    var slots = snapshot(to);
    ItemStack left = put(to, slots, moving);
    int moved = moving.getCount() - left.getCount();
    if (moved <= 0) return 0;
    // One synchronous server action: preserve every stack's native components.
    for (int i = 0; i < slots.size(); i++)
      if (!FactionCustody.reserved(to, i)) to.setStack(i, slots.get(i));
    original.decrement(moved);
    from.markDirty();
    to.markDirty();
    return moved;
  }

  private NativeInventories() {}
}
