package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.*;
import net.minecraft.text.*;
import net.minecraft.util.math.*;

/** Authored native regressions. Permanent UUID loss is never repaired by restoring actor health. */
public class TailorReturnGameTests implements FabricGameTest {
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-removed",tickLimit=400)
  public void permanentlyRemovedTailorAllowsNearbyPlayerCheckedOriginalReturn(TestContext c)throws Exception{fixture(c,"removed");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-death",tickLimit=400)
  public void genuinelyKilledTailorAllowsNearbyPlayerCheckedOriginalReturn(TestContext c)throws Exception{fixture(c,"death");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-guards",tickLimit=400)
  public void playerReturnRefusesWrongTownDimensionRangeFullMissingAndReplacedSource(TestContext c)throws Exception{fixture(c,"guards");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-physical",tickLimit=400)
  public void playerReturnPhysicalProofFailuresRereadNativeParticipantsWithoutDuplicateCredit(TestContext c)throws Exception{fixture(c,"physical");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-wal",tickLimit=400)
  public void playerReturnWalIntentAndFinalLedgerFailuresRereadWithoutLostOrRepeatedCredit(TestContext c)throws Exception{fixture(c,"wal");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-late",tickLimit=400)
  public void latePlayerCancelFinalizesExistingCollectedNativePublicationWithoutRefund(TestContext c)throws Exception{fixture(c,"late");}
  @GameTest(templateName=FabricGameTest.EMPTY_STRUCTURE,batchId="tailor-return-unloaded",tickLimit=800)
  public void unloadedOriginalSourceIsUnknownAndRetainsPaidCreditUntilLoadedPlayerReturn(TestContext c)throws Exception{fixture(c,"unloaded");}

  private static final class Fixture {
    final TestContext c; final ServerWorld w; final BlockPos a,b; final WorkerEntity actor;
    ServerPlayerEntity player; final JsonObject town; final ItemStack original;
    CustodyJournal journal; String id; JsonObject order; boolean productionJournal;
    Fixture(TestContext c,BlockPos a)throws Exception{
      this.c=c;w=c.getWorld();this.a=a;b=a.east(3);
      actor=VillageEntities.WORKER.create(w);actor.role("tailor");actor.refreshPositionAndAngles(a.getX()+1.5,a.getY(),a.getZ()+1.5,0,0);
      town=JsonParser.parseString("{\"residents\":[],\"completed\":[],\"stores\":[],\"paused\":true,\"bank\":0,\"age\":0,\"builder\":\"\"}").getAsJsonObject();
      town.addProperty("id","tailor-return-"+actor.getUuidAsString());town.addProperty("x",a.getX());town.addProperty("y",a.getY());town.addProperty("z",a.getZ());town.addProperty("last",w.getTime());
      var clinic=new JsonObject();clinic.addProperty("file","doctor--clinic.json.gz");
      var local=NativeCatalog.template(NativeCatalog.byFile("doctor--clinic.json.gz")).getAsJsonArray("containers").get(0).getAsJsonObject();
      clinic.addProperty("x",b.getX()-local.get("x").getAsInt());clinic.addProperty("y",b.getY()-local.get("y").getAsInt());clinic.addProperty("z",b.getZ()-local.get("z").getAsInt());town.getAsJsonArray("completed").add(clinic);
      var resident=new JsonObject();resident.addProperty("uuid",actor.getUuidAsString());town.getAsJsonArray("residents").add(resident);
      original=new ItemStack(VillageBlocks.TAILOR_CARRIER);original.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Original owner carrier"));
      var foreign=new NbtCompound();foreign.putString("foreign:opaque","exact native preservation");original.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(foreign));
      // A real filtered/raw native component, plus nested foreign data, must survive the return.
      original.set(DataComponentTypes.WRITABLE_BOOK_CONTENT,new WritableBookContentComponent(List.of(new RawFilteredPair<String>("private raw text",Optional.of("filtered text")))));
      var keepsake=new ItemStack(Items.WHITE_WOOL);keepsake.set(DataComponentTypes.CUSTOM_DATA,NbtComponent.of(foreign.copy()));
      original.set(DataComponentTypes.BUNDLE_CONTENTS,new BundleContentsComponent(List.of(new ItemStack(Items.BLUE_WOOL,6),new ItemStack(Items.STICK),new ItemStack(Items.BLACK_DYE),keepsake)));
    }
    void near(){player.refreshPositionAndAngles(a.getX()+.5,a.getY(),a.getZ()+1.5,0,0);}
    void setup(){
      player=c.createMockCreativeServerPlayerInWorld();near();player.getInventory().clear();
      for(int x=-2;x<=5;x++)for(int z=-2;z<=2;z++){w.setBlockState(a.add(x,-1,z),Blocks.STONE.getDefaultState());w.setBlockState(a.add(x,0,z),Blocks.AIR.getDefaultState());w.setBlockState(a.add(x,1,z),Blocks.AIR.getDefaultState());}
      w.setBlockState(a,Blocks.BARREL.getDefaultState());w.setBlockState(b,Blocks.BARREL.getDefaultState());SettlementState.get(w).towns.add(town);
    }
    void begin(boolean production,boolean owned)throws Exception{
      productionJournal=production;
      journal=production?ServiceCustody.journal(w):new CustodyJournal(Files.createTempDirectory("lv-tailor-player-return-").resolve("journal.nbt"));
      // Isolated fault WALs still use actual checked issuance; never collide with another live order.
      var live=ServiceCustody.journal(w);var otherAuthority=new HashSet<String>();
      if(!production){otherAuthority.addAll(live.ids());otherAuthority.addAll(live.reservations());}
      boolean unique=false;
      for(int n=0;n<CustodyJournal.LIMIT;n++){id=journal.issue();String candidate=id;if(!otherAuthority.contains(candidate)&&SettlementState.get(w).serviceOrders.asList().stream().noneMatch(e->e.getAsJsonObject().get("id").getAsString().equals(candidate))){unique=true;break;}journal.retire(id);}
      c.assertTrue(unique,"Fixture must have its own actually issued order identity");
      order=JsonParser.parseString("{\"version\":2,\"role\":\"tailor\",\"service\":\"tailor_commission\",\"definition\":1,\"slot\":0,\"progress\":2,\"state\":\"prepared\",\"reason\":\"Native test paid batch\"}").getAsJsonObject();
      order.addProperty("id",id);order.addProperty("village",town.get("id").getAsString());order.addProperty("staff",actor.getUuidAsString());order.addProperty("source",a.asLong());order.addProperty("destination",b.asLong());
      order.add("delivery",TailorDelivery.destinations(town).stream().filter(d->d.get("kind").getAsString().equals("clinic")).findFirst().orElseThrow());order.add("commission",JsonParser.parseString("{\"kind\":\"banner\",\"color\":\"blue\",\"pattern\":\"black_border\"}"));
      ServiceEngine.save(w,order);NativeInventories.at(w,a).setStack(0,original.copy());
      var adapter=new NativeStoreCustody(w,id,journal);var r=TailorRecipe.prepare(w,adapter.prepare(a,0,b,0),order);
      NativeStoreCustody.persist(w,a);NativeStoreCustody.persist(w,b);NativeCustody.begin(id,r,journal::put,adapter);
      if(owned)NativeCustody.recover(id,journal.get(id),false,journal::put,adapter);
    }
    void reread()throws Exception{
      var io=(net.minecraft.world.storage.StorageIoWorker)w.getChunkManager().getChunkIoWorker();io.completeAll(true).join();
      CustodyGameTests.reloadParticipant(w,a,io.readChunkData(new ChunkPos(a)).join().orElseThrow());
      if(!new ChunkPos(a).equals(new ChunkPos(b)))CustodyGameTests.reloadParticipant(w,b,io.readChunkData(new ChunkPos(b)).join().orElseThrow());
      reopen();
    }
    @SuppressWarnings("unchecked") void reopen()throws Exception{
      if(productionJournal){
        // Restart simulation drops the cached instance too; a detached writer must never leave
        // ServiceCustody holding an obsolete root after receipt retirement.
        var field=ServiceCustody.class.getDeclaredField("JOURNALS");field.setAccessible(true);
        ((Map<ServerWorld,CustodyJournal>)field.get(null)).remove(w);journal=ServiceCustody.journal(w);
      }else journal=new CustodyJournal(journal.path());
    }
    void reclaim()throws Exception{TailorReturn.reclaim(player,id,journal,(name,after)->{});}
    void commandReturn()throws Exception{
      var dispatcher=w.getServer().getCommandManager().getDispatcher();
      c.assertTrue(id.startsWith("issued:"),"Regression uses the actual colon-bearing journal ID");
      for(String action:List.of("tailorreturn","servicecancel","servicearchive")){
        var parsed=dispatcher.parse("livingvillages "+action+" "+id,player.getCommandSource());
        c.assertTrue(!parsed.getReader().canRead()&&parsed.getExceptions().isEmpty(),"Registered "+action+" parses the complete original order ID");
      }
      c.assertTrue(dispatcher.execute("livingvillages tailorreturn "+id,player.getCommandSource())==1,"Actual registered player return command succeeds");
    }
    void refused(String reason)throws Exception{
      var before=journal.get(id);var from=NativeInventories.at(w,a);var snapshot=from==null?List.<ItemStack>of():java.util.stream.IntStream.range(0,from.size()).mapToObj(n->from.getStack(n).copy()).toList();
      boolean denied=false;try{reclaim();}catch(IllegalArgumentException expected){denied=true;}
      c.assertTrue(denied,reason);c.assertTrue(journal.get(id).equals(before),"Refusal retains exact checked WAL authority");
      if(from!=null)c.assertTrue(java.util.stream.IntStream.range(0,from.size()).allMatch(n->ItemStack.areEqual(from.getStack(n),snapshot.get(n))),"Refusal preserves exact native source preimage");
      c.assertTrue(NativeInventories.at(w,b).isEmpty(),"Refusal never bypasses forward endpoint");
    }
    void collectAndCheck()throws Exception{
      c.assertTrue(NativeCustody.terminal(journal.get(id)),"Checked return is terminal");
      var actual=NativeInventories.at(w,a).removeStack(0);c.assertTrue(ItemStack.areEqual(actual,original),"Exact original raw/filtered/foreign native components and all unused inputs returned");
      c.assertTrue(player.getInventory().insertStack(actual),"Actual player collects original carrier");
      NativeStoreCustody.persist(w,a);reopen();
      for(int n=0;n<3;n++)reclaim();
      c.assertTrue(NativeInventories.at(w,a).isEmpty()&&NativeInventories.at(w,b).isEmpty(),"Collection and repeated player requests never replay goods or paid output");
      c.assertTrue(w.getEntity(actor.getUuid())==null||!actor.isAlive(),"Original actor never revived or rebound");
      new NativeStoreCustody(w,id,journal).retire(journal.get(id));
      SettlementState.get(w).serviceOrders.asList().removeIf(e->id.equals(e.getAsJsonObject().get("id").getAsString()));player.getInventory().clear();
    }
  }

  private static void fixture(TestContext c,String mode)throws Exception{
    int offset=List.of("removed","death","guards","physical","wal","late","unloaded").indexOf(mode);
    var a=c.getAbsolutePos(new BlockPos(1,3,1)).east(121000+offset*1000);var f=new Fixture(c,a);
    var roots=new LinkedHashMap<ChunkPos,Boolean>();var acquired=new LinkedHashSet<ChunkPos>();
    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){var p=new ChunkPos(new ChunkPos(a).x+x,new ChunkPos(a).z+z);roots.put(p,f.w.getForcedChunks().contains(p.toLong()));}
    var done=new AtomicBoolean();var spawned=new AtomicBoolean();var started=new AtomicBoolean();var reloading=new AtomicBoolean();var callback=new AtomicReference<Runnable>();
    c.runAtEveryTick(()->{var task=callback.get();if(task!=null)task.run();});
    Runnable cleanup=()->{
      if(!done.compareAndSet(false,true))return;Throwable problem=null;
      try{for(Runnable action:List.<Runnable>of(()->SettlementState.get(f.w).serviceOrders.asList().removeIf(e->f.town.get("id").equals(e.getAsJsonObject().get("village"))),()->SettlementState.get(f.w).towns.remove(f.town),f.actor::discard,()->{if(f.player!=null)f.player.discard();}))try{action.run();}catch(RuntimeException|Error ex){if(problem==null)problem=ex;else problem.addSuppressed(ex);}}
      finally{for(var p:acquired)try{f.w.setChunkForced(p.x,p.z,false);}catch(RuntimeException|Error ex){if(problem==null)problem=ex;else problem.addSuppressed(ex);}}
      if(problem instanceof Error ex)throw ex;if(problem instanceof RuntimeException ex)throw ex;
    };
    try{
      NativeTestChunkBootstrap.acquireRoots(f.w,roots,acquired);NativeTestChunkBootstrap.settleSupport(c,roots.keySet());f.setup();
      callback.set(()->{if(done.get())return;try{
        c.assertTrue(c.getTick()<(mode.equals("unloaded")?740:320),"Bounded native player-return lifecycle");
        if(!spawned.get()){
          if(roots.keySet().stream().anyMatch(p->!f.w.shouldTickEntity(p.getStartPos())||!f.w.getChunkManager().isTickingFutureReady(p.toLong())))return;
          c.assertTrue(f.w.spawnEntity(f.actor),"Actual native actor spawn accepted");spawned.set(true);return;
        }
        if(!started.get()){
          if(f.w.getEntity(f.actor.getUuid())!=f.actor)return;
          f.begin(mode.equals("removed")||mode.equals("death")||mode.equals("guards")||mode.equals("unloaded"),true);started.set(true);
          if(mode.equals("late")){
            NativeCustody.recover(f.id,f.journal.get(f.id),false,f.journal::put,new NativeStoreCustody(f.w,f.id,f.journal));
            c.assertTrue(f.journal.get(f.id).getString("phase").equals("admit"),"Actual native output published before terminal WAL ledger");
            var paid=NativeInventories.at(f.w,f.b).removeStack(0);c.assertTrue(ItemStack.areEqual(paid,TailorRecipe.transform(f.w,TailorRecipe.design(f.order),f.original)),"Player receives exact actual native patterned publication");
            c.assertTrue(f.player.getInventory().insertStack(paid),"Actual collection before late cancellation");NativeStoreCustody.persist(f.w,f.b);
          }
          if(mode.equals("death"))f.actor.kill();else f.actor.discard();
          if(mode.equals("unloaded")){
            f.player.refreshPositionAndAngles(a.getX()+10000.5,a.getY(),a.getZ()+.5,0,0);
            for(var p:acquired)f.w.setChunkForced(p.x,p.z,false);acquired.clear();
          }
          return;
        }
        if(f.w.getEntity(f.actor.getUuid())!=null)return; // Wait for actual native UUID removal, never restore same actor.
        if(mode.equals("unloaded")){
          if(!reloading.get()){
            if(f.w.isChunkLoaded(a))return;
            f.near();var before=f.journal.get(f.id);boolean denied=false;try{f.reclaim();}catch(IllegalArgumentException expected){denied=true;}
            c.assertTrue(denied&&!f.w.isChunkLoaded(a)&&before.equals(f.journal.get(f.id)),"Actual unloaded original source is unknown and is never force-loaded/refunded by player command");
            NativeTestChunkBootstrap.acquireRoots(f.w,roots,acquired);NativeTestChunkBootstrap.settleSupport(c,roots.keySet());reloading.set(true);return;
          }
          if(roots.keySet().stream().anyMatch(p->!f.w.shouldTickEntity(p.getStartPos())||!f.w.getChunkManager().isTickingFutureReady(p.toLong())))return;
        }
        if(mode.equals("guards"))guards(f);
        if(mode.equals("physical")||mode.equals("wal"))faults(f,mode);
        else if(mode.equals("late")){
          for(int n=0;n<27;n++)NativeInventories.at(f.w,f.a).setStack(n,new ItemStack(Items.STONE,64));
          f.reopen();f.reclaim();
          c.assertTrue(f.journal.get(f.id).getString("phase").equals("done")&&!f.journal.get(f.id).getBoolean("returning"),"Late cancellation finalizes existing forward receipt");
          for(int n=0;n<3;n++)f.reclaim();c.assertTrue(java.util.stream.IntStream.range(0,27).allMatch(n->ItemStack.areEqual(NativeInventories.at(f.w,f.a).getStack(n),new ItemStack(Items.STONE,64)))&&NativeInventories.at(f.w,f.b).isEmpty(),"Collected destination output never gains a source refund, even with a full original source");
          new NativeStoreCustody(f.w,f.id,f.journal).retire(f.journal.get(f.id));
        }else{
          if(mode.equals("removed")||mode.equals("death"))f.commandReturn();else f.reclaim();
          f.collectAndCheck();
        }
        cleanup.run();c.complete();
      }catch(Throwable ex){try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=ex)ex.addSuppressed(fault);}var failure=new GameTestException("Tailor player return "+mode+" failed: "+ex);failure.initCause(ex);throw failure;}});
    }catch(Exception|Error ex){try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=ex)ex.addSuppressed(fault);}throw ex;}
  }

  private static void guards(Fixture f)throws Exception{
    f.player.refreshPositionAndAngles(f.a.getX()+8.5,f.a.getY(),f.a.getZ()+.5,0,0);f.refused("Player outside four-block authority cannot return");f.near();
    f.town.addProperty("id","different-town");f.refused("Wrong settlement cannot return original paid stock");f.town.addProperty("id",f.order.get("village").getAsString());
    f.order.addProperty("staff",UUID.randomUUID().toString());f.refused("Rebound staff JSON cannot change immutable checked Tailor authority");f.order.addProperty("staff",f.actor.getUuidAsString());
    f.order.addProperty("slot",1);f.refused("Changed source slot cannot authorize a different checked input");f.order.addProperty("slot",0);
    var other=f.w.getServer().getWorld(net.minecraft.world.World.NETHER);f.c.assertTrue(other!=null,"Actual second native dimension available");
    var stranger=f.c.createMockCreativeServerPlayerInWorld();
    try{stranger.setServerWorld(other);stranger.refreshPositionAndAngles(f.a.getX()+.5,f.a.getY(),f.a.getZ()+1.5,0,0);f.c.assertTrue(stranger.getServerWorld()==other,"Native player actually uses the other server dimension");boolean denied=false;try{TailorReturn.reclaim(stranger,f.id,f.journal,(name,after)->{});}catch(IllegalArgumentException expected){denied=true;}f.c.assertTrue(denied,"Same coordinates in another actual dimension cannot return this native source");}finally{stranger.setServerWorld(f.w);stranger.discard();}
    var source=NativeInventories.at(f.w,f.a);for(int n=0;n<source.size();n++)source.setStack(n,new ItemStack(Items.STONE,64));f.refused("Full original source cannot publish a return");source.clear();
    for(var side:Direction.Type.HORIZONTAL)f.w.setBlockState(f.a.offset(side),Blocks.STONE.getDefaultState());f.refused("Blocked original source cannot be reclaimed remotely");for(var side:Direction.Type.HORIZONTAL)f.w.setBlockState(f.a.offset(side),Blocks.AIR.getDefaultState());
    var saved=NativeStoreCustody.persist(f.w,f.a);f.w.setBlockState(f.a,Blocks.AIR.getDefaultState());f.refused("Missing original container retains checked goods");
    f.w.setBlockState(f.a,Blocks.BARREL.getDefaultState());f.refused("Replacement at same coordinates cannot inherit original attachment identity");
    CustodyGameTests.reloadParticipant(f.w,f.a,saved);f.reopen();
  }

  private static void faults(Fixture f,String mode)throws Exception{
    // First settle the initial paid record; each iteration then has its own checked issuance/WAL.
    f.reclaim();f.collectAndCheck();
    // Chunk snapshots and the journal deliberately expose different actual IO boundaries.
    var boundaries=mode.equals("physical")?List.of("write","sync","directory-force","read")
        :List.of("pending-write","pending-read","file-force","rename","directory-force");
    for(String stage:mode.equals("physical")?List.of("source","admission"):List.of("intent","terminal"))
      for(String boundary:boundaries)for(boolean after:List.of(false,true)){
        f.begin(false,!stage.equals("source"));var fired=new AtomicBoolean();var visits=new AtomicInteger();
        CustodyJournal.IOHook fault=(name,post)->{
          if(mode.equals("physical")&&stage.equals("admission"))f.c.assertTrue(NativeInventories.at(f.w,f.a).isEmpty(),"Unproved source refund is never publicly collectible at physical IO boundaries");
          if(name.equals(boundary)&&post==after&&visits.incrementAndGet()==(stage.equals("terminal")?2:1)&&fired.compareAndSet(false,true))throw new java.io.IOException("Tailor return selected "+stage+" "+boundary+" "+after);
        };
        if(mode.equals("wal"))f.journal=new CustodyJournal(f.journal.path(),fault);
        try{TailorReturn.reclaim(f.player,f.id,f.journal,mode.equals("physical")?fault:(name,post)->{});}catch(java.io.IOException expected){}
        f.c.assertTrue(fired.get(),"Actual selected "+mode+" "+stage+" "+boundary+" after="+after+" checked IO boundary executed; matching visits="+visits.get());
        // Restore only actual saved participants; never save a faulted live after-image first.
        f.reread();f.reclaim();f.collectAndCheck();
      }
  }
}
