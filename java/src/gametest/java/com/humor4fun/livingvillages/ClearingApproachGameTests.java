package com.humor4fun.livingvillages;

import java.nio.file.Files;
import java.util.*;
import com.google.gson.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Authored actual native approach/provenance tests. No native execution is claimed by source registration. */
public class ClearingApproachGameTests implements FabricGameTest {
  private static WorkerEntity worker(net.minecraft.server.world.ServerWorld w,BlockPos feet) {
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,0);worker.role("miner");w.spawnEntity(worker);worker.pack().setStack(0,new ItemStack(Items.DIAMOND_PICKAXE));return worker;
  }
  private static void floor(net.minecraft.server.world.ServerWorld w,BlockPos p,int length) {
    for(int n=0;n<=length;n++){var at=p.east(n);w.getChunk(at);w.setBlockState(at.down(),Blocks.STONE.getDefaultState());w.setBlockState(at,Blocks.AIR.getDefaultState());w.setBlockState(at.up(),Blocks.AIR.getDefaultState());}
  }
  private static boolean refused(net.minecraft.server.world.ServerWorld w,WorkerEntity worker,BlockPos target) {
    try{ClearingHarvest.safeFace(w,worker,target);return false;}catch(java.io.IOException expected){return true;}
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-approach-los",tickLimit=400)
  public void actualNativeRaycastAndLivingSupportPreventHiddenFaceAndOwnFloorToolIssuance(TestContext c)throws Exception {
    var w=c.getWorld();var feet=c.getAbsolutePos(new BlockPos(1,2,3));floor(w,feet,4);var target=feet.east(3);w.setBlockState(target,Blocks.DIAMOND_ORE.getDefaultState());ClearingSourceGameTests.fixtureNatural(w,target);var worker=worker(w,feet);
    c.assertFalse(refused(w,worker,target),"Actual native outline ray reaches the exposed natural fixture face");
    for(int y=0;y<3;y++)w.setBlockState(feet.east().up(y),Blocks.STONE.getDefaultState());
    c.assertTrue(refused(w,worker,target),"Distance alone cannot authorize a face behind actual native collision/outline geometry");
    for(int y=0;y<3;y++)w.setBlockState(feet.east().up(y),Blocks.AIR.getDefaultState());
    ClearingSourceGameTests.fixtureNatural(w,feet.down());c.assertTrue(refused(w,worker,feet.down()),"Never remove the worker's own occupied support");
    var other=worker(w,target.up());c.assertTrue(refused(w,worker,target),"Another living worker's support is protected too");
    var j=new ClearingJournal(Files.createTempDirectory("lv-approach-los-").resolve("wal.nbt"),(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(target.asLong(),NativeCatalog.encode(w.getBlockState(target))));var output=feet.south();w.setBlockState(output,Blocks.BARREL.getDefaultState());
    boolean denied=false;try{new ClearingHarvest(w,j,(a,b)->{}).begin(order,worker,target,NativeCatalog.encode(w.getBlockState(target)),output,PickaxeItem.class);}catch(java.io.IOException safe){denied=true;}
    c.assertTrue(denied&&j.ids().isEmpty()&&worker.pack().getStack(0).isOf(Items.DIAMOND_PICKAXE)&&w.getBlockState(target).isOf(Blocks.DIAMOND_ORE),"Unsafe face never issues native tool authority or removes the source");other.discard();worker.discard();c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-approach-tool",tickLimit=500)
  public void nativeStandingSupportLostAtPrivateToolWriteLeavesOriginalToolAndOreIntact(TestContext c)throws Exception {
    var w=c.getWorld();var feet=c.getAbsolutePos(new BlockPos(1,2,3));floor(w,feet,4);var target=feet.east(2);var output=feet.south();w.setBlockState(target,Blocks.DIAMOND_ORE.getDefaultState());w.setBlockState(output,Blocks.BARREL.getDefaultState());ClearingSourceGameTests.fixtureNatural(w,target);var worker=worker(w,feet);var original=worker.pack().getStack(0).copy();
    var j=new ClearingJournal(Files.createTempDirectory("lv-approach-tool-").resolve("wal.nbt"),(a,b)->{});var order=UUID.randomUUID();j.authorize(order,Map.of(target.asLong(),NativeCatalog.encode(w.getBlockState(target))));boolean[] hit={false},done={false};int[] ticks={0};
    var producer=new ClearingHarvest(w,j,(name,after)->{if(!hit[0]&&name.equals("worker-entity-write")&&!after){hit[0]=true;w.setBlockState(feet.down(),Blocks.AIR.getDefaultState());}});String id=producer.begin(order,worker,target,NativeCatalog.encode(w.getBlockState(target)),output,PickaxeItem.class);
    c.runAtEveryTick(()->{if(done[0])return;try{c.assertTrue(++ticks[0]<400,"Bounded real native tool-write interference fixture");producer.step(id,hit[0],false);if(!j.get(id).getString("phase").equals("aborted"))return;
      c.assertTrue(hit[0]&&ItemStack.areEqual(original,worker.pack().getStack(0))&&w.getBlockState(target).isOf(Blocks.DIAMOND_ORE),"Changed support stops tool debit and keeps original physical ore/tool");
      c.assertEquals(ClearingToolIssue.evidence(w,id,j.get(id)).outcome(),ClearingToolIssue.Outcome.ORIGINAL_PUBLIC,"Actual forced entity-region preimage proves original public tool; no inferred debit");producer.retire(id);j.finishOrder(order);done[0]=true;worker.discard();c.complete();
    }catch(ClearingHarvest.Wait expectedChangedStand){}catch(Exception ex){throw new RuntimeException(ex);}});
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-approach-path",tickLimit=400)
  public void nativeOneStepNavigationStopsBeforeChangedSupportAndRejectsGapWaterAndRoof(TestContext c)throws Exception {
    var w=c.getWorld();var feet=c.getAbsolutePos(new BlockPos(1,2,3));floor(w,feet,3);var worker=worker(w,feet);var next=feet.east();
    c.assertTrue(ClearingApproach.edge(w,feet,next),"Actual loaded dry supported native edge");ClearingApproach.walk(w,worker,next);c.assertTrue(ClearingApproach.moving(worker),"Actual EntityNavigation path was installed");w.setBlockState(next.down(),Blocks.AIR.getDefaultState());
    c.assertFalse(ClearingApproach.edge(w,feet,next),"No route across a missing support");w.setBlockState(feet.east(2),Blocks.WATER.getDefaultState());c.assertFalse(ClearingApproach.stand(w,feet.east(2)),"No swimming shortcut");w.setBlockState(feet.east(3).up(),Blocks.STONE.getDefaultState());c.assertFalse(ClearingApproach.stand(w,feet.east(3)),"No one-block headroom shortcut");
    int[] ticks={0};c.runAtEveryTick(()->{if(++ticks[0]!=3)return;c.assertFalse(ClearingApproach.moving(worker),"Per-native-tick guard stopped invalid route before a step over the gap");c.assertEquals(worker.getBlockPos(),feet,"Worker retained its actual original supported standing cell");var velocity=worker.getVelocity();c.assertTrue(velocity.x*velocity.x+velocity.z*velocity.z<0.000001,"Invalid checked edge cancels residual native horizontal movement as well as its path");worker.discard();c.complete();});
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-native-generation",tickLimit=500)
  public void actualNewChunkGenerationRetainsEarlierLoadListenerMutationInsteadOfCertifyingIt(TestContext c)throws Exception {
    var w=c.getWorld();var requested=c.getAbsolutePos(new BlockPos(131072,40,131072));var at=new BlockPos((requested.getX()>>4)*16+8,requested.getY(),(requested.getZ()>>4)*16+8);var chunkAt=new ChunkPos(at);boolean[] active={true},loaded={false};
    ServerChunkEvents.CHUNK_LOAD.register((world,chunk)->{if(active[0]&&world==w&&chunk.getPos().equals(chunkAt)){loaded[0]=true;
      var ledger=new NbtCompound();ledger.putInt("version",1);var cells=new NbtCompound();var owned=new NbtCompound();owned.putString("owner","generation-fixture");owned.putBoolean("active",true);owned.putLong("revision",4);cells.put(Long.toString(at.asLong()),owned);ledger.put("cells",cells);((AttachmentTarget)chunk).setAttached(MoatWorld.LEDGER,ledger);
      chunk.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState(),false);
      var revoked=((AttachmentTarget)chunk).getAttached(MoatWorld.LEDGER).getCompound("cells").getCompound(Long.toString(at.asLong()));
      c.assertTrue(!revoked.getBoolean("active")&&revoked.getLong("revision")==5&&revoked.getString("owner").equals("generation-fixture"),"Foreign load-listener write revokes native moat ownership on the supplied publishing chunk without reacquisition");
      var again=((AttachmentTarget)chunk).getAttached(MoatWorld.LEDGER).copy();again.getCompound("cells").getCompound(Long.toString(at.asLong())).putBoolean("active",true);((AttachmentTarget)chunk).setAttached(MoatWorld.LEDGER,again);
      chunk.setBlockState(at,Blocks.DIAMOND_ORE.getDefaultState(),false);
      var aba=((AttachmentTarget)chunk).getAttached(MoatWorld.LEDGER).getCompound("cells").getCompound(Long.toString(at.asLong()));c.assertTrue(!aba.getBoolean("active")&&aba.getLong("revision")==6,"Even same-state foreign write revokes moat authority exactly once");}});
    var chunk=w.getWorldChunk(at);active[0]=false;var proof=((AttachmentTarget)chunk).getAttached(ClearingProtection.ORIGIN);
    c.assertTrue(loaded[0]&&proof!=null&&proof.getBoolean("generated"),"Actual native full-chunk generation/load callbacks executed");
    c.assertFalse(ClearingProtection.natural(w,at),"CHUNK_LOAD occurs first: its foreign edit must remain touched after CHUNK_GENERATE");
    c.assertTrue(ClearingProtection.natural(w,at.east()),"Untouched coordinate carries real new-chunk provenance independently of material/count");
    NativeStoreCustody.persist(w,at);var cold=GraveDisk.chunk(w,chunkAt,false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound("living_villages:clearing_generated");c.assertTrue(cold.getBoolean("generated")&&ClearingProtection.protectedIn(cold,at),"Actual native forced bytes retain generation and exact touched-cell exclusion");
    var moatDisk=GraveDisk.chunk(w,chunkAt,false).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(MoatWorld.LEDGER_ID).getCompound("cells").getCompound(Long.toString(at.asLong()));
    c.assertTrue(!moatDisk.getBoolean("active")&&moatDisk.getLong("revision")==6&&moatDisk.getString("owner").equals("generation-fixture"),"Actual forced chunk retains both foreign-edit moat revocations alongside clearing provenance");c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-legacy-unknown",tickLimit=400)
  public void explicitLegacyMissingHistoryModelNeverTreatsMatchingNativeStoneAsNaturalProof(TestContext c)throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(2,2,3));var b=a.east();w.setBlockState(a,Blocks.STONE.getDefaultState());w.setBlockState(b,Blocks.STONE.getDefaultState());
    // Explicit old-save model: both metadata namespaces are absent. This is not an
    // assertion that this current test process recreated a historical player edit.
    var chunk=(AttachmentTarget)w.getWorldChunk(a);chunk.removeAttached(ClearingProtection.ORIGIN);chunk.removeAttached(ClearingProtection.PLACED);
    NativeStoreCustody.persist(w,a);var cold=GraveDisk.chunk(w,new ChunkPos(a),false);
    c.assertFalse(cold.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).contains("living_villages:clearing_generated"),"Actual cold native legacy fixture has no origin receipt");
    c.assertTrue(w.getBlockState(a).equals(w.getBlockState(b))&&!ClearingProtection.natural(w,a)&&!ClearingProtection.natural(w,b),"Matching native material and absent placement bits cannot distinguish old natural/player histories");
    w.setBlockState(a,Blocks.AIR.getDefaultState());w.setBlockState(a,Blocks.STONE.getDefaultState());c.assertFalse(ClearingProtection.natural(w,a),"Editing/loading unknown old terrain does not manufacture generation proof");c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-underground-frontier",tickLimit=2400)
  public void nativeUndergroundFrontierWalksPastBuriedCursorAndReturnsHarvestToDistantStore(TestContext c)throws Exception {
    var w=c.getWorld();var start=c.getAbsolutePos(new BlockPos(1,2,3));
    var tickets=new ClearingFixtureJobs.Chunks(w,start,start.east(23),start.south());
    WorkerEntity[] owned={null};JsonObject[] registration={null};
    try {
    floor(w,start,23);var output=start.south();w.setBlockState(output,Blocks.BARREL.getDefaultState());((Inventory)w.getBlockEntity(output)).clear();
    for(int x=0;x<=23;x++){var p=start.east(x);for(var side:List.of(Direction.NORTH,Direction.SOUTH))for(int y=0;y<=1;y++)if(!p.offset(side).up(y).equals(output))w.setBlockState(p.offset(side).up(y),Blocks.STONE.getDefaultState());w.setBlockState(p.up(2),Blocks.STONE.getDefaultState());}
    var positions=new ArrayList<BlockPos>();positions.add(start.east(20));for(int x=15;x<=20;x++)for(int y=0;y<=1;y++)if(!start.east(x).up(y).equals(positions.get(0)))positions.add(start.east(x).up(y));
    for(var at:positions)w.setBlockState(at,Blocks.STONE.getDefaultState());for(var at:positions)ClearingSourceGameTests.fixtureNatural(w,at);
    var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("x",start.getX());town.addProperty("y",start.getY());town.addProperty("z",start.getZ());town.addProperty("name","Native underground frontier");town.addProperty("builder","");town.addProperty("paused",true);town.addProperty("project",NativeCatalog.find("cottage","parlor").get("file").getAsString());for(String key:List.of("completed","residents","stores"))town.add(key,new JsonArray());town.getAsJsonArray("stores").add(output.asLong());town.add("credit",new JsonObject());
    var worker=worker(w,start);owned[0]=worker;registration[0]=town;worker.membership(town);var job=new JsonObject();job.addProperty("phase","funding");job.addProperty("x",start.getX());job.addProperty("y",start.getY()-1);job.addProperty("z",start.getZ());job.addProperty("layoutSeed",917);job.addProperty("clearingRequired",true);job.add("palette",new JsonObject());var template=new JsonObject();var blocks=new JsonArray();var before=new JsonArray();var palette=new JsonArray();palette.add(NativeCatalog.encode(Blocks.STONE.getDefaultState()));var frozen=new JsonArray();
    for(var at:positions){var cell=new JsonArray();cell.add(at.getX()-start.getX());cell.add(at.getY()-start.getY()+1);cell.add(0);cell.add(0);blocks.add(cell);before.add(0);var f=new JsonObject();var p=new JsonObject();p.addProperty("x",at.getX());p.addProperty("y",at.getY());p.addProperty("z",at.getZ());f.add("at",p);f.addProperty("before",palette.get(0).getAsString());f.addProperty("kind","terrain");f.addProperty("tool","pickaxe");frozen.add(f);}
    template.addProperty("width",21);template.addProperty("height",3);template.addProperty("depth",1);
    template.add("blocks",blocks);job.add("template",template);job.add("before",before);job.add("beforePalette",palette);town.add("job",job);var design=template.deepCopy();
    var o=new JsonObject();o.addProperty("schema",1);o.addProperty("id",UUID.randomUUID().toString());o.addProperty("binding",ClearingOrders.binding(town));o.addProperty("reviewComplete",true);o.addProperty("surveyCursor",positions.size());o.addProperty("cursor",0);o.addProperty("state","approved");o.addProperty("reason","Native frontier fixture");o.addProperty("cancel",false);o.add("operation",JsonNull.INSTANCE);o.add("cells",frozen);o.add("batches",new JsonArray());var origin=new JsonObject();origin.addProperty("x",start.getX());origin.addProperty("y",start.getY()-1);origin.addProperty("z",start.getZ());o.add("origin",origin);var crew=new JsonObject();crew.addProperty("miner",worker.getUuidAsString());o.add("crew",crew);town.add("clearing",o);ClearingFixtureJobs.publish(c,town,worker);
    boolean[] done={false},hole={false};int[] ticks={0};var physicalSources=new HashSet<Long>();var physicalCredits=new HashSet<String>();double[] furthest={worker.getX()};
    c.runAtEveryTick(()->{if(done[0])return;try{c.assertTrue(++ticks[0]<2200,"Bounded actual underground walking/return fixture");furthest[0]=Math.max(furthest[0],worker.getX());var j=ClearingOrders.journal(w);
      for(String id:j.ids()){var r=j.get(id);if(!r.getUuid("order").toString().equals(o.get("id").getAsString()))continue;var at=BlockPos.fromLong(r.getLong("source"));if(Set.of("source","settling","done").contains(r.getString("phase"))&&r.getBoolean("harvested")){var cold=ClearingRecovery.disk(w,at);c.assertTrue(ClearingAfterimage.escrow(cold).getCompound(id).equals(ClearingRecovery.sourceReceipt(at,Blocks.STONE.getDefaultState(),r.getCompound("rewards"))),"Actual forced native source escrow, not JSON/count, proves each debit");ClearingAfterimage.remove(cold,at,NbtHelper.fromBlockState(Blocks.AIR.getDefaultState()));physicalSources.add(at.asLong());var receipts=ClearingRecovery.disk(w,output).getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID);for(String key:receipts.getKeys())if(key.startsWith(id+":"))physicalCredits.add(id);}}
      ClearingOrders.stepNative(w,town,o,true);var plan=j.plan(UUID.fromString(o.get("id").getAsString()));if(!plan.isEmpty()&&plan.getInt("progress")==0&&!plan.getCompound("completed").isEmpty())hole[0]=true;
      c.assertTrue(template.equals(design)&&job.get("layoutSeed").getAsInt()==917,"Original design/preimage identities remain frozen while execution chooses the frontier");if(!o.get("state").getAsString().equals("clear"))return;
      c.assertTrue(hole[0]&&furthest[0]>start.getX()+14,"Actual navigation passed the old eight-block store limit and settled a later cell before the buried original cursor");c.assertEquals(physicalSources.size(),positions.size(),"Every actual source had a separately inspected native cold escrow");c.assertEquals(physicalCredits.size(),positions.size(),"Every result had a retained physical native recipient receipt before cursor retirement");
      var image=ClearingRecovery.disk(w,output);Inventory store=null;for(var raw:image.getList("block_entities",10)){var n=(NbtCompound)raw;if(n.getInt("x")==output.getX()&&n.getInt("y")==output.getY()&&n.getInt("z")==output.getZ())store=(Inventory)BlockEntity.createFromNbt(output,Blocks.BARREL.getDefaultState(),n,w.getRegistryManager());}c.assertTrue(store!=null,"Actual cold output store retained");int cobble=0;for(int n=0;n<store.size();n++)if(store.getStack(n).isOf(Items.COBBLESTONE))cobble+=store.getStack(n).getCount();c.assertEquals(cobble,positions.size(),"Actual physical inventory conserves all native stone loot in addition to receipts");c.assertEquals(worker.pack().getStack(0).getDamage(),positions.size(),"Same real native tool returned and reused with exact postMine wear");c.assertFalse(job.has("clearingRequired"),"Only complete plot inspection releases the original construction");
      done[0]=true;try{ClearingFixtureJobs.cleanup(w,town,worker);}finally{tickets.close();}c.complete();
    }catch(ClearingHarvest.Wait pendingSafeAccess){}catch(Exception|Error ex){
      LivingVillages.LOGGER.error("LV_CLEARING_UNDERGROUND_FAILURE worker={} alive={} ticking={} role={} order={} proposal={} nativeNavigationIdle={} sources={} credits={}",worker.getPos(),worker.isAlive(),w.shouldTickEntity(new ChunkPos(worker.getBlockPos()).getStartPos()),worker.role(),o,ClearingAccess.proposal(w,worker.getUuid()),worker.getNavigation().isIdle(),physicalSources,physicalCredits,ex);
      done[0]=true;try{throw ClearingFixtureJobs.failed(w,town,ex,worker);}finally{tickets.close();}}});
    }catch(Exception|Error setupFailure){try{if(registration[0]!=null)throw ClearingFixtureJobs.failed(w,registration[0],setupFailure,owned[0]);if(owned[0]!=null)owned[0].discard();throw setupFailure;}finally{tickets.close();}}
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-native-structure",tickLimit=400)
  public void actualNativeStructureStartBoundsProtectNaturalLookingForeignBuildWithoutWholeChunkLock(TestContext c)throws Exception {
    var w=c.getWorld();var base=c.getAbsolutePos(new BlockPos(3,2,3));var at=new BlockPos((base.getX()>>4)*16+4,base.getY(),(base.getZ()>>4)*16+4);var chunk=w.getWorldChunk(at);var structure=w.getRegistryManager().get(net.minecraft.registry.RegistryKeys.STRUCTURE).get(net.minecraft.world.gen.structure.StructureKeys.FORTRESS);
    var piece=new net.minecraft.structure.NetherFortressGenerator.Start(net.minecraft.util.math.random.Random.create(24),at.getX(),at.getZ());var box=piece.getBoundingBox();piece.translate(at.getX()-box.getMinX(),at.getY()-box.getMinY(),at.getZ()-box.getMinZ());var start=new net.minecraft.structure.StructureStart(structure,chunk.getPos(),0,new net.minecraft.structure.StructurePiecesList(List.of(piece)));
    var previous=chunk.getStructureStart(structure);var references=new it.unimi.dsi.fastutil.longs.LongOpenHashSet(chunk.getStructureReferences(structure));chunk.setStructureStart(structure,start);chunk.addStructureReference(structure,chunk.getPos().toLong());w.setBlockState(at,Blocks.SANDSTONE.getDefaultState());ClearingSourceGameTests.fixtureNatural(w,at);
    c.assertTrue(ClearingProtection.natural(w,at)&&ClearingProtection.structureReason(w,at)!=null,"Natural-looking material with generation provenance still belongs to actual native foreign structure bounds");
    var outside=new BlockPos(at.getX()-1,at.getY(),at.getZ());c.assertTrue(ClearingProtection.structureReason(w,outside)==null,"Exact native bounds do not lock the entire surrounding chunk");NativeStoreCustody.persist(w,at);var cold=GraveDisk.chunk(w,chunk.getPos(),false);c.assertTrue(cold.getCompound("structures").getCompound("starts").contains("minecraft:fortress"),"Real native serialized start is retained with source");
    var starts=new HashMap<>(chunk.getStructureStarts());if(previous==null)starts.remove(structure);else starts.put(structure,previous);chunk.setStructureStarts(starts);var refs=new HashMap<>(chunk.getStructureReferences());refs.put(structure,references);chunk.setStructureReferences(refs);c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clearing-manual-resurvey",tickLimit=400)
  public void explicitManualUnpaidResurveyClearsStaleGateKeepsSeedSuppliesAndRefusesPaidOrActiveOrders(TestContext c)throws Exception {
    var w=c.getWorld();var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Explicit manual resurvey");town.addProperty("faction","friendly");town.add("residents",new JsonArray());town.add("credit",JsonParser.parseString("{\"stone\":53}"));var job=JsonParser.parseString("{\"phase\":\"funding\",\"layoutSeed\":917,\"clearingRequired\":true,\"x\":0,\"y\":10,\"z\":0,\"before\":[0],\"beforePalette\":[\"minecraft:stone\"],\"template\":{\"width\":1,\"height\":2,\"depth\":1,\"blocks\":[[0,1,0,0]],\"palette\":[\"minecraft:air\"]}}").getAsJsonObject();town.add("job",job);try(var fixture=ClearingFixtureJobs.publish(c,town)) {var template=job.get("template").deepCopy();var supplies=town.get("credit").deepCopy();
    var active=JsonParser.parseString("{\"schema\":1,\"id\":\"00000000-0000-4000-8000-000000000024\",\"binding\":\"frozen\",\"reviewComplete\":true,\"surveyCursor\":0,\"cancel\":false,\"reason\":\"active native review\",\"cursor\":0,\"state\":\"pending\",\"operation\":null,\"cells\":[],\"batches\":[],\"crew\":{},\"origin\":{\"x\":0,\"y\":10,\"z\":0}}").getAsJsonObject();town.add("clearing",active);var before=job.deepCopy();boolean blocked=false;try{SettlementControls.resurvey(w,town);}catch(IllegalArgumentException expected){blocked=true;}c.assertTrue(blocked&&before.equals(job),"Active clearing cannot silently rewrite its frozen construction survey");
    active.addProperty("state","cancelled");active.addProperty("cancel",true);SettlementControls.resurvey(w,town);c.assertTrue(!job.has("clearingRequired")&&job.get("phase").getAsString().equals("survey")&&job.get("layoutSeed").getAsInt()==917&&job.get("template").equals(template)&&town.get("credit").equals(supplies),"Explicit manual unpaid retry retains design seed/template/supplies while renewing obstruction preimages");
    job.addProperty("phase","building");job.addProperty("cursor",37);job.add("pending",JsonParser.parseString("{\"foreignRecovery\":true}"));before=job.deepCopy();blocked=false;try{SettlementControls.resurvey(w,town);}catch(IllegalArgumentException expected){blocked=true;}c.assertTrue(blocked&&job.equals(before)&&town.get("credit").equals(supplies),"Paid old pending construction and supplies remain entirely unchanged");}c.complete();
  }

}
