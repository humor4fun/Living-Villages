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
public class WorkerEntity extends VillagerEntity {
  private static final TrackedData<String> ROLE =
      DataTracker.registerData(WorkerEntity.class, TrackedDataHandlerRegistry.STRING);
  private static final TrackedData<String> FACTION =
      DataTracker.registerData(WorkerEntity.class, TrackedDataHandlerRegistry.STRING);
  private String settlement = "";

  public boolean hostile() {
    return getDataTracker().get(FACTION).equals("pillager");
  }

  public String settlement() {
    return settlement;
  }

  public void membership(JsonObject town) {
    getDataTracker().set(FACTION, NativeFactions.faction(town));
    settlement = town.get("id").getAsString();
  }

  public NbtCompound custodyReceipts = new NbtCompound();
  NbtCompound clearingTools = new NbtCompound();
  NbtCompound legacyFactionReceipts = new NbtCompound();
  private net.minecraft.nbt.NbtElement legacyFactionReceiptData;
  private final SimpleInventory workPack = new FactionPackInventory(this);
  public NbtCompound pantryPackReceipts = new NbtCompound();
  public NbtCompound routePackReceipts = new NbtCompound();
  public NbtCompound work = new NbtCompound();

  public WorkerEntity(EntityType<? extends VillagerEntity> type, World world) {
    super(type, world);
    String id = Registries.ENTITY_TYPE.getId(type).toString();
    if (id.equals("living_villages:pillager_builder")
        || id.equals("living_villages:pillager_resident"))
      getDataTracker().set(FACTION, "pillager");
  }

