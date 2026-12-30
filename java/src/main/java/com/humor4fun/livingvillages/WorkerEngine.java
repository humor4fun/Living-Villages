package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;

public final class WorkerEngine {
  public static final Set<String> FIELD =
      Set.of(
          "storekeeper",
          "healer",
          "bath_attendant",
          "gardener",
          "herbalist",
          "farmer",
          "miner",
          "lumberjack",
          "arborist",
          "rancher",
          "quarry_operator",
          "explorer",
          "road_builder",
          "pioneer",
          "town_guard",
          "ranger",
          "raider",
          "caravan_guard");

  public static void initialize() {
    ServerTickEvents.END_WORLD_TICK.register(WorkerEngine::tick);
    net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.UNLOAD.register((server,world)->BathhouseService.unload(world));
    ServerLivingEntityEvents.AFTER_DEATH.register(
        (entity, damage) -> {
          if (!(entity.getWorld() instanceof ServerWorld w)) return;
          BathhouseService.stop(entity);
          NativeFactions.death(w, entity.getUuidAsString(), damage.getAttacker() instanceof ServerPlayerEntity p ? p : null);
        });
    UseEntityCallback.EVENT.register(
        (player, world, hand, target, hit) -> {
          if (world.isClient
              || !(target instanceof WorkerEntity worker)
              || worker.role().equals("builder")
              || !(player instanceof ServerPlayerEntity p)) return ActionResult.PASS;
          if (worker.hostile()) return ActionResult.FAIL;
          if (player.isSneaking()
              && !player.getStackInHand(hand).isEmpty()
              && FactionCustody.busy(worker)) {
            player.sendMessage(
                Text.literal(
                    "This worker's faction transfer is paused; supplies remain with you. Repair"
                        + " storage/restart."),
                false);
            return ActionResult.SUCCESS;
          }
          if (player.isSneaking()) {
            if (MineCustody.pending(worker) || !RouteNativeCustody.packAvailable(worker)) {
              player.sendMessage(
                  Text.literal(
                      "This carried pack is in checked private custody; recovery is preserving its"
                          + " original items."),
                  false);
              return ActionResult.SUCCESS;
            }
            ItemStack held = player.getStackInHand(hand);
            if (worker.role().equals("bath_attendant")) {
              try {
                if (held.isEmpty()) { BathhouseService.stop(p); p.sendMessage(Text.literal("Bath cancelled; unused supplies retained. To request, enter shallow water beside the assigned changing space and sneak with a water bucket; carry white wool towel."),false); }
                else if (held.isOf(Items.WATER_BUCKET)) BathhouseService.request(p, worker);
                else p.sendMessage(Text.literal("Bath: sneak with a water bucket to request, or an empty hand to cancel. Carry a plain white wool towel."),false);
              } catch (IllegalArgumentException ex) { p.sendMessage(Text.literal(ex.getMessage()),false); }
              return ActionResult.SUCCESS;
            }
            if (held.isEmpty() && worker.role().equals("healer")) {
              try {
                ClinicService.treat(p, worker);
              } catch (IllegalArgumentException ex) {
                p.sendMessage(Text.literal(ex.getMessage()), false);
              }
              return ActionResult.SUCCESS;
            }
            if (!held.isEmpty()) {
              int available = held.getCount();
              if (!NativeInventories.add(worker.pack(), List.of(held.copy()))) {
                player.sendMessage(Text.literal("That worker's carried pack is full."), false);
                return ActionResult.SUCCESS;
              }
              held.decrement(available);
              player.getInventory().markDirty();
              player.sendMessage(
                  Text.literal("Gave " + available + " items to " + worker.getName().getString()),
                  false);
            } else VillageWorkersUI.pack(p, worker);
            return ActionResult.SUCCESS;
          }
          var info = worker.roleInfo();
          if (info == null || info.getAsJsonArray("offers").isEmpty()) {
            inspect(p, worker);
            return ActionResult.SUCCESS;
          }
          return ActionResult.PASS;
        });
  }

