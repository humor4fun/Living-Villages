package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Production is attended; native consumables alone grant patient effects. */
final class HerbalistService {
  record Site(BlockPos at,BlockPos stand){}
  static BlockPos absolute(JsonObject b,JsonObject p){return new BlockPos(b.get("x").getAsInt()+p.get("x").getAsInt(),b.get("y").getAsInt()+p.get("y").getAsInt(),b.get("z").getAsInt()+p.get("z").getAsInt());}
  static Site site(ServerWorld w,JsonObject town,WorkerEntity staff){
    if(!staff.isAlive()||!staff.role().equals("herbalist")||!FarmerOrders.housed(w,town,staff))throw new IllegalArgumentException("Herbalist needs a loaded intact assigned home bed");
    var resident=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("uuid").getAsString().equals(staff.getUuidAsString())).findFirst().orElseThrow();
    for(var raw:town.getAsJsonArray("completed")){
      var b=raw.getAsJsonObject();String file=b.get("file").getAsString();var row=NativeCatalog.byFile(file);
      if(!Set.of("doctor","greenhouse").contains(row.get("id").getAsString()))continue;
      var template=NativeCatalog.template(row);if(!b.has("herbalSites")&&!template.has("herbalSites"))continue;
      var facts=b.has("herbalSites")?b.getAsJsonArray("herbalSites"):template.getAsJsonArray("herbalSites");
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):template.getAsJsonArray("workplaces");
      for(var value:slots){var s=value.getAsJsonObject();
        if(!s.get("role").getAsString().equals("herbalist")||!resident.has("slot")||!resident.get("slot").getAsString().equals(file+":"+s.get("slot").getAsString()))continue;
        var fact=facts.asList().stream().map(JsonElement::getAsJsonObject).filter(f->f.get("slot").getAsString().equals(s.get("slot").getAsString())).findFirst().orElseThrow(()->new IllegalArgumentException("Assign an herb clinic herb room or greenhouse; legacy layouts stay intact"));
        var at=absolute(b,s.getAsJsonObject("station"));var stand=absolute(b,s);
        if(!w.isChunkLoaded(at)||!Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))throw new IllegalArgumentException("Restore/load Herbalist preparation fixture");
        for(var cell:fact.getAsJsonArray("shell")){var p=absolute(b,cell.getAsJsonObject());if(!w.isChunkLoaded(p)||w.getBlockState(p).isAir())throw new IllegalArgumentException("Restore/load original herb room floor, walls and ceiling");}
        if(!w.getBlockState(stand).isAir()||!w.getBlockState(stand.up()).isAir()||!w.getBlockState(stand.down()).isSolidBlock(w,stand.down()))throw new IllegalArgumentException("Clear Herbalist workstation standing space");
        return new Site(at,stand);
      }
    }throw new IllegalArgumentException("Assign Herbalist to an intact herb clinic herb room or greenhouse");
  }
  static BlockPos clinic(ServerWorld w,JsonObject town,BlockPos destination){
    if(!StorekeeperService.publicStores(town).contains(destination))throw new IllegalArgumentException("Explicitly link the clinic output as a public store");
    for(var raw:town.getAsJsonArray("completed")){var b=raw.getAsJsonObject();if(!b.get("file").getAsString().startsWith("doctor--"))continue;
      var template=NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString()));
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):template.getAsJsonArray("workplaces");
      for(var value:slots){var s=value.getAsJsonObject();if(!s.get("role").getAsString().equals("healer"))continue;var at=absolute(b,s.getAsJsonObject("station"));
        if(!w.isChunkLoaded(at)||!at.isWithinDistance(destination,8)||!Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))continue;
        for(var r:town.getAsJsonArray("residents")){var entity=w.getEntity(UUID.fromString(r.getAsJsonObject().get("uuid").getAsString()));if(entity instanceof WorkerEntity healer&&healer.isAlive()&&healer.role().equals("healer")&&at.isWithinDistance(healer.getPos(),8))return at;}
      }
    }throw new IllegalArgumentException("Clinic store must be within eight blocks of an intact treatment station attended by a living Healer");
  }
  static void ready(ServerWorld w,JsonObject order,boolean commit){
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").equals(order.get("village"))).findFirst().orElseThrow();
    NativeFactions.requireFriendly(town);
    var staff=(WorkerEntity)w.getEntity(UUID.fromString(order.get("staff").getAsString()));var site=site(w,town,staff);
    clinic(w,town,BlockPos.fromLong(order.get("destination").getAsLong()));
    if(!site.stand().isWithinDistance(staff.getPos(),3)){if(!commit)WorkerEngine.go(staff,site.stand());throw new IllegalArgumentException("Herbalist walking to preparation station; supplies untouched");}
    ServiceEngine.store(w,BlockPos.fromLong(order.get("source").getAsLong()),staff);
    ServiceEngine.store(w,BlockPos.fromLong(order.get("destination").getAsLong()),staff);
  }
  private HerbalistService(){}
}
