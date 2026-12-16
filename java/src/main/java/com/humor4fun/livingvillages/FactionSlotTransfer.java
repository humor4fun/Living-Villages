package com.humor4fun.livingvillages;

import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;

/** Vanilla-equivalent quick-move iteration that skips reserved slots even in the merge pass. */
public final class FactionSlotTransfer {
  public static boolean hasReserved(List<Slot> slots, int start, int end) {
    for (int i = start; i < end; i++)
      if (FactionCustody.reserved(slots.get(i).inventory, slots.get(i).getIndex())) return true;
    return false;
  }

  public static boolean insert(
      List<Slot> slots, ItemStack stack, int start, int end, boolean reverse) {
    boolean moved = false;
    int step = reverse ? -1 : 1;
    if (stack.isStackable())
      for (int i = reverse ? end - 1 : start;
          i >= start && i < end && !stack.isEmpty();
          i += step) {
        var slot = slots.get(i);
        if (FactionCustody.reserved(slot.inventory, slot.getIndex())) continue;
        var old = slot.getStack();
        if (old.isEmpty() || !ItemStack.areItemsAndComponentsEqual(old, stack)) continue;
        int take = Math.min(stack.getCount(), slot.getMaxItemCount(old) - old.getCount());
        if (take > 0) {
          stack.decrement(take);
          old.increment(take);
          slot.markDirty();
          moved = true;
        }
      }
    for (int i = reverse ? end - 1 : start; i >= start && i < end && !stack.isEmpty(); i += step) {
      var slot = slots.get(i);
      if (FactionCustody.reserved(slot.inventory, slot.getIndex())
          || !slot.getStack().isEmpty()
          || !slot.canInsert(stack)) continue;
      slot.setStack(stack.split(Math.min(stack.getCount(), slot.getMaxItemCount(stack))));
      slot.markDirty();
      moved = true;
      break;
    }
    return moved;
  }

  private FactionSlotTransfer() {}
}
