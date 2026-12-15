package com.humor4fun.livingvillages;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public final class GraveBlockEntity extends BlockEntity implements SidedInventory {
  private final DefaultedList<ItemStack> items = DefaultedList.ofSize(54, ItemStack.EMPTY);
  public String owner = "", token = "", death = "";
  public boolean ready = false;

  public GraveBlockEntity(BlockPos p, BlockState s) {
    super(VillageBlocks.GRAVE_ENTITY, p, s);
  }

  @Override
  protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.writeNbt(nbt, lookup);
    Inventories.writeNbt(nbt, items, lookup);
    nbt.putString("owner", owner);
    nbt.putString("token", token);
    nbt.putString("death", death);
    nbt.putBoolean("ready", ready);
  }

  @Override
  protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.readNbt(nbt, lookup);
    Inventories.readNbt(nbt, items, lookup);
    owner = nbt.getString("owner");
    token = nbt.getString("token");
    death = nbt.getString("death");
    ready = nbt.getBoolean("ready");
  }

  public int[] getAvailableSlots(Direction side) {
    return new int[0];
  }

  public boolean canInsert(int slot, ItemStack stack, Direction side) {
    return false;
  }

  public boolean canExtract(int slot, ItemStack stack, Direction side) {
    return false;
  }

  public int size() {
    return items.size();
  }

  public boolean isEmpty() {
    return items.stream().allMatch(ItemStack::isEmpty);
  }

  public ItemStack getStack(int slot) {
    return items.get(slot);
  }

  public ItemStack removeStack(int slot, int amount) {
    var out = Inventories.splitStack(items, slot, amount);
    markDirty();
    return out;
  }

  public ItemStack removeStack(int slot) {
    var out = Inventories.removeStack(items, slot);
    markDirty();
    return out;
  }

  public void setStack(int slot, ItemStack stack) {
    items.set(slot, stack);
    markDirty();
  }

  public boolean canPlayerUse(PlayerEntity player) {
    return false;
  }

  public void clear() {
    items.clear();
    markDirty();
  }
}
