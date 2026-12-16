package com.humor4fun.livingvillages;

import net.minecraft.entity.*;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** The native item is saved in entity NBT, never reconstructed from an item ID/count. */
public final class PumpPacketEntity extends Entity {
  ItemStack item = ItemStack.EMPTY;
  BlockPos controller = BlockPos.ORIGIN, destination = BlockPos.ORIGIN;
  Direction direction = Direction.NORTH;
  int progress;
  int journalVersion = 1;
  boolean returning;
  String phase = "prepared", status = "Native extraction prepared; never replay";

  public PumpPacketEntity(EntityType<? extends PumpPacketEntity> type, World world) {
    super(type, world);
    setNoGravity(true);
    setInvulnerable(true);
    noClip = true;
  }

  @Override
  protected void initDataTracker(DataTracker.Builder builder) {}

  @Override
  protected void writeCustomDataToNbt(NbtCompound nbt) {
    var payload = DefaultedList.ofSize(1, ItemStack.EMPTY);
    // V2 authority is the atomic native WAL, not independently saved entity NBT.
    payload.set(0, journalVersion == 2 ? ItemStack.EMPTY : item);
    Inventories.writeNbt(nbt, payload, getRegistryManager());
    nbt.putInt("journalVersion", journalVersion);
    nbt.putLong("controller", controller.asLong());
    nbt.putLong("destination", destination.asLong());
    nbt.putString("direction", direction.getName());
    nbt.putInt("progress", progress);
    nbt.putBoolean("returning", returning);
    nbt.putString("phase", phase);
    nbt.putString("status", status);
  }

  @Override
  protected void readCustomDataFromNbt(NbtCompound nbt) {
    journalVersion = nbt.contains("journalVersion", 3) ? nbt.getInt("journalVersion") : 1;
    var payload = DefaultedList.ofSize(1, ItemStack.EMPTY);
    Inventories.readNbt(nbt, payload, getRegistryManager());
    item = payload.get(0);
    controller = BlockPos.fromLong(nbt.getLong("controller"));
    destination = BlockPos.fromLong(nbt.getLong("destination"));
    var savedDirection = Direction.byName(nbt.getString("direction"));
    if (savedDirection == null) {
      phase = "invalid";
      status = "Invalid saved packet direction; preserve native custody";
      return;
    }
    returning = nbt.getBoolean("returning");
    direction = savedDirection;
    progress = nbt.getInt("progress");
    phase = nbt.getString("phase");
    status = nbt.getString("status");
  }

  @Override
  public void tick() {
    super.tick();
    setVelocity(Vec3d.ZERO);
    if (getWorld() instanceof ServerWorld w && w.getTime() % 10 == 0) {
      try {
        PumpPackets.step(w, this);
      } catch (RuntimeException ex) {
        status = "Waiting: " + ex.getMessage();
      }
      PumpPackets.observe(w, this);
    }
  }
}
