package com.humor4fun.livingvillages;

import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.data.*;
import net.minecraft.entity.passive.WanderingTraderEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.village.*;
import net.minecraft.world.World;

/** Neutral company member: deliberately neither VillagerEntity nor managed WorkerEntity. */
public final class CaravanCrewEntity extends WanderingTraderEntity {
  private static final TrackedData<String> ROLE =
      DataTracker.registerData(CaravanCrewEntity.class, TrackedDataHandlerRegistry.STRING);
  private static final TrackedData<Boolean> CHARTER =
      DataTracker.registerData(CaravanCrewEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
  boolean retired;
  String convoy = "";

  public CaravanCrewEntity(EntityType<? extends WanderingTraderEntity> type, World world) {
    super(type, world);
    setPersistent();
  }

  @Override
  protected void initDataTracker(DataTracker.Builder builder) {
    super.initDataTracker(builder);
    builder.add(ROLE, "worker");
    builder.add(CHARTER, false);
  }

  public String role() {
    return dataTracker.get(ROLE);
  }

  public boolean pillagerCharter() {
    return dataTracker.get(CHARTER);
  }

  void company(String id, String role, boolean charter) {
    CaravanRules.appearance(role);
    convoy = id;
    dataTracker.set(ROLE, role);
    dataTracker.set(CHARTER, charter);
    offers = null;
    if (role.equals("guard")) equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    setCustomName(Text.literal((charter ? "Ash" : "Amber") + " Road Company · " + role));
    setCustomNameVisible(true);
  }

  @Override
  protected void initGoals() {
    goalSelector.add(0, new SwimGoal(this));
  }

  @Override
  public void tickMovement() {
    setDespawnDelay(Integer.MAX_VALUE);
    super.tickMovement();
  }

  @Override
  public void tick() {
    if (!getWorld().isClient
        && getWorld() instanceof ServerWorld w
        && age % 20 == 0
        && Caravans.retirementMarked(w, convoy, getUuid())) retired = true;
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
  public ActionResult interactMob(net.minecraft.entity.player.PlayerEntity player, Hand hand) {
    if (role().equals("worker") || role().equals("guard")) {
      if (!getWorld().isClient && getWorld() instanceof ServerWorld w)
        player.sendMessage(Text.literal(Caravans.describe(w, convoy)), false);
      return ActionResult.SUCCESS;
    }
    return super.interactMob(player, hand);
  }

  @Override
  protected void fillRecipes() {
    offers = new TradeOfferList();
    var catalog = NativeCatalog.index();
    if (!catalog.has("caravans")) return;
    var trades =
        catalog.getAsJsonObject("caravans").getAsJsonObject("trades").getAsJsonArray(role());
    if (trades == null) return;
    for (var entry : trades) {
      var t = entry.getAsJsonObject();
      var want = t.getAsJsonArray("wants").get(0).getAsJsonObject();
      var give = t.getAsJsonArray("gives").get(0).getAsJsonObject();
      offers.add(
          new TradeOffer(
              new TradedItem(
                  Registries.ITEM.get(Identifier.of(want.get("item").getAsString())),
                  want.get("quantity").getAsInt()),
              new ItemStack(
                  Registries.ITEM.get(Identifier.of(give.get("item").getAsString())),
                  give.get("quantity").getAsInt()),
              t.has("max_uses") ? t.get("max_uses").getAsInt() : 16,
              1,
              .05F));
    }
  }

  @Override
  public void writeCustomDataToNbt(NbtCompound n) {
    super.writeCustomDataToNbt(n);
    n.putBoolean("living_villages:convoy_retired", retired);
    n.putString("living_villages:convoy", convoy);
    n.putString("living_villages:crew_role", role());
    n.putBoolean("living_villages:charter", pillagerCharter());
  }

  @Override
  public void readCustomDataFromNbt(NbtCompound n) {
    super.readCustomDataFromNbt(n);
    retired = n.getBoolean("living_villages:convoy_retired");
    convoy = n.getString("living_villages:convoy");
    String role = n.getString("living_villages:crew_role");
    CaravanRules.appearance(role);
    dataTracker.set(ROLE, role);
    dataTracker.set(CHARTER, n.getBoolean("living_villages:charter"));
  }
}
