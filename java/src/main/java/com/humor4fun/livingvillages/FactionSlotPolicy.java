package com.humor4fun.livingvillages;

import java.util.List;
import java.util.function.BiPredicate;

/** Pure changed-slot policy; native ItemStack component equality is supplied by the adapter. */
final class FactionSlotPolicy {
  static <T> boolean changed(List<T> before, List<T> after, int slot, BiPredicate<T, T> equal) {
    if (slot < 0) return false;
    if (slot >= before.size() || slot >= after.size()) return true;
    return !equal.test(before.get(slot), after.get(slot));
  }

  private FactionSlotPolicy() {}
}
