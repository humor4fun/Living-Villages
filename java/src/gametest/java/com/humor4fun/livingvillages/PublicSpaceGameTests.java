package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.*;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Actual native packs/chunks/codecs; isolated ownership and independent participant readback. */
public class PublicSpaceGameTests implements FabricGameTest {
  private static int isolatedSite;

  static final class Fixture implements AutoCloseable {
    final TestContext c;
    final JsonObject town, building, template;
    final WorkerEntity worker;
    final BlockPos at;
    final Map<ChunkPos,Boolean> tickets=new LinkedHashMap<>();
    Fixture(TestContext c) { this(c,false); }
    Fixture(TestContext c, boolean isolated) {
      this.c=c; var w=c.getWorld();
      var local=c.getAbsolutePos(new BlockPos(4,3,4));
      at=isolated?local.add(3145728+128*isolatedSite++,0,3145728):local;
      if(isolated) {
        // The stopped world has another town's saved pending footprint over the old
        // plaque site; failure-time attribution is unproven. Own a complete loaded
        // survey envelope, never erase that town/job.
        var low=at.add(-8,-2,-8);var high=at.add(42,26,32);
        for(int x=new ChunkPos(low).x;x<=new ChunkPos(high).x;x++)
          for(int z=new ChunkPos(low).z;z<=new ChunkPos(high).z;z++) {
            var chunk=new ChunkPos(x,z);boolean prior=w.getForcedChunks().contains(chunk.toLong());
            tickets.put(chunk,prior);if(!prior)w.setChunkForced(x,z,true);w.getChunk(chunk.getStartPos());
          }
        try {
          for(var cell:BlockPos.iterate(low,high)) c.assertTrue(w.isChunkLoaded(cell)
              &&!SettlementRuntime.protectedAt(w,cell)&&!PublicSpaces.reserved(w,cell,null)
              &&!MachineBlockEntity.protectedAt(w,cell)&&!WorkerEngine.sites(w,cell,null)
              &&!FactionCustody.removalPending(w,cell),"Isolated complete public survey envelope: "+cell);
        } catch(RuntimeException|Error failure) { releaseTickets();throw failure; }
      }
      town=new JsonObject(); town.addProperty("id",UUID.randomUUID().toString());
      town.addProperty("name","Public fixture"); town.addProperty("x",at.getX()); town.addProperty("y",at.getY()); town.addProperty("z",at.getZ());
      town.addProperty("builder",""); town.addProperty("paused",true); town.addProperty("workersPaused",true);
      town.addProperty("bank",0L); town.addProperty("age",0L); town.addProperty("last",w.getTime());
      var layout=NativeCatalog.find("cottage",null); town.addProperty("project",layout.get("file").getAsString());
      town.add("credit",new JsonObject()); town.add("completed",new JsonArray()); town.add("residents",new JsonArray());
      building=new JsonObject(); building.addProperty("file",layout.get("file").getAsString());
      building.addProperty("x",at.getX()); building.addProperty("y",at.getY()); building.addProperty("z",at.getZ());
      var raw=NativeCatalog.template(layout);
      building.add("w",raw.get("width")); building.add("h",raw.get("height")); building.add("d",raw.get("depth"));
      building.addProperty("name","Copper Maple Workshop 01");
      building.add("palette",JsonParser.parseString("{\"wood\":\"oak\",\"stone\":\"minecraft:cobblestone\",\"ground\":\"minecraft:grass_block\",\"leaves\":\"minecraft:oak_leaves\"}"));
      building.add("stocked",new JsonArray()); town.getAsJsonArray("completed").add(building);
      SettlementState.get(w).towns.add(town);
      worker=VillageEntities.WORKER.create(w); worker.role("road_builder"); worker.membership(town);
      worker.setPersistent(); worker.refreshPositionAndAngles(at.getX()+.5,at.getY()+1,at.getZ()-1.5,0,0); w.spawnEntity(worker);
      template=PublicSpaces.plan(w,town,building);
      worker.pack().setStack(0,new ItemStack(Items.OAK_LOG,64));
      worker.pack().setStack(1,new ItemStack(Items.COBBLESTONE,64));
      worker.pack().setStack(2,new ItemStack(Items.IRON_PICKAXE));
      worker.pack().setStack(3,new ItemStack(Items.IRON_SHOVEL));
    }
    void releaseTickets() { var w=c.getWorld();tickets.forEach((chunk,prior)->{if(!prior)w.setChunkForced(chunk.x,chunk.z,false);}); }
    public void close() {
      try { SettlementState.get(c.getWorld()).towns.remove(town); var entity=c.getWorld().getEntity(worker.getUuid()); if(entity!=null) entity.discard(); }
      finally { releaseTickets(); }
    }
  }

  /** Remote terrain loading does not itself prove native entity-region readiness. */
  static void isolated(TestContext c, java.util.function.Consumer<Fixture> scenario) {
    var f=new Fixture(c,true);var ticks=new int[]{0};var finished=new boolean[]{false};
    c.runAtEveryTick(() -> {
      if(finished[0]) return;
      var w=c.getWorld();
      var manager=((com.humor4fun.livingvillages.mixin.RouteWorldEntityAccessor)w).livingVillages$routeEntityManager();
      boolean ready=w.getEntity(f.worker.getUuid())==f.worker
          &&f.tickets.keySet().stream().allMatch(chunk->w.isChunkLoaded(chunk.getStartPos())&&manager.isLoaded(chunk.toLong()));
      if(!ready&&++ticks[0]<80) return;
      finished[0]=true;
      try(f) {
        c.assertTrue(ready,"Owned terrain AND native entity regions become loaded before the paid scenario");
        scenario.accept(f);c.complete();
      }
    });
  }

  /** Read-only call-time evidence; no saves, ticket changes, cursor edits or guessed eligibility. */
  static String eligibility(Fixture f, BlockPos floor, JsonObject order) {
    var w=f.c.getWorld();var foot=floor.up();var out=new JsonObject();
    out.addProperty("town",f.town.get("id").getAsString());out.addProperty("floor",floor.toShortString());
    out.addProperty("foot",foot.toShortString());out.addProperty("distanceSquared",f.worker.squaredDistanceTo(Vec3d.ofCenter(foot)));
    if(order!=null) {
      out.addProperty("order",order.get("id").getAsString());out.add("cursor",order.get("cursor"));
      out.add("state",order.get("state"));out.add("reason",order.get("reason"));
      int width=f.building.get("w").getAsInt()+12,depth=f.building.get("d").getAsInt()+12,cursor=order.get("cursor").getAsInt();
      var candidate=f.at.add(-6,-1,-6).add(cursor%width,cursor/(width*depth),cursor/width%depth);
      out.addProperty("actualCursorFloor",candidate.toShortString());
    }
    out.addProperty("actualAccessIncludingOwnPlaqueClaim",PublicSpaces.access(w,foot,f.worker,order));
    out.addProperty("actualPlaqueSafeExemptingOnlyOwnClaim",PublicSpaces.plaqueSafe(w,foot,f.building));
    out.addProperty("knownAuthoredFootprint",PublicSpaces.within(f.building,floor,0));
    var cells=new JsonArray();var owners=new JsonArray();
    for(var at:BlockPos.iterate(foot.add(-1,-1,-1),foot.add(1,2,1))) {
      var cell=new JsonObject();cell.addProperty("at",at.toShortString());boolean loaded=w.isChunkLoaded(at);
      cell.addProperty("loaded",loaded);
      if(loaded) {
        var state=w.getBlockState(at);cell.addProperty("state",NativeCatalog.encode(state));
        cell.addProperty("blockEntity",w.getBlockEntity(at)==null?"none":w.getBlockEntity(at).getClass().getName());
        cell.addProperty("blockLight",w.getLightLevel(net.minecraft.world.LightType.BLOCK,at));
        cell.addProperty("natural",PublicSpaces.natural(w,at));
        cell.addProperty("solidTop",state.isSideSolidFullSquare(w,at,Direction.UP));
        cell.addProperty("fluidEmpty",state.getFluidState().isEmpty());
        cell.addProperty("reservedIncludingOwnPlaque",PublicSpaces.reserved(w,at,order));
        cell.addProperty("machineProtected",MachineBlockEntity.protectedAt(w,at));
        cell.addProperty("workerSiteProtected",WorkerEngine.sites(w,at,f.worker));
        cell.addProperty("factionRemovalPending",FactionCustody.removalPending(w,at));
      }
      cells.add(cell);
      for(var te:SettlementState.get(w).towns) {
        var town=te.getAsJsonObject();String id=town.get("id").getAsString();
        if(town.has("job")) {
          var job=town.getAsJsonObject("job");
          if(job.has("x")&&job.has("template")) {
            var template=job.getAsJsonObject("template");var bounds=new JsonObject();
            for(String axis:List.of("x","y","z"))bounds.add(axis,job.get(axis));
            bounds.add("w",template.get("width"));bounds.add("h",template.get("height"));bounds.add("d",template.get("depth"));
            if(PublicSpaces.within(bounds,at,1))owners.add("job town="+id+" cell="+at.toShortString()+" origin="+SettlementRuntime.pos(job)+" size="+bounds.get("w")+"x"+bounds.get("h")+"x"+bounds.get("d"));
          }
        }
        for(var be:town.getAsJsonArray("completed")) {
          var building=be.getAsJsonObject();
          if(building.has("plaque")&&building.get("plaque").getAsLong()==at.asLong())
            owners.add("plaque town="+id+" cell="+at.toShortString()+" ownExempt="+(building==f.building));
          if(PublicSpaces.within(building,at,0))owners.add("completed town="+id+" cell="+at.toShortString()+" origin="+SettlementRuntime.pos(building));
        }
        if(town.has("publicWorks"))for(var oe:town.getAsJsonArray("publicWorks")) {
          var other=oe.getAsJsonObject();
          if(other==order||!other.get("kind").getAsString().equals("furnish")
              ||other.get("state").getAsString().equals("cancelled")&&!other.has("previousPlan"))continue;
          var origin=BlockPos.fromLong(other.get("at").getAsLong());
          if(at.getX()>=origin.getX()&&at.getX()<origin.getX()+7&&at.getZ()>=origin.getZ()&&at.getZ()<origin.getZ()+7&&at.getY()>=origin.getY()&&at.getY()<origin.getY()+8)
            owners.add("fixture town="+id+" cell="+at.toShortString()+" order="+(other.has("id")?other.get("id"):"synthetic")+" origin="+origin);
        }
        for(var re:town.getAsJsonArray("residents")) {
          var resident=re.getAsJsonObject();var entity=w.getEntity(UUID.fromString(resident.get("uuid").getAsString()));
          if(entity instanceof WorkerEntity worker&&worker.work.contains("site")) {
            var site=BlockPos.fromLong(worker.work.getLong("site"));
            if(Math.abs(at.getX()-site.getX())<=3&&Math.abs(at.getZ()-site.getZ())<=3&&at.getY()>=site.getY()-12&&at.getY()<=site.getY()+4)
              owners.add("workerSite town="+id+" worker="+worker.getUuidAsString()+" cell="+at.toShortString()+" site="+site+" lightingWorkerExempt="+(worker==f.worker));
          }
        }
      }
    }
    out.add("cells",cells);out.add("reservationOwners",owners);return out.toString();
  }

