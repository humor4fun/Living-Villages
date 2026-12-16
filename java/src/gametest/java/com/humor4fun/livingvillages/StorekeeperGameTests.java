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
    w.getChunk(a);
    w.getChunk(b);
    for (int x = -1; x <= 7; x++)
      for (int z = -1; z <= 6; z++) {
        w.setBlockState(a.add(x, -1, z), Blocks.STONE.getDefaultState());
        w.setBlockState(a.add(x, 0, z), Blocks.AIR.getDefaultState());
        w.setBlockState(a.add(x, 1, z), Blocks.AIR.getDefaultState());
      }
    for (var at : List.of(a, b, station)) w.setBlockState(at, Blocks.BARREL.getDefaultState());
    w.setBlockState(bed, Blocks.RED_BED.getDefaultState());
    var staff = VillageEntities.WORKER.create(w);
    staff.role("storekeeper");
    staff.refreshPositionAndAngles(a.getX() + 2.5, a.getY(), a.getZ() + .5, 0, 0);
    w.spawnEntity(staff);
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
    SettlementState.get(w).towns.add(town);
    try {
      var from = NativeInventories.at(w, a);
      var to = NativeInventories.at(w, b);
      from.setStack(0, new ItemStack(Items.WHEAT, 8));
      to.setStack(0, new ItemStack(Items.WHEAT, 40));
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
      StorekeeperService.tick(w, town, staff);
      var order = ServiceEngine.orders(w, town).getFirst();
      c.assertTrue(
          ServiceEngine.assigned(w, staff), "Real sorting reserves staff from ambient work");
      // Interference between enqueue and extraction invalidates the plan, preserving input.
      to.setStack(0, new ItemStack(Items.WHEAT, 64));
      boolean rejected = false;
      try {
        ServiceEngine.prepare(w, order);
      } catch (IllegalArgumentException expected) {
        rejected = true;
      }
      c.assertTrue(
          rejected && from.getStack(0).getCount() == 8,
          "Player/hopper edits replan without stale-count purchase");
      to.setStack(0, new ItemStack(Items.WHEAT, 40));
      w.setBlockState(station, Blocks.AIR.getDefaultState());
      rejected = false;
      try {
        ServiceEngine.prepare(w, order);
      } catch (IllegalArgumentException expected) {
        rejected = true;
      }
      c.assertTrue(rejected, "Broken station pauses actual production adapter");
      w.setBlockState(station, Blocks.BARREL.getDefaultState());
      resident.remove("bed");
      rejected = false;
      try {
        ServiceEngine.prepare(w, order);
      } catch (IllegalArgumentException expected) {
        rejected = true;
      }
      c.assertTrue(rejected, "Unhoused staff cannot sort");
      resident.addProperty("bed", bed.asLong());
      staff.refreshPositionAndAngles(a.getX() + 12.5, a.getY(), a.getZ() + .5, 0, 0);
      rejected = false;
      try {
        ServiceEngine.prepare(w, order);
      } catch (IllegalArgumentException waiting) {
        rejected = waiting.getMessage().contains("walking");
      }
      c.assertTrue(
          rejected && from.getStack(0).getCount() == 8 && to.getStack(0).getCount() == 40,
          "Walking returns waiting before a production plan can extract goods");
      staff.refreshPositionAndAngles(a.getX() + .5, a.getY(), a.getZ() + .5, 0, 0);
      var plan = ServiceEngine.prepare(w, order);
      plan.commit().run();
      c.assertTrue(
          from.getStack(0).isEmpty() && to.getStack(0).getCount() == 40,
          "Cross-chunk production initially owns source only");
      ServiceCustody.reconcile(w);
      c.assertTrue(
          from.getStack(0).isEmpty() && to.getStack(0).isEmpty(),
          "Production merge enters private two-input native custody");
      // Removal/death of staff cannot abandon private native cargo; cancel returns it.
      residents.remove(resident);
      var cancel = order.deepCopy();
      cancel.addProperty("cancelRequested", true);
      ServiceEngine.save(w, cancel);
      for (int n = 0; n < 12; n++) ServiceCustody.reconcile(w);
      c.assertTrue(
          from.getStack(0).getCount() == 48 && to.getStack(0).isEmpty(),
          "Interrupted/dead staff cancellation returns exact combined payload once");
      c.assertTrue(
          ServiceEngine.orders(w, town).getFirst().get("state").getAsString().equals("cancelled"),
          "Traceable terminal service order survives reconciliation");
    } finally {
      SettlementState.get(w).towns.remove(town);
      staff.discard();
    }
    c.complete();
  }
}
