package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;

/** Native moat scheduler. WAL authority is independent of settlement JSON. */
final class NativeMoats {
  private static final Map<ServerWorld,State> STATES=new WeakHashMap<>();
  private static final Map<ServerWorld,String> FAILED=new WeakHashMap<>();
  private static final Set<ServerWorld> BUSY=Collections.newSetFromMap(new WeakHashMap<>());
  static final class State {
    final Path file;final CustodyJournal buckets;NbtCompound root;boolean failed;
    State(Path directory)throws IOException{
      CustodyJournal.createDirectoriesChecked(directory);
      file=directory.resolve("operations.nbt");var marker=directory.resolve("operations.initialized");
      if(!Files.exists(file)){
        if(Files.exists(marker))throw new IOException("Missing moat WAL; restore coherent backup");
        try(var ch=FileChannel.open(marker,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){ch.force(true);}
        CustodyJournal.forceDirectory(directory);
        root=new NbtCompound();root.putInt("version",1);root.putLong("next",1);root.put("operations",new NbtCompound());
        CustodyJournal.write(file,root);
      }else if(!Files.exists(marker))throw new IOException("Missing moat initialization marker; preserve WAL");
      root=CustodyJournal.read(file);
      if(!root.contains("version",3)||root.getInt("version")!=1||!root.contains("operations",10)||!root.contains("next",4)||root.getLong("next")<1)
        throw new IOException("Unsupported moat WAL; preserve records");
      if(root.getCompound("operations").getSize()>256)throw new IOException("Moat operation capacity exceeded");
      for(var key:root.getCompound("operations").getKeys()){
        validate(root.getCompound("operations").getCompound(key));
        if(!key.equals(root.getCompound("operations").getCompound(key).getString("id")))throw new IOException("Moat operation key mismatch");
      }
      buckets=new CustodyJournal(directory.resolve("buckets.nbt"));
      var referenced=new HashSet<String>();
      for(var key:root.getCompound("operations").getKeys())for(var e:root.getCompound("operations").getCompound(key).getList("buckets",10))referenced.add(((NbtCompound)e).getString("id"));
      for(var id:new ArrayList<>(buckets.reservations()))if(!referenced.contains(id))buckets.retire(id);
      for(var id:buckets.ids())if(!referenced.contains(id))throw new IOException("Orphan native moat custody; preserve both journals and chunks");
    }
    void commit(NbtCompound next)throws IOException{
      if(failed)throw new IOException("Moat writer uncertain; restart after repairing storage");
      try{
        if(!CustodyJournal.read(file).equals(root))throw new IOException("Moat WAL changed outside its owner");
        CustodyJournal.write(file,next);root=next.copy();
      }catch(IOException|RuntimeException ex){failed=true;throw ex;}
    }
    void save(NbtCompound operation)throws IOException{
      validate(operation);var next=root.copy();next.getCompound("operations").put(operation.getString("id"),operation.copy());commit(next);
    }
    String issue()throws IOException{
      long n=root.getLong("next");if(n==Long.MAX_VALUE)throw new IOException("Moat issuance exhausted");
      var next=root.copy();next.putLong("next",n+1);commit(next);return "moat:"+n;
    }
  }

  static void validate(NbtCompound o)throws IOException{
    if(o.getInt("version")!=1||!o.getString("id").matches("moat:[1-9][0-9]*")
        ||!Set.of("payment","fill","paid","drain","refund","done","cancel").contains(o.getString("phase"))
        ||!o.contains("buckets",9)||!o.contains("claim",10)||!o.containsUuid("staff")||!o.contains("town",8)
        ||!o.contains("source",4)||!o.contains("collector",4))
      throw new IOException("Unsupported moat operation; preserve WAL");
    var claim=MoatClaims.decode(o.getCompound("claim"));
    MoatClaims.Mode mode;
    try{mode=MoatClaims.Mode.valueOf(o.getString("mode"));}catch(IllegalArgumentException ex){throw new IOException("Invalid moat mode",ex);}
    if(mode==MoatClaims.Mode.DRY||o.getList("buckets",10).size()!=MoatClaims.cost(mode,claim.cells().size()))
      throw new IOException("Moat payment count mismatch");
    var ids=new HashSet<String>();
    for(var e:o.getList("buckets",10)){
      var n=(NbtCompound)e;
      if(!ids.add(n.getString("id"))||!n.getString("id").matches("issued:[1-9][0-9]*")||!n.contains("intent",10))
        throw new IOException("Invalid moat bucket issuance");
      NativeCustody.require(n.getCompound("intent"));
    }
  }

  static State state(ServerWorld w)throws IOException{
    if(FAILED.containsKey(w))throw new IOException(FAILED.get(w));
    if(STATES.containsKey(w))return STATES.get(w);
    var dimension=w.getRegistryKey().getValue();
    var s=new State(w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/moats")
        .resolve(dimension.getNamespace()).resolve(dimension.getPath()));
    STATES.put(w,s);return s;
  }

