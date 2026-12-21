package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Two checked native transfers: physical store -> living staff pack -> physical pantry.
 * Uses the existing issuance/WAL and private-before-proof chunk/entity writers. No item JSON.
 */
final class PantryCustody implements NativeCustody.Adapter {
  static final String RECEIPTS="living_villages:pantry_pack_receipts";
  final ServerWorld w;
  final String id;
  final CustodyJournal journal;
  final NativeStoreCustody stores;
  final CustodyJournal.IOHook hook;
  PantryCustody(ServerWorld w,String id,CustodyJournal journal) {
    this(w,id,journal,(name,after)->{});
  }
  PantryCustody(ServerWorld w,String id,CustodyJournal journal,CustodyJournal.IOHook hook) {
    this.w=w;this.id=id;this.journal=journal;this.hook=hook;
    stores=new NativeStoreCustody(w,id,journal,hook);
  }
  static void validate(NbtCompound r) {
    if(!Set.of("pickup","drop").contains(r.getString("pantryLeg"))||!r.containsUuid("staff")||!r.contains("pantry",8)||!r.contains("home",8)||!r.contains("village",8)||!r.contains("foodSource",4)||!r.contains("foodDestination",4)||!r.contains("parent",8)||!r.contains("pantrySnapshot",8)||r.getInt("packSlot")<0||r.getInt("packSlot")>=18||!HouseholdPantries.food(r.getString("item"))||r.getInt("count")<1||r.getInt("count")>64)throw new IllegalStateException("Unsupported native pantry custody; preserve WAL");
    for(String key:List.of("recipe","sortBase","sortMerge","sortInput"))if(r.contains(key))throw new IllegalStateException("Pantry cannot combine producer custody authorities");
    PantryRecovery.validate(r);
    boolean pickup=r.getString("pantryLeg").equals("pickup");
    if(pack(r.getCompound("source"))==pickup||pack(r.getCompound("destination"))!=pickup)throw new IllegalStateException("Unsupported pantry custody endpoints");
    var a=r.getCompound(pickup?"destination":"source");
    if(!a.getUuid("store").equals(r.getUuid("staff"))||a.getInt("slot")!=r.getInt("packSlot"))throw new IllegalStateException("Pantry staff/pack identity mismatch");
  }
  static boolean settledTransition(NbtCompound before,NbtCompound after) {
    if(before==null||!is(before)||!before.getString("phase").equals("done")||!before.getString("pantryLeg").equals("pickup")||before.getBoolean("settled")||!after.getBoolean("settled"))return false;
    var expected=before.copy();expected.putBoolean("settled",true);return expected.equals(after);
  }
  static void immutable(NbtCompound before,NbtCompound after) throws IOException {
    if(before==null)return;
    for(String key:List.of(PantryRecovery.LOSS,PantryRecovery.CHUNKS,PantryRecovery.RETURN,PantryRecovery.EVENTS))if(!Objects.equals(before.get(key),after.get(key))&&!PantryRecovery.transition(before,after))throw new IOException("Invalid pantry recovery authority transition");
    if(!Objects.equals(before.get("settled"),after.get("settled"))&&!settledTransition(before,after)&&!PantryRecovery.transition(before,after))throw new IOException("Only terminal pantry pickup settlement may change");
    for(String key:List.of("pantryLeg","pantry","home","village","staff","packSlot","foodSource","foodDestination","surplus","parent","item","count","pantrySnapshot"))if(!Objects.equals(before.get(key),after.get(key)))throw new IOException("Pantry native lifecycle binding changed after debit");
    if(before.getBoolean("settled")&&!after.getBoolean("settled"))throw new IOException("Pantry settlement cannot be reversed");
  }
  static boolean is(NbtCompound r){return r.contains("pantryLeg",8);}
  static boolean pack(NbtCompound address){return address.getString("kind").equals("pantry-pack");}
  WorkerEntity worker(NbtCompound r) throws IOException {
    var e=w.getEntity(r.getUuid("staff"));
    if(!(e instanceof WorkerEntity staff)||!staff.isAlive())throw new IOException("Load original Storekeeper; native pantry custody/real death drops are never recreated");
    RouteEntityIO.validate(w,staff);return staff;
  }
  static NbtCompound packAddress(WorkerEntity worker,int slot) {
    var a=new NbtCompound();a.putLong("pos",worker.getBlockPos().asLong());a.putUuid("store",worker.getUuid());a.putInt("slot",slot);a.putString("kind","pantry-pack");return a;
  }
  static boolean busy(ServerWorld w,WorkerEntity staff) {
    for(var key:staff.pantryPackReceipts.getKeys()) {
      var id=key.substring(0,key.lastIndexOf('/'));
      var r=ServiceCustody.journal(w).get(id);
      if(r==null)throw new IllegalArgumentException("Orphan pantry receipt: restore matching custody journal");
      if(!NativeCustody.terminal(r))return true;
    }
    return false;
  }
  @Override public boolean receipt(NbtCompound r,String side) throws IOException {
    var a=r.getCompound(side);
    if(!pack(a))return stores.receipt(r,side);
    var worker=worker(r);String key=id+(side.equals("source")?"/debit":"/credit");
    if(!worker.pantryPackReceipts.contains(key))return false;
    if(!worker.pantryPackReceipts.getCompound(key).equals(a))throw new IOException("Native pantry pack receipt identity mismatch");return true;
  }
  @Override public void debit(NbtCompound r) throws IOException {
    if(!pack(r.getCompound("source"))){HouseholdPantries.checkSurplusPickup(w,r);stores.debit(r);return;}
    var worker=worker(r);int slot=r.getCompound("source").getInt("slot");
    var item=NativeStoreCustody.payload(w,r);
    if(FactionCustody.reserved(worker.pack(),slot)||!ItemStack.areEqual(worker.pack().getStack(slot),item))throw new IOException("Player changed carried food before debit; preserve native stack");
    if(worker.pantryPackReceipts.getSize()>=512)throw new IOException("Pantry pack receipt capacity reached; finish recovery");
    worker.pack().setStack(slot,ItemStack.EMPTY);
    worker.pantryPackReceipts.put(id+"/debit",r.getCompound("source").copy());worker.pack().markDirty();
  }
  @Override public void prove(NbtCompound r,String side) throws IOException {
    if(!pack(r.getCompound(side))){stores.prove(r,side);return;}
    if(!receipt(r,side))throw new IOException("Native pantry pack receipt missing; retain private payload");
    var staff=worker(r);PantryRecovery.track(w,id,r,staff,journal);
    var saved=RouteEntityIO.persist(w,staff,hook);
    if(!saved.getCompound(RECEIPTS).getCompound(id+(side.equals("source")?"/debit":"/credit")).equals(r.getCompound(side)))throw new IOException("Checked pantry entity receipt readback mismatch");
  }
  @Override public NbtCompound admission(NbtCompound r,boolean returning) throws IOException {
    // Cancellation never refunds an already paid pickup. The real cargo is admitted
    // to its original pack and routed by the lifecycle to an approved communal return.
    HouseholdPantries.nativeReady(w,r,returning);
    var address=r.getCompound(returning?"source":"destination");
    if(!pack(address))return stores.admission(r,returning);
    var worker=worker(r);int slot=address.getInt("slot");
    if(FactionCustody.reserved(worker.pack(),slot)||!worker.pack().getStack(slot).isEmpty())throw new IOException("Reserved carried slot filled by player; clear it for retained native food");
    return address.copy();
  }
  @Override public void admit(NbtCompound r) throws IOException {
    HouseholdPantries.nativeReady(w,r,r.getBoolean("returning"));
    if(!pack(r.getCompound("admission"))){stores.admit(r);return;}
    if(receipt(r,"admission"))return;
    var worker=worker(r);int slot=r.getCompound("admission").getInt("slot");
    if(FactionCustody.reserved(worker.pack(),slot)||!worker.pack().getStack(slot).isEmpty())throw new IOException("Carried slot changed: paid native food remains private");
    var item=NativeStoreCustody.payload(w,r);
    var after=RouteInventoryPlan.copy(worker.pack());after.setStack(slot,item);
    var raw=RouteInventoryPlan.snapshot(w,after);
    PantryRecovery.track(w,id,r,worker,journal);
    var saved=RouteEntityIO.admitPantry(w,worker,hook,id,raw,r.getCompound("admission"));
    if(!saved.getCompound(RECEIPTS).getCompound(id+"/credit").equals(r.getCompound("admission")))throw new IOException("Detached pantry pack receipt missing");
    // Checked complete native entity image is durable before publication. Never set
    // any stack in the public/live pack earlier, even on an injected IO failure.
    worker.pack().setStack(slot,item);worker.pantryPackReceipts.put(id+"/credit",r.getCompound("admission").copy());worker.pack().markDirty();
  }
  static String begin(ServerWorld w,com.google.gson.JsonObject town,String pantry,String home,
      WorkerEntity staff,BlockPos source,int slot,BlockPos destination,int packSlot,
      boolean pickup,boolean returning,String parent) throws IOException {
    StorekeeperService.credentials(w,town,staff);
    if(ServiceEngine.orders(w,town).size()>=(pickup?31:32)||SettlementState.get(w).serviceOrders.size()>=(pickup?255:256))throw new IOException("Pantry service history full: archive completed/cancelled orders before new pickup or delivery");
    var endpoint=pickup?source:destination;
    if(!HouseholdPantries.walk(w,staff,endpoint))throw new IOException("Storekeeper must reach food endpoint before native debit");
    if(FactionCustody.busy(staff)||!RouteNativeCustody.packAvailable(staff))throw new IOException("Storekeeper pack has another native custody owner");
    staff.getNavigation().stop();
    var journal=ServiceCustody.journal(w);String id=journal.issue();
    var adapter=new PantryCustody(w,id,journal);
    var physical=NativeStoreCustody.slots(w,pickup?source:destination);
    var target=physical.get(pickup?slot:0);
    if(pickup&&FactionCustody.reserved(target.inventory(),target.index()))throw new IOException("Food source has faction reservation");
    var item=pickup?target.inventory().getStack(target.index()):staff.pack().getStack(packSlot);
    if(item.isEmpty()||!HouseholdPantries.food(net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString()))throw new IOException("Supported native food required");
    if(pickup&&!staff.pack().getStack(packSlot).isEmpty())throw new IOException("Storekeeper carried slot filled before pickup");
    var storeAddress=adapter.stores.address(target);var packAddress=packAddress(staff,packSlot);
    NativeStoreCustody.persist(w,target.entity().getPos(),adapter.hook);
    RouteEntityIO.persist(w,staff,adapter.hook);
    var raw=(NbtCompound)item.encode(w.getRegistryManager());
    var r=NativeCustody.prepared(pickup?storeAddress:packAddress,pickup?packAddress:storeAddress,raw);
    r.putString("pantryLeg",pickup?"pickup":"drop");r.putString("pantry",pantry);r.putString("pantrySnapshot",HouseholdPantries.row(town,pantry).toString());r.putString("home",home);r.putString("village",town.get("id").getAsString());r.putUuid("staff",staff.getUuid());r.putInt("packSlot",packSlot);r.putLong("foodSource",source.asLong());r.putLong("foodDestination",destination.asLong());r.putBoolean("surplus",returning);r.putString("parent",parent==null?"":parent);r.putString("item",net.minecraft.registry.Registries.ITEM.getId(item.getItem()).toString());r.putInt("count",item.getCount());
    var ioChunks=new net.minecraft.nbt.NbtList();ioChunks.add(net.minecraft.nbt.NbtLong.of(new net.minecraft.util.math.ChunkPos(staff.getBlockPos()).toLong()));r.put(PantryRecovery.CHUNKS,ioChunks);
    // The service history is informational; the WAL carries every lifecycle binding.
    var o=new com.google.gson.JsonObject();o.addProperty("version",2);o.addProperty("id",id);o.addProperty("village",town.get("id").getAsString());o.addProperty("staff",staff.getUuidAsString());o.addProperty("role","storekeeper");o.addProperty("service","household_pantry");o.addProperty("definition",1);o.addProperty("source",source.asLong());o.addProperty("destination",destination.asLong());o.addProperty("slot",slot);o.addProperty("progress",2);o.addProperty("state","prepared");o.addProperty("reason","Native pantry "+(pickup?"pickup":"delivery")+" custody");
    ServiceEngine.save(w,o);
    NativeCustody.begin(id,r,journal::put,adapter);
    return id;
  }
  /** All source/admission receipt cleanups are checked before retiring issuance. */
  void retire(NbtCompound r) throws IOException {
    if(!NativeCustody.terminal(r)||!r.equals(journal.get(id)))throw new IOException("Exact terminal pantry custody required");
    if(PantryRecovery.pending(r))throw new IOException("Finish checked pantry removal recovery before receipt cleanup");
    if(r.getString("pantryLeg").equals("pickup")&&!r.getBoolean("settled")&&!r.getString("phase").equals("aborted"))return;
    var positions=new LinkedHashSet<BlockPos>();boolean entity=false;
    for(String side:List.of("source","admission",PantryRecovery.RETURN))if(r.contains(side,10)) {
      var a=r.getCompound(side);String key=id+(side.equals("source")?"/debit":side.equals(PantryRecovery.RETURN)?"/pantry-return":"/credit");
      if(pack(a)){
        if(PantryRecovery.complete(r))continue;
        var worker=worker(r);var receipt=worker.pantryPackReceipts.get(key);
        if(receipt!=null&&!receipt.equals(a))throw new IOException("Terminal pantry pack receipt mismatch");
        worker.pantryPackReceipts.remove(key);entity=true;
      }else positions.add(BlockPos.fromLong(a.getLong("pos")));
    }
    for(var at:positions){if(!w.isChunkLoaded(at))throw new IOException("Load retained pantry receipt chunk");var target=(AttachmentTarget)w.getWorldChunk(at);var original=target.getAttached(NativeStoreCustody.RECEIPTS);var next=original==null?new NbtCompound():original.copy();
      for(String side:List.of("source","admission",PantryRecovery.RETURN)){String key=id+(side.equals("source")?"/debit":side.equals(PantryRecovery.RETURN)?"/pantry-return":"/credit");if(next.contains(key)){if(!next.getCompound(key).equals(r.getCompound(side)))throw new IOException("Terminal pantry chunk receipt mismatch");next.remove(key);}}
      target.setAttached(NativeStoreCustody.RECEIPTS,next);var snapshot=net.minecraft.world.ChunkSerializer.serialize(w,w.getWorldChunk(at));if(!NativeStoreCustody.persistSnapshot(w,at,snapshot,hook).equals(snapshot))throw new IOException("Pantry chunk cleanup readback differs");
    }
    if(entity)RouteEntityIO.persist(w,worker(r),hook);
    journal.retire(id);
  }
  static void reconcile(ServerWorld w,String id,NbtCompound r) throws IOException {
    var journal=ServiceCustody.journal(w);var adapter=new PantryCustody(w,id,journal);
    if(PantryRecovery.pending(r)){PantryRecovery.recover(w,id,r,journal,adapter.hook);r=journal.get(id);if(PantryRecovery.pending(r))return;}
    if(!NativeCustody.terminal(r))NativeCustody.recover(id,r,HouseholdPantries.cancelDrop(w,r),journal::put,adapter);
    r=journal.get(id);
    if(NativeCustody.terminal(r)) {
      if(r.getString("phase").equals("done")&&r.getString("pantryLeg").equals("drop")&&(!r.getBoolean("returning")||PantryRecovery.complete(r))){
        String parent=r.getString("parent");var pickup=journal.get(parent);if(pickup!=null&&!pickup.getBoolean("settled")){pickup.putBoolean("settled",true);journal.put(parent,pickup);}
      }
      for(var e:SettlementState.get(w).serviceOrders)if(ServiceEngine.supported(e)&&e.getAsJsonObject().get("id").getAsString().equals(id)){
        var o=e.getAsJsonObject().deepCopy();o.addProperty("state",r.getString("phase").equals("done")?"completed":"cancelled");o.addProperty("reason","Native pantry "+r.getString("pantryLeg")+": "+r.getString("phase")+"; no food consumed or refunded");ServiceEngine.save(w,o);break;
      }
      adapter.retire(r);
    }
  }
}
