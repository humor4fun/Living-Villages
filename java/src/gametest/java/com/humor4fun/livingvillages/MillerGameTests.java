package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

public class MillerGameTests implements FabricGameTest {
 // Mirrors SettlementRuntime.discover's town schema, using this test world's
 // actual anchor. It does not pause/disable discovery, construction or workers.
 private static JsonObject nativeTown(TestContext c,BlockPos origin){
  var town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());
  town.addProperty("x",origin.getX());town.addProperty("y",origin.getY());town.addProperty("z",origin.getZ());
  town.addProperty("name","Native Miller fixture");town.addProperty("last",c.getWorld().getTime());
  town.addProperty("bank",0L);town.addProperty("age",0L);town.addProperty("paused",false);
  town.add("credit",new JsonObject());town.add("completed",new JsonArray());town.add("residents",new JsonArray());
  town.addProperty("builder","");town.addProperty("layoutSeed",0L);
  town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());
  town.add("stores",new JsonArray());town.addProperty("faction","friendly");town.addProperty("populationLimit",SettlementPopulation.MAX);
  return town;
 }
 private static JsonObject completedMill(BlockPos origin,JsonObject layout,JsonObject template){
  var b=new JsonObject();b.addProperty("file",layout.get("file").getAsString());
  b.addProperty("x",origin.getX());b.addProperty("y",origin.getY());b.addProperty("z",origin.getZ());
  b.addProperty("w",template.get("width").getAsInt());b.addProperty("h",template.get("height").getAsInt());b.addProperty("d",template.get("depth").getAsInt());
  b.addProperty("name","Registered fixture windmill");b.addProperty("faction","friendly");
  b.add("beds",template.get("beds").deepCopy());b.add("workplaces",template.get("workplaces").deepCopy());b.add("stocked",new JsonArray());
  return b; // Published legacy template/palette contract; no invented seeded snapshot.
 }
 private static void validateTown(TestContext c,JsonObject town,BlockPos origin){
  c.assertTrue(SettlementRuntime.pos(town).equals(origin),"Town coordinates are the actual test-world anchor");
  for(String key:List.of("x","y","z","last","bank","age","layoutSeed","populationLimit"))c.assertTrue(town.get(key).getAsJsonPrimitive().isNumber(),"Native numeric town field: "+key);
  for(String key:List.of("id","name","builder","project","faction"))c.assertTrue(town.get(key).getAsJsonPrimitive().isString(),"Native string town field: "+key);
  c.assertTrue(town.get("paused").getAsJsonPrimitive().isBoolean()&&!town.get("paused").getAsBoolean(),"Normal unpaused settlement ticking stays enabled");
  c.assertTrue(town.get("credit").isJsonObject(),"Normal credit object, no virtual cargo");
  for(String key:List.of("residents","completed","stores"))c.assertTrue(town.get(key).isJsonArray(),"Native town array: "+key);
  SettlementPopulation.validate(town);SettlementRuntime.project(town);
  for(var value:town.getAsJsonArray("completed")){var b=value.getAsJsonObject();for(String key:List.of("w","h","d"))c.assertTrue(b.get(key).getAsInt()>0,"Completed footprint dimension: "+key);}
 }
 private static void registerTown(TestContext c,JsonObject town,BlockPos origin){
  validateTown(c,town,origin);var w=c.getWorld();
  for(var value:town.getAsJsonArray("residents")){
   var r=value.getAsJsonObject();var worker=(WorkerEntity)w.getEntity(UUID.fromString(r.get("uuid").getAsString()));
   c.assertTrue(worker!=null&&worker.isAlive()&&worker.role().equals("miller")&&worker.settlement().equals(town.get("id").getAsString()),"Living Miller has actual town membership");
   var bed=BlockPos.fromLong(r.get("bed").getAsLong());var foot=w.getBlockState(bed);c.assertTrue(foot.getBlock() instanceof BedBlock&&foot.get(BedBlock.PART)==net.minecraft.block.enums.BedPart.FOOT,"Assigned native home foot exists");
   var head=w.getBlockState(bed.offset(foot.get(BedBlock.FACING)));c.assertTrue(head.getBlock()==foot.getBlock()&&head.get(BedBlock.PART)==net.minecraft.block.enums.BedPart.HEAD&&head.get(BedBlock.FACING)==foot.get(BedBlock.FACING),"Assigned native home head matches");
   c.assertTrue(worker.work.contains("store")&&worker.work.contains("station")&&r.has("slot"),"Native home/work/store assignment is complete");
   var station=BlockPos.fromLong(worker.work.getLong("station"));c.assertTrue(w.getBlockState(station).isOf(Blocks.COMPOSTER),"Registered native Miller workplace is intact before registration");
  }
  SettlementState.get(w).towns.add(town);SettlementState.get(w).checkpoint(w);
 }
 private static void roundTripTown(TestContext c,JsonObject town,BlockPos origin){
  var state=SettlementState.get(c.getWorld());
  // Current-schema NBT encode/decode only. This is NOT an ordinary server restart
  // and never reconstructs native inventory cargo from settlement JSON.
  var decoded=SettlementState.read(state.writeNbt(new NbtCompound(),c.getWorld().getRegistryManager()),c.getWorld().getRegistryManager());
  var saved=decoded.towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").equals(town.get("id"))).findFirst().orElseThrow();
  validateTown(c,saved,origin);c.assertTrue(saved!=town&&saved.equals(town),"Complete town, roster, bed and workplace fields survive current-state NBT roundtrip");
  var before=state.serviceOrders.asList().stream().filter(v->v.getAsJsonObject().get("village").equals(town.get("id"))).toList();
  var after=decoded.serviceOrders.asList().stream().filter(v->v.getAsJsonObject().get("village").equals(town.get("id"))).toList();
  c.assertTrue(!before.isEmpty()&&before.equals(after),"Current Miller service intents survive NBT roundtrip without native cargo JSON");
 }
 private static boolean discoveryObserved(TestContext c,JsonObject town,BlockPos origin,long boundary){
  if(c.getWorld().getTime()<=boundary)return false;
  c.assertTrue(town.get("last").getAsLong()>=boundary,"Actual normal 100-tick settlement update advanced last");
  c.assertTrue(SettlementRuntime.nearest(c.getWorld(),origin,1)==town,"Normal discovery lookup visits the complete registered town");
  roundTripTown(c,town,origin);return true;
 }
 private static void cleanTown(TestContext c,JsonObject town){
  NativeBlueprints.unload(town);String id=town.get("builder").getAsString();
  if(!id.isEmpty()){var builder=c.getWorld().getEntity(UUID.fromString(id));if(builder!=null)builder.discard();}
  // Normal discovery/population ticks may create additional owned residents.
  for(var value:town.getAsJsonArray("residents")){var resident=c.getWorld().getEntity(UUID.fromString(value.getAsJsonObject().get("uuid").getAsString()));if(resident!=null)resident.discard();}
  SettlementState.get(c.getWorld()).towns.remove(town);
 }
 private static void evidenceTree(Path folder,String name,JsonElement tree)throws Exception{
  Files.writeString(folder.resolve(name+".tree.txt"),MillerTreeEvidence.tree(tree),StandardOpenOption.CREATE_NEW);
 }
 private static String evidenceHash(byte[] bytes)throws Exception{
  return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
 }
 private static void evidenceNbt(Path folder,String name,NbtCompound nbt)throws Exception{
  // SNBT inspects the in-memory typed NBT, independently of the disk codec.
  Files.writeString(folder.resolve(name+".snbt"),nbt.toString(),StandardOpenOption.CREATE_NEW);
  var bytes=nbt.getByteArray("townsData");Files.write(folder.resolve(name+"-townsData.bin"),bytes,StandardOpenOption.CREATE_NEW);
  CustodyJournal.write(folder.resolve(name+".nbt"),nbt.copy());
  Files.writeString(folder.resolve(name+".sha256"),"townsData "+evidenceHash(bytes)+"\nnbtFile "+evidenceHash(Files.readAllBytes(folder.resolve(name+".nbt")))+"\n",StandardOpenOption.CREATE_NEW);
 }
 private static void evidenceDifference(Path folder,String name,JsonElement expected,JsonElement actual)throws Exception{
  Files.writeString(folder.resolve(name+".diff.txt"),"structuralEquals="+Objects.equals(expected,actual)+"\n"+MillerTreeEvidence.differences(expected,actual),StandardOpenOption.CREATE_NEW);
 }
 private static SettlementState reopenTownWithEvidence(TestContext c,JsonObject initial,JsonObject town,BlockPos origin,int iteration)throws Exception{
  var w=c.getWorld();
  // The manager archives the actual owned game world. Never put these images in
  // an uncaptured /tmp folder or delete them during fixture cleanup.
  var folder=w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("miller-test-diagnostics").resolve(town.get("id").getAsString()).resolve("shared-orders-"+iteration+"-tick-"+w.getTime());
  Files.createDirectories(folder);
  Files.writeString(folder.resolve("context.txt"),"town="+town.get("id").getAsString()+"\nworldTick="+w.getTime()+"\ntestTick="+c.getTick()+"\niteration="+iteration+"\njobPhase="+(town.has("job")?town.getAsJsonObject("job").get("phase"):"none")+"\n",StandardOpenOption.CREATE_NEW);
  evidenceTree(folder,"initial-town",initial);
  try{
   // Freeze immediately before serialization. The independent typed renderer
   // never passes this expected image through NativeCatalog.JSON/Gson.toJson.
   var expected=town.deepCopy();var produced=SettlementState.get(w).writeNbt(new NbtCompound(),w.getRegistryManager());
   var frozenProduced=produced.copy();
   evidenceTree(folder,"expected-before-write",expected);evidenceNbt(folder,"produced",frozenProduced);
   var file=folder.resolve("settlement.nbt");CustodyJournal.write(file,produced);
   var liveBeforeRead=town.deepCopy();evidenceTree(folder,"live-before-read",liveBeforeRead);
   var read=CustodyJournal.read(file);var liveAfterRead=town.deepCopy();
   evidenceTree(folder,"live-after-read",liveAfterRead);evidenceNbt(folder,"read",read);
   Files.writeString(folder.resolve("settlement-file.sha256"),evidenceHash(Files.readAllBytes(file))+"\n",StandardOpenOption.CREATE_NEW);
   var restored=SettlementState.read(read,w.getRegistryManager());var liveAfterDecode=town.deepCopy();
   evidenceTree(folder,"live-after-decode",liveAfterDecode);
   var savedTown=restored.towns.asList().stream().map(JsonElement::getAsJsonObject).filter(value->value.get("id").equals(town.get("id"))).findFirst().orElseThrow();
   evidenceTree(folder,"reloaded-town",savedTown);
   evidenceDifference(folder,"expected-vs-reloaded",expected,savedTown);
   evidenceDifference(folder,"expected-vs-before-read",expected,liveBeforeRead);
   evidenceDifference(folder,"before-vs-after-read",liveBeforeRead,liveAfterRead);
   evidenceDifference(folder,"after-read-vs-after-decode",liveAfterRead,liveAfterDecode);
   evidenceDifference(folder,"current-live-vs-reloaded",liveAfterDecode,savedTown);
   var liveAtAssertion=town.deepCopy();
   evidenceTree(folder,"live-at-assertion",liveAtAssertion);evidenceDifference(folder,"assertion-live-vs-reloaded",liveAtAssertion,savedTown);
   // Keep the original full live-graph equality as well as the frozen expected
   // comparison. No fields, nulls, timestamps, jobs or roster entries are omitted.
   c.assertTrue(frozenProduced.equals(read),"Raw produced NBT equals independently read NBT; evidence="+folder);
   c.assertTrue(Arrays.equals(frozenProduced.getByteArray("townsData"),read.getByteArray("townsData")),"Exact townsData bytes survive native file IO; evidence="+folder);
   validateTown(c,savedTown,origin);
   c.assertTrue(savedTown.equals(expected),"Disk NBT preserves complete frozen expected town; evidence="+folder+"\n"+MillerTreeEvidence.differences(expected,savedTown));
   c.assertTrue(savedTown.equals(town),"Disk NBT preserves complete native town and resident fields; this is not a server restart; evidence="+folder+"\n"+MillerTreeEvidence.differences(town,savedTown));
   return restored;
  }catch(Exception|AssertionError failure){
   // Capture before the caller's finally/cleanup removes the owned live town.
   try{evidenceTree(folder,"current-live-before-cleanup",town.deepCopy());Files.writeString(folder.resolve("failure.txt"),failure.toString()+"\n",StandardOpenOption.CREATE_NEW);}catch(Exception diagnosticFailure){failure.addSuppressed(diagnosticFailure);}
   LivingVillages.LOGGER.error("Miller NBT evidence retained before cleanup: {}",folder,failure);throw failure;
  }
 }
 private static void attendanceEvidence(TestContext c,JsonObject town,WorkerEntity staff,JsonObject progress,Map<String,BlockPos> positions,Map<ChunkPos,Boolean> tickets,String label)throws Exception{
  var w=c.getWorld();var stand=positions.get("stand");
  var folder=w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("miller-test-diagnostics").resolve(town.get("id").getAsString()).resolve("live-attendance").resolve("tick-"+c.getTick()+"-"+label);
  Files.createDirectories(folder);var n=progress.deepCopy();
  n.addProperty("worldTick",w.getTime());n.addProperty("testTick",c.getTick());n.addProperty("worldTimeOfDay",w.getTimeOfDay());
  n.addProperty("staff",staff.getUuidAsString());n.addProperty("role",staff.role());n.addProperty("membership",staff.settlement());
  n.addProperty("alive",staff.isAlive());n.addProperty("entityPresent",w.getEntity(staff.getUuid())==staff);
  n.addProperty("staffEntityId",staff.getId());n.addProperty("staffObjectIdentity",System.identityHashCode(staff));
  var tracked=w.getEntity(staff.getUuid());
  if(tracked==null)n.add("trackedStaff",JsonNull.INSTANCE);else{
   var actual=new JsonObject();actual.addProperty("uuid",tracked.getUuidAsString());actual.addProperty("entityId",tracked.getId());actual.addProperty("class",tracked.getClass().getName());actual.addProperty("objectIdentity",System.identityHashCode(tracked));actual.addProperty("sameObject",tracked==staff);actual.addProperty("alive",tracked.isAlive());actual.addProperty("position",tracked.getPos().toString());n.add("trackedStaff",actual);
  }
  n.addProperty("homeMemory",staff.getBrain().getOptionalRegisteredMemory(net.minecraft.entity.ai.brain.MemoryModuleType.HOME).map(Object::toString).orElse("NONE"));
  var chunks=new JsonArray();var observedChunks=new LinkedHashMap<>(tickets);observedChunks.putIfAbsent(new ChunkPos(staff.getBlockPos()),null);
  for(var entry:observedChunks.entrySet()){
   var at=entry.getKey();var chunk=new JsonObject();chunk.addProperty("x",at.x);chunk.addProperty("z",at.z);chunk.addProperty("ownedTicket",tickets.containsKey(at));if(entry.getValue()!=null)chunk.addProperty("wasForced",entry.getValue());
   chunk.addProperty("forcedNow",w.getForcedChunks().contains(at.toLong()));chunk.addProperty("loaded",w.isChunkLoaded(at.getStartPos()));chunk.addProperty("shouldTickEntity",w.shouldTickEntity(at.getStartPos()));chunk.addProperty("tickingFutureReady",w.getChunkManager().isTickingFutureReady(at.toLong()));chunks.add(chunk);
  }n.add("chunkReadiness",chunks);
  n.addProperty("x",staff.getX());n.addProperty("y",staff.getY());n.addProperty("z",staff.getZ());n.addProperty("velocity",staff.getVelocity().toString());
  n.addProperty("attendanceWithin3",stand.isWithinDistance(staff.getPos(),3));
  n.addProperty("genericGoDistanceSquared",staff.squaredDistanceTo(Vec3d.ofBottomCenter(stand)));
  n.addProperty("navigationIdle",staff.getNavigation().isIdle());n.addProperty("navigationPath",String.valueOf(staff.getNavigation().getCurrentPath()));
  n.addProperty("workNbt",staff.work.toString());n.add("town",town.deepCopy());
  var orders=new JsonArray();for(var value:ServiceEngine.orders(w,town))orders.add(value.deepCopy());n.add("currentOrders",orders);
  var blocks=new JsonObject();var cells=new LinkedHashMap<>(positions);cells.put("staff-block",staff.getBlockPos());
  // Read the actual starting/standing corridor, feet, headroom and support. No
  // block placement, teleport, ready()/go() call or manual machinery tick here.
  for(int dx=-5;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)for(int dy=-1;dy<=1;dy++)cells.put("corridor:"+dx+":"+dy+":"+dz,stand.add(dx,dy,dz));
  for(var entry:cells.entrySet()){var at=entry.getValue();blocks.addProperty(entry.getKey()+"@"+at.toShortString(),w.isChunkLoaded(at)?w.getBlockState(at).toString():"UNLOADED");}n.add("blocks",blocks);
  for(String name:List.of("source","output")){
   var at=positions.get(name);var inventory=w.isChunkLoaded(at)?NativeInventories.at(w,at):null;
   if(inventory==null){n.addProperty(name+"Inventory","UNAVAILABLE");continue;}
   var nativeImage=FactionCustody.inventoryNbt(inventory,w.getRegistryManager());CustodyJournal.write(folder.resolve(name+"-inventory.nbt"),nativeImage);
   n.addProperty(name+"Wheat",NativeInventories.count(inventory,Items.WHEAT));n.addProperty(name+"Seeds",NativeInventories.count(inventory,Items.WHEAT_SEEDS));n.addProperty(name+"Flour",NativeInventories.count(inventory,VillageBlocks.FLOUR));
  }
  var entityNbt=new NbtCompound();staff.writeNbt(entityNbt);CustodyJournal.write(folder.resolve("staff.nbt"),entityNbt);
  if(progress.has("orderId"))try{
   var journal=ServiceCustody.journal(w);var record=journal.get(progress.get("orderId").getAsString());
   Files.copy(journal.path(),folder.resolve("private-journal.nbt"));n.addProperty("privateJournalSha256",evidenceHash(Files.readAllBytes(folder.resolve("private-journal.nbt"))));
   if(record!=null){CustodyJournal.write(folder.resolve("custody.nbt"),record);n.addProperty("custodyNbt",record.toString());}else n.add("custodyNbt",JsonNull.INSTANCE);
  }catch(Exception unavailable){n.addProperty("custodyDiagnosticError",unavailable.toString());}else n.addProperty("custodyNotRead","No own order issued; do not open/initialize custody for diagnostics");
  evidenceTree(folder,"snapshot",n);
 }
 private static void nativeStores(TestContext c,BlockPos a,BlockPos b){
  var w=c.getWorld();for(var p:List.of(a,b)){w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());}
  NativeInventories.at(w,a).setStack(0,new ItemStack(Items.WHEAT,12));
 }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miller-physical",tickLimit=400)
  public void millerPhysicalProofFailuresBlockActualPlayerAndHopperBeforeFlourProof(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(165000);var b=a.east(32);var third=b.east(32);
    w.getChunk(third);w.setBlockState(third,Blocks.BARREL.getDefaultState());
    for(String side:List.of("source","admission"))for(String stage:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
      nativeStores(c,a,b);w.setBlockState(b.down(),Blocks.HOPPER.getDefaultState());
      var recipient=NativeInventories.at(w,third);recipient.clear();
      var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(b.down());hopper.clear();
      var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var j=new CustodyJournal(Files.createTempDirectory("miller-proof-").resolve("journal.nbt"));String id=j.issue();var normal=new NativeStoreCustody(w,id,j);
      NativeCustody.begin(id,BakerRecipe.prepare(w,new NativeStoreCustody(w,id,j).prepare(a,0,b,0),BakerRecipe.MILL),j::put,normal);
      if(side.equals("admission"))for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,normal);
      var fired=new AtomicBoolean();
      var fault=new NativeStoreCustody(w,id,j,(name,post)->{
        if(side.equals("admission")){
          player.getInventory().insertStack(NativeInventories.at(w,b).removeStack(0));
          net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper);
          for(int n=0;n<hopper.size();n++){var item=hopper.removeStack(n);if(!item.isEmpty())recipient.setStack(n,item);}
          NativeStoreCustody.persist(w,third);
          var savedPlayer=new NbtCompound();savedPlayer.put("Inventory",player.getInventory().writeNbt(new NbtList()));
          var path=Files.createTempDirectory("baker-recipient-").resolve("player.nbt");CustodyJournal.write(path,savedPlayer);
          c.assertTrue(player.getInventory().isEmpty()&&recipient.isEmpty()&&hopper.isEmpty(),"Actual native collectors cannot acquire flour before checked proof");
        }
        if(name.equals(stage)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("bakery physical fault");
      });
      try{NativeCustody.recover(id,j.get(id),false,j::put,fault);}catch(java.io.IOException expected){}
      c.assertTrue(fired.get(),"Selected actual physical proof boundary injected");
      // Preserve the independently saved staged target, rather than overwriting it with empty live state.
      var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
      var saved=io.readChunkData(new ChunkPos(b)).join().orElseThrow();
      // Read the ACTUAL independent file. In particular a pre-write source failure leaves
      // the original 12 wheat/no debit receipt. Never force-save the live after-state here.
      var source=io.readChunkData(new ChunkPos(a)).join().orElseThrow();
      CustodyGameTests.reloadParticipant(w,a,source);CustodyGameTests.reloadParticipant(w,b,saved);
      j=new CustodyJournal(j.path());for(int n=0;n<9;n++){j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));}
      int grain=NativeInventories.count(NativeInventories.at(w,a),Items.WHEAT),flour=NativeInventories.count(NativeInventories.at(w,b),VillageBlocks.FLOUR);
      c.assertTrue(grain==12&&flour==0||grain==9&&flour==3,"Unspent native grain or exactly one paid flour batch, never both");
      new NativeStoreCustody(w,id,j).retire(j.get(id));player.discard();
    }
    c.complete();
  }


 @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miller-custody",tickLimit=400)
 public void millerFlourAndBakerFlourEveryWalPhaseRetainExactYieldAfterIndependentNativeReload(TestContext c)throws Exception{
  var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(160000);var b=a.east(32);var third=b.east(32);
  for(String recipe:List.of(BakerRecipe.MILL,BakerRecipe.FLOUR_BREAD))for(int amount:List.of(3,12))for(String phase:List.of("extract","owned","remainder_admit","remainder_done","admit","done")){
   if(amount==3&&phase.startsWith("remainder"))continue;
   for(var p:List.of(a,b,third)){w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());}
   var from=NativeInventories.at(w,a);var special=new ItemStack(BakerRecipe.input(recipe),amount);special.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Private ingredient"));
   try{BakerRecipe.ingredient(special,recipe);throw new AssertionError("Named native ingredient accepted");}catch(IllegalArgumentException expected){}
   c.assertEquals(special.getCount(),amount,"Rejected native metadata stays untouched");from.setStack(0,new ItemStack(BakerRecipe.input(recipe),amount));
   var keepsake=new ItemStack(Items.DIAMOND_HOE);keepsake.setDamage(29);keepsake.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Player mill tool"));from.setStack(20,keepsake.copy());
   var file=Files.createTempDirectory("lv-miller-native-").resolve("journal.nbt");var j=new CustodyJournal(file);String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);
   var r=BakerRecipe.prepare(w,adapter.prepare(a,0,b,0),recipe);
   if(!phase.equals("extract"))NativeCustody.begin(id,r,j::put,adapter);
   for(int n=0;n<8&&!phase.equals("extract")&&!j.get(id).getString("phase").equals(phase)&&!j.get(id).getString("recipeStage").equals(phase);n++)NativeCustody.recover(id,j.get(id),false,j::put,adapter);
   var fired=new AtomicBoolean();var fault=new CustodyJournal(file,(name,after)->{if(name.equals("rename")&&after&&fired.compareAndSet(false,true))throw new java.io.IOException("Miller checked WAL interruption");});
   try{if(phase.equals("extract"))NativeCustody.begin(id,r,fault::put,new NativeStoreCustody(w,id,fault));else NativeCustody.recover(id,fault.get(id),false,fault::put,new NativeStoreCustody(w,id,fault));}catch(java.io.IOException expected){}
   // Native independently saved participant images, not settlement JSON inventories.
   var sa=NativeStoreCustody.persist(w,a);var sb=NativeStoreCustody.persist(w,b);
   CustodyGameTests.reloadParticipant(w,b,sb);CustodyGameTests.reloadParticipant(w,a,sa);
   for(int n=0;n<9;n++){j=new CustodyJournal(file);NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));}
   int ingredients=NativeInventories.count(NativeInventories.at(w,a),BakerRecipe.input(recipe));var output=BakerRecipe.output(recipe);int produced=NativeInventories.count(NativeInventories.at(w,b),output.getItem());
   c.assertTrue(ingredients==amount&&produced==0||ingredients==amount-3&&produced==output.getCount(),"Unspent ingredients or exactly one paid batch with whole surplus; never both");
   c.assertTrue(ItemStack.areEqual(NativeInventories.at(w,a).getStack(20),keepsake),"Native item metadata preserved");
   // Player/hopper recipient owns collected output before any future reload.
   NativeInventories.move(NativeInventories.at(w,b),NativeInventories.at(w,third),0,64);
   var st=NativeStoreCustody.persist(w,third);sb=NativeStoreCustody.persist(w,b);sa=NativeStoreCustody.persist(w,a);
   for(int restart=0;restart<3;restart++){
    CustodyGameTests.reloadParticipant(w,third,st);CustodyGameTests.reloadParticipant(w,a,sa);CustodyGameTests.reloadParticipant(w,b,sb);
    j=new CustodyJournal(file);NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,third),output.getItem()),produced,"Independent collected output never replayed");c.assertTrue(NativeInventories.at(w,b).isEmpty(),"No replacement output after collection");
   }
   new NativeStoreCustody(w,id,j).retire(j.get(id));
  }
  c.complete();
 }
 @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miller-live",tickLimit=500)
 public void millerRegisteredWindmillRequiresReservesFixtureAndRealTickedAttendance(TestContext c){
  var w=c.getWorld();var origin=c.getAbsolutePos(new BlockPos(1,3,1)).east(170000);var layout=NativeCatalog.find("windmill","post_mill");var t=NativeCatalog.template(layout);
  var tickets=new LinkedHashMap<ChunkPos,Boolean>();for(int x=-1;x<=2;x++)for(int z=-1;z<=2;z++){var base=new ChunkPos(origin);var p=new ChunkPos(base.x+x,base.z+z);tickets.put(p,w.getForcedChunks().contains(p.toLong()));}
  var acquired=new LinkedHashSet<ChunkPos>();var earlyActors=new ArrayList<WorkerEntity>();var registeredCleanup=new Runnable[1];
  try {
  NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
  NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
  var town=nativeTown(c,origin);
  var b=completedMill(origin,layout,t);town.getAsJsonArray("completed").add(b);
  var slot=t.getAsJsonArray("workplaces").get(0).getAsJsonObject();var local=slot.getAsJsonObject("station");var station=origin.add(local.get("x").getAsInt(),local.get("y").getAsInt(),local.get("z").getAsInt());var stand=origin.add(slot.get("x").getAsInt(),slot.get("y").getAsInt(),slot.get("z").getAsInt());
  var input=origin.add(7,1,14);var output=origin.add(13,5,14);var bed=origin.add(24,1,24);
  var staff=VillageEntities.WORKER.create(w);earlyActors.add(staff);staff.role("miller");staff.membership(town);staff.getBrain().remember(net.minecraft.entity.ai.brain.MemoryModuleType.HOME,GlobalPos.create(w.getRegistryKey(),bed));staff.work.putLong("station",station.asLong());staff.work.putString("stationType","minecraft:composter");staff.work.putLong("store",input.asLong());staff.refreshPositionAndAngles(stand.getX()-3.5,stand.getY(),stand.getZ()+.5,0,0);
  var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","miller");resident.addProperty("slot",layout.get("file").getAsString()+":"+slot.get("slot"));resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);town.getAsJsonArray("stores").add(output.asLong());
  var grindingCell=MillerService.signature(t).stream().filter(cell->t.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString().startsWith("minecraft:grindstone")).findFirst().orElseThrow();
  var grindingPos=origin.add(grindingCell.get(0).getAsInt(),grindingCell.get(1).getAsInt(),grindingCell.get(2).getAsInt());var grindingState=NativeCatalog.state(t.getAsJsonArray("palette").get(grindingCell.get(3).getAsInt()).getAsString());
  var recoveryStage=new AtomicInteger();var changedAt=new AtomicLong();
  var discoveryBoundary=new AtomicLong(Long.MAX_VALUE);var discoveryChecked=new AtomicBoolean();var observer=new AtomicReference<net.minecraft.server.network.ServerPlayerEntity>();
  var finished=new AtomicBoolean();var setup=new AtomicBoolean();var spawned=new AtomicBoolean();var order=new AtomicReference<JsonObject>();var moved=new AtomicBoolean();var recoveryMoved=new AtomicBoolean();var nativePathObserved=new AtomicBoolean();
  var diagnosticPositions=Map.of("origin",origin,"stand",stand,"station",station,"grindstone",grindingPos,"home",bed,"source",input,"output",output);
  java.util.function.Consumer<String> captureAttendance=label->{try{
   var progress=new JsonObject();progress.addProperty("setup",setup.get());progress.addProperty("spawned",spawned.get());progress.addProperty("recoveryStage",recoveryStage.get());progress.addProperty("changedAt",changedAt.get());progress.addProperty("discoveryBoundary",discoveryBoundary.get());progress.addProperty("discoveryChecked",discoveryChecked.get());progress.addProperty("moved",moved.get());if(order.get()!=null)progress.add("orderId",order.get().get("id"));
   progress.addProperty("recoveryMoved",recoveryMoved.get());attendanceEvidence(c,town,staff,progress,diagnosticPositions,tickets,label);
  }catch(Exception failure){throw new RuntimeException("Retaining native Miller attendance evidence failed",failure);}};
  Runnable cleanup=()->{if(!finished.compareAndSet(false,true))return;try{var state=SettlementState.get(w);try{cleanTown(c,town);state.serviceOrders.asList().removeIf(e->ServiceEngine.supported(e)&&e.getAsJsonObject().get("village").equals(town.get("id")));}finally{state.markDirty();}}finally{try{if(observer.get()!=null)observer.get().discard();}finally{try{staff.discard();}finally{acquired.forEach(p->w.setChunkForced(p.x,p.z,false));}}}};registeredCleanup[0]=cleanup;
  // Pre-register callbacks before ticking begins. Never add native scheduler entries inside a callback.
  c.runAtEveryTick(()->{if(finished.get())return;try{
   if(c.getTick()>440)throw new AssertionError("Native mill attendance/processing timed out");
   if(!setup.get()){
    if(tickets.keySet().stream().anyMatch(p->!w.shouldTickEntity(p.getStartPos())||!w.getChunkManager().isTickingFutureReady(p.toLong())))return;
    for(var raw:t.getAsJsonArray("blocks")){var cell=raw.getAsJsonArray();w.setBlockState(origin.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt()),NativeCatalog.state(t.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString()));}
    w.setBlockState(bed.down(),Blocks.STONE.getDefaultState());w.setBlockState(bed.north().down(),Blocks.STONE.getDefaultState());w.setBlockState(bed,Blocks.RED_BED.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING,Direction.NORTH));w.setBlockState(bed.north(),Blocks.RED_BED.getDefaultState().with(net.minecraft.state.property.Properties.HORIZONTAL_FACING,Direction.NORTH).with(BedBlock.PART,net.minecraft.block.enums.BedPart.HEAD));setup.set(true);
   }
   if(!spawned.get()){c.assertTrue(w.spawnEntity(staff),"Native Miller spawn");spawned.set(true);return;}if(w.getEntity(staff.getUuid())!=staff)return;
   if(order.get()==null){
    registerTown(c,town,origin);discoveryBoundary.set((Math.floorDiv(w.getTime(),100)+1)*100);var player=c.createMockCreativeServerPlayerInWorld();player.refreshPositionAndAngles(origin.getX()+.5,origin.getY()+2,origin.getZ()+.5,0,0);observer.set(player);var from=NativeInventories.at(w,input);var to=NativeInventories.at(w,output);from.clear();to.clear();from.setStack(0,new ItemStack(Items.WHEAT,24));from.setStack(1,new ItemStack(Items.WHEAT_SEEDS,16));
    var o=ServiceEngine.enqueue(w,town,staff,0,BakerRecipe.MILL);order.set(o);
    // Exercise reserve, stock-target, capacity, authority and fixture guards before any debit.
    // role() intentionally clears native work assignment; restore the exact fixture
    // assignment after each negative trial so real navigation/processing can follow.
    var assignedWork=staff.work.copy();
    for(String kind:List.of("seed","grain","target","full","role","home","link","fixture")){
     var trial=o.deepCopy();var fixture=MillerService.signature(t).stream().filter(cell->t.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString().startsWith("minecraft:grindstone")).findFirst().orElseThrow();var at=origin.add(fixture.get(0).getAsInt(),fixture.get(1).getAsInt(),fixture.get(2).getAsInt());var saved=w.getBlockState(at);
     // Attendance is tested separately below; temporarily stand at the real reserved cell for policy assertions.
     staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);
     if(kind.equals("seed"))from.setStack(1,new ItemStack(Items.WHEAT_SEEDS,15));if(kind.equals("grain"))trial.addProperty("grainReserve",22);if(kind.equals("target"))trial.addProperty("flourTarget",2);if(kind.equals("full"))for(int n=0;n<to.size();n++)to.setStack(n,new ItemStack(Items.STONE,64));if(kind.equals("role"))staff.role("baker");if(kind.equals("home"))resident.remove("bed");if(kind.equals("link"))trial.addProperty("source",input.east().asLong());if(kind.equals("fixture"))w.setBlockState(at,Blocks.AIR.getDefaultState());
     try{ServiceEngine.ready(w,trial);MillerService.ready(w,trial,true,true);ServiceEngine.prepare(w,trial);throw new AssertionError("Accepted invalid Miller "+kind);}catch(IllegalArgumentException expected){}
     c.assertEquals(from.getStack(0).getCount(),24,"Failure retains original wheat");from.setStack(1,new ItemStack(Items.WHEAT_SEEDS,16));to.clear();staff.role("miller");staff.work=assignedWork.copy();c.assertTrue(staff.work.equals(assignedWork),"Negative trial restores complete native work assignment");resident.addProperty("bed",bed.asLong());w.setBlockState(at,saved);
    }
    // Deliberately start in the old general-navigation stopping band: 3.25
    // blocks from bottom-center, outside milling attendance but inside 3.5.
    staff.refreshPositionAndAngles(stand.getX()-2.75,stand.getY(),stand.getZ()+.5,0,0);
    c.assertTrue(!stand.isWithinDistance(staff.getPos(),3),"Miller starts outside attendance range");
    c.assertTrue(WorkerEngine.go(staff,stand),"General field navigation stops before Miller attendance in this band");
    try{MillerService.ready(w,o,false,true);throw new AssertionError("Remote milling accepted");}catch(IllegalArgumentException expected){}
    // Native path creation may settle after this same-tick request.
    // Observe a real path on subsequent ticks and require end-to-end movement.
    c.assertEquals(staff.work.getString("status"),"Walking to "+stand.toShortString(),"Milling requests its stricter native approach without debit");
    c.assertEquals(from.getStack(0).getCount(),24,"Navigation starts without debit");return;
   }
   if(!staff.getNavigation().isIdle())nativePathObserved.set(true);
   if(!discoveryChecked.get()&&discoveryObserved(c,town,origin,discoveryBoundary.get()))discoveryChecked.set(true);
   var custody=ServiceCustody.journal(w).get(order.get().get("id").getAsString());
   if(custody!=null&&custody.getString("phase").equals("owned")&&recoveryStage.get()==0){w.setBlockState(grindingPos,Blocks.AIR.getDefaultState());changedAt.set(c.getTick());recoveryStage.set(1);}
   if(recoveryStage.get()==1){
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,output),VillageBlocks.FLOUR),0,"Station loss retains paid native custody without public output");
    if(c.getTick()-changedAt.get()<40)return;
    w.setBlockState(grindingPos,grindingState);for(int n=0;n<27;n++)NativeInventories.at(w,output).setStack(n,new ItemStack(Items.STONE,64));
    staff.refreshPositionAndAngles(stand.getX()-2.75,stand.getY(),stand.getZ()+.5,0,0);staff.getNavigation().stop();
    c.assertTrue(!stand.isWithinDistance(staff.getPos(),3),"Paid Miller displaced outside attendance; retained flour still requires real return walking");
    changedAt.set(c.getTick());recoveryStage.set(2);return;
   }
   if(recoveryStage.get()==2){
    if(stand.isWithinDistance(staff.getPos(),3))recoveryMoved.set(true);
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,output),VillageBlocks.FLOUR),0,"Full output never overwrites player stock during paid recovery");
    if(c.getTick()-changedAt.get()<40)return;NativeInventories.at(w,output).clear();recoveryStage.set(3);return;
   }
   if(stand.isWithinDistance(staff.getPos(),3)){moved.set(true);if(recoveryStage.get()>=2)recoveryMoved.set(true);}
   var current=ServiceEngine.orders(w,town).stream().filter(o->o.get("id").equals(order.get().get("id"))).findFirst().orElseThrow();
   if(!current.get("state").getAsString().equals("completed"))return;
   if(!discoveryChecked.get())return;
   c.assertEquals(recoveryStage.get(),3,"Real ticking recovered station loss and full output after debit");c.assertTrue(nativePathObserved.get(),"Subsequent actual ticks run a native path inside the milling attendance radius");c.assertTrue(moved.get(),"Actual server ticks/navigation bring Miller to station");c.assertTrue(recoveryMoved.get(),"Actual ticks return displaced paid Miller to attendance before retained output delivery");c.assertEquals(NativeInventories.count(NativeInventories.at(w,input),Items.WHEAT),21,"Three actual wheat consumed");c.assertEquals(NativeInventories.count(NativeInventories.at(w,input),Items.WHEAT_SEEDS),16,"Seed reserve retained");c.assertEquals(NativeInventories.count(NativeInventories.at(w,output),VillageBlocks.FLOUR),3,"Native flour delivered");cleanup.run();c.complete();
  }catch(Throwable ex){try{captureAttendance.accept("failure-before-cleanup");}catch(Throwable diagnosticFailure){ex.addSuppressed(diagnosticFailure);}try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){ex.addSuppressed(cleanupFailure);}throw ex instanceof RuntimeException?(RuntimeException)ex:new RuntimeException(ex);}});
  c.waitAndRun(460,cleanup);
  }catch(RuntimeException|Error setupFailure){try{if(registeredCleanup[0]!=null)registeredCleanup[0].run();else try{for(var actor:earlyActors)if(actor!=null)actor.discard();}finally{acquired.forEach(p->w.setChunkForced(p.x,p.z,false));}}catch(RuntimeException|Error cleanupFailure){setupFailure.addSuppressed(cleanupFailure);}throw setupFailure;}
 }
 @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miller-farmer-fence",tickLimit=100)
 public void configuredFarmerDeliveryFenceSurvivesPausedTransitionAndSavedReload(TestContext c){
  var w=c.getWorld();var state=SettlementState.get(w);var staff=VillageEntities.WORKER.create(w);staff.role("farmer");staff.work.putBoolean("cropOrders",true);
  var o=new JsonObject();o.addProperty("version",2);o.addProperty("id",UUID.randomUUID().toString());o.addProperty("village",UUID.randomUUID().toString());o.addProperty("staff",staff.getUuidAsString());o.addProperty("role","farmer");o.addProperty("service","native_delivery");o.addProperty("definition",1);o.addProperty("source",0L);o.addProperty("destination",1L);o.addProperty("slot",0);o.addProperty("progress",0);o.addProperty("reason","Native transition fixture");
  try{
   for(String phase:List.of("queued","waiting","working","prepared","paused","completed","cancelled")){
    o.addProperty("state",phase);ServiceOrders.validate(o);state.serviceOrders.add(o);
    boolean blocked=!Set.of("completed","cancelled").contains(phase);
    c.assertTrue(ServiceEngine.assigned(w,staff)==blocked,"Configured Farmer field duty fence: "+phase);
    var saved=state.writeNbt(new NbtCompound(),w.getRegistryManager());var reloaded=SettlementState.read(saved,w.getRegistryManager());
    var restored=reloaded.serviceOrders.asList().stream().map(JsonElement::getAsJsonObject).filter(v->v.get("id").equals(o.get("id"))).findFirst().orElseThrow();
    c.assertTrue(restored.equals(o)&&ServiceOrders.blocksDuty(restored,true)==blocked,"Actual NBT state roundtrip retains Farmer service fence: "+phase);
    state.serviceOrders.asList().remove(o);
   }
   o.addProperty("state","paused");state.serviceOrders.add(o);staff.work.remove("cropOrders");
   c.assertTrue(!ServiceEngine.assigned(w,staff),"Legacy unconfigured Farmer keeps existing paused-duty behavior");
  }finally{state.serviceOrders.asList().removeIf(v->v.isJsonObject()&&v.getAsJsonObject().has("id")&&v.getAsJsonObject().get("id").equals(o.get("id")));staff.discard();}
  c.complete();
 }
 @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="miller-shared-target",tickLimit=900)
 public void millerTwoResidentsSharedDoubleChestRetainedBatchReopensBeforeAnotherDebit(TestContext c){
  var w=c.getWorld();var origin=c.getAbsolutePos(new BlockPos(1,3,1)).east(180000);
  var layout=NativeCatalog.find("windmill","post_mill");var template=NativeCatalog.template(layout);var slot=template.getAsJsonArray("workplaces").get(0).getAsJsonObject();
  var stand=origin.add(slot.get("x").getAsInt(),slot.get("y").getAsInt(),slot.get("z").getAsInt());var p=slot.getAsJsonObject("station");var station=origin.add(p.get("x").getAsInt(),p.get("y").getAsInt(),p.get("z").getAsInt());
  var sourceA=origin.add(7,1,14);var sourceB=origin.add(9,1,12);var left=origin.add(12,5,14);var right=left.east();
  var grind=template.getAsJsonArray("blocks").asList().stream().map(JsonElement::getAsJsonArray).filter(cell->template.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString().startsWith("minecraft:grindstone")).findFirst().orElseThrow();
  var grinder=origin.add(grind.get(0).getAsInt(),grind.get(1).getAsInt(),grind.get(2).getAsInt());var grindingState=NativeCatalog.state(template.getAsJsonArray("palette").get(grind.get(3).getAsInt()).getAsString());
  var tickets=new LinkedHashMap<ChunkPos,Boolean>();var center=new ChunkPos(origin);for(int x=-1;x<=2;x++)for(int z=-1;z<=2;z++){var at=new ChunkPos(center.x+x,center.z+z);tickets.put(at,w.getForcedChunks().contains(at.toLong()));}
  var acquired=new LinkedHashSet<ChunkPos>();var earlyActors=new ArrayList<WorkerEntity>();var registeredCleanup=new Runnable[1];
  try {
  NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
  NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
  var town=nativeTown(c,origin);town.getAsJsonArray("stores").add(left.asLong());town.getAsJsonArray("stores").add(right.asLong());
  var building=completedMill(origin,layout,template);town.getAsJsonArray("completed").add(building);
  var a=VillageEntities.WORKER.create(w);earlyActors.add(a);var b=VillageEntities.WORKER.create(w);earlyActors.add(b);
  // The service policy accepts explicitly assigned residents at this registered
  // station; the shared-output guard must hold independently of roster allocation.
  for(var worker:List.of(a,b)){
   worker.role("miller");worker.membership(town);worker.getBrain().remember(net.minecraft.entity.ai.brain.MemoryModuleType.HOME,GlobalPos.create(w.getRegistryKey(),origin.add(worker==a?24:26,1,24)));worker.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);worker.work.putLong("station",station.asLong());worker.work.putString("stationType","minecraft:composter");worker.work.putLong("store",(worker==a?sourceA:sourceB).asLong());
   var resident=new JsonObject();resident.addProperty("uuid",worker.getUuidAsString());resident.addProperty("role","miller");resident.addProperty("slot",layout.get("file").getAsString()+":"+slot.get("slot"));resident.addProperty("bed",origin.add(worker==a?24:26,1,24).asLong());town.getAsJsonArray("residents").add(resident);
  }
  var discoveryBoundary=new AtomicLong(Long.MAX_VALUE);var discoveryChecked=new AtomicBoolean();var observer=new AtomicReference<net.minecraft.server.network.ServerPlayerEntity>();
  var done=new AtomicBoolean();var setup=new AtomicBoolean();var spawned=new AtomicBoolean();var orderA=new AtomicReference<JsonObject>();var orderB=new AtomicReference<JsonObject>();var held=new AtomicLong(-1);var checks=new AtomicInteger();
  var initialTown=town.deepCopy();
  Runnable cleanup=()->{if(!done.compareAndSet(false,true))return;try{var state=SettlementState.get(w);try{cleanTown(c,town);state.serviceOrders.asList().removeIf(e->ServiceEngine.supported(e)&&e.getAsJsonObject().get("village").equals(town.get("id")));}finally{state.markDirty();}}finally{try{if(observer.get()!=null)observer.get().discard();}finally{try{a.discard();}finally{try{b.discard();}finally{acquired.forEach(at->w.setChunkForced(at.x,at.z,false));}}}}};registeredCleanup[0]=cleanup;
  c.runAtEveryTick(()->{if(done.get())return;try{
   if(c.getTick()>820)throw new AssertionError("Two-Miller held-output regression timed out");
   if(!setup.get()){
    if(tickets.keySet().stream().anyMatch(at->!w.shouldTickEntity(at.getStartPos())||!w.getChunkManager().isTickingFutureReady(at.toLong())))return;
    for(var raw:template.getAsJsonArray("blocks")){var cell=raw.getAsJsonArray();w.setBlockState(origin.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt()),NativeCatalog.state(template.getAsJsonArray("palette").get(cell.get(3).getAsInt()).getAsString()));}
    w.setBlockState(sourceB,Blocks.BARREL.getDefaultState());
    var chest=Blocks.CHEST.getDefaultState().with(ChestBlock.FACING,Direction.NORTH);w.setBlockState(left,chest.with(ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.LEFT));w.setBlockState(right,chest.with(ChestBlock.CHEST_TYPE,net.minecraft.block.enums.ChestType.RIGHT));
    for(int x:List.of(24,26)){var bed=origin.add(x,1,24);w.setBlockState(bed.down(),Blocks.STONE.getDefaultState());w.setBlockState(bed.north().down(),Blocks.STONE.getDefaultState());w.setBlockState(bed,Blocks.RED_BED.getDefaultState().with(BedBlock.FACING,Direction.NORTH));w.setBlockState(bed.north(),Blocks.RED_BED.getDefaultState().with(BedBlock.FACING,Direction.NORTH).with(BedBlock.PART,net.minecraft.block.enums.BedPart.HEAD));}
    setup.set(true);
   }
   if(!spawned.get()){c.assertTrue(w.spawnEntity(a)&&w.spawnEntity(b),"Two native Miller entities spawned");spawned.set(true);return;}
   if(w.getEntity(a.getUuid())!=a||w.getEntity(b.getUuid())!=b)return;
   if(orderA.get()==null){
    registerTown(c,town,origin);discoveryBoundary.set((Math.floorDiv(w.getTime(),100)+1)*100);var player=c.createMockCreativeServerPlayerInWorld();player.refreshPositionAndAngles(origin.getX()+.5,origin.getY()+2,origin.getZ()+.5,0,0);observer.set(player);for(var at:List.of(sourceA,sourceB)){var inv=NativeInventories.at(w,at);inv.clear();inv.setStack(0,new ItemStack(Items.WHEAT,24));inv.setStack(1,new ItemStack(Items.WHEAT_SEEDS,16));}
    var output=NativeInventories.at(w,left);output.clear();c.assertEquals(output.size(),54,"Actual native double chest aliases");output.setStack(0,new ItemStack(VillageBlocks.FLOUR,61));
    orderA.set(ServiceEngine.enqueue(w,town,a,0,BakerRecipe.MILL,sourceA,left));return;
   }
   if(!discoveryChecked.get()&&discoveryObserved(c,town,origin,discoveryBoundary.get()))discoveryChecked.set(true);
   var journal=ServiceCustody.journal(w);var record=journal.get(orderA.get().get("id").getAsString());
   if(held.get()<0){
    if(record==null||!record.getString("phase").equals("owned"))return;
    w.setBlockState(grinder,Blocks.AIR.getDefaultState());held.set(c.getTick());orderB.set(ServiceEngine.enqueue(w,town,b,0,BakerRecipe.MILL,sourceB,right));
   }
   if(checks.get()<3){
    if(c.getTick()-held.get()<20*(checks.get()+1))return;
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,left),VillageBlocks.FLOUR),61,"A paid output held during station recovery");
    // Save/reconstruct actual native stores and the checked WAL. Only service
    // intent JSON is reloaded from settlement NBT; no item is represented there.
    for(var at:List.of(sourceA,sourceB,left,right)){var disk=NativeStoreCustody.persist(w,at);CustodyGameTests.reloadParticipant(w,at,disk);}
    var restored=reopenTownWithEvidence(c,initialTown,town,origin,checks.get());
    var state=SettlementState.get(w);state.serviceOrders.asList().removeIf(e->ServiceEngine.supported(e)&&e.getAsJsonObject().get("village").equals(town.get("id")));for(var value:restored.serviceOrders)if(value.getAsJsonObject().get("village").equals(town.get("id")))state.serviceOrders.add(value.deepCopy());
    // Remove only this world's transient cache; the next production call must
    // reopen the real checked file exactly as a fresh world instance would.
    var field=ServiceCustody.class.getDeclaredField("JOURNALS");field.setAccessible(true);((Map<?,?>)field.get(null)).remove(w);
    var reopened=ServiceCustody.journal(w);c.assertEquals(reopened.get(orderA.get().get("id").getAsString()).getString("phase"),"owned","Checked pending authority survives reopen");
    var current=ServiceEngine.orders(w,town).stream().filter(o->o.get("id").equals(orderB.get().get("id"))).findFirst().orElseThrow();
    // Isolate output-domain admission from the shared broken fixture: the
    // production begin guard must refuse B before it touches either store.
    try{ServiceCustody.begin(w,current,1);throw new AssertionError("Second Miller debit accepted during retained output");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("unresolved checked milling custody"),"Exact shared-domain guard refused B");}
    c.assertTrue(reopened.get(current.get("id").getAsString())==null,"No second WAL debit");c.assertEquals(NativeInventories.count(NativeInventories.at(w,sourceB),Items.WHEAT),24,"B retains all native grain through repeated reload");checks.incrementAndGet();
    if(checks.get()==3)w.setBlockState(grinder,grindingState);return;
   }
   var currentA=ServiceEngine.orders(w,town).stream().filter(o->o.get("id").equals(orderA.get().get("id"))).findFirst().orElseThrow();if(!currentA.get("state").getAsString().equals("completed"))return;
   var currentB=ServiceEngine.orders(w,town).stream().filter(o->o.get("id").equals(orderB.get().get("id"))).findFirst().orElseThrow();
   c.assertEquals(NativeInventories.count(NativeInventories.at(w,left),VillageBlocks.FLOUR),64,"Exactly64, never67; A paid output preserved");c.assertEquals(NativeInventories.count(NativeInventories.at(w,sourceA),Items.WHEAT),21,"A consumed exactly3 wheat");c.assertEquals(NativeInventories.count(NativeInventories.at(w,sourceB),Items.WHEAT),24,"B never paid another batch");
   if(!currentB.get("state").getAsString().equals("waiting")||!currentB.get("reason").getAsString().contains("Flour target"))return;
   if(!discoveryChecked.get())return;
   ServiceOrders.cancel(currentB,o->ServiceEngine.save(w,o));ServiceCustody.reconcile(w);cleanup.run();c.complete();
  }catch(Throwable ex){try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){ex.addSuppressed(cleanupFailure);}throw ex instanceof RuntimeException?(RuntimeException)ex:new RuntimeException(ex);}});
  c.waitAndRun(850,cleanup);
  }catch(RuntimeException|Error setupFailure){try{if(registeredCleanup[0]!=null)registeredCleanup[0].run();else try{for(var actor:earlyActors)if(actor!=null)actor.discard();}finally{acquired.forEach(at->w.setChunkForced(at.x,at.z,false));}}catch(RuntimeException|Error cleanupFailure){setupFailure.addSuppressed(cleanupFailure);}throw setupFailure;}
 }
}
