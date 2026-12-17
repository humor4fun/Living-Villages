package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Actual production lifecycle, native component/region IO and independently reopened WALs.
 * Authored coverage only until the master admits this native server suite.
 */
public class HouseholdPantryGameTests implements FabricGameTest {
  interface Scenario {void run(Fixture f)throws Exception;}
  record Fixture(TestContext c,ServerWorld w,JsonObject town,WorkerEntity first,WorkerEntity second,
      BlockPos source,BlockPos pantry,BlockPos other,JsonObject one,JsonObject two){}
  static void at(WorkerEntity worker,BlockPos store){worker.refreshPositionAndAngles(store.getX()+1.5,store.getY(),store.getZ()+.5,0,0);}
  static JsonObject building(String file,BlockPos at,boolean station){
    var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",at.getX());b.addProperty("y",at.getY());b.addProperty("z",at.getZ());b.add("beds",JsonParser.parseString("[{\"x\":0,\"y\":0,\"z\":2}]").getAsJsonArray());
    b.add("workplaces",station?JsonParser.parseString("[{\"slot\":0,\"role\":\"storekeeper\",\"station\":{\"x\":0,\"y\":0,\"z\":0},\"stationType\":\"minecraft:barrel\"}]").getAsJsonArray():new JsonArray());return b;
  }
  static void fixture(TestContext c,Scenario scenario){
    var w=c.getWorld();var base=c.getAbsolutePos(new BlockPos(2,3,2)).east(160000);var source=base;var pantry=base.east(20);var other=base.east(40);var station=base.south(6);var station2=other.south(6);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();for(int dx=-1;dx<=4;dx++)for(int dz=-1;dz<=1;dz++){var center=new ChunkPos(base);var cp=new ChunkPos(center.x+dx,center.z+dz);tickets.put(cp,w.getForcedChunks().contains(cp.toLong()));if(!tickets.get(cp))w.setChunkForced(cp.x,cp.z,true);}
    for(int x=-2;x<=44;x++)for(int z=-2;z<=10;z++){w.setBlockState(base.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(base.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(base.add(x,1,z),Blocks.AIR.getDefaultState());}
    for(var p:List.of(source,pantry,other,station,station2))w.setBlockState(p,Blocks.BARREL.getDefaultState());for(var p:List.of(station.south(2),station2.south(2)))w.setBlockState(p,Blocks.RED_BED.getDefaultState());
    var first=VillageEntities.WORKER.create(w);var second=VillageEntities.WORKER.create(w);first.role("storekeeper");second.role("storekeeper");at(first,source);at(second,source);
    first.work.putLong("station",station.asLong());second.work.putLong("station",station2.asLong());first.work.putString("stationType","minecraft:barrel");second.work.putString("stationType","minecraft:barrel");
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Pantry native fixture");town.addProperty("builder","");town.addProperty("x",base.getX());town.addProperty("y",base.getY());town.addProperty("z",base.getZ());var buildings=new JsonArray();buildings.add(building("cottage--pantry-fixture-a",station,true));buildings.add(building("cottage--pantry-fixture-b",station2,true));town.add("completed",buildings);
    var residents=new JsonArray();for(var worker:List.of(first,second)){var r=new JsonObject();r.addProperty("uuid",worker.getUuidAsString());r.addProperty("role","storekeeper");r.addProperty("bed",(worker==first?station:station2).south(2).asLong());r.addProperty("slot",(worker==first?"cottage--pantry-fixture-a":"cottage--pantry-fixture-b")+":0");residents.add(r);}town.add("residents",residents);var stores=new JsonArray();stores.add(source.asLong());town.add("stores",stores);
    var spawned=new boolean[]{false};var done=new boolean[]{false};Runnable cleanup=()->{if(done[0])return;done[0]=true;SettlementState.get(w).towns.remove(town);first.discard();second.discard();tickets.forEach((p,prior)->{if(!prior)w.setChunkForced(p.x,p.z,false);});};
    c.runAtEveryTick(()->{if(done[0])return;try{
      c.assertTrue(c.getTick()<180,"Bounded native entity tracking readiness");
      if(!spawned[0]){if(tickets.keySet().stream().anyMatch(p->!w.shouldTickEntity(p.getStartPos())||!w.getChunkManager().isTickingFutureReady(p.toLong())))return;c.assertTrue(w.spawnEntity(first)&&w.spawnEntity(second),"Real Storekeepers spawn");spawned[0]=true;return;}
      if(w.getEntity(first.getUuid())!=first||w.getEntity(second.getUuid())!=second)return;
      SettlementState.get(w).towns.add(town);
      var one=HouseholdPantries.assign(w,town,residents.get(0).getAsJsonObject(),pantry,"player-approval");var two=HouseholdPantries.assign(w,town,residents.get(1).getAsJsonObject(),other,"player-approval");HouseholdPantries.target(w,town,one.get("id").getAsString(),"minecraft:bread",8);HouseholdPantries.target(w,town,two.get("id").getAsString(),"minecraft:bread",8);
      scenario.run(new Fixture(c,w,town,first,second,source,pantry,other,one,two));cleanup.run();c.complete();
    }catch(Exception ex){cleanup.run();throw new RuntimeException(ex);}catch(Error ex){cleanup.run();throw ex;}});
  }
  static ItemStack food(){var food=new ItemStack(Items.BREAD,8);food.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Family keepsake bread"));food.set(DataComponentTypes.LORE,new LoreComponent(List.of(Text.literal("Native original lore"))));var data=new NbtCompound();data.putUuid("householdOwner",UUID.fromString("b25bdc2c-34ba-482d-8cef-f65f5ba8307e"));var nested=new NbtCompound();nested.putLong("foreign-component-data",987654321L);data.put("opaque",nested);food.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return food;}
  static void pump(Fixture f)throws Exception {for(int n=0;n<10;n++){var j=ServiceCustody.journal(f.w);for(String id:new TreeSet<>(j.ids())){var r=j.get(id);if(r!=null&&PantryCustody.is(r)&&r.getString("village").equals(f.town.get("id").getAsString()))PantryCustody.reconcile(f.w,id,r);}}}
  @SuppressWarnings("unchecked") static CustodyJournal reopen(ServerWorld w)throws Exception {
    var field=ServiceCustody.class.getDeclaredField("JOURNALS");field.setAccessible(true);((Map<ServerWorld,CustodyJournal>)field.get(null)).remove(w);return ServiceCustody.journal(w);
  }
  static void settleCollected(Fixture f,String id)throws Exception {var j=ServiceCustody.journal(f.w);var r=j.get(id);if(r==null)return;RouteEntityIO.persist(f.w,f.first,(n,a)->{});r.putBoolean("settled",true);j.put(id,r);new PantryCustody(f.w,id,j).retire(r);}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-contention",tickLimit=400)
  public void pantryTwoHouseholdsSharedSourcePhysicalPackAndMetadataDelivery(TestContext c){fixture(c,f->{
    var input=NativeInventories.at(f.w,f.source);input.setStack(0,food());var raw=food().encode(f.w.getRegistryManager());
    at(f.first,f.source.west(10));HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(input.getStack(0).getCount()==8,"Must walk to source before pickup");
    at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);HouseholdPantries.step(f.w,f.town,f.second);c.assertTrue(input.getStack(0).isEmpty(),"Only first household debits shared real food");
    pump(f);c.assertTrue(f.first.pack().getStack(0).encode(f.w.getRegistryManager()).equals(raw),"Native carried pack owns exact UUID/name/lore/opaque metadata");c.assertTrue(f.second.pack().isEmpty(),"Second household cannot reserve/consume same food");
    at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(NativeInventories.at(f.w,f.pantry).isEmpty(),"Food cannot appear before walking to pantry");
    at(f.first,f.pantry);HouseholdPantries.step(f.w,f.town,f.first);pump(f);var out=NativeInventories.at(f.w,f.pantry);c.assertTrue(out.getStack(0).encode(f.w.getRegistryManager()).equals(raw),"Exact native food delivered physically");
    var saved=NativeStoreCustody.persist(f.w,f.pantry);CustodyGameTests.reloadParticipant(f.w,f.pantry,saved);reopen(f.w);pump(f);var taken=NativeInventories.at(f.w,f.pantry).removeStack(0);pump(f);pump(f);c.assertTrue(taken.encode(f.w.getRegistryManager()).equals(raw)&&NativeInventories.at(f.w,f.pantry).isEmpty()&&f.first.pack().isEmpty(),"Third-recipient collection plus multiple fresh-WAL recoveries never duplicate/refund");
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-endpoints",tickLimit=400)
  public void pantryFullUnloadedBlockedDestroyedAndLoweredTargetsRetainPaidFood(TestContext c){fixture(c,f->{
    NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);var out=NativeInventories.at(f.w,f.pantry);for(int n=0;n<27;n++)out.setStack(n,new ItemStack(Items.STONE,64));at(f.first,f.pantry);HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(f.first.pack().getStack(0).getCount()==8,"Full pantry retains actual carried food");
    long original=f.one.get("at").getAsLong();var unloaded=f.pantry.east(2000000);c.assertTrue(!f.w.isChunkLoaded(unloaded),"Actual native unloaded endpoint fixture");f.one.addProperty("at",unloaded.asLong());HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(f.first.pack().getStack(0).getCount()==8,"Unloaded stock is unknown, never consumed/refunded");f.one.addProperty("at",original);
    out.clear();for(var d:Direction.Type.HORIZONTAL)f.w.setBlockState(f.pantry.offset(d),Blocks.STONE.getDefaultState());HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(f.first.pack().getStack(0).getCount()==8,"Blocked pantry retains native food");for(var d:Direction.Type.HORIZONTAL)f.w.setBlockState(f.pantry.offset(d),Blocks.AIR.getDefaultState());
    HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",0);at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);c.assertTrue(NativeInventories.at(f.w,f.source).getStack(0).getCount()==8&&out.isEmpty(),"Lowered target returns paid native food");
    HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",8);HouseholdPantries.step(f.w,f.town,f.first);pump(f);f.w.setBlockState(f.pantry,Blocks.AIR.getDefaultState());f.w.setBlockState(f.pantry,Blocks.BARREL.getDefaultState());HouseholdPantries.step(f.w,f.town,f.first);pump(f);c.assertTrue(NativeInventories.at(f.w,f.pantry).isEmpty()&&NativeInventories.at(f.w,f.source).getStack(0).getCount()==8,"Replacement pantry incarnation is never silently claimed; real cargo returns");
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-rehousing",tickLimit=400)
  public void pantryRehousingPlayerEditsAndStaffLossClearRequestsWithoutLostOwedCustody(TestContext c){fixture(c,f->{
    var input=NativeInventories.at(f.w,f.source);input.setStack(0,food());at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);
    var original=f.first.pack().removeStack(0);f.first.pack().setStack(0,new ItemStack(Items.CARROT,5));HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(f.first.pack().getStack(0).isOf(Items.CARROT)&&f.first.pack().getStack(0).getCount()==5,"Edited pack contents are preserved without overwrite");f.first.pack().setStack(0,original);
    // Move the original household to the second completed home, keeping actual staff housed.
    var resident=f.town.getAsJsonArray("residents").get(0).getAsJsonObject();resident.addProperty("bed",f.town.getAsJsonArray("residents").get(1).getAsJsonObject().get("bed").getAsLong());HouseholdPantries.step(f.w,f.town,f.first);pump(f);c.assertTrue(f.one.get("retired").getAsBoolean()&&f.one.getAsJsonArray("targets").isEmpty()&&input.getStack(0).getCount()==8,"Rehousing clears obsolete requests and returns the original food");
    // Raw paid native pickup with temporary real staff loss retains WAL payload.
    String id=PantryCustody.begin(f.w,f.town,f.two.get("id").getAsString(),f.two.get("home").getAsString(),f.first,f.source,0,f.other,0,true,false,null);var j=ServiceCustody.journal(f.w);var adapter=new PantryCustody(f.w,id,j);NativeCustody.recover(id,j.get(id),false,j::put,adapter);f.first.setHealth(0);
    try{NativeCustody.recover(id,j.get(id),false,j::put,adapter);throw new AssertionError("Dead staff cannot admit food");}catch(IOException expected){c.assertTrue(j.get(id).contains("payload")&&input.getStack(0).isEmpty(),"Owed exact food stays in WAL while staff unavailable");}
    f.first.setHealth(20);pump(f);c.assertTrue(f.first.pack().getStack(0).getCount()==8,"Original staff recovery receives original owed food once");f.first.pack().removeStack(0);settleCollected(f,id);
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-stale-town",tickLimit=400)
  public void pantryPaidPickupRecoversMissingTownProjectionAndReturnsOriginalFood(TestContext c){fixture(c,f->{
    NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);
    String pantryId=f.one.get("id").getAsString();HouseholdPantries.rows(f.town).remove(f.one);reopen(f.w);
    HouseholdPantries.step(f.w,f.town,f.first);pump(f);var recovered=HouseholdPantries.row(f.town,pantryId);
    c.assertTrue(recovered.get("retired").getAsBoolean()&&recovered.getAsJsonArray("targets").isEmpty(),"Paid WAL restores original stable approval as retired; stale JSON never grants another debit");
    c.assertTrue(NativeInventories.at(f.w,f.source).getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager()))&&f.first.pack().isEmpty(),"Missing town projection returns the actual paid native cargo once");pump(f);pump(f);
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-entity-io",tickLimit=1000)
  public void pantryEntityAdmissionEveryIoBoundaryKeepsNativeFoodPrivateUntilProofAndRecoversFreshWal(TestContext c){fixture(c,f->{
    for(String boundary:List.of("entity-write","entity-sync","entity-directory-force","entity-read"))for(boolean after:List.of(false,true)){
      var input=NativeInventories.at(f.w,f.source);input.setStack(0,food());at(f.first,f.source);String id=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,true,false,null);var j=ServiceCustody.journal(f.w);var clean=new PantryCustody(f.w,id,j);NativeCustody.recover(id,j.get(id),false,j::put,clean);
      var failing=new PantryCustody(f.w,id,j,(name,post)->{if(name.equals(boundary)&&post==after)throw new IOException("injected pantry "+name);});
      try{NativeCustody.recover(id,j.get(id),false,j::put,failing);throw new AssertionError("Expected checked admission failure");}catch(IOException expected){c.assertTrue(f.first.pack().isEmpty(),"Unproved food never exposed through actual staff pack at "+boundary+"/"+after);}
      // Read the actual saved native entity image (not an expected clone) and
      // deserialize its complete pack/receipt, then reopen a new checked WAL.
      var saved=RouteGameTests.savedActor(c,f.first);f.first.readNbt(saved.copy());j=reopen(f.w);clean=new PantryCustody(f.w,id,j);for(int n=0;n<5&&!NativeCustody.terminal(j.get(id));n++)NativeCustody.recover(id,j.get(id),false,j::put,clean);
      c.assertTrue(f.first.pack().getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Fresh native recovery preserves full original food metadata exactly once");
      var taken=f.first.pack().removeStack(0);for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,clean);c.assertTrue(f.first.pack().isEmpty()&&input.getStack(0).isEmpty()&&taken.getCount()==8,"Repeated recovery after player pickup never issues another native stack");settleCollected(f,id);
    }
  });}
}
