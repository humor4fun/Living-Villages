package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Actual native production, loot, inventories, independently restored chunk receipts. */
public class GardenerGameTests implements FabricGameTest {
  record Garden(WorkerEntity staff,JsonObject town,BlockPos site,BlockPos store){}
  static Garden garden(TestContext c,int offset){
    var w=c.getWorld();var site=FarmerGameTests.site(c,300+offset);var store=site.east(4);
    for(int x=-1;x<=5;x++)for(int z=-1;z<=3;z++){var p=site.add(x,0,z);w.setBlockState(p.down(),Blocks.DIRT.getDefaultState());w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p.up(),Blocks.AIR.getDefaultState());}
    w.setBlockState(store,Blocks.BARREL.getDefaultState());
    var staff=VillageEntities.WORKER.create(w);staff.role("gardener");staff.refreshPositionAndAngles(site.getX()+.5,site.getY(),site.getZ()+.5,0,0);w.spawnEntity(staff);staff.work.putLong("store",store.asLong());
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());var residents=new JsonArray();var r=new JsonObject();r.addProperty("uuid",staff.getUuidAsString());var bed=site.east(6);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());r.addProperty("bed",bed.asLong());
    // Use a real catalog building identity and an explicit saved station slot;
    // no generated geometry is changed by this test or feature.
    var row=NativeCatalog.find("greenhouse","glasshouse");String file=row.get("file").getAsString();r.addProperty("slot",file+":0");residents.add(r);town.add("residents",residents);var completed=new JsonArray();var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",site.getX()-4);b.addProperty("y",site.getY());b.addProperty("z",site.getZ());
    var slots=new JsonArray();var slot=new JsonObject();slot.addProperty("role","gardener");slot.addProperty("slot",0);slot.addProperty("stationType","minecraft:composter");var a=new JsonObject();a.addProperty("x",0);a.addProperty("y",0);a.addProperty("z",0);slot.add("station",a);slots.add(slot);b.add("workplaces",slots);completed.add(b);town.add("completed",completed);w.setBlockState(site.west(4),Blocks.COMPOSTER.getDefaultState());staff.membership(town);
    var inv=NativeInventories.at(w,store);inv.setStack(0,new ItemStack(Items.IRON_HOE));inv.setStack(1,new ItemStack(Items.SWEET_BERRIES,16));
    GardenerOrders.register(w,town,staff,site,"berries",8);return new Garden(staff,town,site,store);
  }
  static void cursor(TestContext c,Garden g){var e=FarmerFieldCustody.get(c.getWorld(),g.site(),g.staff().getUuidAsString());var p=GardenerOrders.plan(e);p.addProperty("cursor",0);e.putString("plan",p.toString());FarmerFieldCustody.save(c.getWorld(),g.site(),g.staff().getUuidAsString(),e);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="gardener-production",tickLimit=200)
  public void gardenerActualNativePlantGrowthHarvestReplantReserveAndPlayerEdit(TestContext c){
    var w=c.getWorld();var g=garden(c,0);var inv=NativeInventories.at(w,g.store());
    g.staff().refreshPositionAndAngles(g.site().getX()-10,g.site().getY(),g.site().getZ(),0,0);GardenerOrders.step(w,g.town(),g.staff());
    if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=16||!w.getBlockState(g.site()).isAir())throw new AssertionError("Remote Gardener debited before reaching the store");
    g.staff().refreshPositionAndAngles(g.site().getX()+.5,g.site().getY(),g.site().getZ()+.5,0,0);
    GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=15||!w.getBlockState(g.site()).isOf(Blocks.SWEET_BERRY_BUSH))throw new AssertionError("Planting did not pay native stock");
    cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=15)throw new AssertionError("Unripe plant paid output");
    w.setBlockState(g.site(),Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3));cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());int count=NativeInventories.count(inv,Items.SWEET_BERRIES);if(count<17||!w.getBlockState(g.site()).isAir())throw new AssertionError("Native mature loot missing");
    cursor(c,g);GardenerOrders.step(w,g.town(),g.staff());if(NativeInventories.count(inv,Items.SWEET_BERRIES)!=count-1||w.getBlockState(g.site()).get(SweetBerryBushBlock.AGE)!=0)throw new AssertionError("Real replanting cost missing");
    try{GardenerOrders.delivery(w,g.staff(),inv,new ItemStack(Items.SWEET_BERRIES,count-1));throw new AssertionError("Reserve exported");}catch(IllegalArgumentException expected){}
    var second=VillageEntities.WORKER.create(w);second.role("gardener");second.work.putLong("store",g.store().asLong());
    if(!WorkerEngine.blocked(w,g.site(),second))throw new AssertionError("Concurrent claim accepted");
    inv.setStack(0,ItemStack.EMPTY);cursor(c,g);try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Missing hoe accepted");}catch(IllegalArgumentException expected){}inv.setStack(0,new ItemStack(Items.IRON_HOE));
    w.setBlockState(g.site(),Blocks.POPPY.getDefaultState());GardenerOrders.edited(w,g.site());cursor(c,g);try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Edited plant reclaimed");}catch(IllegalArgumentException expected){}if(!w.getBlockState(g.site()).isOf(Blocks.POPPY))throw new AssertionError("Player plant lost");
    // A broken assigned station cannot consume new stock or mature output.
    var unchanged=FactionCustody.inventoryNbt(inv,w.getRegistryManager());w.setBlockState(g.site().west(4),Blocks.AIR.getDefaultState());cursor(c,g);
    try{GardenerOrders.step(w,g.town(),g.staff());throw new AssertionError("Broken station accepted");}catch(IllegalArgumentException expected){}
    if(!unchanged.equals(FactionCustody.inventoryNbt(inv,w.getRegistryManager())))throw new AssertionError("Broken station spent inventory");
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="gardener-reload",tickLimit=400)
  public void gardenerNativeChunkFaultsReloadAndStaleHarvestCannotCreditTwice(TestContext c)throws Exception{
    int ordinal=1;for(String boundary:List.of("write","sync","directory-force","read"))for(boolean post:List.of(false,true)){
      var w=c.getWorld();var g=garden(c,ordinal++);var owner=g.staff().getUuidAsString();GardenerOrders.step(w,g.town(),g.staff());cursor(c,g);w.setBlockState(g.site(),Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3));NativeStoreCustody.persist(w,g.site());
      var e=FarmerFieldCustody.get(w,g.site(),owner);var inv=FarmerFieldCustody.store(w,e);var before=FarmerFieldCustody.copy(inv);var planned=FarmerFieldCustody.copy(inv);var drops=Block.getDroppedStacks(w.getBlockState(g.site()),w,g.site(),null,g.staff(),ItemStack.EMPTY);int amount=drops.stream().mapToInt(ItemStack::getCount).sum();NativeInventories.add(planned,drops);
      var next=e.copy();var p=GardenerOrders.plan(next);p.getAsJsonArray("cells").get(0).getAsJsonObject().addProperty("phase","replant");next.putString("plan",p.toString());boolean[] fired={false};
      try{FarmerFieldCustody.begin(w,g.site(),owner,e,g.site(),w.getBlockState(g.site()),Blocks.AIR.getDefaultState(),before,planned,true,next,(name,after)->{if(!fired[0]&&name.equals(boundary)&&after==post){fired[0]=true;throw new IOException("Injected garden boundary");}});throw new AssertionError("Fault not reached");}catch(IOException expected){}
      var pending=FarmerFieldCustody.get(w,g.site(),owner);var saved=FarmerGameTests.disk(c,g.site());FarmerGameTests.reload(c,g.site(),g.site(),saved);var canonical=FarmerFieldCustody.get(w,g.site(),owner);
      if(canonical.contains("pending"))FarmerFieldCustody.recover(w,g.site(),owner,canonical,(name,after)->{});
      var output=FarmerFieldCustody.store(w,FarmerFieldCustody.get(w,g.site(),owner));int count=NativeInventories.count(output,Items.SWEET_BERRIES);boolean paid=w.getBlockState(g.site()).isAir();if(count!=(paid?15+amount:15))throw new AssertionError("Harvest has zero or duplicate owners");
      for(int n=0;n<output.size();n++)if(output.getStack(n).isOf(Items.SWEET_BERRIES))output.setStack(n,ItemStack.EMPTY);NativeStoreCustody.persist(w,g.site());
      try{FarmerFieldCustody.recover(w,g.site(),owner,pending,(name,after)->{});}catch(IllegalArgumentException expected){}
      if(NativeInventories.count(output,Items.SWEET_BERRIES)!=0)throw new AssertionError("Stale harvest replayed after pickup");
      if(!FarmerFieldCustody.get(w,g.site(),owner).contains("pending")){g.staff().work=new NbtCompound();FarmerFieldIndex.forget(w);if(!GardenerOrders.assigned(w,g.staff())||g.staff().work.getLong("site")!=g.site().asLong())throw new AssertionError("Stale entity lost pinned garden");}
    }c.complete();
  }
  static CustodyJournal reopenServiceJournal(net.minecraft.server.world.ServerWorld w) throws Exception {
    var old=ServiceCustody.journal(w);var file=old.path();
    // Evict only the in-memory reader; checked WAL bytes and initialization
    // marker stay intact. The real production opener must read the saved file.
    var cache=ServiceCustody.class.getDeclaredField("JOURNALS");cache.setAccessible(true);
    ((Map<?,?>)cache.get(null)).remove(w);
    var fresh=ServiceCustody.journal(w);
    if(fresh==old||!fresh.path().equals(file))throw new AssertionError("Custody reader did not reopen original checked WAL");
    return fresh;
  }
  static JsonObject currentOrder(net.minecraft.server.world.ServerWorld w,JsonObject town,String id){
    return ServiceEngine.orders(w,town).stream().filter(o->o.get("id").getAsString().equals(id)).findFirst().orElseThrow();
  }
  static void advanceOrder(net.minecraft.server.world.ServerWorld w,JsonObject town,String id){
    var order=currentOrder(w,town,id);
    ServiceOrders.step(order,()->ServiceEngine.ready(w,order),o->ServiceEngine.prepare(w,o),o->ServiceEngine.save(w,o));
  }
  static void phase(net.minecraft.server.world.ServerWorld w,String id,String desired){
    for(int n=0;n<1024&&!ServiceCustody.journal(w).get(id).getString("phase").equals(desired);n++)ServiceCustody.reconcile(w);
    if(!ServiceCustody.journal(w).get(id).getString("phase").equals(desired))throw new AssertionError("Actual service reconciliation never reached "+desired);
  }
  static JsonObject demandTown(net.minecraft.server.world.ServerWorld w,WorkerEntity staff,BlockPos site,BlockPos store,BlockPos output){
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("builder","");
    var residents=new JsonArray();var r=new JsonObject();r.addProperty("uuid",staff.getUuidAsString());r.addProperty("role","gardener");
    var bed=site.south(6);w.setBlockState(bed,Blocks.RED_BED.getDefaultState());r.addProperty("bed",bed.asLong());
    String file=NativeCatalog.find("greenhouse","glasshouse").get("file").getAsString();r.addProperty("slot",file+":0");residents.add(r);town.add("residents",residents);
    var station=site.north(2);w.setBlockState(station,Blocks.COMPOSTER.getDefaultState());var completed=new JsonArray();var b=new JsonObject();b.addProperty("file",file);b.addProperty("x",station.getX());b.addProperty("y",station.getY());b.addProperty("z",station.getZ());
    b.add("workplaces",JsonParser.parseString("[{\"slot\":0,\"role\":\"gardener\",\"station\":{\"x\":0,\"y\":0,\"z\":0},\"stationType\":\"minecraft:composter\"}]"));completed.add(b);town.add("completed",completed);
    var stores=new JsonArray();stores.add(output.asLong());town.add("stores",stores);
    var target=new JsonObject();target.addProperty("item","minecraft:sweet_berries");target.addProperty("min",8);target.addProperty("max",8);var targets=new JsonArray();targets.add(target);
    var rule=new JsonObject();rule.addProperty("store",output.asLong());rule.addProperty("category","food");rule.add("targets",targets);var rules=new JsonArray();rules.add(rule);town.add("stockRules",rules);
    staff.membership(town);staff.work.putLong("store",store.asLong());GardenerOrders.register(w,town,staff,site,"berries",8);return town;
  }
  static void assertUncharged(net.minecraft.server.world.ServerWorld w,JsonObject town,String id,net.minecraft.inventory.Inventory source,int publicCount,BlockPos output){
    if(NativeInventories.count(source,Items.SWEET_BERRIES)!=11||source.getStack(2).getCount()!=3||ServiceCustody.journal(w).get(id)!=null||!ServiceCustody.journal(w).reserved(id))throw new AssertionError("Second Gardener paid before retained output settled");
    if(NativeInventories.count(NativeInventories.at(w,output),Items.SWEET_BERRIES)!=publicCount)throw new AssertionError("Shared physical public target exceeded its exact bound");
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="gardener-demand-custody",tickLimit=400)
  public void gardenerTwoSourcesSerializeRetainedReopenedWalAcrossDoubleChestAliases(TestContext c){
    var w=c.getWorld();var anchor=c.getAbsolutePos(new BlockPos(1,3,1)).east(150000);var origin=new ChunkPos(anchor).getStartPos().withY(anchor.getY());
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();var center=new ChunkPos(origin);
    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){var cp=new ChunkPos(center.x+x,center.z+z);boolean had=w.getForcedChunks().contains(cp.toLong());tickets.put(cp,had);}
    var acquired=new LinkedHashSet<ChunkPos>();var actors=new ArrayList<WorkerEntity>();
    var done=new java.util.concurrent.atomic.AtomicBoolean();var spawned=new java.util.concurrent.atomic.AtomicBoolean();var towns=new ArrayList<JsonObject>();
    Runnable cleanup=()->{if(!done.compareAndSet(false,true))return;try{for(var town:towns){SettlementState.get(w).towns.remove(town);SettlementState.get(w).serviceOrders.asList().removeIf(e->ServiceEngine.supported(e)&&e.getAsJsonObject().get("village").equals(town.get("id")));}}finally{try{for(var actor:actors)if(actor!=null)actor.discard();}finally{acquired.forEach(cp->w.setChunkForced(cp.x,cp.z,false));}}};
    try {
    NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
    NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
    var a=VillageEntities.WORKER.create(w);actors.add(a);var b=VillageEntities.WORKER.create(w);actors.add(b);a.role("gardener");b.role("gardener");
    a.refreshPositionAndAngles(origin.getX()+5.5,origin.getY(),origin.getZ()+7.5,0,0);b.refreshPositionAndAngles(origin.getX()+10.5,origin.getY(),origin.getZ()+7.5,0,0);
    c.runAtEveryTick(()->{
      if(done.get())return;
      try{
        if(c.getTick()>160)throw new AssertionError("Gardener entity/chunk tracking did not become ready");
        if(!spawned.get()){
          if(!tickets.keySet().stream().allMatch(cp->w.shouldTickEntity(cp.getStartPos())&&w.getChunkManager().isTickingFutureReady(cp.toLong())))return;
          if(!w.spawnEntity(a)||!w.spawnEntity(b))throw new AssertionError("Both actual native Gardeners must spawn");spawned.set(true);return;
        }
        if(w.getEntity(a.getUuid())!=a||w.getEntity(b.getUuid())!=b)return;
        for(int x=0;x<16;x++)for(int z=0;z<12;z++){var at=origin.add(x,0,z);w.setBlockState(at.down(),Blocks.DIRT.getDefaultState());w.setBlockState(at,Blocks.AIR.getDefaultState());w.setBlockState(at.up(),Blocks.AIR.getDefaultState());}
        var sourceA=origin.add(3,0,7);var sourceB=origin.add(11,0,7);var left=origin.add(7,0,8);var right=left.east();
        w.setBlockState(sourceA,Blocks.BARREL.getDefaultState());w.setBlockState(sourceB,Blocks.BARREL.getDefaultState());
        var chest=Blocks.CHEST.getDefaultState().with(ChestBlock.FACING,Direction.NORTH);
        w.setBlockState(left,chest.with(ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.LEFT));w.setBlockState(right,chest.with(ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.RIGHT));
        var output=NativeInventories.at(w,left);if(output==null||output.size()!=54||NativeInventories.at(w,right).size()!=54)throw new AssertionError("Fixture must use real joined double-chest aliases");
        var fromA=NativeInventories.at(w,sourceA);var fromB=NativeInventories.at(w,sourceB);
        for(var inv:List.of(fromA,fromB)){inv.setStack(0,new ItemStack(Items.IRON_HOE));inv.setStack(1,new ItemStack(Items.SWEET_BERRIES,8));inv.setStack(2,new ItemStack(Items.SWEET_BERRIES,3));}
        var marked=fromA.getStack(2);var nativeData=new NbtCompound();nativeData.putString("other_addon","retain exact paid berries");marked.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(nativeData));var expected=marked.copy();
        output.setStack(0,new ItemStack(Items.SWEET_BERRIES,5));
        var townA=demandTown(w,a,origin.add(3,0,3),sourceA,left);var townB=demandTown(w,b,origin.add(11,0,3),sourceB,right);towns.add(townA);towns.add(townB);SettlementState.get(w).towns.add(townA);SettlementState.get(w).towns.add(townB);
        // Actual Gardener automatic selection/queueing, then actual engine plans.
        GardenerOrders.step(w,townA,a);GardenerOrders.step(w,townB,b);
        var orderA=ServiceEngine.orders(w,townA).getFirst();var orderB=ServiceEngine.orders(w,townB).getFirst();String idA=orderA.get("id").getAsString(),idB=orderB.get("id").getAsString();
        if(!orderA.get("gardenDemand").getAsBoolean()||!orderB.get("gardenDemand").getAsBoolean()||orderA.get("slot").getAsInt()!=2||orderB.get("slot").getAsInt()!=2)throw new AssertionError("Both automatic demand orders must select separate 3-berry surplus slots");
        ServiceEngine.ready(w,orderB);var staleB=ServiceEngine.prepare(w,orderB);
        for(int n=0;n<3;n++)advanceOrder(w,townA,idA);
        if(!ServiceCustody.journal(w).get(idA).getString("phase").equals("extract")||!fromA.getStack(2).isEmpty())throw new AssertionError("First actual service debit must own checked extract WAL");
        for(String held:List.of("extract","owned","admit")){
          phase(w,idA,held);var journal=reopenServiceJournal(w);var retained=journal.get(idA);int physical=held.equals("admit")?8:5;
          // Even a previously prepared plan is rechecked at ServiceCustody.begin.
          try{staleB.commit().run();throw new AssertionError("Stale second plan debited behind retained "+held);}catch(IllegalArgumentException expectedWait){if(!expectedWait.getMessage().contains("retained native delivery"))throw expectedWait;}
          assertUncharged(w,townB,idB,fromB,physical,right);
          advanceOrder(w,townB,idB);if(!currentOrder(w,townB,idB).get("reason").getAsString().contains("retained native delivery"))throw new AssertionError("Runtime service must wait visibly before debit");
          if(!journal.get(idA).equals(retained))throw new AssertionError("Admission wait changed paid WAL authority");
          // Paid recovery must not ask the emptied/edited source or changed
          // request to buy these berries again. Public/player access stays open.
          if(held.equals("owned")){fromA.removeStack(1);townA.getAsJsonArray("stockRules").get(0).getAsJsonObject().getAsJsonArray("targets").get(0).getAsJsonObject().addProperty("max",0);townA.getAsJsonArray("stockRules").get(0).getAsJsonObject().getAsJsonArray("targets").get(0).getAsJsonObject().addProperty("min",0);}
        }
        phase(w,idA,"done");reopenServiceJournal(w);advanceOrder(w,townB,idB);
        assertUncharged(w,townB,idB,fromB,8,right);
        if(currentOrder(w,townB,idB).get("reason").getAsString().contains("retained native delivery"))throw new AssertionError("Terminal output should now fail the live maximum, not hold a stale lock");
        int paid=0;for(int n=0;n<output.size();n++)if(ItemStack.areEqual(expected,output.getStack(n)))paid++;
        if(paid!=1)throw new AssertionError("Exactly one native metadata-preserving paid stack must be public; no 11-berry over-admission");
        cleanup.run();c.complete();
      }catch(Throwable failure){try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){failure.addSuppressed(cleanupFailure);}throw new AssertionError("Actual two-Gardener custody regression failed",failure);}
    });
    } catch(RuntimeException|Error setupFailure){try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){setupFailure.addSuppressed(cleanupFailure);}throw setupFailure;}
  }

}