  static NbtCompound current(State s,String claim){
    for(var key:s.root.getCompound("operations").getKeys()){
      var o=s.root.getCompound("operations").getCompound(key);
      if(MoatClaims.decode(o.getCompound("claim")).id().equals(claim)&&!o.getString("phase").equals("done"))return o.copy();
    }
    return null;
  }

  private static void ready(ServerWorld w,JsonObject town,UUID staff,MoatClaims.Claim claim,BlockPos source,BlockPos collector){
    NativeFactions.requireFriendly(town);
    if(!town.has("builder")||!town.get("builder").getAsString().equals(staff.toString()))
      throw new IllegalArgumentException("Return the assigned village builder before moat work");
    var builder=w.getEntity(staff);
    if(builder==null||!builder.isAlive()||builder.getBlockPos().getSquaredDistance(claim.origin())>96*96)
      throw new IllegalArgumentException("Load the living village builder within 96 blocks of the basin");
    if(town.has("job")&&Set.of("walking","building","finishing","stocking").contains(town.getAsJsonObject("job").get("phase").getAsString()))
      throw new IllegalArgumentException("Let the builder finish saved construction first");
    for(var at:List.of(source,collector)){
      NativeStoreCustody.slots(w,at); // intact physical chest/barrel tools, original incarnation checked by adapter
      if(at.getSquaredDistance(claim.origin())>96*96)throw new IllegalArgumentException("Supply and refund stores must be within 96 blocks of the basin");
      boolean accessible=false;
      for(var d:List.of(net.minecraft.util.math.Direction.NORTH,net.minecraft.util.math.Direction.SOUTH,net.minecraft.util.math.Direction.EAST,net.minecraft.util.math.Direction.WEST)){
        var side=at.offset(d);
        if(w.isChunkLoaded(side)&&w.getBlockState(side).isAir()&&w.getBlockState(side.up()).isAir()
            &&w.getBlockState(side.down()).isSolidBlock(w,side.down()))accessible=true;
      }
      if(!accessible)throw new IllegalArgumentException("Store needs a clear standing space at "+at.toShortString());
    }
  }

  static void request(ServerPlayerEntity player,JsonObject town,int building,MoatClaims.Mode mode,BlockPos source,BlockPos collector){
    var w=player.getServerWorld();
    if(!BUSY.add(w))throw new IllegalArgumentException("Another moat request is in progress; refresh controls");
    try{
      NativeFactions.requireFriendly(town);
      var buildings=town.getAsJsonArray("completed");
      if(building<1||building>buildings.size())throw new IllegalArgumentException("Open current settlement moat controls again");
      var claim=MoatControls.resolve(w,town,buildings.get(building-1).getAsJsonObject());
      if(claim==null)throw new IllegalArgumentException("Exact saved basin unavailable; legacy migration must retain the original layout");
      var s=state(w);var existing=current(s,claim.id());
      if(mode==MoatClaims.Mode.DRY){
        if(existing==null){player.sendMessage(net.minecraft.text.Text.literal("Dry mode is free. No paid fill exists; foreign and legacy fluid is untouched."),false);return;}
        if(!Set.of("drain","refund","cancel").contains(existing.getString("phase"))){
          existing.putString("phase",existing.getString("phase").equals("payment")?"cancel":"drain");s.save(existing);
        }
        return;
      }
      if(existing!=null)throw new IllegalArgumentException("Choose dry and collect the previous fill refund before changing fluid");
      if(!town.has("builder"))throw new IllegalArgumentException("Load the assigned village builder before moat work");
      UUID staff=UUID.fromString(town.get("builder").getAsString());
      ready(w,town,staff,claim,source,collector);MoatWorld.inspect(w,claim);
      var custody=new MoatBucketCustody(w,s.buckets);
      String id=s.issue();
      var buckets=custody.prepare(source,collector,mode,claim.cells().size());
      var o=new NbtCompound();o.putInt("version",1);o.putString("id",id);o.putString("phase","payment");
      o.putString("mode",mode.name());o.putString("town",town.get("id").getAsString());o.putUuid("staff",staff);
      o.putLong("source",source.asLong());o.putLong("collector",collector.asLong());
      o.put("claim",MoatClaims.encode(claim));o.put("buckets",buckets);s.save(o);
      custody.begin(buckets); // fresh request ONLY; never called by restart/tick recovery
      player.sendMessage(net.minecraft.text.Text.literal("Moat payment prepared: "+buckets.size()+" exact filled native vessels held; no empty buckets issued."),false);
    }catch(IOException ex){FAILED.put(w,ex.getMessage());throw new IllegalArgumentException("Moat IO uncertain: "+ex.getMessage()+"; preserve WAL/chunks and restart after repair",ex);}
    finally{BUSY.remove(w);}
  }

