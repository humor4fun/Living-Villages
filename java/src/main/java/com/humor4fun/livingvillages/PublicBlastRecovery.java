package com.humor4fun.livingvillages;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.explosion.Explosion;

/** Retained native blast decisions, separate from both settlement caches and spent authority. */
public final class PublicBlastRecovery {
  private static final Map<ServerWorld,PublicBlastRecovery> QUEUES=new WeakHashMap<>();
  private static final Map<Explosion,Map<String,Boolean>> RESULTS=new WeakHashMap<>();
  private static final Map<Explosion,Map<String,String>> TOKENS=new WeakHashMap<>();
  private final Map<String,java.util.function.Consumer<Boolean>> callbacks=new HashMap<>();
  private record ReplayCell(ServerWorld world,BlockPos at,String decision,long generation) {}
  private static final ThreadLocal<ReplayCell> REPLAY=new ThreadLocal<>();
  private final Path file;
  private final ServerWorld world;
  private NbtCompound expected,attempted;
  private final LinkedHashMap<String,NbtCompound> pending=new LinkedHashMap<>();
  private boolean loaded,uncertain;
  private long sequence;
  private UUID authority=UUID.randomUUID();
  // Package-private scoped injection used by actual explosion-hook GameTests only.
  static CustodyFile.Fault spendFault=CustodyFile.NONE;
  static CustodyFile.Fault effectFault=CustodyFile.NONE;
  @FunctionalInterface interface NativeEffect {
    void apply(ServerWorld world,BlockPos at,Explosion explosion,java.util.function.BiConsumer<ItemStack,BlockPos> drops);
  }
  static final NativeEffect VANILLA_EFFECT=(w,at,explosion,drops)->w.getBlockState(at).onExploded(w,at,explosion,drops);
  static NativeEffect nativeEffect=VANILLA_EFFECT;

  private PublicBlastRecovery(ServerWorld w) {
    world=w;
    file=w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/public-blasts")
        .resolve(w.getRegistryKey().getValue().toString().replace(':','_')+".decisions.nbt");
  }
  static PublicBlastRecovery of(ServerWorld w) { return QUEUES.computeIfAbsent(w,PublicBlastRecovery::new); }
  static boolean replaying(ServerWorld w,BlockPos at) { var replay=REPLAY.get();return replay!=null&&replay.world()==w&&at.equals(replay.at()); }
  static Path file(ServerWorld w) { return of(w).file; }
  static void prepare(ServerWorld w) throws IOException { var queue=of(w);queue.load();queue.persist(); }

