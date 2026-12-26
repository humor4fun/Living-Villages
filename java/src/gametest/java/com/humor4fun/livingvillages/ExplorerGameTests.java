package com.humor4fun.livingvillages;
import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Native entities/inventories; no source-only marker is accepted as a result. */
public class ExplorerGameTests implements FabricGameTest {
  static final class Fixture implements AutoCloseable {
    boolean closed,configured;
    int groundedDepartureTick=-1;
    final TestContext c;final net.minecraft.server.world.ServerWorld w;final BlockPos p,archive;final JsonObject town;final WorkerEntity staff;
    Fixture(TestContext context){this(context,true);}
    // Only synchronous custody/content scenarios use synthetic initial ground. Movement cases
    // must observe normal entity ticks before configuring the original departure point.
    Fixture(TestContext context,boolean synchronous){c=context;w=c.getWorld();p=c.getAbsolutePos(new BlockPos(4,3,4));archive=p.west(2);RouteGameTests.ground(c,p,4);
      town=new JsonObject();town.addProperty("id",UUID.randomUUID().toString());town.addProperty("name","Explorer fixture");town.addProperty("x",p.getX());town.addProperty("y",p.getY());town.addProperty("z",p.getZ());town.addProperty("builder","");town.addProperty("bank",0L);town.addProperty("age",0L);town.addProperty("last",w.getTime());town.addProperty("project",NativeCatalog.find("cottage",null).get("file").getAsString());town.addProperty("paused",true);town.addProperty("blocked",true);town.addProperty("workersPaused",false);town.add("completed",new JsonArray());town.add("residents",new JsonArray());town.add("credit",new JsonObject());SettlementState.get(w).towns.add(town);
      staff=VillageEntities.WORKER.create(w);staff.role("explorer");staff.membership(town);staff.setPersistent();staff.refreshPositionAndAngles(p.getX()+.5,p.getY(),p.getZ()+.5,0,0);if(synchronous)staff.setOnGround(true);w.spawnEntity(staff);
      var bed=p.south(3);w.setBlockState(bed,Blocks.WHITE_BED.getDefaultState(),Block.FORCE_STATE);var resident=new JsonObject();resident.addProperty("uuid",staff.getUuidAsString());resident.addProperty("role","explorer");resident.addProperty("bed",bed.asLong());town.getAsJsonArray("residents").add(resident);
      w.setBlockState(archive,Blocks.BARREL.getDefaultState(),Block.FORCE_STATE);staff.work.putLong("store",archive.asLong());int slot=0;for(var e:Map.of("iron_shovel",1,"compass",1,"writable_book",1,"bread",9,"torch",5,"paper",1,"ink_sac",1).entrySet())staff.pack().setStack(slot++,new ItemStack(WorkerRoutes.item(e.getKey()),e.getValue()));
      if(synchronous)try{configureDeparture();}catch(RuntimeException|Error failure){close();throw failure;}
    }
    void configureDeparture(){configureDeparture(64);}
    void configureDeparture(int budget){
      ExplorerExpeditions.configure(w,town,staff,"all",1,budget);configured=true;
      c.assertTrue(BlockPos.fromLong(trail().getAsJsonArray("points").get(0).getAsLong()).equals(p),"Configured departure retains the original fixture cell, never a displaced actor's new cell");
    }
    String departureState(){
      var feet=ExplorerMovement.feet(staff);boolean loaded=w.isChunkLoaded(p)&&w.isChunkLoaded(p.up())&&w.isChunkLoaded(p.down());
      return "expected="+p.toShortString()+" feet="+feet.toShortString()+" position="+staff.getPos()+" onGround="+staff.isOnGround()+" loaded="+loaded+" support="+(loaded?w.getBlockState(p.down()).toString():"unknown")+" clearance="+(loaded?w.getBlockState(p).toString():"unknown")+" head="+(loaded?w.getBlockState(p.up()).toString():"unknown")+" protected="+(loaded?WorkerEngine.blocked(w,p,staff):"unknown")+" ownJob="+town.has("job")+" safe="+ExplorerExpeditions.safe(w,p,staff);
    }
    boolean departureReady(int tick){return departureReady(tick,64);}
    boolean departureReady(int tick,int budget){
      c.assertTrue(!town.has("job"),"Explorer-only fixture cannot start an unrelated construction job");
      if(configured)return true;
      // Keep the real arrival/support contract. Two observations on distinct native ticks
      // avoid treating a constructor-forced flag, a falling actor or a nearby cell as settled.
      if(ExplorerExpeditions.arrived(staff,p)){
        if(groundedDepartureTick>=0&&tick>groundedDepartureTick){configureDeparture(budget);return true;}
        groundedDepartureTick=tick;
      }else groundedDepartureTick=-1;
      c.assertTrue(tick<40,"Native departure did not naturally settle: "+departureState());return false;
    }
    JsonObject trail(){for(var raw:WorkerRoutes.rows(w,"trails")){var t=raw.getAsJsonObject();if(t.get("from").equals(town.get("id")))return t;}throw new AssertionError("Missing expedition");}
    public void close(){if(closed)return;closed=true;ExplorerMovement.stop(staff);staff.discard();SettlementState.get(w).towns.remove(town);for(String key:List.of("trails","sites","roads","teams"))WorkerRoutes.rows(w,key).asList().removeIf(e->e.getAsJsonObject().get("from").equals(town.get("id")));WorkerRoutes.save(w);}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-scheduler",tickLimit=240)
  public void nativeWorldSchedulerKeepsSurveyKitOutOfAmbientLogistics(TestContext c){
    var f=new Fixture(c,false);var stocked=new boolean[]{false};var player=c.createMockCreativeServerPlayerInWorld();
    player.refreshPositionAndAngles(f.p.getX()+.5,f.p.getY(),f.p.getZ()+2.5,0,0);
    for(int tick=1;tick<=220;tick++){final int now=tick;c.runAtTick(tick,()->{
      if(f.closed)return;
      try{
        if(!f.departureReady(now,256))return;
        if(!stocked[0]){
          // A larger explicit order exceeds the idle keep budget: a keep-map change alone
          // cannot satisfy this regression. Only production route priority owns these items.
          for(int slot=0;slot<f.staff.pack().size();slot++){var stack=f.staff.pack().getStack(slot);if(stack.isOf(Items.BREAD))stack.setCount(33);if(stack.isOf(Items.TORCH))stack.setCount(17);}
          stocked[0]=true;
        }
        c.assertTrue(NativeInventories.count(f.staff.pack(),Items.BREAD)==33&&NativeInventories.count(f.staff.pack(),Items.TORCH)==17,"Explicit 256-step travel supplies remain with the owned expedition before sampling");
        c.assertTrue(NativeInventories.count(f.staff.pack(),Items.COMPASS)==1,"Actual world scheduler must retain the active survey compass");
        c.assertTrue(NativeInventories.at(f.w,f.archive).isEmpty(),"Ambient logistics must not deliver survey supplies or the original book early");
        var ids=ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id"));
        if(ids.size()==1){
          var book=f.staff.pack().getStack(ids.get(0));var report=ExplorerReport.decode(ExplorerReport.itemPayload(book));
          c.assertTrue(report.get("phase").getAsString().equals("outbound")&&NativeInventories.count(f.staff.pack(),Items.PAPER)==0&&NativeInventories.count(f.staff.pack(),Items.INK_SAC)==0,"The real END_WORLD_TICK route action, never a direct test step, claimed the original and paid writing once");
          f.close();player.discard();c.complete();
        }else if(now>=219){f.close();player.discard();c.assertTrue(false,"Real nearby-player world scheduler did not visit the owned Explorer");}
      }catch(RuntimeException|Error failure){f.close();player.discard();throw failure;}
    });}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-report")
  public void archivedReportIsNotCollectedAsAFreshWritingSupply(TestContext c){try(var f=new Fixture(c)){
    for(int y=-1;y<=3;y++)f.w.setBlockState(f.p.east().up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
    for(int n=0;n<12&&!WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered");n++)ExplorerExpeditions.step(f.w,f.town,f.staff);
    c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered"),"Blocked outbound route physically returns and delivers the original");
    var id=WorkerRoutes.text(f.trail(),"id");var archive=NativeInventories.at(f.w,f.archive);int slot=ExplorerExpeditions.books(archive,id).get(0);var original=archive.getStack(slot).copy();
    c.assertTrue(NativeInventories.ordinary(original)&&!ExplorerReport.unassigned(original),"Plain-name native report is ordinary inventory but never an unassigned writing supply");
    c.assertTrue(!WorkerEngine.logistics(f.w,f.town,f.staff)&&ItemStack.areEqual(original,archive.getStack(slot))&&ExplorerExpeditions.books(f.staff.pack(),id).isEmpty(),"Idle replenishment leaves the exact delivered report in its archive");
    var fresh=new ItemStack(Items.WRITABLE_BOOK);fresh.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,new net.minecraft.component.type.WritableBookContentComponent(List.of(net.minecraft.text.RawFilteredPair.of("Notes for the next expedition"))));
    int next=(slot+1)%archive.size();c.assertTrue(archive.getStack(next).isEmpty(),"Owned archive has a free positive-control slot");archive.setStack(next,fresh.copy());
    c.assertTrue(WorkerEngine.logistics(f.w,f.town,f.staff)&&archive.getStack(next).isEmpty()&&ItemStack.areEqual(original,archive.getStack(slot)),"Native restocking can still collect an unassigned book without collecting the report");
    boolean exact=false;for(int n=0;n<f.staff.pack().size();n++)if(ItemStack.areEqual(fresh,f.staff.pack().getStack(n)))exact=true;c.assertTrue(exact,"Fresh native book retains its prewritten player pages");c.complete();
  }}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-motion",tickLimit=340)
  public void nativeDeliveryRecentersRealMovementBeforePublishingOriginal(TestContext c){
    var f=new Fixture(c,false);f.town.addProperty("workersPaused",true);
    for(int y=-1;y<=3;y++)f.w.setBlockState(f.p.east().up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
    boolean[] staged={false},drifted={false};
    for(int tick=1;tick<=320;tick++){final int now=tick;c.runAtTick(tick,()->{if(f.closed)return;try{
      if(!f.departureReady(now))return;
      if(!staged[0]){
        for(int n=0;n<8&&!WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivery");n++)ExplorerExpeditions.step(f.w,f.town,f.staff);
        c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivery"),"Original is returned but not yet delivered");staged[0]=true;
      }
      if(!drifted[0]){
        if(f.staff.isOnGround()&&ExplorerMovement.feet(f.staff).equals(f.p)&&Math.hypot(f.staff.getX()-f.p.getX()-.5,f.staff.getZ()-f.p.getZ()-.5)>.3){
          c.assertTrue(!ExplorerExpeditions.arrived(f.staff,f.p),"Real native movement left strict arrival without relocation or a forced ground flag");
          f.staff.getNavigation().stop();f.staff.getMoveControl().moveTo(f.staff.getX(),f.staff.getY(),f.staff.getZ(),0);f.town.addProperty("workersPaused",false);drifted[0]=true;
          ExplorerExpeditions.step(f.w,f.town,f.staff);c.assertTrue(NativeInventories.at(f.w,f.archive).isEmpty()&&ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id")).size()==1,"Unsettled delivery keeps the original in its native pack");
        }else f.staff.getMoveControl().moveTo(f.p.getX()+.5,ExplorerMovement.standingY(f.w,f.p),f.p.getZ()+.95,.65); // Clear axis: the east wall blocks outward surveying, not this deliberate native drift.
      }else{
        if(!WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered"))ExplorerExpeditions.step(f.w,f.town,f.staff);
        if(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered")){
          c.assertTrue(ExplorerExpeditions.arrived(f.staff,f.p)&&f.trail().getAsJsonArray("points").size()==1,"Only fresh grounded centered arrival delivers; no drift is certified as walked evidence");
          c.assertTrue(ExplorerExpeditions.books(NativeInventories.at(f.w,f.archive),WorkerRoutes.text(f.trail(),"id")).size()==1&&ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id")).isEmpty(),"One original delivered after real recentering");f.close();c.complete();
        }
      }
      if(!f.closed&&now>=319){String state=f.departureState();f.close();c.assertTrue(false,"Native delivery did not settle within bounds: "+state);}
    }catch(RuntimeException|Error failure){String state=f.departureState();f.close();throw new IllegalArgumentException(failure.getMessage()+"; "+state,failure);}});}
  }

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void exposedRaysStopAtNativeWallsAndNeverLoadRemoteChunks(TestContext c){var w=c.getWorld();var p=c.getAbsolutePos(new BlockPos(3,3,3));RouteGameTests.ground(c,p,3);w.setBlockState(p.east(),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);w.setBlockState(p.east(2),Blocks.DIAMOND_ORE.getDefaultState(),Block.FORCE_STATE);w.setBlockState(p.down(),Blocks.IRON_ORE.getDefaultState(),Block.FORCE_STATE);var rows=ExplorerExpeditions.observe(w,p,"all");c.assertTrue(rows.size()==1&&rows.get(0).getAsJsonObject().get("type").getAsString().equals("minecraft:iron_ore"),"Wall hides diamond; only exposed native iron is reported");var remote=new BlockPos(29000000,p.getY(),29000000);c.assertTrue(!w.isChunkLoaded(remote),"Remote fixture must be unloaded");c.assertTrue(ExplorerExpeditions.observe(w,remote,"all").isEmpty()&&!w.isChunkLoaded(remote),"Observation never requests a remote chunk");c.complete();}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void plannedNativeStepIsNotWalkedAndReloadRetainsEvidence(TestContext c){try(var f=new Fixture(c)){ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);var t=f.trail();c.assertTrue(t.getAsJsonObject("survey").has("pending"),"A step is planned");var at=f.staff.getPos();ExplorerExpeditions.step(f.w,f.town,f.staff);c.assertTrue(t.getAsJsonArray("points").size()==1&&f.staff.getPos().equals(at),"Requesting native navigation never teleports or appends a walked point");var copy=RoutePersistence.capture(SettlementState.get(f.w));RoutePersistence.restore(SettlementState.get(f.w),copy);c.assertTrue(f.trail().getAsJsonArray("points").size()==1,"Reload preserves unwalked pending step");c.complete();}}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer",tickLimit=240)
  public void nativeNavigationWalksBlockedExpeditionBackAndDeliversOriginalBook(TestContext c){var f=new Fixture(c,false);for(int y=-1;y<=2;y++)f.w.setBlockState(f.p.east(2).up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);f.w.setBlockState(f.p.down(),Blocks.IRON_ORE.getDefaultState(),Block.FORCE_STATE);
    for(int tick=1;tick<=220;tick+=4){final int now=tick;c.runAtTick(tick,()->{if(f.closed)return;if(!f.staff.isAlive()){f.close();c.assertTrue(false,"Owned native Explorer died before completion");return;}try{if(!f.departureReady(now))return;var t=f.trail();if(!t.getAsJsonObject("survey").get("stage").getAsString().equals("delivered"))ExplorerExpeditions.step(f.w,f.town,f.staff);if(t.getAsJsonObject("survey").get("stage").getAsString().equals("delivered")){c.assertTrue(t.getAsJsonArray("points").size()==2,"Exactly one real outward step");c.assertTrue(ExplorerExpeditions.arrived(f.staff,f.p),"Explorer physically retraced its native path");c.assertTrue(ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(t,"id")).isEmpty()&&ExplorerExpeditions.books(NativeInventories.at(f.w,f.archive),WorkerRoutes.text(t,"id")).size()==1,"One original book delivered");c.assertTrue(!ExplorerEvidence.reports(WorkerRoutes.rows(f.w,"trails"),true).isEmpty(),"Delivered evidence retained");f.close();c.complete();}else if(now>=217){f.close();c.assertTrue(false,"Native walking expedition did not finish within bounded tick budget");}}catch(RuntimeException|Error failure){String state=f.departureState();f.close();throw new IllegalArgumentException(failure.getMessage()+"; "+state,failure);}});}
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void fullNativeArchiveAndChangedReturnPreserveOriginalReportMetadata(TestContext c){try(var f=new Fixture(c)){
    ExplorerExpeditions.step(f.w,f.town,f.staff);var t=f.trail();int slot=ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(t,"id")).get(0);var book=f.staff.pack().getStack(slot);book.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Original survey notebook"));var original=book.copy();
    var s=t.getAsJsonObject("survey");s.addProperty("stage","delivery");var archive=NativeInventories.at(f.w,f.archive);for(int n=0;n<archive.size();n++)archive.setStack(n,new ItemStack(Items.COBBLESTONE,64));
    boolean refused=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){refused=true;}c.assertTrue(refused&&ItemStack.areItemsAndComponentsEqual(original,f.staff.pack().getStack(slot)),"Full archive leaves the complete native book unchanged");
    s=t.getAsJsonObject("survey");s.addProperty("stage","returning");f.w.setBlockState(f.p,Blocks.CHEST.getDefaultState(),Block.FORCE_STATE);refused=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){refused=true;}var retained=f.staff.pack().getStack(slot);var comparison=retained.copy();comparison.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,original.get(net.minecraft.component.DataComponentTypes.CUSTOM_DATA));comparison.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,original.get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT));c.assertTrue(refused&&!t.getAsJsonObject("survey").getAsJsonArray("segments").isEmpty()&&ItemStack.areItemsAndComponentsEqual(original,comparison),"Changed return clearance preserves every non-report native component");c.assertTrue(!ExplorerReport.decode(ExplorerReport.itemPayload(retained)).getAsJsonArray("segments").isEmpty(),"The original book itself retains blocked return evidence");c.complete();
  }}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void nativeMappingCommitInterruptionRecoversSurveyStateWithoutRepeatedCharge(TestContext c){try(var f=new Fixture(c)){
    var original=RoutePersistence.physical;RoutePersistence.physical=new RoutePersistence.Physical(){public boolean committed(net.minecraft.server.world.ServerWorld w,String token){return original.committed(w,token);}public boolean aborted(net.minecraft.server.world.ServerWorld w,String token){return original.aborted(w,token);}public void commit(net.minecraft.server.world.ServerWorld w,String token,java.util.List<RouteInventoryPlan.Change> changes){original.commit(w,token,changes);throw new IllegalArgumentException("Injected after native expedition commit");}};
    try{try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){c.assertTrue(expected.getMessage().contains("Injected"),"Expected deliberate native interruption");}}finally{RoutePersistence.physical=original;}
    var id=WorkerRoutes.text(f.trail(),"id");try{RoutePersistence.before(f.w,id);c.assertTrue(false,"Recovery must request cursor reinspection");}catch(IllegalArgumentException notice){c.assertTrue(notice.getMessage().startsWith("Prior route action recovered"),"Expected checked recovery cursor notification");}RoutePersistence.before(f.w,id);var t=f.trail();c.assertTrue(WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("outbound"),"Committed native mapping receipt recovers its exact survey projection");c.assertTrue(NativeInventories.count(f.staff.pack(),Items.PAPER)==0&&NativeInventories.count(f.staff.pack(),Items.INK_SAC)==0,"Mapping materials debited exactly once");c.assertTrue(ExplorerExpeditions.books(f.staff.pack(),id).size()==1,"Original native book remains in custody");var report=ExplorerReport.decode(ExplorerReport.itemPayload(f.staff.pack().getStack(ExplorerExpeditions.books(f.staff.pack(),id).get(0))));c.assertTrue(report.get("phase").getAsString().equals("outbound"),"Native cost recovery includes the original book content projection");c.complete();
  }}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void physicalReportSurvivesNativeItemReloadTransferAndWorkerLedgerRemoval(TestContext c){try(var f=new Fixture(c)){
    int slot=-1;for(int n=0;n<f.staff.pack().size();n++)if(f.staff.pack().getStack(n).isOf(Items.WRITABLE_BOOK)){slot=n;break;}
    var original=f.staff.pack().getStack(slot);var diary=new net.minecraft.component.type.WritableBookContentComponent(List.of(net.minecraft.text.RawFilteredPair.of("Original diary pages")));original.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,diary);original.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Original named journal"));
    f.w.setBlockState(f.p.down(),Blocks.IRON_ORE.getDefaultState(),Block.FORCE_STATE);ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);
    var t=f.trail();slot=ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(t,"id")).get(0);var book=f.staff.pack().removeStack(slot);String raw=ExplorerReport.itemPayload(book);c.assertTrue(String.join("\n",ExplorerReport.pages(raw)).contains("iron_ore"),"Actual exposed native observation is carried by the book");c.assertTrue(String.join("",book.get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT).stream(false).toList()).contains("iron_ore"),"Vanilla readable native pages carry actual findings");c.assertTrue(ExplorerReport.points(ExplorerReport.decode(raw)).size()==1,"Pending native navigation is excluded from walked evidence");
    var encoded=book.encode(f.w.getRegistryManager());var restored=ItemStack.fromNbt(f.w.getRegistryManager(),encoded).orElseThrow();c.assertTrue(ItemStack.areEqual(book,restored),"Native item codec retains the complete report and non-report components");
    var destination=f.p.north(3);f.w.setBlockState(destination,Blocks.BARREL.getDefaultState(),Block.FORCE_STATE);var store=NativeInventories.at(f.w,destination);store.setStack(0,restored);f.staff.discard();WorkerRoutes.rows(f.w,"trails").asList().removeIf(e->e.getAsJsonObject().get("from").equals(f.town.get("id")));f.town.getAsJsonArray("residents").asList().clear();
    var transferred=store.removeStack(0);var other=NativeInventories.at(f.w,f.archive);other.setStack(0,transferred);c.assertTrue(ExplorerReport.itemPayload(other.getStack(0)).equals(raw),"Unrelated native store/player-held reader needs no worker or ledger lookup");c.assertTrue(other.getStack(0).get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT).pages().get(0).equals(diary.pages().get(0)),"Original pages remain intact");c.complete();
  }}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void invalidPhysicalReportRefusesNativeWritingCostsBeforeAnyDebit(TestContext c){try(var f=new Fixture(c)){
    var s=f.trail().getAsJsonObject("survey");for(int i=0;i<65;i++){var row=new JsonObject();row.addProperty("key","overflow"+i);row.addProperty("type","minecraft:iron_ore");row.addProperty("at",f.p.down().asLong());row.addProperty("kind","deposits");var samples=new JsonArray();samples.add(0);row.add("samples",samples);s.getAsJsonArray("observations").add(row);}
    var before=RouteInventoryPlan.snapshot(f.w,f.staff.pack());boolean refused=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){refused=true;}
    c.assertTrue(refused&&before.equals(RouteInventoryPlan.snapshot(f.w,f.staff.pack())),"Invalid/over-budget content cannot spend paper/ink, replace book or alter native pack metadata");c.complete();
  }}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer")
  public void fullPrewrittenNativeReportRefusesBeforeIdentitySupplyOrCustodyMutation(TestContext c){try(var f=new Fixture(c)){
    for(int slot=0;slot<f.staff.pack().size();slot++){var book=f.staff.pack().getStack(slot);if(book.isOf(Items.WRITABLE_BOOK)){var original=new net.minecraft.component.type.WritableBookContentComponent(java.util.Collections.nCopies(50,net.minecraft.text.RawFilteredPair.of("Original player text")));book.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,original);}}
    var before=RouteInventoryPlan.snapshot(f.w,f.staff.pack());boolean refused=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){refused=true;}c.assertTrue(refused&&before.equals(RouteInventoryPlan.snapshot(f.w,f.staff.pack())),"Page capacity refusal preserves every original native component and all supplies before custody");c.complete();
  }}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-motion",tickLimit=200)
  public void adjacentFeetCounterexampleWaitsForRealNativeFinalApproach(TestContext c){
    var f=new Fixture(c,false);var target=f.p.east();boolean[] planned={false},counterexample={false};
    for(int tick=1;tick<=180;tick++){final int now=tick;c.runAtTick(tick,()->{if(f.closed)return;if(!f.staff.isAlive()){f.close();c.assertTrue(false,"Owned native Explorer died before completion");return;}try{
      if(!f.departureReady(now))return;
      if(!planned[0]){ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);ExplorerExpeditions.step(f.w,f.town,f.staff);planned[0]=true;}
      // Reach the adjacent-foot-cell counterexample through real movement, never a test
      // relocation or ground flag setter. The exact x=.9 boundary is also covered by Node.
      if(!counterexample[0]&&ExplorerMovement.occupies(f.staff,f.p)&&f.staff.squaredDistanceTo(Vec3d.ofBottomCenter(target))<.49){
        c.assertTrue(!ExplorerExpeditions.arrived(f.staff,target),"Old distance accepts nearby target, but authoritative feet still occupy previous cell");ExplorerExpeditions.step(f.w,f.town,f.staff);c.assertTrue(f.trail().getAsJsonArray("points").size()==1,"Navigation request cannot certify an unwalked adjacent cell");
        f.staff.getNavigation().stop(); // exercise native node completion outside the target cell
        counterexample[0]=true;
      }else ExplorerExpeditions.step(f.w,f.town,f.staff);
      if(f.trail().getAsJsonArray("points").size()>1){c.assertTrue(counterexample[0],"Actual native motion exercised the adjacent-foot-cell counterexample before certification");c.assertTrue(f.staff.isOnGround()&&f.staff.getBlockPos().equals(target),"Actual ticking move control physically crossed into target, without test relocation after startup");c.assertTrue(BlockPos.fromLong(f.trail().getAsJsonArray("points").get(1).getAsLong()).equals(target),"Only actual native cell appended");f.close();c.complete();}
      else if(now>=178){f.close();c.assertTrue(false,"Native final approach failed to cross adjacent-cell boundary: "+f.departureState());}
    }catch(RuntimeException|Error failure){String state=f.departureState();f.close();throw new IllegalArgumentException(failure.getMessage()+"; "+state,failure);}});}
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-motion",tickLimit=500)
  public void realNativeStepsClimbDescendReverseAndDeliverReadableOriginal(TestContext c){
    var f=new Fixture(c,false);f.w.setBlockState(f.p.east(),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);for(int y=-1;y<=3;y++)f.w.setBlockState(f.p.east(3).up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
    var confirmed=new java.util.HashSet<Long>();confirmed.add(f.p.asLong());
    for(int tick=1;tick<=470;tick+=2){final int now=tick;c.runAtTick(tick,()->{if(f.closed)return;if(!f.staff.isAlive()){f.close();c.assertTrue(false,"Owned native Explorer died before completion");return;}try{if(!f.departureReady(now))return;
      var t=f.trail();if(!WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered"))ExplorerExpeditions.step(f.w,f.town,f.staff);
      var points=t.getAsJsonArray("points");for(var raw:points){long point=raw.getAsLong();if(confirmed.add(point))c.assertTrue(f.staff.isOnGround()&&f.staff.getBlockPos().asLong()==point,"Every new vertical/turned native waypoint independently matches actual grounded feet");}
      if(WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered")){c.assertTrue(points.size()==3&&BlockPos.fromLong(points.get(1).getAsLong()).equals(f.p.east().up())&&BlockPos.fromLong(points.get(2).getAsLong()).equals(f.p.east(2)),"Actual one-block climb and descent retained; wall beyond remains blocked");c.assertTrue(f.staff.isOnGround()&&f.staff.getBlockPos().equals(f.p),"Real native return crossed the reverse step/turns");var out=NativeInventories.at(f.w,f.archive);var slot=ExplorerExpeditions.books(out,WorkerRoutes.text(t,"id")).get(0);var book=out.getStack(slot);c.assertTrue(String.join("",book.get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT).stream(false).toList()).contains("blocked"),"Original delivered native pages contain the real blocked route status");f.close();c.complete();}
      else if(now>=469){f.close();c.assertTrue(false,"Native vertical/return expedition did not complete within bounded ticks");}
    }catch(RuntimeException|Error failure){String state=f.departureState();f.close();throw new IllegalArgumentException(failure.getMessage()+"; "+state,failure);}});}
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-motion")
  public void nativeChangedSupportUnloadedAndRealPositiveJobFootprintNeverCertifyArrival(TestContext c){try(var f=new Fixture(c)){
    var target=f.p.east();f.staff.refreshPositionAndAngles(target.getX()+.5,target.getY(),target.getZ()+.5,0,0);f.staff.setOnGround(true);c.assertTrue(ExplorerExpeditions.arrived(f.staff,target),"Grounded loaded supported target is valid before interference");f.w.setBlockState(target.down(),Blocks.AIR.getDefaultState(),Block.FORCE_STATE);c.assertTrue(!ExplorerExpeditions.arrived(f.staff,target),"Stale ground flag cannot certify removed support");f.w.setBlockState(target.down(),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);
    var template=NativeCatalog.template(NativeCatalog.find("cottage",null)).deepCopy();for(String axis:List.of("width","height","depth"))c.assertTrue(template.get(axis).getAsInt()>0,"Owned active job has real positive template dimensions");var job=new JsonObject();job.addProperty("x",target.getX());job.addProperty("y",target.getY());job.addProperty("z",target.getZ());job.add("template",template);f.town.add("job",job);c.assertTrue(!ExplorerExpeditions.arrived(f.staff,target),"Actual active construction footprint blocks certification; no global fixture state erased");f.town.remove("job");
    var remote=new BlockPos(29000000,target.getY(),29000000);c.assertTrue(!f.w.isChunkLoaded(remote)&&!ExplorerExpeditions.arrived(f.staff,remote)&&!f.w.isChunkLoaded(remote),"Unknown remote cell never loaded for arrival");c.complete();
  }}

  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-motion",tickLimit=500)
  public void realNativeQuarterTurnAndLoweredPathRequireActualSupportedFeet(TestContext c){
    var f=new Fixture(c,false);var lowered=f.p.east().south();f.w.setBlockState(lowered.down(),Blocks.DIRT_PATH.getDefaultState(),Block.FORCE_STATE);for(int y=-1;y<=3;y++)f.w.setBlockState(lowered.south().up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);var confirmed=new java.util.HashSet<Long>();confirmed.add(f.p.asLong());
    for(int tick=1;tick<=470;tick+=2){final int now=tick;c.runAtTick(tick,()->{if(f.closed)return;if(!f.staff.isAlive()){f.close();c.assertTrue(false,"Owned native Explorer died before completion");return;}try{if(!f.departureReady(now))return;
      var t=f.trail();if(!WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered"))ExplorerExpeditions.step(f.w,f.town,f.staff);var points=t.getAsJsonArray("points");
      for(var raw:points){long value=raw.getAsLong();if(confirmed.add(value)){var point=BlockPos.fromLong(value);c.assertTrue(f.staff.isOnGround()&&(int)Math.floor(f.staff.getX())==point.getX()&&(int)Math.floor(f.staff.getZ())==point.getZ(),"Quarter-turn point requires authoritative native horizontal foot cell");double y=point.equals(lowered)?point.getY()-1.0/16:point.getY();c.assertTrue(Math.abs(f.staff.getY()-y)<.001,"Actual native support height, including lowered path, is required");}}
      if(points.size()==2)t.addProperty("direction",2); // explicit next bearing, not a fabricated traveled point
      if(WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered")){c.assertTrue(points.size()==3&&BlockPos.fromLong(points.get(1).getAsLong()).equals(f.p.east())&&BlockPos.fromLong(points.get(2).getAsLong()).equals(lowered),"Native quarter turn visited both real waypoints");c.assertTrue(f.staff.getBlockPos().equals(f.p)&&f.staff.isOnGround(),"Returned around the same corner before delivery");f.close();c.complete();}
      else if(now>=469){f.close();c.assertTrue(false,"Native quarter-turn/path expedition did not complete within bound");}
    }catch(RuntimeException|Error failure){String state=f.departureState();f.close();throw new IllegalArgumentException(failure.getMessage()+"; "+state,failure);}});}
  }

  static net.minecraft.text.RawFilteredPair<String> reportDiary(Fixture f){
    var prefix=new net.minecraft.text.RawFilteredPair<String>("Player diary must remain",java.util.Optional.of("Filtered player diary"));
    for(int i=0;i<f.staff.pack().size();i++){var book=f.staff.pack().getStack(i);if(book.isOf(Items.WRITABLE_BOOK)){book.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,net.minecraft.text.Text.literal("Original travel diary"));book.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT,new net.minecraft.component.type.WritableBookContentComponent(List.of(prefix)));var data=new net.minecraft.nbt.NbtCompound();data.putString("other:keeper","unchanged original");book.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(data));}}
    f.w.setBlockState(f.p.down(),Blocks.IRON_ORE.getDefaultState(),Block.FORCE_STATE);for(int y=-1;y<=3;y++)f.w.setBlockState(f.p.east().up(y),Blocks.STONE.getDefaultState(),Block.FORCE_STATE);return prefix;
  }
  static ItemStack currentReport(Fixture f){var t=f.trail();String id=WorkerRoutes.text(t,"id");var inv=WorkerRoutes.text(t.getAsJsonObject("survey"),"stage").equals("delivered")?NativeInventories.at(f.w,f.archive):f.staff.pack();var slots=ExplorerExpeditions.books(inv,id);f.c.assertTrue(slots.size()==1,"Exactly one original native report in its expected owner");return inv.getStack(slots.get(0));}
  static void assertReportProjection(Fixture f,net.minecraft.text.RawFilteredPair<String> prefix){
    var t=f.trail();var book=currentReport(f);String expected=ExplorerReport.encode(ExplorerReport.build(t,f.w.getRegistryKey().getValue().toString()));f.c.assertTrue(ExplorerReport.itemPayload(book).equals(expected),"Native book contains the complete exact committed trail projection, not only the initial snapshot");var pages=book.get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT).pages();f.c.assertTrue(pages.get(0).equals(prefix),"Original raw and filtered player page preserved");var raw=pages.subList(1,pages.size()).stream().map(net.minecraft.text.RawFilteredPair::raw).toList();f.c.assertTrue(raw.equals(ExplorerReport.nativePages(expected)),"Native report tail exactly equals current observations/routes/status/provenance without replay");f.c.assertTrue(book.getName().getString().equals("Original travel diary")&&book.get(net.minecraft.component.DataComponentTypes.CUSTOM_DATA).copyNbt().getString("other:keeper").equals("unchanged original"),"Other original native components remain intact");
  }
  static void freshReportRecovery(Fixture f) throws java.io.IOException {
    var cold=new RouteJournal.Files(((RouteJournal.Files)RoutePersistence.disk(f.w)).directory());String id=WorkerRoutes.text(f.trail(),"id");for(var row:cold.read())if(WorkerRoutes.text(row,"order").equals(id))RoutePersistence.recover(f.w,row);RoutePersistence.before(f.w,id);
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-report")
  public void everyCheckedReportRevisionReachesNativePackAndFinalDeliveredBook(TestContext c){try(var f=new Fixture(c)){
    var prefix=reportDiary(f);c.assertTrue(ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id")).isEmpty(),"Supplied book remains unclaimed until checked writing transaction");
    for(int n=0;n<8&&!WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered");n++){ExplorerExpeditions.step(f.w,f.town,f.staff);assertReportProjection(f,prefix);}
    c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered"),"Checked route completed physical archive delivery");var book=currentReport(f);var report=ExplorerReport.decode(ExplorerReport.itemPayload(book));c.assertTrue(report.get("phase").getAsString().equals("delivered")&&report.getAsJsonArray("observed").size()>0&&!report.getAsJsonArray("segments").isEmpty(),"Final original has updated ore observations, actual blocked route and delivered status");c.assertTrue(ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id")).isEmpty(),"Original left native pack once");c.assertTrue(NativeInventories.count(f.staff.pack(),Items.PAPER)==0&&NativeInventories.count(f.staff.pack(),Items.INK_SAC)==0&&NativeInventories.count(f.staff.pack(),Items.BREAD)==8&&NativeInventories.count(f.staff.pack(),Items.TORCH)==4,"Only the actual once-paid mapping and first sample supplies were charged");c.complete();
  }}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-report",tickLimit=400)
  public void paidReportNativeAndLedgerBoundariesReloadWithoutRepeatedChargeOrPages(TestContext c){
    for(String phase:List.of("claim","sample"))for(String boundary:List.of("entity-write-before","entity-read-after","native-set-before-ledger"))try(var f=new Fixture(c)){
      var prefix=reportDiary(f);if(phase.equals("sample")){ExplorerExpeditions.step(f.w,f.town,f.staff);assertReportProjection(f,prefix);}long old=f.trail().getAsJsonObject("survey").has("reportRevision")?f.trail().getAsJsonObject("survey").get("reportRevision").getAsLong():0;var original=RoutePersistence.physical;boolean[] fired={false};
      if(boundary.equals("native-set-before-ledger"))RoutePersistence.physical=new RoutePersistence.Physical(){public boolean committed(net.minecraft.server.world.ServerWorld w,String token){return original.committed(w,token);}public boolean aborted(net.minecraft.server.world.ServerWorld w,String token){return original.aborted(w,token);}public void commit(net.minecraft.server.world.ServerWorld w,String token,List<RouteInventoryPlan.Change> changes){original.commit(w,token,changes);fired[0]=true;throw new IllegalArgumentException("Injected after native book set before ledger publication");}};
      else RoutePersistence.physical=new RouteNativeCustody((name,after)->{if(!fired[0]&&(boundary.equals("entity-write-before")&&name.equals("entity-write")&&!after||boundary.equals("entity-read-after")&&name.equals("entity-read")&&after)){fired[0]=true;throw new java.io.IOException("Injected report native proof boundary");}});
      boolean interrupted=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){interrupted=true;}finally{RoutePersistence.physical=original;}c.assertTrue(interrupted&&fired[0],"Requested real native item/proof boundary was reached");c.assertTrue((f.trail().getAsJsonObject("survey").has("reportRevision")?f.trail().getAsJsonObject("survey").get("reportRevision").getAsLong():0)==old,"Ledger projection not guessed after interrupted native commit");
      if(boundary.equals("native-set-before-ledger")){var physical=ExplorerReport.decode(ExplorerReport.itemPayload(currentReport(f)));c.assertTrue(physical.get("sequence").getAsLong()==old+1&&(!phase.equals("sample")||physical.getAsJsonArray("observed").size()>0),"Actual native claim/book update is visible before stale ledger recovery");}
      try{freshReportRecovery(f);var once=RouteInventoryPlan.snapshot(f.w,f.staff.pack());freshReportRecovery(f);c.assertTrue(once.equals(RouteInventoryPlan.snapshot(f.w,f.staff.pack())),"Cold WAL recovery does not repeat native debit or page-tail publication");}catch(java.io.IOException failure){throw new IllegalArgumentException(failure);}assertReportProjection(f,prefix);c.assertTrue(NativeInventories.count(f.staff.pack(),Items.BREAD)==(phase.equals("claim")?9:8)&&NativeInventories.count(f.staff.pack(),Items.TORCH)==(phase.equals("claim")?5:4)&&NativeInventories.count(f.staff.pack(),Items.PAPER)==0&&NativeInventories.count(f.staff.pack(),Items.INK_SAC)==0,"Once-only native writing/sample costs survive recovery");
    }c.complete();
  }
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="explorer-report",tickLimit=400)
  public void finalProjectedNativeReportSurvivesPrivateDepotAndLedgerInterruption(TestContext c){
    for(String boundary:List.of("depot-write-before","depot-read-after","native-store-before-ledger"))try(var f=new Fixture(c)){
      var prefix=reportDiary(f);for(int n=0;n<7&&!WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivery");n++)ExplorerExpeditions.step(f.w,f.town,f.staff);c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivery"),"Original is physically returned with updated findings before output transaction");assertReportProjection(f,prefix);var original=RoutePersistence.physical;boolean[] fired={false};
      if(boundary.equals("native-store-before-ledger"))RoutePersistence.physical=new RoutePersistence.Physical(){public boolean committed(net.minecraft.server.world.ServerWorld w,String token){return original.committed(w,token);}public boolean aborted(net.minecraft.server.world.ServerWorld w,String token){return original.aborted(w,token);}public void commit(net.minecraft.server.world.ServerWorld w,String token,List<RouteInventoryPlan.Change> changes){original.commit(w,token,changes);fired[0]=true;throw new IllegalArgumentException("Injected archive native set before ledger");}};
      else RoutePersistence.physical=new RouteNativeCustody((name,after)->{if(!fired[0]&&(boundary.equals("depot-write-before")&&name.equals("write")&&!after||boundary.equals("depot-read-after")&&name.equals("read")&&after)){fired[0]=true;throw new java.io.IOException("Injected native depot proof boundary");}});
      boolean interrupted=false;try{ExplorerExpeditions.step(f.w,f.town,f.staff);}catch(IllegalArgumentException expected){interrupted=true;}finally{RoutePersistence.physical=original;}c.assertTrue(interrupted&&fired[0],"Requested private depot/publication failure actually reached");c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivery"),"Physical output failure does not pre-publish delivered ledger state");if(boundary.equals("native-store-before-ledger")){var inv=NativeInventories.at(f.w,f.archive);var book=inv.getStack(ExplorerExpeditions.books(inv,WorkerRoutes.text(f.trail(),"id")).get(0));c.assertTrue(ExplorerReport.decode(ExplorerReport.itemPayload(book)).get("phase").getAsString().equals("delivered")&&String.join("",book.get(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT).stream(false).toList()).contains("iron_ore"),"Actual archived native post-image already has final status and findings before ledger recovery");}
      try{freshReportRecovery(f);var inv=NativeInventories.at(f.w,f.archive);var once=RouteInventoryPlan.snapshot(f.w,inv);freshReportRecovery(f);c.assertTrue(once.equals(RouteInventoryPlan.snapshot(f.w,inv)),"Repeated cold native/WAL replay neither duplicates the archive book nor rewrites its tail");}catch(java.io.IOException failure){throw new IllegalArgumentException(failure);}assertReportProjection(f,prefix);c.assertTrue(WorkerRoutes.text(f.trail().getAsJsonObject("survey"),"stage").equals("delivered")&&ExplorerExpeditions.books(f.staff.pack(),WorkerRoutes.text(f.trail(),"id")).isEmpty(),"Original updated book delivered exactly once after recovery");
    }c.complete();
  }

}
