package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class StorekeeperGameTests implements FabricGameTest {
  @GameTest(
      templateName = FabricGameTest.EMPTY_STRUCTURE,
      batchId = "storekeeper-runtime",
      tickLimit = 400)
  public void storekeeperProductionEngineRequiresHousedStaffStationLinksTargetsAndLiveNativeSlots(
      TestContext c) {
    var w = c.getWorld();
    var near = c.getAbsolutePos(new BlockPos(1, 3, 1)).east(110000);
    var chunk = new ChunkPos(near);
    var a = new BlockPos(chunk.getStartX() + 15, near.getY(), chunk.getStartZ() + 2);
    var b = a.east();
    var station = a.south(4);
    var bed = station.east(2);
    // Terrain loading is separate from entity tracking. Own tickets for the
    // working chunks and navigation border, preserving pre-existing tickets.
    var forcedBefore = new LinkedHashMap<ChunkPos, Boolean>();
    for (var center : List.of(new ChunkPos(a), new ChunkPos(b)))
      for (int dx = -1; dx <= 1; dx++)
        for (int dz = -1; dz <= 1; dz++) {
          var pos = new ChunkPos(center.x + dx, center.z + dz);
          forcedBefore.putIfAbsent(pos, w.getForcedChunks().contains(pos.toLong()));
        }
    var acquired = new LinkedHashSet<ChunkPos>();
    var earlyActors = new ArrayList<WorkerEntity>();
    var registeredCleanup = new Runnable[1];
    Runnable releaseTickets = () -> acquired.forEach(pos -> w.setChunkForced(pos.x, pos.z, false));
    try {
      NativeTestChunkBootstrap.acquireRoots(w, forcedBefore, acquired);
      NativeTestChunkBootstrap.settleSupport(c, forcedBefore.keySet());
      var staff = VillageEntities.WORKER.create(w);
      earlyActors.add(staff);
      staff.role("storekeeper");
      staff.refreshPositionAndAngles(a.getX() + 2.5, a.getY(), a.getZ() + .5, 0, 0);
      staff.work.putLong("store", a.asLong());
      staff.work.putLong("station", station.asLong());
      staff.work.putString("stationType", "minecraft:barrel");
      var town = new JsonObject();
      town.addProperty("id", UUID.randomUUID().toString());
      town.addProperty("builder", "");
      var resident = new JsonObject();
      resident.addProperty("uuid", staff.getUuidAsString());
      resident.addProperty("role", "storekeeper");
      resident.addProperty("bed", bed.asLong());
      resident.addProperty("slot", "granary--storekeeper-fixture:0");
      var residents = new JsonArray();
      residents.add(resident);
      town.add("residents", residents);
      var completed = new JsonArray();
      var building = new JsonObject();
      building.addProperty("file", "granary--storekeeper-fixture");
      building.addProperty("x", station.getX());
      building.addProperty("y", station.getY());
      building.addProperty("z", station.getZ());
      building.add(
          "workplaces",
          JsonParser.parseString(
              "[{\"slot\":0,\"role\":\"storekeeper\",\"station\":{\"x\":0,\"y\":0,\"z\":0},\"stationType\":\"minecraft:barrel\"}]"));
      completed.add(building);
      town.add("completed", completed);
      var stores = new JsonArray();
      stores.add(b.asLong());
      town.add("stores", stores);
      String[] targetId = {null};
      var finished = new java.util.concurrent.atomic.AtomicBoolean();
      var spawned = new java.util.concurrent.atomic.AtomicBoolean();
      Runnable cleanup = () -> {
        if (!finished.compareAndSet(false, true)) return;
        try { SettlementState.get(w).towns.remove(town); }
        finally { try { staff.discard(); } finally { releaseTickets.run(); } }
      };
      registeredCleanup[0] = cleanup;
      // Register once at test start. Never mutate the GameTest tick map from a
      // waitAndRun/runAtEveryTick callback (the native scheduler iterates that map).
      c.runAtEveryTick(() -> {
        if (finished.get()) return;
        try {
          c.assertTrue(c.getTick() < 160,
              "Bounded ticking/UUID readiness expired: spawned=" + spawned.get()
                  + " lookup=" + (w.getEntity(staff.getUuid()) == staff)
                  + " ticking=" + forcedBefore.keySet().stream()
                      .map(pos -> pos + "=" + w.shouldTickEntity(pos.getStartPos())).toList());
          if (!spawned.get()) {
            boolean ticking = forcedBefore.keySet().stream()
                .allMatch(pos -> w.shouldTickEntity(pos.getStartPos())
                    && w.getChunkManager().isTickingFutureReady(pos.toLong()));
            if (!ticking) return;
            // Build native participants only after every requested border chunk is ticking.
            // Include the far waiting position, not just the stores and arrival cell.
            for (int x = -1; x <= 14; x++)
              for (int z = -1; z <= 6; z++) {
                w.setBlockState(a.add(x, -1, z), Blocks.STONE.getDefaultState());
                w.setBlockState(a.add(x, 0, z), Blocks.AIR.getDefaultState());
                w.setBlockState(a.add(x, 1, z), Blocks.AIR.getDefaultState());
              }
            for (var at : List.of(a, b, station)) w.setBlockState(at, Blocks.BARREL.getDefaultState());
            w.setBlockState(bed, Blocks.RED_BED.getDefaultState());
            c.assertTrue(w.spawnEntity(staff), "Native spawnEntity must accept the Storekeeper");
            spawned.set(true);
            return; // Entity manager registration can complete on the next native tick.
          }
          if (w.getEntity(staff.getUuid()) != staff) return;
          assertTracked(c, w, staff, "before live housing/station/stock setup");
          SettlementState.get(w).towns.add(town);
          var from = NativeInventories.at(w, a);
          var to = NativeInventories.at(w, b);
          var nativeWheat = new ItemStack(Items.WHEAT, 8);
          nativeWheat.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
              net.minecraft.text.Text.literal("Original Storekeeper wheat"));
          from.setStack(0, nativeWheat.copy());
          to.setStack(0, nativeWheat.copyWithCount(40));
          for (int n = 1; n < 27; n++) to.setStack(n, new ItemStack(Items.STONE, 64));
          resident.remove("slot");
          staff.work.remove("station");
          StorekeeperService.assignStation(w, town, staff, station);
          c.assertTrue(
              resident.has("slot") && staff.work.getLong("station") == station.asLong(),
              "Player station control binds actual intact completed workplace");
          StorekeeperService.configure(w, town, 1, "food", "minecraft:wheat", 48, 64);
          var report = StorekeeperService.observe(w, town, staff);
          c.assertTrue(
              report.size() == 2 && report.get(1).counts().get("minecraft:wheat") == 40,
              "Counts actual linked slots, not abstract trade stock");
          assertTracked(c, w, staff, "before actual enqueue");
          StorekeeperService.tick(w, town, staff);
          var order = ServiceEngine.orders(w, town).getFirst();
          targetId[0] = order.get("id").getAsString();
          c.assertTrue(
              ServiceEngine.assigned(w, staff), "Real sorting reserves staff from ambient work");
          // Interference between enqueue and extraction invalidates the plan, preserving input.
          to.setStack(0, new ItemStack(Items.WHEAT, 64));
          assertPrepareWait(c, w, staff, order, "Stock/category/target changed");
          c.assertTrue(from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 64,
              "Player/hopper edits replan without stale-count purchase or debit");
          to.setStack(0, nativeWheat.copyWithCount(40));
          // A player takes the exact source stack, then returns that same object.
          var taken = from.removeStack(0);
          assertPrepareWait(c, w, staff, order, "Stock/category/target changed");
          c.assertTrue(from.getStack(0).isEmpty() && to.getStack(0).getCount() == 40
                  && taken.getCount() == 8 && ItemStack.areItemsAndComponentsEqual(taken, nativeWheat),
              "Missing source cannot mint replacement supplies or debit output");
          from.setStack(0, taken);
          w.setBlockState(station, Blocks.AIR.getDefaultState());
          assertPrepareWait(c, w, staff, order, "Restore/load the assigned Storekeeper station");
          c.assertTrue(from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 40,
              "Broken station pauses actual production adapter without either debit");
          w.setBlockState(station, Blocks.BARREL.getDefaultState());
          resident.remove("bed");
          assertPrepareWait(c, w, staff, order,
              "Storekeeper needs a reserved home and assigned granary/storehouse station");
          c.assertTrue(from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 40,
              "Unhoused staff cannot sort or consume either native input");
          resident.addProperty("bed", bed.asLong());
          var waitingAt = a.east(12);
          var arrival = station.north();
          for (var position : List.of(waitingAt, arrival))
            c.assertTrue(
                w.isChunkLoaded(position)
                    && w.getBlockState(position).isAir()
                    && w.getBlockState(position.up()).isAir()
                    && w.getBlockState(position.down()).isSolidBlock(w, position.down()),
                "Fixture staff positions need actual loaded standing space: " + position);
          // Recheck the restored home/station/live stores before isolating attendance.
          try {
            StorekeeperService.ready(w, town, staff);
          } catch (IllegalArgumentException invalidSetup) {
            throw new AssertionError("Restored readiness failed: "
                + attendanceDiagnostic(w, staff, resident, station, order, from, to), invalidSetup);
          }
          c.assertTrue(!staff.hostile() && !FactionCustody.busy(staff),
              "Waiting case needs friendly staff without faction custody");
          c.assertTrue(order.get("service").getAsString().equals("storekeeper_sort"),
              "Waiting case uses the actual queued Storekeeper adapter");
          var cachedSource = from.getStack(0);
          var cachedBase = to.getStack(0);
          staff.refreshPositionAndAngles(waitingAt.getX() + .5, waitingAt.getY(), waitingAt.getZ() + .5, 0, 0);
          assertTracked(c, w, staff, "after far movement, before navigation wait");
          c.assertTrue(!station.isWithinDistance(staff.getPos(), 6), "Waiting staff is actually far from station");
          String waitingReason = "prepare returned an extractable plan";
          try {
            ServiceEngine.prepare(w, order);
          } catch (IllegalArgumentException waiting) {
            waitingReason = waiting.toString();
          }
          String diagnostic = attendanceDiagnostic(w, staff, resident, station, order, from, to);
          c.assertTrue(
              waitingReason.contains("Storekeeper is walking to the assigned station"),
              "Expected actual walking wait, got " + waitingReason + "; " + diagnostic);
          c.assertTrue(staff.work.getString("status").startsWith("Walking to "),
              "Production navigation must run before waiting; " + diagnostic);
          c.assertTrue(from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 40,
              "Walking cannot extract either original input; " + diagnostic);
          c.assertTrue(from.getStack(0) == cachedSource && to.getStack(0) == cachedBase,
              "Walking retains the actual public native stack objects; " + diagnostic);
          c.assertTrue(ItemStack.areItemsAndComponentsEqual(from.getStack(0), nativeWheat)
                  && ItemStack.areItemsAndComponentsEqual(to.getStack(0), nativeWheat),
              "Walking preserves original native components; " + diagnostic);
          staff.refreshPositionAndAngles(arrival.getX() + .5, arrival.getY(), arrival.getZ() + .5, 0, 0);
          assertTracked(c, w, staff, "after legitimate arrival, before native extraction");
          c.assertTrue(station.isWithinDistance(staff.getPos(), 6), "Arrival actually attends station");
          StorekeeperService.ready(w, town, staff);
          var plan = ServiceEngine.prepare(w, order);
          plan.commit().run();
          c.assertTrue(
              from.getStack(0).isEmpty() && to.getStack(0).getCount() == 40,
              "Cross-chunk production initially owns source only");
          NativeFixtureSupport.until(w, targetId[0], "owned private two-input custody", () -> {
            var target = ServiceCustody.journal(w).get(targetId[0]);
            return target != null && target.getString("phase").equals("owned");
          });
          c.assertTrue(
              from.getStack(0).isEmpty() && to.getStack(0).isEmpty(),
              "Production merge enters private two-input native custody");
          // Removal/death of staff cannot abandon private native cargo; cancel returns it.
          residents.remove(resident);
          var cancel = order.deepCopy();
          cancel.addProperty("cancelRequested", true);
          ServiceEngine.save(w, cancel);
          NativeFixtureSupport.state(w, targetId[0], "cancelled");
          c.assertTrue(
              from.getStack(0).getCount() == 48 && to.getStack(0).isEmpty(),
              "Interrupted/dead staff cancellation returns exact combined payload once");
          c.assertTrue(ItemStack.areItemsAndComponentsEqual(from.getStack(0), nativeWheat),
              "Arrival, custody and interrupted cancellation retain the original native components");
          c.assertTrue(
              ServiceEngine.orders(w, town).getFirst().get("state").getAsString().equals("cancelled"),
              "Traceable terminal service order survives reconciliation");
          cleanup.run();
          c.complete();
        } catch (RuntimeException | Error failure) {
          NativeFixtureSupport.failure(failure, w, targetId[0], staff, a, b, station);
          try { cleanup.run(); } catch (RuntimeException | Error cleanupFailure) { failure.addSuppressed(cleanupFailure); }
          throw failure;
        }
      });
    } catch (RuntimeException | Error setupFailure) {
      try {
        if (registeredCleanup[0] != null) registeredCleanup[0].run();
        else try { for (var actor : earlyActors) if (actor != null) actor.discard(); }
          finally { releaseTickets.run(); }
      } catch (RuntimeException | Error cleanupFailure) { setupFailure.addSuppressed(cleanupFailure); }
      throw setupFailure;
    }
  }

  private static void restoreFixtureTickets(
      net.minecraft.server.world.ServerWorld w, Map<ChunkPos, Boolean> before) {
    before.forEach((pos, wasForced) -> {
      if (!wasForced) w.setChunkForced(pos.x, pos.z, false);
    });
  }

  private static void assertTracked(TestContext c, net.minecraft.server.world.ServerWorld w,
      WorkerEntity staff, String phase) {
    c.assertTrue(staff.isAlive() && w.getEntity(staff.getUuid()) == staff
            && w.shouldTickEntity(staff.getBlockPos()),
        "Same native tracked/ticking live actor required " + phase + ": uuid="
            + staff.getUuidAsString() + " lookup=" + (w.getEntity(staff.getUuid()) == staff)
            + " pos=" + staff.getPos());
  }

  private static void assertPrepareWait(TestContext c, net.minecraft.server.world.ServerWorld w,
      WorkerEntity staff, JsonObject order, String intendedReason) {
    assertTracked(c, w, staff, "before intended guard: " + intendedReason);
    String reason = "prepare incorrectly returned an extractable plan";
    try {
      ServiceEngine.prepare(w, order);
    } catch (IllegalArgumentException expected) {
      reason = expected.toString();
    }
    c.assertTrue(reason.contains(intendedReason),
        "Expected exact intended guard " + intendedReason + ", got " + reason);
    assertTracked(c, w, staff, "after intended guard: " + intendedReason);
  }
  private static String attendanceDiagnostic(
      net.minecraft.server.world.ServerWorld w, WorkerEntity staff, JsonObject resident,
      BlockPos station, JsonObject order, net.minecraft.inventory.Inventory from,
      net.minecraft.inventory.Inventory to) {
    var stands = new ArrayList<String>();
    for (var direction : Direction.Type.HORIZONTAL) {
      var p = station.offset(direction);
      stands.add(p + " loaded=" + w.isChunkLoaded(p) + " feet=" + w.getBlockState(p)
          + " head=" + w.getBlockState(p.up()) + " support=" + w.getBlockState(p.down()));
    }
    return "staff=" + staff.getUuidAsString() + " resolved=" + (w.getEntity(staff.getUuid()) == staff)
        + " alive=" + staff.isAlive() + " hostile=" + staff.hostile() + " role=" + staff.role() + " pos=" + staff.getPos()
        + " work=" + staff.work + " resident=" + resident + " station=" + w.getBlockState(station)
        + " order=" + order + " source=" + from.getStack(0) + " destination=" + to.getStack(0)
        + " stands=" + stands;
  }
}