  static final int VISITS_PER_TICK = 8;
  private static final Map<ServerWorld, RosterScheduler> schedules = new WeakHashMap<>();

  private static void tick(ServerWorld w) {
    BathhouseService.tick(w);
    if (w.getTime() % 20 != 0) return;
    ServiceEngine.tick(w);
    try{FarmerOrders.reconcile(w);}catch(RuntimeException ex){LivingVillages.LOGGER.debug("Native Farmer recovery waits",ex);}
    var towns = SettlementState.get(w).towns;
    var schedule = schedules.computeIfAbsent(w, key -> new RosterScheduler());
    Set<String> seen = new HashSet<>();
    for (int n = 0; n < VISITS_PER_TICK; n++) {
      var visit = schedule.next(towns);
      if (visit == null) break;
      var t = visit.town();
      String id = visit.resident().get("uuid").getAsString();
      if (!seen.add(id)) continue;
      Entity entity = w.getEntity(UUID.fromString(id));
      if (!(entity instanceof WorkerEntity worker))continue;
      boolean pantryDuty=worker.role().equals("storekeeper")&&HouseholdPantries.hasRequests(t)
          &&w.shouldTickEntity(new ChunkPos(worker.getBlockPos()).getStartPos());
      if(!pantryDuty&&w.getPlayers().stream().noneMatch(p->p.getBlockPos().isWithinDistance(worker.getBlockPos(),96)))continue;
      try {
        if (worker.getCustomer() != null || !worker.isAlive() || NativeHostileSites.staged(t, id)) continue;
        if (!RouteNativeCustody.packAvailable(worker)) {
          status(
              worker,
              "Carried pack is privately held by native recovery; original items are preserved");
          continue;
        }
        if (pauseForFactionCustody(worker)) continue;
        if (MineCustody.pending(worker)) {
          MineCustody.recover(w,worker);
          continue;
        }
        if(PantryCustody.busy(w,worker)){status(worker,"Native pantry custody pending; original food retained");continue;}
        if(worker.role().equals("storekeeper")&&HouseholdPantries.assigned(w,worker)){HouseholdPantries.step(w,t,worker);continue;}
        WorkerRoutes.reconcileMembership(w, t, worker);
        if(worker.role().equals("farmer"))FarmerOrders.assigned(w,worker);
        if(Set.of("gardener","herbalist").contains(worker.role()))GardenerOrders.assigned(w,worker);
        if (pauseForServiceOrder(w, worker)) continue;
        if (worker.hostile()) {
          if (NativeFactions.defeated(t)) continue;
          NativeFactions.equip(w, t, worker);
          if (NativeTransport.step(w, t, worker)) continue;
          if (!w.getEntitiesByClass(
                  net.minecraft.entity.LivingEntity.class,
                  new Box(worker.getBlockPos()).expand(24),
                  target -> NativeFactions.enemy(worker, target))
              .isEmpty()) WorkerCombat.step(w, t, worker);
          continue;
        }
        if (!PublicSpaces.assigned(w, worker)
            && !WorkerRoutes.ownsDuty(w, t, worker) && NativeTransport.step(w, t, worker)) continue;
        if (!FIELD.contains(worker.role())) {
          restock(w, worker);
          continue;
        }
        if (w.getTimeOfDay() % 24000 >= 12000 && !(worker.role().equals("explorer") && ExplorerExpeditions.active(w,worker)!=null)) {
          if (worker.getBrain().getOptionalRegisteredMemory(MemoryModuleType.HOME).isPresent())
            go(
                worker,
                worker.getBrain().getOptionalRegisteredMemory(MemoryModuleType.HOME).get().pos());
          status(worker, "Returning home for the night");
          continue;
        }
        if (t.has("workersPaused") && t.get("workersPaused").getAsBoolean()) {
          status(worker, "Working professions paused");
          continue;
        }
        if (worker.role().equals("bath_attendant")) {
          ClinicService.attendBathhouse(w,t,worker);
          restock(w,worker);
          continue;
        }
        if (worker.role().equals("healer")) {
          ClinicService.attend(w, t, worker);
          restock(w, worker);
          continue;
        }
        // An explicit survey owns its carried kit and navigation until original-book delivery.
        // Ambient logistics must not unload the compass/book or redirect its physical return.
        if (WorkerRoutes.reserved(w, worker.getUuidAsString())
            || worker.role().equals("explorer") && ExplorerExpeditions.active(w, worker) != null) {
          WorkerRoutes.step(w, t, worker);
          continue;
        }
        if (worker.role().equals("storekeeper")) {
          restock(w, worker);
          if(!HouseholdPantries.step(w,t,worker))StorekeeperService.tick(w, t, worker);
          continue;
        }
        if (PublicSpaces.step(w, t, worker)) continue;
        if (WorkerForestry.deliver(w, t, worker)) continue;
        if (!Set.of("gardener","herbalist","rancher").contains(worker.role()) && !(worker.role().equals("farmer") && worker.work.getBoolean("cropOrders")) && logistics(w, t, worker)) continue;
        switch (worker.role()) {
          case "explorer", "road_builder", "pioneer" -> WorkerRoutes.step(w, t, worker);
          case "gardener", "herbalist" -> GardenerOrders.step(w,t,worker);
          case "farmer" -> WorkerFarming.crop(w, t, worker);
          case "rancher" -> WorkerFarming.animals(w, t, worker);
          case "miner" -> WorkerMining.step(w, t, worker);
          case "arborist" -> WorkerForestry.plant(w, t, worker);
          case "lumberjack" -> WorkerForestry.cut(w, t, worker);
          case "town_guard", "ranger", "raider", "caravan_guard" -> WorkerCombat.step(w, t, worker);
          default ->
              status(worker, "Supply role assigned; its Java field service is not yet available");
        }
      } catch (Exception ex) {
        status(worker, "Waiting: " + ex.getMessage());
        WorkerRoutes.waiting(w, worker, "Waiting: " + ex.getMessage());
        LivingVillages.LOGGER.debug("Worker waits", ex);
      }
    }
  }

