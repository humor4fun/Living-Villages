package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Configured field production; legacy unconfigured farming remains in WorkerFarming. */
public final class FarmerOrders {
  static CropBlock block(String name) {
    return (CropBlock)switch(name){case "carrot"->Blocks.CARROTS;case "potato"->Blocks.POTATOES;case "beetroot"->Blocks.BEETROOTS;default->Blocks.WHEAT;};
  }
  static Item produce(String name) {return switch(name){case "carrot"->Items.CARROT;case "potato"->Items.POTATO;case "beetroot"->Items.BEETROOT;default->Items.WHEAT;};}
  static boolean plain(ItemStack s) {
    if(s.isEmpty())return false;var copy=s.copy();if(copy.isDamageable())copy.setDamage(0);
    return ItemStack.areItemsAndComponentsEqual(copy,new ItemStack(s.getItem()));
  }
  static boolean take(Inventory inv, Item item, int amount) {
    int total=0;for(int n=0;n<inv.size();n++)if(!FactionCustody.reserved(inv,n)&&inv.getStack(n).isOf(item)&&plain(inv.getStack(n)))total+=inv.getStack(n).getCount();
    if(total<amount)return false;
    for(int n=0;n<inv.size()&&amount>0;n++){var s=inv.getStack(n);if(!FactionCustody.reserved(inv,n)&&s.isOf(item)&&plain(s)){int used=Math.min(s.getCount(),amount);s.decrement(used);amount-=used;}}
    return true;
  }
  static int hoe(Inventory inv) {
    for(int n=0;n<inv.size();n++){var s=inv.getStack(n);if(!FactionCustody.reserved(inv,n)&&s.getItem() instanceof HoeItem && plain(s)&&s.getDamage()<s.getMaxDamage())return n;}
    throw new IllegalArgumentException("Supply an ordinary usable hoe in the linked field store");
  }
  static List<BlockPos> cells(BlockPos site) {
    var out=new ArrayList<BlockPos>();for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(x!=0||z!=0)out.add(site.add(x,0,z));return out;
  }
  static JsonObject plan(NbtCompound entry) {return FarmerPlan.validate(JsonParser.parseString(entry.getString("plan")).getAsJsonObject());}
  static void validateSite(ServerWorld w, BlockPos site, WorkerEntity worker) {
    for(var p:cells(site)){
      if(!new ChunkPos(site).equals(new ChunkPos(p))||!w.isChunkLoaded(p))throw new IllegalArgumentException("Keep the entire 5 by 5 field inside one loaded chunk (center coordinates 2–13 within chunk)");
      if(WorkerEngine.blocked(w,p,worker)||WorkerEngine.blocked(w,p.down(),worker)||w.getBlockEntity(p)!=null||w.getBlockEntity(p.down())!=null)throw new IllegalArgumentException("Field overlaps a protected site");
    }
  }
  private static final Map<ServerWorld,Integer> RECOVERY_CURSOR=new WeakHashMap<>();
  static void recoverOwned(ServerWorld w,String owner,BlockPos site) {
    if(!w.isChunkLoaded(site))return; // Never force-load an absent owner or field.
    var entry=FarmerFieldCustody.get(w,site,owner);ClerkSources.field(w,owner,entry);if(!entry.contains("pending"))return;
    try{FarmerFieldCustody.recover(w,site,owner,entry,(name,post)->{});}
    catch(IOException ex){throw new IllegalArgumentException("Retained field custody needs storage repair",ex);}
  }
  static void reconcile(ServerWorld w) {
    var entries=new ArrayList<>(FarmerFieldIndex.open(w).entries().entrySet());if(entries.isEmpty())return;
    int cursor=Math.floorMod(RECOVERY_CURSOR.getOrDefault(w,0),entries.size());RECOVERY_CURSOR.put(w,cursor+1);
    var entry=entries.get(cursor);
    try{recoverOwned(w,entry.getKey(),BlockPos.fromLong(entry.getValue()));}
    catch(RuntimeException ex){LivingVillages.LOGGER.debug("Native Farmer output retained for {}: {}",entry.getKey(),ex.getMessage());}
  }
  public static boolean assigned(ServerWorld w, WorkerEntity worker) {
    if(!worker.role().equals("farmer"))return false;
    var site=FarmerFieldIndex.open(w).site(worker.getUuidAsString());
    if(site==null)return worker.work.getBoolean("cropOrders");
    worker.work.putLong("site",site);worker.work.putBoolean("cropOrders",true);
    if(w.isChunkLoaded(BlockPos.fromLong(site))){var e=FarmerFieldCustody.get(w,BlockPos.fromLong(site),worker.getUuidAsString());if(!e.isEmpty())worker.work.putLong("store",e.getLong("store"));}
    return true;
  }
  public static void configure(ServerWorld w, JsonObject town, WorkerEntity worker, JsonObject requested) {
    NativeFactions.requireFriendly(town);FactionCustody.requireIdle(worker);
    if(!worker.role().equals("farmer"))throw new IllegalArgumentException("Assign a Farmer first");
    if(ServiceEngine.assigned(w,worker))throw new IllegalArgumentException("Finish the active service delivery before configuring a field");
    assigned(w,worker);
    if(!worker.work.contains("store"))throw new IllegalArgumentException("Link a single chest/barrel in the field chunk first");
    var site=worker.work.contains("site")?BlockPos.fromLong(worker.work.getLong("site")):WorkerEngine.site(w,town,worker);
    validateSite(w,site,worker);if(!BlockPos.fromLong(worker.work.getLong("store")).isWithinDistance(site,5))throw new IllegalArgumentException("Place the field store within five blocks of the field center");var owner=worker.getUuidAsString();var all=FarmerFieldCustody.fields(w,site);
    var entry=all.getCompound(owner).copy();
    if(entry.contains("pending"))throw new IllegalArgumentException("Finish/review retained field custody before changing orders");
    if(entry.isEmpty()){
      if(all.getSize()>=64)throw new IllegalArgumentException("Field chunk history full; preserve existing journals");
      entry=FarmerFieldCustody.create(w,site,BlockPos.fromLong(worker.work.getLong("store")));
      String legacy=worker.work.getString("crop");entry.putString("crop",FarmerPlan.CROPS.contains(legacy)?legacy:worker.work.getBoolean("surveyed")?"wheat":FarmerPlan.crop(requested));
    }else if(entry.getLong("store")!=worker.work.getLong("store"))throw new IllegalArgumentException("Restore the original field-store link before configuring this field");
    FarmerFieldIndex.open(w).register(owner,site.asLong());
    entry.putString("plan",FarmerPlan.validate(requested).toString());entry.putBoolean("switching",true);entry.putInt("cursor",0);
    FarmerFieldCustody.save(w,site,owner,entry);
    worker.work.putBoolean("cropOrders",true);
  }
  public static void field(ServerWorld w, WorkerEntity worker, BlockPos at) {
    FactionCustody.requireIdle(worker);
    if(!worker.role().equals("farmer"))throw new IllegalArgumentException("Assign a Farmer first");
    if(assigned(w,worker))throw new IllegalArgumentException("Configured fields keep their native journal and site; use crop orders to change crops");
    validateSite(w,at,worker);worker.work.putLong("site",at.asLong());worker.work.remove("surveyed");
  }
  static boolean housed(ServerWorld w, JsonObject town, WorkerEntity worker) {
    if(worker.hostile()!=NativeFactions.hostile(town))return false;
    // New saved membership is authoritative; blank legacy membership retains
    // its original roster/bed fallback rather than rewriting old residents.
    if(!worker.settlement().isBlank()&&(!town.has("id")||!worker.settlement().equals(town.get("id").getAsString())))return false;
    for(var r:town.getAsJsonArray("residents")){var resident=r.getAsJsonObject();if(resident.get("uuid").getAsString().equals(worker.getUuidAsString())&&resident.has("bed")){
      var bed=BlockPos.fromLong(resident.get("bed").getAsLong());return w.isChunkLoaded(bed)&&w.getBlockState(bed).getBlock() instanceof BedBlock;
    }}return false;
  }
  public static void step(ServerWorld w, JsonObject town, WorkerEntity worker) {
    FactionCustody.requireIdle(worker);
    assigned(w,worker);
    var site=BlockPos.fromLong(worker.work.getLong("site"));var owner=worker.getUuidAsString();
    var entry=FarmerFieldCustody.get(w,site,owner);
    if(entry.isEmpty())throw new IllegalArgumentException("Original field journal missing; preserve chunk backups");
    if(entry.contains("pending")){
      try{FarmerFieldCustody.recover(w,site,owner,entry,(name,post)->{});}catch(IOException ex){throw new IllegalArgumentException("Field save failed; native custody retained",ex);}return;
    }
    if(!worker.isAlive()||!housed(w,town,worker))throw new IllegalArgumentException("Farmer needs a loaded intact assigned bed");
    validateSite(w,site,worker);var inv=FarmerFieldCustody.store(w,entry);
    var storeAt=BlockPos.fromLong(entry.getLong("store"));
    if(!storeAt.isWithinDistance(worker.getPos(),8)){WorkerEngine.go(worker,storeAt);return;}
    ServiceEngine.store(w,storeAt,worker); // Public standing access and native equipment validation.
    var p=plan(entry);if(p.get("done").getAsBoolean()){WorkerEngine.status(worker,FarmerPlan.summary(p));return;}
    var available=FarmerFieldCustody.available(inv);int tool=hoe(available.inventory());var crop=block(entry.getString("crop"));var cells=cells(site);
    boolean switching=entry.getBoolean("switching"),draining=switching||p.get("draining").getAsBoolean()||p.get("progress").getAsInt()>=p.get("quota").getAsInt();
    if(draining&&cells.stream().noneMatch(at->w.getBlockState(at).isOf(crop))){
      if(switching){entry.putBoolean("switching",false);entry.putString("crop",FarmerPlan.crop(p));}
      else{
        int index=p.get("index").getAsInt()+1;p.addProperty("completed",p.get("completed").getAsInt()+1);
        p.addProperty("done",index>=p.getAsJsonArray("crops").size()&&!p.get("repeat").getAsBoolean());
        p.addProperty("index",index%p.getAsJsonArray("crops").size());p.addProperty("progress",0);p.addProperty("draining",false);entry.putString("plan",p.toString());entry.putString("crop",FarmerPlan.crop(p));
      }
      entry.putInt("cursor",0);FarmerFieldCustody.save(w,site,owner,entry);return;
    }
    var at=cells.get(Math.floorMod(entry.getInt("cursor"),24));if(!WorkerEngine.go(worker,at))return;
    var next=entry.copy();next.putInt("cursor",(entry.getInt("cursor")+1)%24);
    var before=available.baseline();var planned=available.inventory();var water=site.down();var ground=w.getBlockState(at.down());var top=w.getBlockState(at);
    if(!w.getBlockState(water).isOf(Blocks.WATER)){
      if(entry.getBoolean("irrigated"))throw new IllegalArgumentException("Restore field irrigation water; player terrain preserved");
      if(WorkerEngine.blocked(w,water,worker)||!w.getBlockState(water).isIn(net.minecraft.registry.tag.BlockTags.DIRT)||w.getBlockEntity(water)!=null)throw new IllegalArgumentException("Irrigation site changed");
      if(!take(planned,Items.WATER_BUCKET,1))throw new IllegalArgumentException("Supply a real water bucket to the field store");
      if(!NativeInventories.add(planned,List.of(new ItemStack(Items.BUCKET))))throw new IllegalArgumentException("Field store full; make room for the empty bucket");
      next.putBoolean("irrigated",true);FarmerFieldCustody.operation(w,site,owner,entry,water,w.getBlockState(water),Blocks.WATER.getDefaultState(),before,available.physical(),false,next);return;
    }
    next.putBoolean("irrigated",true);
    if(top.isOf(crop)&&crop.isMature(top)){
      var drops=Block.getDroppedStacks(top,w,at,null,worker,ItemStack.EMPTY);
      int amount=drops.stream().filter(s->s.isOf(produce(entry.getString("crop")))).mapToInt(ItemStack::getCount).sum();
      int progress=p.get("progress").getAsInt()+(switching?0:amount);boolean stop=draining||progress>=p.get("quota").getAsInt();
      if(!NativeInventories.add(planned,drops))throw new IllegalArgumentException("Field output full; native crop preserved");
      if(!stop&&!take(planned,WorkerFarming.seed(entry.getString("crop")),1))throw new IllegalArgumentException("Supply replanting stock; mature crop preserved");
      p.addProperty("progress",progress);p.addProperty("draining",!switching&&stop);next.putString("plan",p.toString());
      FarmerFieldCustody.operation(w,site,owner,entry,at,top,stop?Blocks.AIR.getDefaultState():crop.getDefaultState(),before,available.physical(),true,next);
    }else if(!draining&&top.isAir()){
      if(!(ground.getBlock() instanceof FarmlandBlock)){
        if(!ground.isIn(net.minecraft.registry.tag.BlockTags.DIRT))throw new IllegalArgumentException("Field soil changed; player edits preserved");
        var hoe=planned.getStack(tool);hoe.setDamage(hoe.getDamage()+1);if(hoe.getDamage()>=hoe.getMaxDamage())planned.setStack(tool,ItemStack.EMPTY);
        FarmerFieldCustody.operation(w,site,owner,entry,at.down(),ground,Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE,7),before,available.physical(),false,next);
      }else{
        if(!take(planned,WorkerFarming.seed(entry.getString("crop")),1))throw new IllegalArgumentException("Supply "+WorkerFarming.seed(entry.getString("crop")).getName().getString()+" in the field store");
        FarmerFieldCustody.operation(w,site,owner,entry,at,top,crop.getDefaultState(),before,available.physical(),false,next);
      }
    }else FarmerFieldCustody.live(w,site,owner,next); // Idle cursor has no inventory authority; ordinary chunk saving suffices.
    WorkerEngine.status(worker,FarmerPlan.summary(p));
  }
  static String readiness(ServerWorld w, JsonObject town, WorkerEntity worker) {
    try {
      if(FactionCustody.busy(worker))return "Faction custody pauses new field duty; other slots stay accessible";
      if(!worker.work.getBoolean("cropOrders"))return "Configure a Farmer crop order first";
      var site=BlockPos.fromLong(worker.work.getLong("site"));var e=FarmerFieldCustody.get(w,site,worker.getUuidAsString());
      if(e.isEmpty()||e.contains("pending"))return "Field journal missing or recovering; preserve original store and field";
      var p=plan(e);if(p.get("done").getAsBoolean())return FarmerPlan.summary(p);
      if(!housed(w,town,worker))return "Restore the Farmer's loaded assigned bed";
      if(ServiceEngine.assigned(w,worker))return "Assigned to a depot delivery";
      var inv=FarmerFieldCustody.store(w,e);hoe(inv);ServiceEngine.store(w,BlockPos.fromLong(e.getLong("store")),worker);
      if(NativeInventories.count(inv,WorkerFarming.seed(e.getString("crop")))==0)return "Supply native planting stock in the field store";
      boolean space=false;for(int n=0;n<inv.size();n++)if(!FactionCustody.reserved(inv,n)&&inv.getStack(n).isEmpty())space=true;
      if(!space)return "Free output capacity in the field store";
      if(!w.getBlockState(site.down()).isOf(Blocks.WATER))return "Supply irrigation water";
      if(town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||w.getTimeOfDay()%24000>=12000)return "Field work is paused or resting overnight";
      return null;
    }catch(RuntimeException ex){return ex.getMessage();}
  }
  /** Protect retained stock at the actual depot handoff, not only when queued. */
  static void delivery(ServerWorld w, WorkerEntity worker, Inventory source, ItemStack moving) {
    if(!worker.role().equals("farmer")||!assigned(w,worker))return;
    var e=FarmerFieldCustody.get(w,BlockPos.fromLong(worker.work.getLong("site")),worker.getUuidAsString());
    if(e.isEmpty()||e.contains("pending"))throw new IllegalArgumentException("Field journal missing or recovering; depot delivery paused");
    var p=plan(e);var crops=new HashSet<String>();for(var c:p.getAsJsonArray("crops"))crops.add(c.getAsString());crops.add(e.getString("crop"));
    for(String c:crops)if(moving.isOf(WorkerFarming.seed(c))&&NativeInventories.count(source,moving.getItem())-moving.getCount()<p.get("reserve").getAsInt())throw new IllegalArgumentException("Keep "+p.get("reserve").getAsInt()+" "+c+" planting items in the field store; move produce surplus instead");
  }
  private FarmerOrders() {}
}
