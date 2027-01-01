package com.humor4fun.livingvillages;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;

/** Test-only two-JVM fixture. No registration/work without explicit fixture environment. */
public final class ClearingRestartServer implements DedicatedServerModInitializer {
  private final String phase=System.getenv("LV_CLEARING_RESTART_PHASE");
  private final String scenario=System.getenv("LV_CLEARING_RESTART_CASE");
  private final String token=System.getenv("LV_CLEARING_RESTART_TOKEN");
  private final String sourceHead=System.getenv("LV_CLEARING_RESTART_HEAD");
  private final BlockPos source=new BlockPos(511,90,8),output=source.east(2),collectorAt=output.east(512);
  private ClearingJournal journal;
  private ClearingHarvest producer;
  private NbtCompound control;
  private Path folder,wal;
  private String id;
  private int ticks;
  private boolean ready,complete;
  private String lastWait="none",lastBoundary="none";
  private final Set<ChunkPos> fixtureTickets=new LinkedHashSet<>();

  @Override public void onInitializeServer() {
    if(phase==null)return;
    if(!Set.of("seed","resume").contains(phase)||scenario==null||!scenario.matches("[a-z0-9-]+")||token==null||!token.matches("[0-9a-f-]{36}")||sourceHead==null||!sourceHead.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Explicit immutable clearing restart fixture inputs required");
    ServerTickEvents.END_SERVER_TICK.register(server->{if(complete)return;try{tick(server);}catch(Exception ex){throw new IllegalStateException("Native clearing restart fixture failed",ex);}});
  }
  private void tick(MinecraftServer server) throws Exception {
    if(++ticks>1200)throw new IOException("Native restart fixture timed out without terminal physical proof; phase="+(journal==null||id==null?"unissued":journal.get(id).getString("phase"))+" lastWait="+lastWait+" lastBoundary="+lastBoundary);
    var w=server.getOverworld();folder=Path.of(System.getenv("LV_CLEARING_RESTART_EVIDENCE"));
    Files.createDirectories(folder);wal=server.getSavePath(WorldSavePath.ROOT).resolve("living_villages/restart-fixture/clearing.nbt");
    holdNativeInputs(w);
    if(!ready) {
      if(phase.equals("seed"))seed(w);else load(w);
      ready=true;return;
    }
    if(id==null)return;
    if(phase.equals("seed")&&control.getBoolean("departed")) {
      if(w.getEntity(control.getUuid("worker"))!=null)return;
      server.save(false,true,true);halt("native-death-save-without-original-entity",true);return;
    }
    var actor=w.getEntity(control.getUuid("worker"));
    if(phase.equals("seed")&&!control.getBoolean("departed")&&!(actor instanceof WorkerEntity))return;
    if(phase.equals("seed")&&actor instanceof WorkerEntity worker)try{RouteEntityIO.validate(w,worker);}catch(IOException loading){lastWait="Native entity: "+loading.getMessage();return;}
    if(phase.equals("seed")&&journal.get(id).getString("phase").equals("issued")&&!control.getBoolean("baseline")) {
      RouteEntityIO.persistPhysical(w,(WorkerEntity)actor,(a,b)->{},null);control.putBoolean("baseline",true);CustodyJournal.write(folder.resolve("control.nbt"),control);
    }
    try{producer.step(id,phase.equals("resume")&&scenario.equals("worker-death"),phase.equals("resume"));}catch(ClearingHarvest.Wait loading){lastWait=loading.getMessage();return;}
    var r=journal.get(id);
    if(phase.equals("seed")) {
      if(scenario.equals("worker-death")&&r.getString("phase").equals("tool")) {
        ((WorkerEntity)actor).kill();control.putBoolean("departed",true);CustodyJournal.write(folder.resolve("control.nbt"),control);
        return; // Actual native death/removal must finish before the process stops.
      }
      if(scenario.equals("collected-before-cursor")&&r.getString("phase").equals("settling")&&r.getInt("admitted")==0) {
        var store=(Inventory)w.getBlockEntity(output);var collector=(Inventory)w.getBlockEntity(collectorAt);
        var receipts=((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget)w.getWorldChunk(output)).getAttached(ClearingStoreAdmission.RECEIPTS);
        if(receipts!=null&&receipts.contains(id+":0")) {
          var moved=store.removeStack(r.getCompound("admission").getInt("slot"));if(moved.isEmpty())throw new IOException("Actual physical harvest was not available for collection");
          collector.setStack(0,moved);collector.markDirty();NativeStoreCustody.persist(w,output);NativeStoreCustody.persist(w,collectorAt);
          control.put("collected",moved.encode(w.getRegistryManager()));CustodyJournal.write(folder.resolve("control.nbt"),control);halt("native-collected-save-before-cursor",true);return;
        }
      }
      if(Set.of("done","aborted").contains(r.getString("phase")))throw new IOException("Requested native fault prefix did not execute");
      return;
    }
    if(!Set.of("done","aborted").contains(r.getString("phase")))return;
    verify(w,r);producer.step(id,true,true);producer.step(id,false,true);verify(w,journal.get(id));producer.retire(id);
    server.save(false,true,true);
    if(!new ClearingJournal(wal,(a,b)->{}).retired(id))throw new IOException("Actual new JVM retirement was not durable");
    var done=new com.google.gson.JsonObject();done.addProperty("token",token);done.addProperty("head",sourceHead);done.addProperty("case",scenario);done.addProperty("pid",ProcessHandle.current().pid());done.addProperty("native_verified",true);done.addProperty("scope","actual second JVM/native files; not power-loss/device acceptance");
    CustodyFile.write(folder.resolve("completed.json"),NativeCatalog.JSON.toJson(done).getBytes(java.nio.charset.StandardCharsets.UTF_8),CustodyFile.NONE);
    complete=true;server.stop(false);
  }
  /** Own only the disposable fixture participants and their actual native ownership dependencies.
   * A structure reference is not a whole-chunk veto, nor permission to ignore its start bounds.
   * This runs on the server tick, never from a chunk-load callback or inside its publication.
   */
  private void holdNativeInputs(ServerWorld w) throws IOException {
    var participants=List.of(source,output,collectorAt);
    for(var at:participants)holdFixtureChunk(w,new ChunkPos(at));
    var starts=new LinkedHashSet<ChunkPos>();
    // Snapshot direct references before loading any start: no recursive generation walk.
    // A referenced start is inspected by production only for these participant chunks.
    for(var at:participants)for(var references:w.getWorldChunk(at).getStructureReferences().values())
      for(long packed:references)starts.add(new ChunkPos(packed));
    for(var start:starts)holdFixtureChunk(w,start);
    for(var start:starts)if(!w.isChunkLoaded(new BlockPos(start.getStartX(),source.getY(),start.getStartZ())))
      throw new IOException("Disposable restart fixture could not retain referenced structure start "+start.x+", "+start.z);
  }
  private void holdFixtureChunk(ServerWorld w,ChunkPos chunk) {
    // The fresh world belongs exclusively to this seed/resume pair. Tickets stay
    // with that world until each process stops; no shared live world is touched.
    if(fixtureTickets.add(chunk))w.setChunkForced(chunk.x,chunk.z,true);
    w.getChunk(chunk.getStartPos());
  }

  /** Deterministic private seed geometry, never applied to a resumed native world. */
  private void prepareFixtureVolume(ServerWorld w) throws IOException {
    // Real previsit/return rays and body space must not depend on a random tree
    // canopy in this fresh world. Retain a supported walking route, not an island.
    for(int dx=-1;dx<=3;dx++)for(int dz=-1;dz<=1;dz++)clearFixtureColumn(w,source.add(dx,0,dz));
    for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)clearFixtureColumn(w,collectorAt.add(dx,0,dz));
  }
  private static void clearFixtureColumn(ServerWorld w,BlockPos feet)throws IOException {
    if(!w.isChunkLoaded(feet.down())||!w.isChunkLoaded(feet.up(2)))throw new IOException("Load the exact disposable fixture column before setup");
    w.setBlockState(feet.down(),Blocks.STONE.getDefaultState());
    for(int dy=0;dy<=2;dy++)w.setBlockState(feet.up(dy),Blocks.AIR.getDefaultState());
  }