  @Override
  protected void initDataTracker(DataTracker.Builder builder) {
    super.initDataTracker(builder);
    builder.add(ROLE, "citizen");
    builder.add(FACTION, "friendly");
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
    if (work.getBoolean("timberDelivery") || work.contains("renewRoot"))
      throw new IllegalArgumentException("Complete the timber delivery and Arborist request before changing professions");
    if(role().equals("rancher")&&getWorld() instanceof net.minecraft.server.world.ServerWorld world&&RancherService.assigned(world,this))
      throw new IllegalArgumentException("Retire or explicitly reassign this Rancher's settled native herd before changing profession; ranchstatus shows its custody UUID");
    FactionCustody.requireIdle(this);
    if(getWorld() instanceof net.minecraft.server.world.ServerWorld world && HouseholdPantries.assigned(world,this))throw new IllegalArgumentException("Finish retained pantry food custody before changing profession");
    if (MineCustody.pending(this))throw new IllegalArgumentException("Preserve the interrupted mine journal");
    if (WorkerMining.ordered(this))throw new IllegalArgumentException("Finish or explicitly clear the old Miner order before changing professions");
    if (work.getBoolean("handoffUncertain")
        || work.getBoolean("roadUncertain")
        || work.getBoolean("fundingUncertain")
        || work.contains("cargoLoaded"))
      throw new IllegalArgumentException(
          "Finish or inspect the saved native cargo/supply operation before changing profession");
    if(role().equals("gardener")&&getWorld() instanceof net.minecraft.server.world.ServerWorld gardenWorld&&GardenerOrders.assigned(gardenWorld,this))throw new IllegalArgumentException("Registered gardens retain their owner and native journal; choose another resident for a different profession");
    if(role().equals("farmer")&&getWorld() instanceof net.minecraft.server.world.ServerWorld world&&FarmerOrders.assigned(world,this)) {
      var field=FarmerFieldCustody.get(world,net.minecraft.util.math.BlockPos.fromLong(work.getLong("site")),getUuidAsString());
      if(field.contains("pending"))throw new IllegalArgumentException("Finish retained native field custody before reassignment");
    }
    getDataTracker().set(ROLE, role);
    if (role.equals("builder"))
      getAttributeInstance(net.minecraft.entity.attribute.EntityAttributes.GENERIC_FOLLOW_RANGE)
          .setBaseValue(96);
    ClerkSources.worker(this);
    var old = work;
    work = new NbtCompound();
    for(String key:new String[]{"clerkOrdinal","clerkKey"})if(old.contains(key))work.put(key,old.get(key).copy());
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

  @Override
  public ActionResult interactMob(net.minecraft.entity.player.PlayerEntity player, Hand hand) {
    return hostile() ? ActionResult.FAIL : super.interactMob(player, hand);
  }

  @Override
  public boolean isTeammate(Entity other) {
    if (hostile() && other instanceof net.minecraft.entity.mob.IllagerEntity) return true;
    if (other instanceof WorkerEntity worker && (hostile() || worker.hostile()))
      return hostile() == worker.hostile();
    return super.isTeammate(other);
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
    if (getWorld() instanceof net.minecraft.server.world.ServerWorld serverWorld)
      custodyReceipts = FactionCustody.prune(serverWorld, custodyReceipts);
    nbt.put("living_villages:faction_custody", custodyReceipts.copy());
    if (getWorld() instanceof net.minecraft.server.world.ServerWorld clearingWorld)
      clearingTools = ClearingToolIssue.prune(clearingWorld, clearingTools);
    nbt.put(ClearingToolIssue.KEY, clearingTools.copy());
    if (legacyFactionReceiptData != null)
      nbt.put("living_villages:custody", legacyFactionReceiptData.copy());
    nbt.putString("living_villages:role", role());
    nbt.putString("living_villages:faction", getDataTracker().get(FACTION));
    nbt.putString("living_villages:settlement", settlement);
    nbt.put("living_villages:work", work.copy());
    nbt.put(PantryCustody.RECEIPTS, pantryPackReceipts.copy());
    nbt.put(RouteNativeCustody.RECEIPTS, routePackReceipts.copy());
    var items = DefaultedList.ofSize(18, ItemStack.EMPTY);
    FactionCustody.inside(
        () -> {
          for (int i = 0; i < 18; i++) items.set(i, workPack.getStack(i));
          return null;
        });
    NbtCompound bag = new NbtCompound();
    Inventories.writeNbt(bag, items, getRegistryManager());
    nbt.put("living_villages:pack", bag);
    ClearingToolIssue.protectSave(this, nbt);
  }

  @Override
  public void readCustomDataFromNbt(NbtCompound nbt) {
    super.readCustomDataFromNbt(nbt);
    if (nbt.contains("living_villages:faction_custody")
        && !nbt.contains("living_villages:faction_custody", 10))
      throw new IllegalStateException("Unsupported native custody receipt; preserve entity NBT");
    custodyReceipts = nbt.getCompound("living_villages:faction_custody").copy();
    if (nbt.contains(ClearingToolIssue.KEY) && !nbt.contains(ClearingToolIssue.KEY, 10))
      throw new IllegalStateException("Unsupported clearing escrow; preserve native worker");
    clearingTools = nbt.getCompound(ClearingToolIssue.KEY).copy();
    legacyFactionReceiptData =
        nbt.contains("living_villages:custody") ? nbt.get("living_villages:custody").copy() : null;
    legacyFactionReceipts =
        legacyFactionReceiptData instanceof NbtCompound legacy ? legacy.copy() : new NbtCompound();
    if (nbt.contains("living_villages:role"))
      getDataTracker().set(ROLE, nbt.getString("living_villages:role"));
    if (nbt.contains("living_villages:faction")) {
      String faction = nbt.getString("living_villages:faction");
      if (!java.util.Set.of("friendly", "pillager").contains(faction))
        throw new IllegalArgumentException("Unknown saved faction");
      getDataTracker().set(FACTION, faction);
    }
    settlement = nbt.getString("living_villages:settlement");
    work = nbt.getCompound("living_villages:work");
    pantryPackReceipts = nbt.getCompound(PantryCustody.RECEIPTS).copy();
    routePackReceipts = nbt.getCompound(RouteNativeCustody.RECEIPTS).copy();
    var items = DefaultedList.ofSize(18, ItemStack.EMPTY);
    Inventories.readNbt(nbt.getCompound("living_villages:pack"), items, getRegistryManager());
    FactionCustody.inside(
        () -> {
          for (int i = 0; i < 18; i++) workPack.setStack(i, items.get(i));
          return null;
        });
  }

  /** Only newly reserved hostile actors carry this staging flag. It is not a duty/pack lock. */
  @Override
  public void tick() {
    if (work.contains("hostileSpawnAnchor")) {
      var at = net.minecraft.util.math.BlockPos.fromLong(work.getLong("hostileSpawnAnchor"));
      setVelocity(net.minecraft.util.math.Vec3d.ZERO);
      setPosition(at.getX() + .5, at.getY(), at.getZ() + .5);
      return; // do not fall, enter portals or migrate entity files before the checked receipt
    }
    super.tick();
  }

  @Override
  public void move(net.minecraft.entity.MovementType type, net.minecraft.util.math.Vec3d movement) {
    if (!work.contains("hostileSpawnAnchor")) super.move(type, movement);
  }

  @Override
  public boolean isPushable() {
    return !work.contains("hostileSpawnAnchor") && super.isPushable();
  }

  @Override
  protected void mobTick() {
    if(ClearingToolIssue.busy(this)) {
      if(!ClearingApproach.moving(this))getNavigation().stop();
      return; // Navigation ticks in MobEntity; vanilla brain must not replace its checked path.
    }
    if (FactionCustody.busy(this)) {
      ExplorerMovement.stop(this);
      getNavigation().stop();
      return;
    }
    ExplorerMovement.tick(this);
    if (!hostile() && !WorkerEngine.FIELD.contains(role())) super.mobTick();
  }

  public void prepareClearingRemoval(net.minecraft.entity.Entity.RemovalReason reason) {
    ClearingToolIssue.departing(this, reason.shouldDestroy());
  }

  @Override
  protected void dropInventory() {
    ClearingToolIssue.departing(this, true);
    super.dropInventory();
    if (!getWorld().isClient) {
      // Reserved native slots remain represented by the durable faction WAL. Never drop a
      // provisional copy or throw from death; unrelated gear follows ordinary native drops.
      var drops = new SimpleInventory(18);
      for (int slot = 0; slot < 18; slot++)
        if (!FactionCustody.reserved(workPack, slot))
          drops.setStack(slot, workPack.removeStack(slot));
      ItemScatterer.spawn(getWorld(), getBlockPos(), drops);
    }
  }
}