  static boolean pauseForServiceOrder(ServerWorld world, WorkerEntity worker) {
    if (!ServiceEngine.assigned(world, worker)) return false;
    status(worker, "Assigned to a service order; see Service orders");
    return true; // Preserve service navigation; ambient hostile/transport duties wait.
  }

  static boolean pauseForFactionCustody(WorkerEntity worker) {
    if (!FactionCustody.busy(worker)) return false;
    if(ClearingToolIssue.busy(worker)) {
      // The clearing controller exclusively owns this duty and its checked route.
      // Do not cancel that route or run ordinary profession AI between phases.
      if(!ClearingApproach.moving(worker))worker.getNavigation().stop();
      return true;
    }
    worker.getNavigation().stop();
    status(
        worker,
        "Faction transfer paused; reserved slots stay private, other gear is accessible. Repair"
            + " storage/restart.");
    return true;
  }

  public static void status(WorkerEntity worker, String message) {
    worker.work.putString("status", message);
    ClerkSources.worker(worker);
  }

  public static boolean go(WorkerEntity worker, BlockPos at) {
    return go(worker, at, 3.5);
  }

  static boolean go(WorkerEntity worker, BlockPos at, double arrivalRadius) {
    if (!worker.getWorld().isChunkLoaded(at))
      throw new IllegalArgumentException("Work area is unloaded");
    if (worker.squaredDistanceTo(Vec3d.ofBottomCenter(at)) < arrivalRadius * arrivalRadius) {
      worker.getNavigation().stop();
      return true;
    }
    worker.getNavigation().startMovingTo(at.getX() + .5, at.getY(), at.getZ() + .5, .65);
    status(worker, "Walking to " + at.toShortString());
    return false;
  }

