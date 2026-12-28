package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Real native recipe/store adapters, independent chunk/WAL reloads and public collectors. */
public class BakerGameTests implements FabricGameTest {
  private static CustodyJournal journal() throws Exception {
    return new CustodyJournal(Files.createTempDirectory("lv-baker-").resolve("journal.nbt"));
  }
  private static void stores(TestContext c, BlockPos a, BlockPos b) {
    var w=c.getWorld();
    for(var p:List.of(a,b)) {
      w.getChunk(p);w.setBlockState(p,Blocks.AIR.getDefaultState());w.setBlockState(p,Blocks.BARREL.getDefaultState());
      ((AttachmentTarget)w.getWorldChunk(p)).setAttached(NativeStoreCustody.RECEIPTS,new NbtCompound());
    }
    NativeInventories.at(w,a).setStack(0,new ItemStack(Items.WHEAT,12));
    var keepsake=new ItemStack(Items.DIAMOND_PICKAXE);keepsake.setDamage(37);
    keepsake.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Do not bake"));
    NativeInventories.at(w,a).setStack(1,keepsake);
  }
  private static NbtCompound recipe(TestContext c, BlockPos a, BlockPos b, String id, CustodyJournal j) throws Exception {
    return BakerRecipe.prepare(c.getWorld(),new NativeStoreCustody(c.getWorld(),id,j).prepare(a,0,b,0));
  }
  private static void reload(TestContext c, BlockPos a, BlockPos b) throws Exception {
    var w=c.getWorld();
    // Explicit independently saved native participant files, then NEW block entities.
    var sa=NativeStoreCustody.persist(w,a);var sb=NativeStoreCustody.persist(w,b);
    CustodyGameTests.reloadParticipant(w,b,sb);CustodyGameTests.reloadParticipant(w,a,sa);
  }
  private static void finish(TestContext c, BlockPos a, BlockPos b, CustodyJournal j, String id, boolean cancel) throws Exception {
    var w=c.getWorld();
    for(int n=0;n<7;n++) {
      // Reload the recovery record without replacing the authoritative checked writer.
      var reloaded=new CustodyJournal(j.path());
      NativeCustody.recover(id,reloaded.get(id),cancel,j::put,new NativeStoreCustody(w,id,j));
    }
    var from=NativeInventories.at(w,a);var to=NativeInventories.at(w,b);
    int wheat=0,bread=0;
    for(var inv:List.of(from,to))for(int n=0;n<inv.size();n++){
      var s=inv.getStack(n);if(s.isOf(Items.WHEAT))wheat+=s.getCount();if(s.isOf(Items.BREAD))bread+=s.getCount();
    }
    c.assertTrue((wheat==12&&bread==0)||(wheat==9&&bread==1),"Unpaid ingredients or exactly one paid output; never both");
    c.assertEquals(from.getStack(1).getDamage(),37,"Unrelated native metadata survives partial debit");
    var adapter=new NativeStoreCustody(w,id,j);adapter.retire(j.get(id));
    c.assertTrue(!j.reserved(id),"Retired paid recipe cannot replay stale JSON");
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-wal",tickLimit=400)
  public void bakerEveryCheckedWalBoundaryReloadsPartialDebitAndOnePaidRecipe(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(80000);var b=a.east(32);
    for(String phase:List.of("extract","owned","remainder_admit","remainder_done","admit","done"))
      for(String boundary:List.of("pending-write","pending-read","file-force","rename","directory-force"))
        for(boolean after:List.of(false,true)){
          stores(c,a,b);var j=journal();String id=j.issue();var r=recipe(c,a,b,id,j);
          var adapter=new NativeStoreCustody(w,id,j);
          if(!phase.equals("extract"))NativeCustody.begin(id,r,j::put,adapter);
          if(!Set.of("extract","owned").contains(phase))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
          if(Set.of("remainder_done","admit","done").contains(phase))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
          if(Set.of("admit","done").contains(phase))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
          if(phase.equals("done"))NativeCustody.recover(id,j.get(id),false,j::put,adapter);
          var fired=new AtomicBoolean();
          var failing=new CustodyJournal(j.path(),(name,post)->{if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("bakery WAL fault");});
          var faultAdapter=new NativeStoreCustody(w,id,failing);
          try{
            if(phase.equals("extract"))NativeCustody.begin(id,r,failing::put,faultAdapter);
            else NativeCustody.recover(id,failing.get(id),false,failing::put,faultAdapter);
          }catch(java.io.IOException expected){}
          c.assertTrue(fired.get(),"Every selected real WAL boundary was injected");
          reload(c,a,b);j=new CustodyJournal(j.path());
          if(j.get(id)!=null)finish(c,a,b,j,id,false);
          else {
            c.assertEquals(NativeInventories.at(w,a).getStack(0).getCount(),12,"Failed initial intent leaves all ingredients");
            c.assertTrue(NativeInventories.at(w,b).isEmpty(),"No unissued bread");
          }
        }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-physical",tickLimit=400)
  public void bakerPhysicalProofFailuresAndThirdRecipientsNeverEscapeUnpaidBread(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(85000);var b=a.east(32);var third=b.east(32);
    w.getChunk(third);w.setBlockState(third,Blocks.BARREL.getDefaultState());
    for(String side:List.of("source","admission"))for(String stage:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
      stores(c,a,b);w.setBlockState(b.down(),Blocks.HOPPER.getDefaultState());
      var recipient=NativeInventories.at(w,third);recipient.clear();
      var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(b.down());hopper.clear();
      var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var j=journal();String id=j.issue();var normal=new NativeStoreCustody(w,id,j);
      NativeCustody.begin(id,recipe(c,a,b,id,j),j::put,normal);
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
          c.assertTrue(player.getInventory().isEmpty()&&recipient.isEmpty()&&hopper.isEmpty(),"Actual native collectors cannot acquire bread before checked proof");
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
      j=new CustodyJournal(j.path());finish(c,a,b,j,id,false);player.discard();
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-pickup",tickLimit=400)
  public void bakerPaidBreadPickedUpBeforeDoneNeverReplaysAfterIndependentSave(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(88000);var b=a.east(32);stores(c,a,b);
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);
    NativeCustody.begin(id,recipe(c,a,b,id,j),j::put,adapter);
    for(int n=0;n<4;n++)NativeCustody.recover(id,j.get(id),false,j::put,adapter);
    var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();player.getInventory().insertStack(NativeInventories.at(w,b).removeStack(0));
    var playerData=new NbtCompound();playerData.put("Inventory",player.getInventory().writeNbt(new NbtList()));
    var file=Files.createTempDirectory("baker-paid-player-").resolve("player.nbt");CustodyJournal.write(file,playerData);reload(c,a,b);
    var fresh=c.createMockCreativeServerPlayerInWorld();fresh.getInventory().clear();fresh.getInventory().readNbt(CustodyJournal.read(file).getList("Inventory",10));
    for(int n=0;n<7;n++){j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));}
    c.assertEquals(NativeInventories.count(fresh.getInventory(),Items.BREAD),1,"One paid collected bread survives independent player save");
    c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Consumed output never replays");
    c.assertEquals(NativeInventories.at(w,a).getStack(0).getCount(),9,"Only three wheat paid");
    new NativeStoreCustody(w,id,j).retire(j.get(id));fresh.discard();player.discard();c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-source-escape",tickLimit=400)
  public void bakerOldSourceFileAndIndependentRecipientsCannotDuplicateUnprovedRemainder(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(93000);var b=a.east(32);var third=a.east(64);
    w.getChunk(third);w.setBlockState(third,Blocks.BARREL.getDefaultState());
    for(String participant:List.of("source","remainder"))for(String stage:List.of("write","sync","directory-force","read","success"))for(boolean after:List.of(false,true)){
      stores(c,a,b);w.setBlockState(a.down(),Blocks.HOPPER.getDefaultState());
      var hopper=(net.minecraft.block.entity.HopperBlockEntity)w.getBlockEntity(a.down());hopper.clear();
      var recipient=NativeInventories.at(w,third);recipient.clear();
      var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
      var j=journal();String id=j.issue();var normal=new NativeStoreCustody(w,id,j);
      recipient.setStack(1,NativeInventories.at(w,a).removeStack(1));NativeStoreCustody.persist(w,third);
      var record=recipe(c,a,b,id,j); // prepare proved the ORIGINAL source file, before extraction.
      var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();
      NativeCustody.begin(id,record,j::put,normal);
      if(participant.equals("remainder"))NativeCustody.recover(id,j.get(id),false,j::put,normal);
      var originalDisk=io.readChunkData(new ChunkPos(a)).join().orElseThrow();
      c.assertTrue(NativeInventories.at(w,a).getStack(0).isEmpty(),"Whole native original, including remainder, is private escrow");
      var playerFile=Files.createTempDirectory("baker-source-player-").resolve("player.nbt");
      var fired=new AtomicBoolean();
      var fault=new NativeStoreCustody(w,id,j,(name,post)->{
        // Actual native player AND hopper reads/transfers of the SOURCE during every
        // physical proof boundary. Only the unrelated metadata keepsake remains public.
        player.getInventory().insertStack(NativeInventories.at(w,a).removeStack(0));
        net.minecraft.block.entity.HopperBlockEntity.extract(w,hopper);
        for(int n=0;n<hopper.size();n++){var item=hopper.removeStack(n);if(!item.isEmpty())recipient.setStack(n,item);}
        NativeStoreCustody.persist(w,third);
        var data=new NbtCompound();data.put("Inventory",player.getInventory().writeNbt(new NbtList()));CustodyJournal.write(playerFile,data);
        c.assertEquals(NativeInventories.count(player.getInventory(),Items.WHEAT)+NativeInventories.count(recipient,Items.WHEAT),0,"No unproved remainder escapes to independently saved recipients");
        if(name.equals(stage)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("source proof fault");
      });
      try{NativeCustody.recover(id,j.get(id),false,j::put,fault);}catch(java.io.IOException expected){}
      c.assertTrue(fired.get()!=stage.equals("success"),"Actual source/remainder IO outcome exercised");
      if(stage.equals("success")&&participant.equals("remainder")){
        // Once proved, ordinary collection is allowed. Persist that completed collection
        // independently and verify remainder receipts prevent every later replay.
        player.getInventory().insertStack(NativeInventories.at(w,a).removeStack(0));
        var data=new NbtCompound();data.put("Inventory",player.getInventory().writeNbt(new NbtList()));CustodyJournal.write(playerFile,data);
        NativeStoreCustody.persist(w,a);
      }
      io.completeAll(true).join();
      var sourceDisk=io.readChunkData(new ChunkPos(a)).join().orElseThrow();
      if(stage.equals("write")&&!after)c.assertTrue(sourceDisk.equals(originalDisk),"Before-write failure retains exact old source file; no forced after-state save");
      var targetDisk=io.readChunkData(new ChunkPos(b)).join().orElseThrow();var thirdDisk=io.readChunkData(new ChunkPos(third)).join().orElseThrow();
      // NO persist(source) after the fault: reconstruct the actual original or new native file.
      CustodyGameTests.reloadParticipant(w,a,sourceDisk);CustodyGameTests.reloadParticipant(w,b,targetDisk);CustodyGameTests.reloadParticipant(w,third,thirdDisk);
      var freshPlayer=c.createMockCreativeServerPlayerInWorld();freshPlayer.getInventory().clear();freshPlayer.getInventory().readNbt(CustodyJournal.read(playerFile).getList("Inventory",10));
      for(int n=0;n<10;n++){j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),false,j::put,new NativeStoreCustody(w,id,j));}
      int wheat=0,bread=0;for(var inv:List.of(NativeInventories.at(w,a),NativeInventories.at(w,b),NativeInventories.at(w,third),freshPlayer.getInventory())){
        wheat+=NativeInventories.count(inv,Items.WHEAT);bread+=NativeInventories.count(inv,Items.BREAD);
      }
      c.assertTrue(wheat==12&&bread==0||wheat==9&&bread==1,"Old source plus independently persisted recipients conserve exactly one unpaid/paid batch after repeated restart");
      // Hopper may collect unrelated metadata; the native named tool is retained exactly once.
      int tools=0;for(var inv:List.of(NativeInventories.at(w,a),NativeInventories.at(w,third)))for(int n=0;n<inv.size();n++)if(inv.getStack(n).isOf(Items.DIAMOND_PICKAXE)){
        tools++;c.assertEquals(inv.getStack(n).getDamage(),37,"Opaque unrelated native item is preserved");
      }
      c.assertEquals(tools,1,"No unrelated metadata item discarded");
      new NativeStoreCustody(w,id,j).retire(j.get(id));freshPlayer.discard();player.discard();
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-faction-union",tickLimit=400)
  public void bakerActiveServiceKeepsHostileHomeAndNativePackBeforeAmbientDuties(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(97000);var b=a.east(4);stores(c,a,b);
    var town=JsonParser.parseString("{\"id\":\"baker-faction-union\",\"faction\":\"pillager\",\"residents\":[],\"stores\":[]}").getAsJsonObject();
    // Keep this registered hostile fixture a complete saved town across native ticks.
    town.addProperty("name","Baker faction fixture");town.addProperty("x",a.getX());town.addProperty("y",a.getY());town.addProperty("z",a.getZ());town.addProperty("builder","");town.addProperty("last",w.getTime());town.addProperty("age",0L);town.addProperty("bank",0L);town.addProperty("paused",true);town.addProperty("blocked",true);town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.add("credit",new JsonObject());town.add("completed",new JsonArray());
    var staff=VillageEntities.WORKER.create(w);staff.role("baker");staff.membership(town);
    staff.work.putLong("store",a.asLong());w.spawnEntity(staff);
    var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());town.getAsJsonArray("residents").add(resident);town.getAsJsonArray("stores").add(b.asLong());
    var tool=new ItemStack(Items.DIAMOND_PICKAXE);tool.setDamage(17);tool.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Family pack"));staff.pack().setStack(4,tool.copy());
    var state=SettlementState.get(w);state.towns.add(town);
    JsonObject order=null;
    try {
      order=ServiceEngine.enqueue(w,town,staff,0,BakerRecipe.ID);
      c.assertTrue(staff.hostile(),"Actual native Baker keeps merged hostile faction membership");
      c.assertEquals(staff.settlement(),"baker-faction-union","Native home provenance remains attached to original settlement");
      c.assertTrue(WorkerEngine.pauseForServiceOrder(w,staff),"Real service-order duty boundary reserves hostile staff before ambient combat/transport");
      c.assertTrue(ItemStack.areEqual(tool,staff.pack().getStack(4)),"Reserved service does not rewrite merged private native pack metadata");
      c.assertEquals(NativeInventories.at(w,a).getStack(0).getCount(),12,"Duty boundary itself neither consumes supplies nor performs ambient work");
      ServiceOrders.cancel(order,next->ServiceEngine.save(w,next));
      c.assertTrue(!WorkerEngine.pauseForServiceOrder(w,staff),"Cancelled pre-debit order releases ordinary faction duties");
      ServiceCustody.reconcile(w);
    } finally {
      if(order!=null){String id=order.get("id").getAsString();state.serviceOrders.asList().removeIf(e->e.getAsJsonObject().get("id").getAsString().equals(id));}
      state.towns.asList().removeIf(raw->raw.getAsJsonObject().get("id").equals(town.get("id")));staff.discard();state.markDirty();
    }
    c.complete();
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-cancel-remainder",tickLimit=400)
  public void bakerCancellationAfterSavedRemainderPickupReturnsOnlyRetainedThree(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(97000);var b=a.east(32);stores(c,a,b);
    var j=journal();String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);
    NativeCustody.begin(id,recipe(c,a,b,id,j),j::put,adapter);
    NativeCustody.recover(id,j.get(id),false,j::put,adapter); // whole original owned
    NativeCustody.recover(id,j.get(id),false,j::put,adapter); // nine wheat public, checked receipt; stage commit still pending
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,a),Items.WHEAT),9,"Only proved unused remainder is public before cancellation");
    var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().clear();
    player.getInventory().insertStack(NativeInventories.at(w,a).removeStack(0));
    var data=new NbtCompound();data.put("Inventory",player.getInventory().writeNbt(new NbtList()));
    var file=Files.createTempDirectory("baker-cancel-recipient-").resolve("player.nbt");CustodyJournal.write(file,data);
    // Save successful collection independently; no fault after-state is manufactured here.
    var source=NativeStoreCustody.persist(w,a);var output=NativeStoreCustody.persist(w,b);
    CustodyGameTests.reloadParticipant(w,a,source);CustodyGameTests.reloadParticipant(w,b,output);
    var fresh=c.createMockCreativeServerPlayerInWorld();fresh.getInventory().clear();fresh.getInventory().readNbt(CustodyJournal.read(file).getList("Inventory",10));
    j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),true,j::put,new NativeStoreCustody(w,id,j));
    c.assertEquals(j.get(id).getString("recipeStage"),"remainder_done","Saved receipt proves already-collected nine before cancel decision");
    j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),true,j::put,new NativeStoreCustody(w,id,j));
    j=new CustodyJournal(j.path());NativeCustody.recover(id,j.get(id),true,j::put,new NativeStoreCustody(w,id,j));
    c.assertEquals(j.get(id).getString("phase"),"done","Cancellation finishes through checked native admission");
    c.assertEquals(NativeInventories.count(fresh.getInventory(),Items.WHEAT),9,"Independently saved recipient retains exactly the proved nine");
    c.assertEquals(NativeInventories.count(NativeInventories.at(w,a),Items.WHEAT),3,"Cancellation returns only remaining three, never another whole twelve");
    c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Cancelled recipe produces no bread");
    c.assertEquals(NativeInventories.at(w,a).getStack(1).getDamage(),37,"Cancellation retains opaque unrelated native metadata");
    new NativeStoreCustody(w,id,j).retire(j.get(id));fresh.discard();player.discard();c.complete();
  }

  private static JsonObject policyDiagnostic(TestContext c, net.minecraft.server.world.ServerWorld w,
      WorkerEntity staff, BlockPos source, BlockPos output, BlockPos station, JsonArray trace,
      Map<ChunkPos, Boolean> tickets, String phase) {
    var n = new JsonObject();n.addProperty("phase", phase);n.addProperty("tick", c.getTick());
    n.addProperty("uuid", staff.getUuidAsString());n.addProperty("alive", staff.isAlive());
    n.addProperty("lookupSameActor", w.getEntity(staff.getUuid()) == staff);
    n.addProperty("actorTicking", w.shouldTickEntity(staff.getBlockPos()));
    n.addProperty("actorPosition", staff.getPos().toString());n.addProperty("work", staff.work.toString());
    var chunks = new JsonArray();tickets.forEach((pos, prior) -> chunks.add(pos + " loaded="
        + w.isChunkLoaded(pos.getStartPos()) + " ticking=" + w.shouldTickEntity(pos.getStartPos())
        + " futureReady=" + w.getChunkManager().isTickingFutureReady(pos.toLong()) + " wasForced=" + prior
        + " forcedNow=" + w.getForcedChunks().contains(pos.toLong())));
    n.add("chunks", chunks);n.add("orderTrace", trace.deepCopy());
    var current = new JsonArray();for (var e : SettlementState.get(w).serviceOrders)
      if (e.isJsonObject() && e.getAsJsonObject().has("staff") && e.getAsJsonObject().get("staff").getAsString().equals(staff.getUuidAsString())) current.add(e.deepCopy());
    n.add("currentOrders", current);
    for (var at : List.of(source, output, station, source.west(), source.east(2)))
      n.addProperty(at.toShortString(), w.isChunkLoaded(at) ? "loaded=true block=" + w.getBlockState(at)
          + " below=" + w.getBlockState(at.down()) + " above=" + w.getBlockState(at.up()) : "loaded=false");
    var inventory=w.isChunkLoaded(source)?NativeInventories.at(w,source):null;
    n.addProperty("sourceInventory",inventory==null?"missing":FactionCustody.inventoryNbt(inventory,w.getRegistryManager()).toString());
    var delivered=w.isChunkLoaded(output)?NativeInventories.at(w,output):null;
    n.addProperty("outputInventory",delivered==null?"missing":FactionCustody.inventoryNbt(delivered,w.getRegistryManager()).toString());
    return n;
  }

  private static String policyFailureMessage(String phase, String staffId, Throwable failure) {
    // Fabric places the summary in a native writable-book page (1024 characters).
    // Full JSON and the original exception are retained separately before cleanup.
    String step=phase.substring(0,Math.min(phase.length(),128));
    String kind=failure.getClass().getSimpleName();kind=kind.substring(0,Math.min(kind.length(),80));
    return "Baker policy failed during "+step+" ("+kind+"); full diagnostics: baker-test-diagnostics/"+staffId+".json";
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-policy-report",tickLimit=20)
  public void bakerPolicyFailurePageRetainsNativeBookEncoding(TestContext c) {
    String id=UUID.randomUUID().toString();var failure=new AssertionError("Native fixture detail ".repeat(200));
    String prefix="bakergametests\nbakernativeenginecheckshousingstaffstationeditsandrecoverablecancellation\n-------------------\n";
    java.util.function.Function<String,ItemStack> report=page->{
      var book=new ItemStack(Items.WRITABLE_BOOK);
      book.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,
          new net.minecraft.component.type.WritableBookContentComponent(List.of(net.minecraft.text.RawFilteredPair.of(page))));
      return book;
    };
    boolean oversizedRejected=false;
    try{report.apply(prefix+failure.getMessage()).encode(c.getWorld().getRegistryManager());}
    catch(IllegalStateException expected){oversizedRejected=true;}
    c.assertTrue(oversizedRejected,"Regression exercises the actual native failure-page codec limit");
    String message=policyFailureMessage("native ticking readiness ".repeat(200),id,failure);
    c.assertTrue(message.contains("baker-test-diagnostics/"+id+".json"),"Failure summary preserves its full diagnostic identity");
    var book=report.apply(prefix+message);var saved=book.encode(c.getWorld().getRegistryManager());
    var restored=ItemStack.fromNbt(c.getWorld().getRegistryManager(),saved).orElseThrow();
    c.assertTrue(ItemStack.areEqual(book,restored),"Bounded failure report survives the actual native item codec");
    c.complete();
  }

  private static void retainPolicyDiagnostic(net.minecraft.server.world.ServerWorld w,
      WorkerEntity staff, JsonObject diagnostic, Throwable failure) {
    // Always print before cleanup; retain a small native-test receipt even if finally removes town/order.
    diagnostic.addProperty("failureType",failure.getClass().getName());
    diagnostic.addProperty("failureMessage",failure.getMessage());
    LivingVillages.LOGGER.error("Baker policy fixture BEFORE cleanup: {}", diagnostic, failure);
    try {
      var folder = w.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("baker-test-diagnostics");
      Files.createDirectories(folder);Files.writeString(folder.resolve(staff.getUuidAsString() + ".json"), diagnostic.toString());
    } catch (Exception diagnosticFailure) { failure.addSuppressed(diagnosticFailure); }
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="baker-policy",tickLimit=400)
  public void bakerNativeEngineChecksHousingStaffStationEditsAndRecoverableCancellation(TestContext c) throws Exception {
    var w=c.getWorld();var callback=new AtomicReference<Runnable>();
    // Pre-register once, before setup/spawn. Never add native tick callbacks from another callback.
    c.runAtEveryTick(()->{var step=callback.get();if(step!=null)step.run();});
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(90000);var b=a.east(4);var station=a.add(2,0,1);
    var tickets=new LinkedHashMap<ChunkPos,Boolean>();
    for(var center:List.of(new ChunkPos(a),new ChunkPos(b)))for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
      var pos=new ChunkPos(center.x+x,center.z+z);tickets.putIfAbsent(pos,w.getForcedChunks().contains(pos.toLong()));
    }
    var staff=VillageEntities.WORKER.create(w);staff.role("baker");staff.refreshPositionAndAngles(a.getX()+2.5,a.getY(),a.getZ()+.5,0,0);
    var town=JsonParser.parseString("{\"id\":\"baker-test\",\"residents\":[],\"completed\":[],\"stores\":[]}").getAsJsonObject();
    // This asynchronous policy test shares real settlement world ticks.
    town.addProperty("name","Baker policy fixture");town.addProperty("x",a.getX());town.addProperty("y",a.getY());town.addProperty("z",a.getZ());town.addProperty("builder","");town.addProperty("last",w.getTime());town.addProperty("age",0L);town.addProperty("bank",0L);town.addProperty("paused",true);town.addProperty("blocked",true);town.addProperty("workersPaused",false);town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.add("credit",new JsonObject());
    var state=SettlementState.get(w);var trace=new JsonArray();var phase=new AtomicReference<>("setup");
    var finished=new AtomicBoolean();var spawned=new AtomicBoolean();
    var acquired=new LinkedHashSet<ChunkPos>();
    Runnable cleanup=()->{
      if(!finished.compareAndSet(false,true))return;
      try{state.serviceOrders.asList().removeIf(e->e.getAsJsonObject().get("village").getAsString().equals("baker-test"));
      state.towns.asList().removeIf(raw->raw.getAsJsonObject().get("id").equals(town.get("id")));}
      finally{try{staff.discard();}finally{try{acquired.forEach(pos->w.setChunkForced(pos.x,pos.z,false));}finally{state.markDirty();}}}
    };
    try {
      // Let the native ticket/entity pipeline advance before synchronous block access.
      NativeTestChunkBootstrap.acquireRoots(w,tickets,acquired);
      NativeTestChunkBootstrap.settleSupport(c,tickets.keySet());
      staff.work.putLong("station",station.asLong());staff.work.putString("stationType","minecraft:composter");staff.work.putLong("store",a.asLong());
      var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","baker");resident.addProperty("slot","bakery--bakers_home:0");
      resident.addProperty("bed",a.add(-1,0,0).asLong());town.getAsJsonArray("residents").add(resident);town.getAsJsonArray("stores").add(b.asLong());
      var building=JsonParser.parseString("{\"file\":\"bakery--bakers_home\",\"x\":0,\"y\":0,\"z\":0,\"workplaces\":[{\"role\":\"baker\",\"slot\":0,\"stationType\":\"minecraft:composter\",\"station\":{\"x\":2,\"y\":0,\"z\":1},\"x\":2,\"y\":0,\"z\":0}]}").getAsJsonObject();
      var origin=a.add(-1,0,-2);building.addProperty("x",origin.getX());building.addProperty("y",origin.getY());building.addProperty("z",origin.getZ());building.addProperty("w",9);building.addProperty("h",2);building.addProperty("d",5);building.add("stocked",new JsonArray());
      var savedBed=new JsonObject();savedBed.addProperty("x",0);savedBed.addProperty("y",0);savedBed.addProperty("z",2);var beds=new JsonArray();beds.add(savedBed);building.add("beds",beds);
      var workplace=building.getAsJsonArray("workplaces").get(0).getAsJsonObject();workplace.addProperty("x",3);workplace.addProperty("z",2);workplace.getAsJsonObject("station").addProperty("x",3);workplace.getAsJsonObject("station").addProperty("z",3);
      town.getAsJsonArray("completed").add(building);
      Runnable createParticipants=()->{
        stores(c,a,b);
        for(int x=-1;x<=7;x++)for(int z=-2;z<=2;z++){
          w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());
          if(!a.add(x,0,z).equals(a)&&!a.add(x,0,z).equals(b))w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());
          w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());
        }
        w.setBlockState(station,Blocks.COMPOSTER.getDefaultState());
        w.setBlockState(a.add(-1,0,0),Blocks.RED_BED.getDefaultState());
        state.towns.add(town);
      };
      phase.set("native chunk ticking readiness");
      callback.set(()->{
        if(finished.get())return;
        try {
          c.assertTrue(c.getTick()<160,"Native Baker chunk/actor readiness timed out");
          if(!spawned.get()){
            if(tickets.keySet().stream().anyMatch(pos->!w.shouldTickEntity(pos.getStartPos())||!w.getChunkManager().isTickingFutureReady(pos.toLong())))return;
            createParticipants.run();phase.set("native actor registration");
            c.assertTrue(w.spawnEntity(staff),"Native spawn must accept Baker");spawned.set(true);return;
          }
          if(w.getEntity(staff.getUuid())!=staff)return;
          phase.set("tracked live service execution");
          c.assertTrue(staff.isAlive()&&w.getEntity(staff.getUuid())==staff&&w.shouldTickEntity(staff.getBlockPos()),"Same live UUID actor is ticking before policy steps");
          var order=new AtomicReference<>(ServiceEngine.enqueue(w,town,staff,0,BakerRecipe.ID));
          trace.add(order.get().deepCopy());
          for(int i=0;i<3;i++){
            phase.set("order step "+i);
            ServiceOrders.step(order.get(),()->ServiceEngine.ready(w,order.get()),o->ServiceEngine.prepare(w,o),o->{ServiceEngine.save(w,o);order.set(o);});
            trace.add(order.get().deepCopy());
            c.assertEquals(order.get().get("progress").getAsInt(),Math.min(i+1,2),"Real order progress: "+order.get());
            c.assertEquals(order.get().get("state").getAsString(),i<2?"working":"prepared","Real order state/reason: "+order.get());
          }
          phase.set("checked custody reconciliation");
          // Physical credit can precede checked completion; wait for this order before reusing staff.
          NativeFixtureSupport.state(w,order.get().get("id").getAsString(),"completed");
          c.assertEquals(NativeInventories.at(w,a).getStack(0).getCount(),9,"Real production engine pays exactly 3 wheat");
          c.assertTrue(NativeInventories.at(w,b).getStack(0).isOf(Items.BREAD),"Production output is bread, separate from trades");
          var second=ServiceEngine.enqueue(w,town,staff,0,BakerRecipe.ID);trace.add(second.deepCopy());
          phase.set("broken station guard");w.setBlockState(station,Blocks.AIR.getDefaultState());
          var waiting=ServiceOrders.step(second,()->ServiceEngine.ready(w,second),o->ServiceEngine.prepare(w,o),o->ServiceEngine.save(w,o));trace.add(waiting.deepCopy());
          c.assertEquals(waiting.get("state").getAsString(),"waiting","Broken bakery pauses safely");
          w.setBlockState(station,Blocks.COMPOSTER.getDefaultState());resident.remove("bed");
          phase.set("housing and role guards");
          try{BakerService.ready(w,second,true);throw new AssertionError("Unhoused Baker accepted");}catch(IllegalArgumentException expected){}
          resident.addProperty("bed",a.add(-1,0,0).asLong());staff.role("farmer");
          try{ServiceEngine.ready(w,second);throw new AssertionError("Wrong staff accepted");}catch(IllegalArgumentException expected){}
          staff.role("baker");
          // A real profession change intentionally discards the former workplace.
          // Returning to the same role does not silently resurrect that assignment.
          phase.set("re-employ Baker after profession guard");
          c.assertTrue(!staff.work.contains("station")&&!staff.work.contains("stationType"),
              "Profession round trip clears the old workstation");
          c.assertEquals(staff.work.getLong("store"),a.asLong(),"Profession round trip retains linked player storage");
          try{BakerService.ready(w,second,true);throw new AssertionError("Unassigned returning Baker accepted");}catch(IllegalArgumentException expected){}
          resident.remove("slot");
          SettlementRuntime.employ(w,town);
          c.assertEquals(staff.work.getLong("station"),station.asLong(),"Production employment restores the actual bakery station");
          c.assertEquals(staff.work.getString("stationType"),"minecraft:composter","Production employment restores equipment identity");
          c.assertEquals(resident.get("slot").getAsString(),"bakery--bakers_home:0","Production employment binds the resident workplace");
          BakerService.ready(w,second,true);
          NativeInventories.at(w,b).clear();
          phase.set("input interference guard");
          // These stores retain world-journal receipts even after their service order completes.
          var j=ServiceCustody.journal(w);String id=j.issue();var adapter=new NativeStoreCustody(w,id,j);var record=recipe(c,a,b,id,j);
          NativeInventories.at(w,a).setStack(0,new ItemStack(Items.CARROT,9));
          try{NativeCustody.begin(id,record,j::put,adapter);throw new AssertionError("Edited input accepted");}catch(IllegalArgumentException expected){}
          NativeCustody.recover(id,j.get(id),false,j::put,adapter);c.assertEquals(j.get(id).getString("phase"),"aborted","Interference never guesses another debit");adapter.retire(j.get(id));
          NativeInventories.at(w,a).setStack(0,new ItemStack(Items.WHEAT,12));NativeInventories.at(w,b).clear();
          phase.set("recoverable cancellation");String cancel=j.issue();var returning=new NativeStoreCustody(w,cancel,j);
          NativeCustody.begin(cancel,recipe(c,a,b,cancel,j),j::put,returning);reload(c,a,b);finish(c,a,b,j,cancel,true);
          c.assertEquals(NativeInventories.count(NativeInventories.at(w,a),Items.WHEAT),12,"Cancellation before remainder proof returns whole original twelve");
          c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Unproved cancellation creates no bread");
          trace.add(ServiceOrders.cancel(second,o->ServiceEngine.save(w,o)).deepCopy());
          for(String product:List.of("bread","cookies","pie","cake")) {
            String service="bakery_"+product;phase.set(service+" readiness");var original=batchBox(service);NativeInventories.at(w,a).setStack(0,original);NativeInventories.at(w,b).clear();
            var batch=new AtomicReference<>(ServiceEngine.enqueue(w,town,staff,0,service));trace.add(batch.get().deepCopy());
            var oven=station.south();w.setBlockState(oven,Blocks.AIR.getDefaultState());
            try{BakerService.ready(w,batch.get(),true);throw new AssertionError("Missing smoker accepted");}catch(IllegalArgumentException expected){}
            w.setBlockState(oven,Blocks.SMOKER.getDefaultState());
            for(int n=0;n<27;n++)NativeInventories.at(w,b).setStack(n,new ItemStack(Items.STONE,64));
            try{ServiceEngine.prepare(w,batch.get());throw new AssertionError("Full output accepted");}catch(IllegalArgumentException expected){}
            c.assertTrue(ItemStack.areEqual(original,NativeInventories.at(w,a).getStack(0)),"Full output does not consume any native ingredient");
            NativeInventories.at(w,b).clear();
            for(int n=0;n<3;n++) {
              phase.set(service+" order step "+n);
              ServiceOrders.step(batch.get(),()->ServiceEngine.ready(w,batch.get()),o->ServiceEngine.prepare(w,o),o->{ServiceEngine.save(w,o);batch.set(o);});
              trace.add(batch.get().deepCopy());
              c.assertEquals(batch.get().get("progress").getAsInt(),Math.min(n+1,2),"Fueled batch advances actual production: "+batch.get());
              c.assertEquals(batch.get().get("state").getAsString(),n<2?"working":"prepared","Fueled batch readiness/state: "+batch.get());
            }
            phase.set(service+" checked package delivery");
            for(int n=0;n<12;n++)ServiceCustody.reconcile(w);
            var completed=ServiceEngine.orders(w,town).stream()
                .filter(o->o.get("id").equals(batch.get().get("id"))).findFirst().orElseThrow();
            trace.add(completed.deepCopy());
            c.assertEquals(completed.get("state").getAsString(),"completed","This exact batch has a checked receipt: "+completed);
            c.assertTrue(NativeInventories.at(w,a).getStack(0).isEmpty(),"Whole real supplied package delivered");
            var delivered=NativeInventories.at(w,b).getStack(0);
            c.assertTrue(delivered.isOf(Items.RED_SHULKER_BOX),"Same native packaging kind delivered");
            c.assertEquals(delivered.getName().getString(),"Bakery keepsake box","Outer native metadata preserved");
            var contents=delivered.get(net.minecraft.component.DataComponentTypes.CONTAINER);
            var food=switch(product){case "bread"->Items.BREAD;case "cookies"->Items.COOKIE;case "pie"->Items.PUMPKIN_PIE;default->Items.CAKE;};
            c.assertEquals(contents.stream().filter(i->i.isOf(food)).mapToInt(ItemStack::getCount).sum(),product.equals("cookies")?8:1,"Actual supported food batch");
            c.assertEquals(contents.stream().filter(i->i.isOf(Items.BUCKET)).mapToInt(ItemStack::getCount).sum(),product.equals("cake")?3:0,"Exactly once actual returned buckets");
            var player=c.createMockCreativeServerPlayerInWorld();player.getInventory().setStack(0,NativeInventories.at(w,b).removeStack(0));
            for(int n=0;n<6;n++)ServiceCustody.reconcile(w);
            c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Collected paid food and buckets never replay");player.discard();
          }
          phase.set("dead/unloaded staff guard");staff.discard();
          try{ServiceEngine.ready(w,second);throw new AssertionError("Unloaded/dead Baker accepted");}catch(IllegalArgumentException expected){}
          cleanup.run();c.complete();
        }catch(Throwable failure){
          retainPolicyDiagnostic(w,staff,policyDiagnostic(c,w,staff,a,b,station,trace,tickets,phase.get()),failure);
          try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){failure.addSuppressed(cleanupFailure);}throw new AssertionError(policyFailureMessage(phase.get(),staff.getUuidAsString(),failure),failure);
        }
      });
    }catch(RuntimeException|Error setupFailure){
      retainPolicyDiagnostic(w,staff,policyDiagnostic(c,w,staff,a,b,station,trace,tickets,phase.get()),setupFailure);try{cleanup.run();}catch(RuntimeException|Error cleanupFailure){setupFailure.addSuppressed(cleanupFailure);}throw new AssertionError(policyFailureMessage(phase.get(),staff.getUuidAsString(),setupFailure),setupFailure);
    }
  }

  private static ItemStack batchBox(String recipe) {
    var items=new ArrayList<ItemStack>();
    switch(recipe){
      case "bakery_bread" -> items.add(new ItemStack(Items.WHEAT,3));
      case "bakery_cookies" -> {items.add(new ItemStack(Items.WHEAT,2));items.add(new ItemStack(Items.COCOA_BEANS));}
      case "bakery_pie" -> {items.add(new ItemStack(Items.PUMPKIN));items.add(new ItemStack(Items.SUGAR));items.add(new ItemStack(Items.EGG));}
      default -> {items.add(new ItemStack(Items.WHEAT,3));items.add(new ItemStack(Items.SUGAR,2));items.add(new ItemStack(Items.EGG));for(int n=0;n<3;n++)items.add(new ItemStack(Items.MILK_BUCKET));}
    }
    items.add(new ItemStack(Items.COAL));var tool=new ItemStack(Items.DIAMOND_PICKAXE);tool.setDamage(37);items.add(tool);
    var box=new ItemStack(Items.RED_SHULKER_BOX);box.set(net.minecraft.component.DataComponentTypes.CONTAINER,net.minecraft.component.type.ContainerComponent.fromStacks(items));
    box.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Bakery keepsake box"));return box;
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="bakery-physical",tickLimit=400)
  public void bakeryCakeNativePackageCheckedProofReloadAndCancellationNeverDuplicateContainers(TestContext c) throws Exception {
    var w=c.getWorld();var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(95000);var b=a.east(32);
    for(boolean cancel:List.of(false,true))for(String side:List.of("source","admission"))
      for(String boundary:List.of("write","sync","directory-force","read"))for(boolean after:List.of(false,true)){
        stores(c,a,b);var original=batchBox("bakery_cake");NativeInventories.at(w,a).setStack(0,original);
        var j=journal();String id=j.issue();var normal=new NativeStoreCustody(w,id,j);
        var record=BakerRecipe.prepareBatch(w,normal.prepare(a,0,b,0),"bakery_cake");
        c.assertTrue(BakeryBatchRecipe.bake((NbtCompound)original.encode(w.getRegistryManager()),"bakery_cake").equals(record.getCompound("creditPayload")),"Exact native container codec matches checked transform");
        NativeStoreCustody.persist(w,a);NativeStoreCustody.persist(w,b);
        NativeCustody.begin(id,record,j::put,normal);
        if(side.equals("admission"))for(int n=0;n<2;n++)NativeCustody.recover(id,j.get(id),cancel,j::put,normal);
        var fired=new AtomicBoolean();var fault=new NativeStoreCustody(w,id,j,(name,post)->{
          if(name.equals(boundary)&&post==after&&fired.compareAndSet(false,true))throw new java.io.IOException("bakery native IO fault");
        });
        try{NativeCustody.recover(id,j.get(id),cancel,j::put,fault);}catch(java.io.IOException expected){}
        c.assertTrue(fired.get(),"Every declared packaged cake native boundary injected");
        // Reopen ACTUAL independent native files; never save the failed live after-state.
        var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
        CustodyGameTests.reloadParticipant(w,a,io.readChunkData(new ChunkPos(a)).join().orElseThrow());
        CustodyGameTests.reloadParticipant(w,b,io.readChunkData(new ChunkPos(b)).join().orElseThrow());
        j=new CustodyJournal(j.path());
        for(int n=0;n<8;n++)NativeCustody.recover(id,j.get(id),cancel,j::put,new NativeStoreCustody(w,id,j));
        int cake=0,bucket=0,milk=0;
        for(var inv:List.of(NativeInventories.at(w,a),NativeInventories.at(w,b)))for(int n=0;n<inv.size();n++){
          var box=inv.getStack(n);var contents=box.get(net.minecraft.component.DataComponentTypes.CONTAINER);if(contents==null)continue;
          cake+=contents.stream().filter(i->i.isOf(Items.CAKE)).mapToInt(ItemStack::getCount).sum();
          bucket+=contents.stream().filter(i->i.isOf(Items.BUCKET)).mapToInt(ItemStack::getCount).sum();
          milk+=contents.stream().filter(i->i.isOf(Items.MILK_BUCKET)).mapToInt(ItemStack::getCount).sum();
        }
        c.assertTrue((cake==0&&bucket==0&&milk==3)||(!cancel&&cake==1&&bucket==3&&milk==0),"One complete unpaid original or one complete paid cake and three returned buckets");
        new NativeStoreCustody(w,id,j).retire(j.get(id));
      }
    c.complete();
  }
}
