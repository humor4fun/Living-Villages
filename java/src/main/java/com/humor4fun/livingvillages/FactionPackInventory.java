package com.humor4fun.livingvillages;

import net.minecraft.inventory.SimpleInventory;

/** Ordinary native reads/writes. Pending protection belongs at gameplay/duty boundaries. */
final class FactionPackInventory extends SimpleInventory {
  private final WorkerEntity owner;

  FactionPackInventory(WorkerEntity owner) {
    super(18);
    this.owner = owner;
  }

  WorkerEntity owner() {
    return owner;
  }
}