  public static boolean blocked(ServerWorld w, BlockPos at, WorkerEntity except) {
    return FarmerFieldCustody.protectedAt(w, at, except.getUuidAsString())
        || SettlementRuntime.protectedAt(w, at)
        || PublicSpaces.reserved(w, at, null)
        || MachineBlockEntity.protectedAt(w, at)
        || sites(w, at, except);
  }

  public static boolean sites(ServerWorld w, BlockPos at, WorkerEntity except) {
    for (JsonElement e : SettlementState.get(w).towns)
      for (JsonElement r : e.getAsJsonObject().getAsJsonArray("residents")) {
        Entity entity = w.getEntity(UUID.fromString(r.getAsJsonObject().get("uuid").getAsString()));
        if (entity instanceof WorkerEntity worker
            && worker != except
            && worker.work.contains("site")) {
          BlockPos p = BlockPos.fromLong(worker.work.getLong("site"));
          if (worker.role().equals("miner") && worker.work.contains("mineClaim")) {
            var face = BlockPos.fromLong(worker.work.getLong("mineClaim"));
            if (at.getX()==face.getX() && at.getZ()==face.getZ()
                && at.getY()>=face.getY()-1 && at.getY()<=face.getY()+3) return true;
          }
          if (Math.abs(at.getX() - p.getX()) <= 3
              && Math.abs(at.getZ() - p.getZ()) <= 3
              && at.getY() >= p.getY() - 12
              && at.getY() <= p.getY() + 4) return true;
        }
      }
    return false;
  }

  public static BlockPos surface(ServerWorld w, BlockPos target) {
    for (int dy = 5; dy >= -5; dy--) {
      BlockPos p = target.add(0, dy, 0);
      if (!w.isChunkLoaded(p)) continue;
      var a = w.getBlockState(p);
      var ground = w.getBlockState(p.down());
      if ((a.isAir() || a.isReplaceable())
          && w.getBlockState(p.up()).isAir()
          && ground.isSolidBlock(w, p.down())
          && ground.getFluidState().isEmpty()
          && w.getBlockEntity(p.down()) == null) return p;
    }
    return null;
  }

  public static BlockPos site(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if (worker.work.contains("site")) return BlockPos.fromLong(worker.work.getLong("site"));
    int search = worker.work.getInt("search");
    BlockPos center = SettlementRuntime.pos(town);
    for (int i = 0; i < 8; i++) {
      int n = search + i;
      double angle = n * Math.PI / 8;
      BlockPos p =
          surface(
              w,
              center.add(
                  (int) Math.round(Math.cos(angle) * (24 + n / 16 * 8)),
                  0,
                  (int) Math.round(Math.sin(angle) * (24 + n / 16 * 8))));
      if (p != null && !blocked(w, p, worker)) {
        worker.work.putLong("site", p.asLong());
        return p;
      }
    }
    worker.work.putInt("search", search + 8);
    throw new IllegalArgumentException("No safe loaded workplace found");
  }

  public static ItemStack tool(WorkerEntity w, Class<? extends Item> type, BlockState state) {
    ItemStack best = ItemStack.EMPTY;
    for (int i = 0; i < w.pack().size(); i++) {
      var s = w.pack().getStack(i);
      if (!FactionCustody.reserved(w.pack(), i)
          && type.isInstance(s.getItem())
          && (!s.isDamageable() || s.getDamage() < s.getMaxDamage())
          && NativeInventories.ordinary(s)
          && (!state.isToolRequired() || s.isSuitableFor(state))
          && (best.isEmpty()
              || s.getMiningSpeedMultiplier(state) > best.getMiningSpeedMultiplier(state)))
        best = s;
    }
    return best;
  }

