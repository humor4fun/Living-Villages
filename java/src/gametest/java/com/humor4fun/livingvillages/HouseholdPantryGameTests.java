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
  private static final java.util.concurrent.atomic.AtomicInteger FIXTURE_REGION=new java.util.concurrent.atomic.AtomicInteger();
  interface Scenario {void run(Fixture f)throws Exception;}
  record Fixture(TestContext c,ServerWorld w,JsonObject town,WorkerEntity first,WorkerEntity second,
      BlockPos source,BlockPos pantry,BlockPos other,JsonObject one,JsonObject two){}
  static void at(WorkerEntity worker,BlockPos store){worker.refreshPositionAndAngles(store.getX()+1.5,store.getY(),store.getZ()+.5,0,0);}
  static JsonObject building(String file,BlockPos at,boolean station){
    var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",at.getX());b.addProperty("y",at.getY());b.addProperty("z",at.getZ());b.addProperty("w",1);b.addProperty("h",2);b.addProperty("d",4);b.add("stocked",new JsonArray());b.add("beds",JsonParser.parseString("[{\"x\":0,\"y\":0,\"z\":2}]").getAsJsonArray());
    b.add("workplaces",station?JsonParser.parseString("[{\"slot\":0,\"role\":\"storekeeper\",\"station\":{\"x\":0,\"y\":0,\"z\":0},\"stationType\":\"minecraft:barrel\"}]").getAsJsonArray():new JsonArray());return b;
  }
  interface AsyncScenario {void run(Fixture f,Runnable cleanup)throws Exception;}
  static void fixture(TestContext c,Scenario scenario){asyncFixture(c,(f,cleanup)->{scenario.run(f);cleanup.run();c.complete();},false);}
  static JsonObject readinessPosition(BlockPos at){
    var p=new JsonObject();p.addProperty("x",at.getX());p.addProperty("y",at.getY());p.addProperty("z",at.getZ());return p;
  }
  static JsonObject readinessObservation(TestContext c,ServerWorld w,BlockPos origin,BlockPos base,int region,
      Map<ChunkPos,Boolean> tickets,WorkerEntity first,WorkerEntity second,boolean spawned,boolean ready,long startedNanos){
    var n=new JsonObject();n.addProperty("fixtureRegion",region);n.add("testOrigin",readinessPosition(origin));n.add("base",readinessPosition(base));
    n.addProperty("gameTestTick",c.getTick());n.addProperty("worldTick",w.getTime());n.addProperty("dayTime",w.getTimeOfDay());
    // The logger prefix supplies wall-clock chronology; nanoTime supplies elapsed wall duration.
    n.addProperty("elapsedWallNanos",System.nanoTime()-startedNanos);n.addProperty("phase",ready?"scenario":spawned?"entity-index":"chunk-ticking");
    n.addProperty("spawnIssued",spawned);n.addProperty("firstUuid",first.getUuidAsString());n.addProperty("secondUuid",second.getUuidAsString());
    n.addProperty("firstSameActor",w.getEntity(first.getUuid())==first);n.addProperty("secondSameActor",w.getEntity(second.getUuid())==second);
    var chunks=new JsonArray();tickets.forEach((pos,prior)->{
      var row=new JsonObject();row.addProperty("x",pos.x);row.addProperty("z",pos.z);row.add("probe",readinessPosition(pos.getStartPos()));
      row.addProperty("priorForced",prior);row.addProperty("forcedNow",w.getForcedChunks().contains(pos.toLong()));
      row.addProperty("loaded",w.isChunkLoaded(pos.getStartPos()));row.addProperty("shouldTickEntity",w.shouldTickEntity(pos.getStartPos()));
      row.addProperty("tickingFutureReady",w.getChunkManager().isTickingFutureReady(pos.toLong()));chunks.add(row);
    });n.add("chunks",chunks);return n;
  }
  static void sampleReadiness(TestContext c,ServerWorld w,BlockPos origin,BlockPos base,int region,
      Map<ChunkPos,Boolean> tickets,WorkerEntity first,WorkerEntity second,boolean spawned,boolean ready,long startedNanos,Set<Long> sampled){
    long tick=c.getTick();if(!(tick==0||tick==1||tick==20||tick==60||tick==120||tick==179)||!sampled.add(tick))return;
    try{LivingVillages.LOGGER.info("Pantry readiness observation {}",readinessObservation(c,w,origin,base,region,tickets,first,second,spawned,ready,startedNanos));}
    catch(RuntimeException diagnostic){LivingVillages.LOGGER.error("Pantry readiness observation unavailable at region {} tick {}",region,tick);}
  }
  static void asyncFixture(TestContext c,AsyncScenario scenario,boolean journey){
    // A fixture clears57blocks and forces6chunk columns; native test origins may
    // be only13blocks apart. Independent regions prevent cross-case block/ticket edits.
    var w=c.getWorld();long previousTime=w.getTimeOfDay();int region=FIXTURE_REGION.getAndIncrement();var base=c.getAbsolutePos(new BlockPos(2,3,2)).east(160000+1024*region);var source=base;var pantry=base.east(20);var other=base.east(40);var station=base.south(6);var station2=other.south(6);
    var origin=c.getAbsolutePos(new BlockPos(0,0,0));long startedNanos=System.nanoTime();var sampled=new HashSet<Long>();
    var acquired=new LinkedHashSet<ChunkPos>();var earlyActors=new ArrayList<WorkerEntity>();var registeredCleanup=new Runnable[1];
    try {
    if(journey)w.setTimeOfDay(2000);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();for(int dx=-1;dx<=4;dx++)for(int dz=-1;dz<=1;dz++){var center=new ChunkPos(base);var cp=new ChunkPos(center.x+dx,center.z+dz);tickets.put(cp,w.getForcedChunks().contains(cp.toLong()));}
    NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
    NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
    var first=VillageEntities.WORKER.create(w);earlyActors.add(first);var second=VillageEntities.WORKER.create(w);earlyActors.add(second);first.role("storekeeper");second.role("storekeeper");at(first,journey?source.west(8):source);at(second,source);
    first.work.putLong("station",station.asLong());second.work.putLong("station",station2.asLong());first.work.putString("stationType","minecraft:barrel");second.work.putString("stationType","minecraft:barrel");
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Pantry native fixture");town.addProperty("builder","");town.addProperty("x",base.getX());town.addProperty("y",base.getY());town.addProperty("z",base.getZ());town.addProperty("last",w.getTime());town.addProperty("age",0L);town.addProperty("bank",0L);town.addProperty("paused",true);town.addProperty("blocked",true);town.addProperty("workersPaused",false);town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.add("credit",new JsonObject());var buildings=new JsonArray();buildings.add(building("cottage--pantry-fixture-a",station,true));buildings.add(building("cottage--pantry-fixture-b",station2,true));town.add("completed",buildings);
    var residents=new JsonArray();for(var worker:List.of(first,second)){var r=new JsonObject();r.addProperty("uuid",worker.getUuidAsString());r.addProperty("role","storekeeper");r.addProperty("bed",(worker==first?station:station2).south(2).asLong());r.addProperty("slot",(worker==first?"cottage--pantry-fixture-a":"cottage--pantry-fixture-b")+":0");residents.add(r);}town.add("residents",residents);var stores=new JsonArray();stores.add(source.asLong());town.add("stores",stores);
    var spawned=new boolean[]{false};var ready=new boolean[]{false};var done=new boolean[]{false};Runnable cleanup=()->{if(done[0])return;done[0]=true;try{SettlementState.get(w).towns.asList().removeIf(raw->raw.getAsJsonObject().get("id").equals(town.get("id")));first.discard();second.discard();}finally{try{if(journey)w.setTimeOfDay(previousTime);}finally{acquired.forEach(p->w.setChunkForced(p.x,p.z,false));}}};registeredCleanup[0]=cleanup;
    sampleReadiness(c,w,origin,base,region,tickets,first,second,spawned[0],ready[0],startedNanos,sampled);
    c.runAtEveryTick(()->{if(done[0]||ready[0])return;try{
      sampleReadiness(c,w,origin,base,region,tickets,first,second,spawned[0],ready[0],startedNanos,sampled);
      c.assertTrue(c.getTick()<180,c.getTick()<180?"Bounded native entity tracking readiness":
          "Bounded native entity tracking readiness; phase="+(spawned[0]?"entity-index":"chunk-ticking")+
          "; ready="+tickets.keySet().stream().filter(p->w.shouldTickEntity(p.getStartPos())&&w.getChunkManager().isTickingFutureReady(p.toLong())).count()+"/"+tickets.size()+
          "; first="+(w.getEntity(first.getUuid())==first)+"; second="+(w.getEntity(second.getUuid())==second));
      if(!spawned[0]){
        if(tickets.keySet().stream().anyMatch(p->!w.shouldTickEntity(p.getStartPos())||!w.getChunkManager().isTickingFutureReady(p.toLong())))return;
        // Build participants only after every requested native chunk is ticking.
        // Early block writes synchronously load cold chunks before their ticking
        // futures settle, making readiness depend on chunk IO timing.
        for(int x=-12;x<=44;x++)for(int z=-2;z<=10;z++){w.setBlockState(base.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(base.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(base.add(x,1,z),Blocks.AIR.getDefaultState());}
        for(var p:List.of(source,pantry,other,station,station2))w.setBlockState(p,Blocks.BARREL.getDefaultState());for(var p:List.of(station.south(2),station2.south(2)))w.setBlockState(p,Blocks.RED_BED.getDefaultState());
        c.assertTrue(w.spawnEntity(first)&&w.spawnEntity(second),"Real Storekeepers spawn");spawned[0]=true;return;
      }
      if(w.getEntity(first.getUuid())!=first||w.getEntity(second.getUuid())!=second)return;
      SettlementPopulation.validate(town);c.assertTrue(buildings.asList().stream().allMatch(raw->raw.getAsJsonObject().get("w").getAsInt()>0&&raw.getAsJsonObject().get("h").getAsInt()>0&&raw.getAsJsonObject().get("d").getAsInt()>0),"Native fixture has complete positive saved footprints");SettlementState.get(w).towns.add(town);
      var one=HouseholdPantries.assign(w,town,residents.get(0).getAsJsonObject(),pantry,"player-approval");var two=HouseholdPantries.assign(w,town,residents.get(1).getAsJsonObject(),other,"player-approval");one=HouseholdPantries.row(town,one.get("id").getAsString());c.assertTrue(one==HouseholdPantries.row(town,one.get("id").getAsString())&&two==HouseholdPantries.row(town,two.get("id").getAsString()),"Fixture retains authoritative rows after assignment copy-on-write");HouseholdPantries.target(w,town,one.get("id").getAsString(),"minecraft:bread",8);HouseholdPantries.target(w,town,two.get("id").getAsString(),"minecraft:bread",8);
      ready[0]=true;scenario.run(new Fixture(c,w,town,first,second,source,pantry,other,one,two),cleanup);
    }catch(Exception|Error ex){
      try{LivingVillages.LOGGER.error("Pantry readiness final failure observation {}",readinessObservation(c,w,origin,base,region,tickets,first,second,spawned[0],ready[0],startedNanos));}
      catch(RuntimeException diagnostic){LivingVillages.LOGGER.error("Pantry readiness final observation unavailable at region {} tick {}",region,c.getTick());}
      LivingVillages.LOGGER.error("Pantry native fixture failed before cleanup",ex);cleanup.run();throw new RuntimeException(ex);}});
    } catch(RuntimeException|Error failure) {
      try {
        if(registeredCleanup[0]!=null)registeredCleanup[0].run();
        else try{for(var actor:earlyActors)if(actor!=null)actor.discard();}
          finally{try{if(journey)w.setTimeOfDay(previousTime);}finally{acquired.forEach(p->w.setChunkForced(p.x,p.z,false));}}
      } catch(RuntimeException|Error cleanupFailure){failure.addSuppressed(cleanupFailure);}
      throw failure;
    }
  }
  static ItemStack food(){var food=new ItemStack(Items.BREAD,8);food.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Family keepsake bread"));food.set(DataComponentTypes.LORE,new LoreComponent(List.of(Text.literal("Native original lore"))));var data=new NbtCompound();data.putUuid("householdOwner",UUID.fromString("b25bdc2c-34ba-482d-8cef-f65f5ba8307e"));var nested=new NbtCompound();nested.putLong("foreign-component-data",987654321L);data.put("opaque",nested);food.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(data));return food;}
  static void pump(Fixture f)throws Exception {
    for(int n=0;n<10;n++){
      var j=ServiceCustody.journal(f.w);
      for(String id:new TreeSet<>(j.ids())){
        var r=j.get(id);if(r==null||!PantryCustody.is(r)||!r.getString("village").equals(f.town.get("id").getAsString()))continue;
        // The registered scheduler rotates records. This bounded synchronous
        // helper instead visits every eligible child before retrying its parent.
        // Never turn the production ownership guard into a test-wide abort.
        if(PantryRecovery.awaitingDelegate(r,j))continue;
        PantryCustody.reconcile(f.w,id,r);
      }
    }
  }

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
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-surplus-floor",tickLimit=800)
  public void pantrySurplusChoosesSixBeforeOrAfterSixtyFourPreservingNativeMetadata(TestContext c){fixture(c,f->{
    HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);
    for(boolean reverse:new boolean[]{false,true}){
      var out=NativeInventories.at(f.w,f.source);out.clear();var pantry=NativeInventories.at(f.w,f.pantry);pantry.clear();var kept=food();kept.setCount(64);var six=food();six.setCount(6);var raw=six.encode(f.w.getRegistryManager());var keepRaw=kept.encode(f.w.getRegistryManager());int small=reverse?0:1;
      pantry.setStack(reverse?1:0,kept);pantry.setStack(small,six);HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",64);
      var plan=HouseholdPantries.next(f.w,f.town,f.one,f.first);c.assertTrue(plan.slot()==small&&plan.surplus(),"Planner selects actual6 excess regardless of slot order, never protected64");
      at(f.first,f.pantry);HouseholdPantries.step(f.w,f.town,f.first);pump(f);c.assertTrue(f.first.pack().getStack(0).encode(f.w.getRegistryManager()).equals(raw)&&pantry.getStack(reverse?1:0).encode(f.w.getRegistryManager()).equals(keepRaw),"Exact native six-stack carried; original protected64 unchanged");
      at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);var saved=NativeStoreCustody.persist(f.w,f.source);CustodyGameTests.reloadParticipant(f.w,f.source,saved);reopen(f.w);pump(f);pump(f);
      c.assertTrue(HouseholdPantries.counts(pantry).get("minecraft:bread")==64&&NativeInventories.at(f.w,f.source).getStack(0).encode(f.w.getRegistryManager()).equals(raw)&&f.first.pack().isEmpty(),"Physical return/reopened WAL preserve64 target+6 exact metadata without duplication");
      var collected=NativeInventories.at(f.w,f.source).removeStack(0);pump(f);c.assertTrue(collected.encode(f.w.getRegistryManager()).equals(raw)&&NativeInventories.at(f.w,f.source).isEmpty(),"External recipient never replays returned surplus");
    }
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-indivisible-surplus",tickLimit=600)
  public void pantryIndivisibleExcessRetainsFloorAndRetirementDrainsOriginalStacks(TestContext c){fixture(c,f->{
    NativeInventories.at(f.w,f.source).clear();HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",68);var pantry=NativeInventories.at(f.w,f.pantry);var large=food();large.setCount(64);var six=food();six.setCount(6);pantry.setStack(0,large);pantry.setStack(1,six);
    at(f.first,f.pantry);HouseholdPantries.step(f.w,f.town,f.first);c.assertTrue(f.first.pack().isEmpty()&&pantry.getStack(0).getCount()==64&&pantry.getStack(1).getCount()==6&&f.one.get("reason").getAsString().contains("Surplus retained"),"No whole stack fits2 excess: all70 stay put, no artificial shortage");
    HouseholdPantries.retire(f.w,f.town,f.one.get("id").getAsString());for(int n=0;n<2;n++){at(f.first,f.pantry);HouseholdPantries.step(f.w,f.town,f.first);pump(f);at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);}reopen(f.w);pump(f);pump(f);
    var out=NativeInventories.at(f.w,f.source);c.assertTrue(pantry.isEmpty()&&f.first.pack().isEmpty()&&HouseholdPantries.counts(out).get("minecraft:bread")==70&&out.getStack(0).encode(f.w.getRegistryManager()).equals(large.encode(f.w.getRegistryManager()))&&out.getStack(1).encode(f.w.getRegistryManager()).equals(six.encode(f.w.getRegistryManager())),"Retired zero returns both whole original native stacks exactly once");
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-surplus-debit-revalidation",tickLimit=600)
  public void pantrySurplusRevalidatesRaisedTargetAndPlayerStockAtIssuedWalDebit(TestContext c){fixture(c,f->{
    NativeInventories.at(f.w,f.source).clear();var pantry=NativeInventories.at(f.w,f.pantry);var large=food();large.setCount(64);var six=food();six.setCount(6);pantry.setStack(0,large);pantry.setStack(1,six);HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",64);c.assertTrue(HouseholdPantries.next(f.w,f.town,f.one,f.first).slot()==1,"Initial reservation would choose6");
    for(boolean targetChange:new boolean[]{true,false}){
      if(targetChange)HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",70);else{HouseholdPantries.target(f.w,f.town,f.one.get("id").getAsString(),"minecraft:bread",64);pantry.getStack(0).setCount(60);}
      at(f.first,f.pantry);boolean refused=false;try{PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.pantry,1,f.source,0,true,true,null);}catch(IOException ex){refused=ex.getMessage().contains("approved pantry stock retained");}
      c.assertTrue(refused&&pantry.getStack(1).getCount()==6&&f.first.pack().isEmpty(),"Final debit guard after issuance rejects stale target/stock plan without removing any original food");pump(f);reopen(f.w);pump(f);c.assertTrue(pantry.getStack(1).getCount()==6&&NativeInventories.at(f.w,f.source).isEmpty(),"Unpaid stale WAL abort/reopen never refunds or duplicates6");
    }
  });}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-capacity-compatibility",tickLimit=600)
  public void pantryTargetIncreasesRespectNativeSlotBudgetAndLegacyPaidCustodySurvivesReductions(TestContext c){fixture(c,f->{
    String id=f.one.get("id").getAsString();HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",1728);boolean refused=false;try{HouseholdPantries.target(f.w,f.town,id,"minecraft:apple",1);}catch(IllegalArgumentException ex){refused=ex.getMessage().contains("28 native stack slots");}c.assertTrue(refused&&f.one.getAsJsonArray("targets").size()==1,"Reject physically impossible increase without changing saved targets");
    HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",1664);HouseholdPantries.target(f.w,f.town,id,"minecraft:apple",64);c.assertTrue(HouseholdPantries.targetSlots(f.one.getAsJsonArray("targets"))==27,"Combined native27-slot target set accepted");HouseholdPantries.target(f.w,f.town,id,"minecraft:apple",0);HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",8);
    NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);var cargo=f.first.pack().getStack(0).encode(f.w.getRegistryManager());f.one.add("targets",JsonParser.parseString("[{\"item\":\"minecraft:bread\",\"count\":3456},{\"item\":\"minecraft:apple\",\"count\":3456}]").getAsJsonArray());HouseholdPantries.rows(f.town);HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",3000);refused=false;try{HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",3100);}catch(IllegalArgumentException ex){refused=true;}HouseholdPantries.target(f.w,f.town,id,"minecraft:apple",0);HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",1728);
    c.assertTrue(refused&&f.one.get("id").getAsString().equals(id)&&f.first.pack().getStack(0).encode(f.w.getRegistryManager()).equals(cargo),"Legacy oversized save remains readable and reducible; original household and paid metadata custody unchanged");HouseholdPantries.target(f.w,f.town,id,"minecraft:bread",0);at(f.first,f.source);HouseholdPantries.step(f.w,f.town,f.first);pump(f);c.assertTrue(f.first.pack().isEmpty()&&NativeInventories.at(f.w,f.source).getStack(0).encode(f.w.getRegistryManager()).equals(cargo),"Pending legacy food still returns through original native custody");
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
  // Genuine permanent removal is asynchronous. The loss event, normal native
  // registry removal, fresh entity files and same issued WAL are all exercised.
  static void lostStaff(TestContext c,boolean drop,boolean killed){
    var fixture=new java.util.concurrent.atomic.AtomicReference<Fixture>();var cleanup=new java.util.concurrent.atomic.AtomicReference<Runnable>();var ticks=new int[]{0};
    asyncFixture(c,(f,close)->{
      HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);f.second.role("citizen");
      NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);
      String pickup=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,true,false,null);
      var journal=ServiceCustody.journal(f.w);var adapter=new PantryCustody(f.w,pickup,journal);NativeCustody.recover(pickup,journal.get(pickup),false,journal::put,adapter);
      if(drop){pump(f);at(f.first,f.pantry);String delivery=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,false,false,pickup);journal=ServiceCustody.journal(f.w);NativeCustody.recover(delivery,journal.get(delivery),false,journal::put,new PantryCustody(f.w,delivery,journal));}
      c.assertTrue(f.first.pack().isEmpty(),"Paid native food is private WAL custody, not a carried death drop");
      if(killed)f.first.kill();else f.first.discard(); // real lifecycle, never health0 -> same-object revival
      fixture.set(f);cleanup.set(close);
    },false);
    c.runAtEveryTick(()->{var f=fixture.get();if(f==null)return;try{
      if(f.w.getEntity(f.first.getUuid())!=null){c.assertTrue(++ticks[0]<100,"Actual killed actor must leave native UUID index");return;}
      c.assertTrue(++ticks[0]<320,"Bounded checked removed-staff food return");
      var input=NativeInventories.at(f.w,f.source);
      if(input.isEmpty())return; // registered ServiceCustody.tick must recover without the actor
      c.assertTrue(input.getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Exact original opaque UUID/name/lore native food returns after real staff loss");
      var saved=NativeStoreCustody.persist(f.w,f.source);CustodyGameTests.reloadParticipant(f.w,f.source,saved);reopen(f.w);
      var taken=NativeInventories.at(f.w,f.source).removeStack(0);pump(f);pump(f);
      c.assertTrue(taken.getCount()==8&&NativeInventories.at(f.w,f.source).isEmpty()&&NativeInventories.at(f.w,f.pantry).isEmpty(),"External recipient plus multiple reopened recoveries conserves eight food, never a refunded copy");
      fixture.set(null);cleanup.get().run();c.complete();
    }catch(Exception|Error ex){LivingVillages.LOGGER.error("Pantry native scenario failed before cleanup; own orders={}",SettlementState.get(f.w).serviceOrders.asList().stream().filter(raw->java.util.Objects.equals(raw.getAsJsonObject().get("village"),f.town.get("id"))).toList(),ex);fixture.set(null);cleanup.get().run();throw new RuntimeException(ex);}});
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-dead-pickup",tickLimit=500)
  public void pantryActualDeathBeforePackAdmissionReturnsPrivateFood(TestContext c){lostStaff(c,false,true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-removed-drop",tickLimit=500)
  public void pantryActualRemovalAfterPackDebitReturnsPrivateFood(TestContext c){lostStaff(c,true,false);}

  static NbtCompound savedChunk(ServerWorld world,BlockPos at){
    var worker=(net.minecraft.world.storage.StorageIoWorker)world.getChunkManager().getChunkIoWorker();return worker.readChunkData(new ChunkPos(at)).join().orElseThrow();
  }
  static void removedCreditPrefix(TestContext c,boolean drop,String boundary,boolean after){
    var fixture=new java.util.concurrent.atomic.AtomicReference<Fixture>();var cleanup=new java.util.concurrent.atomic.AtomicReference<Runnable>();var destination=new java.util.concurrent.atomic.AtomicReference<BlockPos>();var count=new int[]{0};
    asyncFixture(c,(f,close)->{
      HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);f.second.role("citizen");
      NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);String id=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,true,false,null);
      var j=ServiceCustody.journal(f.w);NativeCustody.recover(id,j.get(id),false,j::put,new PantryCustody(f.w,id,j));
      if(drop){pump(f);at(f.first,f.pantry);id=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,false,false,id);j=ServiceCustody.journal(f.w);NativeCustody.recover(id,j.get(id),false,j::put,new PantryCustody(f.w,id,j));}
      var failing=new PantryCustody(f.w,id,j,(name,post)->{if(name.equals(boundary)&&post==after)throw new IOException("injected removed-staff admission prefix");});
      try{NativeCustody.recover(id,j.get(id),false,j::put,failing);throw new AssertionError("Expected real native admission IO fault");}catch(IOException expected){c.assertTrue(f.first.pack().isEmpty()&&NativeInventories.at(f.w,f.pantry).isEmpty(),"Failed proof publishes no native food to pack/recipient");}
      // Read the actual independently saved native prefix, not a constructed expected image.
      if(drop)c.assertTrue(savedChunk(f.w,f.pantry).contains("block_entities"),"Actual native physical-prefix image exists");
      else c.assertTrue(RouteGameTests.savedActor(c,f.first).contains("living_villages:pack"),"Actual native entity-prefix image exists");
      var out=f.source;
      if(drop&&boundary.equals("read")&&after){
        for(int n=0;n<27;n++)NativeInventories.at(f.w,f.source).setStack(n,new ItemStack(Items.STONE,64));
        out=f.source.east(8);f.w.setBlockState(out,Blocks.BARREL.getDefaultState());f.town.getAsJsonArray("stores").add(out.asLong()); // explicit fixture communal approval
      }
      destination.set(out);f.first.discard();fixture.set(f);cleanup.set(close);reopen(f.w);
    },false);
    c.runAtEveryTick(()->{var f=fixture.get();if(f==null)return;try{
      c.assertTrue(++count[0]<360,"Bounded permanent-removal/prefix recovery");if(f.w.getEntity(f.first.getUuid())!=null)return;
      var out=NativeInventories.at(f.w,destination.get());if(out.getStack(0).isEmpty())return;
      c.assertTrue(out.getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Original native payload recovered after exact IO prefix and real removal");
      c.assertTrue(NativeInventories.at(f.w,f.pantry).isEmpty(),"Unpublished saved recipient prefix cannot escape into a second owner");
      boolean absent=false;try{RouteGameTests.savedActor(c,f.first);}catch(NoSuchElementException expected){absent=true;}c.assertTrue(absent,"Checked native entity file cannot resurrect old food/receipt after permanent removal");
      CustodyGameTests.reloadParticipant(f.w,f.pantry,savedChunk(f.w,f.pantry));c.assertTrue(NativeInventories.at(f.w,f.pantry).isEmpty(),"Saved physical admission afterimage was checked absent before alternate publication");
      if(!destination.get().equals(f.source))c.assertTrue(NativeInventories.at(f.w,f.source).getStack(0).isOf(Items.STONE)&&NativeInventories.at(f.w,f.source).getStack(26).getCount()==64,"Player-filled original source remains untouched while approved alternate receives actual cargo");
      var saved=NativeStoreCustody.persist(f.w,destination.get());CustodyGameTests.reloadParticipant(f.w,destination.get(),saved);var recipient=NativeInventories.at(f.w,destination.get()).removeStack(0);reopen(f.w);pump(f);pump(f);
      c.assertTrue(recipient.getCount()==8&&NativeInventories.at(f.w,destination.get()).isEmpty()&&NativeInventories.at(f.w,f.pantry).isEmpty(),"External pickup plus reopen/multiple recovery conserves original food exactly once");fixture.set(null);cleanup.get().run();c.complete();
    }catch(Exception|Error ex){LivingVillages.LOGGER.error("Pantry native scenario failed before cleanup; own orders={}",SettlementState.get(f.w).serviceOrders.asList().stream().filter(raw->java.util.Objects.equals(raw.getAsJsonObject().get("village"),f.town.get("id"))).toList(),ex);fixture.set(null);cleanup.get().run();throw new RuntimeException(ex);}});
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-write-false",tickLimit=500)
  public void pantryRemovedStaffEntityEntityWriteBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-write",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-write-true",tickLimit=500)
  public void pantryRemovedStaffEntityEntityWriteAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-write",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-sync-false",tickLimit=500)
  public void pantryRemovedStaffEntityEntitySyncBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-sync",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-sync-true",tickLimit=500)
  public void pantryRemovedStaffEntityEntitySyncAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-sync",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-directory-force-false",tickLimit=500)
  public void pantryRemovedStaffEntityEntityDirectoryForceBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-directory-force",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-directory-force-true",tickLimit=500)
  public void pantryRemovedStaffEntityEntityDirectoryForceAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-directory-force",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-read-false",tickLimit=500)
  public void pantryRemovedStaffEntityEntityReadBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-read",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-pickup-entity-read-true",tickLimit=500)
  public void pantryRemovedStaffEntityEntityReadAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,false,"entity-read",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-write-false",tickLimit=500)
  public void pantryRemovedStaffStoreWriteBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"write",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-write-true",tickLimit=500)
  public void pantryRemovedStaffStoreWriteAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"write",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-sync-false",tickLimit=500)
  public void pantryRemovedStaffStoreSyncBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"sync",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-sync-true",tickLimit=500)
  public void pantryRemovedStaffStoreSyncAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"sync",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-directory-force-false",tickLimit=500)
  public void pantryRemovedStaffStoreDirectoryForceBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"directory-force",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-directory-force-true",tickLimit=500)
  public void pantryRemovedStaffStoreDirectoryForceAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"directory-force",true);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-read-false",tickLimit=500)
  public void pantryRemovedStaffStoreReadBeforePrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"read",false);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-loss-drop-read-true",tickLimit=500)
  public void pantryRemovedStaffStoreReadAfterPrefixConservesNativeFood(TestContext c){removedCreditPrefix(c,true,"read",true);}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-unloaded-not-dead",tickLimit=500)
  public void pantryActualChunkUnloadRetainsPrivateFoodUntilOriginalNativeActorReloads(TestContext c){
    var fixture=new java.util.concurrent.atomic.AtomicReference<Fixture>();var cleanup=new java.util.concurrent.atomic.AtomicReference<Runnable>();var original=new java.util.concurrent.atomic.AtomicReference<NbtCompound>();var restored=new java.util.concurrent.atomic.AtomicReference<WorkerEntity>();var operation=new String[]{null};var ticks=new int[]{0};
    asyncFixture(c,(f,close)->{
      HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);f.second.role("citizen");NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);
      String id=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,true,false,null);var j=ServiceCustody.journal(f.w);NativeCustody.recover(id,j.get(id),false,j::put,new PantryCustody(f.w,id,j));
      original.set(RouteEntityIO.persist(f.w,f.first,(name,after)->{}));operation[0]=id;f.first.remove(net.minecraft.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);fixture.set(f);cleanup.set(close);
    },false);
    c.runAtEveryTick(()->{var f=fixture.get();if(f==null)return;try{
      c.assertTrue(++ticks[0]<300,"Bounded original native actor unload/reload");var j=ServiceCustody.journal(f.w);var r=j.get(operation[0]);c.assertTrue(!r.contains(PantryRecovery.LOSS),"Actual chunk unload does not authorize permanent-removal return");
      if(restored.get()==null){
        if(f.w.getEntity(f.first.getUuid())!=null)return;c.assertTrue(r.contains("payload")&&NativeInventories.at(f.w,f.source).isEmpty()&&NativeInventories.at(f.w,f.pantry).isEmpty(),"Unknown/unloaded private food remains in original WAL");
        var actor=VillageEntities.WORKER.create(f.w);actor.readNbt(original.get().copy());c.assertTrue(f.w.spawnEntity(actor),"Reload exact original saved native UUID, not a replacement death owner");restored.set(actor);return;
      }
      var actor=restored.get();if(f.w.getEntity(actor.getUuid())!=actor)return;pump(f);var taken=actor.pack().removeStack(0);c.assertTrue(taken.encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Original reloaded native actor receives paid payload once");
      RouteEntityIO.persist(f.w,actor,(name,after)->{});r=j.get(operation[0]);r.putBoolean("settled",true);j.put(operation[0],r);new PantryCustody(f.w,operation[0],j).retire(r);actor.discard();fixture.set(null);cleanup.get().run();c.complete();
    }catch(Exception|Error ex){LivingVillages.LOGGER.error("Pantry native restored scenario failed before cleanup",ex);fixture.set(null);if(restored.get()!=null)restored.get().discard();cleanup.get().run();throw new RuntimeException(ex);}});
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-reloaded-credit-owner",tickLimit=500)
  public void pantryReloadedUnpublishedNativePackPrefixBecomesPhysicalOwnerWithoutRefund(TestContext c){
    var fixture=new java.util.concurrent.atomic.AtomicReference<Fixture>();var cleanup=new java.util.concurrent.atomic.AtomicReference<Runnable>();var received=new java.util.concurrent.atomic.AtomicReference<ItemStack>();var ticks=new int[]{0};
    asyncFixture(c,(f,close)->{
      HouseholdPantries.target(f.w,f.town,f.two.get("id").getAsString(),"minecraft:bread",0);f.second.role("citizen");NativeInventories.at(f.w,f.source).setStack(0,food());at(f.first,f.source);
      String id=PantryCustody.begin(f.w,f.town,f.one.get("id").getAsString(),f.one.get("home").getAsString(),f.first,f.source,0,f.pantry,0,true,false,null);var j=ServiceCustody.journal(f.w);NativeCustody.recover(id,j.get(id),false,j::put,new PantryCustody(f.w,id,j));
      var failing=new PantryCustody(f.w,id,j,(name,after)->{if(name.equals("entity-write")&&after)throw new IOException("saved private entity credit before live publication");});
      try{NativeCustody.recover(id,j.get(id),false,j::put,failing);throw new AssertionError("Expected admission fault");}catch(IOException expected){c.assertTrue(f.first.pack().isEmpty(),"No unproven live stack");}
      var actualSavedPrefix=RouteGameTests.savedActor(c,f.first);f.first.discard();reopen(f.w);
      // Simulate native restart loading the actual saved entity prefix before
      // removal proof committed. It is a NEW actual owner, not an expected clone.
      var reloaded=VillageEntities.WORKER.create(f.w);reloaded.readNbt(actualSavedPrefix.copy());c.assertTrue(f.w.spawnEntity(reloaded),"Native saved prefix reloads original UUID before absence proof");received.set(reloaded.pack().removeStack(0));reloaded.discard();
      fixture.set(f);cleanup.set(close);
    },false);
    c.runAtEveryTick(()->{var f=fixture.get();if(f==null)return;try{
      c.assertTrue(++ticks[0]<350,"Bounded reloaded-prefix ownership retirement");var j=ServiceCustody.journal(f.w);boolean pending=j.ids().stream().map(j::get).anyMatch(r->PantryCustody.is(r)&&r.getString("village").equals(f.town.get("id").getAsString())&&PantryRecovery.pending(r));if(pending)return;
      c.assertTrue(received.get().encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager()))&&NativeInventories.at(f.w,f.source).isEmpty()&&NativeInventories.at(f.w,f.pantry).isEmpty(),"Actual prefix-loaded recipient keeps the only native food; old private WAL is not refunded");reopen(f.w);pump(f);pump(f);c.assertTrue(NativeInventories.at(f.w,f.source).isEmpty(),"Multiple recoveries never refund that recipient");fixture.set(null);cleanup.get().run();c.complete();
    }catch(Exception|Error ex){LivingVillages.LOGGER.error("Pantry native scenario failed before cleanup; own orders={}",SettlementState.get(f.w).serviceOrders.asList().stream().filter(raw->java.util.Objects.equals(raw.getAsJsonObject().get("village"),f.town.get("id"))).toList(),ex);fixture.set(null);cleanup.get().run();throw new RuntimeException(ex);}});
  }
  static JsonObject catalogBuilding(String type,String variant,BlockPos origin){
    var layout=NativeCatalog.find(type,variant);var template=NativeCatalog.template(layout);var b=new JsonObject();
    b.addProperty("file",layout.get("file").getAsString());b.addProperty("x",origin.getX());b.addProperty("y",origin.getY());b.addProperty("z",origin.getZ());b.add("beds",template.getAsJsonArray("beds").deepCopy());b.add("workplaces",template.getAsJsonArray("workplaces").deepCopy());return b;
  }
  static BlockPos relative(JsonObject b,JsonObject p){return new BlockPos(b.get("x").getAsInt()+p.get("x").getAsInt(),b.get("y").getAsInt()+p.get("y").getAsInt(),b.get("z").getAsInt()+p.get("z").getAsInt());}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="pantry-native-navigation",tickLimit=1100)
  public void pantryRegisteredWorldTicksNavigateBlockedRouteThenPhysicallyDeliverNativeFood(TestContext c){
    var fixture=new java.util.concurrent.atomic.AtomicReference<Fixture>();var cleanup=new java.util.concurrent.atomic.AtomicReference<Runnable>();var initial=new java.util.concurrent.atomic.AtomicReference<Vec3d>();var start=new long[]{0};var carryingAt=new long[]{0};var opened=new boolean[]{false};var moved=new boolean[]{false};var carried=new boolean[]{false};
    asyncFixture(c,(f,close)->{
      // Use genuine catalog home and granary station data, not a made-up cottage workplace.
      var home=catalogBuilding("cottage","parlor",f.source.south(6));var granary=catalogBuilding("granary","raised_granary",f.source.south(2));
      var bed=relative(home,home.getAsJsonArray("beds").get(0).getAsJsonObject());
      for(int dz=0;dz<2;dz++){var at=bed.south(dz);f.w.setBlockState(at.down(),Blocks.STONE.getDefaultState());f.w.setBlockState(at,Blocks.RED_BED.getDefaultState().with(BedBlock.FACING,Direction.SOUTH).with(BedBlock.PART,dz==0?net.minecraft.block.enums.BedPart.FOOT:net.minecraft.block.enums.BedPart.HEAD));}
      var workplace=granary.getAsJsonArray("workplaces").asList().stream().map(JsonElement::getAsJsonObject).filter(p->p.get("role").getAsString().equals("storekeeper")).findFirst().orElseThrow();var station=relative(granary,workplace.getAsJsonObject("station"));f.w.setBlockState(station.down(),Blocks.STONE.getDefaultState());f.w.setBlockState(station,NativeCatalog.state(workplace.get("stationType").getAsString()));
      var completed=new JsonArray();completed.add(home);completed.add(granary);f.town.add("completed",completed);f.town.add("pantries",new JsonArray());
      var resident=f.town.getAsJsonArray("residents").get(0).getAsJsonObject();resident.addProperty("bed",bed.asLong());resident.addProperty("slot",granary.get("file").getAsString()+":"+workplace.get("slot").getAsString());f.first.work.putLong("station",station.asLong());f.first.work.putString("stationType",workplace.get("stationType").getAsString());
      f.town.getAsJsonArray("residents").remove(f.town.getAsJsonArray("residents").get(1));f.second.role("citizen");
      var pantry=HouseholdPantries.assign(f.w,f.town,resident,f.pantry,"native-navigation-player-approval");HouseholdPantries.target(f.w,f.town,pantry.get("id").getAsString(),"minecraft:bread",8);NativeInventories.at(f.w,f.source).setStack(0,food());
      for(var d:Direction.Type.HORIZONTAL)for(int dy=0;dy<2;dy++)f.w.setBlockState(f.pantry.offset(d).up(dy),Blocks.STONE.getDefaultState());
      initial.set(f.first.getPos());start[0]=f.w.getTime();fixture.set(f);cleanup.set(close);
    },true);
    c.runAtEveryTick(()->{var f=fixture.get();if(f==null)return;try{
      c.assertTrue(f.w.getTime()-start[0]<1000,"Bounded real pantry navigation/duty completion: "+f.first.work.getString("status"));
      if(f.first.getPos().squaredDistanceTo(initial.get())>16)moved[0]=true;
      var bag=f.first.pack().getStack(0);var out=NativeInventories.at(f.w,f.pantry);
      if(!bag.isEmpty()){
        carried[0]=true;c.assertTrue(bag.encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Actual moving actor carries original opaque food");
        if(carryingAt[0]==0)carryingAt[0]=f.w.getTime();
      }
      if(!opened[0]){
        c.assertTrue(out.isEmpty(),"Blocked physical endpoints must not receive goods");
        if(carried[0]&&f.w.getTime()-carryingAt[0]>=80){
          var saved=RouteEntityIO.persist(f.w,f.first,(name,after)->{});var slots=net.minecraft.util.collection.DefaultedList.ofSize(18,ItemStack.EMPTY);net.minecraft.inventory.Inventories.readNbt(saved.getCompound("living_villages:pack"),slots,f.w.getRegistryManager());c.assertTrue(slots.get(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Independently saved native entity image proves physical carried custody");
          for(var d:Direction.Type.HORIZONTAL)for(int dy=0;dy<2;dy++)f.w.setBlockState(f.pantry.offset(d).up(dy),Blocks.AIR.getDefaultState());opened[0]=true;
        }
        return;
      }
      if(out.isEmpty())return;
      c.assertTrue(moved[0]&&carried[0]&&f.first.getPos().squaredDistanceTo(initial.get())>100,"Normal registered world ticks/navigation completed both travel legs; no endpoint teleports or manual step/pump");
      c.assertTrue(out.getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager()))&&f.first.pack().isEmpty()&&NativeInventories.at(f.w,f.source).isEmpty(),"One metadata-rich native food owner at physical pantry");
      var saved=NativeStoreCustody.persist(f.w,f.pantry);CustodyGameTests.reloadParticipant(f.w,f.pantry,saved);c.assertTrue(NativeInventories.at(f.w,f.pantry).getStack(0).encode(f.w.getRegistryManager()).equals(food().encode(f.w.getRegistryManager())),"Independent saved chunk retains exact delivered native components");
      fixture.set(null);cleanup.get().run();c.complete();
    }catch(Exception|Error ex){LivingVillages.LOGGER.error("Pantry native scenario failed before cleanup; own orders={}",SettlementState.get(f.w).serviceOrders.asList().stream().filter(raw->java.util.Objects.equals(raw.getAsJsonObject().get("village"),f.town.get("id"))).toList(),ex);fixture.set(null);cleanup.get().run();throw new RuntimeException(ex);}});
  }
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
