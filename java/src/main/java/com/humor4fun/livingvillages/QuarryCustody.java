package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.ChunkSerializer;

/** Quarry adapter for the checked issuance/WAL protocol. Controller NBT is never loot authority. */
final class QuarryCustody {
  static final String RECEIPTS_ID="living_villages:quarry_receipts";
  static final AttachmentType<NbtCompound> RECEIPTS=AttachmentRegistry.createPersistent(Identifier.of(RECEIPTS_ID),NbtCompound.CODEC);
  static final AttachmentType<NbtCompound> IDENTITY=AttachmentRegistry.createPersistent(Identifier.of("living_villages:quarry_identity"),NbtCompound.CODEC);
  private static final Map<ServerWorld,QuarryCustody> INSTANCES=new WeakHashMap<>();
  private static final Map<ServerWorld,Map<BlockPos,QuarryCustody>> TESTS=new WeakHashMap<>();
  final ServerWorld world;
  final CustodyJournal journal;
  final CustodyJournal.IOHook hook;
  static void initialize() {}
  QuarryCustody(ServerWorld w,CustodyJournal journal,CustodyJournal.IOHook hook) {
    this.world=w;this.journal=journal;this.hook=hook;
    journal.observe((id,r)->ClerkSources.quarry(w,id,r));
    for(String id:journal.ids()){var r=journal.get(id);require(r);if(!NativeCustody.terminal(r))payload(r);}
    // This private journal has no external order JSON. A reservation without an
    // extract record cannot have debited anything under NativeCustody.begin.
    try {for(String id:journal.reservations())journal.retire(id);}catch(IOException ex){throw new IllegalStateException("Quarry issuance cleanup failed; preserve WAL",ex);}
  }
  static void installForTest(ServerWorld w,BlockPos at,QuarryCustody value) { TESTS.computeIfAbsent(w,key->new HashMap<>()).put(at,value); }
  static QuarryCustody get(ServerWorld w,MachineBlockEntity m) throws IOException { var value=TESTS.getOrDefault(w,Map.of()).get(m.getPos());return value==null?get(w):value; }
  static QuarryCustody get(ServerWorld w) throws IOException {
    var old=INSTANCES.get(w);if(old!=null)return old;
    var dimension=w.getRegistryKey().getValue();
    var path=w.getServer().getSavePath(WorldSavePath.ROOT).resolve("living_villages/quarry-custody").resolve(dimension.getNamespace()).resolve(dimension.getPath()+".nbt");
    var value=new QuarryCustody(w,new CustodyJournal(path),(name,after)->{});INSTANCES.put(w,value);return value;
  }
  static UUID identity(BlockEntity e) {
    var target=(AttachmentTarget)e;var value=target.getAttached(IDENTITY);
    if(value==null) {value=new NbtCompound();value.putUuid("id",UUID.randomUUID());target.setAttached(IDENTITY,value);e.markDirty();}
    if(!value.containsUuid("id"))throw new IllegalStateException("Unknown quarry/store identity; preserve native metadata");
    return value.getUuid("id");
  }
  static NbtCompound address(BlockPos at,UUID identity) {
    var a=new NbtCompound();a.putLong("pos",at.asLong());a.putUuid("store",identity);a.putInt("slot",0);return a;
  }
  static void require(NbtCompound r) {
    NativeCustody.require(r);
    var q=r.getCompound("quarry");
    if(q.getInt("version")!=2||!q.contains("controller",4)||!q.containsUuid("identity")||!q.contains("beforeBlock",10)||!q.contains("fuelBefore",10)||!q.contains("fuelAfter",10)||!q.contains("cursor",3)||!q.contains("energyBefore",3)||!q.contains("energyAfter",3))throw new IllegalStateException("Unknown quarry WAL metadata; preserve original bytes");
    if(!r.getCompound("source").getUuid("store").equals(q.getUuid("identity"))||!q.contains("outputs",9)||q.getInt("cursor")<0||q.getInt("energyBefore")<0||q.getInt("energyAfter")<0)throw new IllegalStateException("Invalid quarry debit plan; preserve WAL");
    if(!NativeCustody.terminal(r)&&!r.getCompound("payload").contains("stacks",9))throw new IllegalStateException("Unknown quarry native payload; preserve original bytes");
  }
  List<ItemStack> payload(NbtCompound r) {
    var result=new ArrayList<ItemStack>();
    for(var e:r.getCompound("payload").getList("stacks",10)) {
      var raw=(NbtCompound)e;var stack=ItemStack.fromNbt(world.getRegistryManager(),raw).orElseThrow(()->new IllegalStateException("Unsupported native loot; preserve WAL"));
      if(stack.isEmpty()||stack.getCount()>stack.getMaxCount()||!stack.encode(world.getRegistryManager()).equals(raw))throw new IllegalStateException("Unknown native loot bytes; preserve WAL without reconstruction");
      result.add(stack);
    }
    if(result.size()>54)throw new IllegalStateException("Quarry payload budget exceeded");
    int[] counts=new int[result.size()];var destinations=new HashSet<Long>();
    for(var part:parts(r)) {
      if(!destinations.add(part.getCompound("address").getLong("pos")))throw new IllegalStateException("Duplicate physical quarry output");
      for(var e:part.getList("allocations",10)){var a=(NbtCompound)e;int index=a.getInt("index"),count=a.getInt("count");if(index<0||index>=counts.length||count<1||count>result.get(index).getCount())throw new IllegalStateException("Invalid quarry allocation");counts[index]+=count;}
    }
    for(int i=0;i<counts.length;i++)if(counts[i]!=result.get(i).getCount())throw new IllegalStateException("Quarry allocation does not conserve exact native payload; preserve WAL");
    return result;
  }
  List<NbtCompound> parts(NbtCompound r) {
    var rows=r.getCompound("quarry").getList("outputs",10);
    if(rows.isEmpty()||rows.size()>2)throw new IllegalStateException("Unknown quarry output plan; preserve WAL");
    var result=new ArrayList<NbtCompound>();for(var e:rows){var part=(NbtCompound)e;NativeCustody.requireAddress(part.getCompound("address"));result.add(part);}return result;
  }
  List<ItemStack> portion(NbtCompound r,NbtCompound part) {
    var all=payload(r);var result=new ArrayList<ItemStack>();
    for(var e:part.getList("allocations",10)){var a=(NbtCompound)e;int index=a.getInt("index"),count=a.getInt("count");if(index<0||index>=all.size()||count<1||count>all.get(index).getCount())throw new IllegalStateException("Invalid quarry native allocation; preserve WAL");result.add(all.get(index).copyWithCount(count));}return result;
  }
  NbtCompound receipts(BlockPos at) {
    if(!world.isChunkLoaded(at))throw new IllegalArgumentException("Load original quarry receipt chunk "+at.toShortString());
    var r=((AttachmentTarget)world.getWorldChunk(at)).getAttached(RECEIPTS);return r==null?new NbtCompound():r;
  }
  void setReceipts(BlockPos at,NbtCompound r) {((AttachmentTarget)world.getWorldChunk(at)).setAttached(RECEIPTS,r);world.getWorldChunk(at).setNeedsSaving(true);}
  String key(String id,String side) {return id+"/"+side;}
  boolean has(String id,String side,NbtCompound a) {
    var all=receipts(BlockPos.fromLong(a.getLong("pos")));var key=key(id,side);
    if(!all.contains(key))return false;
    if(!all.getCompound(key).equals(a))throw new IllegalStateException("Quarry receipt mismatch; preserve WAL and chunk");
    return true;
  }
  void mark(String id,String side,NbtCompound a) {
    var at=BlockPos.fromLong(a.getLong("pos"));var all=receipts(at).copy();all.put(key(id,side),a.copy());
    if(all.getSize()>4*CustodyJournal.LIMIT)throw new IllegalStateException("Quarry receipt budget full");setReceipts(at,all);
  }
  NbtCompound controllerAddress(NbtCompound r) {var q=r.getCompound("quarry");return address(BlockPos.fromLong(q.getLong("controller")),q.getUuid("identity"));}
  MachineBlockEntity controller(NbtCompound r) {
    var a=controllerAddress(r);var at=BlockPos.fromLong(a.getLong("pos"));
    if(!world.isChunkLoaded(at)||!(world.getBlockEntity(at) instanceof MachineBlockEntity m)||!m.getCachedState().isOf(VillageBlocks.QUARRY)||!identity(m).equals(a.getUuid("store")))throw new IllegalArgumentException("Restore/load original quarry controller; exact native harvest remains in WAL");return m;
  }
  NativeStoreCustody.Slot output(NbtCompound a) {
    var at=BlockPos.fromLong(a.getLong("pos"));
    for(var slot:NativeStoreCustody.slots(world,at))if(slot.entity().getPos().equals(at)&&identity(slot.entity()).equals(a.getUuid("store")))return slot;
    throw new IllegalArgumentException("Restore original output half; replacement store cannot receive retained harvest");
  }
  void proveReceipt(String id,String side,NbtCompound a) throws IOException {
    if(!has(id,side,a))throw new IOException("Quarry receipt absent");
    var at=BlockPos.fromLong(a.getLong("pos"));var saved=NativeStoreCustody.persist(world,at,(name,after)->hook.boundary(side+"/"+name,after));
    if(!saved.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).getCompound(RECEIPTS_ID).getCompound(key(id,side)).equals(a))throw new IOException("Quarry receipt not co-saved with native state");
  }
  static NbtCompound fuel(MachineBlockEntity m,net.minecraft.registry.RegistryWrapper.WrapperLookup lookup) {
    var slots=net.minecraft.util.collection.DefaultedList.ofSize(9,ItemStack.EMPTY);for(int i=0;i<9;i++)slots.set(i,m.getStack(i).copy());var n=new NbtCompound();Inventories.writeNbt(n,slots,lookup);return n;
  }
  void controllerDebit(String id,NbtCompound r) throws IOException {
    var m=controller(r);var a=controllerAddress(r);var q=r.getCompound("quarry");
    if(!has(id,"controller",a)) {
      if(m.cursor!=q.getInt("cursor")||m.energy!=q.getInt("energyBefore")||!fuel(m,world.getRegistryManager()).equals(q.getCompound("fuelBefore")))throw new IllegalArgumentException("Quarry fuel/progress changed before checked debit; preserve native supplies and WAL");
      var next=net.minecraft.util.collection.DefaultedList.ofSize(9,ItemStack.EMPTY);Inventories.readNbt(q.getCompound("fuelAfter"),next,world.getRegistryManager());
      var roundTrip=new NbtCompound();Inventories.writeNbt(roundTrip,next,world.getRegistryManager());
      if(!roundTrip.equals(q.getCompound("fuelAfter")))throw new IllegalStateException("Unknown native fuel bytes; preserve WAL without guessing debit");
      // One synchronous mutation+receipt before any IO boundary. Bits never enter this plan.
      for(int i=0;i<9;i++)m.setStack(i,next.get(i));m.energy=q.getInt("energyAfter");m.cursor=q.getInt("cursor")+1;
      mark(id,"controller",a);m.markDirty();
    }
    proveReceipt(id,"controller",a);
  }
  String active(MachineBlockEntity m) {
    String found=null;
    for(String id:journal.ids()) {
      var r=journal.get(id);require(r);var q=r.getCompound("quarry");
      if(q.getLong("controller")==m.getPos().asLong()) {
        if(!q.getUuid("identity").equals(identity(m)))throw new IllegalArgumentException("Original quarry identity missing/replaced; preserve retained WAL and controller bytes");
        if(found!=null)throw new IllegalStateException("Multiple quarry operations; preserve WAL");found=id;
      }
    }
    return found;
  }
  boolean resume(MachineBlockEntity m) throws IOException {
    String id=active(m);if(id==null)return false;
    var r=journal.get(id);require(r);if(!NativeCustody.terminal(r))payload(r);var adapter=new Adapter(id);
    if(NativeCustody.terminal(r)) {retire(id,r);m.liftTicks=-1;m.clearQuarryProjection();return true;}
    var source=BlockPos.fromLong(r.getCompound("source").getLong("pos"));m.drillAt=source;
    m.harvestedBlock=NbtHelper.toBlockState(world.getRegistryManager().getWrapperOrThrow(RegistryKeys.BLOCK),r.getCompound("quarry").getCompound("beforeBlock"));
    m.quarryOutput(BlockPos.fromLong(r.getCompound("destination").getLong("pos")));
    if(r.getString("phase").equals("owned")) {
      if(!m.quarryFrameReady(world)){m.status="Repair/load saved quarry frame; retained harvest stays private";return true;}
      if(m.liftTicks<0){m.liftTicks=0;return true;}m.liftTicks=5;
    }
    NativeCustody.recover(id,r,false,journal::put,adapter);
    r=journal.get(id);
    if(r.getString("phase").equals("admit"))NativeCustody.recover(id,r,false,journal::put,adapter);
    r=journal.get(id);
    if(NativeCustody.terminal(r)){retire(id,r);m.liftTicks=-1;m.clearQuarryProjection();}
    else {m.liftTicks=0;m.status="Checked native harvest retained · "+r.getString("phase");}
    return true;
  }
  void begin(MachineBlockEntity m,BlockPos target,BlockState block,List<ItemStack> drops,BlockPos destination,NbtCompound fuelAfter,int afterEnergy) throws IOException {
    if(active(m)!=null)throw new IllegalStateException("Finish retained harvest first");
    var physical=NativeStoreCustody.slots(world,destination).stream().filter(slot->slot.index()==0).toList();
    var outputs=new NbtList();var remaining=drops.stream().map(ItemStack::copy).toList();
    for(var slot:physical) {
      var staged=new SimpleInventory(27);for(int i=0;i<27;i++)staged.setStack(i,slot.inventory().getStack(i).copy());
      var allocations=new NbtList();
      for(int index=0;index<remaining.size();index++) {
        var item=remaining.get(index);if(item.isEmpty())continue;int capacity=0;
        for(int n=0;n<27;n++){var old=staged.getStack(n);if(old.isEmpty()||ItemStack.areItemsAndComponentsEqual(old,item))capacity+=Math.max(0,Math.min(item.getMaxCount(),staged.getMaxCount(item))-(old.isEmpty()?0:old.getCount()));}
        int count=Math.min(item.getCount(),capacity);if(count==0)continue;
        if(!NativeInventories.add(staged,List.of(item.copyWithCount(count))))throw new IllegalStateException("Native split capacity changed");
        var a=new NbtCompound();a.putInt("index",index);a.putInt("count",count);allocations.add(a);item.decrement(count);
      }
      if(!allocations.isEmpty()||drops.isEmpty()&&outputs.isEmpty()){var part=new NbtCompound();part.put("address",address(slot.entity().getPos(),identity(slot.entity())));part.put("allocations",allocations);outputs.add(part);}
    }
    if(remaining.stream().anyMatch(item->!item.isEmpty())||outputs.isEmpty())throw new IllegalArgumentException("Output storage full; free compatible native capacity");
    var q=new NbtCompound();q.putInt("version",2);q.put("outputs",outputs);q.putLong("controller",m.getPos().asLong());q.putUuid("identity",identity(m));q.put("beforeBlock",NbtHelper.fromBlockState(block));q.putInt("cursor",m.cursor);q.putInt("energyBefore",m.energy);q.putInt("energyAfter",afterEnergy);q.put("fuelBefore",fuel(m,world.getRegistryManager()));q.put("fuelAfter",fuelAfter.copy());
    var payload=new NbtCompound();var stacks=new NbtList();for(var item:drops)stacks.add(item.encode(world.getRegistryManager()));payload.put("stacks",stacks);
    var r=NativeCustody.prepared(address(target,identity(m)),((NbtCompound)outputs.get(0)).getCompound("address"),payload);r.put("quarry",q);require(r);payload(r);
    try{for(var entity:world.iterateEntities())if(entity instanceof WorkerEntity worker&&worker.role().equals("quarry_operator")&&worker.work.contains("site")&&worker.work.getLong("site")==m.getPos().asLong()){r.putString("clerkTown",worker.settlement());break;}}catch(RuntimeException ignored){}
    // Persist identities without debiting fuel/terrain. All future intent is issued, never guessed.
    NativeStoreCustody.persist(world,m.getPos());for(var part:parts(r))NativeStoreCustody.persist(world,BlockPos.fromLong(part.getCompound("address").getLong("pos")));NativeStoreCustody.persist(world,target);
    String id=journal.issue();NativeCustody.begin(id,r,journal::put,new Adapter(id));
    NativeCustody.recover(id,journal.get(id),false,journal::put,new Adapter(id));
    m.liftTicks=0;m.quarryOutput(BlockPos.fromLong(r.getCompound("destination").getLong("pos")));m.harvestedBlock=block;m.drillAt=target;
  }
  final class Adapter implements NativeCustody.Adapter {
    final String id;Adapter(String id){this.id=id;}
    public boolean receipt(NbtCompound r,String side){
      if(!side.equals("admission"))return has(id,side,r.getCompound(side));
      var parts=parts(r);for(int i=0;i<parts.size();i++)if(!has(id,"admission"+i,parts.get(i).getCompound("address")))return false;return true;
    }
    public void debit(NbtCompound r) throws IOException {
      var at=BlockPos.fromLong(r.getCompound("source").getLong("pos"));var q=r.getCompound("quarry");
      if(!world.isChunkLoaded(at)||world.getBlockEntity(at)!=null||!NbtHelper.fromBlockState(world.getBlockState(at)).equals(q.getCompound("beforeBlock")))throw new IllegalArgumentException("Original work face changed; no terrain debit");
      // Source debit is never replayed. Air AND its receipt exist in the same live
      // chunk before the first IO hook; any ordinary save also includes both.
      var before=world.getBlockState(at);var live=world.getWorldChunk(at);
      // Change only the native palette/counters, then add the receipt, without
      // block callbacks, IO or yielding between the two. Physics follows proof.
      live.getSection(live.getSectionIndex(at.getY())).setBlockState(at.getX()&15,at.getY()&15,at.getZ()&15,Blocks.AIR.getDefaultState());
      if(!world.getBlockState(at).isAir())throw new IOException("Work face resisted debit");
      mark(id,"source",r.getCompound("source"));
      for(var entry:live.getHeightmaps())entry.getValue().trackUpdate(at.getX()&15,at.getY(),at.getZ()&15,Blocks.AIR.getDefaultState());
      world.getChunkManager().getLightingProvider().checkBlock(at);
      world.updateListeners(at,before,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);
      prove(r,"source");
      world.updateNeighborsAlways(at,before.getBlock());
    }
    public void prove(NbtCompound r,String side) throws IOException {
      if(side.equals("admission")){var parts=parts(r);for(int i=0;i<parts.size();i++)proveReceipt(id,"admission"+i,parts.get(i).getCompound("address"));}
      else {proveReceipt(id,side,r.getCompound(side));if(side.equals("source"))controllerDebit(id,r);}
    }
    public NbtCompound admission(NbtCompound r,boolean returning) {
      if(returning)throw new IllegalArgumentException("A mined block cannot be guessed back into terrain");
      var parts=parts(r);for(int i=0;i<parts.size();i++){var part=parts.get(i);var a=part.getCompound("address");if(!has(id,"admission"+i,a)&&!NativeInventories.fits(output(a).inventory(),portion(r,part)))throw new IllegalArgumentException("Pinned output full; exact native harvest retained");}return r.getCompound("destination").copy();
    }
    public void admit(NbtCompound r) throws IOException {
      if(!world.getServer().isOnThread())throw new IOException("Quarry credit requires server thread");
      // Re-prove actual terrain and controller debits before making private output.
      prove(r,"source");var parts=parts(r);
      var groups=new LinkedHashMap<ChunkPos,List<Integer>>();
      for(int i=0;i<parts.size();i++){var at=BlockPos.fromLong(parts.get(i).getCompound("address").getLong("pos"));groups.computeIfAbsent(new ChunkPos(at),key->new ArrayList<>()).add(i);}
      record Publication(NativeStoreCustody.Slot slot,SimpleInventory staged,NbtCompound address,String side) {}
      for(var group:groups.values()) {
        int proved=0;for(int i:group)if(has(id,"admission"+i,parts.get(i).getCompound("address")))proved++;
        if(proved==group.size())continue;
        if(proved!=0)throw new IllegalStateException("Partial same-chunk quarry receipt group; preserve native bytes and reconcile");
        var at=BlockPos.fromLong(parts.get(group.getFirst()).getCompound("address").getLong("pos"));
        var snapshot=ChunkSerializer.serialize(world,world.getWorldChunk(at));var publications=new ArrayList<Publication>();
        var attachments=snapshot.getCompound(AttachmentTarget.NBT_ATTACHMENT_KEY).copy();var all=attachments.getCompound(RECEIPTS_ID).copy();
        for(int partIndex:group) {
          var part=parts.get(partIndex);var a=part.getCompound("address");String side="admission"+partIndex;
          var out=output(a);var cell=out.entity().getPos();var staged=new SimpleInventory(27);
          for(int i=0;i<27;i++)staged.setStack(i,out.inventory().getStack(i).copy());
          if(!NativeInventories.add(staged,portion(r,part)))throw new IllegalArgumentException("Output capacity changed; retained private payload");
          NbtCompound physical=null;
          for(var e:snapshot.getList("block_entities",10)){var n=(NbtCompound)e;if(n.getInt("x")==cell.getX()&&n.getInt("y")==cell.getY()&&n.getInt("z")==cell.getZ()){if(physical!=null)throw new IOException("Duplicate output snapshot");physical=n;}}
          if(physical==null||physical.contains("LootTable"))throw new IOException("Unsupported output snapshot");
          var slots=net.minecraft.util.collection.DefaultedList.ofSize(27,ItemStack.EMPTY);for(int i=0;i<27;i++)slots.set(i,staged.getStack(i).copy());Inventories.writeNbt(physical,slots,world.getRegistryManager());
          all.put(key(id,side),a.copy());publications.add(new Publication(out,staged,a,side));
        }
        attachments.put(RECEIPTS_ID,all);snapshot.put(AttachmentTarget.NBT_ATTACHMENT_KEY,attachments);
        var saved=NativeStoreCustody.persistSnapshot(world,at,snapshot,(name,after)->hook.boundary("admission/"+name,after));
        if(!saved.equals(snapshot))throw new IOException("Quarry private output proof differs");
        // Every half in this native chunk is proved together before any is public.
        // Different chunks have independent durable portion receipts, so picked-up
        // earlier portions never re-enter a later chunk snapshot or get readmitted.
        for(var publication:publications){for(int i=0;i<27;i++)publication.slot().inventory().setStack(i,publication.staged().getStack(i));mark(id,publication.side(),publication.address());publication.slot().inventory().markDirty();}
      }
    }
  }

  void retire(String id,NbtCompound r) throws IOException {
    if(!r.equals(journal.get(id))||!NativeCustody.terminal(r))throw new IOException("Only exact terminal quarry record can retire");
    var participants=new LinkedHashMap<String,NbtCompound>();participants.put("source",r.getCompound("source"));participants.put("controller",controllerAddress(r));var parts=parts(r);for(int i=0;i<parts.size();i++)participants.put("admission"+i,parts.get(i).getCompound("address"));
    for(var a:participants.values())if(!world.isChunkLoaded(BlockPos.fromLong(a.getLong("pos"))))throw new IllegalArgumentException("Load quarry receipt chunks to reclaim history");
    var chunks=new LinkedHashMap<ChunkPos,BlockPos>();for(var a:participants.values()){var at=BlockPos.fromLong(a.getLong("pos"));chunks.put(new ChunkPos(at),at);}
    for(var at:chunks.values()) {
      var next=receipts(at).copy();for(var e:participants.entrySet()){String k=key(id,e.getKey());if(next.contains(k)){if(!next.getCompound(k).equals(e.getValue()))throw new IOException("Quarry cleanup receipt mismatch");next.remove(k);}}
      setReceipts(at,next);var snapshot=ChunkSerializer.serialize(world,world.getWorldChunk(at));var saved=NativeStoreCustody.persistSnapshot(world,at,snapshot,(name,after)->hook.boundary("retire/"+name,after));if(!saved.equals(snapshot))throw new IOException("Quarry cleanup proof differs");
    }
    journal.retire(id);
  }
}
