package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Confirmed-removal ownership transfer, independent of a living replacement actor.
 * The original issued WAL and every native debit/credit prefix remain authoritative.
 * Unknown lookup, chunk unload, dimension change and health zero grant no recovery.
 */
final class PantryRecovery {
  static final String LOSS="pantryLoss", CHUNKS="pantryPackChunks", RETURN="pantryReturn", EVENTS="pantryLossEvents";
  static void initialize() {
    ServerEntityEvents.ENTITY_LOAD.register((entity,world)->{
      if(entity instanceof WorkerEntity staff)try{loaded(world,staff);}catch(IOException | RuntimeException ex){ServiceCustody.reportFailure(world,new IllegalArgumentException("Pantry reload-prefix observation failed; preserve native WAL",ex));}
    });
    ServerEntityEvents.ENTITY_UNLOAD.register((entity,world)->{
      if(entity instanceof WorkerEntity staff) {
        try { observe(world,staff); }
        catch(IOException | RuntimeException ex){ServiceCustody.reportFailure(world,
            new IllegalArgumentException("Pantry removal evidence could not commit; preserve WAL and entity chunks",ex));}
      }
    });
  }
  static boolean pending(NbtCompound r){return r.contains(LOSS)&&!r.getCompound(LOSS).getString("state").equals("done");}
  static boolean complete(NbtCompound r){return r.contains(LOSS)&&r.getCompound(LOSS).getString("state").equals("done");}
  /** A known child owns progress; waiting on it is not a reconciliation step. */
  static boolean awaitingDelegate(NbtCompound r,CustodyJournal journal) {
    return awaitingDelegate(r,journal::get);
  }
  static boolean awaitingDelegate(NbtCompound r,java.util.function.Function<String,NbtCompound> lookup) {
    if(!pending(r)||!r.getCompound(LOSS).getString("state").equals("observed"))return false;
    String id=r.getCompound(LOSS).getString("delegate");
    var child=id.isEmpty()?null:lookup.apply(id);
    return child!=null&&pending(child);
  }
  static NbtList chunks(NbtCompound r){return r.getList(CHUNKS,4).copy();}
  static void track(ServerWorld w,String id,NbtCompound r,WorkerEntity worker,CustodyJournal journal)throws IOException {
    var next=chunks(r);var value=NbtLong.of(new ChunkPos(worker.getBlockPos()).toLong());
    if(next.contains(value))return;
    if(next.size()>=64)throw new IOException("Pantry native entity IO closure full; retain original custody");
    next.add(value);r.put(CHUNKS,next);journal.put(id,r); // before any native image write
  }
  static void validate(NbtCompound r) {
    if(r.contains(CHUNKS)&&(!r.contains(CHUNKS,9)||((NbtList)r.get(CHUNKS)).size()>0&&((NbtList)r.get(CHUNKS)).getHeldType()!=4||r.getList(CHUNKS,4).size()!=r.getList(CHUNKS,4).stream().distinct().count()||r.getList(CHUNKS,4).size()>64))throw new IllegalStateException("Invalid pantry entity IO closure");
    if(r.contains(EVENTS)){
      if(!(r.get(EVENTS) instanceof NbtList events)||events.getHeldType()!=10||events.isEmpty()||events.size()>16||!r.contains(LOSS))throw new IllegalStateException("Invalid pantry reload-prefix observations");
      for(var raw:events){var event=(NbtCompound)raw;if(!Set.of("loaded","removed").contains(event.getString("kind"))||!event.contains("at",4)||!event.contains("receipts",10)||event.getString("kind").equals("removed")&&!Set.of("KILLED","DISCARDED").contains(event.getString("reason")))throw new IllegalStateException("Unsupported pantry reload prefix");}
    }
    if(!r.contains(LOSS))return;
    var loss=r.getCompound(LOSS);String state=loss.getString("state");
    if(loss.getInt("version")!=1||!Set.of("KILLED","DISCARDED").contains(loss.getString("reason"))||!loss.contains("at",4)||!loss.contains("receipts",10)||!loss.contains("delegate",8)||!Set.of("observed","proved","planned","done").contains(state))throw new IllegalStateException("Unsupported pantry permanent-removal proof");
    if(!state.equals("observed")&&!Set.of("wal","published","unpaid").contains(loss.getString("owner")))throw new IllegalStateException("Missing pantry removal owner");
    if(Set.of("proved","planned").contains(state)&&loss.getString("owner").equals("wal")&&!loss.contains("payload",10))throw new IllegalStateException("Missing original private pantry food");
    if(!state.equals("observed")&&!loss.getString("owner").equals("wal")&&loss.contains("payload"))throw new IllegalStateException("Published/unpaid removal cannot own a second payload");
    if(r.contains(RETURN)&&(!Set.of("planned","done").contains(state)||!loss.getString("owner").equals("wal")))throw new IllegalStateException("Unexpected pantry recovery return authority");
    if(state.equals("planned")||r.contains(RETURN))NativeCustody.requireAddress(r.getCompound(RETURN));
    if(state.equals("done")&&(loss.contains("payload")||!NativeCustody.terminal(r)))throw new IllegalStateException("Completed pantry removal cannot retain private food");
  }
  /** Exact metadata transitions only; never edits debit, original endpoints or payload. */
  static boolean transition(NbtCompound before,NbtCompound after) {
    if(before==null||!PantryCustody.is(before)||!PantryCustody.is(after))return false;
    var expected=before.copy();
    if(!Objects.equals(before.get(EVENTS),after.get(EVENTS))){
      if(!before.contains(LOSS)||!before.getCompound(LOSS).getString("state").equals("observed"))return false;
      var old=before.getList(EVENTS,10);var next=after.getList(EVENTS,10);if(next.size()!=old.size()+1||next.size()>16)return false;
      for(int n=0;n<old.size();n++)if(!old.get(n).equals(next.get(n)))return false;
      expected.put(EVENTS,next.copy());return expected.equals(after);
    }
    if(!Objects.equals(before.get(CHUNKS),after.get(CHUNKS))){
      if(before.contains(LOSS)||!before.getString("phase").equals(after.getString("phase")))return false;
      var old=chunks(before);var next=chunks(after);if(next.size()!=old.size()+1||next.size()>64)return false;
      for(int n=0;n<old.size();n++)if(!old.get(n).equals(next.get(n)))return false;
      expected.put(CHUNKS,next);return expected.equals(after);
    }
    if(!before.contains(LOSS)){
      if(!after.contains(LOSS)||!after.getCompound(LOSS).getString("state").equals("observed"))return false;
      var l=after.getCompound(LOSS);if(l.contains("payload")||l.contains("owner")||after.contains(RETURN))return false;
      expected.put(LOSS,l.copy());return expected.equals(after);
    }
    var old=before.getCompound(LOSS);var next=after.getCompound(LOSS);
    for(String key:List.of("version","at","reason","receipts","cargo","delegate"))if(!Objects.equals(old.get(key),next.get(key)))return false;
    String a=old.getString("state"),b=next.getString("state");
    if(a.equals("observed")&&b.equals("proved")){
      var planned=old.copy();planned.putString("state","proved");planned.putString("owner",next.getString("owner"));
      if(next.contains("payload")){
        if(!next.getCompound("payload").equals(before.getCompound("payload"))&&!next.getCompound("payload").equals(old.getCompound("cargo"))&&!before.getList(EVENTS,10).stream().map(e->(NbtCompound)e).anyMatch(e->e.getString("kind").equals("removed")&&e.getCompound("cargo").equals(next.getCompound("payload"))))return false;
        planned.put("payload",next.getCompound("payload").copy());
      }
      if(!planned.equals(next))return false;
    }else if(a.equals("proved")&&b.equals("planned")){
      var planned=old.copy();planned.putString("state","planned");if(!old.getString("owner").equals("wal")||!planned.equals(next)||before.contains(RETURN)||!after.contains(RETURN))return false;
      expected.put(RETURN,after.getCompound(RETURN).copy());
    }else if((a.equals("proved")||a.equals("planned"))&&b.equals("done")){
      if(a.equals("proved")&&old.getString("owner").equals("wal"))return false;
      var done=old.copy();done.putString("state","done");done.remove("payload");if(!done.equals(next))return false;
      expected.putString("phase",old.getString("owner").equals("unpaid")?"aborted":"done");expected.remove("payload");
      if(!expected.contains("admission"))expected.put("admission",before.getCompound("destination").copy());
      if(before.getString("pantryLeg").equals("pickup"))expected.putBoolean("settled",true);
    }else return false;
    expected.put(LOSS,next.copy());return expected.equals(after);
  }
  static void observe(ServerWorld w,WorkerEntity worker)throws IOException {
    var reason=worker.getRemovalReason();
    if(!worker.isRemoved()||reason==null||!Set.of(Entity.RemovalReason.KILLED,Entity.RemovalReason.DISCARDED).contains(reason))return;
    var journal=ServiceCustody.journal(w);var all=new TreeMap<String,NbtCompound>();
    for(String id:journal.ids()){var r=journal.get(id);if(PantryCustody.is(r)&&r.getUuid("staff").equals(worker.getUuid()))all.put(id,r);}
    for(var entry:all.entrySet()){
      String id=entry.getKey();var r=entry.getValue();if(r.contains(LOSS)){
        if(r.getCompound(LOSS).getString("state").equals("observed")&&!r.getList(EVENTS,10).isEmpty())appendEvent(w,id,r,worker,"removed",journal);
        continue;
      }
      var loss=new NbtCompound();loss.putInt("version",1);loss.putLong("at",worker.getBlockPos().asLong());loss.putString("reason",reason.name());loss.put("receipts",worker.pantryPackReceipts.copy());loss.putString("state","observed");
      String delegate=all.entrySet().stream().filter(e->e.getValue().getString("parent").equals(id)&&!NativeCustody.terminal(e.getValue())).map(Map.Entry::getKey).findFirst().orElse("");loss.putString("delegate",delegate);
      // A surviving actual slot on DISCARD/direct KILLED removal is real cargo,
      // not a second copy of private WAL food. A child drop owns its pack slot.
      boolean ownsSlot=delegate.isEmpty()&&r.getString("pantryLeg").equals("pickup")&&r.getString("phase").equals("done")&&!r.getBoolean("settled")
          ||r.getString("pantryLeg").equals("pickup")&&r.getString("phase").equals("admit")&&worker.pantryPackReceipts.contains(id+"/credit")&&delegate.isEmpty()
          ||r.getString("pantryLeg").equals("drop")&&r.getString("phase").equals("extract")&&!worker.pantryPackReceipts.contains(id+"/debit");
      var cargo=worker.pack().getStack(r.getInt("packSlot"));
      if(ownsSlot&&!cargo.isEmpty()&&net.minecraft.registry.Registries.ITEM.getId(cargo.getItem()).toString().equals(r.getString("item"))&&cargo.getCount()==r.getInt("count"))loss.put("cargo",cargo.encode(w.getRegistryManager()));
      r.put(LOSS,loss);journal.put(id,r);
    }
  }
  static void loaded(ServerWorld w,WorkerEntity worker)throws IOException {
    var journal=ServiceCustody.journal(w);
    for(String id:journal.ids()){var r=journal.get(id);if(!PantryCustody.is(r)||!r.getUuid("staff").equals(worker.getUuid())||!pending(r))continue;
      if(!r.getCompound(LOSS).getString("state").equals("observed"))throw new IOException("Pantry actor reappeared after checked removal proof; restore coherent backup before any recovery output");
      appendEvent(w,id,r,worker,"loaded",journal);
    }
  }
  static void appendEvent(ServerWorld w,String id,NbtCompound r,WorkerEntity worker,String kind,CustodyJournal journal)throws IOException {
    var events=r.getList(EVENTS,10).copy();if(events.size()>=16)throw new IOException("Pantry reload-prefix history full; preserve custody for repair");
    var event=new NbtCompound();event.putString("kind",kind);event.putLong("at",worker.getBlockPos().asLong());event.put("receipts",worker.pantryPackReceipts.copy());if(kind.equals("removed"))event.putString("reason",worker.getRemovalReason().name());
    // A reloaded saved admission image is now an actual physical pack owner.
    // Later removal must use its NEW observed prefix, never the pre-crash one.
    var loss=r.getCompound(LOSS);var cargo=worker.pack().getStack(r.getInt("packSlot"));
    boolean owns=loss.getString("delegate").isEmpty()&&(r.getString("pantryLeg").equals("pickup")&&worker.pantryPackReceipts.contains(id+"/credit")&&!r.getBoolean("settled")||r.getString("pantryLeg").equals("drop")&&!worker.pantryPackReceipts.contains(id+"/debit"));
    if(kind.equals("removed")&&owns&&!cargo.isEmpty()&&net.minecraft.registry.Registries.ITEM.getId(cargo.getItem()).toString().equals(r.getString("item"))&&cargo.getCount()==r.getInt("count"))event.put("cargo",cargo.encode(w.getRegistryManager()));
    events.add(event);var next=r.copy();next.put(EVENTS,events);journal.put(id,next);
  }
  static NbtCompound latestRemoval(NbtCompound r)throws IOException {
    var events=r.getList(EVENTS,10);if(events.isEmpty())return r.getCompound(LOSS);
    var last=events.getCompound(events.size()-1);if(!last.getString("kind").equals("removed"))throw new IOException("Reloaded pantry actor is an actual native owner; wait for a confirmed removal, never refund it");return last;
  }
  static boolean matching(NbtCompound receipts,String key,NbtCompound address)throws IOException {
    if(!receipts.contains(key))return false;if(!receipts.getCompound(key).equals(address))throw new IOException("Removed pantry actor receipt mismatch");return true;
  }
  static void absence(ServerWorld w,NbtCompound r,CustodyJournal.IOHook hook)throws IOException {
    var positions=new LinkedHashSet<ChunkPos>();for(var raw:chunks(r))positions.add(new ChunkPos(((NbtLong)raw).longValue()));
    for(String side:List.of("source","destination","admission"))if(r.contains(side)&&PantryCustody.pack(r.getCompound(side)))positions.add(new ChunkPos(BlockPos.fromLong(r.getCompound(side).getLong("pos"))));
    for(var raw:r.getCompound(LOSS).getCompound("receipts").getKeys()){var address=r.getCompound(LOSS).getCompound("receipts").getCompound(raw);if(address.contains("pos",4))positions.add(new ChunkPos(BlockPos.fromLong(address.getLong("pos"))));}
    for(var raw:r.getList(EVENTS,10))positions.add(new ChunkPos(BlockPos.fromLong(((NbtCompound)raw).getLong("at"))));
    positions.add(new ChunkPos(BlockPos.fromLong(r.getCompound(LOSS).getLong("at"))));
    for(var pos:positions)RouteEntityIO.persistAbsent(w,r.getUuid("staff"),pos,hook);
  }
  static void proveNoPhysicalCredit(ServerWorld w,NbtCompound address,CustodyJournal.IOHook hook)throws IOException {
    var at=BlockPos.fromLong(address.getLong("pos"));if(!w.isChunkLoaded(at))throw new IOException("Load original pantry admission chunk to resolve its exact IO prefix");
    var snapshot=net.minecraft.world.ChunkSerializer.serialize(w,w.getWorldChunk(at));
    if(!NativeStoreCustody.persistSnapshot(w,at,snapshot,hook).equals(snapshot))throw new IOException("Pantry absent-credit prefix readback differs");
  }
  static NbtCompound food(ServerWorld w,NbtCompound raw)throws IOException {
    var wrapper=new NbtCompound();wrapper.put("payload",raw.copy());
    try{var item=NativeStoreCustody.payload(w,wrapper);if(!HouseholdPantries.food(net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString()))throw new IOException("Unsupported removed pantry food");return (NbtCompound)item.encode(w.getRegistryManager());}
    catch(RuntimeException ex){throw new IOException("Preserve exact removed pantry components",ex);}
  }
  static void recover(ServerWorld w,String id,NbtCompound r,CustodyJournal journal,CustodyJournal.IOHook hook)throws IOException {
    for(var world:w.getServer().getWorlds())if(world.getEntity(r.getUuid("staff"))!=null)throw new IOException("Original/reloaded native pantry actor still registered; no alternate output authorized");
    var loss=r.getCompound(LOSS);String state=loss.getString("state");var adapter=new NativeStoreCustody(w,id,journal,hook);
    if(state.equals("observed")){
      String delegate=loss.getString("delegate");if(!delegate.isEmpty()){var child=journal.get(delegate);if(child!=null&&pending(child))throw new IOException("Original paid drop recovery owns this pantry pack slot");}
      var observation=latestRemoval(r);
      absence(w,r,hook); // Removes unpublished saved pack images, and proves no ghost actor.
      String owner="wal";NbtCompound payload=r.contains("payload")?r.getCompound("payload"):null;
      boolean given=false;
      if(r.contains("admission")){
        var address=r.getCompound("admission");
        if(PantryCustody.pack(address))given=matching(observation.getCompound("receipts"),id+"/credit",address);
        else if(adapter.receipt(r,"admission")){adapter.prove(r,"admission");given=true;}
        else proveNoPhysicalCredit(w,address,hook); // wipe only an unpublished disk afterimage before rerouting
      }
      if(!delegate.isEmpty()||r.getBoolean("settled")||NativeCustody.terminal(r)||given){owner=r.getString("phase").equals("aborted")?"unpaid":"published";payload=null;}
      if(observation.contains("cargo")){owner="wal";payload=observation.getCompound("cargo");}
      if(!NativeCustody.terminal(r)&&!given&&delegate.isEmpty()){
        boolean debited;
        if(PantryCustody.pack(r.getCompound("source")))debited=matching(observation.getCompound("receipts"),id+"/debit",r.getCompound("source"));
        else {debited=adapter.receipt(r,"source");if(debited)adapter.prove(r,"source");}
        if(!debited&&!observation.contains("cargo")){
          if(!r.getString("phase").equals("extract"))throw new IOException("Owned pantry debit receipt is missing; preserve native WAL");
          owner="unpaid";payload=null;
        }
      }
      var next=r.copy();var proved=loss.copy();proved.putString("state","proved");proved.putString("owner",owner);if(payload!=null)proved.put("payload",food(w,payload));next.put(LOSS,proved);journal.put(id,next);return;
    }
    if(state.equals("proved")&&loss.getString("owner").equals("wal")){
      var next=r.copy();next.put(RETURN,HouseholdPantries.recoveryStore(w,r,adapter));var planned=loss.copy();planned.putString("state","planned");next.put(LOSS,planned);journal.put(id,next);return;
    }
    if(state.equals("planned")){
      var item=ItemStack.fromNbt(w.getRegistryManager(),food(w,loss.getCompound("payload"))).orElseThrow(()->new IOException("Native pantry recovery payload unavailable"));
      if(!adapter.receipt(r,RETURN)){adapter.admitStack(r,RETURN,item);return;}
      adapter.prove(r,RETURN);
    }
    if(state.equals("proved")||state.equals("planned")){
      var next=r.copy();var done=loss.copy();done.putString("state","done");done.remove("payload");next.put(LOSS,done);next.remove("payload");next.putString("phase",loss.getString("owner").equals("unpaid")?"aborted":"done");
      // Generic terminal schema retains a complete address, but no extra credit is
      // implied by this projection: pantryReturn has its own native receipt key.
      if(!next.contains("admission"))next.put("admission",r.getCompound("destination").copy());
      if(r.getString("pantryLeg").equals("pickup"))next.putBoolean("settled",true);
      journal.put(id,next);
    }
  }
  private PantryRecovery(){}
}
