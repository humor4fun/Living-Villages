package com.humor4fun.livingvillages;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public final class GraveBlockEntity extends BlockEntity implements SidedInventory {
  private final DefaultedList<ItemStack> items = DefaultedList.ofSize(54, ItemStack.EMPTY);
  public String owner = "", token = "", death = "";
  public boolean ready = false;
  public boolean journalOwned = false;
  public String adoptionReceipt = "", journalGeneration = "";
  // No item JSON: release receipts refer to guarded native ItemEntity UUIDs.
  public NbtCompound releasePlan = new NbtCompound();

  public GraveBlockEntity(BlockPos p, BlockState s) {
    super(VillageBlocks.GRAVE_ENTITY, p, s);
  }

  // Owner text is observable before interaction. Never synchronize the private
  // native inventory or the durable capture token just to render its label.
  @Override
  public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup lookup) {
    NbtCompound nbt = new NbtCompound();
    nbt.putString("owner", owner);
    return nbt;
  }

  @Override
  public BlockEntityUpdateS2CPacket toUpdatePacket() {
    return BlockEntityUpdateS2CPacket.create(this);
  }

  @Override
  protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.writeNbt(nbt, lookup);
    Inventories.writeNbt(nbt, items, lookup);
    nbt.putString("owner", owner);
    nbt.putString("token", token);
    nbt.putString("death", death);
    nbt.putBoolean("ready", ready);
    nbt.putBoolean("journalOwned", journalOwned);
    nbt.putString("adoptionReceipt", adoptionReceipt);
    nbt.putString("journalGeneration", journalGeneration);
    nbt.put("releasePlan", releasePlan.copy());
  }

  @Override
  protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
    super.readNbt(nbt, lookup);
    Inventories.readNbt(nbt, items, lookup);
    owner = nbt.getString("owner");
    token = nbt.getString("token");
    death = nbt.getString("death");
    ready = nbt.getBoolean("ready");
    adoptionReceipt = nbt.getString("adoptionReceipt");
    journalGeneration = nbt.getString("journalGeneration");
    journalOwned = nbt.getBoolean("journalOwned") || !adoptionReceipt.isEmpty();
    releasePlan = nbt.getCompound("releasePlan");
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
    return journalOwned ? GraveService.projectedStack(this, slot) : items.get(slot);
  }

  public ItemStack removeStack(int slot, int amount) {
    if (journalOwned) return ItemStack.EMPTY;
    var out = Inventories.splitStack(items, slot, amount);
    markDirty();
    return out;
  }

  public ItemStack removeStack(int slot) {
    if (journalOwned) return ItemStack.EMPTY;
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
