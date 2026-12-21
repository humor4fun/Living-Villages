package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.block.BedBlock;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

/** Player-authorized household food requests. Pantry contents are always real inventories.
 * No periodic meal/tax, no purchasing, no replacement of staff, buildings or player items.
 */
public final class HouseholdPantries {
  public static final Set<String> FOOD=Set.of("apple","bread","carrot","potato","baked_potato","beetroot","melon_slice","sweet_berries","glow_berries","cooked_beef","cooked_porkchop","cooked_chicken","cooked_mutton","cooked_rabbit","cooked_cod","cooked_salmon","dried_kelp","cookie","pumpkin_pie");
  public static boolean food(String id){return id.startsWith("minecraft:")&&FOOD.contains(id.substring(10));}
  public static void validateTarget(String item,int count){if(!food(item)||count<0||count>3456)throw new IllegalArgumentException("Choose supported food and target 0–3456");}
  // Save validation remains 0..3456; only new/increased targets use the physical slot budget.
  static int targetSlots(JsonArray targets) {
    int slots=0;
    for(var raw:targets){var t=raw.getAsJsonObject();int max=Math.min(64,new ItemStack(Registries.ITEM.get(net.minecraft.util.Identifier.of(t.get("item").getAsString()))).getMaxCount());if(max<1)throw new IllegalArgumentException("Native food stack limit unavailable");slots+=(t.get("count").getAsInt()+max-1)/max;}
    return slots;
  }
  static boolean wholeSurplus(int have,int target,int amount){return amount>0&&have>target&&amount<=have-target;}
  /** Called at the actual unpaid debit boundary, after WAL issuance but before source mutation. */
  static void checkSurplusPickup(ServerWorld w,NbtCompound r)throws IOException {
    if(!r.getString("pantryLeg").equals("pickup")||!r.getBoolean("surplus"))return;
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").getAsString().equals(r.getString("village"))).findFirst().orElseThrow(()->new IOException("Original pantry settlement unavailable; unpaid surplus untouched"));
    var p=row(town,r.getString("pantry"));var source=r.getCompound("source");
    if(source.getLong("pos")!=p.get("at").getAsLong()||!source.getUuid("store").toString().equals(p.get("identity").getAsString()))throw new IOException("Original pantry source binding changed; unpaid food untouched");
    int have=counts(inventory(w,p)).getOrDefault(r.getString("item"),0),keep=p.get("retired").getAsBoolean()?0:target(p,r.getString("item"));
    if(!wholeSurplus(have,keep,r.getInt("count")))throw new IOException("Target/stock changed before surplus pickup: approved pantry stock retained");
  }
  static JsonArray rows(JsonObject town) {
    var rows=town.has("pantries")?town.getAsJsonArray("pantries"):new JsonArray();
    if(rows.size()>128)throw new IllegalArgumentException("Unsupported pantry capacity; preserve records");
    var ids=new HashSet<String>();
    for(var raw:rows){var p=raw.getAsJsonObject();
      if(p.get("version").getAsInt()!=1||!ids.add(p.get("id").getAsString())||p.getAsJsonArray("occupants").isEmpty()||p.getAsJsonArray("targets").size()>16)throw new IllegalArgumentException("Unsupported pantry save; preserve record");
      UUID.fromString(p.get("identity").getAsString());var items=new HashSet<String>();
      for(var e:p.getAsJsonArray("targets")){var t=e.getAsJsonObject();if(!items.add(t.get("item").getAsString()))throw new IllegalArgumentException("Duplicate pantry food target");validateTarget(t.get("item").getAsString(),t.get("count").getAsBigDecimal().intValueExact());}
    }
    return rows;
  }
  static JsonObject row(JsonObject town,String id){return rows(town).asList().stream().map(JsonElement::getAsJsonObject).filter(p->p.get("id").getAsString().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Choose pantry ID from /livingvillages pantries"));}
  static String home(JsonObject town,JsonObject resident) {
    if(!resident.has("bed"))return null;
    var bed=BlockPos.fromLong(resident.get("bed").getAsLong());
    for(var raw:town.getAsJsonArray("completed")){
      var b=raw.getAsJsonObject();
      for(var value:SettlementPopulation.beds(b)){
        var p=value.getAsJsonObject();
        if(bed.equals(new BlockPos(b.get("x").getAsInt()+p.get("x").getAsInt(),b.get("y").getAsInt()+p.get("y").getAsInt(),b.get("z").getAsInt()+p.get("z").getAsInt())))return b.get("file").getAsString()+"@"+b.get("x").getAsInt()+","+b.get("y").getAsInt()+","+b.get("z").getAsInt();
      }
    }
    return null;
  }
  static boolean occupied(JsonObject town,JsonObject pantry){
    if(pantry.get("retired").getAsBoolean())return false;
    return town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).anyMatch(r->pantry.getAsJsonArray("occupants").contains(r.get("uuid"))&&pantry.get("home").getAsString().equals(home(town,r)));
  }
  static void homeReady(ServerWorld w,JsonObject town,JsonObject p) {
    if(!occupied(town,p))return;
    boolean loadedBed=false;
    for(var raw:town.getAsJsonArray("residents")) {var r=raw.getAsJsonObject();if(p.getAsJsonArray("occupants").contains(r.get("uuid"))&&p.get("home").getAsString().equals(home(town,r))){var bed=BlockPos.fromLong(r.get("bed").getAsLong());if(w.isChunkLoaded(bed)&&w.getBlockState(bed).getBlock() instanceof BedBlock)loadedBed=true;}}
    if(!loadedBed)throw new IllegalArgumentException("Load/restore a household assigned bed before food delivery");
  }
  static void reconcileHomes(ServerWorld w,JsonObject town) {
    boolean changed=false;
    for(var e:rows(town)){
      var p=e.getAsJsonObject();if(p.get("retired").getAsBoolean())continue;
      var at=BlockPos.fromLong(p.get("at").getAsLong());boolean destroyed=false;
      if(w.isChunkLoaded(at))try{inventory(w,p);}catch(IllegalArgumentException ex){destroyed=true;}
      if(destroyed||!occupied(town,p)){p.addProperty("retired",true);p.add("targets",new JsonArray());p.addProperty("reason",destroyed?"Pantry destroyed/replaced: obsolete requests cleared; dropped food stays real, carried food returns":"Occupants moved: obsolete food requests cleared; return real surplus");changed=true;}
    }
    if(changed)SettlementState.get(w).checkpoint(w);
  }
  static JsonObject recoverConfiguration(ServerWorld w,JsonObject town,NbtCompound custody) {
    try{return row(town,custody.getString("pantry"));}catch(IllegalArgumentException missing){
      var saved=JsonParser.parseString(custody.getString("pantrySnapshot")).getAsJsonObject();
      if(!saved.get("id").getAsString().equals(custody.getString("pantry"))||!saved.get("home").getAsString().equals(custody.getString("home")))throw new IllegalArgumentException("Pantry WAL configuration identity mismatch; preserve original payload");
      // Native WAL retains approval/configuration, never item JSON. Lost/stale town
      // projection restores a RETIRED request so actual paid food returns safely.
      saved.addProperty("retired",true);saved.add("targets",new JsonArray());saved.addProperty("reason","Recovered native pantry approval from paid WAL; obsolete requests cleared, real cargo returning");
      var next=rows(town).deepCopy();if(next.size()>=128)throw new IllegalArgumentException("Retained pantry recovery waits for history capacity");next.add(saved);
      var checked=new JsonObject();checked.add("pantries",next);rows(checked);town.add("pantries",next);SettlementState.get(w).checkpoint(w);return saved;
    }
  }
  static boolean isPantry(ServerWorld w,BlockPos at){
    return SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).anyMatch(t->rows(t).asList().stream().map(JsonElement::getAsJsonObject).anyMatch(p->StorekeeperService.aliases(w,at,BlockPos.fromLong(p.get("at").getAsLong()))));
  }
  static Inventory inventory(ServerWorld w,JsonObject p) {
    var at=BlockPos.fromLong(p.get("at").getAsLong());
    if(!w.isChunkLoaded(at))throw new IllegalArgumentException("Pantry unloaded: stock unknown; load original chunk");
    var be=w.getBlockEntity(at);var inv=NativeInventories.at(w,at);
    var identity=be==null?null:((AttachmentTarget)be).getAttached(NativeStoreCustody.IDENTITY);
    if(inv==null||inv.size()!=27||identity==null||!identity.containsUuid("id")||!identity.getUuid("id").toString().equals(p.get("identity").getAsString()))throw new IllegalArgumentException("Pantry destroyed/replaced: dropped food stays real; retire assignment, return carried food, explicitly assign replacement");
    return inv;
  }
  static Map<String,Integer> counts(Inventory inventory){var result=new TreeMap<String,Integer>();for(int n=0;n<inventory.size();n++){var i=inventory.getStack(n);if(!i.isEmpty())result.merge(Registries.ITEM.getId(i.getItem()).toString(),i.getCount(),Integer::sum);}return result;}
  static int target(JsonObject p,String item){if(p.get("retired").getAsBoolean())return 0;for(var raw:p.getAsJsonArray("targets")){var t=raw.getAsJsonObject();if(t.get("item").getAsString().equals(item))return t.get("count").getAsInt();}return 0;}
  static int empty(Inventory inv){for(int n=0;n<inv.size();n++)if(!FactionCustody.reserved(inv,n)&&inv.getStack(n).isEmpty())return n;return -1;}
  static List<Map.Entry<String,NbtCompound>> transfers(ServerWorld w) {
    var journal=ServiceCustody.journal(w);var result=new ArrayList<Map.Entry<String,NbtCompound>>();for(var id:journal.ids()){var r=journal.get(id);if(PantryCustody.is(r))result.add(Map.entry(id,r));}return result;
  }
  static boolean assigned(ServerWorld w,WorkerEntity worker){if(!worker.role().equals("storekeeper")&&worker.pantryPackReceipts.isEmpty())return false;return transfers(w).stream().anyMatch(e->e.getValue().getUuid("staff").equals(worker.getUuid())&&active(e.getValue()));}
  static boolean active(NbtCompound r){return PantryRecovery.pending(r)||!NativeCustody.terminal(r)||r.getString("phase").equals("done")&&r.getString("pantryLeg").equals("pickup")&&!r.getBoolean("settled");}
  static boolean reserved(ServerWorld w,BlockPos at,int slot) {
    NativeStoreCustody.Slot physical;
    try {var slots=NativeStoreCustody.slots(w,at);if(slot<0||slot>=slots.size())return false;physical=slots.get(slot);}catch(IllegalArgumentException ex){return true;}
    for(var e:transfers(w)){var r=e.getValue();var source=r.getCompound("source");if(r.getString("phase").equals("extract")&&!PantryCustody.pack(source)&&source.getLong("pos")==physical.entity().getPos().asLong()&&source.getInt("slot")==physical.index())return true;}return false;
  }
  static boolean inFlight(ServerWorld w,String pantry){return transfers(w).stream().anyMatch(e->e.getValue().getString("pantry").equals(pantry)&&active(e.getValue()));}
  static boolean hasRequests(JsonObject town) {
    return rows(town).asList().stream().map(JsonElement::getAsJsonObject)
        .anyMatch(p->!p.get("retired").getAsBoolean()&&!p.getAsJsonArray("targets").isEmpty());
  }
  /** No ordinary work permission is waived: only the original paid payload after
   * checked permanent-removal/source-prefix proof can use this return resolver. */
  static NbtCompound recoveryStore(ServerWorld w,NbtCompound r,NativeStoreCustody adapter)throws IOException {
    var item=ItemStack.fromNbt(w.getRegistryManager(),r.getCompound(PantryRecovery.LOSS).getCompound("payload"))
        .orElseThrow(()->new IOException("Preserve original pantry recovery components"));
    var originals=new ArrayList<NbtCompound>();
    if(!PantryCustody.pack(r.getCompound("source")))originals.add(r.getCompound("source"));
    String parent=r.getString("parent");var old=parent.isEmpty()?null:ServiceCustody.journal(w).get(parent);
    if(old!=null&&!PantryCustody.pack(old.getCompound("source")))originals.add(old.getCompound("source"));
    for(var address:originals)try{
      var slot=adapter.slot(address);ServiceEngine.store(w,slot.entity().getPos(),null,false);
      for(int n=0;n<slot.inventory().size();n++)if(!FactionCustody.reserved(slot.inventory(),n)&&slot.inventory().getStack(n).isEmpty()&&item.getCount()<=slot.inventory().getMaxCount(item)){var out=address.copy();out.putInt("slot",n);return out;}
    }catch(IllegalArgumentException ex){/* Pinned original missing/full: try current explicitly linked communal storage. */}
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject)
        .filter(t->t.get("id").getAsString().equals(r.getString("village"))).findFirst().orElse(null);
    if(town!=null)for(var at:StorekeeperService.publicStores(town))try{
      if(isPantry(w,at))continue;ServiceEngine.store(w,at,null,false);
      for(var slot:NativeStoreCustody.slots(w,at))if(!FactionCustody.reserved(slot.inventory(),slot.index())&&slot.inventory().getStack(slot.index()).isEmpty()&&item.getCount()<=slot.inventory().getMaxCount(item)){
        var address=adapter.address(slot);NativeStoreCustody.persist(w,slot.entity().getPos());return address;
      }
    }catch(IllegalArgumentException ex){/* Unknown/unloaded/full stores retain exact private payload. */}
    throw new IOException("Removed Storekeeper's original food retained: load original/approved communal store and clear an accessible empty slot");
  }
  static BlockPos stand(ServerWorld w,BlockPos at,WorkerEntity worker){ServiceEngine.store(w,at,worker,false);if(w.getBlockState(at).getBlock() instanceof net.minecraft.block.ChestBlock&&w.getBlockState(at.up()).isSolidBlock(w,at.up()))throw new IllegalArgumentException("Blocked chest lid: clear the block above pantry/source");for(var d:Direction.Type.HORIZONTAL){var p=at.offset(d);if(w.isChunkLoaded(p)&&w.getBlockState(p).isAir()&&w.getBlockState(p.up()).isAir()&&w.getBlockState(p.down()).isSolidBlock(w,p.down()))return p;}throw new IllegalArgumentException("Blocked food store: clear a standing space and walking route");}
  static boolean walk(ServerWorld w,WorkerEntity worker,BlockPos at){var p=stand(w,at,worker);if(!p.isWithinDistance(worker.getPos(),1.8)){worker.getNavigation().startMovingTo(p.getX()+.5,p.getY(),p.getZ()+.5,.65);WorkerEngine.status(worker,"Carrying/reserving household food: walking to "+at.toShortString()+"; clear route if blocked");return false;}worker.getNavigation().stop();return true;}
  record Move(BlockPos source,BlockPos destination,int slot,boolean surplus){}
  static Move next(ServerWorld w,JsonObject town,JsonObject p,WorkerEntity staff) {
    homeReady(w,town,p);var at=BlockPos.fromLong(p.get("at").getAsLong());var inv=inventory(w,p);var have=counts(inv);
    var links=StorekeeperService.publicStores(town).stream().filter(s->!isPantry(w,s)).toList();
    boolean retainedSurplus=false;
    for(int slot=0;slot<inv.size();slot++){
      var i=inv.getStack(slot);String id=Registries.ITEM.getId(i.getItem()).toString();
      if(i.isEmpty()||!food(id)||FactionCustody.reserved(inv,slot)||have.get(id)<=target(p,id)||reserved(w,at,slot))continue;
      if(!wholeSurplus(have.get(id),target(p,id),i.getCount())){retainedSurplus=true;continue;}
      for(var dest:links){var out=NativeInventories.at(w,dest);if(out!=null&&empty(out)>=0)return new Move(at,dest,slot,true);}
      throw new IllegalArgumentException("Surplus return waits: load communal store and clear one empty slot");
    }
    if(!occupied(town,p))return null;
    for(var raw:p.getAsJsonArray("targets")){
      var t=raw.getAsJsonObject();String item=t.get("item").getAsString();int missing=t.get("count").getAsInt()-have.getOrDefault(item,0);if(missing<=0)continue;
      if(empty(inv)<0)throw new IllegalArgumentException("Pantry full: clear one empty slot for real food");
      for(var source:links){var from=NativeInventories.at(w,source);if(from==null)continue;var own=StorekeeperService.target(StorekeeperService.rule(town,source),item);var stock=counts(from).getOrDefault(item,0);
        for(int slot=0;slot<from.size();slot++){var i=from.getStack(slot);if(i.isEmpty()||FactionCustody.reserved(from,slot)||reserved(w,source,slot))continue;
          if(Registries.ITEM.getId(i.getItem()).toString().equals(item)&&i.getCount()<=missing&&(own==null||stock-i.getCount()>=own.get("max").getAsInt()))return new Move(source,at,slot,false);
        }
      }
      throw new IllegalArgumentException("Shortage: "+missing+" "+item+"; supply linked communal food, retain public reserves, split native stacks to fit target");
    }
    if(retainedSurplus)throw new IllegalArgumentException("Surplus retained: no whole native stack fits the excess without taking approved pantry stock; no food moved");
    return null;
  }
  static void status(ServerWorld w,JsonObject p,String text){if(p.has("reason")&&p.get("reason").getAsString().equals(text))return;p.addProperty("reason",text);SettlementState.get(w).checkpoint(w);}
  static boolean step(ServerWorld w,JsonObject town,WorkerEntity worker) {
    reconcileHomes(w,town);
    var all=transfers(w);
    var pending=all.stream().filter(e->e.getValue().getUuid("staff").equals(worker.getUuid())&&active(e.getValue())).toList();
    try{
      if(town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||town.has("pending")&&!town.get("pending").isJsonNull())throw new IllegalArgumentException("Settlement work paused; original carried pantry food retained");
      StorekeeperService.credentials(w,town,worker);
      if(!pending.isEmpty()){
        var entry=pending.getFirst();var r=entry.getValue();
        if(!NativeCustody.terminal(r)){WorkerEngine.status(worker,"Native pantry custody pending: load endpoints and original staff; paid food preserved");return true;}
        // Re-adopt from terminal native pickup WAL even if town JSON was stale/lost.
        var p=recoverConfiguration(w,town,r);
        if(all.stream().anyMatch(e->e.getValue().getString("parent").equals(entry.getKey())&&!e.getValue().getString("phase").equals("aborted")&&!e.getValue().getBoolean("returning")))return true;
        int slot=r.getInt("packSlot");var item=worker.pack().getStack(slot);
        if(item.isEmpty()){
          RouteEntityIO.persist(w,worker,(name,after)->{});var settled=r.copy();settled.putBoolean("settled",true);ServiceCustody.journal(w).put(entry.getKey(),settled);status(w,p,"Player collected carried food or native death drops: no refund/replacement");return true;
        }
        var expected=Registries.ITEM.getId(item.getItem()).toString();
        if(!expected.equals(r.getString("item"))||item.getCount()!=r.getInt("count"))throw new IllegalArgumentException("Carried slot edited: preserve player items; remove edited slot contents to clear old request (no refund)");
        var dest=BlockPos.fromLong(r.getLong("foodDestination"));boolean returning=r.getBoolean("surplus");
        if(returning)dest=StorekeeperService.publicStores(town).stream().filter(at->!isPantry(w,at)).filter(at->{var inv=NativeInventories.at(w,at);return inv!=null&&empty(inv)>=0;}).findFirst().orElseThrow(()->new IllegalArgumentException("Surplus return waits: clear a loaded approved communal slot"));
        if(!returning){
          boolean accepts=false;var pantryAt=BlockPos.fromLong(p.get("at").getAsLong());
          if(!w.isChunkLoaded(pantryAt))throw new IllegalArgumentException("Pantry unloaded: real food remains carried; stock unknown");
          homeReady(w,town,p);try{accepts=occupied(town,p)&&target(p,expected)-counts(inventory(w,p)).getOrDefault(expected,0)>=item.getCount();}catch(IllegalArgumentException ex){/* Native original missing: route already-paid food to approved communal return. */}
          if(!accepts){dest=StorekeeperService.publicStores(town).stream().filter(at->!isPantry(w,at)).filter(at->{var inv=NativeInventories.at(w,at);return inv!=null&&empty(inv)>=0;}).findFirst().orElseThrow(()->new IllegalArgumentException("Changed target/home/pantry: clear a loaded communal slot for retained food return"));returning=true;}
        }
        if(empty(ServiceEngine.store(w,dest,worker,false))<0)throw new IllegalArgumentException("Delivery full: clear one empty slot; real food remains carried");
        if(!walk(w,worker,dest))return true;
        // Native pickup WAL is the authority for this drop. The full metadata is
        // captured anew from the actual live carried item, never from JSON.
        PantryCustody.begin(w,town,p.get("id").getAsString(),p.get("home").getAsString(),worker,BlockPos.fromLong(r.getLong("foodSource")),slot,dest,slot,false,returning,entry.getKey());
        status(w,p,returning?"Real carried surplus returning":"Real carried food delivering");return true;
      }
      for(var raw:rows(town)){
        var p=raw.getAsJsonObject();if(inFlight(w,p.get("id").getAsString()))continue;
        try{
          var move=next(w,town,p,worker);if(move==null){status(w,p,occupied(town,p)?"Targets satisfied; no automatic food consumption":"Retired: real food drained or player collected it");continue;}
          int packSlot=empty(worker.pack());if(packSlot<0)throw new IllegalArgumentException("Storekeeper carried pack full: clear one slot");
          if(!walk(w,worker,move.source())){status(w,p,"Food requested: Storekeeper walking to source");return true;}
          // One synchronous final plan and debit. Existing extract WALs reserve
          // exact slots across workers/reload; live removal precedes next planning.
          var current=next(w,town,p,worker);if(!move.equals(current))throw new IllegalArgumentException("Food/target changed while walking; replanning without debit");
          PantryCustody.begin(w,town,p.get("id").getAsString(),p.get("home").getAsString(),worker,move.source(),move.slot(),move.destination(),packSlot,true,move.surplus(),null);
          status(w,p,"Food reserved in checked native pickup custody");return true;
        }catch(IllegalArgumentException ex){status(w,p,ex.getMessage());}
      }
      return false;
    }catch(IOException | IllegalArgumentException ex){WorkerEngine.status(worker,"Pantry waits: "+ex.getMessage());for(var e:pending)try{status(w,row(town,e.getValue().getString("pantry")),ex.getMessage());}catch(IllegalArgumentException ignored){}return true;}
  }
  static void nativeReady(ServerWorld w,NbtCompound r,boolean returning) throws IOException {
    var entity=w.getEntity(r.getUuid("staff"));if(!(entity instanceof WorkerEntity staff)||!staff.isAlive())throw new IOException("Load original living Storekeeper; paid native food retained");
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").getAsString().equals(r.getString("village"))).findFirst().orElseThrow(()->new IOException("Restore original household settlement; native food retained"));
    StorekeeperService.credentials(w,town,staff);
    if(town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||town.has("pending")&&!town.get("pending").isJsonNull())throw new IOException("Settlement work paused; real pantry food retained");
    if(FactionCustody.busy(staff)||!RouteNativeCustody.packAvailable(staff))throw new IOException("Storekeeper pack has other pending native custody");
    var at=BlockPos.fromLong(r.getLong(r.getString("pantryLeg").equals("pickup")?"foodSource":"foodDestination"));
    if(returning&&r.getString("pantryLeg").equals("drop"))at=staff.getBlockPos();
    if(!returning&&!walk(w,staff,at))throw new IOException("Storekeeper walking to native food endpoint; paid food retained");
  }
  static boolean cancelDrop(ServerWorld w,NbtCompound r) {
    if(!r.getString("pantryLeg").equals("drop")||r.getBoolean("returning"))return false;
    // Once a durable credit receipt exists, complete it; a subsequently lowered
    // target becomes a NEW surplus return, never a refund of the same output.
    if(r.getString("phase").equals("admit"))return false;
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").getAsString().equals(r.getString("village"))).findFirst().orElse(null);
    if(town==null)return true;
    if(r.getBoolean("surplus")){
      var dest=BlockPos.fromLong(r.getCompound("destination").getLong("pos"));if(!w.isChunkLoaded(dest))throw new IllegalArgumentException("Return store unloaded: exact paid cargo retained");
      if(StorekeeperService.publicStores(town).stream().noneMatch(at->StorekeeperService.aliases(w,at,dest)))return true;
      var be=w.getBlockEntity(dest);var identity=be==null?null:((AttachmentTarget)be).getAttached(NativeStoreCustody.IDENTITY);
      return NativeInventories.at(w,dest)==null||identity==null||!identity.containsUuid("id")||!identity.getUuid("id").equals(r.getCompound("destination").getUuid("store"));
    }
    reconcileHomes(w,town);JsonObject p;
    try{p=row(town,r.getString("pantry"));}catch(IllegalArgumentException ex){return true;}
    if(!occupied(town,p))return true;
    homeReady(w,town,p);
    var at=BlockPos.fromLong(p.get("at").getAsLong());if(!w.isChunkLoaded(at))throw new IllegalArgumentException("Pantry unloaded during paid delivery: native custody retained");
    try{return target(p,r.getString("item"))-counts(inventory(w,p)).getOrDefault(r.getString("item"),0)<r.getInt("count");}catch(IllegalArgumentException ex){return true;}
  }
  public static JsonObject assign(ServerWorld w,JsonObject town,JsonObject resident,BlockPos at,String player) {
    String home=home(town,resident);if(home==null||player==null||player.isBlank())throw new IllegalArgumentException("Explicit player approval and a housed resident required");
    var bed=BlockPos.fromLong(resident.get("bed").getAsLong());if(!w.isChunkLoaded(bed)||!(w.getBlockState(bed).getBlock() instanceof BedBlock))throw new IllegalArgumentException("Load/restore household bed first");
    if(!at.isWithinDistance(bed,32))throw new IllegalArgumentException("Choose pantry within 32 blocks of household bed");
    var inv=NativeInventories.at(w,at);if(inv==null||inv.size()!=27)throw new IllegalArgumentException("Look at a separate single chest or barrel");
    if(town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).anyMatch(r->{var e=w.getEntity(UUID.fromString(r.get("uuid").getAsString()));return e instanceof WorkerEntity staff&&staff.work.contains("store")&&StorekeeperService.aliases(w,BlockPos.fromLong(staff.work.getLong("store")),at);}))throw new IllegalArgumentException("Already a personal work store: choose a separate pantry");
    if(isPantry(w,at)||SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).anyMatch(t->StorekeeperService.publicStores(t).stream().anyMatch(s->StorekeeperService.aliases(w,s,at))))throw new IllegalArgumentException("Pantry already assigned or communal; choose separate storage");
    if(rows(town).asList().stream().map(JsonElement::getAsJsonObject).anyMatch(p->!p.get("retired").getAsBoolean()&&p.get("home").getAsString().equals(home)))throw new IllegalArgumentException("Household already has pantry: retire/drain/release it first");
    if(rows(town).size()>=128)throw new IllegalArgumentException("Pantry history full: release drained retired assignments");
    var journal=ServiceCustody.journal(w);var physical=NativeStoreCustody.slots(w,at).getFirst();var address=new NativeStoreCustody(w,"pantry-assignment",journal).address(physical);
    try{NativeStoreCustody.persist(w,at);}catch(IOException ex){throw new IllegalArgumentException("Pantry identity save failed; items untouched",ex);}
    var p=new JsonObject();p.addProperty("version",1);p.addProperty("id","pantry:"+UUID.randomUUID());p.addProperty("home",home);p.addProperty("at",at.asLong());p.addProperty("identity",address.getUuid("store").toString());p.addProperty("authorizedBy",player);p.addProperty("retired",false);p.addProperty("reason","Assigned by player; set food targets");p.add("targets",new JsonArray());
    var occupants=new JsonArray();for(var r:town.getAsJsonArray("residents"))if(home.equals(home(town,r.getAsJsonObject())))occupants.add(r.getAsJsonObject().get("uuid").deepCopy());p.add("occupants",occupants);
    var next=rows(town).deepCopy();next.add(p);town.add("pantries",next);SettlementState.get(w).checkpoint(w);return p;
  }
  public static void target(ServerWorld w,JsonObject town,String id,String item,int count){validateTarget(item,count);var p=row(town,id);if(p.get("retired").getAsBoolean())throw new IllegalArgumentException("Choose active pantry");int previous=target(p,item);var next=new JsonArray();for(var e:p.getAsJsonArray("targets"))if(!e.getAsJsonObject().get("item").getAsString().equals(item))next.add(e.deepCopy());if(count>0){if(next.size()>=16)throw new IllegalArgumentException("At most sixteen food targets");var t=new JsonObject();t.addProperty("item",item);t.addProperty("count",count);next.add(t);}if(count>previous&&targetSlots(next)>27)throw new IllegalArgumentException("Target increase needs "+targetSlots(next)+" native stack slots; this pantry has 27. Lower targets; existing food and saved targets are unchanged");p.add("targets",next);status(w,p,"Approved food target updated; native cargo revalidates before delivery");SettlementState.get(w).checkpoint(w);}
  public static void retire(ServerWorld w,JsonObject town,String id){var p=row(town,id);p.addProperty("retired",true);p.add("targets",new JsonArray());status(w,p,"Retired: requests cleared; return real surplus and carried food");SettlementState.get(w).checkpoint(w);}
  public static void release(ServerWorld w,JsonObject town,String id){var p=row(town,id);if(!p.get("retired").getAsBoolean()||inFlight(w,id))throw new IllegalArgumentException("Retire and finish retained native custody first");var at=BlockPos.fromLong(p.get("at").getAsLong());if(!w.isChunkLoaded(at))throw new IllegalArgumentException("Load original pantry chunk before release");Inventory inv=null;try{inv=inventory(w,p);}catch(IllegalArgumentException ex){/* Destroyed original has only real world drops, never refunded. */}if(inv!=null&&counts(inv).entrySet().stream().anyMatch(e->food(e.getKey())&&e.getValue()>0))throw new IllegalArgumentException("Return/remove remaining native food first");rows(town).remove(p);SettlementState.get(w).checkpoint(w);}
  public static void assignLook(ServerPlayerEntity player,JsonObject town,int index){
    if(index<1||index>town.getAsJsonArray("residents").size())throw new IllegalArgumentException("Choose resident number from workers");
    var start=player.getEyePos();var hit=player.getServerWorld().raycast(new RaycastContext(start,start.add(player.getRotationVec(1).multiply(6)),RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,player));if(hit.getType()!=HitResult.Type.BLOCK)throw new IllegalArgumentException("Look at approved single pantry chest/barrel within six blocks");
    assign(player.getServerWorld(),town,town.getAsJsonArray("residents").get(index-1).getAsJsonObject(),hit.getBlockPos(),player.getUuidAsString());show(player,town);
  }
  public static void show(ServerPlayerEntity player,JsonObject town){var w=player.getServerWorld();reconcileHomes(w,town);for(var raw:rows(town)){var p=raw.getAsJsonObject();String text=p.get("id").getAsString()+" · "+p.get("home").getAsString()+" · "+p.get("reason").getAsString();try{var have=counts(inventory(w,p));for(var e:p.getAsJsonArray("targets")){var t=e.getAsJsonObject();String item=t.get("item").getAsString();int actual=have.getOrDefault(item,0),target=t.get("count").getAsInt();int reserved=transfers(w).stream().map(Map.Entry::getValue).filter(r->r.getString("pantry").equals(p.get("id").getAsString())&&active(r)&&!r.getBoolean("surplus")&&r.getString("pantryLeg").equals("pickup")).mapToInt(r->r.getInt("count")).sum();text+="\n"+item+": "+actual+" / "+target+", shortage "+Math.max(0,target-actual)+", reserved/carried "+reserved;}}catch(IllegalArgumentException ex){text+="\n"+ex.getMessage();}player.sendMessage(Text.literal(text),false);}
    player.sendMessage(Text.literal("/livingvillages pantryassign <resident>: look at separate single chest/barrel near home. pantrytarget <pantry:id> \"minecraft:bread\" <0–3456>; pantryretire <id>; pantryrelease <id>. Target increases share27 native stack slots; old larger targets may be lowered. Whole surplus stacks never take approved target stock; an indivisible excess stays put. Clear walking routes/load chunks. No food is consumed automatically; carried food returns when targets/home change. Player collection never creates a refund. Staff loss retains native WAL or real drops."),false);
  }
  private HouseholdPantries(){}
}