  private void seed(ServerWorld w) throws Exception {
    if(Files.exists(folder.resolve("control.nbt"))||Files.exists(wal))throw new IOException("Seed requires a fresh disposable native world; no restart backups are selected");
    for(var at:List.of(source,output,collectorAt))w.getChunk(at);
    prepareFixtureVolume(w);
    w.setBlockState(source,Blocks.DIAMOND_ORE.getDefaultState());
    w.setBlockState(output,Blocks.BARREL.getDefaultState());w.setBlockState(collectorAt,Blocks.BARREL.getDefaultState());
    ((Inventory)w.getBlockEntity(output)).clear();((Inventory)w.getBlockEntity(collectorAt)).clear();
    var worker=VillageEntities.WORKER.create(w);worker.refreshPositionAndAngles(source.getX()-.5,source.getY(),source.getZ()+.5,0,0);worker.role("miner");worker.setAiDisabled(true);w.spawnEntity(worker);
    var tool=new ItemStack(Items.DIAMOND_PICKAXE);tool.setDamage(12);tool.set(DataComponentTypes.CUSTOM_NAME,Text.literal("Actual restart tool "+token));
    var opaque=new NbtCompound();opaque.putByteArray("foreign:restart-payload",new byte[]{-1,0,19,71});tool.set(DataComponentTypes.CUSTOM_DATA,net.minecraft.component.type.NbtComponent.of(opaque));worker.pack().setStack(0,tool);
    NativeStoreCustody.persist(w,source);NativeStoreCustody.persist(w,output);NativeStoreCustody.persist(w,collectorAt);
    journal=new ClearingJournal(wal,this::walBoundary);var order=UUID.randomUUID();journal.authorize(order,Map.of(source.asLong(),NativeCatalog.encode(w.getBlockState(source))));producer=new ClearingHarvest(w,journal,this::nativeBoundary);
    id=producer.begin(order,worker,ClearingSourceGameTests.fixtureNatural(w,source),NativeCatalog.encode(w.getBlockState(source)),output,PickaxeItem.class);
    control=new NbtCompound();control.putString("token",token);control.putString("head",sourceHead);control.putString("case",scenario);control.putString("operation",id);control.putUuid("worker",worker.getUuid());control.put("tool",tool.encode(w.getRegistryManager()));
    CustodyJournal.write(folder.resolve("control.nbt"),control);
  }
  private void load(ServerWorld w) throws Exception {
    if(!Files.exists(folder.resolve("stopped.json")))throw new IOException("No actual first-process halt receipt");
    control=CustodyJournal.read(folder.resolve("control.nbt"));
    if(!control.getString("token").equals(token)||!control.getString("head").equals(sourceHead)||!control.getString("case").equals(scenario))throw new IOException("Native restart fixture/source identity changed");
    id=control.getString("operation");journal=new ClearingJournal(wal,(a,b)->{});producer=new ClearingHarvest(w,journal,(a,b)->{});
  }
  private void nativeBoundary(String name,boolean after) throws IOException {
    if(!phase.equals("seed")||id==null||control==null||!control.getBoolean("baseline"))return;
    lastBoundary=name+":"+after+"@"+journal.get(id).getString("phase");
    String selected=System.getenv("LV_CLEARING_RESTART_NATIVE_PHASE");if(selected!=null&&!journal.get(id).getString("phase").equals(selected))return;
    String stage=System.getenv("LV_CLEARING_RESTART_STAGE");
    if(stage==null)stage=switch(scenario){case "tool-private"->"tool-forced-proof";case "source-private"->"source-forced-proof";case "collector-private"->"collector-forced-proof";case "return-private"->"return-entity-region-force-read";default->"disabled";};
    boolean expected=!"before".equals(System.getenv("LV_CLEARING_RESTART_EDGE"));
    if(name.equals(stage)&&after==expected)halt(name,after);
  }
  private void walBoundary(String name,boolean after) throws IOException {
    if(!phase.equals("seed")||id==null||control==null||!control.getBoolean("baseline"))return;
    lastBoundary="wal-"+name+":"+after+"@"+journal.get(id).getString("phase");
    String selected=System.getenv("LV_CLEARING_RESTART_NATIVE_PHASE");if(selected!=null&&!journal.get(id).getString("phase").equals(selected))return;
    if(("wal-"+name).equals(System.getenv("LV_CLEARING_RESTART_STAGE"))&&after!= "before".equals(System.getenv("LV_CLEARING_RESTART_EDGE")))halt("wal-"+name,after);
  }
  private void halt(String boundary,boolean after) throws IOException {
    var stop=new com.google.gson.JsonObject();stop.addProperty("token",token);stop.addProperty("head",sourceHead);stop.addProperty("case",scenario);stop.addProperty("pid",ProcessHandle.current().pid());stop.addProperty("boundary",boundary);stop.addProperty("after",after);
    CustodyFile.write(folder.resolve("stopped.json"),NativeCatalog.JSON.toJson(stop).getBytes(java.nio.charset.StandardCharsets.UTF_8),CustodyFile.NONE);
    System.out.println("LV_CLEARING_RESTART_HALT_86 "+token);System.out.flush();Runtime.getRuntime().halt(86);
  }
  private Inventory physical(ServerWorld w,BlockPos at,NbtCompound image) throws IOException {
    for(var raw:image.getList("block_entities",10)){var n=(NbtCompound)raw;if(n.getInt("x")==at.getX()&&n.getInt("y")==at.getY()&&n.getInt("z")==at.getZ())return (Inventory)BlockEntity.createFromNbt(at,Blocks.BARREL.getDefaultState(),n,w.getRegistryManager());}
    throw new IOException("Actual native physical recipient is missing");
  }
  private void verify(ServerWorld w,NbtCompound r) throws Exception {
    if(!r.getString("phase").equals("done")||!r.getBoolean("toolSettled"))throw new IOException("Native operation obligations remain incomplete");
    var sourceImage=ClearingRecovery.disk(w,source);var outputImage=ClearingRecovery.disk(w,output);var collectorImage=ClearingRecovery.disk(w,collectorAt);
    var store=physical(w,output,outputImage);var collector=physical(w,collectorAt,collectorImage);
    var proof=new NbtCompound();proof.put("source",sourceImage);proof.put("output",outputImage);proof.put("collector",collectorImage);proof.put("operation",r.copy());
    if(r.getBoolean("harvested")) {
      if(!w.getBlockState(source).isAir()||!ClearingAfterimage.escrow(sourceImage).getCompound(id).equals(ClearingRecovery.sourceReceipt(source,Blocks.DIAMOND_ORE.getDefaultState(),r.getCompound("rewards"))))throw new IOException("Actual saved source/escrow proof differs");
      ClearingAfterimage.remove(sourceImage,source,NbtHelper.fromBlockState(Blocks.AIR.getDefaultState())); // Parse the actual cold native source palette.
      var loot=r.getCompound("rewards").getList("loot",10);
      for(int index=0;index<loot.size();index++) {
        var exact=ItemStack.fromNbt(w.getRegistryManager(),loot.getCompound(index)).orElseThrow();var receipt=new NbtCompound();receipt.putString("operation",id);receipt.putInt("index",index);receipt.put("payload",exact.encode(w.getRegistryManager()));
        if(!outputImage.getCompound(net.fabricmc.fabric.api.attachment.v1.AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).getCompound(id+":"+index).equals(receipt))throw new IOException("Native retained credit receipt differs");
        int copies=0;for(var inventory:List.of(store,collector))for(int slot=0;slot<inventory.size();slot++)if(ItemStack.areEqual(inventory.getStack(slot),exact))copies++;
        if(copies!=1)throw new IOException("Native physical result absent or duplicated despite retained receipt");
      }
      var actor=w.getEntity(control.getUuid("worker"));if(!(actor instanceof WorkerEntity worker))throw new IOException("Load actual native returning worker before terminal verification");
      RouteEntityIO.persistPhysical(w,worker,(a,b)->{},null);var entity=ClearingToolIssue.participant(GraveDisk.chunk(w,worker.getChunkPos(),true),worker.getUuid());proof.put("nativeWorker",entity);
      if(!entity.getCompound(ClearingToolIssue.KEY).getCompound(id+"/return").equals(r.getCompound("rewards").getCompound("toolAfter")))throw new IOException("Actual forced native return receipt differs");
      var pack=new net.minecraft.inventory.SimpleInventory(18);FactionCustody.restore(pack,entity.getCompound("living_villages:pack"),w.getRegistryManager());
      var expectedTool=ItemStack.fromNbt(w.getRegistryManager(),r.getCompound("rewards").getCompound("toolAfter")).orElseThrow();
      if(!ItemStack.areEqual(pack.getStack(r.getInt("toolSlot")),expectedTool))throw new IOException("Actual cold native returned tool is absent despite receipt");
    }else {
      if(!scenario.equals("worker-death")||!w.getBlockState(source).isOf(Blocks.DIAMOND_ORE))throw new IOException("Unharvested source/cancellation differs");
      ClearingAfterimage.remove(sourceImage,source,NbtHelper.fromBlockState(Blocks.DIAMOND_ORE.getDefaultState()));
      if(w.getEntity(control.getUuid("worker"))!=null)throw new IOException("Original native worker is still present in the death/removed fixture");
      var coldEntities=GraveDisk.chunk(w,new ChunkPos(source),true);proof.put("nativeEntities",coldEntities);
      for(var raw:coldEntities.getList("Entities",10)){var n=(NbtCompound)raw;if(n.containsUuid("UUID")&&n.getUuid("UUID").equals(control.getUuid("worker")))throw new IOException("Original worker remains in the actual native entity file");}
      var tool=ItemStack.fromNbt(w.getRegistryManager(),control.getCompound("tool")).orElseThrow();boolean found=false;for(int slot=0;slot<store.size();slot++)if(ItemStack.areEqual(store.getStack(slot),tool))found=true;
      if(!found||!outputImage.getCompound(net.fabricmc.fabric.api.attachment.v1.AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(ClearingStoreAdmission.ID).contains(id+":tool"))throw new IOException("Original-entity absence has no retained physical tool/recipient proof");
    }
    CustodyJournal.write(folder.resolve("physical-proof.nbt"),proof);
  }
}
