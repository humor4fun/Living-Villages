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
}