  static void plaqueAttempt(Fixture f, BlockPos at, String phase) {
    LivingVillages.LOGGER.info("Public plaque BEFORE phase={} evidence={}",phase,eligibility(f,at.down(),null));
    PublicSpaces.plaque(f.c.getWorld(),f.town,f.building,f.template);
    LivingVillages.LOGGER.info("Public plaque AFTER phase={} state={}",phase,NativeCatalog.encode(f.c.getWorld().getBlockState(at)));
  }

  static void lightingAttempt(Fixture f, JsonObject order, BlockPos floor) {
    String before=eligibility(f,floor,order);LivingVillages.LOGGER.info("Public lighting BEFORE {}",before);
    var w=f.c.getWorld();var foot=floor.up();boolean pavers=order.get("kind").getAsString().equals("pavers");
    f.c.assertEquals(order.get("cursor").getAsInt(),0,"Positive fixture tests the actual cursor-zero candidate: "+before);
    f.c.assertTrue(w.isChunkLoaded(floor)&&w.isChunkLoaded(foot.up())
        &&w.getBlockState(floor).isSideSolidFullSquare(w,floor,Direction.UP)&&w.getBlockState(floor).getFluidState().isEmpty()
        &&w.getBlockState(foot.up()).isAir()&&PublicSpaces.access(w,foot,f.worker,order)&&PublicSpaces.natural(w,floor)
        &&f.worker.squaredDistanceTo(Vec3d.ofCenter(foot))<=36
        &&(pavers?w.getBlockState(foot).isOf(Blocks.TORCH):w.getBlockState(foot).isAir()&&w.getLightLevel(net.minecraft.world.LightType.BLOCK,foot)<8),
        "Positive fixture satisfies every live legacy-apron admission predicate: "+before);
    try { PublicSpaces.lightingStep(f.c.getWorld(),f.town,order,f.worker,f.building); }
    finally { LivingVillages.LOGGER.info("Public lighting AFTER {}",eligibility(f,floor,order)); }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void actualPaidLayersKeepNativeMetadataAndOldStockJournal(TestContext c) {
    try(var f=new Fixture(c)) {
      var w=c.getWorld(); var before=f.building.get("stocked").deepCopy();
      var heirloom=new ItemStack(Items.DIAMOND_PICKAXE); heirloom.setDamage(37);
      heirloom.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Survey heirloom")); f.worker.pack().setStack(4,heirloom.copy());
      // Supply the exact real legacy bill: 78 logs in two legitimate stacks, 20 masonry.
      var bill=f.template.getAsJsonObject("reinforcement").getAsJsonObject("needs");
      int logs=2*bill.get("logs").getAsInt(),stone=2*bill.get("minecraft:cobblestone").getAsInt();
      int maxLogs=new ItemStack(Items.OAK_LOG).getMaxCount();
      c.assertTrue(logs>maxLogs&&logs<=2*maxLogs&&stone<=new ItemStack(Items.COBBLESTONE).getMaxCount(),"Exact bill fits real native stacks");
      f.worker.pack().setStack(0,new ItemStack(Items.OAK_LOG,maxLogs));
      f.worker.pack().setStack(5,new ItemStack(Items.OAK_LOG,logs-maxLogs));
      f.worker.pack().setStack(1,new ItemStack(Items.COBBLESTONE,stone));
      for(int layer=0;layer<2;layer++) {
        PublicSpaces.reinforce(w,f.town,f.worker,1);
        var order=PublicSpaces.orders(f.town).get(layer).getAsJsonObject();
        PublicSpaces.donate(w,f.town,order,f.worker,f.building,f.template);
        c.assertTrue(order.get("state").getAsString().equals("completed"),"Full real payment completes one layer");
      }
      var r=PublicSpaceRules.armor(f.building); var p=f.template.getAsJsonObject("reinforcement");
      c.assertEquals(NativeInventories.count(f.worker.pack(),Items.OAK_LOG),0,"Both layers charge every real log once");
      c.assertEquals(NativeInventories.count(f.worker.pack(),Items.COBBLESTONE),0,"Both layers charge every real masonry item once");
      c.assertEquals(r.get("level").getAsInt(),2,"Two paid layers");
      c.assertEquals(r.get("durability").getAsLong(),p.get("points").getAsLong()*2,"Budget is additional blast protection");
      c.assertTrue(before.equals(f.building.get("stocked")),"Old stocked journal never reseeded");
      var saved=RouteGameTests.savedActor(c,f.worker);
      var decoded=VillageEntities.WORKER.create(w); decoded.readNbt(saved);
      c.assertTrue(ItemStack.areEqual(decoded.pack().getStack(4),heirloom),"Independent native entity codec retains all heirloom components");
      c.assertTrue(!decoded.routePackReceipts.isEmpty(),"Physical native payment receipts exist");
      var nbt=SettlementState.get(w).writeNbt(new net.minecraft.nbt.NbtCompound(),w.getRegistryManager());
      var reloaded=SettlementState.read(nbt,w.getRegistryManager());
      var town=reloaded.towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").equals(f.town.get("id"))).findFirst().orElseThrow();
      c.assertEquals(PublicSpaceRules.armor(town.getAsJsonArray("completed").get(0).getAsJsonObject()).get("level").getAsInt(),2,"Reload preserves paid layer count");
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void nativeExplosionUsesAuthoredBudgetWhileMiningRemainsOrdinary(TestContext c) {
    try(var f=new Fixture(c)) {
      var w=c.getWorld(); PublicSpaces.reinforce(w,f.town,f.worker,1);
      PublicSpaces.donate(w,f.town,PublicSpaces.orders(f.town).get(0).getAsJsonObject(),f.worker,f.building,f.template);
      JsonArray cell=null;
      for(var e:f.template.getAsJsonArray("blocks")) {
        var b=e.getAsJsonArray(); var s=NativeCatalog.state(f.template.getAsJsonArray("palette").get(b.get(3).getAsInt()).getAsString());
        if(s.isOf(Blocks.COBBLESTONE)) { cell=b; break; }
      }
      c.assertTrue(cell!=null,"Actual authored masonry fixture");
      var p=f.at.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt());
      w.setBlockState(p,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
      var explosion=new net.minecraft.world.explosion.Explosion(w,null,p.getX(),p.getY(),p.getZ(),2,false,net.minecraft.world.explosion.Explosion.DestructionType.DESTROY);
      w.getBlockState(p).onExploded(w,p,explosion,(stack,pos)->{});
      c.assertTrue(w.getBlockState(p).isOf(Blocks.COBBLESTONE),"Native explosion hook filters authored block destruction");
      try { c.assertEquals(PublicSpaces.ledger(w,false).spent(PublicSpaces.identity(f.town,f.building)),1L,"Blast expenditure has independent physical proof"); }
      catch(java.io.IOException ex) { throw new AssertionError(ex); }
      var miner=c.createMockCreativeServerPlayerInWorld();
      miner.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
      miner.refreshPositionAndAngles(p.getX()+.5,p.getY()+1,p.getZ()+.5,0,0);
      try { c.assertTrue(miner.interactionManager.tryBreakBlock(p),"Actual native player mining is not intercepted"); }
      finally { miner.discard(); }
      c.assertTrue(w.getBlockState(p).isAir(),"Armor never rebuilds mined cells");
      w.setBlockState(p,Blocks.DIAMOND_BLOCK.getDefaultState(),Block.FORCE_STATE);
      c.assertTrue(!PublicSpaces.protect(w,p,w.getBlockState(p)),"Foreign player material receives no authored protection");
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void lightingAccessChecksKeepDoorsLaddersAndForeignStoresAccessible(TestContext c) {
    try(var f=new Fixture(c)) {
      var w=c.getWorld(); var p=f.at.add(-5,1,-5);
      for(var block:List.of(Blocks.CHEST,Blocks.LADDER,Blocks.OAK_DOOR,Blocks.FARMLAND)) {
        w.setBlockState(p.east(),block.getDefaultState(),Block.FORCE_STATE);
        c.assertTrue(!PublicSpaces.access(w,p,f.worker,null),"Access audit protects "+block);
        w.setBlockState(p.east(),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      }
      w.setBlockState(p.down(),Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
      w.setBlockState(p,Blocks.CHEST.getDefaultState(),Block.FORCE_STATE);
      var chest=(ChestBlockEntity)w.getBlockEntity(p); var original=new ItemStack(Items.DIAMOND,7); chest.setStack(0,original.copy());
      c.assertTrue(!PublicSpaces.access(w,p.up(),f.worker,null),"A foreign store obstructs all surrounding fixture cells");
      c.assertTrue(ItemStack.areEqual(chest.getStack(0),original),"Store remains physically accessible and unchanged");
      c.assertTrue(PublicSpaceRules.nameLines(f.building.get("name").getAsString()).stream().allMatch(s->s.length()<=15),"Plaque has native legible lines");
    }
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void interruptedPaidLayerReopensActualNativePrefixesWithCollectorInterference(TestContext c) {
    var w=c.getWorld();int paidPrefixes=0,abortedPrefixes=0;
    for(String boundary:List.of("entity-write","entity-sync","entity-directory-force","entity-read"))
      for(boolean after:new boolean[]{false,true}) try(var f=new Fixture(c)) {
        try {
          var heirloom=new ItemStack(Items.DIAMOND_PICKAXE);heirloom.setDamage(37);
          heirloom.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Prefix heirloom "+boundary+" "+after));
          f.worker.pack().setStack(4,heirloom);
          PublicSpaces.ledger(w,true);
          RouteEntityIO.persist(w,f.worker,(name,when)->{});
          var order=PublicSpaces.order(w,f.town,f.worker,"reinforce");
          order.addProperty("building",1); order.addProperty("buildingIdentity",PublicSpaces.identity(f.town,f.building)); order.addProperty("target",1);
          PublicSpaces.orders(f.town).add(order);
          var p=f.template.getAsJsonObject("reinforcement");
          var inputs=new JsonObject(); var delivery=new LinkedHashMap<String,Integer>();
          for(var e:p.getAsJsonObject("needs").entrySet()) {
            inputs.addProperty(e.getKey().equals("logs")?"minecraft:oak_log":e.getKey(),e.getValue().getAsInt());
            delivery.put(e.getKey(),e.getValue().getAsInt());
          }
          var pack=PublicSpaces.supplies(w,f.worker,inputs,new JsonArray(),PickaxeItem.class);
          var before=RoutePersistence.capture(SettlementState.get(w));
          PublicSpaceRules.donate(f.building,p,delivery); order.addProperty("state","completed");
          var next=RoutePersistence.capture(SettlementState.get(w)); RoutePersistence.restore(SettlementState.get(w),before);
          var route=RouteJournal.prepare(RoutePersistence.disk(w),new JsonArray(),before,next,order.get("id").getAsString());
          RoutePersistence.record(w,route); String id=route.get("id").getAsString();
          var source=RouteGameTests.source(f.worker); var sink=source.copy(); sink.putString("kind","route-payment");
          var payload=new net.minecraft.nbt.NbtCompound();
          payload.put("before",RouteInventoryPlan.snapshot(w,f.worker.pack())); payload.put("after",RouteInventoryPlan.snapshot(w,pack));
          var journal=new CustodyJournal(RouteNativeCustody.path(w,id));
          var clean=new RouteNativeCustody.Adapter(w,id,journal,(name,when)->{});
          String operation=RouteCustodyIdentity.begin(journal,id,NativeCustody.prepared(source,sink,payload),clean);
          var failing=new RouteNativeCustody.Adapter(w,id,journal,(name,when)-> {
            if(name.equals(boundary)&&when==after) throw new java.io.IOException("injected "+boundary);
          });
          try { NativeCustody.recover(operation,journal.get(operation),false,journal::put,failing);
            throw new AssertionError("Expected native proof prefix failure");
          } catch(java.io.IOException expected) {
            c.assertTrue(f.worker.pack().isEmpty(),"Unproved native remainder stays private");
          }
          // Real third-party access attempts cannot gather an unproved remainder or insert
          // unrelated material into the temporarily private carried inventory.
          var foreign=f.at.add(-4,1,-4); w.setBlockState(foreign,Blocks.CHEST.getDefaultState(),Block.FORCE_STATE);
          var store=NativeInventories.at(w,foreign); store.setStack(0,new ItemStack(Items.EMERALD,2));
          try { FactionCustody.transfer(w,f.worker,store,foreign,f.worker.pack(),null,0,false);
            throw new AssertionError("Foreign store must not cross private pack custody");
          } catch(IllegalArgumentException expected) { c.assertEquals(store.getStack(0).getCount(),2,"Foreign stock remains accessible"); }
          var saved=RouteGameTests.savedActor(c,f.worker); f.worker.discard();
          var independent=VillageEntities.WORKER.create(w); independent.readNbt(saved);
          c.assertTrue(w.spawnEntity(independent),"Independent participant loads actual native entity-region prefix");
          // Branch on independently read native authority, never the injected label alone.
          boolean sourceWritten=saved.getCompound(RouteNativeCustody.RECEIPTS).contains(id+"/debit");
          if(sourceWritten)paidPrefixes++;else abortedPrefixes++;
          c.assertEquals(independent.routePackReceipts.contains(id+"/debit"),sourceWritten,"Independent actor retains actual saved debit authority");
          if(sourceWritten)c.assertTrue(saved.getCompound(RouteNativeCustody.RECEIPTS).getCompound(id+"/debit")
              .equals(journal.get(operation).getCompound("source")),"Actual saved debit has the exact issued native source identity");
          LivingVillages.LOGGER.info("Public prefix boundary={} after={} route={} savedDebit={} nativePhase={}",
              boundary,after,id,sourceWritten,new CustodyJournal(RouteNativeCustody.path(w,id)).get(operation).getString("phase"));
          var reopened=new CustodyJournal(RouteNativeCustody.path(w,id));
          c.assertEquals(RouteCustodyIdentity.lookup(RouteNativeCustody.path(w,id),id).operation(),operation,"Independent native WAL keeps issued payment identity");
          var recovered=new RouteNativeCustody.Adapter(w,id,reopened,(name,when)->{});
          for(int phase=0;phase<4;phase++) NativeCustody.recover(operation,reopened.get(operation),false,reopened::put,recovered);
          RoutePersistence.recover(w,route); RoutePersistence.recover(w,route);
          c.assertEquals(reopened.get(operation).getString("phase"),sourceWritten?"done":"aborted",
              "Recovery respects physical debit proof instead of assuming every interruption paid");
          c.assertTrue(RouteInventoryPlan.snapshot(w,independent.pack()).equals(payload.getCompound(sourceWritten?"after":"before")),
              "Independent native prefix conserves the complete original/paid pack including opaque metadata");
          if(!sourceWritten) {
            c.assertEquals(PublicSpaceRules.integer(PublicSpaceRules.armor(f.building),"durability",0),0L,"Aborted native prefix grants no blast budget");
            c.assertEquals(order.get("cursor").getAsInt(),0,"Abort advances no work cursor");
            c.assertTrue(route.getAsJsonArray("edits").isEmpty()&&f.town.getAsJsonObject("credit").size()==0
                &&f.town.get("bank").getAsLong()==0,"Abort manufactures no terrain, building materials or bank credit");
            c.assertEquals(route.get("phase").getAsString(),"aborted","Unwritten debit cannot publish a layer");
            c.assertEquals(PublicSpaceRules.integer(PublicSpaceRules.armor(f.building),"level",0),0L,"No free layer before payment");
            c.assertEquals(NativeInventories.count(independent.pack(),Items.OAK_LOG),64,"Unwritten prefix retains original real supplies");
            c.assertEquals(order.get("state").getAsString(),"queued","Original public order remains retryable");
            PublicSpaces.donate(w,f.town,order,independent,f.building,f.template);
            c.assertEquals(order.get("state").getAsString(),"completed","Actual production payment retries the unpaid public order");
          }
          c.assertTrue(RouteInventoryPlan.snapshot(w,independent.pack()).equals(payload.getCompound("after")),"Final real payment preserves exact native remainder/tool wear/components once");
          c.assertEquals(PublicSpaceRules.armor(f.building).get("level").getAsInt(),1,"Paid layer applied exactly once after actual native reconstruction");
          c.assertEquals(NativeInventories.count(independent.pack(),Items.OAK_LOG),64-inputs.get("minecraft:oak_log").getAsInt(),"No repeated payment or replenishment");
          c.assertEquals(store.getStack(0).getCount(),2,"Collector/foreign store untouched by recovery");
        } catch(java.io.IOException ex) { throw new AssertionError(ex); }
      }
    c.assertTrue(paidPrefixes>0&&abortedPrefixes>0,"Actual independent prefixes exercise BOTH durable-payment replay and no-debit abort conservation");
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void oldBuildingGetsLegiblePhysicalPlaqueAndPaidLightingWithoutRestocking(TestContext c) {
    isolated(c,f -> {
      var w=c.getWorld(); var originalStock=f.building.get("stocked").deepCopy();
      var entry=f.template.getAsJsonObject("entry");
      var front=f.at.add(entry.get("x").getAsInt(),entry.get("y").getAsInt(),-2);
      for(int dz=-2;dz<=0;dz++) for(int dx=-2;dx<=2;dx++) {
        var at=front.add(dx,0,dz);
        w.setBlockState(at.down(),Blocks.GRASS_BLOCK.getDefaultState(),Block.FORCE_STATE);
        w.setBlockState(at,Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
        w.setBlockState(at.up(),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      }
      PublicSpaces.plaque(w,f.town,f.building,f.template);
      c.assertTrue(f.building.has("plaque"),"Old building receives a saved external plaque claim");
      var plaque=BlockPos.fromLong(f.building.get("plaque").getAsLong());
      var sign=(SignBlockEntity)w.getBlockEntity(plaque);
      var words=new ArrayList<String>();
      for(int line=0;line<4;line++) {
        String value=sign.getFrontText().getMessage(line,false).getString();
        c.assertTrue(value.length()<=15,"Physical native sign line stays legible"); if(!value.isEmpty()) words.add(value);
      }
      c.assertEquals(String.join(" ",words),f.building.get("name").getAsString(),"Complete stable name appears on actual native sign");
      // Emulate the merged #10 name-only plaque, then let the ordinary audit
      // migrate it. The saved record (including stock and payment state) stays exact.
      sign.setText(sign.getFrontText(),false);
      var armorPlan=f.template.getAsJsonObject("reinforcement");
      long points=PublicSpaceRules.integer(armorPlan,"points",0);
      var originalArmor=f.building.has("reinforcement") ? f.building.get("reinforcement").deepCopy() : null;
      for(int percent:new int[]{0,85,100}) {
        var armor=new JsonObject();armor.addProperty("level",2);
        armor.addProperty("durability",points*2*percent/100);armor.add("donations",new JsonObject());
        f.building.add("reinforcement",armor);
        var before=f.building.deepCopy();
        PublicSpaces.plaque(w,f.town,f.building,f.template);
        var expected=PublicSpaceRules.plaqueValues(f.building,armorPlan);
        for(int line=0;line<4;line++) {
          String actual=sign.getBackText().getMessage(line,false).getString();
          c.assertEquals(actual,expected.get(line),"Native reverse values refresh through normal audit");
          c.assertTrue(actual.length()<=15,"Native values stay within sign line budget");
        }
        c.assertTrue(f.building.equals(before),"Plaque refresh preserves the whole saved building and payment record");
      }
      String savedName=f.building.get("name").getAsString();
      String longName="Extraordinarilylong Copper Willow Reinforced Workshop Hall 99";
      f.building.addProperty("name",longName);
      var longLines=PublicSpaceRules.nameLines(longName);
      for(boolean side:new boolean[]{true,false}) {
        var text=sign.getText(side);
        for(int line=0;line<4;line++) text=text.withMessage(line,Text.literal(line<longLines.size()?longLines.get(line):""));
        sign.setText(text,side);
      }
      var largeTemplate=f.template.deepCopy();
      largeTemplate.add("reinforcement",com.google.gson.JsonParser.parseString("{\"points\":1,\"needs\":{\"logs\":9007199254740991,\"minecraft:cobblestone\":9007199254740991}}"));
      f.building.add("reinforcement",com.google.gson.JsonParser.parseString("{\"level\":9007199254740991,\"durability\":9007199254740991}"));
      var largeBefore=f.building.deepCopy();
      PublicSpaces.plaque(w,f.town,f.building,largeTemplate);
      for(int line=0;line<4;line++) {
        c.assertTrue(sign.getFrontText().getMessage(line,false).getString().length()<=15,"Long display fits actual front sign");
        c.assertEquals(sign.getBackText().getMessage(line,false).getString(),PublicSpaceRules.plaqueValues(f.building,largeTemplate.getAsJsonObject("reinforcement")).get(line),"Large counts fit actual reverse sign");
      }
      c.assertTrue(f.building.equals(largeBefore),"Native large-value display does not change saved identity or accounting");
      f.building.addProperty("name",savedName);
      for(boolean side:new boolean[]{true,false}) {
        var text=sign.getText(side);
        for(int line=0;line<4;line++) text=text.withMessage(line,Text.literal(line<words.size()?words.get(line):""));
        sign.setText(text,side);
      }
      if(originalArmor==null) f.building.remove("reinforcement"); else f.building.add("reinforcement",originalArmor);
      PublicSpaces.plaque(w,f.town,f.building,f.template);
      sign.setText(sign.getBackText().withMessage(1,Text.literal("Player reverse")),false);
      PublicSpaces.plaque(w,f.town,f.building,f.template);
      c.assertEquals(sign.getBackText().getMessage(1,false).getString(),"Player reverse","Audit preserves player edits on reverse");
      sign.setText(sign.getFrontText().withMessage(0,Text.literal("Player edit")),true);
      PublicSpaces.plaque(w,f.town,f.building,f.template);
      c.assertEquals(sign.getFrontText().getMessage(0,false).getString(),"Player edit","Plaque audit preserves a player's sign edits");
      var floor=f.at.add(-6,-1,-6); var foot=floor.up();
      for(var at:BlockPos.iterate(floor.add(-1,0,-1),floor.add(1,3,1))) w.setBlockState(at,Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      w.setBlockState(floor,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
      f.worker.refreshPositionAndAngles(foot.getX()+.5,foot.getY(),foot.getZ()+.5,0,0);
      f.worker.pack().setStack(5,new ItemStack(Items.TORCH,4));
      LivingVillages.LOGGER.info("Public lighting SETUP {}",eligibility(f,floor,null));
      c.assertTrue(PublicSpaces.access(w,foot,f.worker,null),"Positive lighting survey has loaded unreserved accessible cells");
      c.assertTrue(w.getLightLevel(net.minecraft.world.LightType.BLOCK,foot)<8,"Positive lighting survey is actually unlit before the paid step");
      PublicSpaces.audit(w,f.town,f.worker,1,false);
      var lighting=PublicSpaces.orders(f.town).get(0).getAsJsonObject();
      lightingAttempt(f,lighting,floor);
      c.assertTrue(w.getBlockState(foot).isOf(Blocks.TORCH),"Real torch placed by paid native terrain admission");
      c.assertEquals(NativeInventories.count(f.worker.pack(),Items.TORCH),3,"One real carried torch spent");
      lighting.addProperty("state","completed");
      f.worker.pack().setStack(6,new ItemStack(VillageBlocks.LIGHT_PAVER.asItem(),1));
      PublicSpaces.audit(w,f.town,f.worker,1,true);
      var paving=PublicSpaces.orders(f.town).get(1).getAsJsonObject();
      lightingAttempt(f,paving,floor);
      c.assertTrue(w.getBlockState(floor).isOf(VillageBlocks.LIGHT_PAVER)&&w.getBlockState(foot).isAir(),"Paver replaces floor torch while opening the foot cell");
      c.assertEquals(NativeInventories.count(f.worker.pack(),Items.TORCH),4,"Original torch returned, never discarded or duplicated");
      c.assertEquals(NativeInventories.count(f.worker.pack(),VillageBlocks.LIGHT_PAVER.asItem()),0,"Real supplied paver spent");
      c.assertTrue(originalStock.equals(f.building.get("stocked")),"Older building stock journal unchanged");
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void actualSuppliedLightpostUsesSavedSiteBiomeAndUpgradeRetainsPlayerTerrain(TestContext c) {
    isolated(c,f -> {
      var w=c.getWorld(); var origin=f.at.add(f.building.get("w").getAsInt()+10,-1,0);
      for(int x=-1;x<8;x++) for(int z=-1;z<8;z++) for(int y=-1;y<10;y++)
        w.setBlockState(origin.add(x,y,z),(y<=0?Blocks.GRASS_BLOCK:Blocks.AIR).getDefaultState(),Block.FORCE_STATE);
      PublicSpaces.furnish(w,f.town,f.worker,"crook",origin,1,1);
      var order=PublicSpaces.orders(f.town).get(0).getAsJsonObject();
      var input=new JsonObject(); input.addProperty("mode","public_furnishing"); input.addProperty("design","crook");
      input.addProperty("level",1); input.addProperty("rotation",1); input.add("observations",order.get("observations"));
      JsonObject plan;
      try(var generator=new TemplateGenerator()) { plan=JsonParser.parseString(generator.generate(input.toString())).getAsJsonObject(); }
      catch(java.io.IOException ex) { throw new AssertionError(ex); }
      order.add("plan",plan); int slot=0;
      f.worker.pack().clear();
      for(var e:plan.getAsJsonObject("inputs").entrySet()) {
        var item=net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(e.getKey()));
        f.worker.pack().setStack(slot++,new ItemStack(item,e.getValue().getAsInt()));
      }
      c.assertTrue(slot<=f.worker.pack().size()-4,"Real crafting inputs leave four actual native slots");
      int axeSlot=f.worker.pack().size()-4,shovelSlot=axeSlot+1,keepsakeSlot=axeSlot+2,paverSlot=axeSlot+3;
      f.worker.pack().setStack(axeSlot,new ItemStack(Items.IRON_AXE));
      f.worker.pack().setStack(shovelSlot,new ItemStack(Items.IRON_SHOVEL));
      var keepsake=new ItemStack(Items.DIAMOND); keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Player keepsake"));
      f.worker.pack().setStack(keepsakeSlot,keepsake.copy());
      f.worker.refreshPositionAndAngles(origin.getX()+3.5,origin.getY()+1,origin.getZ()-.5,0,0);
      PublicSpaces.furnishStep(w,f.town,order,f.worker);
      c.assertEquals(order.get("state").getAsString(),"completed","Actual fixture paid and admitted");
      c.assertTrue(ItemStack.areEqual(f.worker.pack().getStack(keepsakeSlot),keepsake),"Physical paid pack retains native metadata");
      var source=plan.getAsJsonObject("sourcePalette").getAsJsonObject("source");
      c.assertTrue(source.get("at").equals(order.getAsJsonObject("observations").get("at")),"Saved source is exact native site observation, not worker biome");
      for(var ce:plan.getAsJsonArray("blocks")) {
        var cell=ce.getAsJsonObject(); var at=origin.add(cell.get("x").getAsInt(),cell.get("y").getAsInt(),cell.get("z").getAsInt());
        c.assertTrue(PublicSpaces.sameAuthored(w.getBlockState(at),NativeCatalog.state(cell.get("state").getAsString())),"Native physical furnishing cell matches shared composition");
      }
      PublicSpaces.upgradeFixture(w,f.town,order.get("id").getAsString());
      input.remove("observations"); input.add("palette",plan.get("sourcePalette")); input.addProperty("level",2);
      try(var generator=new TemplateGenerator()) { order.add("plan",JsonParser.parseString(generator.generate(input.toString()))); }
      catch(java.io.IOException ex) { throw new AssertionError(ex); }
      f.worker.pack().setStack(paverSlot,new ItemStack(VillageBlocks.LIGHT_PAVER.asItem(),8));
      PublicSpaces.furnishStep(w,f.town,order,f.worker);
      c.assertEquals(order.get("state").getAsString(),"completed","Existing lightpost upgraded with real pavers");
      c.assertTrue(NativeInventories.count(f.worker.pack(),VillageBlocks.LIGHT_PAVER.asItem())<8,"Paver upgrade charges actual changed cells");
      c.assertTrue(order.getAsJsonObject("plan").get("sourcePalette").equals(plan.get("sourcePalette")),"Upgrade never resamples worker location or rewrites source biome");
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void legacySourceBiomeShapesPayTheirFullMasonryEquivalent(TestContext c) {
    var template=new JsonObject(); var palette=new JsonArray();
    palette.add("minecraft:sandstone_stairs"); palette.add("minecraft:sandstone_slab"); palette.add("minecraft:mossy_cobblestone_wall");
    template.add("palette",palette); var blocks=new JsonArray();
    for(int shape=0;shape<3;shape++) for(int n=0;n<20;n++) {
      var cell=new JsonArray();cell.add(n);cell.add(0);cell.add(shape);cell.add(shape);blocks.add(cell);
    }
    template.add("blocks",blocks);
    var plan=PublicSpaces.legacyBill(template);
    c.assertEquals(plan.getAsJsonObject("needs").get("minecraft:cobblestone").getAsInt(),6,
        "Legacy local stairs (30), slabs (10), walls (20) pay ten percent of 60 masonry equivalents");
    c.assertEquals(plan.get("points").getAsInt(),60,"Budget counts authored cells independently of bill");
    c.complete();
  }

  static BlockPos paidMasonry(Fixture f) {
    var w=f.c.getWorld();PublicSpaces.reinforce(w,f.town,f.worker,1);
    PublicSpaces.donate(w,f.town,PublicSpaces.orders(f.town).get(0).getAsJsonObject(),f.worker,f.building,f.template);
    // A real paid layer, narrowed to one point solely to bound exhaustion/retry fixture IO.
    PublicSpaceRules.armor(f.building).addProperty("durability",1);
    for(var e:f.template.getAsJsonArray("blocks")) {
      var cell=e.getAsJsonArray();
      if(NativeCatalog.state(f.template.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString()).isOf(Blocks.COBBLESTONE)) {
        var at=f.at.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt());
        w.setBlockState(at,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);return at;
      }
    }
    throw new AssertionError("Actual authored masonry required");
  }
  static net.minecraft.world.explosion.Explosion blast(TestContext c,BlockPos at) {
    return new net.minecraft.world.explosion.Explosion(c.getWorld(),null,at.getX(),at.getY(),at.getZ(),2,false,
        net.minecraft.world.explosion.Explosion.DestructionType.DESTROY);
  }
  static void explode(TestContext c,BlockPos at,net.minecraft.world.explosion.Explosion explosion) {
    c.getWorld().getBlockState(at).onExploded(c.getWorld(),at,explosion,(stack,p)->{});
  }
  static java.nio.file.Path blastFile(TestContext c) {
    return c.getWorld().getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT)
        .resolve("living_villages/public-blasts")
        .resolve(c.getWorld().getRegistryKey().getValue().toString().replace(':','_')+".nbt");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void actualExplosionHookRetainsUncertainSpendAndFreshNativeRetrySpendsOnce(TestContext c) {
    var w=c.getWorld();
    for(String boundary:List.of("before-file-force","before-directory-force","after-commit"))try(var f=new Fixture(c)) {
      try {
        var at=paidMasonry(f);var explosion=blast(c,at);String building=PublicSpaces.identity(f.town,f.building);
        PublicBlastRecovery.spendFault=point->{if(point.equals(boundary))throw new java.io.IOException("injected "+point);};
        explode(c,at,explosion);
        c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"Actual native hook preserves paid cell during uncertain "+boundary);
        c.assertTrue(PublicBlastRecovery.pending(w)>0,"Uncertain native effect has retained decision authority");
        var nativeLedger=net.minecraft.nbt.NbtIo.readCompressed(blastFile(c),net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
        c.assertEquals(nativeLedger.getCompound("spent").getLong(building),boundary.equals("before-file-force")?0L:1L,
            "Observed actual native write prefix, not an arbitrary restored model");
        var nativeQueue=net.minecraft.nbt.NbtIo.readCompressed(PublicBlastRecovery.file(w),net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
        c.assertTrue(nativeQueue.getUuid("authority").equals(nativeLedger.getUuid("queueAuthority")),"Actual native companion identity is bound to expenditure authority");
        var decision=nativeQueue.getCompound("pending").getKeys().stream()
            .filter(token->nativeQueue.getCompound("pending").getCompound(token).getString("building").equals(building)).findFirst().orElseThrow();
        c.assertEquals(nativeQueue.getCompound("pending").getCompound(decision).getLong("at"),at.asLong(),"Actual pending file retains the original cell");
        if(!boundary.equals("before-file-force"))c.assertEquals(nativeLedger.getCompound("decisions").getString(building),decision,"Uncertain committed native expenditure retains exactly the pending decision's token");
        PublicBlastRecovery.spendFault=CustodyFile.NONE;
        PublicSpaces.reloadBlastLedger(w);PublicBlastRecovery.reload(w);
        PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);
        c.assertEquals(PublicSpaces.ledger(w,false).spent(building),1L,"Fresh native ledger/decision readers prove exactly one spend");
        c.assertEquals(PublicBlastRecovery.pending(w),0,"Original deferred effect resolves after checked receipt proof");
        c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"The once-paid original decision protects its cell");
        explode(c,at,blast(c,at));
        c.assertTrue(w.getBlockState(at).isAir(),"A subsequent explosion exhausts real budget; no infinite free confirmed protection");
        c.assertEquals(PublicSpaces.ledger(w,false).spent(building),1L,"Exhaustion never manufactures or refunds credit");
      }catch(java.io.IOException ex){throw new AssertionError(ex);}
      finally{PublicBlastRecovery.spendFault=CustodyFile.NONE;}
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void corruptOrMissingAuthorityDefersOnlyPaidAuthoredCellsAndResumesExhaustedDamage(TestContext c) {
    var w=c.getWorld();
    for(String fault:List.of("corrupt","missing","missing-marker"))try(var f=new Fixture(c)) {
      try {
        var at=paidMasonry(f);String id=PublicSpaces.identity(f.town,f.building);var file=blastFile(c);
        var marker=file.resolveSibling(file.getFileName()+".initialized");
        var bytes=java.nio.file.Files.readAllBytes(file);var markerBytes=java.nio.file.Files.readAllBytes(marker);
        if(fault.equals("corrupt"))java.nio.file.Files.write(file,new byte[]{1,2,3});
        else java.nio.file.Files.delete(fault.equals("missing")?file:marker);
        explode(c,at,blast(c,at));
        c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"Paid authored cell held during "+fault);
        var foreign=at.up();w.setBlockState(foreign,Blocks.DIAMOND_BLOCK.getDefaultState(),Block.FORCE_STATE);
        explode(c,foreign,blast(c,foreign));c.assertTrue(w.getBlockState(foreign).isAir(),"Foreign player material keeps ordinary native explosion semantics");
        var unpaid=f.building.deepCopy();unpaid.remove("reinforcement");unpaid.remove("publicAuthored");
        unpaid.addProperty("x",f.at.getX()+40);unpaid.addProperty("name","Unpaid Stone Hall 01");f.town.getAsJsonArray("completed").add(unpaid);
        var bare=at.east(40);w.setBlockState(bare,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
        explode(c,bare,blast(c,bare));c.assertTrue(w.getBlockState(bare).isAir(),"Unpaid authored blocks never get a proof-failure hold");
        // Repair the exact observed native authority. This is repair evidence, not crash-proof backup replay.
        java.nio.file.Files.write(file,bytes);java.nio.file.Files.write(marker,markerBytes);
        PublicBlastRecovery.retry(w);
        c.assertEquals(PublicSpaces.ledger(w,false).spent(id),1L,"Repaired original protection spends once");
        var spentBytes=java.nio.file.Files.readAllBytes(file);
        java.nio.file.Files.write(file,new byte[]{9});explode(c,at,blast(c,at));
        c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"Unreadable exhausted authority also retains its unresolved effect");
        java.nio.file.Files.write(file,spentBytes);PublicBlastRecovery.retry(w);
        c.assertTrue(w.getBlockState(at).isAir(),"Repair resumes the original exhausted native block effect without new protection credits");
        c.assertEquals(PublicSpaces.ledger(w,false).spent(id),1L,"Exhausted retry preserves monotone spend");
      }catch(java.io.IOException ex){throw new AssertionError(ex);}
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void ordinaryPlayerMiningCancelsPendingDamageEvenAfterSameMaterialReplacement(TestContext c) {
    try(var f=new Fixture(c)) {
      var w=c.getWorld();var at=paidMasonry(f);
      PublicBlastRecovery.spendFault=point->{if(point.equals("before-file-force"))throw new java.io.IOException("paused spend");};
      explode(c,at,blast(c,at));PublicBlastRecovery.spendFault=CustodyFile.NONE;
      var miner=c.createMockCreativeServerPlayerInWorld();
      miner.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
      miner.refreshPositionAndAngles(at.getX()+.5,at.getY()+1,at.getZ()+.5,0,0);
      try{c.assertTrue(miner.interactionManager.tryBreakBlock(at),"Pending proof never blocks ordinary player mining");}
      finally{miner.discard();}
      w.setBlockState(at,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
      PublicBlastRecovery.reload(w);PublicSpaces.reloadBlastLedger(w);PublicBlastRecovery.retry(w);
      c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"A same-material player replacement does not inherit old native blast damage");
      try{c.assertEquals(PublicSpaces.ledger(w,false).spent(PublicSpaces.identity(f.town,f.building)),0L,"Cancelled unspent effect grants no confirmed protection or refund");}
      catch(java.io.IOException ex){throw new AssertionError(ex);}
    }finally{PublicBlastRecovery.spendFault=CustodyFile.NONE;}
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void savedUnplacedPlaqueRechecksHeadroomAccessReservationsAndBuildingFootprint(TestContext c) {
    isolated(c,f -> {
      var w=c.getWorld();var at=f.at.add(-5,1,-5);f.building.addProperty("plaque",at.asLong());
      for(var p:BlockPos.iterate(at.add(-1,-1,-1),at.add(1,2,1)))w.setBlockState(p,Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      w.setBlockState(at.down(),Blocks.GRASS_BLOCK.getDefaultState(),Block.FORCE_STATE);
      for(var block:List.of(Blocks.STONE,Blocks.OAK_DOOR,Blocks.LADDER,Blocks.CHEST)) {
        var obstruction=block==Blocks.STONE?at.up():at.east();
        w.setBlockState(obstruction,block.getDefaultState(),Block.FORCE_STATE);
        plaqueAttempt(f,at,"retry");
        c.assertTrue(w.getBlockState(at).isAir(),"Saved unplaced claim defers new headroom/access edit: "+block);
        c.assertTrue(w.getBlockState(obstruction).isOf(block),"Player obstruction left intact");
        w.setBlockState(obstruction,Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      }
      var other=f.building.deepCopy();other.remove("plaque");other.addProperty("x",at.getX());other.addProperty("y",at.getY());other.addProperty("z",at.getZ());
      f.town.getAsJsonArray("completed").add(other);plaqueAttempt(f,at,"retry");
      c.assertTrue(w.getBlockState(at).isAir(),"New completed footprint prevents old claim placement");f.town.getAsJsonArray("completed").remove(other);
      var claim=new JsonObject();claim.addProperty("kind","furnish");claim.addProperty("state","queued");claim.addProperty("at",at.asLong());
      PublicSpaces.orders(f.town).add(claim);plaqueAttempt(f,at,"retry");
      c.assertTrue(w.getBlockState(at).isAir(),"New fixture reservation prevents old plaque placement");PublicSpaces.orders(f.town).remove(claim);
      var resident=new JsonObject();resident.addProperty("uuid",f.worker.getUuidAsString());resident.addProperty("bed",f.at.asLong());
      f.town.getAsJsonArray("residents").add(resident);
      var pendingJob=new JsonObject();pendingJob.addProperty("x",at.getX());pendingJob.addProperty("y",at.getY());pendingJob.addProperty("z",at.getZ());
      pendingJob.add("template",f.template);f.town.add("job",pendingJob);plaqueAttempt(f,at,"retry");
      c.assertTrue(w.getBlockState(at).isAir(),"Pending construction reservation prevents old plaque placement");f.town.remove("job");
      var foreign=new JsonObject();foreign.addProperty("id",UUID.randomUUID().toString());
      foreign.add("completed",new JsonArray());foreign.add("residents",new JsonArray());foreign.add("job",pendingJob.deepCopy());
      SettlementState.get(w).towns.add(foreign);
      try {
        plaqueAttempt(f,at,"explicit foreign pending job");
        c.assertTrue(w.getBlockState(at).isAir(),"Actual foreign town reservation blocks the own saved claim");
      } finally { SettlementState.get(w).towns.remove(foreign); }
      var workerSite=at;f.worker.work.putLong("site",workerSite.asLong());plaqueAttempt(f,at,"retry");
      c.assertTrue(w.getBlockState(at).isAir(),"New work-area reservation remains clear");f.worker.work.remove("site");f.town.getAsJsonArray("residents").remove(resident);
      LivingVillages.LOGGER.info("Public plaque FINAL eligibility={}",eligibility(f,at.down(),null));
      c.assertTrue(PublicSpaces.plaqueSafe(w,at,f.building),"Every original safety predicate passes with only the own saved plaque claim");
      plaqueAttempt(f,at,"retry");
      c.assertTrue(w.getBlockEntity(at) instanceof SignBlockEntity,"Cleared original claim retries successfully despite its own reservation");
      c.assertEquals(f.building.get("plaque").getAsLong(),at.asLong(),"Stable plaque identity retained across every deferred retry");
    });
  }

  static int nearbyCobblestone(TestContext c,BlockPos at) {
    return c.getWorld().getEntitiesByClass(net.minecraft.entity.ItemEntity.class,new Box(at).expand(2),
        item->item.getStack().isOf(Items.COBBLESTONE)).stream().mapToInt(item->item.getStack().getCount()).sum();
  }
  static BlockPos deferredExhaustedCell(Fixture f) throws java.io.IOException {
    var c=f.c;var w=c.getWorld();var at=paidMasonry(f);explode(c,at,blast(c,at));
    var file=blastFile(c);var nativeSpent=java.nio.file.Files.readAllBytes(file);
    java.nio.file.Files.write(file,new byte[]{3,1,4});explode(c,at,blast(c,at));
    c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"Actual exhausted blast stays deferred while its ledger proof is unavailable");
    java.nio.file.Files.write(file,nativeSpent);return at;
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void retainedNativeEffectSurvivesFormerDeletionGapAndCallbackExceptions(TestContext c) {
    var w=c.getWorld();
    for(String failure:List.of("before-native-effect","callback-before","callback-drop","callback-after","after-native-effect"))
      try(var f=new Fixture(c)) {
        try {
          var at=deferredExhaustedCell(f);String source=PublicSpaces.identity(f.town,f.building);
          int dropsBefore=nearbyCobblestone(c,at);var nativeCalls=new java.util.concurrent.atomic.AtomicInteger();
          PublicBlastRecovery.effectFault=point->{if(point.equals(failure))throw new java.io.IOException("injected former retirement gap "+point);};
          PublicBlastRecovery.nativeEffect=(world,p,explosion,drops)->{
            nativeCalls.incrementAndGet();
            if(failure.equals("callback-before"))throw new IllegalStateException("actual effect callback before cell mutation");
            PublicBlastRecovery.VANILLA_EFFECT.apply(world,p,explosion,(stack,position)->{
              drops.accept(stack,position);
              if(failure.equals("callback-drop"))throw new IllegalStateException("actual native drop callback before cell mutation");
            });
            if(failure.equals("callback-after"))throw new IllegalStateException("actual effect callback after owned cell mutation");
          };
          PublicBlastRecovery.retry(w);
          c.assertTrue(PublicBlastRecovery.pending(w)>0,"Callback/boundary failure must not retire the original decision");
          var physical=net.minecraft.nbt.NbtIo.readCompressed(PublicBlastRecovery.file(w),net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
          var token=physical.getCompound("pending").getKeys().stream()
              .filter(id->physical.getCompound("pending").getCompound(id).getString("building").equals(source)).findFirst().orElseThrow();
          var retained=physical.getCompound("pending").getCompound(token);
          c.assertEquals(retained.getString("effectOwner"),token,"Checked native file retains effect ownership before the callback boundary");
          boolean alreadyApplied=failure.equals("callback-after")||failure.equals("after-native-effect");
          c.assertEquals(retained.getBoolean("effectObserved"),alreadyApplied,"Only a mutation observed under this decision proves native cell application");
          c.assertEquals(nearbyCobblestone(c,at),dropsBefore,"Failed callback exposes no staged normal drop twice");
          int callsAtFailure=nativeCalls.get();
          PublicBlastRecovery.effectFault=CustodyFile.NONE;
          PublicBlastRecovery.nativeEffect=(world,p,explosion,drops)->{
            nativeCalls.incrementAndGet();PublicBlastRecovery.VANILLA_EFFECT.apply(world,p,explosion,drops);
          };
          // Fresh readers consume the actual retained native record and current cell, not a restored model.
          PublicBlastRecovery.reload(w);PublicSpaces.reloadBlastLedger(w);
          PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);
          c.assertTrue(w.getBlockState(at).isAir(),"The original exhausted cell effect eventually completes");
          c.assertEquals(nativeCalls.get(),callsAtFailure+(alreadyApplied?0:1),"Owned mutation reconciliation never invokes a completed cell effect again");
          c.assertEquals(nearbyCobblestone(c,at),dropsBefore+1,"One successful native cobblestone cell effect produces one normal native drop");
          c.assertEquals(PublicBlastRecovery.pending(w),0,"Confirmed effect retires normally without a permanent hold");
          c.assertEquals(PublicSpaces.ledger(w,false).spent(source),1L,"Retry ordering neither refunds nor grants confirmed protection credit");
        }catch(java.io.IOException ex){throw new AssertionError(ex);}
        finally{PublicBlastRecovery.effectFault=CustodyFile.NONE;PublicBlastRecovery.nativeEffect=PublicBlastRecovery.VANILLA_EFFECT;}
      }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void preparedEffectRechecksOriginalSourceAndPlayerGenerationBeforeRetry(TestContext c) {
    var w=c.getWorld();
    for(String change:List.of("source-removed","source-replaced","player-aba"))try(var f=new Fixture(c)) {
      try {
        var at=deferredExhaustedCell(f);String source=PublicSpaces.identity(f.town,f.building);
        var nativeCalls=new java.util.concurrent.atomic.AtomicInteger();
        PublicBlastRecovery.nativeEffect=(world,p,explosion,drops)->{nativeCalls.incrementAndGet();PublicBlastRecovery.VANILLA_EFFECT.apply(world,p,explosion,drops);};
        PublicBlastRecovery.effectFault=point->{if(point.equals("before-native-effect"))throw new java.io.IOException("pause before original cell effect");};
        PublicBlastRecovery.retry(w);c.assertEquals(nativeCalls.get(),0,"Former deletion boundary leaves native effect uninvoked and retained");
        if(change.equals("source-removed"))f.town.getAsJsonArray("completed").remove(f.building);
        else if(change.equals("source-replaced"))f.building.addProperty("name","Another Source Hall 02");
        else {
          var miner=c.createMockCreativeServerPlayerInWorld();
          miner.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
          miner.refreshPositionAndAngles(at.getX()+.5,at.getY()+1,at.getZ()+.5,0,0);
          try{c.assertTrue(miner.interactionManager.tryBreakBlock(at),"Preparing a deferred effect never locks ordinary player mining");}
          finally{miner.discard();}
          w.setBlockState(at,Blocks.COBBLESTONE.getDefaultState(),Block.FORCE_STATE);
        }
        PublicBlastRecovery.effectFault=CustodyFile.NONE;PublicBlastRecovery.reload(w);PublicSpaces.reloadBlastLedger(w);
        PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);
        c.assertEquals(nativeCalls.get(),0,"Changed source or same-material player generation cannot inherit the old effect");
        c.assertTrue(w.getBlockState(at).isOf(Blocks.COBBLESTONE),"Player/current cell remains intact");
        c.assertEquals(PublicBlastRecovery.pending(w),0,"Invalid original ownership cancels without a permanent lock");
        c.assertEquals(PublicSpaces.ledger(w,false).spent(source),1L,"Cancelling an invalid source does not refund the prior paid point");
      }catch(java.io.IOException ex){throw new AssertionError(ex);}
      finally{PublicBlastRecovery.effectFault=CustodyFile.NONE;PublicBlastRecovery.nativeEffect=PublicBlastRecovery.VANILLA_EFFECT;}
    }
    c.complete();
  }

  static ItemStack queuedNativePayload(String label) {
    var stack=new ItemStack(Items.DIAMOND_PICKAXE);stack.setDamage(37);stack.set(DataComponentTypes.CUSTOM_NAME,Text.literal(label));
    var custom=new net.minecraft.nbt.NbtCompound();custom.putString("external","opaque queued native payload");
    custom.putLongArray("nested",new long[]{Long.MIN_VALUE,0,Long.MAX_VALUE});
    stack.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(custom));return stack;
  }
  static net.minecraft.nbt.NbtCompound queuedRecord(TestContext c,String source) throws java.io.IOException {
    var root=net.minecraft.nbt.NbtIo.readCompressed(PublicBlastRecovery.file(c.getWorld()),net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes());
    return root.getCompound("pending").getKeys().stream().map(id->root.getCompound("pending").getCompound(id))
        .filter(r->r.getString("building").equals(source)).findFirst().orElseThrow();
  }
  static net.minecraft.nbt.NbtCompound savedQueuedItem(TestContext c,BlockPos at,java.util.UUID id) throws java.io.IOException {
    return GraveDisk.chunk(c.getWorld(),new ChunkPos(at),true).getList("Entities",10).stream()
        .map(raw->(net.minecraft.nbt.NbtCompound)raw).filter(raw->raw.containsUuid("UUID")&&raw.getUuid("UUID").equals(id)).findFirst().orElseThrow();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void queuedNativeLootUsesPositivePublicationReceiptsAcrossFailuresAndCollection(TestContext c) {
    var w=c.getWorld();
    for(String boundary:List.of("before-item-spawn","after-private-spawn","entity-write-after","entity-read-before","after-native-proof","before-receipt-save","after-receipt-save","after-publication"))
      try(var f=new Fixture(c)) {
        try {
          var at=deferredExhaustedCell(f);String source=PublicSpaces.identity(f.town,f.building);
          var original=queuedNativePayload("Publication "+boundary);var nativeEffects=new java.util.concurrent.atomic.AtomicInteger();
          PublicBlastRecovery.nativeEffect=(world,p,explosion,drops)->{
            nativeEffects.incrementAndGet();PublicBlastRecovery.VANILLA_EFFECT.apply(world,p,explosion,(stack,where)->drops.accept(original.copy(),where));
          };
          PublicDropPublication.fault=point->{if(point.equals(boundary))throw new java.io.IOException("injected actual queued publication "+point);};
          PublicDropPublication.ioFault=(point,after)->{
            if(boundary.equals("entity-write-after")&&point.equals("entity-write")&&after
                ||boundary.equals("entity-read-before")&&point.equals("entity-read")&&!after)
              throw new java.io.IOException("injected native item IO "+point);
          };
          PublicBlastRecovery.retry(w);
          c.assertTrue(PublicBlastRecovery.pending(w)>0,"Publication failure retains the owned queued payload");
          var record=queuedRecord(c,source);var drop=record.getList("effectDrops",10).getCompound(0);var publication=drop.getCompound("publication");
          c.assertEquals(record.getInt("publishedDrops"),0,"No counter credit before actual publication is reconciled");
          c.assertTrue(drop.getCompound("stack").equals(original.encode(w.getRegistryManager())),"Native components remain byte-equivalent in the actual queue file");
          var id=publication.getUuid("entity");var receiver=new net.minecraft.inventory.SimpleInventory(5);
          var item=(net.minecraft.entity.ItemEntity)w.getEntity(id);
          if(List.of("after-native-proof","before-receipt-save","after-receipt-save","after-publication").contains(boundary)) {
            var actual=savedQueuedItem(c,at,id);
            c.assertTrue(PublicDropPublication.matches(w,actual,publication,drop),"Forced actual native entity bytes provide a typed positive receipt");
            var wrongType=actual.copy();wrongType.putString("id","minecraft:pig");
            c.assertFalse(PublicDropPublication.matches(w,wrongType,publication,drop),"Matching UUID on another entity type is not publication proof");
            var wrongPayload=actual.copy();wrongPayload.put("Item",new ItemStack(Items.DIRT).encode(w.getRegistryManager()));
            c.assertFalse(PublicDropPublication.matches(w,wrongPayload,publication,drop),"Native UUID alone cannot prove a different item or lost components");
            item.discard();var reconstructed=new net.minecraft.entity.ItemEntity(w,0,0,0,ItemStack.EMPTY);reconstructed.readNbt(actual);
            c.assertTrue(w.spawnEntity(reconstructed),"Fresh native item object loads actual region evidence");item=reconstructed;
          }
          if(item!=null) {
            if(boundary.equals("after-receipt-save")||boundary.equals("after-publication")) {
              c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(receiver,item),"Confirmed native ownership remains collectable even before cursor bookkeeping");
              c.assertTrue(ItemStack.areEqual(receiver.getStack(0),original),"Actual native collector receives every original component once");
            } else {
              c.assertFalse(net.minecraft.block.entity.HopperBlockEntity.extract(receiver,item),"Hopper cannot consume an unconfirmed candidate");
              var visitor=c.createMockPlayer(net.minecraft.world.GameMode.SURVIVAL);visitor.getInventory().clear();item.onPlayerCollision(visitor);
              c.assertTrue(visitor.getInventory().isEmpty()&&receiver.isEmpty(),"Player and hopper cannot escape private publication custody");
            }
          }
          PublicDropPublication.fault=CustodyFile.NONE;PublicDropPublication.ioFault=(point,after)->{};
          PublicBlastRecovery.reload(w);PublicSpaces.reloadBlastLedger(w);
          PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);
          c.assertEquals(nativeEffects.get(),1,"Publication retry never repeats the confirmed cell callback");
          c.assertEquals(PublicBlastRecovery.pending(w),0,"Healthy publication finishes without a permanent hold");
          var released=w.getEntity(id);
          if(receiver.isEmpty()) {
            c.assertTrue(released instanceof net.minecraft.entity.ItemEntity,"Retried intent publishes its original stable native UUID");
            c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(receiver,(net.minecraft.entity.ItemEntity)released),"Completed proof releases the native item normally");
          } else c.assertTrue(released==null,"A collected positively published item is not recreated from entity absence");
          c.assertTrue(ItemStack.areEqual(receiver.getStack(0),original),"Exactly one original opaque native payload reaches the collector");
          PublicBlastRecovery.reload(w);PublicBlastRecovery.retry(w);
          c.assertTrue(w.getEntity(id)==null,"Repeated fresh queue recovery cannot duplicate collected native loot");
          c.assertEquals(PublicSpaces.ledger(w,false).spent(source),1L,"Loot publication never changes protection expenditure");
        }catch(java.io.IOException ex){throw new AssertionError(ex);}
        finally{PublicDropPublication.fault=CustodyFile.NONE;PublicDropPublication.ioFault=(point,after)->{};PublicBlastRecovery.nativeEffect=PublicBlastRecovery.VANILLA_EFFECT;}
      }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="publicspaces")
  public void queuedLootRetainsPayloadWhileForeignCellEditsCannotReplayDamage(TestContext c) {
    try(var f=new Fixture(c)) {
      var w=c.getWorld();
      try {
        var at=deferredExhaustedCell(f);String source=PublicSpaces.identity(f.town,f.building);var original=queuedNativePayload("Foreign cell conservation");
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        PublicBlastRecovery.nativeEffect=(world,p,explosion,drops)->{calls.incrementAndGet();PublicBlastRecovery.VANILLA_EFFECT.apply(world,p,explosion,(stack,where)->drops.accept(original.copy(),where));};
        PublicDropPublication.fault=point->{if(point.equals("after-private-spawn"))throw new java.io.IOException("paused native item");};
        PublicBlastRecovery.retry(w);var record=queuedRecord(c,source);var id=record.getList("effectDrops",10).getCompound(0).getCompound("publication").getUuid("entity");
        w.setBlockState(at,Blocks.DIAMOND_BLOCK.getDefaultState(),Block.FORCE_STATE);
        var candidate=(net.minecraft.entity.ItemEntity)w.getEntity(id);candidate.setStack(new ItemStack(Items.DIRT));
        PublicDropPublication.fault=CustodyFile.NONE;PublicBlastRecovery.reload(w);PublicBlastRecovery.retry(w);
        c.assertTrue(candidate.getStack().isOf(Items.DIRT),"Foreign candidate edits are never overwritten by publication retry");
        c.assertFalse(net.minecraft.block.entity.HopperBlockEntity.extract(new net.minecraft.inventory.SimpleInventory(5),candidate),"Foreign payload cannot acquire the original native publication receipt");
        c.assertTrue(queuedRecord(c,source).getList("effectDrops",10).getCompound(0).getCompound("stack").equals(original.encode(w.getRegistryManager())),"Original earned payload remains retained while foreign candidate needs repair");
        candidate.setStack(original.copy());PublicBlastRecovery.reload(w);PublicBlastRecovery.retry(w);PublicBlastRecovery.retry(w);
        c.assertTrue(w.getBlockState(at).isOf(Blocks.DIAMOND_BLOCK),"Settling earned queued loot never damages a later foreign/player cell");
        c.assertEquals(calls.get(),1,"Foreign edit does not cause the old native callback to replay");
        var receiver=new net.minecraft.inventory.SimpleInventory(5);var item=(net.minecraft.entity.ItemEntity)w.getEntity(id);
        c.assertTrue(net.minecraft.block.entity.HopperBlockEntity.extract(receiver,item),"Repaired publication releases the original native payload");
        c.assertTrue(ItemStack.areEqual(receiver.getStack(0),original),"Foreign cell edit cannot erase or duplicate already earned staged loot");
        c.assertEquals(PublicBlastRecovery.pending(w),0,"No permanent hold substitutes for reconciliation");
      }catch(java.io.IOException ex){throw new AssertionError(ex);}
      finally{PublicDropPublication.fault=CustodyFile.NONE;PublicDropPublication.ioFault=(point,after)->{};PublicBlastRecovery.nativeEffect=PublicBlastRecovery.VANILLA_EFFECT;}
    }
    c.complete();
  }

}