  static void advance(ServerWorld w,State s,NbtCompound o)throws IOException{
    var custody=new MoatBucketCustody(w,s.buckets);var buckets=o.getList("buckets",10);
    var claim=MoatClaims.decode(o.getCompound("claim"));String id=o.getString("id"),phase=o.getString("phase");
    o.remove("reason");
    switch(phase){
      case "payment"->{o.putString("phase",custody.owned(buckets)?"fill":"cancel");s.save(o);}
      case "fill"->{
        var town=SettlementState.get(w).towns.asList().stream().map(com.google.gson.JsonElement::getAsJsonObject)
            .filter(t->t.get("id").getAsString().equals(o.getString("town"))).findFirst().orElseThrow(()->new IllegalArgumentException("Load the original settlement and builder"));
        ready(w,town,o.getUuid("staff"),claim,BlockPos.fromLong(o.getLong("source")),BlockPos.fromLong(o.getLong("collector")));
        if(MoatWorld.apply(w,id,claim,MoatClaims.Mode.valueOf(o.getString("mode")),false,(n,a)->{})){o.putString("phase","paid");s.save(o);}
      }
      case "drain"->{if(MoatWorld.apply(w,id,claim,MoatClaims.Mode.valueOf(o.getString("mode")),true,(n,a)->{})){o.putString("phase","refund");s.save(o);}}
      case "refund","cancel"->{if(custody.refund(buckets,phase.equals("cancel"),o.contains("recoveryStore",4)?BlockPos.fromLong(o.getLong("recoveryStore")):null)){o.putString("phase","done");s.save(o);}}
      case "done"->{
        custody.retire(buckets);MoatWorld.retire(w,id,claim);
        var next=s.root.copy();next.getCompound("operations").remove(id);s.commit(next);
      }
      case "paid"->MoatWorld.maintain(w,claim); // schedule real native fluid; never refill player edits
      default->throw new IOException("Unsupported moat phase");
    }
  }

  static void recoveryStore(ServerPlayerEntity player,JsonObject town,int building,BlockPos at){
    var w=player.getServerWorld();
    if(!BUSY.add(w))throw new IllegalArgumentException("Another moat request is in progress");
    try{
      NativeFactions.requireFriendly(town);
      if(building<1||building>town.getAsJsonArray("completed").size())throw new IllegalArgumentException("Choose a listed building number");
      var claim=MoatControls.resolve(w,town,town.getAsJsonArray("completed").get(building-1).getAsJsonObject());
      if(claim==null)throw new IllegalArgumentException("No saved managed basin");
      var s=state(w);var o=current(s,claim.id());
      if(o==null||!Set.of("cancel","drain","refund").contains(o.getString("phase")))
        throw new IllegalArgumentException("Choose dry first, then redirect retained refund vessels");
      if(at.getSquaredDistance(claim.origin())>96*96)throw new IllegalArgumentException("Recovery store must be within 96 blocks of basin");
      NativeStoreCustody.slots(w,at);o.putLong("recoveryStore",at.asLong());s.save(o);
      player.sendMessage(net.minecraft.text.Text.literal("Recovery store saved. Previously admitted refunds will not replay; load any original receipt chunk if requested."),false);
    }catch(IOException ex){FAILED.put(w,ex.getMessage());throw new IllegalArgumentException("Moat recovery IO uncertain; preserve journals and restart after repair",ex);}
    finally{BUSY.remove(w);}
  }

  static String status(ServerWorld w,MoatClaims.Claim claim){
    if(FAILED.containsKey(w))return "IO recovery: "+FAILED.get(w);
    try{var o=current(state(w),claim.id());return o==null?"No paid fill":o.getString("phase")+(o.contains("reason")?": "+o.getString("reason"):"");}
    catch(IOException ex){return "Moat WAL unavailable: "+ex.getMessage();}
  }

  static List<MoatClaims.CellProblem> problems(ServerWorld w,MoatClaims.Claim claim){
    try{var o=current(state(w),claim.id());return MoatWorld.problems(w,claim,o==null?"":o.getString("id"));}
    catch(IOException ex){throw new IllegalArgumentException("Moat journal unavailable: "+ex.getMessage(),ex);}
  }

  static void initialize(){ServerTickEvents.END_WORLD_TICK.register(w->{
    if(w.getTime()%20!=0||FAILED.containsKey(w)||!BUSY.add(w))return;
    try{
      var s=state(w);
      for(var key:s.root.getCompound("operations").getKeys()){
        var o=s.root.getCompound("operations").getCompound(key).copy();
        try{
          boolean reason=o.contains("reason");advance(w,s,o);
          if(reason&&!o.contains("reason")&&s.root.getCompound("operations").contains(key))s.save(o);
        }
        catch(IllegalArgumentException ex){if(!ex.getMessage().equals(s.root.getCompound("operations").getCompound(key).getString("reason"))){o.putString("reason",ex.getMessage());s.save(o);}}
      }
    }catch(IOException|RuntimeException ex){FAILED.put(w,ex.getMessage());LivingVillages.LOGGER.error("Moat recovery stopped; preserve journals and chunks",ex);}
    finally{BUSY.remove(w);}
  });}
  private NativeMoats(){}
}
