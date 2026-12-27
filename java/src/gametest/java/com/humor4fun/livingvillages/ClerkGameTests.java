package com.humor4fun.livingvillages;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.test.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Real vanilla storage + checked WAL/chunk reload, separate from mock and device evidence. */
public class ClerkGameTests implements FabricGameTest {
  private static ItemStack supplies(){return supplies(Items.BUNDLE);}
  private static ItemStack supplies(Item carrier){var bag=new ItemStack(carrier);var keepsake=new ItemStack(Items.PAPER);var unknown=new NbtCompound();unknown.putString("addon:unknown","preserve");keepsake.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(unknown));keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Keep native data"));bag.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Writing supplies"));bag.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.PAPER),new ItemStack(Items.BOOK),new ItemStack(Items.INK_SAC),keepsake)));return bag;}
  private static void reset(TestContext c,BlockPos a,BlockPos b){var w=c.getWorld();for(var p:List.of(a,b)){w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());}NativeInventories.at(w,a).setStack(0,supplies());}
  private static void reload(TestContext c,BlockPos a,BlockPos b)throws Exception{var w=c.getWorld();var sa=NativeStoreCustody.persist(w,a);var sb=NativeStoreCustody.persist(w,b);CustodyGameTests.reloadParticipant(w,a,sa);CustodyGameTests.reloadParticipant(w,b,sb);}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-wal",tickLimit=400)
  public void clerkNativeCopyReloadsEveryOwnershipPhaseWithoutDuplicateOrMetadataLoss(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(94000);var b=a.east(32);
    for(var carrier:List.of(Items.BUNDLE,VillageBlocks.TAILOR_CARRIER))for(boolean cancel:List.of(false,true)){
      reset(c,a,b);NativeInventories.at(w,a).setStack(0,supplies(carrier));var j=new CustodyJournal(Files.createTempDirectory("lv-clerk-").resolve("journal.nbt"));String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var r=adapter.prepare(a,0,b,0);ClerkRecipe.prepare(w,r,id,"issued:9:committed\nnative_delivery: Committed delivery");NativeCustody.begin(id,r,j::put,adapter);
      for(int n=0;n<7;n++){reload(c,a,b);j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),cancel,j::put,new NativeStoreCustody(w,id,j));}
      var from=NativeInventories.at(w,a);var to=NativeInventories.at(w,b);var bag=cancel?from.getStack(0):to.getStack(0);c.assertTrue(bag.isOf(carrier),"Original real bundle or craftable carrier returns or delivers");c.assertTrue((cancel?to:from).getStack(0).isEmpty(),"No second native bundle");
      int paper=0,books=0,ink=0,copies=0,keepsakes=0;
      for(var s:bag.get(DataComponentTypes.BUNDLE_CONTENTS).iterate()){if(s.contains(DataComponentTypes.CUSTOM_DATA)){keepsakes++;c.assertEquals(s.get(DataComponentTypes.CUSTOM_DATA).copyNbt().getString("addon:unknown"),"preserve","Unknown native data retained");c.assertTrue(s.get(DataComponentTypes.CUSTOM_NAME).getString().equals("Keep native data"),"Native custom name retained");}else if(s.get(DataComponentTypes.CUSTOM_NAME)!=null)copies+=s.getCount();else if(s.isOf(Items.PAPER))paper+=s.getCount();else if(s.isOf(Items.BOOK))books+=s.getCount();else if(s.isOf(Items.INK_SAC))ink+=s.getCount();}
      c.assertEquals(keepsakes,1,"Untouched opaque native item remains once");c.assertEquals(copies,cancel?0:1,"Exactly one paid ledger copy, or original unpaid supplies");c.assertEquals(paper,cancel?1:0,"Real paper payment");c.assertEquals(books,cancel?1:0,"Real book payment");c.assertEquals(ink,cancel?1:0,"Real ink payment");
      // A player collecting the admitted bundle cannot make recovery recreate it.
      (cancel?from:to).setStack(0,ItemStack.EMPTY);for(int n=0;n<3;n++)NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));c.assertTrue(from.getStack(0).isEmpty()&&to.getStack(0).isEmpty(),"Collected copy is never replaced");
    }
    c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-wal",tickLimit=400)
  public void clerkFullOutputRetainsRealSuppliesAndImmutableDocumentAuthority(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(95000);var b=a.east(32);reset(c,a,b);var j=new CustodyJournal(Files.createTempDirectory("lv-clerk-full-").resolve("journal.nbt"));String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var r=adapter.prepare(a,0,b,0);ClerkRecipe.prepare(w,r,id,"Pending order; no promised delivery");NativeCustody.begin(id,r,j::put,adapter);NativeCustody.recover(id,j.get(id),false,j::put,adapter);
    var to=NativeInventories.at(w,b);for(int i=0;i<to.size();i++)to.setStack(i,new ItemStack(Items.STONE,64));
    try{NativeCustody.recover(id,j.get(id),false,j::put,adapter);throw new AssertionError("Full output admitted a copy");}catch(IllegalArgumentException expected){}
    c.assertEquals(j.get(id).getString("phase"),"owned","Exact original bundle remains owned");
    var changed=j.get(id);changed.getCompound("clerk").putString("text","Forged delivery");try{j.put(id,changed);throw new AssertionError("Changed document authority accepted");}catch(java.io.IOException expected){}
    to.setStack(0,ItemStack.EMPTY);for(int n=0;n<5;n++)NativeCustody.recover(id,j.get(id),false,j::put,adapter);c.assertTrue(to.getStack(0).isOf(Items.BUNDLE),"Paid copy delivered once output room restored");c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-desk",tickLimit=100)
  public void clerkNativeDeskRequiresLivingHousedAssignedStaffAndAccessibleLectern(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1));var station=a.east(2).south();var stand=a.east(2);var bed=a.west();
    for(int x=-2;x<=4;x++)for(int z=-1;z<=2;z++){w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());}
    w.setBlockState(station,Blocks.LECTERN.getDefaultState());w.setBlockState(bed,Blocks.RED_BED.getDefaultState());
    var town=com.google.gson.JsonParser.parseString("{\"id\":\"clerk-desk-test\",\"residents\":[],\"completed\":[]}").getAsJsonObject();
    var staff=VillageEntities.WORKER.create(w);staff.role("clerk");staff.membership(town);staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);staff.work.putLong("station",station.asLong());w.spawnEntity(staff);
    try{
      var resident=new com.google.gson.JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","clerk");resident.addProperty("slot","town_hall--council_hall:0");resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);
      var building=com.google.gson.JsonParser.parseString("{\"file\":\"town_hall--council_hall\",\"x\":0,\"y\":0,\"z\":0,\"workplaces\":[{\"role\":\"clerk\",\"slot\":0,\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();building.addProperty("x",a.getX());building.addProperty("y",a.getY());building.addProperty("z",a.getZ());town.getAsJsonArray("completed").add(building);
      ClerkService.ready(w,town,staff);
      w.setBlockState(station,Blocks.AIR.getDefaultState());try{ClerkService.ready(w,town,staff);throw new AssertionError("Broken lectern accepted");}catch(IllegalArgumentException expected){}w.setBlockState(station,Blocks.LECTERN.getDefaultState());
      w.setBlockState(stand.up(),Blocks.STONE.getDefaultState());try{ClerkService.ready(w,town,staff);throw new AssertionError("Blocked civic desk accepted");}catch(IllegalArgumentException expected){}w.setBlockState(stand.up(),Blocks.AIR.getDefaultState());
      resident.remove("bed");try{ClerkService.ready(w,town,staff);throw new AssertionError("Unhoused Clerk accepted");}catch(IllegalArgumentException expected){}resident.addProperty("bed",bed.asLong());
      staff.role("baker");try{ClerkService.ready(w,town,staff);throw new AssertionError("Reassigned Clerk accepted");}catch(IllegalArgumentException expected){}staff.role("clerk");staff.discard();try{ClerkService.ready(w,town,staff);throw new AssertionError("Unavailable Clerk accepted");}catch(IllegalArgumentException expected){}
    }finally{staff.discard();}
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-diagnosis",tickLimit=400)
  public void clerkCurrentBakeryDiagnosisNeverDispatchesOrChangesNativeOrders(TestContext c)throws Exception{
    var w=c.getWorld();var callback=new java.util.concurrent.atomic.AtomicReference<Runnable>();
    c.runAtEveryTick(()->{var step=callback.get();if(step!=null)step.run();});
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(97500);var b=a.east(4);var stand=a.north(2);var station=stand.east();var bed=a.west(2);
    var tickets=new LinkedHashMap<net.minecraft.util.math.ChunkPos,Boolean>();
    for(var center:List.of(new net.minecraft.util.math.ChunkPos(a),new net.minecraft.util.math.ChunkPos(b)))for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
      var pos=new net.minecraft.util.math.ChunkPos(center.x+x,center.z+z);tickets.putIfAbsent(pos,w.getForcedChunks().contains(pos.toLong()));
    }
    var acquired=new LinkedHashSet<net.minecraft.util.math.ChunkPos>();var spawned=new java.util.concurrent.atomic.AtomicBoolean();var finished=new java.util.concurrent.atomic.AtomicBoolean();
    var state=SettlementState.get(w);var town=com.google.gson.JsonParser.parseString("{\"id\":\"clerk-diagnosis-native\",\"residents\":[],\"completed\":[],\"stores\":[],\"paused\":true,\"blocked\":true,\"workersPaused\":false,\"bank\":0,\"age\":0,\"builder\":\"\",\"credit\":{}}").getAsJsonObject();
    town.addProperty("name","Clerk diagnosis fixture");town.addProperty("x",a.getX());town.addProperty("y",a.getY());town.addProperty("z",a.getZ());town.addProperty("last",w.getTime());town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.getAsJsonArray("stores").add(b.asLong());
    var staff=VillageEntities.WORKER.create(w);staff.role("baker");staff.membership(town);staff.work.putLong("store",a.asLong());staff.work.putLong("station",station.asLong());staff.work.putString("stationType","minecraft:composter");staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);
    Runnable cleanup=()->{if(!finished.compareAndSet(false,true))return;try{state.serviceOrders.asList().removeIf(raw->raw.isJsonObject()&&town.get("id").equals(raw.getAsJsonObject().get("village")));state.towns.remove(town);}finally{try{staff.discard();}finally{acquired.forEach(pos->w.setChunkForced(pos.x,pos.z,false));state.markDirty();}}};
    try{
      NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
      callback.set(()->{if(finished.get())return;try{
        c.assertTrue(c.getTick()<160,"Actual native Clerk fixture actor readiness timed out");
        if(!spawned.get()){
          if(tickets.keySet().stream().anyMatch(pos->!w.shouldTickEntity(pos.getStartPos())||!w.getChunkManager().isTickingFutureReady(pos.toLong())))return;
          for(int x=-3;x<=9;x++)for(int z=-3;z<=2;z++)for(int y=-1;y<=1;y++)w.setBlockState(a.add(x,y,z),(y==-1?Blocks.STONE:Blocks.AIR).getDefaultState());
          reset(c,a,b);w.setBlockState(station,Blocks.COMPOSTER.getDefaultState());w.setBlockState(bed,Blocks.RED_BED.getDefaultState());
          // Java's existing wheat-bread contract consumes a plain native wheat
          // stack; ingredient bundles belong to Bedrock and other Java recipes.
          NativeInventories.at(w,a).setStack(0,new ItemStack(Items.WHEAT,12));
          var resident=new com.google.gson.JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","baker");resident.addProperty("slot","bakery--bakers_home:0");resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);
          var building=com.google.gson.JsonParser.parseString("{\"file\":\"bakery--bakers_home\",\"x\":0,\"y\":0,\"z\":0,\"w\":9,\"h\":2,\"d\":5,\"stocked\":[],\"beds\":[],\"workplaces\":[{\"role\":\"baker\",\"slot\":0,\"stationType\":\"minecraft:composter\",\"station\":{\"x\":1,\"y\":0,\"z\":0},\"x\":0,\"y\":0,\"z\":0}]}").getAsJsonObject();building.addProperty("x",stand.getX());building.addProperty("y",stand.getY());building.addProperty("z",stand.getZ());var home=new com.google.gson.JsonObject();home.addProperty("x",bed.getX()-stand.getX());home.addProperty("y",bed.getY()-stand.getY());home.addProperty("z",bed.getZ()-stand.getZ());building.getAsJsonArray("beds").add(home);town.getAsJsonArray("completed").add(building);state.towns.add(town);
          c.assertTrue(w.spawnEntity(staff),"Native world accepts the actual Baker");spawned.set(true);return;
        }
        if(w.getEntity(staff.getUuid())!=staff)return;
        c.assertTrue(staff.isAlive()&&w.shouldTickEntity(staff.getBlockPos()),"Same actual UUID is registered and ticking");
        var o=ServiceEngine.enqueue(w,town,staff,0,BakerRecipe.ID,a,b);c.assertTrue(ServiceEngine.orders(w,town).get(0)==o,"Enqueue preserves the existing live saved order reference");var before=o.deepCopy();var input=NativeInventories.at(w,a).getStack(0).copy();
        staff.refreshPositionAndAngles(stand.getX()+5.5,stand.getY(),stand.getZ()+.5,0,0);staff.getNavigation().stop();
        try{ClerkService.diagnose(w,o);throw new AssertionError("Unattended bakery admitted");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("workstation"),"Actual attendance shortage reported: "+expected.getMessage());}
        c.assertTrue(staff.getNavigation().isIdle(),"Report cannot start native navigation");c.assertTrue(before.equals(o)&&before.equals(ServiceEngine.orders(w,town).get(0)),"Report cannot advance or reserve the live saved order");
        staff.refreshPositionAndAngles(stand.getX()+.5,stand.getY(),stand.getZ()+.5,0,0);ClerkService.diagnose(w,o);
        NativeInventories.at(w,a).setStack(0,ItemStack.EMPTY);try{ClerkService.diagnose(w,o);throw new AssertionError("Missing ingredients ignored");}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("input"),"Actual current ingredient shortage reported: "+expected.getMessage());}NativeInventories.at(w,a).setStack(0,input.copy());
        c.assertTrue(ItemStack.areEqual(input,NativeInventories.at(w,a).getStack(0)),"Native ingredients unchanged");c.assertTrue(NativeInventories.at(w,b).isEmpty(),"No reward or output manufactured");c.assertTrue(before.equals(o)&&before.equals(ServiceEngine.orders(w,town).get(0)),"No order progress or debit through observation");
        cleanup.run();c.complete();
      }catch(Throwable failure){try{cleanup.run();}catch(RuntimeException|Error fault){failure.addSuppressed(fault);}throw new AssertionError("Native Clerk diagnosis fixture failed: "+failure,failure);}});
    }catch(RuntimeException|Error failure){try{cleanup.run();}catch(RuntimeException|Error fault){failure.addSuppressed(fault);}throw failure;}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-legacy-checkpoint",tickLimit=100)
  public void clerkLegacyObservationFailureCannotBlockOriginalNativeCheckpoint(TestContext c){
    var w=c.getWorld();var state=SettlementState.get(w);var legacy=com.google.gson.JsonParser.parseString("{\"residents\":[],\"completed\":[],\"foreign\":\"original legacy data\"}").getAsJsonObject();var original=legacy.deepCopy();state.towns.add(legacy);
    try{ClerkSources.construction(w,legacy);ClerkSources.savedOrders(w,legacy);state.checkpoint(w);c.assertTrue(legacy.equals(original),"Unknown source identity never erases or rewrites original legacy data");c.assertTrue(state.workReportGaps.has(ClerkSources.UNATTRIBUTED),"Unavailable report identity is visible as unknown");c.assertTrue(state.towns.asList().contains(legacy),"Native checkpoint retains original source record");}finally{state.towns.remove(legacy);state.markDirty();}
    c.complete();
  }

  private static com.google.gson.JsonObject auditOrder(String id,String town,BlockPos a,BlockPos b,String state){
    var o=new com.google.gson.JsonObject();o.addProperty("version",2);o.addProperty("id",id);o.addProperty("village",town);o.addProperty("staff",java.util.UUID.randomUUID().toString());o.addProperty("role","clerk");o.addProperty("service","native_delivery");o.addProperty("definition",1);o.addProperty("source",a.asLong());o.addProperty("destination",b.asLong());o.addProperty("slot",0);o.addProperty("progress",2);o.addProperty("state",state);o.addProperty("reason",state.equals("completed")?"Checked native shipment delivered":"Requested work; no delivery promised");return o;
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-source-audit",tickLimit=400)
  public void clerkCommittedNativeShipmentArchivesWithoutClerkAndSurvivesFullLedgerRecovery(TestContext c)throws Exception{
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(96000);var b=a.east(32);reset(c,a,b);
    var state=SettlementState.get(w);var town=com.google.gson.JsonParser.parseString("{\"id\":\"clerk-source-audit\",\"residents\":[],\"completed\":[]}").getAsJsonObject();state.towns.add(town);
    try{
      var j=ServiceCustody.journal(w);String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);ServiceEngine.save(w,auditOrder(id,"clerk-source-audit",a,b,"queued"));NativeCustody.begin(id,adapter.prepare(a,0,b,0),j::put,adapter);
      for(int n=0;n<6;n++){reload(c,a,b);NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));}
      c.assertEquals(j.get(id).getString("phase"),"done","Only a checked real committed shipment enters audit");var delivered=NativeInventories.at(w,b).getStack(0).copy();
      var committed=auditOrder(id,"clerk-source-audit",a,b,"completed");ServiceEngine.save(w,committed);var saved=ServiceEngine.orders(w,town).get(0).deepCopy();ServiceEngine.archive(w,saved);
      c.assertTrue(ServiceEngine.orders(w,town).isEmpty(),"Archive succeeds without observing Clerk, desk or paper");c.assertEquals(ClerkService.load(town).getAsJsonArray("entries").get(0).getAsJsonObject().get("event").getAsString(),id+":committed","Real shipment receipt retained before source disappears");
      for(int n=1;n<=96;n++){var request=auditOrder("audit-cancel:"+n,"clerk-source-audit",a,b,"queued");ServiceEngine.save(w,request);ServiceOrders.cancel(request,o->ServiceEngine.save(w,o));ServiceEngine.archive(w,request);}
      var ledger=ClerkService.load(town).deepCopy();c.assertEquals(ledger.getAsJsonArray("entries").size(),64,"Bounded detailed receipts");c.assertEquals(ledger.getAsJsonObject("archive").get("committed").getAsInt(),1,"Exactly one real archived delivery; cancellations never become goods");
      ServiceEngine.save(w,saved);ServiceEngine.archive(w,saved);c.assertTrue(ledger.equals(ClerkService.load(town)),"Old source receipt cannot count twice after detail retirement");var anonymous=committed.deepCopy();anonymous.remove("clerkAudit");try{ServiceEngine.save(w,anonymous);throw new AssertionError("Anonymous archived completion was recreated");}catch(IllegalArgumentException expected){}c.assertTrue(ItemStack.areEqual(delivered,NativeInventories.at(w,b).getStack(0)),"Audit and duplicate recovery do not touch native cargo or metadata");c.assertTrue(NativeInventories.at(w,a).getStack(0).isEmpty(),"No source recreation");
      var durable=SettlementState.read(state.writeNbt(new NbtCompound(),w.getRegistryManager()),w.getRegistryManager());var reloaded=durable.towns.asList().stream().map(com.google.gson.JsonElement::getAsJsonObject).filter(t->t.get("id").equals(town.get("id"))).findFirst().orElseThrow();c.assertTrue(ledger.equals(ClerkService.load(reloaded)),"Full source audit and compaction identities survive native NBT reload");
    }finally{for(var o:ServiceEngine.orders(w,town))state.serviceOrders.remove(o);state.towns.remove(town);state.markDirty();}
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-source-audit",tickLimit=400)
  public void clerkConstructionCompletedRecordSurvivesMissingStaffReloadAndFullReportRetention(TestContext c)throws Exception{
    var w=c.getWorld();var state=SettlementState.get(w);var town=com.google.gson.JsonParser.parseString("{\"id\":\"clerk-construction-reload\",\"project\":\"cottage--parlor\",\"residents\":[],\"completed\":[]}").getAsJsonObject();state.towns.add(town);
    try{ClerkSources.construction(w,town);var first=town.getAsJsonObject("clerkConstruction").get("id").getAsString();var building=new com.google.gson.JsonObject();ClerkSources.completeConstruction(town,building);town.getAsJsonArray("completed").add(building);town.remove("project");state.checkpoint(w);
      var r=ClerkSources.reports(state,town.get("id").getAsString());c.assertEquals(r.getAsJsonArray("rows").get(0).getAsJsonObject().get("state").getAsString(),"committed","Completed source captured before observing any Clerk");state.workReports.add(town.get("id").getAsString(),ClerkReports.prioritize(r,first,"first"));
      var saved=SettlementState.read(state.writeNbt(new NbtCompound(),w.getRegistryManager()),w.getRegistryManager());c.assertEquals(ClerkReports.priority(ClerkSources.reports(saved,town.get("id").getAsString()).getAsJsonArray("rows").get(0).getAsJsonObject()),"first","Priority survives native settlement NBT reload");
      for(int n=2;n<=100;n++)ClerkSources.capture(w,town.get("id").getAsString(),ClerkReports.event("construction",town.get("id").getAsString(),town.get("id").getAsString()+":"+n,n,"cancelled","Construction request","Cancelled before building"));var full=ClerkSources.reports(state,town.get("id").getAsString()).deepCopy();ClerkSources.construction(w,town);c.assertTrue(full.equals(ClerkSources.reports(state,town.get("id").getAsString())),"Archived completed source never counts twice");c.assertEquals(town.getAsJsonArray("completed").size(),1,"Reporting cannot erase or duplicate a building");
    }finally{state.towns.remove(town);state.workReports.remove(town.get("id").getAsString());state.workReportGaps.remove(town.get("id").getAsString());state.markDirty();}c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="clerk-source-audit",tickLimit=400)
  public void clerkNativeFieldJournalReloadAndPlayerInterferenceCannotInventCommittedProduction(TestContext c)throws Exception{
    var w=c.getWorld();var site=FarmerGameTests.site(c,111);String owner=UUID.randomUUID().toString();var field=FarmerGameTests.entry(c,site,owner);var at=site.east();var store=site.east(4);var inv=NativeInventories.at(w,store);var keepsake=new ItemStack(Items.PAPER);keepsake.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Field keepsake"));inv.setStack(0,keepsake);w.setBlockState(at,Blocks.WHEAT.getDefaultState().with(net.minecraft.block.CropBlock.AGE,7));
    var before=FarmerFieldCustody.copy(inv);var planned=FarmerFieldCustody.copy(inv);planned.setStack(1,new ItemStack(Items.WHEAT,2));inv.setStack(2,new ItemStack(Items.DIAMOND));
    try{FarmerFieldCustody.begin(w,site,owner,field,at,w.getBlockState(at),Blocks.AIR.getDefaultState(),before,planned,true,field,(name,post)->{});throw new AssertionError("Player edit ignored");}catch(IllegalArgumentException expected){}
    c.assertTrue(!FarmerFieldCustody.get(w,site,owner).contains("clerkCommitted"),"Failed pre-debit interference has no committed report proof");c.assertTrue(inv.getStack(2).isOf(Items.DIAMOND),"Player item preserved");inv.setStack(2,ItemStack.EMPTY);
    FarmerFieldCustody.begin(w,site,owner,field,at,w.getBlockState(at),Blocks.AIR.getDefaultState(),before,planned,true,field,(name,post)->{});var completed=FarmerFieldCustody.get(w,site,owner);c.assertTrue(completed.getBoolean("clerkCommitted"),"Only checked native field image commits report outcome");var saved=FarmerGameTests.disk(c,site);FarmerGameTests.reload(c,site,at,saved);c.assertTrue(completed.equals(FarmerFieldCustody.get(w,site,owner)),"Report identity and completion proof reload from the actual field chunk image");
    for(int n=0;n<5;n++)FarmerFieldCustody.recover(w,site,owner,FarmerFieldCustody.get(w,site,owner),(name,post)->{});var reloaded=NativeInventories.at(w,store);c.assertEquals(reloaded.getStack(1).getCount(),2,"Repeated source observation/recovery does not duplicate wheat");c.assertTrue(reloaded.getStack(0).get(DataComponentTypes.CUSTOM_NAME).getString().equals("Field keepsake"),"Native keepsake metadata untouched");var report=ClerkSources.reports(SettlementState.get(w),ClerkSources.UNATTRIBUTED);long matching=report.getAsJsonArray("rows").asList().stream().map(com.google.gson.JsonElement::getAsJsonObject).filter(r->r.get("id").getAsString().equals(ClerkReports.id("field",owner+":"+completed.getLong("clerkOrdinal")))).count();c.assertEquals(matching,1L,"One report for real field handoff, no Clerk or paper dependency");c.complete();
  }

}
