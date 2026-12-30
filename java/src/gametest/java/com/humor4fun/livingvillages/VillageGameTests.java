package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.test.*;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;

public class VillageGameTests implements FabricGameTest {
  private static String cottageBuilderDescription(
      net.minecraft.server.world.ServerWorld world, com.google.gson.JsonObject town) {
    String id = town.get("builder").getAsString();
    if (id.isEmpty()) return "unassigned";
    try {
      var entity = world.getEntity(java.util.UUID.fromString(id));
      return entity == null ? "missing " + id : entity.getBlockPos().toString();
    } catch (IllegalArgumentException invalid) {
      return "invalid UUID " + id;
    }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "services")
  public void nativeServiceCapacityInputsAndEquipmentWaitWithoutCharges(TestContext context) {
    var w = context.getWorld();
    var a = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var b = a.east(4);
    for (int x = -1; x <= 5; x++)
      for (int z = -1; z <= 1; z++) {
        w.setBlockState(a.add(x, -1, z), Blocks.STONE.getDefaultState());
        w.setBlockState(a.add(x, 0, z), Blocks.AIR.getDefaultState());
        w.setBlockState(a.add(x, 1, z), Blocks.AIR.getDefaultState());
      }
    w.setBlockState(a, Blocks.BARREL.getDefaultState());
    w.setBlockState(b, Blocks.BARREL.getDefaultState());
    var source = NativeInventories.at(w, a);
    var output = NativeInventories.at(w, b);
    source.setStack(0, new ItemStack(Items.COAL, 4));
    for (int n = 0; n < output.size(); n++) output.setStack(n, new ItemStack(Items.DIAMOND, 64));
    var staff = VillageEntities.WORKER.create(w);
    staff.refreshPositionAndAngles(a.getX() + 2.5, a.getY(), a.getZ() + .5, 0, 0);
    w.spawnEntity(staff);
    var order = new com.google.gson.JsonObject();
    order.addProperty("service", "native_delivery");
    order.addProperty("staff", staff.getUuidAsString());
    order.addProperty("source", a.asLong());
    order.addProperty("destination", b.asLong());
    order.addProperty("slot", 0);
    try {
      assertServiceWait(context, w, order, "full");
      context.assertEquals(source.getStack(0).getCount(), 4, "Full output preserves native input");
      output.clear();
      source.clear();
      assertServiceWait(context, w, order, "Missing input");
      source.setStack(0, new ItemStack(Items.COAL, 4));
      w.setBlockState(b, Blocks.STONE.getDefaultState());
      assertServiceWait(context, w, order, "equipment");
      context.assertEquals(source.getStack(0).getCount(), 4, "Broken equipment takes no supplies");
      order.addProperty("destination", new BlockPos(12000000, 64, 12000000).asLong());
      assertServiceWait(context, w, order, "unloaded");
      context.assertEquals(source.getStack(0).getCount(), 4, "Unloaded output takes no supplies");
    } finally {
      staff.discard();
    }
    context.complete();
  }

