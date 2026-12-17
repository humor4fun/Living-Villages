package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.UUID;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Worksite policy stays outside checked item custody. No entity inventory is serialized here. */
final class BakerService {
  static void ready(ServerWorld w, JsonObject order, boolean commit) {
    var town = SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject)
        .filter(t -> t.get("id").equals(order.get("village"))).findFirst().orElseThrow();
    var staff = (WorkerEntity) w.getEntity(UUID.fromString(order.get("staff").getAsString()));
    var resident = town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject)
        .filter(r -> r.get("uuid").equals(order.get("staff"))).findFirst().orElseThrow();
    if (!staff.role().equals("baker") || !resident.has("bed") || !resident.has("slot")
        || !staff.work.contains("station"))
      throw new IllegalArgumentException("Assign a housed Baker to a bakery workstation");
    var bed = BlockPos.fromLong(resident.get("bed").getAsLong());
    if (!w.isChunkLoaded(bed) || !(w.getBlockState(bed).getBlock() instanceof net.minecraft.block.BedBlock))
      throw new IllegalArgumentException("Restore/load the Baker home bed");
    var at = BlockPos.fromLong(staff.work.getLong("station"));
    boolean assigned = false;
    for (var e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      if (!b.get("file").getAsString().startsWith("bakery--")) continue;
      var slots = b.has("workplaces") ? b.getAsJsonArray("workplaces")
          : NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString())).getAsJsonArray("workplaces");
      for (var value : slots) {
        var s = value.getAsJsonObject();var p = s.getAsJsonObject("station");
        var expected = new BlockPos(b.get("x").getAsInt()+p.get("x").getAsInt(), b.get("y").getAsInt()+p.get("y").getAsInt(), b.get("z").getAsInt()+p.get("z").getAsInt());
        if (!s.get("role").getAsString().equals("baker") || !at.equals(expected)
            || !resident.get("slot").getAsString().equals(b.get("file").getAsString()+":"+s.get("slot"))) continue;
        if (!w.isChunkLoaded(at) || !Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))
          throw new IllegalArgumentException("Restore/load the assigned bakery workstation");
        var stand = new BlockPos(b.get("x").getAsInt()+s.get("x").getAsInt(),b.get("y").getAsInt()+s.get("y").getAsInt(),b.get("z").getAsInt()+s.get("z").getAsInt());
        if (!w.getBlockState(stand).isAir() || !w.getBlockState(stand.up()).isAir() || !w.getBlockState(stand.down()).isSolidBlock(w, stand.down()))
          throw new IllegalArgumentException("Clear the bakery workstation standing space");
        assigned = true;
        if (!stand.isWithinDistance(staff.getPos(), 3)) {
          if (!commit) WorkerEngine.go(staff, stand);
          throw new IllegalArgumentException("Baker walking to bread workstation; supplies untouched");
        }
      }
    }
    if (BakeryBatchRecipe.supports(order.get("service").getAsString())) {
      boolean oven=false;
      for(var p:BlockPos.iterate(at.add(-4,-2,-4),at.add(4,2,4)))
        if(w.isChunkLoaded(p)&&w.getBlockState(p).isOf(net.minecraft.block.Blocks.SMOKER))oven=true;
      if(!oven)throw new IllegalArgumentException("Restore/load a smoker within four blocks of the assigned bakery workstation");
    }
    if (!assigned) throw new IllegalArgumentException("Assign the Baker to a completed bakery workstation");
  }
  private BakerService() {}
}
