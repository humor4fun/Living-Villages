package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Native file barriers and physical collector checks; not a JSON-only prototype. */
public class HostileSitesGameTests implements FabricGameTest {
  private JsonObject camp(TestContext c) {
    var at = c.getAbsolutePos(new BlockPos(2, 2, 2)); var w = c.getWorld();
    for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++) {
      w.setBlockState(at.add(x,-1,z),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
      w.setBlockState(at.add(x,0,z),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      w.setBlockState(at.add(x,1,z),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
    }
    var t= new JsonObject(); t.addProperty("id",UUID.randomUUID().toString());t.addProperty("name","Hostile lifecycle test");
    t.addProperty("faction","pillager");t.addProperty("defeated",false);t.addProperty("builder","");
    t.addProperty("x",at.getX());t.addProperty("y",at.getY());t.addProperty("z",at.getZ());
    t.addProperty("last",w.getTime());t.addProperty("paused",true);t.addProperty("bank",0);t.addProperty("age",0);
    t.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());
    for(String key:List.of("founders","residents","completed","stores"))t.add(key,new JsonArray());
    t.add("credit",new JsonObject());t.getAsJsonArray("founders").add(UUID.randomUUID().toString());
    SettlementState.get(w).towns.add(t);return t;
  }
  private JsonObject diskTown(TestContext c,JsonObject t)throws Exception{
    var w=c.getWorld();var n=NbtIo.readCompressed(GraveDisk.dimension(w).resolve("data/living_villages.dat"),NbtSizeTracker.ofUnlimitedBytes());
    var state=SettlementState.read(n.getCompound("data"),w.getRegistryManager());
    return state.towns.asList().stream().map(JsonElement::getAsJsonObject).filter(x->x.get("id").equals(t.get("id"))).findFirst().orElseThrow();
  }
  private void cleanup(TestContext c,JsonObject t){
    var w=c.getWorld();if(t.has("hostileSites")){
      for(var s:NativeHostileSites.sites(t))w.setBlockState(BlockPos.fromLong(s.getAsJsonObject().get("pos").getAsLong()),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
      var j=NativeHostileSites.journal(t);if(j.has("reward")&&j.getAsJsonObject("reward").has("pos"))w.setBlockState(BlockPos.fromLong(j.getAsJsonObject("reward").get("pos").getAsLong()),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
    }
    for(String id:NativeHostileSites.members(t)){var e=w.getEntity(UUID.fromString(id));if(e!=null)e.discard();}
    SettlementState.get(w).towns.remove(t);NativeHostileSites.FAULT.remove();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeSitesCountUnloadedSurvivorsAndBothFinalOrders(TestContext c)throws Exception{
    var w=c.getWorld();
    for(boolean siteFirst:List.of(false,true)){
      var t=camp(c);NativeHostileSites.inspect(w,t);var site=NativeHostileSites.sites(t).get(0).getAsJsonObject();
      var at=BlockPos.fromLong(site.get("pos").getAsLong());String founder=t.getAsJsonArray("founders").get(0).getAsString();
      c.assertTrue(w.getBlockState(at).isOf(VillageBlocks.SPAWN_SITE),"Actual visibly marked native site");
      if(siteFirst){w.setBlockState(at,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,at,null);c.assertTrue(!NativeFactions.defeated(t),"Unloaded founder remains alive");}
      NativeFactions.death(w,founder);if(!siteFirst){c.assertTrue(!NativeFactions.defeated(t),"Intact site prevents kill-only defeat");w.setBlockState(at,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,at,null);}
      c.assertTrue(NativeFactions.defeated(t),"Both conditions produce permanent defeat");
      var copy=diskTown(c,t);
      c.assertTrue(NativeHostileSites.sites(copy).get(0).getAsJsonObject().get("phase").getAsString().equals("destroyed"),"Tombstone survives native NBT read");cleanup(c,t);
    }c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeForemanAndProfessionReplenishThroughIntactSiteWithRealEntitySave(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);NativeHostileSites.inspect(w,t);
    var foreman=NativeHostileSites.foreman(w,t);c.assertTrue(foreman!=null&&foreman.hostile(),"Real hostile foreman");
    var before=t.getAsJsonObject("credit").deepCopy();String old=foreman.getUuidAsString();
    NativeFactions.death(w,old);foreman.discard();
    c.assertTrue(NativeHostileSites.foreman(w,t)==null,"Shared 400 tick bound");
    var record=new JsonObject();record.addProperty("bed",SettlementRuntime.pos(t).asLong());record.addProperty("role","farmer");
    var worker=NativeHostileSites.spawn(w,t,record,w.getTime()+400);
    c.assertTrue(worker!=null&&worker.role().equals("farmer")&&worker.hostile(),"Profession and faction retained");
    var saved=GraveDisk.chunk(w,worker.getChunkPos(),true);boolean present=false;
    for(var e:saved.getList("Entities",10))if(((NbtCompound)e).containsUuid("UUID")&&((NbtCompound)e).getUuid("UUID").equals(worker.getUuid()))present=true;
    c.assertTrue(present,"Independent physical entity file contains reserved identity");
    c.assertTrue(before.equals(t.getAsJsonObject("credit")),"Replenishment neither mints nor debits supplies");
    cleanup(c,t);c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeRewardIndependentChunkReceiptCollectorAndStaleTownNeverDuplicate(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);NativeHostileSites.inspect(w,t);var player=c.createMockCreativeServerPlayerInWorld();
    var center=SettlementRuntime.pos(t);player.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
    NativeHostileSites.credit(t,player);NativeFactions.death(w,t.getAsJsonArray("founders").get(0).getAsString(),player);
    var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,player);
    // Fail AFTER physical file force/readback and BEFORE advancing town phase.
    NativeHostileSites.FAULT.set(boundary->{if(boundary.equals("after-marker-flush"))throw new IOException("Injected post-physical-save interruption");});
    try{NativeHostileSites.reward(w,t);throw new AssertionError("Expected injected IO failure");}catch(IOException expected){}
    NativeHostileSites.FAULT.remove();var old=diskTown(c,t);
    SettlementState.get(w).towns.remove(t);SettlementState.get(w).towns.add(old);t=old;
    var r=NativeHostileSites.journal(t).getAsJsonObject("reward");var at=BlockPos.fromLong(r.get("pos").getAsLong());
    c.assertTrue(w.getBlockState(at).isOf(VillageBlocks.VICTORY),"Real physical achievement monument");
    String key="reward:"+t.get("id").getAsString();c.assertTrue(NativeHostileSites.diskReceipt(w,at,key),"Independent forced region bytes contain receipt");
    // Collector removes physical output while the independently saved town is still placing.
    w.breakBlock(at,true,player);w.getChunkManager().save(true);
    NativeHostileSites.reward(w,t);NativeHostileSites.reward(w,t);
    c.assertTrue(!w.getBlockState(at).isOf(VillageBlocks.VICTORY),"Collected reward never regenerates");
    c.assertTrue(r.get("phase").getAsString().equals("placed"),"Receipt reconciles old town without replay");cleanup(c,t);c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeRewardPreservesForeignInventoryAndRetriesPlacementFailure(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);NativeHostileSites.inspect(w,t);var player=c.createMockCreativeServerPlayerInWorld();var center=SettlementRuntime.pos(t);
    player.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
    // Pinned LivingEntity.getYaw(1) reads headYaw, which refreshPositionAndAngles does not set.
    player.setHeadYaw(0);player.setBodyYaw(0);player.setPitch(0);
    var facing=player.getRotationVec(1);double length=Math.hypot(facing.x,facing.z);
    c.assertTrue(length>=.01,"Actual native reward ray has a horizontal direction");
    var candidates=new ArrayList<BlockPos>();var chests=new HashMap<BlockPos,net.minecraft.block.entity.BlockEntity>();
    for(int distance=3;distance<=8;distance++){
      var at=BlockPos.ofFloored(player.getX()+facing.x/length*distance,player.getY(),player.getZ()+facing.z/length*distance);
      candidates.add(at);w.setBlockState(at,Blocks.CHEST.getDefaultState(),Block.FORCE_STATE);chests.put(at,w.getBlockEntity(at));
    }
    c.assertEquals(new HashSet<>(candidates).size(),6,"Six distinct actual production-ray candidate cells");
    var foreign=candidates.get(0);var inv=NativeInventories.at(w,foreign);var item=new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND);
    item.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Preserve exact inventory"));inv.setStack(0,item.copy());
    NativeFactions.death(w,t.getAsJsonArray("founders").get(0).getAsString(),player);
    var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,player);
    var r=NativeHostileSites.journal(t).getAsJsonObject("reward");var credited=UUID.fromString(r.getAsJsonObject("credit").get("id").getAsString());
    var resolved=w.getServer().getPlayerManager().getPlayer(credited);
    if(resolved==null&&w.getEntity(credited) instanceof net.minecraft.server.network.ServerPlayerEntity loaded)resolved=loaded;
    c.assertTrue(credited.equals(player.getUuid())&&resolved==player&&resolved.getServerWorld()==w,"Production resolves the exact credited fixture actor in this world");
    var actual=resolved.getRotationVec(1);double actualLength=Math.hypot(actual.x,actual.z);
    String diagnostic="credited="+credited+" actor="+resolved.getUuidAsString()+" bodyYaw="+resolved.getYaw()+" headYaw="+resolved.getHeadYaw()
        +" pitch="+resolved.getPitch()+" rotationVec="+actual+" candidates="+candidates;
    LivingVillages.LOGGER.info("Hostile blocked reward BEFORE {}",diagnostic);
    c.assertTrue(actualLength>=.01,"Resolved production ray remains horizontal: "+diagnostic);
    for(int distance=3;distance<=8;distance++){
      var at=BlockPos.ofFloored(resolved.getX()+actual.x/actualLength*distance,resolved.getY(),resolved.getZ()+actual.z/actualLength*distance);
      c.assertEquals(at,candidates.get(distance-3),"Exact resolved-actor production candidate: "+diagnostic);
      c.assertTrue(w.isChunkLoaded(at)&&w.getBlockState(at).isOf(Blocks.CHEST)&&w.getBlockEntity(at)==chests.get(at)
          &&chests.get(at)!=null&&w.getBlockState(at.down()).isSolidBlock(w,at.down())&&!NativeHostileSites.safe(w,at),
          "Every one of the six actual reward candidates is a supported blocked native chest: "+at+" "+diagnostic);
    }
    NativeHostileSites.reward(w,t);
    c.assertTrue(r.get("phase").getAsString().equals("pending"),"Blocked footprint defers: "+diagnostic+" reward="+r);
    c.assertTrue(net.minecraft.item.ItemStack.areEqual(item,inv.getStack(0)),"Named native item and foreign chest unchanged");
    var selected=candidates.get(1);w.setBlockState(selected,Blocks.AIR.getDefaultState());
    c.assertTrue(NativeHostileSites.safe(w,selected),"Selected actual production candidate becomes genuinely eligible: "+diagnostic);
    NativeHostileSites.reward(w,t);
    c.assertTrue(r.get("phase").getAsString().equals("placed"),"Cleared forward position retries successfully");
    c.assertEquals(BlockPos.fromLong(r.get("pos").getAsLong()),selected,"Retry places at the one cleared actual ray candidate");
    c.assertTrue(w.getBlockState(selected).isOf(VillageBlocks.VICTORY)&&NativeHostileSites.diskReceipt(w,selected,"reward:"+r.get("id").getAsString()),
        "Original reward has a real monument and independently read durable native receipt");
    c.assertEquals(candidates.stream().filter(at->w.getBlockState(at).isOf(VillageBlocks.VICTORY)).count(),1L,"Exactly one original reward projection");
    for(var at:candidates)if(!at.equals(selected))c.assertTrue(w.getBlockState(at).isOf(Blocks.CHEST)&&w.getBlockEntity(at)==chests.get(at),"All other original foreign chest identities remain intact");
    c.assertTrue(net.minecraft.item.ItemStack.areEqual(item,inv.getStack(0)),"Retry preserves the exact original named diamond and count");
    for(int slot=1;slot<inv.size();slot++)c.assertTrue(inv.getStack(slot).isEmpty(),"No extra item credits in the original foreign chest");
    cleanup(c,t);c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="hostile-spawn-retry",tickLimit=100)
  public void nativeSpawnReservationAndPhysicalEntitySaveRetryWithoutDuplicatingIdentity(TestContext c)throws Exception{
    var w=c.getWorld();var boundaries=List.of("before-state-write","after-entity-flush");
    var phase=new int[]{0};var town=new JsonObject[]{null};var reserved=new String[]{null};
    var founder=new WorkerEntity[]{null};
    var waiting=new String[]{""};var finished=new java.util.concurrent.atomic.AtomicBoolean();
    Runnable tidy=()->{
      NativeHostileSites.FAULT.remove();
      if(town[0]!=null){cleanup(c,town[0]);town[0]=null;}founder[0]=null;
    };
    // Register once. Recovery and entity IO must be observed across real native ticks.
    c.runAtEveryTick(()->{
      if(finished.get())return;
      try{
        c.assertTrue(c.getTick()<100,"Spawn recovery did not finish within its original 100 ticks: boundary="+
            boundaries.get(phase[0])+" uuid="+reserved[0]+" waiting="+waiting[0].substring(0,Math.min(256,waiting[0].length())));
        if(town[0]==null){
          var t=camp(c);town[0]=t;SettlementState.get(w).towns.remove(t);
          // Keep the unpublished physical camp out of the ordinary hostile scheduler.
          var near=SettlementRuntime.pos(t);var chunk=new ChunkPos(near);
          var center=new BlockPos(chunk.getStartX()+8,near.getY(),chunk.getStartZ()+8);
          t.addProperty("x",center.getX());t.addProperty("z",center.getZ());
          for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
            w.setBlockState(center.add(x,-1,z),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
            w.setBlockState(center.add(x,0,z),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
            w.setBlockState(center.add(x,1,z),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);
          }
          var actual=VillageEntities.PILLAGER_RESIDENT.create(w);
          c.assertTrue(actual!=null,"Physical hostile camp needs its original native founder");founder[0]=actual;actual.membership(t);actual.role("citizen");
          actual.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
          actual.setPersistent();actual.setAiDisabled(true);actual.setNoGravity(true);actual.setInvulnerable(true);
          t.getAsJsonArray("founders").remove(0);t.getAsJsonArray("founders").add(actual.getUuidAsString());
          c.assertTrue(w.spawnEntity(actual),"Native engine admits the physical camp founder");
          return;
        }
        if(reserved[0]==null){
          var t=town[0];var actual=founder[0];
          if(w.getEntity(actual.getUuid())!=actual)return;
          try{
            w.save(null,true,false);
            long saved=GraveDisk.chunk(w,actual.getChunkPos(),true).getList("Entities",10).stream()
                .filter(e->e instanceof NbtCompound n&&n.containsUuid("UUID")&&n.getUuid("UUID").equals(actual.getUuid())).count();
            if(saved!=1){waiting[0]="Awaiting the original native founder save";return;}
          }catch(IOException pending){
            if(!pending.toString().equals(waiting[0]))pending.printStackTrace(System.err);
            waiting[0]=pending.toString();return;
          }
          c.assertTrue(w.getEntity(actual.getUuid())==actual&&actual.isAlive(),"Original physical founder is tracked before fault injection");
          SettlementState.get(w).towns.add(t);NativeHostileSites.inspect(w,t);var boundary=boundaries.get(phase[0]);
          var injected=new java.util.concurrent.atomic.AtomicBoolean();
          NativeHostileSites.FAULT.set(name->{if(name.equals(boundary)){injected.set(true);throw new IOException("Injected "+boundary);}});
          try{c.assertTrue(NativeHostileSites.foreman(w,t)==null,"Injected native boundary defers operation");}
          finally{NativeHostileSites.FAULT.remove();}
          c.assertTrue(injected.get(),"Selected actual native fault boundary was injected: "+boundary);
          var op=NativeHostileSites.journal(t).getAsJsonObject("spawn");reserved[0]=op.get("uuid").getAsString();
          var staged=w.getEntity(UUID.fromString(reserved[0]));
          if(staged instanceof WorkerEntity held){
            var pinned=held.getPos();held.setVelocity(4,-2,4);held.tick();
            c.assertTrue(held.getPos().equals(pinned)&&!held.isPushable(),"Physical staging cannot migrate to an unrecorded entity file");
          }
          return;
        }
        var t=town[0];var id=reserved[0];net.minecraft.entity.Entity actor;
        if(NativeHostileSites.journal(t).has("spawn")){
          c.assertEquals(NativeHostileSites.journal(t).getAsJsonObject("spawn").get("uuid").getAsString(),id,
              "Pending native retries keep the exact original reservation");
          try{actor=NativeHostileSites.recoverSpawn(w,t);}
          catch(IOException pending){
            if(!pending.toString().equals(waiting[0]))pending.printStackTrace(System.err);
            waiting[0]=pending.toString();
            c.assertTrue(NativeHostileSites.journal(t).has("spawn")&&
                NativeHostileSites.journal(t).getAsJsonObject("spawn").get("uuid").getAsString().equals(id),
                "Unproven native IO retains the same pending identity");
            c.assertTrue(w.getEntitiesByClass(WorkerEntity.class,new Box(SettlementRuntime.pos(t)).expand(16),
                e->e.getUuidAsString().equals(id)).size()<=1,"Waiting native IO cannot create another reserved actor");
            return;
          }
        }else{
          // The ordinary settlement tick may have completed this same recovery first.
          actor=w.getEntity(UUID.fromString(id));
        }
        if(actor==null)return;
        c.assertTrue(actor instanceof WorkerEntity,"Reserved native identity resolves to the actual worker type");
        c.assertTrue(actor!=null&&actor.getUuidAsString().equals(id),"Retry retains reserved identity");
        var fromDisk=diskTown(c,t);c.assertTrue(fromDisk.get("builder").getAsString().equals(id),"Checked independent state file owns exact actor");
        c.assertTrue(!NativeHostileSites.journal(fromDisk).has("spawn"),"Native actor receipt allows retirement");
        var entities=w.getEntitiesByClass(WorkerEntity.class,new Box(SettlementRuntime.pos(t)).expand(16),e->e.getUuidAsString().equals(id));
        c.assertEquals(entities.size(),1,"Physical native UUID exists once");
        c.assertTrue(w.getEntity(founder[0].getUuid())==founder[0]&&founder[0].isAlive(),
            "Retry preserves the original native camp founder");
        long persisted=GraveDisk.chunk(w,actor.getChunkPos(),true).getList("Entities",10).stream()
            .filter(e->e instanceof NbtCompound n&&n.containsUuid("UUID")&&n.getUuid("UUID").toString().equals(id)).count();
        c.assertEquals(persisted,1L,"Independent saved entity bytes contain the original native UUID exactly once");
        tidy.run();phase[0]++;reserved[0]=null;waiting[0]="";
        if(phase[0]==boundaries.size()){finished.set(true);c.complete();}
      }catch(Throwable failure){
        finished.set(true);failure.printStackTrace(System.err);
        try{tidy.run();}catch(Throwable cleanupFailure){failure.addSuppressed(cleanupFailure);}
        String text=failure.toString();throw new AssertionError("Native spawn retry fixture: "+
            text.substring(0,Math.min(512,text.length())),failure);
      }
    });
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeObservedDeathEventCreditsPlayerAndUnloadedUuidStillCounts(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);var player=c.createMockCreativeServerPlayerInWorld();
    var at=SettlementRuntime.pos(t);var founder=net.minecraft.entity.EntityType.PILLAGER.create(w);
    founder.refreshPositionAndAngles(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);founder.setPersistent();w.spawnEntity(founder);
    t.getAsJsonArray("founders").remove(0);t.getAsJsonArray("founders").add(founder.getUuidAsString());
    String unloaded=UUID.randomUUID().toString();t.getAsJsonArray("founders").add(unloaded);
    NativeHostileSites.inspect(w,t);var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());
    w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,player);
    founder.damage(w.getDamageSources().playerAttack(player),Float.MAX_VALUE);
    c.assertTrue(!NativeHostileSites.members(t).contains(founder.getUuidAsString()),"Actual registered native death event releases founder");
    c.assertTrue(!NativeFactions.defeated(t),"Unloaded saved UUID still prevents defeat");
    NativeFactions.death(w,unloaded);c.assertTrue(NativeFactions.defeated(t),"Final observed identity releases last survivor");
    c.assertTrue(NativeHostileSites.journal(t).getAsJsonObject("reward").getAsJsonObject("credit").get("id").getAsString().equals(player.getUuidAsString()),"Non-player final action retains participating player credit");cleanup(c,t);c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeRewardEveryReachableSavePrefixKeepsSingleProjectionAndDefersUnsafeCollection(TestContext c)throws Exception{
    var w=c.getWorld();
    for(String boundary:List.of("before-state-write","after-state-write","before-marker-flush","after-marker-flush")){
      var t=camp(c);NativeHostileSites.inspect(w,t);var player=c.createMockCreativeServerPlayerInWorld();var center=SettlementRuntime.pos(t);
      player.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
      NativeFactions.death(w,t.getAsJsonArray("founders").get(0).getAsString(),player);
      var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());
      w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,player);
      NativeHostileSites.FAULT.set(name->{if(name.equals(boundary))throw new IOException("Injected "+boundary);});
      try{NativeHostileSites.reward(w,t);throw new AssertionError("Expected interruption "+boundary);}catch(IOException expected){}
      NativeHostileSites.FAULT.remove();var live=NativeHostileSites.journal(t).getAsJsonObject("reward");
      BlockPos at=live.has("pos")?BlockPos.fromLong(live.get("pos").getAsLong()):null;
      boolean physical=at!=null&&w.getBlockState(at).isOf(VillageBlocks.VICTORY);
      if(physical&&boundary.equals("before-marker-flush")){
        c.assertTrue(NativeHostileSites.removalPending(w,at),"Unproved native output is not collectible");
        c.assertTrue(!w.breakBlock(at,true,player),"Actual native collector is refused before drops/removal");
        c.assertTrue(w.getBlockState(at).isOf(VillageBlocks.VICTORY),"Exact provisional projection retained");
      }
      if(physical&&boundary.equals("after-marker-flush")){
        c.assertTrue(NativeHostileSites.diskReceipt(w,at,"reward:"+t.get("id").getAsString()),"Independent physical region proves output");
        c.assertTrue(w.breakBlock(at,true,player),"Collector allowed only after durable proof");
      }
      // A new town object comes from its independent native state file. The
      // physical world is kept independently; no completion flag fabricates it.
      var old=diskTown(c,t);SettlementState.get(w).towns.remove(t);SettlementState.get(w).towns.add(old);t=old;
      NativeHostileSites.reward(w,t);NativeHostileSites.reward(w,t);
      var recovered=NativeHostileSites.journal(t).getAsJsonObject("reward");var finalAt=BlockPos.fromLong(recovered.get("pos").getAsLong());
      c.assertTrue(recovered.get("phase").getAsString().equals("placed"),"Retried native prefix completes");
      c.assertTrue(w.getBlockState(finalAt).isOf(VillageBlocks.VICTORY)!=boundary.equals("after-marker-flush"),"Exactly one physical projection or the independently collected award, never both");
      cleanup(c,t);
    }c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeEnvironmentalVictoryHasExplicitCheckedMultiplayerClaim(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);NativeHostileSites.inspect(w,t);var center=SettlementRuntime.pos(t);
    NativeFactions.death(w,t.getAsJsonArray("founders").get(0).getAsString());
    var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,null);
    var alice=c.createMockCreativeServerPlayerInWorld();alice.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
    NativeHostileSites.claim(alice,t.get("id").getAsString());NativeHostileSites.claim(alice,t.get("id").getAsString());
    var bob=c.createMockCreativeServerPlayerInWorld();bob.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);boolean rejected=false;
    try{NativeHostileSites.claim(bob,t.get("id").getAsString());}catch(IllegalArgumentException expected){rejected=true;}
    c.assertTrue(rejected,"Second player cannot steal a checked explicit claim");
    c.assertTrue(NativeHostileSites.journal(diskTown(c,t)).getAsJsonObject("reward").getAsJsonObject("credit").get("id").getAsString().equals(alice.getUuidAsString()),"Independent native file keeps claimant");
    cleanup(c,t);c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeMarkersRejectProtectedCompletedAndPendingBuildingFootprints(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);var center=SettlementRuntime.pos(t);var at=center.south(3);
    var building=new JsonObject();building.addProperty("x",center.getX()-10);building.addProperty("y",center.getY()-1);building.addProperty("z",center.getZ()-10);
    building.addProperty("w",21);building.addProperty("h",3);building.addProperty("d",21);t.getAsJsonArray("completed").add(building);
    c.assertTrue(!NativeHostileSites.safe(w,at),"Clear protected building volume is unsafe for marker/reward");
    NativeHostileSites.init(w,t);c.assertTrue(NativeHostileSites.sites(t).isEmpty(),"No spawn marker appears in clear protected footprint");
    t.getAsJsonArray("completed").remove(building);
    var job=new JsonObject();job.addProperty("x",at.getX());job.addProperty("y",at.getY());job.addProperty("z",at.getZ());t.add("job",job);
    c.assertTrue(!NativeHostileSites.safe(w,at),"Pending native construction reservation is unsafe");
    t.remove("job");c.assertTrue(NativeHostileSites.safe(w,at),"Independent unprotected air/support remains eligible");cleanup(c,t);c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE)
  public void nativeInscriptionAndStructuredReceiptAreOneAutomaticOwnedProjection(TestContext c)throws Exception{
    var w=c.getWorld();var t=camp(c);NativeHostileSites.inspect(w,t);var player=c.createMockCreativeServerPlayerInWorld();var center=SettlementRuntime.pos(t);
    player.refreshPositionAndAngles(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
    NativeFactions.death(w,t.getAsJsonArray("founders").get(0).getAsString(),player);
    var site=BlockPos.fromLong(NativeHostileSites.sites(t).get(0).getAsJsonObject().get("pos").getAsLong());w.setBlockState(site,Blocks.AIR.getDefaultState());NativeHostileSites.broken(w,site,player);
    NativeHostileSites.reward(w,t);var r=NativeHostileSites.journal(t).getAsJsonObject("reward");var at=BlockPos.fromLong(r.get("pos").getAsLong());
    var marker=(HostileMarkerBlockEntity)w.getBlockEntity(at);String text=marker.inscription;
    c.assertTrue(marker.shown&&text.startsWith("Permanent victory!"),"Message is automatically visible on actual native reward");
    NativeHostileSites.reward(w,t);c.assertTrue(w.getBlockEntity(at)==marker&&marker.inscription.equals(text),"Retry upserts same inscription, no extra message entity");
    var receipt=NativeHostileSites.receipts(w,at).getCompound(marker.key);
    c.assertTrue(receipt.getInt("version")==1&&receipt.getString("phase").equals("issued")&&receipt.getString("inscription").equals(text),"Structured identity+message receipt");
    c.assertTrue(NativeHostileSites.diskReceipt(w,at,marker.key),"Independent physical palette and native BE identity proved");
    String key=marker.key;w.breakBlock(at,true,player);w.getChunkManager().save(true);
    c.assertTrue(NativeHostileSites.receipts(w,at).getCompound(key).getString("phase").equals("retired"),"Actual removal retains historical retirement receipt");
    NativeHostileSites.reward(w,t);c.assertTrue(w.getBlockEntity(at)==null,"Historical receipt prevents remint");cleanup(c,t);c.complete();
  }

}
