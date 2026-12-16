package com.humor4fun.livingvillages;

import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.*;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.world.World;

/** Actual native pack-animal inventory; no recipe/manifest can recreate a missing stack. */
public final class CaravanPackEntity extends LlamaEntity {
  private static final net.minecraft.entity.data.TrackedData<Integer> BAGS =
      net.minecraft.entity.data.DataTracker.registerData(
          CaravanPackEntity.class, net.minecraft.entity.data.TrackedDataHandlerRegistry.INTEGER);

  @Override
  protected void initDataTracker(net.minecraft.entity.data.DataTracker.Builder builder) {
    super.initDataTracker(builder);
    builder.add(BAGS, 0);
  }

  public int bags() {
    return dataTracker.get(BAGS);
  }

  void bags(int value) {
    if (value < 0 || value > 3) throw new IllegalArgumentException("Invalid cargo bag count");
    dataTracker.set(BAGS, value);
  }

  static final String CARGO = "living_villages:convoy_cargo",
      RECEIPTS = "living_villages:convoy_receipts";
  final SimpleInventory cargo = new SimpleInventory(81);
  NbtCompound receipts = new NbtCompound();
  boolean retired;
  String convoy = "";

  public CaravanPackEntity(EntityType<? extends LlamaEntity> type, World world) {
    super(type, world);
    setPersistent();
  }

  @Override
  protected void initGoals() {
    goalSelector.add(0, new SwimGoal(this));
  }

  @Override
  public ActionResult interactMob(net.minecraft.entity.player.PlayerEntity player, Hand hand) {
    if (!getWorld().isClient && getWorld() instanceof ServerWorld w)
      player.sendMessage(net.minecraft.text.Text.literal(Caravans.describe(w, convoy)), false);
    return ActionResult.SUCCESS;
  }

  @Override
  public void tick() {
    if (!getWorld().isClient
        && getWorld() instanceof ServerWorld w
        && age % 20 == 0
        && Caravans.retirementMarked(w, convoy, getUuid())
        && cargo.isEmpty()) retired = true;
    if (retired && !getWorld().isClient) {
      discard();
      return;
    }
    super.tick();
  }

  @Override
  public boolean canImmediatelyDespawn(double distance) {
    return false;
  }

  @Override
  public boolean canBreedWith(net.minecraft.entity.passive.AnimalEntity other) {
    return false;
  }

  @Override
  public boolean damage(DamageSource source, float amount) {
    if (getWorld() instanceof ServerWorld w && amount >= getHealth()) {
      try {
        // Complete checked extraction before native death can remove the inventory owner.
        Caravans.beforePackDeath(w, this);
      } catch (java.io.IOException | RuntimeException ex) {
        getNavigation().stop();
        LivingVillages.LOGGER.error(
            "Pack casualty waits for checked cargo recovery: {}", convoy, ex);
        return false;
      }
    }
    return super.damage(source, amount);
  }

  @Override
  protected void dropInventory() {
    // Convoy cargo was checked into private recovery before fatal damage. Vanilla equipment still
    // drops.
    super.dropInventory();
  }

  static NbtCompound encode(ServerWorld w, Inventory inventory) {
    var items = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
    for (int i = 0; i < items.size(); i++) items.set(i, inventory.getStack(i).copy());
    var n = new NbtCompound();
    Inventories.writeNbt(n, items, w.getRegistryManager());
    return n;
  }

  @Override
  public void writeCustomDataToNbt(NbtCompound n) {
    super.writeCustomDataToNbt(n);
    n.putInt("living_villages:convoy_bags", bags());
    n.putBoolean("living_villages:convoy_retired", retired);
    n.putString("living_villages:convoy", convoy);
    if (getWorld() instanceof ServerWorld w) n.put(CARGO, encode(w, cargo));
    n.put(RECEIPTS, receipts.copy());
  }

  @Override
  public void readCustomDataFromNbt(NbtCompound n) {
    super.readCustomDataFromNbt(n);
    bags(n.getInt("living_villages:convoy_bags"));
    retired = n.getBoolean("living_villages:convoy_retired");
    convoy = n.getString("living_villages:convoy");
    receipts = n.getCompound(RECEIPTS).copy();
    var items = DefaultedList.ofSize(81, ItemStack.EMPTY);
    Inventories.readNbt(n.getCompound(CARGO), items, getRegistryManager());
    for (int i = 0; i < items.size(); i++) cargo.setStack(i, items.get(i));
    if (getWorld() instanceof ServerWorld w && !encode(w, cargo).equals(n.getCompound(CARGO)))
      throw new IllegalArgumentException(
          "Unknown native cargo components; preserve original animal NBT");
  }
}