  private void load() throws IOException {
    if (loaded) return;
    var staged=new LinkedHashMap<>(pending);
    var ledger=PublicSpaces.ledger(world,false);var knownAuthority=ledger.queueAuthority();
    if (Files.exists(file)) {
      if(!Files.isRegularFile(file)||Files.isSymbolicLink(file)||Files.size(file)>32*1024*1024)
        throw new IOException("Pending native blast file unsupported");
      expected=NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes());
      if(expected.getInt("version")!=1 || !expected.contains("pending",10) || !expected.containsUuid("authority"))
        throw new IOException("Unsupported pending blast authority; preserve native file");
      authority=expected.getUuid("authority");
      if(knownAuthority!=null&&!knownAuthority.equals(authority))throw new IOException("Foreign pending blast companion");
      sequence=Math.max(sequence,expected.getLong("sequence"));
      var records=expected.getCompound("pending");
      var sorted=new ArrayList<>(records.getKeys());
      sorted.sort(Comparator.comparingLong(key->records.getCompound(key).getLong("sequence")));
      for(var id:sorted) {
        UUID.fromString(id);var r=records.getCompound(id);
        if(!r.contains("at",4)||!r.contains("blockEntity",10)||!r.contains("state",8)
            ||r.getString("building").isEmpty()||r.getLong("maximum")<1||r.getLong("maximum")>PublicSpaceRules.MAX
            ||r.getLong("sequence")<1)throw new IOException("Invalid retained native blast decision");
        NativeCatalog.state(r.getString("state"));Explosion.DestructionType.valueOf(r.getString("destruction"));
        pending.putIfAbsent(id,r.copy());
      }
    } else {
      if(knownAuthority!=null)throw new IOException("Known pending blast companion missing; restore original file");
      expected=image(); write(expected); // One-time legacy migration before the first token debit.
    }
    for(var e:staged.entrySet()) if(!expected.getCompound("pending").contains(e.getKey())) {
      var r=e.getValue();r.putLong("sequence",++sequence);pending.put(e.getKey(),r);
    }
    ledger.bindQueue(authority);
    loaded=true;
  }
  private NbtCompound image() {
    var root=new NbtCompound();root.putInt("version",1);root.putUuid("authority",authority);root.putLong("sequence",sequence);
    var records=new NbtCompound();pending.forEach((id,r)->records.put(id,r.copy()));root.put("pending",records);return root;
  }
  private void write(NbtCompound root) throws IOException {
    var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(root,bytes);
    CustodyFile.write(file,bytes.toByteArray(),CustodyFile.NONE);
  }
  private void persist() throws IOException {
    if (uncertain) {
      var actual=NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes());
      if(!(actual.equals(expected)||attempted!=null&&actual.equals(attempted)))
        throw new IOException("Pending blast authority changed; preserve file and repair");
      write(actual); expected=actual; uncertain=false;
    }
    if(!NbtIo.readCompressed(file,NbtSizeTracker.ofUnlimitedBytes()).equals(expected))
      throw new IOException("Pending blast file changed; preserve original decisions");
    attempted=image();
    try {write(attempted);expected=attempted;attempted=null;}
    catch(IOException|RuntimeException ex){uncertain=true;throw ex;}
  }
  private static NbtCompound blockEntity(ServerWorld w,BlockPos at) {
    var entity=w.getBlockEntity(at);
    return entity==null?new NbtCompound():entity.createNbtWithIdentifyingData(w.getRegistryManager());
  }

  /** True means protected OR paused. Only settle() may confirm a paid protection point. */
  static boolean intercept(ServerWorld w,BlockPos at,BlockState state,Explosion explosion,String building,long maximum) {
    var results=RESULTS.computeIfAbsent(explosion,e->new HashMap<>());String key=building+":"+at.asLong();
    if(results.containsKey(key)) return results.get(key);
    var queue=of(w);var tokens=TOKENS.computeIfAbsent(explosion,e->new HashMap<>());
    if(tokens.containsKey(key)) return true; // The same native callback remains one pending decision.
    String id=UUID.randomUUID().toString();tokens.put(key,id);
    queue.callbacks.put(id,result->results.put(key,result));
    try {queue.load();}catch(IOException|RuntimeException ex){
      // Retain the live decision even when independent authority cannot currently be read.
      LivingVillages.LOGGER.warn("Pending blast authority waits: {}",ex.getMessage());
    }
    var record=new NbtCompound();record.putString("building",building);record.putLong("maximum",maximum);
    var owner=sourceIdentity(w,building);if(owner!=null)record.putString("sourceOwnership",owner);
    record.putLong("at",at.asLong());record.putString("state",NativeCatalog.encode(state));record.put("blockEntity",blockEntity(w,at));
    record.putLong("sequence",++queue.sequence);record.putFloat("power",explosion.getPower());
    record.putDouble("x",explosion.getPosition().x);record.putDouble("y",explosion.getPosition().y);record.putDouble("z",explosion.getPosition().z);
    record.putString("destruction",explosion.getDestructionType().name());
    if(explosion.getEntity()!=null)record.putUuid("source",explosion.getEntity().getUuid());
    if(explosion.getCausingEntity()!=null)record.putUuid("cause",explosion.getCausingEntity().getUuid());
    queue.pending.put(id,record);
    try {
      queue.load();queue.persist();
      // Serialize each building's uncertain decisions so its last receipt cannot be overtaken.
      if(queue.pending.entrySet().stream().anyMatch(e->!e.getKey().equals(id)
          &&e.getValue().getString("building").equals(building)
          &&e.getValue().getLong("sequence")<record.getLong("sequence"))) return true;
      boolean protectedBlock=PublicSpaces.ledger(w,false).settle(building,maximum,id,spendFault);
      queue.pending.remove(id);
      try {queue.persist();}catch(IOException|RuntimeException ex){queue.pending.put(id,record);throw ex;}
      queue.callbacks.remove(id);results.put(key,protectedBlock);return protectedBlock;
    }catch(IOException|RuntimeException ex){
      LivingVillages.LOGGER.warn("Paid authored blast decision retained: {}",ex.getMessage());return true;
    }
  }

  /** Resume only original unchanged cells. Player mining/edits never acquire an armor lock. */
  static void retry(ServerWorld w) {
    var queue=of(w);
    try {
      queue.load();if(queue.pending.isEmpty())return;queue.persist();
      int budget=8;
      var ordered=new ArrayList<>(queue.pending.entrySet());
      ordered.sort(Comparator.comparingLong(e->e.getValue().getLong("sequence")));
      for(var e:ordered) {
        if(budget--<=0)break;
        var id=e.getKey();var r=e.getValue();var at=BlockPos.fromLong(r.getLong("at"));
        if(!w.isChunkLoaded(at)||FactionCustody.removalPending(w,at))continue;
        if(queue.pending.entrySet().stream().anyMatch(prior->!prior.getKey().equals(id)
            &&prior.getValue().getString("building").equals(r.getString("building"))
            &&prior.getValue().getLong("sequence")<r.getLong("sequence")))continue;
        if(id.equals(r.getString("lootOwner"))&&id.equals(r.getString("effectOwner"))
            &&(r.getBoolean("effectObserved")||r.getBoolean("effectReturned"))) {
          queue.publishDrops(w,r);queue.retire(id,r,false);continue;
        }
        boolean owned=!r.getBoolean("changed")&&sourceOwned(w,r);
        boolean unchanged=owned&&originalCell(w,at,r);
        boolean protectedBlock=false;
        if(owned&&!r.getBoolean("changed")&&effectConfirmed(w,at,id,r)) {
          // A callback may throw after the owned native transition. Reconcile its receipt,
          // never invoke the original cell effect twice.
          r.putString("lootOwner",id);queue.persist();queue.publishDrops(w,r);
        } else if(unchanged) {
          protectedBlock=PublicSpaces.ledger(w,false).settle(r.getString("building"),r.getLong("maximum"),id,spendFault);
          if(!protectedBlock) {
            queue.applyEffect(w,at,id,r);
            if(!effectConfirmed(w,at,id,r)) continue;
            r.putString("lootOwner",id);queue.persist();queue.publishDrops(w,r);
          }
        }
        // Only confirmed protection/effect, or an invalidated original cell/source, retires.
        queue.retire(id,r,protectedBlock);

      }
    }catch(IOException|RuntimeException ex){LivingVillages.LOGGER.debug("Paid blast retry waits; decisions remain pending",ex);}
  }
  private static String sourceIdentity(ServerWorld w,String building) {
    for(var te:SettlementState.get(w).towns) {
      var town=te.getAsJsonObject();
      for(var be:town.getAsJsonArray("completed")) {
        var b=be.getAsJsonObject();if(!PublicSpaces.identity(town,b).equals(building))continue;
        var identity=new com.google.gson.JsonObject();
        for(String field:List.of("name","file","x","y","z","w","h","d","layoutSeed","decorVersion","palette","sourcePalette"))
          if(b.has(field))identity.add(field,b.get(field).deepCopy());
        return identity.toString();
      }
    }
    return null;
  }
  private static boolean sourceOwned(ServerWorld w,NbtCompound r) {
    var identity=sourceIdentity(w,r.getString("building"));
    if(identity==null)return false;
    if(r.contains("sourceOwnership")) {
      var saved=com.google.gson.JsonParser.parseString(r.getString("sourceOwnership")).getAsJsonObject();
      var current=com.google.gson.JsonParser.parseString(identity).getAsJsonObject();
      // Adding a missing old-save name is the existing identity migration, not a new owner.
      if(!saved.has("name"))current.remove("name");
      if(!saved.equals(current))return false;
    }
    for(var te:SettlementState.get(w).towns) {
      var town=te.getAsJsonObject();
      for(var be:town.getAsJsonArray("completed")) {
        var b=be.getAsJsonObject();
        if(PublicSpaces.identity(town,b).equals(r.getString("building"))
            &&PublicSpaces.within(b,BlockPos.fromLong(r.getLong("at")),0)
            &&PublicSpaceRules.integer(PublicSpaceRules.armor(b),"level",0)>0
            &&PublicSpaceRules.integer(PublicSpaceRules.armor(b),"durability",0)>=r.getLong("maximum"))return true;
      }
    }
    return false;
  }
  private static boolean originalCell(ServerWorld w,BlockPos at,NbtCompound r) {
    return !r.getBoolean("changed")&&NativeCatalog.encode(w.getBlockState(at)).equals(r.getString("state"))
        &&blockEntity(w,at).equals(r.getCompound("blockEntity"));
  }
  private static boolean effectConfirmed(ServerWorld w,BlockPos at,String id,NbtCompound r) {
    if(r.getBoolean("changed")||!id.equals(r.getString("effectOwner")))return false;
    if(r.getBoolean("effectObserved"))
      return r.getLong("generation")==r.getLong("effectGeneration")
          &&NativeCatalog.encode(w.getBlockState(at)).equals(r.getString("effectState"))
          &&blockEntity(w,at).equals(r.getCompound("effectBlockEntity"));
    return r.getBoolean("effectReturned")&&r.getLong("generation")==r.getLong("effectBaseGeneration")&&originalCell(w,at,r);
  }
  private void applyEffect(ServerWorld w,BlockPos at,String id,NbtCompound r) throws IOException {
    // Keep the intent in the checked queue across the former deletion-before-callback gap.
    if(!r.contains("sourceOwnership"))r.putString("sourceOwnership",sourceIdentity(w,r.getString("building")));
    r.putString("effectOwner",id);r.putLong("effectBaseGeneration",r.getLong("generation"));
    r.putBoolean("effectObserved",false);r.putBoolean("effectReturned",false);r.remove("lootOwner");
    r.put("effectDrops",new NbtList());r.putInt("publishedDrops",0);persist();
    effectFault.at("before-native-effect");
    if(!sourceOwned(w,r)||!originalCell(w,at,r)||r.getLong("generation")!=r.getLong("effectBaseGeneration")) return;
    var cause=r.containsUuid("source")?w.getEntity(r.getUuid("source")):null;
    if(cause==null&&r.containsUuid("cause"))cause=w.getEntity(r.getUuid("cause"));
    var explosion=new Explosion(w,cause,r.getDouble("x"),r.getDouble("y"),r.getDouble("z"),r.getFloat("power"),false,
        Explosion.DestructionType.valueOf(r.getString("destruction")));
    REPLAY.set(new ReplayCell(w,at,id,r.getLong("generation")));
    try {
      nativeEffect.apply(w,at,explosion,(stack,p)->{
        if(stack.isEmpty())return;
        var drop=new NbtCompound();drop.putLong("at",p.asLong());drop.put("stack",stack.copy().encode(w.getRegistryManager()));
        r.getList("effectDrops",10).add(drop);
        try{persist();}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}
      });
      r.putBoolean("effectReturned",true);r.putString("lootOwner",id);persist();
    } finally {REPLAY.remove();}
    effectFault.at("after-native-effect");
  }
  private void publishDrops(ServerWorld w,NbtCompound r) throws IOException {
    var drops=r.getList("effectDrops",10);String decision=r.getString("effectOwner");
    for(int i=0;i<drops.size();i++) {
      var drop=drops.getCompound(i);
      if(i<r.getInt("publishedDrops")&&!drop.contains("publication"))
        throw new IOException("Legacy numeric-only queued drop prefix has no native receipt; preserve payload and reconcile original native item evidence");
      PublicDropPublication.publish(w,authority,decision,i,drop,this::persist);
      // Cursor is bookkeeping AFTER a typed, durable native publication receipt.
      r.putInt("publishedDrops",Math.max(r.getInt("publishedDrops"),i+1));persist();
    }
  }

  static boolean publicationCommitted(ServerWorld w,UUID authority,String decision,int index,NbtCompound drop) throws IOException {
    var queue=of(w);queue.load();if(!queue.authority.equals(authority)||index<0)return false;
    var records=queue.expected.getCompound("pending");if(!records.contains(decision))return false;
    var drops=records.getCompound(decision).getList("effectDrops",10);if(index>=drops.size())return false;
    var saved=drops.getCompound(index);if(!saved.contains("publication"))return false;
    var publication=saved.getCompound("publication");PublicDropPublication.validate(publication,authority,decision,index,saved);
    return publication.getString("phase").equals("released")&&publication.equals(drop.getCompound("publication"));
  }

  /** Item consumers consult only the checked committed queue image, never attempted phases. */
  static boolean dropReleased(ServerWorld w,UUID authority,String decision,int index,
      net.minecraft.entity.ItemEntity item,String lease) throws IOException {
    var queue=of(w);queue.load();
    if(!queue.authority.equals(authority)||index<0)throw new IOException("Foreign queued publication authority");
    var records=queue.expected.getCompound("pending");
    if(!records.contains(decision))return item.getCommandTags().contains(PublicDropPublication.RELEASED);
    var record=records.getCompound(decision);var drops=record.getList("effectDrops",10);
    if(index>=drops.size())throw new IOException("Queued publication index unavailable");
    var drop=drops.getCompound(index);if(!drop.contains("publication"))return false;
    var publication=drop.getCompound("publication");PublicDropPublication.validate(publication,authority,decision,index,drop);
    if(item.getClass()!=net.minecraft.entity.ItemEntity.class||!publication.getUuid("entity").equals(item.getUuid())
        ||!lease.equals(PublicDropPublication.lease(authority,decision,index,item.getUuid()))
        ||!ItemStack.areEqual(item.getStack(),PublicDropPublication.payload(w,drop)))
      throw new IOException("Foreign queued item identity or native components");
    return publication.getString("phase").equals("released");
  }

  private void retire(String id,NbtCompound r,boolean protectedBlock) throws IOException {
    for(var element:r.getList("effectDrops",10)) {
      var drop=(NbtCompound)element;
      if(drop.contains("publication")&&!drop.getCompound("publication").getString("phase").equals("released"))
        throw new IOException("Native queued drop remains owned; keep decision until publication reconciles");
    }
    pending.remove(id);
    try{persist();}catch(IOException|RuntimeException ex){pending.put(id,r);throw ex;}
    var callback=callbacks.remove(id);if(callback!=null)callback.accept(protectedBlock);
  }

  /** Successful native mutations invalidate the original cell, even if a same-material block returns. */
  public static void changed(ServerWorld w,BlockPos at) {
    var queue=QUEUES.get(w);if(queue==null||!queue.loaded||queue.pending.isEmpty())return;
    boolean touched=false;
    for(var e:queue.pending.entrySet()) {
      var r=e.getValue();if(r.getLong("at")!=at.asLong())continue;
      touched=true;long before=r.getLong("generation");r.putLong("generation",before+1);
      var replay=REPLAY.get();
      boolean own=replay!=null&&replay.world()==w&&replay.at().equals(at)&&replay.decision().equals(e.getKey())
          &&r.getString("effectOwner").equals(e.getKey())&&replay.generation()==before&&!r.getBoolean("effectObserved");
      if(own) {
        try {
          r.putBoolean("effectObserved",true);r.putString("lootOwner",e.getKey());r.putLong("effectGeneration",before+1);
          r.putString("effectState",NativeCatalog.encode(w.getBlockState(at)));r.put("effectBlockEntity",blockEntity(w,at));
        }catch(RuntimeException ex){r.putBoolean("changed",true);}
      }else r.putBoolean("changed",true);
    }
    if(touched)try{queue.persist();}catch(IOException|RuntimeException ex){
      LivingVillages.LOGGER.warn("Native blast cell generation retained in memory; decision save waits: {}",ex.getMessage());
    }
  }

  static void stopped(net.minecraft.server.MinecraftServer server) {
    QUEUES.keySet().removeIf(w->w.getServer()==server);
  }
  static void reload(ServerWorld w) { QUEUES.remove(w); }
  static int pending(ServerWorld w) { return of(w).pending.size(); }
}