  public static boolean harvest(ServerWorld w, WorkerEntity worker, BlockPos p, ItemStack tool) {
    var state = w.getBlockState(p);
    if (state.isAir()) return true;
    if (blocked(w, p, worker) || w.getBlockEntity(p) != null || !state.getFluidState().isEmpty())
      throw new IllegalArgumentException("Protected or wet work face");
    if (state.isToolRequired() && !tool.isSuitableFor(state))
      throw new IllegalArgumentException("A stronger mining tool is needed");
    var drops = Block.getDroppedStacks(state, w, p, null, worker, tool);
    if (!NativeInventories.fits(worker.pack(), drops))
      throw new IllegalArgumentException("Carried pack is full");
    if (!w.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL))
      throw new IllegalArgumentException("Block resisted harvesting; inventory preserved");
    NativeInventories.add(worker.pack(), drops);
    if (tool.isDamageable()) tool.damage(1, worker, net.minecraft.entity.EquipmentSlot.MAINHAND);
    worker.swingHand(Hand.MAIN_HAND);
    return true;
  }

  public static List<BlockPos> stores(JsonObject town, WorkerEntity worker) {
    List<BlockPos> positions = new ArrayList<>();
    if (worker.work.contains("store"))
      positions.add(BlockPos.fromLong(worker.work.getLong("store")));
    if (town.has("stores"))
      for (JsonElement e : town.getAsJsonArray("stores"))
        positions.add(BlockPos.fromLong(e.getAsLong()));
    return positions.stream().distinct().filter(at->!(worker.getWorld() instanceof ServerWorld world)||!HouseholdPantries.isPantry(world,at)).toList();
  }

  private static Map<Item, Integer> keep(WorkerEntity worker) {
    Map<Item, Integer> out = new LinkedHashMap<>();
    String role = worker.role();
    if (role.equals("farmer")) {
      String crop = worker.work.getString("crop");
      out.put(WorkerFarming.seed(crop), 24);
      out.put(Items.WATER_BUCKET, 1);
    }
    if (role.equals("explorer")) {
      out.put(Items.TORCH, 16);
      out.put(Items.BREAD, 9);
      out.put(Items.COMPASS, 1);
      out.put(Items.WRITABLE_BOOK, 1);
      out.put(Items.PAPER, 1);
      out.put(Items.INK_SAC, 1);
    }
    if (role.equals("road_builder")) {
      out.put(Items.COBBLESTONE, 64);
      out.put(Items.OAK_LOG, 32);
      out.put(Items.STONE_BRICKS, 64);
    }
    if (role.equals("pioneer"))
      RouteRules.KIT.forEach((id, n) -> out.put(WorkerRoutes.item(id), n));
    if (role.equals("miner")) {
      out.put(Items.TORCH, 24);
      if (worker.work.contains("excavate") && !worker.work.getBoolean("braced"))
        out.put(Items.OAK_PLANKS, 1);
    }
    if (role.equals("rancher")) {
      out.put(Items.WHEAT, 24);
      out.put(Items.CARROT, 24);
      out.put(Items.WHEAT_SEEDS, 24);
    }
    if (role.equals("arborist"))
      for (String wood : VillageBlocks.STUMPS.keySet())
        out.put(
            Registries.ITEM.get(
                Identifier.ofVanilla(
                    wood.equals("mangrove") ? "mangrove_propagule" : wood + "_sapling")),
            8);
    if (role.equals("ranger")) out.put(Items.ARROW, 32);
    return out;
  }

  private static boolean usefulTool(WorkerEntity worker, ItemStack item) {
    return switch (worker.role()) {
      case "explorer" -> item.getItem() instanceof ShovelItem;
      case "road_builder" ->
          item.getItem() instanceof ShovelItem || item.getItem() instanceof PickaxeItem;
      case "pioneer" ->
          item.getItem() instanceof MiningToolItem || item.getItem() instanceof HoeItem;
      case "farmer" -> item.getItem() instanceof HoeItem;
      case "miner" -> item.getItem() instanceof PickaxeItem || item.getItem() instanceof ShovelItem;
      case "lumberjack" -> item.getItem() instanceof AxeItem;
      case "town_guard", "raider", "caravan_guard" -> item.getItem() instanceof SwordItem;
      case "ranger" -> item.isOf(Items.BOW);
      default -> false;
    };
  }

  static boolean logistics(ServerWorld w, JsonObject town, WorkerEntity worker) {
    var wanted = keep(worker);
    for (BlockPos p : stores(town, worker)) {
      Inventory chest = NativeInventories.at(w, p);
      if (chest == null) continue;
      for (int slot = 0; slot < worker.pack().size(); slot++) {
        ItemStack item = worker.pack().getStack(slot);
        if (item.isEmpty()) continue;
        int extra =
            NativeInventories.count(worker.pack(), item.getItem())
                - wanted.getOrDefault(item.getItem(), 0);
        if (usefulTool(worker, item)) continue;
        if (extra > 0
            && NativeInventories.fits(
                chest, List.of(item.copyWithCount(Math.min(extra, item.getCount()))))) {
          if (!go(worker, p)) return true;
          NativeInventories.move(worker.pack(), chest, slot, Math.min(extra, item.getCount()));
          status(worker, "Sharing surplus with the settlement");
          return true;
        }
      }
      for (int slot = 0; slot < chest.size(); slot++) {
        ItemStack item = chest.getStack(slot);
        if (!NativeInventories.ordinary(item)
            || worker.role().equals("explorer") && item.isOf(Items.WRITABLE_BOOK)
                && !ExplorerReport.unassigned(item)) continue;
        int needed =
            wanted.getOrDefault(item.getItem(), 0)
                - NativeInventories.count(worker.pack(), item.getItem());
        if (usefulTool(worker, item)) {
          boolean have = false;
          for (int i = 0; i < worker.pack().size(); i++)
            if (worker.pack().getStack(i).getItem().getClass() == item.getItem().getClass()
                && (!worker.role().equals("miner") || WorkerMining.equipped(worker.pack().getStack(i),item))
                && NativeInventories.ordinary(worker.pack().getStack(i))) have = true;
          if (!have) needed = 1;
        }
        if (needed > 0
            && NativeInventories.fits(
                worker.pack(), List.of(item.copyWithCount(Math.min(needed, item.getCount()))))) {
          if (!go(worker, p)) return true;
          NativeInventories.move(chest, worker.pack(), slot, Math.min(needed, item.getCount()));
          status(worker, "Collecting real work supplies");
          return true;
        }
      }
    }
    return false;
  }

  private static void restock(ServerWorld w, WorkerEntity worker) {
    long day = w.getTimeOfDay() / 24000;
    if (worker.work.getLong("restockDay") >= day
        || worker.getOffers().isEmpty()
        || !worker.work.contains("station")) return;
    BlockPos station = BlockPos.fromLong(worker.work.getLong("station"));
    if (!w.isChunkLoaded(station)
        || !Registries.BLOCK
            .getId(w.getBlockState(station).getBlock())
            .toString()
            .equals(worker.work.getString("stationType"))) return;
    for (var trade : worker.getOffers()) trade.resetUses();
    worker.work.putLong("restockDay", day);
  }

  public static void inspect(ServerPlayerEntity p, WorkerEntity worker) {
    p.sendMessage(
        Text.literal(worker.getName().getString() + "\n" + worker.work.getString("status")), false);
    for (int i = 0; i < worker.pack().size(); i++)
      if (!worker.pack().getStack(i).isEmpty())
        p.sendMessage(
            Text.literal(
                worker.pack().getStack(i).getCount()
                    + " "
                    + worker.pack().getStack(i).getName().getString()),
            false);
    p.sendMessage(
        Text.literal(
            "Sneak with a held item to give supplies. Link storage or reassign roles through"
                + " /livingvillages workers."),
        false);
  }

  private WorkerEngine() {}
}