  private static void assertServiceWait(
      TestContext context,
      net.minecraft.server.world.ServerWorld w,
      com.google.gson.JsonObject o,
      String reason) {
    try {
      ServiceEngine.prepare(w, o);
      throw new AssertionError("Expected service shortage: " + reason);
    } catch (IllegalArgumentException ex) {
      context.assertTrue(
          ex.getMessage().contains(reason), "Actionable native shortage: " + ex.getMessage());
    }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "services")
  public void serviceHandoffPreservesNativeEnchantedCustomEquipmentAndNeverReplays(
      TestContext context) {
    var w = context.getWorld();
    var source = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var destination = source.east(4);
    for (int x = -1; x <= 5; x++)
      for (int z = -1; z <= 1; z++) {
        w.setBlockState(source.add(x, -1, z), Blocks.STONE.getDefaultState());
        w.setBlockState(source.add(x, 0, z), Blocks.AIR.getDefaultState());
        w.setBlockState(source.add(x, 1, z), Blocks.AIR.getDefaultState());
      }
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(destination, Blocks.BARREL.getDefaultState());
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(47);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Family tool"));
    var custom = new net.minecraft.nbt.NbtCompound();
    custom.putString("addon:custom", "keep");
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
        net.minecraft.component.type.NbtComponent.of(custom));
    item.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        3);
    var expected = item.copy();
    NativeInventories.at(w, source).setStack(0, item);
    var staff = VillageEntities.WORKER.create(w);
    staff.refreshPositionAndAngles(source.getX() + 2.5, source.getY(), source.getZ() + .5, 0, 0);
    staff.role("storekeeper");
    staff.work.putLong("store", source.asLong());
    w.spawnEntity(staff);
    var town = new com.google.gson.JsonObject();
    town.addProperty("id", java.util.UUID.randomUUID().toString());
    var residents = new com.google.gson.JsonArray();
    var resident = new com.google.gson.JsonObject();
    resident.addProperty("uuid", staff.getUuidAsString());
    // The staffed resident remains usable at the last position of a full roster.
    for (int n = 0; n < 127; n++) {
      var saved = new com.google.gson.JsonObject();
      saved.addProperty("uuid", UUID.randomUUID().toString());
      saved.addProperty("bed", n);
      residents.add(saved);
    }
    resident.addProperty("bed", 127);
    residents.add(resident);
    town.add("residents", residents);
    var stores = new com.google.gson.JsonArray();
    stores.add(destination.asLong());
    town.add("stores", stores);
    var state = SettlementState.get(w);
    state.towns.add(town);
    String[] targetId = {null};
    try {
      var ref =
          new java.util.concurrent.atomic.AtomicReference<>(
              ServiceEngine.enqueue(w, town, staff, 0));
      targetId[0] = ref.get().get("id").getAsString();
      for (int n = 0; n < 3; n++)
        ServiceOrders.step(
            ref.get(),
            () -> ServiceEngine.ready(w, ref.get()),
            o -> ServiceEngine.prepare(w, o),
            next -> {
              ServiceEngine.save(w, next);
              ref.set(next);
            });
      NativeFixtureSupport.state(w, targetId[0], "completed");
      context.assertEquals(
          ServiceEngine.orders(w, town).stream().filter(o -> o.get("id").equals(ref.get().get("id"))).findFirst().orElseThrow().get("state").getAsString(),
          "completed",
          "Checked service custody completed");
      context.assertTrue(
          NativeInventories.at(w, source).isEmpty(), "Input has one owner after handoff");
      context.assertTrue(
          ItemStack.areEqual(expected, NativeInventories.at(w, destination).getStack(0)),
          "Names, wear, enchantments and custom data survive actual native inventories");
      // Preserve original LEGACY order-JSON interruption coverage against real native
      // stores and the settlement NBT decoder. This models order restart, not a
      // claim that independent chunk/property saves form an atomic database.
      for (String stop : new String[] {"prepared", "completed"}) {
        for (boolean after : new boolean[] {false, true}) {
          NativeInventories.at(w, source).setStack(0, expected.copy());
          NativeInventories.at(w, destination).clear();
          var initial = ref.get().deepCopy();
          initial.addProperty("state", "working");
          initial.addProperty("progress", 2);
          ServiceEngine.save(w, initial);
          ref.set(initial);
          var fired = new java.util.concurrent.atomic.AtomicBoolean();
          try {
            ServiceOrders.step(
                ref.get(),
                () -> ServiceEngine.ready(w, ref.get()),
                o ->
                    new ServiceOrders.Plan(
                        0,
                        () ->
                            ServiceEngine.handoff(
                                NativeInventories.at(w, source),
                                NativeInventories.at(w, destination),
                                0,
                                0)),
                next -> {
                  boolean fail =
                      next.get("state").getAsString().equals(stop)
                          && fired.compareAndSet(false, true);
                  if (fail && !after) throw new IllegalStateException("Injected order restart");
                  ServiceEngine.save(w, next);
                  ref.set(next);
                  if (fail) throw new IllegalStateException("Injected order restart");
                });
          } catch (IllegalStateException ex) {
            context.assertEquals(
                ex.getMessage(), "Injected order restart", "Expected interruption");
          }
          context.assertTrue(fired.get(), "The selected native journal boundary was interrupted");
          var decoded =
              SettlementState.read(
                  state.writeNbt(new net.minecraft.nbt.NbtCompound(), w.getRegistryManager()),
                  w.getRegistryManager());
          String id = initial.get("id").getAsString();
          ref.set(
              decoded.serviceOrders.asList().stream()
                  .map(com.google.gson.JsonElement::getAsJsonObject)
                  .filter(o -> o.get("id").getAsString().equals(id))
                  .findFirst()
                  .orElseThrow());
          for (int n = 0; n < 8; n++)
            ServiceOrders.step(
                ref.get(),
                () -> ServiceEngine.ready(w, ref.get()),
                o ->
                    new ServiceOrders.Plan(
                        0,
                        () ->
                            ServiceEngine.handoff(
                                NativeInventories.at(w, source),
                                NativeInventories.at(w, destination),
                                0,
                                0)),
                next -> {
                  ServiceEngine.save(w, next);
                  ref.set(next);
                });
          var input = NativeInventories.at(w, source).getStack(0);
          var output = NativeInventories.at(w, destination).getStack(0);
          context.assertEquals(
              (input.isEmpty() ? 0 : 1) + (output.isEmpty() ? 0 : 1),
              1,
              "Exactly one native owner after " + stop + "/" + after);
          context.assertTrue(
              ItemStack.areEqual(expected, input.isEmpty() ? output : input),
              "Every native component survives interrupted intent/completion and repeated"
                  + " recovery");
        }
      }
      var interrupted = ref.get().deepCopy();
      interrupted.addProperty("state", "prepared");
      ref.set(interrupted);
      for (int n = 0; n < 8; n++)
        ServiceOrders.step(
            ref.get(),
            () -> {
              throw new AssertionError(
                  "Prepared recovery must not execute staff or inventory adapters");
            },
            o -> {
              throw new AssertionError("No replay");
            },
            ref::set);
      context.assertEquals(
          ref.get().get("state").getAsString(), "paused", "Uncertain native handoff pauses");
      context.assertTrue(
          ItemStack.areEqual(expected, NativeInventories.at(w, destination).getStack(0)),
          "Recovery never rebuilds or duplicates equipment");
    } catch (RuntimeException | Error failure) {
      NativeFixtureSupport.failure(failure, w, targetId[0], staff, source, destination);
      throw failure;
    } finally {
      state
          .serviceOrders
          .asList()
          .removeIf(o -> o.getAsJsonObject().get("village").equals(town.get("id")));
      state.towns.remove(town);
      staff.discard();
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "services")
  public void serviceFixtureRepeatsWithUnrelatedTerminalAndPendingNativeHistory(TestContext context) {
    var w = context.getWorld();
    var fixtures = new ArrayList<NativeFixtureSupport.Delivery>();
    try {
      for (int run = 0; run < 2; run++) {
        // The second run starts with the first run's terminal projections/physical outputs.
        var at = context.getAbsolutePos(new BlockPos(1, 2, 1)).up(18 * run);
        var terminal = new NativeFixtureSupport.Delivery(w, at, 3);
        fixtures.add(terminal);
        terminal.start();
        NativeFixtureSupport.state(w, terminal.id, "completed");
        var terminalRecord = ServiceCustody.journal(w).get(terminal.id);
        context.assertTrue(terminalRecord != null && NativeCustody.terminal(terminalRecord),
            "Retained terminal WAL history was produced by actual native custody");
        // Keep several blocked peers competing for the global budget throughout target progress.
        // Stack lanes vertically inside the original horizontal fixture footprint.
        var peers = new ArrayList<NativeFixtureSupport.Delivery>();
        for (int peer = 1; peer <= 3; peer++) {
          var pending = new NativeFixtureSupport.Delivery(w, at.up(3 * peer), 7);
          fixtures.add(pending);
          peers.add(pending);
          pending.start();
          var blocked = NativeInventories.at(w, pending.destination);
          for (int slot = 0; slot < blocked.size(); slot++)
            blocked.setStack(slot, new ItemStack(Items.STONE, 64));
        }
        var target = new NativeFixtureSupport.Delivery(w, at.up(12), 5);
        fixtures.add(target);
        target.start();
        context.assertTrue(ServiceCustody.journal(w).get(terminal.id) != null
                && peers.stream().allMatch(p -> ServiceCustody.journal(w).get(p.id) != null),
            "Target starts behind retained unrelated terminal and pending WAL");
        NativeFixtureSupport.state(w, target.id, "completed");
        context.assertTrue(NativeInventories.at(w, target.source).isEmpty(),
            "Target extraction has one owner with unrelated history");
        context.assertTrue(ItemStack.areEqual(target.expected,
                NativeInventories.at(w, target.destination).getStack(0)),
            "Repeat target delivers exact native quantity/components to its original destination");
        context.assertTrue(ItemStack.areEqual(terminal.expected,
                NativeInventories.at(w, terminal.destination).getStack(0)),
            "Unrelated terminal native output is never replayed or changed");
        for (var pending : peers) {
          var blocked = NativeInventories.at(w, pending.destination);
          var pendingRecord = ServiceCustody.journal(w).get(pending.id);
          context.assertTrue(pendingRecord != null && !NativeCustody.terminal(pendingRecord)
                  && NativeInventories.at(w, pending.source).isEmpty(),
              "Blocked unrelated payload remains recoverable in checked custody");
          for (int slot = 0; slot < blocked.size(); slot++)
            context.assertTrue(blocked.getStack(slot).isOf(Items.STONE)
                    && blocked.getStack(slot).getCount() == 64,
                "Target progress cannot overwrite unrelated full output");
        }
        // New public supplies cannot authorize a second debit by the completed identity.
        var fresh = new ItemStack(Items.EMERALD, 6);
        NativeInventories.at(w, target.source).setStack(0, fresh.copy());
        try {
          ServiceEngine.prepare(w, NativeFixtureSupport.order(w, target.id));
          throw new AssertionError("Completed target identity must never prepare another debit");
        } catch (IllegalArgumentException expected) {
          context.assertTrue(expected.getMessage().contains("retired order cannot debit"),
              "Stale target rejected by checked issuance authority: " + expected.getMessage());
        }
        for (var pending : peers) {
          var cancel = NativeFixtureSupport.order(w, pending.id).deepCopy();
          cancel.addProperty("cancelRequested", true);
          ServiceEngine.save(w, cancel);
          NativeFixtureSupport.state(w, pending.id, "cancelled");
          context.assertTrue(ItemStack.areEqual(pending.expected,
                  NativeInventories.at(w, pending.source).getStack(0)),
              "Unrelated pending native cargo returns exactly once through production cancellation");
        }
        context.assertTrue(ItemStack.areEqual(fresh, NativeInventories.at(w, target.source).getStack(0))
                && ItemStack.areEqual(target.expected,
                    NativeInventories.at(w, target.destination).getStack(0)),
            "Further global reconciliation cannot replay a completed target");
      }
    } catch (RuntimeException | Error failure) {
      for (var fixture : fixtures) fixture.diagnose(failure);
      throw failure; // Preserve recoverable participants/history on failure.
    }
    for (var fixture : fixtures) fixture.cleanupTerminal();
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "services")
  public void serviceShortagesAndReassignmentPreserveNativeSource(TestContext context) {
    var w = context.getWorld();
    var at = context.getAbsolutePos(new BlockPos(2, 2, 2));
    w.setBlockState(at, Blocks.BARREL.getDefaultState());
    NativeInventories.at(w, at).setStack(0, new ItemStack(Items.DIAMOND, 4));
    var staff = VillageEntities.WORKER.create(w);
    staff.role("storekeeper");
    staff.work.putLong("store", at.asLong());
    w.spawnEntity(staff);
    var town = new com.google.gson.JsonObject();
    town.addProperty("id", UUID.randomUUID().toString());
    var residents = new com.google.gson.JsonArray();
    var r = new com.google.gson.JsonObject();
    r.addProperty("uuid", staff.getUuidAsString());
    r.addProperty("bed", at.asLong());
    residents.add(r);
    town.add("residents", residents);
    var stores = new com.google.gson.JsonArray();
    stores.add(at.east(4).asLong());
    town.add("stores", stores);
    var state = SettlementState.get(w);
    state.towns.add(town);
    try {
      var ref =
          new java.util.concurrent.atomic.AtomicReference<>(
              ServiceEngine.enqueue(w, town, staff, 0));
      staff.role("farmer");
      ServiceOrders.step(
          ref.get(),
          () -> ServiceEngine.ready(w, ref.get()),
          o -> ServiceEngine.prepare(w, o),
          ref::set);
      context.assertEquals(ref.get().get("state").getAsString(), "waiting", "Reassignment waits");
      context.assertTrue(
          ref.get().get("reason").getAsString().contains("profession"),
          "Actionable reassignment reason");
      staff.role("storekeeper");
      staff.setHealth(0);
      ServiceOrders.step(
          ref.get(),
          () -> ServiceEngine.ready(w, ref.get()),
          o -> ServiceEngine.prepare(w, o),
          ref::set);
      context.assertTrue(
          ref.get().get("reason").getAsString().contains("dead"),
          "Dead staff cannot consume supplies");
      residents.remove(r);
      ServiceOrders.step(
          ref.get(),
          () -> ServiceEngine.ready(w, ref.get()),
          o -> ServiceEngine.prepare(w, o),
          ref::set);
      context.assertTrue(
          ref.get().get("reason").getAsString().contains("absent"), "Absent staff waits");
      context.assertEquals(
          NativeInventories.at(w, at).getStack(0).getCount(), 4, "No charge across staff changes");
    } finally {
      state
          .serviceOrders
          .asList()
          .removeIf(o -> o.getAsJsonObject().get("village").equals(town.get("id")));
      state.towns.remove(town);
      staff.discard();
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 200, batchId = "population")
  public void twoSettlementsRetain128NativeResidentsAndReservedHomes(TestContext context) {
    var w = context.getWorld();
    var dispatcher = w.getServer().getCommandManager().getDispatcher();
    for (int number : new int[] {65, 128}) {
      var parsed =
          dispatcher.parse(
              "livingvillages serviceorder " + number + " 1", w.getServer().getCommandSource());
      context.assertTrue(
          !parsed.getReader().canRead() && parsed.getExceptions().isEmpty(),
          "Native service command accepts resident " + number);
    }
    var overflow =
        dispatcher.parse("livingvillages serviceorder 129 1", w.getServer().getCommandSource());
    context.assertTrue(overflow.getReader().canRead(), "Resident 129 exceeds the town capacity");
    var origin = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var towns = new com.google.gson.JsonArray();
    var actors = new ArrayList<WorkerEntity>();
    for (int townIndex = 0; townIndex < 2; townIndex++) {
      var town = new com.google.gson.JsonObject();
      town.addProperty("id", UUID.randomUUID().toString());
      town.addProperty("x", origin.getX());
      town.addProperty("y", origin.getY());
      town.addProperty("z", origin.getZ());
      town.add("residents", new com.google.gson.JsonArray());
      town.add("completed", new com.google.gson.JsonArray());
      var building = new com.google.gson.JsonObject();
      building.addProperty("x", origin.getX());
      building.addProperty("y", origin.getY());
      building.addProperty("z", origin.getZ() + townIndex * 20);
      var beds = new com.google.gson.JsonArray();
      building.add("beds", beds);
      town.getAsJsonArray("completed").add(building);
      SettlementPopulation.recruit(w, town, 0);
      context.assertEquals(
          town.getAsJsonArray("residents").size(), 0, "Missing beds prevent arrival");
      for (int n = 0; n < 128; n++) {
        var bed = new com.google.gson.JsonObject();
        bed.addProperty("x", n % 16);
        bed.addProperty("y", 0);
        bed.addProperty("z", n / 16 * 2);
        beds.add(bed);
        var at = origin.add(n % 16, 0, townIndex * 20 + n / 16 * 2);
        // The native chunk is explicitly loaded for this headless fixture.
        w.getChunk(at);
        w.getChunk(at.south());
        var foot =
            Blocks.RED_BED
                .getDefaultState()
                .with(BedBlock.FACING, Direction.SOUTH)
                .with(BedBlock.PART, net.minecraft.block.enums.BedPart.FOOT);
        w.setBlockState(at.down(), Blocks.STONE.getDefaultState());
        w.setBlockState(at.south().down(), Blocks.STONE.getDefaultState());
        w.setBlockState(at, foot, 2);
        if (n == 0) {
          w.setBlockState(at.south(), Blocks.AIR.getDefaultState(), 2);
          SettlementPopulation.recruit(w, town, 0);
          context.assertEquals(
              town.getAsJsonArray("residents").size(), 0, "Broken bed head prevents admission");
          w.setBlockState(
              at.south(),
              foot.with(BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD)
                  .with(BedBlock.FACING, Direction.NORTH),
              2);
          SettlementPopulation.recruit(w, town, 0);
          context.assertEquals(
              town.getAsJsonArray("residents").size(),
              0,
              "Mismatched bed facing prevents admission");
        }
        // Breaking or misorienting a head can make vanilla remove its foot.
        // Restore the whole pair without intermediate neighbor reconciliation.
        int pairFlags = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
        w.setBlockState(at, foot, pairFlags);
        w.setBlockState(
            at.south(),
            foot.with(BedBlock.PART, net.minecraft.block.enums.BedPart.HEAD),
            pairFlags);
        context.assertTrue(
            w.getBlockState(at).equals(foot), "Fixture restores the complete bed pair");
      }
      town.addProperty("populationLimit", 16);
      for (int n = 0; n < 17; n++) SettlementPopulation.recruit(w, town, n * 400L);
      context.assertEquals(
          town.getAsJsonArray("residents").size(),
          16,
          "Selected lower target stops recruitment with spare beds");
      town.remove("populationLimit");
      for (int n = 16; n < 128; n++) SettlementPopulation.recruit(w, town, n * 400L);
      context.assertEquals(
          town.getAsJsonArray("residents").size(), 128, "Each town admits 128 independently");
      for (var r : town.getAsJsonArray("residents")) {
        var actor =
            (WorkerEntity)
                w.getEntity(UUID.fromString(r.getAsJsonObject().get("uuid").getAsString()));
        context.assertTrue(actor != null, "Resident exists in the native server");
        actors.add(actor);
      }
      towns.add(town);
    }
    var first = towns.get(0).getAsJsonObject();
    var unloaded = first.getAsJsonArray("residents").get(0).deepCopy();
    actors.getFirst().remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
    SettlementPopulation.recruit(w, first, 128 * 400L);
    context.assertEquals(
        first.getAsJsonArray("residents").get(0),
        unloaded,
        "Unloaded resident keeps its reserved bed");
    first.addProperty("populationLimit", 16);
    SettlementPopulation.recruit(w, first, 129 * 400L);
    context.assertEquals(
        first.getAsJsonArray("residents").size(), 128, "Lowering target never culls");
    var saved = new SettlementState();
    saved.towns = towns;
    var nbt = saved.writeNbt(new net.minecraft.nbt.NbtCompound(), w.getRegistryManager());
    var loaded = SettlementState.read(nbt, w.getRegistryManager());
    context.assertEquals(
        loaded.towns, towns, "Native save reload preserves every identity and bed");
    context.assertEquals(
        SettlementPopulation.target(loaded.towns.get(0).getAsJsonObject()),
        16,
        "Explicit lower target survives reload");
    for (var actor : actors) if (!actor.isRemoved()) actor.discard();
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void newSettlementCanChooseGrandLandmarkWithoutBuildingsOrResidents(TestContext context) {
    var town = new com.google.gson.JsonObject();
    town.add("completed", new com.google.gson.JsonArray());
    town.add("residents", new com.google.gson.JsonArray());
    town.add("credit", new com.google.gson.JsonObject());
    town.getAsJsonObject("credit").addProperty("minecraft:oak_log", 17);
    town.addProperty("project", NativeCatalog.find("cottage", null).get("file").getAsString());
    // This was a highest-tier layout. An empty settlement must be allowed to commission it.
    SettlementRuntime.choose(context.getWorld(), town, "mega_empire", "mega_empire_grand");
    context.assertEquals(
        SettlementRuntime.project(town).get("variant").getAsString(),
        "mega_empire_grand",
        "A grand landmark must not require prior additions or housed residents");
    context.assertEquals(
        SettlementRuntime.credit(town, "minecraft:oak_log"),
        17,
        "Selecting a landmark keeps existing village material credit");
    var selected = town.get("project").getAsString();
    var job = new com.google.gson.JsonObject();
    job.addProperty("phase", "building");
    town.add("job", job);
    boolean blocked = false;
    try {
      SettlementRuntime.choose(context.getWorld(), town, "cottage", null);
    } catch (IllegalArgumentException expected) {
      blocked = true;
    }
    context.assertTrue(blocked, "An active construction journal must still block replacement");
    context.assertEquals(
        town.get("project").getAsString(), selected, "Active project stays selected");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void paverNativePlacementAndBreakOnEverySupportFace(TestContext context) {
    var world = context.getWorld();
    var player = context.createMockPlayer(GameMode.SURVIVAL);
    var target = context.getAbsolutePos(new BlockPos(3, 3, 3));
    player.refreshPositionAndAngles(target.getX() + 4, target.getY(), target.getZ() + 4, 0, 0);
    for (var face : Direction.values()) {
      var support = target.offset(face.getOpposite());
      world.setBlockState(target, Blocks.AIR.getDefaultState());
      world.setBlockState(support, Blocks.STONE.getDefaultState());
      var stack = new ItemStack(VillageBlocks.LIGHT_PAVER, 2);
      player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, stack);
      var hit =
          new net.minecraft.util.hit.BlockHitResult(
              Vec3d.ofCenter(support).add(Vec3d.of(face.getVector()).multiply(.5)),
              face,
              support,
              false);
      var result =
          stack.useOnBlock(new ItemUsageContext(player, net.minecraft.util.Hand.MAIN_HAND, hit));
      context.assertTrue(result.isAccepted(), "Native item placement accepts " + face);
      var placed = world.getBlockState(target);
      context.assertTrue(
          placed.isOf(VillageBlocks.LIGHT_PAVER), "Paver placed outside support " + face);
      context.assertEquals(placed.get(LightPaverBlock.FACING), face, "Inset follows support face");
      context.assertEquals(stack.getCount(), 1, "Native survival placement consumes one item");
      context.assertEquals(placed.getLuminance(), 15, "Every orientation emits level 15");
      context.assertTrue(placed.isFullCube(world, target), "Every orientation remains full height");
      world.breakBlock(target, true, player);
      var drops =
          world.getEntitiesByClass(
              net.minecraft.entity.ItemEntity.class,
              new Box(target).expand(1),
              e -> e.getStack().isOf(VillageBlocks.LIGHT_PAVER.asItem()));
      context.assertEquals(
          drops.stream().mapToInt(e -> e.getStack().getCount()).sum(),
          1,
          "Ordinary breaking drops exactly one paver " + face);
      drops.forEach(net.minecraft.entity.Entity::discard);
      world.setBlockState(support, Blocks.AIR.getDefaultState());
    }
    world.setBlockState(target.down(), Blocks.STONE.getDefaultState());
    world.setBlockState(target, Blocks.OBSIDIAN.getDefaultState());
    var blockedStack = new ItemStack(VillageBlocks.LIGHT_PAVER, 2);
    player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, blockedStack);
    var blockedHit =
        new net.minecraft.util.hit.BlockHitResult(
            Vec3d.ofCenter(target.down()).add(0, .5, 0), Direction.UP, target.down(), false);
    var blockedResult =
        blockedStack.useOnBlock(
            new ItemUsageContext(player, net.minecraft.util.Hand.MAIN_HAND, blockedHit));
    context.assertFalse(blockedResult.isAccepted(), "Occupied placement is rejected");
    context.assertEquals(blockedStack.getCount(), 2, "Failed placement consumes no paver");
    context.assertTrue(
        world.getBlockState(target).isOf(Blocks.OBSIDIAN), "Foreign block preserved");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void paverSneakUseSelectsTheClickedFaceAndPreservesItems(TestContext context) {
    var world = context.getWorld();
    var player = context.createMockPlayer(GameMode.SURVIVAL);
    var target = context.getAbsolutePos(new BlockPos(3, 3, 3));
    world.setBlockState(target, VillageBlocks.LIGHT_PAVER.getDefaultState());
    player.setSneaking(true);
    player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, ItemStack.EMPTY);
    for (var face : Direction.values()) {
      var hit =
          new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(target), face, target, false);
      world.getBlockState(target).onUse(world, player, hit);
      context.assertEquals(
          world.getBlockState(target).get(LightPaverBlock.FACING),
          face,
          "Empty-hand sneak-use selects " + face);
      context.assertTrue(player.getMainHandStack().isEmpty(), "Reorientation creates no item");
    }
    var before = world.getBlockState(target);
    player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.STICK, 3));
    before.onUse(
        world,
        player,
        new net.minecraft.util.hit.BlockHitResult(
            Vec3d.ofCenter(target), Direction.DOWN, target, false));
    context.assertEquals(world.getBlockState(target), before, "Held items do not reorient pavers");
    context.assertEquals(player.getMainHandStack().getCount(), 3, "Held items remain intact");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void paverEmitsNativeLight(TestContext context) {
    var at = new BlockPos(1, 2, 1);
    context.setBlockState(at, VillageBlocks.LIGHT_PAVER);
    context.assertEquals(
        context.getWorld().getBlockState(context.getAbsolutePos(at)).getLuminance(),
        15,
        "Paver must emit level 15");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void stumpDropsPlanksWithoutDroppingALogOrStump(TestContext context) {
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var state = VillageBlocks.STUMPS.get("oak").getDefaultState();
    context.getWorld().setBlockState(at, state);
    var drops =
        Block.getDroppedStacks(
            state,
            context.getWorld(),
            at,
            null,
            context.createMockPlayer(GameMode.SURVIVAL),
            new ItemStack(Items.DIAMOND_AXE));
    context.assertEquals(drops.size(), 1, "One native drop stack");
    context.assertTrue(
        drops.getFirst().isOf(Items.OAK_PLANKS) && drops.getFirst().getCount() == 2,
        "Stump drops exactly two planks");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeCraftingProducesSixteenPavers(TestContext context) {
    List<ItemStack> items = new ArrayList<>();
    for (int i = 0; i < 9; i++) items.add(ItemStack.EMPTY);
    for (int i : new int[] {1, 3, 5, 7}) items.set(i, new ItemStack(Items.STONE_BRICKS));
    items.set(4, new ItemStack(Items.GLOWSTONE));
    var input = CraftingRecipeInput.create(3, 3, items);
    var recipe =
        context
            .getWorld()
            .getRecipeManager()
            .getFirstMatch(RecipeType.CRAFTING, input, context.getWorld());
    context.assertTrue(recipe.isPresent(), "Paver recipe must load in the real server");
    var result = recipe.orElseThrow().value().craft(input, context.getWorld().getRegistryManager());
    context.assertTrue(
        result.isOf(VillageBlocks.LIGHT_PAVER.asItem()) && result.getCount() == 16,
        "Native result must be sixteen pavers");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void placedLogsStayProtectedFromTreeFelling(TestContext context) {
    var w=context.getWorld();
    // The failed stopped-world snapshot had a real pending mega-space footprint over
    // the old site. It does not establish the historical predicate/tick. Own a remote
    // complete survey envelope; never remove shared construction or placement records.
    var remote=context.getAbsolutePos(new BlockPos(3,2,3)).add(2097152,0,2097152);
    var center=new ChunkPos(remote);
    var absolute=new BlockPos(center.getStartX()+8,remote.getY(),center.getStartZ()+8);
    int minY=Math.max(w.getBottomY(),absolute.getY()-12),maxY=Math.min(w.getTopY()-1,absolute.getY()+13);
    var low=new BlockPos(absolute.getX()-12,minY,absolute.getZ()-12);
    var high=new BlockPos(absolute.getX()+12,maxY,absolute.getZ()+12);
    var tickets=new java.util.LinkedHashMap<ChunkPos,Boolean>();
    for(int x=new ChunkPos(low).x;x<=new ChunkPos(high).x;x++)
      for(int z=new ChunkPos(low).z;z<=new ChunkPos(high).z;z++){
        var pos=new ChunkPos(x,z);tickets.put(pos,w.getForcedChunks().contains(pos.toLong()));
      }
    var saved=SettlementState.get(w);var originalBits=saved.placedLogs.deepCopy();
    try {
      tickets.forEach((pos,prior)->{if(!prior)w.setChunkForced(pos.x,pos.z,true);w.getChunk(pos.getStartPos());});
      for(var at:BlockPos.iterate(low,high)) {
        context.assertTrue(w.isChunkLoaded(at),"Entire native tree survey envelope must be loaded: "+at);
        context.assertTrue(!TreeFelling.owned(w,at)&&!SettlementRuntime.protectedAt(w,at),
            "Dedicated tree envelope is unplaced and outside completed/pending protection: "+at);
      }
      for(var at:BlockPos.iterate(low,high))w.setBlockState(at,Blocks.AIR.getDefaultState());
      w.setBlockState(absolute.down(),Blocks.DIRT.getDefaultState());
      w.setBlockState(absolute,Blocks.OAK_LOG.getDefaultState());w.setBlockState(absolute.up(),Blocks.OAK_LOG.getDefaultState());
      var canopy=Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT,false);
      w.setBlockState(absolute.up(2),canopy);
      for(Direction direction:Direction.Type.HORIZONTAL)w.setBlockState(absolute.up(2).offset(direction),canopy);
      context.assertTrue(w.getBlockState(absolute.down()).isOf(Blocks.DIRT)
          &&w.getBlockState(absolute).isOf(Blocks.OAK_LOG)&&w.getBlockState(absolute.up()).isOf(Blocks.OAK_LOG),"Real rooted two-log tree remains intact");
      int leaves=0;for(var at:BlockPos.iterate(low,high))
        if(w.getBlockState(at).isOf(Blocks.OAK_LEAVES)&&!w.getBlockState(at).get(LeavesBlock.PERSISTENT))leaves++;
      context.assertEquals(leaves,5,"Exactly five real nonpersistent canopy leaves");
      context.assertFalse(saved.placedLogs.contains(new com.google.gson.JsonPrimitive(absolute.asLong())),"Natural root has no saved placed bit");
      context.assertFalse(SettlementRuntime.protectedAt(w,absolute),"Natural root has no construction protection");
      context.assertTrue(TreeFelling.natural(w,absolute),"Natural log with canopy is a candidate");
      TreeFelling.placed(w,absolute,context.createMockPlayer(GameMode.SURVIVAL),Blocks.OAK_LOG.getDefaultState());
      context.assertFalse(TreeFelling.natural(w,absolute),"Player-placed log is preserved");
      context.assertTrue(saved.placedLogs.contains(new com.google.gson.JsonPrimitive(absolute.asLong())),"Actual placement records this exact native position");
      for(var bit:originalBits)context.assertTrue(saved.placedLogs.contains(bit),"Unrelated original placement bits remain saved");
    }catch(RuntimeException|Error failure){
      String diagnostic="Tree fixture BEFORE ticket cleanup: root="+absolute+" soil="+w.getBlockState(absolute.down())
          +" rootState="+w.getBlockState(absolute)+" upper="+w.getBlockState(absolute.up())
          +" canopy="+w.getBlockState(absolute.up(2))+" owned="+TreeFelling.owned(w,absolute)
          +" protected="+SettlementRuntime.protectedAt(w,absolute)+" savedBits="+saved.placedLogs
          +" loaded="+tickets.keySet().stream().map(pos->pos+"="+w.isChunkLoaded(pos.getStartPos())).toList();
      LivingVillages.LOGGER.error(diagnostic,failure);
      try {
        var file=w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("tree-fixture-diagnostic.txt");
        java.nio.file.Files.writeString(file,diagnostic);
      }catch(Exception diagnosticFailure){failure.addSuppressed(diagnosticFailure);}
      throw failure;
    }finally{tickets.forEach((pos,prior)->{if(!prior)w.setChunkForced(pos.x,pos.z,false);});}
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void gravePreservesNativeItemsAndCannotDropItself(TestContext context) throws Exception {
    var w = context.getWorld();
    w.getGameRules().get(net.minecraft.world.GameRules.KEEP_INVENTORY).set(false, w.getServer());
    var player = context.createMockCreativeServerPlayerInWorld();
    var at = context.getAbsolutePos(new BlockPos(3, 3, 3));
    player.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    player.getInventory().clear();
    var precious = new ItemStack(Items.DIAMOND_SWORD);
    precious.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Family sword"));
    player.getInventory().setStack(0, precious.copy());
    player.getInventory().setStack(40, new ItemStack(Items.SHIELD));
    context.assertTrue(
        GraveService.capture(player), "Death capture must reserve the native inventory");
    context.assertTrue(
        player.getInventory().isEmpty(), "Original inventory clears after durable custody");
    GraveBlockEntity grave = null;
    for (int x = -4; x <= 4; x++)
      for (int y = 0; y <= 3; y++)
        for (int z = -4; z <= 4; z++) {
          var e = w.getBlockEntity(at.add(x, y, z));
          if (e instanceof GraveBlockEntity g && g.owner.equals(player.getName().getString()))
            grave = g;
        }
    context.assertTrue(grave != null && grave.ready, "Ready gravestone must exist");
    var visible = grave.toInitialChunkDataNbt(w.getRegistryManager());
    context.assertEquals(
        visible.getString("owner"),
        player.getName().getString(),
        "Owner is sent on chunk load before interaction");
    context.assertEquals(
        visible.getKeys().size(),
        1,
        "Label synchronization must not expose inventory or capture journals");
    context.assertTrue(grave.toUpdatePacket() != null, "New grave sends a visible-label update");
    context.assertTrue(
        ItemStack.areEqual(precious, grave.getStack(0)),
        "Names and native components survive capture");
    context.assertTrue(grave.getStack(40).isOf(Items.SHIELD), "Offhand survives capture");
    context.assertEquals(
        grave.getAvailableSlots(Direction.DOWN).length, 0, "Hoppers cannot access grave contents");
    context.assertFalse(
        grave.canExtract(0, grave.getStack(0), Direction.DOWN),
        "Grave items require breaking the stone");
    context.assertTrue(
        Block.getDroppedStacks(
                VillageBlocks.GRAVE.getDefaultState(),
                w,
                grave.getPos(),
                grave,
                player,
                new ItemStack(Items.NETHERITE_PICKAXE))
            .isEmpty(),
        "The stone itself is never collectible");
    context.assertTrue(
        GraveService.record(w, ((GraveOwner) player).livingVillages$deathToken()) != null,
        "Checked native WAL retains ownership even after the marker projection exists");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void graveLabelsSurviveLegacyLoadExplosionAndAdjacentRecovery(TestContext context) {
    // Keep retired tokens and native drops from the first invocation during the second.
    for (int run = 0; run < 2; run++) graveLabelsInvocation(context, run);
    context.complete();
  }

  private static void graveLabelsInvocation(TestContext context, int run) {
    var w = context.getWorld();
    var first = context.getAbsolutePos(new BlockPos(2, 3, 2)).up(8 * run);
    var second = first.east();
    w.setBlockState(first, VillageBlocks.GRAVE.getDefaultState());
    w.setBlockState(second, VillageBlocks.GRAVE.getDefaultState());
    var a = (GraveBlockEntity) w.getBlockEntity(first);
    var b = (GraveBlockEntity) w.getBlockEntity(second);
    a.owner = "§a12345678901234567890";
    a.token = "label-legacy-" + UUID.randomUUID();
    String token = a.token;
    a.ready = true;
    var original = new ItemStack(Items.DIAMOND, 7);
    original.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("label-custody-test"));
    a.setStack(0, original.copy());
    try {
      // Existing owner/items NBT needs no new label key or helper entity migration.
      var disk = a.createNbt(w.getRegistryManager());
      a.readNbt(disk, w.getRegistryManager());
      b.owner = "Second";
      b.ready = true;
      b.setStack(0, new ItemStack(Items.EMERALD, 3));
      context.assertEquals(GraveLabel.lines(a.owner)[1], "9012345…", "Legacy name is bounded");
      context.assertEquals(
          b.toInitialChunkDataNbt(w.getRegistryManager()).getString("owner"),
          "Second",
          "Adjacent graves synchronize their own identities");
      context.assertTrue(
          ItemStack.areEqual(a.getStack(0), original), "Native components survive reload");
      w.createExplosion(
          null,
          first.getX() + .5,
          first.getY() + .5,
          first.getZ() + .5,
          2f,
          net.minecraft.world.World.ExplosionSourceType.TNT);
      context.assertTrue(
          w.getBlockEntity(first) == a && w.getBlockEntity(second) == b,
          "Explosion preserves both blocks and attached labels");
      context.assertTrue(
          ItemStack.areEqual(a.getStack(0), original), "Explosion preserves native custody");
      w.setBlockState(first.down(), Blocks.STONE.getDefaultState());
      w.setBlockState(first.up(), Blocks.AIR.getDefaultState());
      context.assertTrue(GraveService.release(w, a), "Safe native release succeeds");
      context.assertTrue(
          w.getBlockEntity(first) == null, "Recovery removes block and renderer together");
      context.assertTrue(
          w.getBlockEntity(second) == b && b.owner.equals("Second"),
          "Adjacent label survives first recovery");
      w.breakBlock(first, true);
      int released =
          w
              .getEntitiesByClass(
                  net.minecraft.entity.ItemEntity.class,
                  new Box(first).expand(3),
                  e -> ItemStack.areItemsAndComponentsEqual(e.getStack(), original))
              .stream()
              .mapToInt(e -> e.getStack().getCount())
              .sum();
      context.assertEquals(released, 7, "Native recovery releases exactly one inventory");
      context.assertTrue(
          w.getEntitiesByClass(
                  net.minecraft.entity.ItemEntity.class,
                  new Box(first).expand(3),
                  e -> e.getStack().isOf(VillageBlocks.GRAVE.asItem()))
              .isEmpty(),
          "No collectible stone drops");
      // Reload the exact stale legacy marker after retirement: it must not become a new source.
      w.setBlockState(first, VillageBlocks.GRAVE.getDefaultState());
      var stale = (GraveBlockEntity) w.getBlockEntity(first);
      stale.readNbt(disk, w.getRegistryManager());
      context.assertEquals(stale.token, token, "Replay uses the exact retired legacy identity");
      context.assertTrue(GraveService.release(w, stale), "Retired legacy marker is safely removed");
      context.assertTrue(w.getBlockEntity(first) == null, "Retired marker cannot be re-adopted");
      int afterReplay = w.getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
          new Box(first).expand(3),
          e -> ItemStack.areItemsAndComponentsEqual(e.getStack(), original)).stream()
          .mapToInt(e -> e.getStack().getCount()).sum();
      context.assertEquals(afterReplay, 7, "Retired identity never replays the original seven diamonds");
      context.assertTrue(GraveService.record(w, token) == null,
          "Retired identity stays absent from active grave authority");
      w.setBlockState(second.down(), Blocks.STONE.getDefaultState());
      w.setBlockState(second.up(), Blocks.AIR.getDefaultState());
      context.assertTrue(GraveService.release(w, b), "Second safe recovery succeeds");
      context.assertTrue(w.getBlockEntity(second) == null, "Recovery removes the second renderer");
    } catch (java.io.IOException | RuntimeException | Error failure) {
      NativeFixtureSupport.graveFailure(failure, w, token, first, second);
      throw new AssertionError("Legacy grave invocation " + run + " token=" + token, failure);
    }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "quarry-storage-fuel-fixture", tickLimit = 400)
  public void quarryChargesFuelOnlyWhenOutputFits(TestContext context) {
    var w = context.getWorld();
    // A neighboring construction fixture can legitimately protect the default
    // template location. Give this drill its own fully ticking physical site.
    var root = new net.minecraft.util.math.ChunkPos(
        context.getAbsolutePos(new BlockPos(1, 3, 1)).west(640000));
    var prior = java.util.Map.of(root, w.getForcedChunks().contains(root.toLong()));
    var acquired = new java.util.LinkedHashSet<net.minecraft.util.math.ChunkPos>();
    try {
      NativeTestChunkBootstrap.acquireRoots(w, prior, acquired);
      NativeTestChunkBootstrap.settleSupport(context, prior.keySet());
    } catch (RuntimeException | Error failure) {
      for (var chunk : acquired) w.setChunkForced(chunk.x, chunk.z, false);
      throw failure;
    }
    var corner = root.getStartPos().withY(context.getAbsolutePos(new BlockPos(1, 3, 1)).getY()).add(2, 0, 2);
    boolean[] finished = {false};
    context.runAtEveryTick(() -> {
      if (finished[0]) return;
      try {
        context.assertTrue(context.getTick() < 160, "Owned quarry fixture entity-ticking readiness timed out");
        if (!w.shouldTickEntity(root.getStartPos()) || !w.getChunkManager().isTickingFutureReady(root.toLong())) return;
        context.assertTrue(!SettlementRuntime.protectedAt(w, corner.add(1, -1, 1)),
            "Isolated quarry work face has no unrelated settlement protection");
        for (int x = 0; x < 5; x++)
          for (int z = 0; z < 5; z++)
            if (x == 0 || x == 4 || z == 0 || z == 4)
              w.setBlockState(corner.add(x, 0, z), VillageBlocks.FRAME.getDefaultState());
        w.setBlockState(corner, VillageBlocks.QUARRY.getDefaultState());
        var chestPos = corner.west();
        w.setBlockState(chestPos, Blocks.CHEST.getDefaultState());
        var output = NativeInventories.at(w, chestPos);
        var machine = (MachineBlockEntity) w.getBlockEntity(corner);
        var fixtureIdentity=QuarryCustody.identity(machine);
        machine.setStack(0, new ItemStack(Items.CHARCOAL));
        var target = corner.add(1, -1, 1);
        w.setBlockState(target, Blocks.DIAMOND_ORE.getDefaultState());
        for(int tick=0;tick<8;tick++) machine.cycle(w);
        context.assertTrue(w.getBlockState(target).isAir(), "Proper drill mines the ore after two seconds including lift; actual status=" + machine.status);
        context.assertEquals(
            NativeInventories.count(output, Items.DIAMOND), 1, "Correct native ore drop is preserved");
        context.assertEquals(machine.energy, 1400, "Charcoal powers eight blocks, with one used");
        var next = corner.add(2, -1, 1);
        w.setBlockState(next, Blocks.STONE.getDefaultState());
        for (int slot = 0; slot < output.size(); slot++)
          output.setStack(slot, new ItemStack(Items.DIRT, 64));
        int before = machine.energy, progress = machine.cursor;
        machine.cycle(w);
        context.assertEquals(machine.energy, before, "Full storage takes no fuel");
        context.assertEquals(machine.cursor, progress, "Full storage does not advance");
        context.assertTrue(
            w.getBlockState(next).isOf(Blocks.STONE), "Full storage preserves the block");
        w.setBlockState(corner.east(), Blocks.AIR.getDefaultState());
        machine.cycle(w);
        context.assertEquals(machine.energy, before, "Broken frame takes no fuel");
        QuarryGameTests.retireFixtureController(context,corner,java.util.Set.of(fixtureIdentity));
        SettlementState.get(w).checkpoint(w);
        finished[0] = true;
        context.complete();
      } catch (RuntimeException | Error failure) {
        finished[0] = true;
        throw failure;
      } finally {
        if (finished[0]) for (var chunk : acquired) w.setChunkForced(chunk.x, chunk.z, false);
      }
    });
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packets")
  public void pumpMechanismFollowsProvedNativeOperationsInEveryOrientation(TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(5, 5, 5));
    for (var direction : Direction.values()) {
      var source = pump.offset(direction.getOpposite());
      var end = pump.offset(direction);
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(end, Blocks.BARREL.getDefaultState());
      w.setBlockState(pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, direction));
      var machine = (MachineBlockEntity) w.getBlockEntity(pump);
      // Reusing the position across orientations must not reuse a prior transient pulse.
      machine.pumpPaused = false;
      var from = NativeInventories.at(w, source);
      var to = NativeInventories.at(w, end);
      from.clear();
      to.clear();
      from.setStack(0, new ItemStack(Items.IRON_INGOT, 2));
      machine.cycle(w);
      context.assertTrue(w.getBlockState(pump).get(MachineBlock.STROKE) != 1,
          "Unproved source receipt is not an extraction stroke");
      PumpPackets.flushCompleted(w);
      context.assertEquals(w.getBlockState(pump).get(MachineBlock.STROKE), 1,
          "Proved extraction retracts collar in " + direction);
      var packet = PumpPackets.carrier(w, pump);
      packetSecond(w, packet);
      for (int i = 0; i < to.size(); i++) to.setStack(i, new ItemStack(Items.DIRT, 64));
      try {
        packetSecond(w, packet);
        throw new AssertionError("Full destination must wait");
      } catch (IllegalStateException expected) { }
      context.assertTrue(w.getBlockState(pump).get(MachineBlock.STROKE) != 2,
          "Full output never pushes");
      to.setStack(0, ItemStack.EMPTY);
      packetSecond(w, packet);
      context.assertTrue(w.getBlockState(pump).get(MachineBlock.STROKE) != 2,
          "Private admission intent never pushes");
      DurablePumpPackets.proofTests.put(w, new DurablePumpPackets.AdmissionProof() {
        public boolean proved(net.minecraft.server.world.ServerWorld world, BlockPos at, String key) {
          return false;
        }
      });
      try {
        PumpPackets.flushCompleted(w);
        context.assertTrue(w.getBlockState(pump).get(MachineBlock.STROKE) != 2,
            "Failed proof never pushes");
        context.assertTrue(to.getStack(0).isEmpty(), "Failed proof leaves arrival private");
      } finally {
        DurablePumpPackets.proofTests.remove(w);
      }
      PumpPackets.flushCompleted(w);
      context.assertEquals(w.getBlockState(pump).get(MachineBlock.STROKE), 2,
          "Checked live publication extends collar in " + direction);
      context.assertEquals(from.getStack(0).getCount(), 1, "Exactly one native debit");
      context.assertEquals(to.getStack(0).getCount(), 1, "Exactly one native admission");
      // First tick after block-entity recreation clears a saved success pose.
      var reloaded = new MachineBlockEntity(pump, w.getBlockState(pump));
      reloaded.updatePumpPose(w);
      context.assertTrue(w.getBlockState(pump).get(MachineBlock.STROKE) != 2,
          "Reload clears presentation without replay");
      w.setBlockState(pump, Blocks.AIR.getDefaultState());
      w.setBlockState(source, Blocks.AIR.getDefaultState());
      w.setBlockState(end, Blocks.AIR.getDefaultState());
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packets")
  public void nativePacketsRemoveOneAndMergeExactComponentsAfterRealTravel(TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var pipe = pump.east();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pipe, VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var from = NativeInventories.at(w, source);
    var to = NativeInventories.at(w, end);
    var item = new ItemStack(Items.GOLD_INGOT, 4);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Parcel"));
    item.set(net.minecraft.component.DataComponentTypes.MAX_STACK_SIZE, 16);
    var data = new net.minecraft.nbt.NbtCompound();
    data.putString("unrecognized-addon", "exact native payload");
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
        net.minecraft.component.type.NbtComponent.of(data));
    from.setStack(0, item.copy());
    to.setStack(7, item.copyWithCount(15));
    ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
    var packet = PumpPackets.carrier(w, pump);
    context.assertTrue(packet != null, "Native carrier exists before arrival");
    context.assertEquals(from.getStack(0).getCount(), 3, "Exactly one item was extracted");
    context.assertEquals(to.getStack(7).getCount(), 15, "Destination is not credited instantly");
    packetSecond(w, packet);
    context.assertEquals(
        packet.progress, 0, "Extraction cannot travel before durable source receipt");
    PumpPackets.flushCompleted(w);
    packetSecond(w, packet);
    context.assertTrue(
        packet.getBlockPos().equals(pipe), "Native carrier actually advances to pipe cell");
    context.assertEquals(to.getStack(7).getCount(), 15, "Item is still in transit");
    for (int n = 0; n < to.size(); n++) to.setStack(n, new ItemStack(Items.DIRT, 64));
    packetSecond(w, packet);
    try {
      packetSecond(w, packet);
      throw new AssertionError("Full output must wait");
    } catch (IllegalStateException expected) {
    }
    context.assertEquals(packet.item.getCount(), 1, "Full output retains native custody");
    to.setStack(0, ItemStack.EMPTY);
    to.setStack(7, item.copyWithCount(15));
    finishNativePacket(w, pump);
    context.assertTrue(to.getStack(0).isEmpty(), "Compatible stack precedes empty slot");
    context.assertTrue(
        ItemStack.areEqual(to.getStack(7), item.copyWithCount(16)),
        "Real maximum and opaque native components preserved");
    context.assertEquals(from.getStack(0).getCount(), 3, "No second injection during travel");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packets")
  public void nativePacketReloadAndRemovedControllerPreserveEnchantedDamagedCustody(
      TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var pipe = pump.east();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pipe, VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(51);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Family tool"));
    var data = new net.minecraft.nbt.NbtCompound();
    data.putString("unknown", "keep exactly");
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
        net.minecraft.component.type.NbtComponent.of(data));
    item.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        2);
    NativeInventories.at(w, source).setStack(0, item.copy());
    ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
    var p = PumpPackets.carrier(w, pump);
    var id = p.getUuid();
    var saved = new net.minecraft.nbt.NbtCompound();
    PumpPackets.flushCompleted(w);
    p.writeCustomDataToNbt(saved);
    p.item = ItemStack.EMPTY;
    p.readCustomDataFromNbt(saved);
    packetSecond(w, p);
    context.assertTrue(
        ItemStack.areEqual(p.item, item),
        "Native WAL, not the independently saved projection, preserves all components");
    // Unknown registry data must stop handoffs without crashing native callbacks.
    var badRecord = new net.minecraft.nbt.NbtCompound();
    badRecord.putString("version", "unsupported");
    SettlementState.get(w).pumpPackets.add(0, badRecord);
    PumpPackets.observe(w, p);
    context.assertTrue(p.status.contains("registry"), "Malformed registry shows repair status");
    var registryPlayer = context.createMockPlayer(GameMode.SURVIVAL);
    ((MachineBlock) VillageBlocks.PUMP)
        .onUse(
            w.getBlockState(pump),
            w,
            pump,
            registryPlayer,
            new net.minecraft.util.hit.BlockHitResult(
                Vec3d.ofCenter(pump), Direction.EAST, pump, false));
    context.assertTrue(
        ((MachineBlockEntity) w.getBlockEntity(pump)).pumpPaused,
        "Malformed saved registry pauses review without changing native custody");
    w.setBlockState(source, Blocks.AIR.getDefaultState());
    w.setBlockState(pump, Blocks.AIR.getDefaultState());
    context.assertTrue(
        SettlementState.get(w).pumpPackets.get(0).equals(badRecord),
        "Controller removal preserves unsupported saved metadata");
    SettlementState.get(w).pumpPackets.remove(0);
    try {
      packetSecond(w, p);
      throw new AssertionError("Missing controller must pause");
    } catch (IllegalStateException expected) {
    }
    context.assertTrue(
        ItemStack.areEqual(p.item, item),
        "Controller destruction does not scatter or erase packet");
    var stateNbt =
        SettlementState.get(w)
            .writeNbt(new net.minecraft.nbt.NbtCompound(), w.getRegistryManager());
    var reload = SettlementState.read(stateNbt, w.getRegistryManager());
    boolean savedOwner = false;
    for (var entry : reload.pumpPackets)
      if (((net.minecraft.nbt.NbtCompound) entry).getUuid("carrier").equals(id)) savedOwner = true;
    context.assertTrue(savedOwner, "Registry preserves exact native owner UUID through reload");
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.NORTH));
    var repairPlayer = context.createMockPlayer(GameMode.SURVIVAL);
    repairPlayer.setSneaking(true);
    ((MachineBlock) VillageBlocks.PUMP)
        .onUse(
            w.getBlockState(pump),
            w,
            pump,
            repairPlayer,
            new net.minecraft.util.hit.BlockHitResult(
                Vec3d.ofCenter(pump), Direction.EAST, pump, false));
    context.assertTrue(
        w.getBlockState(pump).get(MachineBlock.FACING) == Direction.EAST,
        "Replacement restores saved arrow without rerouting custody");
    w.setBlockState(
        pipe, VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.Y));
    try {
      packetSecond(w, p);
      throw new AssertionError("Misaligned route must pause");
    } catch (IllegalStateException expected) {
    }
    w.setBlockState(
        pipe, VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    var journal =
        SettlementState.get(w)
            .pumpPackets
            .getCompound(SettlementState.get(w).pumpPackets.size() - 1);
    journal.putString("intent", "arrival");
    try {
      packetSecond(w, p);
      throw new AssertionError("Conflicting intent must pause");
    } catch (IllegalStateException expected) {
    }
    context.assertTrue(
        !journal.getString("intent").isEmpty(), "Unknown prepared intent is preserved");
    context.assertTrue(
        NativeInventories.at(w, end).isEmpty(), "No duplicate delivery from old intent");
    NativeInventories.at(w, end).setStack(0, new ItemStack(Items.DIRT, 7));
    PumpPackets.review(w, pump);
    context.assertTrue(
        !journal.getString("intent").isEmpty(), "Review cannot waive conflicting intent");
    journal.putString("intent", ""); // undo only this test's synthetic corrupt intent
    finishNativePacket(w, pump);
    context.assertEquals(
        NativeInventories.at(w, end).getStack(0).getCount(),
        7,
        "Concurrent player output edit retained");
    context.assertTrue(
        ItemStack.areEqual(NativeInventories.at(w, end).getStack(1), item),
        "Retained native tool delivered exactly once");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packets")
  public void nativePacketCancellationReturnsAlongPinnedRouteAndPauses(TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var item = new ItemStack(Items.COAL, 3);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Return"));
    NativeInventories.at(w, source).setStack(0, item.copy());
    var machine = (MachineBlockEntity) w.getBlockEntity(pump);
    machine.cycle(w);
    var p = PumpPackets.carrier(w, pump);
    PumpPackets.flushCompleted(w);
    packetSecond(w, p);
    context.assertEquals(p.progress, 1, "Packet moved before cancellation");
    PumpPackets.requestReturn(w, pump);
    finishNativePacket(w, pump);
    context.assertTrue(
        ItemStack.areEqual(NativeInventories.at(w, source).getStack(0), item),
        "Returned original native item merges back exactly");
    context.assertTrue(
        NativeInventories.at(w, end).isEmpty(), "Cancellation never credits destination");
    machine.cycle(w);
    context.assertTrue(
        PumpPackets.carrier(w, pump) == null && machine.pumpPaused,
        "No immediate reinjection after return");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packet_restart")
  public void nativePacketRecoversIndependentChunkAndMissingCarrierPersistence(TestContext context)
      throws Exception {
    var w = context.getWorld();
    var origin = context.getAbsolutePos(new BlockPos(2, 3, 2));
    // Source and carrier deliberately lie on opposite sides of a chunk boundary.
    var pump = new BlockPos((origin.getX() & ~15) + 16, origin.getY(), origin.getZ());
    var source = pump.west();
    var end = pump.east(2);
    var temp = java.nio.file.Files.createTempDirectory("lv-packet-restart-");
    for (boolean debitSaved : new boolean[] {false, true}) {
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(end, Blocks.BARREL.getDefaultState());
      w.setBlockState(
          pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
      w.setBlockState(
          pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
      NativeInventories.at(w, source).clear();
      NativeInventories.at(w, end).clear();
      var expected = new ItemStack(Items.DIAMOND_PICKAXE);
      expected.setDamage(43);
      expected.set(
          net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
          net.minecraft.text.Text.literal("Restart heirloom"));
      expected.addEnchantment(
          w.getRegistryManager()
              .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
              .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
          2);
      var opaque = new net.minecraft.nbt.NbtCompound();
      opaque.putString("other-mod", "unchanged");
      expected.set(
          net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
          net.minecraft.component.type.NbtComponent.of(opaque));
      NativeInventories.at(w, source).setStack(0, expected.copy());
      var beforeSource =
          w.getBlockEntity(source).createNbtWithIdentifyingData(w.getRegistryManager());
      ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
      var carrier = PumpPackets.carrier(w, pump);
      var state = SettlementState.get(w);
      net.minecraft.nbt.NbtCompound live = null;
      for (var e : state.pumpPackets)
        if (((net.minecraft.nbt.NbtCompound) e).getLong("controller") == pump.asLong())
          live = (net.minecraft.nbt.NbtCompound) e;
      var key = DurablePumpPackets.key(live, "extract");
      var packetId = live.getUuid("packet");
      var serialized = net.minecraft.world.ChunkSerializer.serialize(w, w.getWorldChunk(source));
      context.assertTrue(
          serialized
              .getCompound("fabric:attachments")
              .getCompound(DurablePumpPackets.ATTACHMENT_ID)
              .getBoolean(key),
          "Debit receipt is inside the actual source chunk NBT, not entity/persistent state");
      var sourceNbt =
          debitSaved
              ? w.getBlockEntity(source).createNbtWithIdentifyingData(w.getRegistryManager())
              : beforeSource;
      var persistedSource = new net.minecraft.nbt.NbtCompound();
      persistedSource.put("blockEntity", sourceNbt);
      persistedSource.put("chunk", serialized);
      PacketJournal.write(temp.resolve("source.nbt"), persistedSource);
      PacketJournal.write(temp.resolve("wal.nbt"), PacketJournal.read(PacketJournal.path(w)));
      carrier.discard(); // model missing/pre-extraction entity persistence
      w.removeBlockEntity(source);
      var fresh =
          net.minecraft.block.entity.BlockEntity.createFromNbt(
              source,
              w.getBlockState(source),
              PacketJournal.read(temp.resolve("source.nbt")).getCompound("blockEntity"),
              w.getRegistryManager());
      w.addBlockEntity(fresh);
      DurablePumpPackets.receipt(w, source, key, debitSaved);
      net.minecraft.nbt.NbtCompound restored = null;
      for (var e : PacketJournal.read(temp.resolve("wal.nbt")).getList("packets", 10))
        if (((net.minecraft.nbt.NbtCompound) e).containsUuid("packet")
            && ((net.minecraft.nbt.NbtCompound) e).getUuid("packet").equals(packetId))
          restored = (net.minecraft.nbt.NbtCompound) e;
      state.pumpPackets.remove(live);
      state.pumpPackets.add(restored);
      PumpPackets.flushCompleted(w);
      if (debitSaved) {
        // Rebuild from exact WAL custody with a new projection lease, then actually travel.
        PumpPackets.flushCompleted(w);
        finishNativePacket(w, pump);
        context.assertTrue(
            ItemStack.areEqual(NativeInventories.at(w, end).getStack(0), expected),
            "Saved debit recovers exact native payload without carrier");
      } else
        context.assertTrue(
            NativeInventories.at(w, end).isEmpty(), "Unsaved debit is canceled; no replay");
      context.assertEquals(
          NativeInventories.at(w, source).getStack(0).getCount()
              + NativeInventories.at(w, end).getStack(0).getCount(),
          1,
          "Exactly one recoverable owner after fresh-object/disk reconstruction");
    }
    try (var files = java.nio.file.Files.list(temp)) {
      for (var file : files.toList()) java.nio.file.Files.delete(file);
    }
    java.nio.file.Files.delete(temp);
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packet_validation")
  public void nativePacketUiPreservesMalformedVersionedJournalBeforeMissingCarrierRecovery(
      TestContext context) throws Exception {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var expected = new ItemStack(Items.DIAMOND_PICKAXE);
    expected.setDamage(29);
    expected.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Preserve journal"));
    NativeInventories.at(w, source).setStack(0, expected.copy());
    ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
    var projection = PumpPackets.carrier(w, pump);
    PumpPackets.flushCompleted(w);
    projection.discard();
    var state = SettlementState.get(w);
    int index = -1;
    for (int n = 0; n < state.pumpPackets.size(); n++)
      if (state.pumpPackets.getCompound(n).getLong("controller") == pump.asLong()) index = n;
    var valid = state.pumpPackets.getCompound(index).copy();
    var original = java.nio.file.Files.readAllBytes(PacketJournal.path(w));
    try {
      for (String field :
          new String[] {
            "packet", "payload", "version", "empty-payload", "native-count", "progress"
          }) {
        var malformed = valid.copy();
        switch (field) {
          case "packet", "payload" -> malformed.remove(field);
          case "version" -> malformed.putInt("version", 99);
          case "empty-payload" -> malformed.put("payload", new net.minecraft.nbt.NbtCompound());
          case "native-count" ->
              malformed
                  .getCompound("payload")
                  .getList("Items", 10)
                  .getCompound(0)
                  .putInt("count", 2);
          case "progress" -> malformed.putInt("progress", -1);
        }
        malformed.putString("future-field", "keep this exact unsupported record");
        state.pumpPackets.set(index, malformed);
        // Simulate an already persisted unsupported journal, not a helper-only rejection.
        PacketJournal.write(PacketJournal.path(w), PacketJournal.snapshot(state.pumpPackets));
        var bytes = java.nio.file.Files.readAllBytes(PacketJournal.path(w));
        var before = state.pumpPackets.copy();
        context.assertTrue(
            PumpPackets.describe(w, pump).contains("preserve"),
            field + ": describe returns actionable refusal");
        context.assertTrue(
            PumpPackets.requestReturn(w, pump).contains("preserve"),
            field + ": return refuses before projection mutation");
        context.assertTrue(
            PumpPackets.review(w, pump).contains("preserve"),
            field + ": review cannot waive unsupported data");
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        player.setSneaking(true);
        ((MachineBlock) VillageBlocks.PUMP)
            .onUse(
                w.getBlockState(pump),
                w,
                pump,
                player,
                new net.minecraft.util.hit.BlockHitResult(
                    Vec3d.ofCenter(pump), Direction.EAST, pump, false));
        context.assertTrue(
            state.pumpPackets.equals(before),
            field + ": raw journal structure and carrier lease unchanged");
        context.assertTrue(
            java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(PacketJournal.path(w))),
            field + ": UI calls preserve saved journal bytes");
        try {
          PacketJournal.checkpoint(w);
          throw new AssertionError("Unsupported record checkpoint must refuse");
        } catch (IllegalStateException refused) {
        }
        context.assertTrue(
            java.util.Arrays.equals(bytes, java.nio.file.Files.readAllBytes(PacketJournal.path(w))),
            field + ": refused checkpoint preserves saved bytes");
      }
    } finally {
      state.pumpPackets.set(index, valid);
      java.nio.file.Files.write(PacketJournal.path(w), original);
    }
    finishNativePacket(w, pump);
    context.assertTrue(
        ItemStack.areEqual(NativeInventories.at(w, end).getStack(0), expected),
        "After test corruption is undone, exact native custody still travels and delivers once");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packet_admission")
  public void nativeAdmissionProofPreventsPlayerHopperEscapeAcrossIndependentRestart(
      TestContext context) throws Exception {
    var w = context.getWorld();
    var origin = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var pump = new BlockPos((origin.getX() & ~15) + 13, origin.getY(), origin.getZ());
    var source = pump.west();
    var end = pump.east(2);
    var hopperPos = end.down();
    var third = end.east();
    var temp = java.nio.file.Files.createTempDirectory("lv-private-admission-");
    var expected = new ItemStack(Items.DIAMOND_PICKAXE);
    expected.setDamage(37);
    expected.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Private proof heirloom"));
    expected.addEnchantment(
        w.getRegistryManager()
            .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
            .getOrThrow(net.minecraft.enchantment.Enchantments.UNBREAKING),
        2);
    var opaque = new net.minecraft.nbt.NbtCompound();
    opaque.putString("foreign-components", "retain exactly");
    expected.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_DATA,
        net.minecraft.component.type.NbtComponent.of(opaque));
    try {
      for (String failure :
          new String[] {
            "before-write", "after-write-readback", "unconfirmed-proof", "stale-proof"
          }) {
        w.setBlockState(source, Blocks.BARREL.getDefaultState());
        w.setBlockState(end, Blocks.BARREL.getDefaultState());
        w.setBlockState(third, Blocks.BARREL.getDefaultState());
        w.setBlockState(hopperPos, Blocks.HOPPER.getDefaultState());
        w.setBlockState(
            pump.east(),
            VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
        w.setBlockState(
            pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
        var from = NativeInventories.at(w, source);
        var output = NativeInventories.at(w, end);
        var external = NativeInventories.at(w, third);
        from.clear();
        output.clear();
        external.clear();
        from.setStack(0, expected.copy());
        output.setStack(7, new ItemStack(Items.DIRT, 16));
        var hopper = (net.minecraft.block.entity.HopperBlockEntity) w.getBlockEntity(hopperPos);
        hopper.clear();
        var player = context.createMockPlayer(GameMode.SURVIVAL);
        ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
        PumpPackets.flushCompleted(w);
        var packet = PumpPackets.carrier(w, pump);
        packetSecond(w, packet);
        packetSecond(w, packet);
        packetSecond(w, packet);
        // This is the real production step boundary used at tick10, BEFORE the tick20 flush.
        context.assertTrue(
            output.getStack(0).isEmpty(), "Step never publishes an unproved native item");
        var state = SettlementState.get(w);
        net.minecraft.nbt.NbtCompound journal = null;
        for (var e : state.pumpPackets)
          if (((net.minecraft.nbt.NbtCompound) e).getLong("controller") == pump.asLong())
            journal = (net.minecraft.nbt.NbtCompound) e;
        final var savedJournal = journal;
        final var admissionKey = DurablePumpPackets.key(journal, "arrival");
        Runnable consumers =
            () -> {
              player.getInventory().insertStack(output.removeStack(0, 1));
              context.assertEquals(
                  packetCount(player.getInventory(), expected),
                  0,
                  "Player cannot extract provisional cargo");
              net.minecraft.block.entity.HopperBlockEntity.extract(w, hopper);
              for (int n = 0; n < hopper.size(); n++)
                if (!hopper.getStack(n).isEmpty()) {
                  var left =
                      net.minecraft.block.entity.HopperBlockEntity.transfer(
                          hopper, external, hopper.removeStack(n), null);
                  context.assertTrue(
                      left.isEmpty(), "Ordinary unrelated hopper cargo remains movable");
                }
              context.assertEquals(
                  packetCount(external, expected),
                  0,
                  "Cross-chunk hopper recipient cannot receive provisional cargo");
              context.assertTrue(
                  external.getStack(0).isOf(Items.DIRT), "Unrelated public slots remain usable");
              try {
                PacketJournal.write(temp.resolve("third.nbt"), packetInventoryNbt(external, w));
                PacketJournal.write(
                    temp.resolve("player.nbt"), packetInventoryNbt(player.getInventory(), w));
              } catch (java.io.IOException ex) {
                throw new RuntimeException(ex);
              }
            };
        consumers.run();
        DurablePumpPackets.proofTests.put(
            w,
            new DurablePumpPackets.AdmissionProof() {
              public void beforeSave(net.minecraft.server.world.ServerWorld world) {
                consumers.run();
                if (failure.equals("before-write"))
                  throw new IllegalStateException("Injected pre-write failure");
              }

              public void afterSave(net.minecraft.server.world.ServerWorld world) {
                consumers.run();
                if (failure.equals("after-write-readback") || failure.equals("stale-proof"))
                  throw new IllegalStateException("Injected saved-image/readback failure");
              }

              public boolean proved(
                  net.minecraft.server.world.ServerWorld world, BlockPos at, String key) {
                if (key.equals(admissionKey)) {
                  consumers.run();
                  return false;
                }
                return DurablePumpPackets.savedReceipt(world, at, key);
              }
            });
        try {
          PumpPackets.flushCompleted(w);
        } catch (IllegalStateException injected) {
          context.assertTrue(
              failure.equals("before-write")
                  || failure.equals("after-write-readback")
                  || failure.equals("stale-proof"),
              "Only injected IO failure expected");
        } finally {
          DurablePumpPackets.proofTests.remove(w);
        }
        if (failure.equals("stale-proof")) {
          DurablePumpPackets.proofTests.put(
              w,
              new DurablePumpPackets.AdmissionProof() {
                public void save(net.minecraft.server.world.ServerWorld world) {
                  consumers.run();
                } // swallowed write: old proof remains
              });
          try {
            PumpPackets.flushCompleted(w);
          } finally {
            DurablePumpPackets.proofTests.remove(w);
          }
          context.assertTrue(
              output.getStack(0).isEmpty(),
              "Old durable receipt nonce cannot prove a new private image");
        }
        context.assertTrue(
            output.getStack(0).isEmpty(), "Every proof failure leaves live cargo private");
        context.assertTrue(
            ItemStack.areEqual(DurablePumpPackets.payload(w, journal), expected),
            "Exact native WAL survives failed proof");
        context.assertTrue(
            journal.getString("phase").equals("arrival"),
            "Unproved arrival is never blindly re-armed");
        context.assertEquals(
            packetCountNbt(PacketJournal.read(temp.resolve("third.nbt")), w, expected),
            0,
            "Saved third recipient owns no escaped item");
        context.assertEquals(
            packetCountNbt(PacketJournal.read(temp.resolve("player.nbt")), w, expected),
            0,
            "Saved player owns no escaped item");
        // Independently persist source/output/WAL and rebuild fresh native inventories/records.
        // For one case retain the saved credited after-image; for the other two an ordinary save
        // overwrites the unconfirmed image with the still-empty live output/no receipt.
        if (!failure.equals("after-write-readback") && !failure.equals("stale-proof")) {
          w.getWorldChunk(end).setNeedsSaving(true);
          w.getChunkManager().save(true);
        }
        var collector = new net.minecraft.nbt.scanner.NbtCollector();
        w.getChunkManager()
            .getChunkIoWorker()
            .scanChunk(new net.minecraft.util.math.ChunkPos(end), collector)
            .join();
        PacketJournal.write(
            temp.resolve("output-chunk.nbt"), (net.minecraft.nbt.NbtCompound) collector.getRoot());
        PacketJournal.write(
            temp.resolve("source.nbt"),
            w.getBlockEntity(source).createNbtWithIdentifyingData(w.getRegistryManager()));
        PacketJournal.write(temp.resolve("wal.nbt"), PacketJournal.read(PacketJournal.path(w)));
        packet.discard();
        var diskChunk = PacketJournal.read(temp.resolve("output-chunk.nbt"));
        net.minecraft.nbt.NbtCompound diskOutput = null;
        for (var e : diskChunk.getList("block_entities", 10)) {
          var n = (net.minecraft.nbt.NbtCompound) e;
          if (n.getInt("x") == end.getX()
              && n.getInt("y") == end.getY()
              && n.getInt("z") == end.getZ()) diskOutput = n;
        }
        restorePacketStore(w, source, PacketJournal.read(temp.resolve("source.nbt")));
        restorePacketStore(w, end, diskOutput);
        DurablePumpPackets.receipt(w, end, admissionKey, false);
        PacketAdmissionProjection.deserialize(
            (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) w.getWorldChunk(end),
            diskChunk);
        net.minecraft.nbt.NbtCompound freshRecord = null;
        for (var e : PacketJournal.read(temp.resolve("wal.nbt")).getList("packets", 10)) {
          var n = (net.minecraft.nbt.NbtCompound) e;
          if (n.containsUuid("packet")
              && n.getUuid("packet").equals(savedJournal.getUuid("packet"))) freshRecord = n;
        }
        state.pumpPackets.remove(savedJournal);
        state.pumpPackets.add(freshRecord);
        finishNativePacket(w, pump);
        var restoredOutput = NativeInventories.at(w, end);
        context.assertTrue(
            ItemStack.areEqual(restoredOutput.getStack(0), expected),
            "Restart exposes exactly one proven native item");
        net.minecraft.block.entity.HopperBlockEntity.extract(w, hopper);
        context.assertTrue(
            ItemStack.areEqual(hopper.getStack(0), expected),
            "Normal hopper collection works after checked proof");
        player.getInventory().insertStack(hopper.removeStack(0, 1));
        context.assertEquals(
            packetCount(player.getInventory(), expected),
            1,
            "Normal player collection works after proof");
        PacketJournal.write(
            temp.resolve("player.nbt"), packetInventoryNbt(player.getInventory(), w));
        for (int restart = 0; restart < 2; restart++) {
          PacketJournal.write(
              temp.resolve("output-live.nbt"),
              w.getBlockEntity(end).createNbtWithIdentifyingData(w.getRegistryManager()));
          restorePacketStore(w, source, PacketJournal.read(temp.resolve("source.nbt")));
          restorePacketStore(w, end, PacketJournal.read(temp.resolve("output-live.nbt")));
          restoredOutput = NativeInventories.at(w, end);
          for (var e : PacketJournal.read(PacketJournal.path(w)).getList("packets", 10))
            context.assertTrue(
                !((net.minecraft.nbt.NbtCompound) e).containsUuid("packet")
                    || !((net.minecraft.nbt.NbtCompound) e)
                        .getUuid("packet")
                        .equals(savedJournal.getUuid("packet")),
                "Independent durable WAL has retired the proven admission");
          var journalBeforeIdle = java.nio.file.Files.readAllBytes(PacketJournal.path(w));
          var idleMachine = (MachineBlockEntity) w.getBlockEntity(pump);
          expectEmptyOrFullInjectionRefusal(context, () -> idleMachine.cycle(w));
          context.assertTrue(
              java.util.Arrays.equals(
                  journalBeforeIdle, java.nio.file.Files.readAllBytes(PacketJournal.path(w))),
              "Empty-source repeat prepares no new WAL intent or native debit");
          PumpPackets.flushCompleted(w);
          context.assertTrue(
              NativeInventories.at(w, source).isEmpty(),
              "No additional source debit after restart/repeat");
          context.assertEquals(
              packetCount(restoredOutput, expected)
                  + packetCount(external, expected)
                  + packetCountNbt(PacketJournal.read(temp.resolve("player.nbt")), w, expected),
              1,
              "Exactly one item across independently saved source/output/third/player after"
                  + " repeated recovery");
          context.assertTrue(
              PumpPackets.carrier(w, pump) == null,
              "No WAL replay after consumer saved proven item");
        }
      }
    } finally {
      DurablePumpPackets.proofTests.remove(w);
      try (var files = java.nio.file.Files.list(temp)) {
        for (var f : files.toList()) java.nio.file.Files.delete(f);
      }
      java.nio.file.Files.delete(temp);
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packet_admission")
  public void nativeLegacyRetainedTransitUpgradesToPrivateProofWithoutSecondDebit(
      TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var expected = new ItemStack(Items.DIAMOND_PICKAXE);
    expected.setDamage(19);
    expected.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Legacy retained custody"));
    NativeInventories.at(w, source).setStack(0, expected.copy());
    ((MachineBlockEntity) w.getBlockEntity(pump)).cycle(w);
    PumpPackets.flushCompleted(w);
    var packet = PumpPackets.carrier(w, pump);
    packetSecond(w, packet);
    packetSecond(w, packet);
    var state = SettlementState.get(w);
    int index = -1;
    for (int n = 0; n < state.pumpPackets.size(); n++)
      if (state.pumpPackets.getCompound(n).getLong("controller") == pump.asLong()) index = n;
    var old = new net.minecraft.nbt.NbtCompound();
    old.putInt("version", 1);
    old.putLong("controller", pump.asLong());
    old.putLong("location", end.asLong());
    old.putUuid("carrier", packet.getUuid());
    old.putString("direction", "east");
    old.putString("intent", "");
    old.putString("status", "Retained old native transit");
    old.putString("legacy-addon", "preserve raw field");
    state.pumpPackets.set(index, old);
    PacketJournal.checkpoint(w);
    packet.journalVersion = 1;
    packet.phase = "transit";
    var raw = old.copy();
    packetSecond(w, packet);
    context.assertTrue(
        NativeInventories.at(w, end).isEmpty(),
        "Legacy arrival cannot bypass private proof staging");
    context.assertTrue(
        state.pumpPackets.getCompound(index).getCompound("legacyRecord").equals(raw),
        "Upgrade retains the complete legacy journal");
    context.assertTrue(
        ItemStack.areEqual(packet.item, expected), "Exact retained native payload remains private");
    finishNativePacket(w, pump);
    context.assertTrue(
        ItemStack.areEqual(NativeInventories.at(w, end).getStack(0), expected),
        "Legacy item publishes once after checked proof");
    context.assertTrue(
        NativeInventories.at(w, source).isEmpty(),
        "Legacy upgrade never performs another source debit");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "packet_admission_idle")
  public void nativeEmptyOrFullInjectionRefusesWithoutPreparingNativeCustody(TestContext context)
      throws Exception {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var end = pump.east(2);
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(end, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pump.east(), VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var machine = (MachineBlockEntity) w.getBlockEntity(pump);
    var from = NativeInventories.at(w, source);
    var to = NativeInventories.at(w, end);
    PacketJournal.load(w);
    var before = java.nio.file.Files.readAllBytes(PacketJournal.path(w));
    expectEmptyOrFullInjectionRefusal(context, () -> machine.cycle(w));
    context.assertTrue(
        java.util.Arrays.equals(before, java.nio.file.Files.readAllBytes(PacketJournal.path(w))),
        "Empty source creates no journal intent");
    var item = new ItemStack(Items.DIAMOND_PICKAXE);
    item.setDamage(23);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Idle source custody"));
    from.setStack(0, item.copy());
    for (int n = 0; n < to.size(); n++) to.setStack(n, new ItemStack(Items.DIRT, 64));
    expectEmptyOrFullInjectionRefusal(context, () -> machine.cycle(w));
    context.assertTrue(
        ItemStack.areEqual(from.getStack(0), item),
        "Full output never debits or strips native source item");
    context.assertTrue(
        java.util.Arrays.equals(before, java.nio.file.Files.readAllBytes(PacketJournal.path(w))),
        "Full output creates no journal intent");
    context.assertTrue(
        PumpPackets.carrier(w, pump) == null,
        "No private projection is invented for idle injection");
    to.setStack(0, ItemStack.EMPTY);
    machine.cycle(w);
    context.assertTrue(
        from.isEmpty() && to.getStack(0).isEmpty(),
        "Freed capacity resumes one private item, never instant public credit");
    finishNativePacket(w, pump);
    context.assertTrue(
        ItemStack.areEqual(to.getStack(0), item),
        "Resumed item completes real proved travel with metadata intact");
    context.complete();
  }

  private static void expectEmptyOrFullInjectionRefusal(TestContext context, Runnable cycle) {
    try {
      cycle.run();
    } catch (IllegalStateException expected) {
      context.assertTrue(
          "Source empty or output full".equals(expected.getMessage()),
          "Only the exact native empty/full refusal is expected; other failures must fail the"
              + " test");
      return;
    }
    throw new AssertionError("Expected native empty/full injection refusal");
  }

  private static int packetCount(net.minecraft.inventory.Inventory inventory, ItemStack expected) {
    int count = 0;
    for (int i = 0; i < inventory.size(); i++)
      if (ItemStack.areItemsAndComponentsEqual(inventory.getStack(i), expected))
        count += inventory.getStack(i).getCount();
    return count;
  }

  private static net.minecraft.nbt.NbtCompound packetInventoryNbt(
      net.minecraft.inventory.Inventory inventory, net.minecraft.server.world.ServerWorld w) {
    var items =
        net.minecraft.util.collection.DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);
    for (int i = 0; i < inventory.size(); i++) items.set(i, inventory.getStack(i).copy());
    var nbt = new net.minecraft.nbt.NbtCompound();
    net.minecraft.inventory.Inventories.writeNbt(nbt, items, w.getRegistryManager());
    return nbt;
  }

  private static int packetCountNbt(
      net.minecraft.nbt.NbtCompound nbt,
      net.minecraft.server.world.ServerWorld w,
      ItemStack expected) {
    var items = net.minecraft.util.collection.DefaultedList.ofSize(64, ItemStack.EMPTY);
    net.minecraft.inventory.Inventories.readNbt(nbt, items, w.getRegistryManager());
    int count = 0;
    for (var item : items)
      if (ItemStack.areItemsAndComponentsEqual(item, expected)) count += item.getCount();
    return count;
  }

  private static void restorePacketStore(
      net.minecraft.server.world.ServerWorld w, BlockPos pos, net.minecraft.nbt.NbtCompound nbt) {
    w.removeBlockEntity(pos);
    w.addBlockEntity(
        net.minecraft.block.entity.BlockEntity.createFromNbt(
            pos, w.getBlockState(pos), nbt, w.getRegistryManager()));
  }

  private static void packetSecond(net.minecraft.server.world.ServerWorld w, PumpPacketEntity p) {
    for(int tick=0;tick<20;tick++) {
      int before=p.progress;
      PumpPackets.step(w,p);
      // Do not cross a cell/intent boundary: safety cases inspect it explicitly.
      if(p.progress!=before || !p.phase.equals("transit")) return;
    }
  }

  private static void finishNativePacket(
      net.minecraft.server.world.ServerWorld w, BlockPos controller) {
    for (int n = 0; n < 270; n++) {
      var p = PumpPackets.carrier(w, controller);
      if (p == null) return;
      packetSecond(w, p);
      PumpPackets.flushCompleted(w);
    }
    throw new AssertionError(
        "Native packet did not settle: " + PumpPackets.describe(w, controller));
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void pumpPreservesMetadataAndOnlyMovesInItsOutputDirection(TestContext context) {
    var w = context.getWorld();
    var source = context.getAbsolutePos(new BlockPos(1, 2, 2));
    var pump = source.east();
    var destination = source.east(3);
    w.setBlockState(source, Blocks.CHEST.getDefaultState());
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    w.setBlockState(
        source.east(2),
        VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    w.setBlockState(destination, Blocks.CHEST.getDefaultState());
    var item = new ItemStack(Items.DIAMOND_SWORD);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Family sword"));
    item.setDamage(7);
    NativeInventories.at(w, source).setStack(0, item.copy());
    var machine = (MachineBlockEntity) w.getBlockEntity(pump);
    machine.cycle(w);
    finishNativePacket(w, pump);
    context.assertTrue(
        NativeInventories.at(w, source).isEmpty(), "Source loses exactly the moved stack");
    context.assertTrue(
        ItemStack.areEqual(item, NativeInventories.at(w, destination).getStack(0)),
        "Name, damage and native components survive");
    w.setBlockState(pump, w.getBlockState(pump).with(MachineBlock.FACING, Direction.WEST));
    machine.cycle(w);
    context.assertTrue(
        NativeInventories.at(w, source).isEmpty(), "Pump never pulls from its output side");
    context.assertTrue(
        ItemStack.areEqual(item, NativeInventories.at(w, destination).getStack(0)),
        "Reverse attempt leaves destination unchanged");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void straightPipesMatchNativePlacementShapesAndPreserveItemsOnEveryAxis(
      TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(3, 3, 3));
    var player = context.createMockPlayer(GameMode.SURVIVAL);
    for (Direction direction : Direction.values()) {
      for (Direction clear : Direction.values())
        for (int n = 1; n <= 3; n++)
          w.setBlockState(pump.offset(clear, n), Blocks.AIR.getDefaultState());
      var source = pump.offset(direction.getOpposite());
      var pipe = pump.offset(direction);
      var destination = pump.offset(direction, 2);
      var placement =
          new net.minecraft.item.ItemPlacementContext(
              player,
              net.minecraft.util.Hand.MAIN_HAND,
              new ItemStack(VillageBlocks.PIPE),
              new net.minecraft.util.hit.BlockHitResult(
                  Vec3d.ofCenter(pump), direction, pump, false));
      var state = VillageBlocks.PIPE.getPlacementState(placement);
      context.assertTrue(
          state.get(PipeBlock.AXIS) == direction.getAxis(), "Native placed face chooses pipe axis");
      var shape = state.getOutlineShape(w, pipe).getBoundingBox();
      var collision = state.getCollisionShape(w, pipe).getBoundingBox();
      context.assertTrue(
          shape.equals(collision), "Selection and collision use identical straight geometry");
      double length =
          direction.getAxis() == Direction.Axis.X
              ? shape.getLengthX()
              : direction.getAxis() == Direction.Axis.Y ? shape.getLengthY() : shape.getLengthZ();
      context.assertTrue(
          length == 1.0 && shape.getLengthX() * shape.getLengthY() * shape.getLengthZ() == 0.140625,
          "Exactly one axis spans the block; both other dimensions are six pixels");
      w.setBlockState(source, Blocks.BARREL.getDefaultState());
      w.setBlockState(
          pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, direction));
      w.setBlockState(pipe, state);
      w.setBlockState(destination, Blocks.BARREL.getDefaultState());
      var item = new ItemStack(Items.DIAMOND_SWORD);
      item.set(
          net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
          net.minecraft.text.Text.literal("Axis custody"));
      item.setDamage(11);
      item.set(
          net.minecraft.component.DataComponentTypes.LORE,
          new net.minecraft.component.type.LoreComponent(
              java.util.List.of(net.minecraft.text.Text.literal("Pipe cargo lore"))));
      item.addEnchantment(
          w.getRegistryManager()
              .getWrapperOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT)
              .getOrThrow(net.minecraft.enchantment.Enchantments.MENDING),
          1);
      NativeInventories.at(w, source).setStack(0, item.copy());
      var machine = (MachineBlockEntity) w.getBlockEntity(pump);
      machine.cycle(w);
      finishNativePacket(w, pump);
      context.assertTrue(
          NativeInventories.at(w, source).isEmpty(), "Aligned end port transfers once");
      context.assertTrue(
          ItemStack.areEqual(item, NativeInventories.at(w, destination).getStack(0)),
          "Native metadata preserved");
    }
    for (var face : new Direction[] {Direction.WEST, Direction.EAST}) {
      var gap = pump.up(4);
      for (int sign : new int[] {-1, 1}) {
        var end = gap.add(sign, 0, 0);
        var line = VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.Z);
        w.setBlockState(end, line);
        w.setBlockState(end.add(0, 0, sign), line);
      }
      var support = gap.offset(face.getOpposite());
      var placement = new net.minecraft.item.ItemPlacementContext(
          player, net.minecraft.util.Hand.MAIN_HAND, new ItemStack(VillageBlocks.PIPE),
          new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(support), face, support, false));
      var pipeItem = (PipeBlock.PipeItem) VillageBlocks.PIPE.asItem();
      context.assertTrue(pipeItem.place(placement, VillageBlocks.PIPE.getPlacementState(placement)),
          "Place bridge from " + face);
      context.assertTrue(w.getBlockState(gap).get(PipeBlock.BEND) == 0
          && w.getBlockState(gap).get(PipeBlock.AXIS) == Direction.Axis.X, "Straight center");
      context.assertTrue(PipeBlock.ports(w.getBlockState(gap.west())).containsAll(
          java.util.List.of(Direction.NORTH, Direction.EAST)), "First tip turns");
      context.assertTrue(PipeBlock.ports(w.getBlockState(gap.east())).containsAll(
          java.util.List.of(Direction.SOUTH, Direction.WEST)), "Second tip turns");
      w.setBlockState(gap, Blocks.AIR.getDefaultState());
      for (var tip : new BlockPos[] {gap.west(), gap.east()})
        context.assertTrue(w.getBlockState(tip).get(PipeBlock.BEND) == 0
            && w.getBlockState(tip).get(PipeBlock.AXIS) == Direction.Axis.Z, "Remove bridge");
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void legacyPipeRepairAndMachineReloadKeepNativeCustody(TestContext context) {
    var w = context.getWorld();
    var pump = context.getAbsolutePos(new BlockPos(2, 3, 2));
    var source = pump.west();
    var pipe = pump.east();
    var destination = pump.east(2);
    var side = pipe.south();
    w.setBlockState(source, Blocks.BARREL.getDefaultState());
    w.setBlockState(destination, Blocks.BARREL.getDefaultState());
    w.setBlockState(side, Blocks.BARREL.getDefaultState());
    w.setBlockState(
        pump, VillageBlocks.PUMP.getDefaultState().with(MachineBlock.FACING, Direction.EAST));
    var legacyBlock = new net.minecraft.nbt.NbtCompound();
    legacyBlock.putString("Name", "living_villages:item_pipe");
    var legacyState =
        net.minecraft.nbt.NbtHelper.toBlockState(
            w.getRegistryManager().getWrapperOrThrow(net.minecraft.registry.RegistryKeys.BLOCK),
            legacyBlock);
    w.setBlockState(pipe, legacyState);
    context.assertTrue(
        legacyState.get(PipeBlock.AXIS) == Direction.Axis.Y,
        "Old block NBT decodes with safe Y defaults");
    var item = new ItemStack(Items.DIAMOND_SWORD);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Legacy custody"));
    item.setDamage(9);
    NativeInventories.at(w, source).setStack(0, item.copy());
    var machine = (MachineBlockEntity) w.getBlockEntity(pump);
    machine.cycle(w);
    context.assertTrue(
        ItemStack.areEqual(item, NativeInventories.at(w, source).getStack(0)),
        "Legacy Y default pauses an old X run");
    context.assertTrue(
        NativeInventories.at(w, side).isEmpty(), "A side store is never an end port");
    var player = context.createMockPlayer(GameMode.SURVIVAL);
    player.setSneaking(true);
    ((PipeBlock) VillageBlocks.PIPE)
        .onUse(
            w.getBlockState(pipe),
            w,
            pipe,
            player,
            new net.minecraft.util.hit.BlockHitResult(
                Vec3d.ofCenter(pipe), Direction.UP, pipe, false));
    context.assertTrue(
        w.getBlockState(pipe).get(PipeBlock.AXIS) == Direction.Axis.X,
        "Empty-hand repair cycles Y to X");
    var saved = machine.createNbt(w.getRegistryManager());
    var reload = new MachineBlockEntity(pump, w.getBlockState(pump));
    reload.readNbt(saved, w.getRegistryManager());
    w.setBlockState(pipe, Blocks.AIR.getDefaultState());
    reload.cycle(w);
    context.assertTrue(
        ItemStack.areEqual(item, NativeInventories.at(w, source).getStack(0)),
        "Broken saved run retains custody");
    w.setBlockState(
        pipe, VillageBlocks.PIPE.getDefaultState().with(PipeBlock.AXIS, Direction.Axis.X));
    reload.cycle(w);
    finishNativePacket(w, pump);
    context.assertTrue(NativeInventories.at(w, source).isEmpty(), "Reloaded repaired run resumes");
    context.assertTrue(
        ItemStack.areEqual(item, NativeInventories.at(w, destination).getStack(0)),
        "Reload never rebuilds or strips the stack");
    context.assertTrue(
        NativeInventories.at(w, side).isEmpty(), "Repair still exposes no side port");
    var cargo = new ItemStack(Items.GOLD_INGOT, 8);
    cargo.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Partial custody"));
    cargo.set(
        net.minecraft.component.DataComponentTypes.LORE,
        new net.minecraft.component.type.LoreComponent(
            java.util.List.of(net.minecraft.text.Text.literal("Do not strip components"))));
    var output = NativeInventories.at(w, destination);
    for (int n = 0; n < output.size(); n++) output.setStack(n, new ItemStack(Items.DIRT, 64));
    output.setStack(0, cargo.copyWithCount(63));
    NativeInventories.at(w, source).setStack(0, cargo.copy());
    reload.cycle(w);
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(7), NativeInventories.at(w, source).getStack(0)),
        "Partial native transfer retains exact remainder components");
    var pending = PumpPackets.carrier(w, pump);
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(1), pending.item),
        "Only one exact native item entered custody; seven remain at source");
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(63), output.getStack(0)),
        "Injection does not instantly fill the compatible stack");
    w.setBlockState(pipe, w.getBlockState(pipe).with(PipeBlock.AXIS, Direction.Axis.Z));
    output.setStack(1, ItemStack.EMPTY);
    reload.cycle(w);
    PumpPackets.flushCompleted(w); // Confirm extraction; route repair is a separate condition.
    try {
      packetSecond(w, pending);
      throw new AssertionError("Misaligned pipe must stop the existing packet");
    } catch (IllegalStateException expected) {
    }
    context.assertTrue(
        pending.progress == 0 && ItemStack.areEqual(cargo.copyWithCount(1), pending.item),
        "Broken pinned route retains the one-item packet at its recorded cell");
    context.assertTrue(
        output.getStack(1).isEmpty(), "Changed orientation cannot deliver the queued remainder");
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(7), NativeInventories.at(w, source).getStack(0)),
        "Broken route never debits the seven-item source remainder again");
    w.setBlockState(pipe, w.getBlockState(pipe).with(PipeBlock.AXIS, Direction.Axis.X));
    reload.cycle(w);
    context.assertTrue(output.getStack(1).isEmpty(), "Repair does not bypass packet travel");
    packetSecond(w, pending);
    context.assertTrue(
        pending.progress == 1 && pending.getBlockPos().equals(pipe),
        "The repaired packet physically resumes into the pipe cell");
    finishNativePacket(w, pump);
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(64), output.getStack(0)),
        "First repaired packet fills the compatible stack with exact native components");
    context.assertTrue(output.getStack(1).isEmpty(), "Seven-item remainder is still at source");
    for (int delivered = 1; delivered <= 7; delivered++) {
      reload.cycle(w);
      var next = PumpPackets.carrier(w, pump);
      context.assertTrue(
          next != null && ItemStack.areEqual(cargo.copyWithCount(1), next.item),
          "Each remainder injection owns exactly one component-bearing item");
      context.assertEquals(
          NativeInventories.at(w, source).getStack(0).getCount(),
          7 - delivered,
          "Each injection removes exactly one from the native source remainder");
      context.assertEquals(
          output.getStack(1).getCount(),
          delivered - 1,
          "The next packet is not instantly credited at injection");
      finishNativePacket(w, pump);
      context.assertTrue(
          ItemStack.areEqual(cargo.copyWithCount(delivered), output.getStack(1)),
          "Every traveled packet merges its exact components into the remainder stack");
      context.assertEquals(
          output.getStack(0).getCount()
              + output.getStack(1).getCount()
              + NativeInventories.at(w, source).getStack(0).getCount(),
          71,
          "Source plus output conserves all 71 native items after each receipt");
    }
    context.assertTrue(
        NativeInventories.at(w, source).isEmpty(), "All seven remainder packets left source once");
    context.assertTrue(
        ItemStack.areEqual(cargo.copyWithCount(7), output.getStack(1)),
        "Realigned route resumes exact remainder once");
    context.complete();
  }

  private static String legacyFarmerCellDiagnostic(
      net.minecraft.server.world.ServerWorld world, BlockPos at, WorkerEntity worker) {
    boolean loaded = world.isChunkLoaded(at);
    return "cell=" + at.toShortString() + " chunk=" + new ChunkPos(at)
        + " loaded=" + loaded
        + (loaded ? " state=" + world.getBlockState(at)
            + " settlementProtected=" + SettlementRuntime.protectedAt(world, at)
            + " farmerCustody=" + FarmerFieldCustody.protectedAt(world, at, worker.getUuidAsString())
            + " machinery=" + MachineBlockEntity.protectedAt(world, at)
            + " otherWorkerSite=" + WorkerEngine.sites(world, at, worker)
            + " blockEntity=" + world.getBlockEntity(at) : "");
  }

  private static void assertLegacyFarmerAreaAvailable(
      TestContext context, BlockPos site, WorkerEntity worker, String phase) {
    var world = context.getWorld();
    // The whole surveyed 5x5 plus its standing border, soil and headroom.
    for (int x = -3; x <= 3; x++)
      for (int z = -3; z <= 3; z++)
        for (int y = -1; y <= 1; y++) {
          var at = site.add(x, y, z);
          context.assertTrue(world.isChunkLoaded(at),
              phase + ": " + legacyFarmerCellDiagnostic(world, at, worker));
          context.assertTrue(!WorkerEngine.blocked(world, at, worker)
                  && world.getBlockEntity(at) == null,
              phase + ": " + legacyFarmerCellDiagnostic(world, at, worker));
        }
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void farmerUsesRealSeedsWaterAndHoe(TestContext context) {
    var w = context.getWorld();
    // Construction batches retain real completed footprints around the test
    // structures. Own a distant single-chunk plot, never clear shared records.
    var remote = context.getAbsolutePos(new BlockPos(0, 2, 0)).add(524288, 0, 524288);
    var chunk = new ChunkPos(remote);
    var site = new BlockPos(chunk.getStartX() + 8, remote.getY(), chunk.getStartZ() + 8);
    boolean wasForced = w.getForcedChunks().contains(chunk.toLong());
    var worker = VillageEntities.WORKER.create(w);
    worker.refreshPositionAndAngles(site.getX() + .5, site.getY(), site.getZ() + .5, 0, 0);
    worker.role("farmer");
    worker.work.putLong("site", site.asLong());
    worker.pack().setStack(0, new ItemStack(Items.IRON_HOE));
    worker.pack().setStack(1, new ItemStack(Items.WATER_BUCKET));
    worker.pack().setStack(2, new ItemStack(Items.WHEAT_SEEDS, 32));
    var town = new com.google.gson.JsonObject();
    town.addProperty("x", site.getX());
    town.addProperty("y", site.getY());
    town.addProperty("z", site.getZ());
    try {
      if (!wasForced) w.setChunkForced(chunk.x, chunk.z, true);
      w.getChunk(site);
      // No spawn/tracking dependency: the original legacy crop API uses this
      // worker's real pack and position synchronously, with no tick callbacks.
      assertLegacyFarmerAreaAvailable(context, site, worker, "Before terrain preparation");
      for (int x = -3; x <= 3; x++)
        for (int z = -3; z <= 3; z++) {
          w.setBlockState(site.add(x, -1, z), Blocks.DIRT.getDefaultState());
          w.setBlockState(site.add(x, 0, z), Blocks.AIR.getDefaultState());
          w.setBlockState(site.add(x, 1, z), Blocks.AIR.getDefaultState());
        }

      // Positive protection regression: use the real completed-footprint index.
      // Remove only this uniquely identified test-owned record in finally.
      var protectionTown = new com.google.gson.JsonObject();
      protectionTown.addProperty("id", UUID.randomUUID().toString());
      protectionTown.add("residents", new com.google.gson.JsonArray());
      var completed = new com.google.gson.JsonArray();
      var footprint = new com.google.gson.JsonObject();
      var layout = NativeCatalog.find("cottage", "parlor");
      footprint.addProperty("file", layout.get("file").getAsString());
      footprint.addProperty("x", site.getX() - 2);
      footprint.addProperty("y", site.getY() - 1);
      footprint.addProperty("z", site.getZ() - 2);
      footprint.addProperty("w", layout.get("width").getAsInt());
      footprint.addProperty("h", layout.get("height").getAsInt());
      footprint.addProperty("d", layout.get("depth").getAsInt());
      completed.add(footprint);
      protectionTown.add("completed", completed);
      var towns = SettlementState.get(w).towns;
      var untouched = FactionCustody.inventoryNbt(worker.pack(), w.getRegistryManager());
      towns.add(protectionTown);
      try {
        var first = site.add(-2, 0, -2);
        context.assertTrue(SettlementRuntime.protectedAt(w, first),
            "Owned completed footprint is genuinely protected: "
                + legacyFarmerCellDiagnostic(w, first, worker));
        boolean refused = false;
        try {
          WorkerFarming.crop(w, town, worker);
        } catch (IllegalArgumentException expected) {
          if (!"Farm needs clear loaded ground".equals(expected.getMessage())) throw expected;
          refused = true;
        }
        context.assertTrue(refused, "Completed footprint must refuse the real legacy crop survey");
        context.assertTrue(!worker.work.getBoolean("surveyed")
                && untouched.equals(FactionCustody.inventoryNbt(worker.pack(), w.getRegistryManager())),
            "Protected survey must preserve exact native hoe, water and planting stock");
        for (int x = -2; x <= 2; x++)
          for (int z = -2; z <= 2; z++)
            context.assertTrue(w.getBlockState(site.add(x, 0, z)).isAir()
                    && w.getBlockState(site.add(x, -1, z)).isOf(Blocks.DIRT),
                "Protected survey changed terrain: " + site.add(x, 0, z).toShortString());
      } finally {
        towns.remove(protectionTown);
      }

      assertLegacyFarmerAreaAvailable(context, site, worker, "Before legacy crop survey");
      for (int x = -2; x <= 2; x++)
        for (int z = -2; z <= 2; z++) {
          var at = site.add(x, 0, z);
          context.assertTrue(w.getBlockState(at).isAir()
                  && w.getBlockState(at.up()).isAir()
                  && w.getBlockState(at.down()).isOf(Blocks.DIRT),
              "Expected clear supported survey cell: " + legacyFarmerCellDiagnostic(w, at, worker));
        }
      for (int i = 0; i < 64; i++) WorkerFarming.crop(w, town, worker);
      int planted = 0;
      for (int x = -2; x <= 2; x++)
        for (int z = -2; z <= 2; z++)
          if (w.getBlockState(site.add(x, 0, z)).isOf(Blocks.WHEAT)) planted++;
      context.assertEquals(planted, 24, "One dedicated crop fills the field");
      context.assertEquals(
          NativeInventories.count(worker.pack(), Items.WHEAT_SEEDS),
          8,
          "Exactly one seed is used per crop");
      context.assertEquals(
          NativeInventories.count(worker.pack(), Items.BUCKET),
          1,
          "Water bucket returns its empty bucket");
      context.assertEquals(
          worker.pack().getStack(0).getDamage(), 24, "Tilling consumes real hoe durability");
    } finally {
      worker.getNavigation().stop();
      if (!wasForced) w.setChunkForced(chunk.x, chunk.z, false);
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void publicAssignmentsCannotConvertAResidentIntoSpecialCrew(TestContext context) {
    var w = context.getWorld();
    var worker = VillageEntities.WORKER.create(w);
    var at = context.getAbsolutePos(new BlockPos(1, 2, 1));
    worker.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
    worker.role("farmer");
    w.spawnEntity(worker);
    var item = new ItemStack(Items.DIAMOND_AXE);
    item.set(
        net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
        net.minecraft.text.Text.literal("Family axe"));
    worker.pack().setStack(0, item.copy());
    worker.work.putString("membership", "unchanged");
    var town = new com.google.gson.JsonObject();
    town.add("residents", new com.google.gson.JsonArray());
    var resident = new com.google.gson.JsonObject();
    resident.addProperty("uuid", worker.getUuidAsString());
    resident.addProperty("role", "farmer");
    resident.addProperty("slot", "existing-home-work-address");
    town.getAsJsonArray("residents").add(resident);
    var savedResident = resident.deepCopy();
    var savedWork = worker.work.copy();
    var trades = worker.getOffers();
    var name = worker.getName().getString();
    var player = context.createMockCreativeServerPlayerInWorld();
    for (String role : List.of("builder", "foreman", "caravan_crew", "unknown")) {
      boolean rejected = false;
      try {
        VillageWorkersUI.assign(player, town, 1, role);
      } catch (IllegalArgumentException expected) {
        rejected = true;
      }
      context.assertTrue(rejected, "Special role assignment must fail: " + role);
      context.assertEquals(worker.role(), "farmer", "Resident profession remains unchanged");
      context.assertEquals(resident, savedResident, "Saved assignment remains unchanged");
      context.assertEquals(worker.work, savedWork, "Work state remains unchanged");
      context.assertEquals(worker.getName().getString(), name, "Worker name remains unchanged");
      context.assertTrue(worker.getOffers() == trades, "Native trades remain unchanged");
      context.assertTrue(
          ItemStack.areEqual(item, worker.pack().getStack(0)),
          "Native named inventory remains unchanged");
    }
    worker.discard();
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void allProfessionsHaveRealTradeItemsAndOutfits(TestContext context) {
    var worker = VillageEntities.WORKER.create(context.getWorld());
    for (var e : NativeCatalog.index().getAsJsonArray("professions")) {
      var job = e.getAsJsonObject();
      String id = job.get("id").getAsString();
      worker.role(id);
      context.assertEquals(
          worker.getOffers().size(), job.getAsJsonArray("offers").size(), "Trade count for " + id);
      context.assertTrue(
          VillageGameTests.class.getResource(
                  "/assets/living_villages/textures/entity/workers/" + id + ".png")
              != null,
          "Original outfit for " + id);
    }
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void naturalTreeMiningTakesThreeTimesAsLong(TestContext context) {
    var w = context.getWorld();
    var origin = context.getAbsolutePos(new BlockPos(2, 2, 2));
    // Separate from the placed-log fixture (+2097152,+2097152), public-space
    // fixtures (+3145728,+3145728), and the local/default-batch survey envelopes.
    var remote = origin.add(4194304, 0, 4194304);
    var center = new ChunkPos(remote);
    var at = new BlockPos(center.getStartX() + 8, remote.getY(), center.getStartZ() + 8);
    // Exact TreeFelling.survey envelope for logs at at and at.up(), including
    // the production world-height clamp. Never rely on adjacent test chunks.
    var low = new BlockPos(at.getX() - 12, Math.max(w.getBottomY(), at.getY() - 12), at.getZ() - 12);
    var high = new BlockPos(at.getX() + 12, Math.min(w.getTopY() - 1, at.getY() + 13), at.getZ() + 12);
    var tickets = new LinkedHashMap<ChunkPos, Boolean>();
    var acquired = new HashSet<ChunkPos>();
    for (int x = new ChunkPos(low).x; x <= new ChunkPos(high).x; x++)
      for (int z = new ChunkPos(low).z; z <= new ChunkPos(high).z; z++) {
        var chunk = new ChunkPos(x, z);
        tickets.put(chunk, w.getForcedChunks().contains(chunk.toLong()));
      }
    float tree = Float.NaN, log = Float.NaN;
    try {
      context.assertTrue(w.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD),
          "Natural-tree fixture uses the actual Overworld");
      context.assertTrue(Math.abs((long) at.getX()) + 12 < 29999984
          && Math.abs((long) at.getZ()) + 12 < 29999984
          && at.getY() - 1 >= w.getBottomY() && at.getY() + 1 < w.getTopY(),
          "Dedicated tree and soil fit native horizontal and vertical world bounds");
      tickets.forEach((chunk, prior) -> {
        if (!prior) { w.setChunkForced(chunk.x, chunk.z, true); acquired.add(chunk); }
        w.getChunk(chunk.getStartPos());
      });
      // Check the entire target before any clearing: shared protection and
      // placement records are evidence to preserve, never fixture state to reset.
      for (var cell : BlockPos.iterate(low, high)) {
        context.assertTrue(w.isChunkLoaded(cell), "Complete tree survey envelope is loaded: " + cell);
        context.assertTrue(!TreeFelling.owned(w, cell) && !SettlementRuntime.protectedAt(w, cell),
            "Dedicated tree envelope is unplaced and outside construction protection: " + cell);
      }
      for (var cell : BlockPos.iterate(low, high)) w.setBlockState(cell, Blocks.AIR.getDefaultState());
      w.setBlockState(at.down(), Blocks.DIRT.getDefaultState());
      w.setBlockState(at, Blocks.OAK_LOG.getDefaultState());
      w.setBlockState(at.up(), Blocks.OAK_LOG.getDefaultState());
      var canopy = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, false);
      for (Direction d : Direction.Type.HORIZONTAL) w.setBlockState(at.up().offset(d), canopy);
      context.assertTrue(w.getBlockState(at.down()).isOf(Blocks.DIRT)
          && w.getBlockState(at).isOf(Blocks.OAK_LOG) && w.getBlockState(at.up()).isOf(Blocks.OAK_LOG),
          "Actual native soil supports the original two-log tree");
      int leaves = 0;
      for (var cell : BlockPos.iterate(low, high))
        if (w.getBlockState(cell).isOf(Blocks.OAK_LEAVES)
            && !w.getBlockState(cell).get(LeavesBlock.PERSISTENT)) leaves++;
      context.assertEquals(leaves, 4, "Exactly four actual nonpersistent native canopy leaves");
      var survey = TreeFelling.survey(w, at);
      context.assertTrue(survey != null, "Complete isolated native tree satisfies the actual conservative survey");
      context.assertTrue(survey.logs().size() == 2 && survey.leaves().size() == 4,
          "Actual survey retains both logs and all four leaves");
      context.assertTrue(TreeFelling.natural(w, at), "Actual unplaced tree is naturally classified before measurement");
      var player = context.createMockPlayer(GameMode.SURVIVAL);
      player.getInventory().setStack(0, new ItemStack(Items.DIAMOND_AXE));
      tree = w.getBlockState(at).calcBlockBreakingDelta(player, w, at);
      context.assertTrue(Float.isFinite(tree) && tree > 0, "Natural tree has positive finite native breaking progress");
      TreeFelling.placed(w, at, player, w.getBlockState(at));
      context.assertFalse(TreeFelling.natural(w, at), "Actual placement excludes this root from natural-tree timing");
      log = w.getBlockState(at).calcBlockBreakingDelta(player, w, at);
      context.assertTrue(Float.isFinite(log) && log > 0, "Placed log has positive finite native breaking progress");
      context.assertTrue(
          Math.abs(log - tree * 3F) < .0001,
          "Native breaking progress is exactly one third for a whole tree");
    } catch (RuntimeException | Error failure) {
      try {
        var detail = new StringBuilder("Tree timing BEFORE ticket cleanup: origin=").append(origin)
            .append(" root=").append(at).append(" low=").append(low).append(" high=").append(high)
            .append(" testTick=").append(context.getTick()).append(" worldTick=").append(w.getTime())
            .append(" soil=").append(w.getBlockState(at.down())).append(" rootState=").append(w.getBlockState(at))
            .append(" upper=").append(w.getBlockState(at.up())).append(" owned=").append(TreeFelling.owned(w, at))
            .append(" protected=").append(SettlementRuntime.protectedAt(w, at))
            .append(" savedPlacedBit=").append(SettlementState.get(w).placedLogs.contains(new com.google.gson.JsonPrimitive(at.asLong())))
            .append(" surveyValid=").append(TreeFelling.survey(w, at) != null)
            .append(" natural=").append(TreeFelling.natural(w, at)).append(" treeDelta=").append(tree).append(" logDelta=").append(log);
        for (Direction d : Direction.Type.HORIZONTAL) {
          var leaf = at.up().offset(d);var state = w.getBlockState(leaf);
          detail.append(" leaf[").append(leaf).append("]=").append(state).append(" persistent=")
              .append(state.isOf(Blocks.OAK_LEAVES) ? state.get(LeavesBlock.PERSISTENT) : "not-oak-leaves");
        }
        tickets.forEach((chunk, prior) -> detail.append(" chunk[").append(chunk).append("]=loaded:")
            .append(w.isChunkLoaded(chunk.getStartPos())).append(",priorForced:").append(prior)
            .append(",forcedNow:").append(w.getForcedChunks().contains(chunk.toLong())));
        // Fixed native state/coordinate fields only; cap the snapshot separately
        // from the original exception and never dump shared placement records.
        String diagnostic = detail.substring(0, Math.min(detail.length(), 12000));
        LivingVillages.LOGGER.error(diagnostic, failure);
        java.nio.file.Files.writeString(w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT)
            .resolve("tree-timing-fixture-diagnostic.txt"), diagnostic);
      } catch (Exception diagnosticFailure) { failure.addSuppressed(diagnosticFailure); }
      throw failure;
    } finally {
      acquired.forEach(chunk -> w.setChunkForced(chunk.x, chunk.z, false));
    }
    context.complete();
  }

  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      tickLimit = 8000,
      batchId = "construction")
  public void builderCollectsWalksAndCompletesARealCottage(TestContext context) {
    var w = context.getWorld();
    var center = context.getAbsolutePos(new BlockPos(4, 2, 4));
    for (int cx = -64; cx <= 64; cx += 16)
      for (int cz = -64; cz <= 64; cz += 16)
        w.setChunkForced((center.getX() + cx) >> 4, (center.getZ() + cz) >> 4, true);
    for (int x = -55; x <= 55; x++)
      for (int z = -55; z <= 55; z++) {
        var at = center.add(x, -1, z);
        w.setBlockState(at.down(), Blocks.DIRT.getDefaultState(), Block.FORCE_STATE);
        w.setBlockState(at, Blocks.GRASS_BLOCK.getDefaultState(), Block.FORCE_STATE);
        for (int y = 0; y < 12; y++)
          w.setBlockState(center.add(x, y, z), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
      }
    for (int i = 0; i < 3; i++) {
      var v = net.minecraft.entity.EntityType.VILLAGER.create(w);
      v.refreshPositionAndAngles(center.getX() + i + .5, center.getY(), center.getZ() + .5, 0, 0);
      w.spawnEntity(v);
    }
    var p = context.createMockCreativeServerPlayerInWorld();
    p.refreshPositionAndAngles(center.getX() + .5, center.getY(), center.getZ() + .5, 0, 0);
    p.getInventory().clear();
    context.assertTrue(SettlementRuntime.nearest(w, center, 96) == null,
        "Cottage discovery fixture must not reuse another test's settlement");
    var t = SettlementRuntime.discover(w, center);
    context.assertTrue(!t.get("builder").getAsString().isEmpty(),
        "Real cottage discovery must assign a native builder UUID");
    context.assertTrue(w.getEntity(java.util.UUID.fromString(t.get("builder").getAsString()))
            instanceof WorkerEntity,
        "The discovered builder must be a real loaded worker");
    SettlementRuntime.choose(w, t, "cottage", "parlor");
    boolean[] delivered = {false};
    context.runAtEveryTick(
        () -> {
          // Headless GameTests advance thousands of ticks per wall-clock second.
          // Give the real background interpreter time without bypassing generation,
          // its saved-intent admission, or the production wall-clock deadline.
          if (t.has("job")
              && java.util.Set.of("generating", "pricing")
                  .contains(t.getAsJsonObject("job").get("phase").getAsString()))
            java.util.concurrent.locks.LockSupport.parkNanos(
                java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(10));
          if (delivered[0]
              || !t.has("job")
              || !t.getAsJsonObject("job").get("phase").getAsString().equals("funding")) return;
          int slot = 0;
          for (var need : SettlementRuntime.project(t).getAsJsonObject("needs").entrySet()) {
            int left = need.getValue().getAsInt();
            var item =
                net.minecraft.registry.Registries.ITEM.get(
                    net.minecraft.util.Identifier.of(need.getKey()));
            while (left > 0) {
              int count = Math.min(64, left);
              p.getInventory().setStack(slot++, new ItemStack(item, count));
              left -= count;
            }
          }
          context.assertTrue(
              SettlementRuntime.deliver(p, t) > 0,
              "Real inventory delivery funds the surveyed cottage");
          delivered[0] = true;
        });
    context.addInstantFinalTask(
        () -> {
          context.assertTrue(
              t.getAsJsonArray("completed").size() == 1,
              "Waiting for native builder walking and construction: "
                  + SettlementRuntime.status(t)
                  + " · builder "
                  + cottageBuilderDescription(w, t));
          var b = t.getAsJsonArray("completed").get(0).getAsJsonObject();
          context.assertTrue(
              t.getAsJsonArray("residents").size() > 0,
              "Housing must fill even while the next project awaits supplies");
          context.assertTrue(
              b.has("beds") && b.has("workplaces"),
              "Completed room/work metadata is pinned across catalog updates");
          context.assertTrue(b.has("palette"), "One local source palette is saved");
        });
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE)
  public void nativeFencesJoinAtFinalization(TestContext context) {
    var a = context.getAbsolutePos(new BlockPos(2, 2, 2));
    var b = a.east();
    var w = context.getWorld();
    w.setBlockState(a, Blocks.OAK_FENCE.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(b, Blocks.OAK_FENCE.getDefaultState(), Block.FORCE_STATE);
    w.setBlockState(a, Block.postProcessState(w.getBlockState(a), w, a), Block.NOTIFY_ALL);
    context.assertTrue(
        w.getBlockState(a).get(FenceBlock.EAST), "Completed rail joins its next fence");
    context.complete();
  }

  @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "clinic")
  public void clinicAssignsHealerAtRealStationAndTreatsWithoutTakingItems(TestContext context) {
    var w = context.getWorld();
    var origin = context.getAbsolutePos(new BlockPos(1, 2, 1));
    var template = NativeCatalog.template(NativeCatalog.find("doctor", "clinic"));
    var slots = template.getAsJsonArray("workplaces").deepCopy();
    var slot =
        slots.asList().stream()
            .map(com.google.gson.JsonElement::getAsJsonObject)
            .filter(e -> e.get("role").getAsString().equals("healer"))
            .findFirst()
            .orElseThrow();
    var local = slot.getAsJsonObject("station");
    var at =
        origin.add(local.get("x").getAsInt(), local.get("y").getAsInt(), local.get("z").getAsInt());
    w.setBlockState(at, Blocks.BARREL.getDefaultState());
    var chest = NativeInventories.at(w, at);
    chest.setStack(0, new ItemStack(Items.DIAMOND, 3));
    var worker = VillageEntities.WORKER.create(w);
    worker.refreshPositionAndAngles(at.getX() + 1.5, at.getY(), at.getZ() + .5, 0, 0);
    w.spawnEntity(worker);
    var town = new com.google.gson.JsonObject();
    town.add("residents", new com.google.gson.JsonArray());
    town.add("completed", new com.google.gson.JsonArray());
    var resident = new com.google.gson.JsonObject();
    resident.addProperty("uuid", worker.getUuidAsString());
    town.getAsJsonArray("residents").add(resident);
    var b = new com.google.gson.JsonObject();
    b.addProperty("file", "doctor--clinic.json.gz");
    b.addProperty("x", origin.getX());
    b.addProperty("y", origin.getY());
    b.addProperty("z", origin.getZ());
    b.add("workplaces", slots);
    town.getAsJsonArray("completed").add(b);
    var state = SettlementState.get(w);
    state.towns.add(town);
    SettlementRuntime.employ(w, town);
    context.assertEquals(
        worker.role(),
        "healer",
        "Auto assignment must inspect the actual station, not the empty standing square");
    context.assertEquals(
        worker.work.getLong("station"), at.asLong(), "Station address is the real barrel");
    var p = context.createMockCreativeServerPlayerInWorld();
    p.refreshPositionAndAngles(at.getX() + 2.5, at.getY(), at.getZ() + .5, 0, 0);
    p.setHealth(9);
    ClinicService.treat(p, worker);
    context.assertEquals(p.getHealth(), 17F, "Treatment restores four hearts");
    context.assertEquals(
        chest.getStack(0).getCount(), 3, "Free care does not touch clinic inventory");
    boolean blocked = false;
    try {
      ClinicService.treat(p, worker);
    } catch (IllegalArgumentException e) {
      blocked = true;
    }
    context.assertTrue(blocked, "Cooldown prevents repeated care");
    state.clinicCooldowns.addProperty(p.getUuidAsString(), w.getTime() - 1);
    p.setHealth(19);
    ClinicService.treat(p, worker);
    context.assertEquals(p.getHealth(), 20F, "Treatment clamps at native maximum health");
    state.clinicCooldowns.remove(p.getUuidAsString());
    p.setHealth(9);
    w.setBlockState(at, Blocks.AIR.getDefaultState());
    blocked = false;
    try {
      ClinicService.treat(p, worker);
    } catch (IllegalArgumentException e) {
      blocked = true;
    }
    context.assertTrue(blocked, "Broken station suspends treatment");
    context.assertEquals(p.getHealth(), 9F, "No healing at an invalid clinic");
    state.towns.remove(town);
    worker.discard();
    state.markDirty();
    context.complete();
  }
}
