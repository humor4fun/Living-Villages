package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class SupplyGraphGameTests implements FabricGameTest {
  private static JsonObject town(String id){var t=new JsonObject();t.addProperty("id",id);t.addProperty("name",id);t.add("completed",new JsonArray());t.add("residents",new JsonArray());t.addProperty("builder","");return t;}
  private static JsonObject building(String file,BlockPos at){var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",at.getX());b.addProperty("y",at.getY());b.addProperty("z",at.getZ());b.add("beds",new JsonArray());b.add("workplaces",new JsonArray());return b;}
  private static void resident(JsonObject town,WorkerEntity worker,String role){var r=new JsonObject();r.addProperty("uuid",worker.getUuidAsString());r.addProperty("role",role);town.getAsJsonArray("residents").add(r);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeGraphCountsOnlyThisTownAndRechecksBrokenEquipmentWithoutSpendingItems(TestContext context){
    var world=context.getWorld();var at=context.getAbsolutePos(new BlockPos(1,2,1));world.setBlockState(at,Blocks.BREWING_STAND.getDefaultState());
    var alpha=town("graph-alpha");var beta=town("graph-beta");
    // An old full snapshot remains inspectable even if its original layout file retired.
    var clinic=building("doctor--retired_full_snapshot.json.gz",at);var slot=new JsonObject();slot.addProperty("role","healer");slot.addProperty("stationType","minecraft:brewing_stand");var local=new JsonObject();local.addProperty("x",0);local.addProperty("y",0);local.addProperty("z",0);slot.add("station",local);clinic.getAsJsonArray("workplaces").add(slot);alpha.getAsJsonArray("completed").add(clinic);
    alpha.addProperty("project",NativeCatalog.find("bakery",null).get("file").getAsString());
    var healer=VillageEntities.WORKER.create(world);context.assertTrue(healer!=null,"Create native Healer");healer.role("healer");healer.refreshPositionAndAngles(at.getX()+1,at.getY(),at.getZ(),0,0);healer.work.putLong("station",at.asLong());healer.work.putString("stationType","minecraft:brewing_stand");world.spawnEntity(healer);resident(alpha,healer,"healer");alpha.getAsJsonArray("residents").get(0).getAsJsonObject().addProperty("slot",clinic.get("file").getAsString()+":0");
    var baker=VillageEntities.WORKER.create(world);context.assertTrue(baker!=null,"Create native Baker");baker.role("baker");baker.refreshPositionAndAngles(at.getX()+2,at.getY(),at.getZ(),0,0);world.spawnEntity(baker);resident(beta,baker,"baker");
    healer.pack().setStack(0,new ItemStack(Items.WHEAT,5));var keepsake=new ItemStack(Items.DIAMOND_AXE);keepsake.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,Text.literal("Family axe"));keepsake.setDamage(7);healer.pack().setStack(1,keepsake);String saved=alpha.toString();
    for(var t:java.util.List.of(alpha,beta)){t.addProperty("x",at.getX());t.addProperty("y",at.getY());t.addProperty("z",at.getZ());}
    beta.addProperty("x",at.getX()+2);saved=alpha.toString();
    var state=SettlementState.get(world);state.towns.add(alpha);state.towns.add(beta);
    var player=context.createMockCreativeServerPlayerInWorld();player.refreshPositionAndAngles(at.getX()+2,at.getY(),at.getZ(),0,0);
    try{
      context.assertTrue(VillageSupplyUI.boundTown(player,"graph-alpha")==alpha,"Bound graph navigation retains Alpha even when Beta is nearer");
      player.refreshPositionAndAngles(at.getX()+300,at.getY(),at.getZ(),0,0);boolean outOfRange=false;try{VillageSupplyUI.boundTown(player,"graph-alpha");}catch(IllegalArgumentException expected){outOfRange=true;}
      context.assertTrue(outOfRange,"Moving away rejects the selected town instead of switching counts");
    }finally{player.discard();state.towns.remove(alpha);state.towns.remove(beta);}

    var a=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,alpha),SettlementSupplyGraph.graph());var b=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,beta),SettlementSupplyGraph.graph());
    context.assertEquals(a.getAsJsonObject("role:healer").get("count").getAsInt(),1,"Alpha has one Healer");context.assertEquals(b.getAsJsonObject("role:healer").get("count").getAsInt(),0,"A nearby foreign Healer is not Beta capacity");context.assertEquals(b.getAsJsonObject("role:baker").get("count").getAsInt(),1,"Beta retains its own Baker");
    context.assertEquals(a.getAsJsonObject("service:clinic").get("operational").getAsInt(),1,"An attended intact full-snapshot clinic is operational");context.assertEquals(a.getAsJsonObject("role:healer").get("operational").getAsInt(),1,"Clinic and trade observations do not count the same Healer twice");context.assertEquals(a.getAsJsonObject("building:bakery").get("count").getAsInt(),0,"An unfinished bakery is not completed capacity");
    context.assertEquals(healer.pack().getStack(0).getCount(),5,"Inspection never spends supplies");context.assertTrue(ItemStack.areItemsAndComponentsEqual(healer.pack().getStack(1),keepsake),"Named damaged equipment stays intact");context.assertEquals(alpha.toString(),saved,"Inspection never rewrites a saved full snapshot or project");
    world.setBlockState(at,Blocks.AIR.getDefaultState());var broken=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,alpha),SettlementSupplyGraph.graph());context.assertEquals(broken.getAsJsonObject("service:clinic").get("operational").getAsInt(),0,"Destroyed equipment removes operational readiness");healer.discard();baker.discard();context.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void newlyEnqueuedDepotOrderExcludesCachedFieldDutyWithoutInspectionWrites(TestContext context) {
    var world=context.getWorld();
    var at=context.getAbsolutePos(new BlockPos(1,2,1));
    var town=town("graph-reservation");
    var farmer=VillageEntities.WORKER.create(world);
    context.assertTrue(farmer!=null,"Create native Farmer");
    farmer.role("farmer");
    farmer.refreshPositionAndAngles(at.getX(),at.getY(),at.getZ(),0,0);
    farmer.work.putString("status","Planting supplied crops");
    farmer.work.putLong("site",at.asLong());
    farmer.work.putLong("store",at.add(2,0,0).asLong());
    farmer.pack().setStack(0,new ItemStack(Items.IRON_HOE));
    farmer.pack().setStack(1,new ItemStack(Items.WHEAT,7));
    world.spawnEntity(farmer);
    resident(town,farmer,"farmer");
    var stores=new JsonArray();stores.add(at.add(4,0,0).asLong());town.add("stores",stores);
    var state=SettlementState.get(world);
    var previousOrders=state.serviceOrders.deepCopy();
    long previousTime=world.getTimeOfDay();
    try {
      world.setTimeOfDay(2000);
      var unsupported=new JsonObject();unsupported.addProperty("version",99);unsupported.addProperty("staff",farmer.getUuidAsString());unsupported.addProperty("state","queued");unsupported.addProperty("opaque","preserve this unsupported journal");state.serviceOrders.add(unsupported);
      var initial=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,town),SettlementSupplyGraph.graph());
      context.assertEquals(initial.getAsJsonObject("service:work:farmer").get("operational").getAsInt(),1,"Unsupported raw journal does not reserve staff");
      // Enqueue synchronously; do not run WorkerEngine or ServiceEngine before inspection.
      var order=ServiceEngine.enqueue(world,town,farmer,0);
      String journals=state.serviceOrders.toString(),saved=town.toString(),work=farmer.work.toString();
      var report=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,town),SettlementSupplyGraph.graph());
      context.assertEquals(farmer.work.getString("status"),"Planting supplied crops","Cached status still predates enqueue");
      context.assertEquals(report.getAsJsonObject("role:farmer").get("count").getAsInt(),1,"Reserved staff remains counted");
      context.assertEquals(report.getAsJsonObject("role:farmer").get("loaded").getAsInt(),1,"Reserved staff remains loaded");
      context.assertEquals(report.getAsJsonObject("service:work:farmer").get("operational").getAsInt(),0,"Reservation immediately prohibits field readiness");
      context.assertTrue(report.getAsJsonObject("service:work:farmer").get("shortages").toString().contains("depot delivery"),"Explain the live reservation");
      context.assertEquals(state.serviceOrders.toString(),journals,"Inspection preserves all raw service journals");
      context.assertEquals(town.toString(),saved,"Inspection preserves town records");
      context.assertEquals(farmer.work.toString(),work,"Inspection does not refresh cached worker status");
      context.assertEquals(farmer.pack().getStack(1).getCount(),7,"Inspection preserves real pack stock");
      for(String status:java.util.List.of("waiting","working","prepared","completed","cancelled","paused")) {
        order.addProperty("state",status);journals=state.serviceOrders.toString();
        var observed=SettlementSupplyGraph.evaluate(SettlementSupplyGraph.observe(world,town),SettlementSupplyGraph.graph());
        context.assertEquals(observed.getAsJsonObject("service:work:farmer").get("operational").getAsInt(),ServiceOrders.TERMINAL.contains(status)?1:0,"Mirror native reservation state "+status);
        context.assertEquals(state.serviceOrders.toString(),journals,"Inspection preserves "+status+" journal");
      }
    } finally {
      state.serviceOrders=previousOrders;
      world.setTimeOfDay(previousTime);
      farmer.discard();
    }
    context.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void unloadedOwnedPackAloneMakesStockALowerBound(TestContext context) {
    var town=town("graph-unloaded-pack");
    var resident=new JsonObject();resident.addProperty("uuid",java.util.UUID.randomUUID().toString());resident.addProperty("role","farmer");town.getAsJsonArray("residents").add(resident);
    String saved=town.toString();
    var snapshot=SettlementSupplyGraph.observe(context.getWorld(),town);
    var report=SettlementSupplyGraph.evaluate(snapshot,SettlementSupplyGraph.graph());
    context.assertTrue(snapshot.get("resourceSurveyLimited").getAsBoolean(),"Unknown pack alone makes stock survey incomplete");
    context.assertEquals(report.getAsJsonObject("role:farmer").get("count").getAsInt(),1,"Keep recorded unloaded staff");
    context.assertEquals(report.getAsJsonObject("role:farmer").get("loaded").getAsInt(),0,"Do not force-load staff");
    context.assertEquals(report.getAsJsonObject("resource:minecraft:wheat").get("count").getAsInt(),0,"Do not invent unloaded stock");
    context.assertTrue(report.getAsJsonObject("resource:minecraft:wheat").get("shortages").toString().contains("lower bounds"),"Warn that totals are lower bounds");
    context.assertEquals(town.toString(),saved,"Inspection preserves unloaded roster");
    context.complete();
  }

}
