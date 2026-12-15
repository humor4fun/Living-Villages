package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.minecraft.entity.*;
import net.minecraft.entity.data.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.village.*;
import net.minecraft.world.World;

/** Managed residents keep their entity, native trades and real carried work inventory. */
public final class WorkerEntity extends VillagerEntity {
  private static final TrackedData<String> ROLE =
      DataTracker.registerData(WorkerEntity.class, TrackedDataHandlerRegistry.STRING);
  private final SimpleInventory workPack = new SimpleInventory(18);
  public NbtCompound work = new NbtCompound();

  public WorkerEntity(EntityType<? extends VillagerEntity> type, World world) {
    super(type, world);
  }

  @Override
  protected void initDataTracker(DataTracker.Builder builder) {
    super.initDataTracker(builder);
    builder.add(ROLE, "citizen");
  }

  public String role() {
    return getDataTracker().get(ROLE);
  }

  public JsonObject roleInfo() {
    return NativeCatalog.index().getAsJsonArray("professions").asList().stream()
        .map(JsonElement::getAsJsonObject)
        .filter(j -> j.get("id").getAsString().equals(role()))
        .findFirst()
        .orElse(null);
  }

  public void role(String role) {
    if (!role.equals("builder")
        && !role.equals("citizen")
        && NativeCatalog.index().getAsJsonArray("professions").asList().stream()
            .noneMatch(e -> e.getAsJsonObject().get("id").getAsString().equals(role)))
      throw new IllegalArgumentException("Unknown profession");
    if (role.equals(role())) return;
    getDataTracker().set(ROLE, role);
    if (role.equals("builder"))
      getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE)
          .setBaseValue(96);
    var old = work;
    work = new NbtCompound();
    if (old.contains("store")) work.putLong("store", old.getLong("store"));
    setOffers(new TradeOfferList());
    fillRecipes();
    String label =
        role.equals("builder")
            ? "Village Builder"
            : role.equals("citizen") ? "Resident" : roleInfo().get("name").getAsString();
    String name =
        getCustomName() == null ? "Rowan" : getCustomName().getString().replaceAll(" the .+$", "");
    setCustomName(Text.literal(name + " the " + label).formatted(Formatting.GOLD));
    setCustomNameVisible(true);
  }

  public SimpleInventory pack() {
    return workPack;
  }

  @Override
  protected void fillRecipes() {
    TradeOfferList trades = new TradeOfferList();
    JsonObject info = roleInfo();
    if (info != null)
      for (JsonElement e : info.getAsJsonArray("offers")) {
        JsonObject offer = e.getAsJsonObject();
        String id = offer.get("item").getAsString();
        if (!id.contains(":")) id = "minecraft:" + id;
        var item = Registries.ITEM.get(Identifier.of(id));
        if (item == Items.AIR) throw new IllegalStateException("Unmapped trade item " + id);
        int count = offer.get("n").getAsInt();
        boolean buy = offer.has("buy") && offer.get("buy").getAsBoolean();
        int price = offer.has("price") ? offer.get("price").getAsInt() : 1;
        trades.add(
            new TradeOffer(
                new TradedItem(buy ? item : Items.EMERALD, buy ? count : price),
                new ItemStack(buy ? Items.EMERALD : item, buy ? 1 : count),
                16,
                1,
                .05F));
      }
    setOffers(trades);
  }

  @Override
  public void writeCustomDataToNbt(NbtCompound nbt) {
    super.writeCustomDataToNbt(nbt);
    nbt.putString("living_villages:role", role());
    nbt.put("living_villages:work", work.copy());
    var items = DefaultedList.ofSize(18, ItemStack.EMPTY);
    for (int i = 0; i < 18; i++) items.set(i, workPack.getStack(i));
    NbtCompound bag = new NbtCompound();
    Inventories.writeNbt(bag, items, getRegistryManager());
    nbt.put("living_villages:pack", bag);
  }

  @Override
  public void readCustomDataFromNbt(NbtCompound nbt) {
    super.readCustomDataFromNbt(nbt);
    if (nbt.contains("living_villages:role"))
      getDataTracker().set(ROLE, nbt.getString("living_villages:role"));
    work = nbt.getCompound("living_villages:work");
    var items = DefaultedList.ofSize(18, ItemStack.EMPTY);
    Inventories.readNbt(nbt.getCompound("living_villages:pack"), items, getRegistryManager());
    for (int i = 0; i < 18; i++) workPack.setStack(i, items.get(i));
  }

  @Override
  protected void mobTick() {
    if (!WorkerEngine.FIELD.contains(role())) super.mobTick();
  }

  @Override
  protected void dropInventory() {
    super.dropInventory();
    if (!getWorld().isClient) {
      ItemScatterer.spawn(getWorld(), getBlockPos(), workPack);
      workPack.clear();
    }
  }
}
