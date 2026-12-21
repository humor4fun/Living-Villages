package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.block.*;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.*;

/** Reuses the native checked single-chunk field custody, never entity item JSON. */
public final class GardenerOrders {
  static Block plant(String name){return switch(name){case "berries"->Blocks.SWEET_BERRY_BUSH;case "wheat"->Blocks.WHEAT;case "poppy"->Blocks.POPPY;case "dandelion"->Blocks.DANDELION;case "oak"->Blocks.OAK_SAPLING;default->throw new IllegalArgumentException("Unsupported garden plant");};}
  static Item seed(String name){return switch(name){case "berries"->Items.SWEET_BERRIES;case "wheat"->Items.WHEAT_SEEDS;case "poppy"->Items.POPPY;case "dandelion"->Items.DANDELION;case "oak"->Items.OAK_SAPLING;default->throw new IllegalArgumentException("Unsupported garden stock");};}
  static BlockPos pos(JsonObject cell){var a=cell.getAsJsonObject("at");return new BlockPos(a.get("x").getAsInt(),a.get("y").getAsInt(),a.get("z").getAsInt());}
  static JsonObject plan(net.minecraft.nbt.NbtCompound e){return GardenPlan.validate(JsonParser.parseString(e.getString("plan")).getAsJsonObject());}
  static boolean soil(String plant,BlockState state){return plant.equals("wheat")?state.isOf(Blocks.FARMLAND):state.isOf(Blocks.DIRT)||state.isOf(Blocks.GRASS_BLOCK);}
  static boolean mature(String name,BlockState s){return switch(name){case "berries"->s.get(SweetBerryBushBlock.AGE)==3;case "wheat"->((CropBlock)Blocks.WHEAT).isMature(s);case "oak"->false;default->true;};}
  static BlockPos station(ServerWorld w,JsonObject town,WorkerEntity staff){
    if(staff.role().equals("herbalist"))return HerbalistService.site(w,town,staff).at();
    if(!staff.isAlive()||!FarmerOrders.housed(w,town,staff))throw new IllegalArgumentException("Gardener needs a loaded intact assigned home bed");
    var resident=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("uuid").getAsString().equals(staff.getUuidAsString())).findFirst().orElseThrow();
    for(var raw:town.getAsJsonArray("completed")){var b=raw.getAsJsonObject();String file=b.get("file").getAsString();var row=NativeCatalog.byFile(file);
      if(!(staff.role().equals("herbalist")?Set.of("doctor","greenhouse"):Set.of("house_garden","greenhouse")).contains(row.get("id").getAsString()))continue;
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):NativeCatalog.template(row).getAsJsonArray("workplaces");
      for(var value:slots){var s=value.getAsJsonObject();if(!s.get("role").getAsString().equals("gardener")||!resident.has("slot")||!resident.get("slot").getAsString().equals(file+":"+s.get("slot").getAsString()))continue;
        var a=s.getAsJsonObject("station");var at=new BlockPos(b.get("x").getAsInt()+a.get("x").getAsInt(),b.get("y").getAsInt()+a.get("y").getAsInt(),b.get("z").getAsInt()+a.get("z").getAsInt());
        if(!w.isChunkLoaded(at)||!Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))throw new IllegalArgumentException("Restore/load assigned Gardener station");
        return at;
      }
    }throw new IllegalArgumentException("Assign Gardener to a completed garden house or greenhouse workstation");
  }
  static BlockPos approach(ServerWorld w,BlockPos at){for(var d:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){var p=at.offset(d);if(w.isChunkLoaded(p)&&w.getBlockState(p).isAir()&&w.getBlockState(p.up()).isAir()&&w.getBlockState(p.down()).isSolidBlock(w,p.down()))return p;}return null;}
  public static boolean assigned(ServerWorld w,WorkerEntity staff){
    if(!Set.of("gardener","herbalist").contains(staff.role()))return false;
    var site=FarmerFieldIndex.open(w).site(staff.getUuidAsString());if(site==null)return false;
    staff.work.putLong("site",site);staff.work.putBoolean("gardenOrders",true);
    if(w.isChunkLoaded(BlockPos.fromLong(site))){var e=FarmerFieldCustody.get(w,BlockPos.fromLong(site),staff.getUuidAsString());if(!e.isEmpty())staff.work.putLong("store",e.getLong("store"));}
    return true;
  }
  public static void register(ServerWorld w,JsonObject town,WorkerEntity staff,BlockPos site,String name,int reserve){
    NativeFactions.requireFriendly(town);FactionCustody.requireIdle(staff);
    if(!Set.of("gardener","herbalist").contains(staff.role())||assigned(w,staff)||ServiceEngine.assigned(w,staff))throw new IllegalArgumentException("Choose an idle Gardener with no registered plot");
    if(staff.role().equals("herbalist")&&!Set.of("poppy","dandelion").contains(name))throw new IllegalArgumentException("Herbalist cultivates poppy/dandelion; supply real mushrooms and honey separately");
    if(!GardenPlan.PLANTS.contains(name)||reserve<1||reserve>64)throw new IllegalArgumentException("Choose supported stock and reserve 1–64");
    if(!site.isWithinDistance(station(w,town,staff),16))throw new IllegalArgumentException("Choose a garden within sixteen blocks of assigned station");
    if(!staff.work.contains("store"))throw new IllegalArgumentException("Link a single garden chest/barrel first");
    var at=BlockPos.fromLong(staff.work.getLong("store"));if(!site.isWithinDistance(at,5))throw new IllegalArgumentException("Link garden store within five blocks in the same chunk");
    var p=new JsonObject();p.addProperty("kind","garden");p.addProperty("version",1);p.addProperty("reserve",reserve);p.addProperty("cursor",0);var cells=new JsonArray();
    for(int x=0;x<3;x+=2)for(int z=0;z<3;z+=2){var c=site.add(x,0,z);
      if(!new ChunkPos(c).equals(new ChunkPos(site))||!w.isChunkLoaded(c)||WorkerEngine.blocked(w,c,staff)||WorkerEngine.blocked(w,c.down(),staff)||!w.getBlockState(c).isAir()||!w.getBlockState(c.up()).isAir()||!soil(name,w.getBlockState(c.down()))||w.getBlockEntity(c.down())!=null||approach(w,c)==null)throw new IllegalArgumentException("Select four empty corner accessible cells on suitable soil outside buildings in one loaded chunk; player plants stay");
      cells.add(GardenPlan.cell(c.getX(),c.getY(),c.getZ(),name,Registries.BLOCK.getId(w.getBlockState(c.down()).getBlock()).toString()));
    }p.add("cells",cells);GardenPlan.validate(p);
    var e=FarmerFieldCustody.create(w,site,at);e.putString("plan",p.toString());
    // The shared index pins ownership across stale entity saves and reserves
    // the same plot against Farmers, other Gardeners and absent/dead owners.
    FarmerFieldIndex.open(w).register(staff.getUuidAsString(),site.asLong());
    FarmerFieldCustody.save(w,site,staff.getUuidAsString(),e);staff.work.putLong("site",site.asLong());staff.work.putBoolean("gardenOrders",true);
  }
  public static void assignStation(ServerWorld w,JsonObject town,WorkerEntity staff,BlockPos at){
    NativeFactions.requireFriendly(town);FactionCustody.requireIdle(staff);
    if(!Set.of("gardener","herbalist").contains(staff.role())||assigned(w,staff)||ServiceEngine.assigned(w,staff))throw new IllegalArgumentException("Choose an idle unconfigured Gardener");
    for(var raw:town.getAsJsonArray("completed")){var b=raw.getAsJsonObject();String file=b.get("file").getAsString();var row=NativeCatalog.byFile(file);if(!(staff.role().equals("herbalist")?Set.of("doctor","greenhouse"):Set.of("house_garden","greenhouse")).contains(row.get("id").getAsString()))continue;
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):NativeCatalog.template(row).getAsJsonArray("workplaces");
      for(var value:slots){var s=value.getAsJsonObject();if(!s.get("role").getAsString().equals(staff.role()))continue;var a=s.getAsJsonObject("station");var expected=new BlockPos(b.get("x").getAsInt()+a.get("x").getAsInt(),b.get("y").getAsInt()+a.get("y").getAsInt(),b.get("z").getAsInt()+a.get("z").getAsInt());
        if(!at.equals(expected)||!w.isChunkLoaded(at)||!Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))continue;
        String slot=file+":"+s.get("slot").getAsString();var residents=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).toList();
        if(residents.stream().anyMatch(r->r.has("slot")&&r.get("slot").getAsString().equals(slot)&&!r.get("uuid").getAsString().equals(staff.getUuidAsString())))throw new IllegalArgumentException("That Gardener station already has staff");
        var r=residents.stream().filter(v->v.get("uuid").getAsString().equals(staff.getUuidAsString())).findFirst().orElseThrow();r.addProperty("slot",slot);staff.work.putLong("station",at.asLong());staff.work.putString("stationType",s.get("stationType").getAsString());SettlementState.get(w).checkpoint(w);return;
      }
    }throw new IllegalArgumentException("Look at an intact unclaimed garden house/greenhouse Gardener station");
  }
  static StorekeeperService.Move demand(ServerWorld w,JsonObject town,WorkerEntity staff){
    if(!assigned(w,staff))return null;var e=FarmerFieldCustody.get(w,BlockPos.fromLong(staff.work.getLong("site")),staff.getUuidAsString());if(e.isEmpty()||e.contains("pending"))return null;var p=plan(e);var report=StorekeeperService.observe(w,town,staff);
    var source=report.stream().filter(r->!r.shared()&&r.error()==null&&r.at().asLong()==e.getLong("store")).findFirst().orElse(null);if(source==null)return null;
    for(var dest:report)if(dest.shared()&&dest.error()==null&&!StorekeeperService.aliases(w,source.at(),dest.at()))for(int slot=0;slot<source.inventory().size();slot++){
      if(FactionCustody.reserved(source.inventory(),slot))continue;var item=source.inventory().getStack(slot);String id=Registries.ITEM.getId(item.getItem()).toString();if(!Set.of("minecraft:sweet_berries","minecraft:wheat","minecraft:wheat_seeds","minecraft:poppy","minecraft:dandelion").contains(id))continue;
      var target=StorekeeperService.target(dest.rule(),id);if(target==null)continue;int count=dest.counts().getOrDefault(id,0);String category=dest.rule().get("category").getAsString();
      if(count>=target.get("min").getAsInt()||count+item.getCount()>target.get("max").getAsInt()||!category.equals("all")&&!category.equals(StorekeeperService.category(id)))continue;
      boolean reserved=false;for(var raw:p.getAsJsonArray("cells"))if(item.isOf(seed(raw.getAsJsonObject().get("plant").getAsString()))&&NativeInventories.count(source.inventory(),item.getItem())-item.getCount()<p.get("reserve").getAsInt())reserved=true;
      int output=StorekeeperService.output(dest.inventory(),item,false);if(!reserved&&output>=0)return new StorekeeperService.Move(source.at(),dest.at(),slot,output,id);
    }return null;
  }
  static void edited(ServerWorld w,BlockPos at){
    if(!w.isChunkLoaded(at))return;
    var all=FarmerFieldCustody.fields(w,at);
    for(var owner:all.getKeys()){var e=all.getCompound(owner);if(e.contains("pending"))continue;var raw=JsonParser.parseString(e.getString("plan")).getAsJsonObject();if(!raw.has("kind"))continue;var p=GardenPlan.validate(raw);boolean changed=false;
      for(var c:p.getAsJsonArray("cells")){var cell=c.getAsJsonObject();var cp=pos(cell);if(cp.getX()==at.getX()&&cp.getZ()==at.getZ()&&Math.abs(cp.getY()-at.getY())<=1){cell.addProperty("phase","retired");changed=true;}}
      if(changed){e.putString("plan",p.toString());FarmerFieldCustody.live(w,BlockPos.fromLong(e.getLong("site")),owner,e);}
    }
  }
  static void initialize(){
    PlayerBlockBreakEvents.AFTER.register((world,player,at,state,be)->{if(world instanceof ServerWorld w)edited(w,at);});
    UseBlockCallback.EVENT.register((player,world,hand,hit)->{if(world instanceof ServerWorld w){edited(w,hit.getBlockPos());edited(w,hit.getBlockPos().offset(hit.getSide()));}return ActionResult.PASS;});
  }
  public static void step(ServerWorld w,JsonObject town,WorkerEntity staff){
    FactionCustody.requireIdle(staff);if(!assigned(w,staff))throw new IllegalArgumentException("Register a public garden with gardenplot first");
    var site=BlockPos.fromLong(staff.work.getLong("site"));String owner=staff.getUuidAsString();var e=FarmerFieldCustody.get(w,site,owner);
    if(e.isEmpty())throw new IllegalArgumentException("Original garden journal missing; restore matching chunk backup");
    if(e.contains("pending")){FarmerOrders.recoverOwned(w,owner,site);return;}
    var station=station(w,town,staff);if(!station.isWithinDistance(staff.getPos(),20)){WorkerEngine.go(staff,station);return;}
    var storeAt=BlockPos.fromLong(e.getLong("store"));
    if(!storeAt.isWithinDistance(staff.getPos(),8)){var standing=approach(w,storeAt);if(standing==null)throw new IllegalArgumentException("Garden store needs a clear standing space");WorkerEngine.go(staff,standing);return;}
    var inv=FarmerFieldCustody.store(w,e);ServiceEngine.store(w,storeAt,staff);
    var available=FarmerFieldCustody.available(inv);var planned=available.inventory();FarmerOrders.hoe(planned);
    var move=demand(w,town,staff);if(move!=null){ServiceEngine.enqueue(w,town,staff,move.slot(),"native_delivery",move.source(),move.destination(),true);WorkerEngine.status(staff,"Garden ingredient/decoration delivery queued; see Service orders");return;}
    var p=plan(e);int index=p.get("cursor").getAsInt()%p.getAsJsonArray("cells").size();var cell=p.getAsJsonArray("cells").get(index).getAsJsonObject();var at=pos(cell);String name=cell.get("plant").getAsString(),phase=cell.get("phase").getAsString();
    p.addProperty("cursor",(index+1)%p.getAsJsonArray("cells").size());
    if(phase.equals("retired")){e.putString("plan",p.toString());FarmerFieldCustody.live(w,site,owner,e);throw new IllegalArgumentException("Player-edited garden cell retired; existing plants stay");}
    if(!w.isChunkLoaded(at)||WorkerEngine.blocked(w,at,staff)||WorkerEngine.blocked(w,at.down(),staff)||!soil(name,w.getBlockState(at.down()))||!Registries.BLOCK.getId(w.getBlockState(at.down()).getBlock()).toString().equals(cell.get("soil").getAsString())||approach(w,at)==null)throw new IllegalArgumentException("Restore loaded garden soil and clear access outside protected sites");
    if(!WorkerEngine.go(staff,approach(w,at)))return;
    var top=w.getBlockState(at);var after=plant(name).getDefaultState();boolean harvest=false,act=false;
    if(phase.equals("empty")||phase.equals("replant")){
      if(!top.isAir())cell.addProperty("phase","retired");
      else{if(!FarmerOrders.take(planned,seed(name),1))throw new IllegalArgumentException("Supply "+seed(name).getName().getString()+" planting stock in garden store");cell.addProperty("phase","owned");act=true;}
    }else if(!top.isOf(plant(name)))cell.addProperty("phase","retired");
    else if(mature(name,top)){
      var probe=FarmerFieldCustody.copy(planned);if(!FarmerOrders.take(probe,seed(name),1))throw new IllegalArgumentException("Supply real replanting stock; mature garden plant preserved");
      var drops=Block.getDroppedStacks(top,w,at,null,staff,ItemStack.EMPTY);
      if(!NativeInventories.add(planned,drops))throw new IllegalArgumentException("Free garden output storage; mature plant preserved");
      cell.addProperty("phase","replant");after=Blocks.AIR.getDefaultState();harvest=true;act=true;
    }
    var next=e.copy();next.putString("plan",p.toString());
    if(act)FarmerFieldCustody.operation(w,site,owner,e,at,top,after,available.baseline(),available.physical(),harvest,next);else FarmerFieldCustody.live(w,site,owner,next);
    WorkerEngine.status(staff,"Public garden: "+name+" "+cell.get("phase").getAsString()+"; reserve "+p.get("reserve").getAsInt()+"; Service orders deliver surplus ingredients/decorations");
  }
  static void delivery(ServerWorld w,WorkerEntity staff,Inventory source,ItemStack moving){
    if(!assigned(w,staff))return;var e=FarmerFieldCustody.get(w,BlockPos.fromLong(staff.work.getLong("site")),staff.getUuidAsString());
    if(e.isEmpty()||e.contains("pending"))throw new IllegalArgumentException("Garden journal missing/recovering; delivery paused");var p=plan(e);
    for(var c:p.getAsJsonArray("cells"))if(moving.isOf(seed(c.getAsJsonObject().get("plant").getAsString()))&&NativeInventories.count(source,moving.getItem())-moving.getCount()<p.get("reserve").getAsInt())throw new IllegalArgumentException("Keep "+p.get("reserve").getAsInt()+" real garden planting items; deliver surplus instead");
  }
  static String readiness(ServerWorld w,JsonObject town,WorkerEntity staff){
    try{if(!assigned(w,staff))return "Register a public garden with gardenplot";station(w,town,staff);var e=FarmerFieldCustody.get(w,BlockPos.fromLong(staff.work.getLong("site")),staff.getUuidAsString());
      if(e.isEmpty()||e.contains("pending"))return "Garden journal missing/recovering; preserve original store and chunk";
      var inv=FarmerFieldCustody.available(FarmerFieldCustody.store(w,e)).inventory();FarmerOrders.hoe(inv);var p=plan(e);boolean active=false;
      for(var raw:p.getAsJsonArray("cells")){var c=raw.getAsJsonObject();if(c.get("phase").getAsString().equals("retired"))continue;active=true;
        if(!w.isChunkLoaded(pos(c))||!accessibleForReport(w,c))return "Restore loaded suitable soil and garden access";
        if(!FarmerOrders.take(FarmerFieldCustody.copy(inv),seed(c.get("plant").getAsString()),1))return "Supply real garden replanting stock";
      }
      if(!active)return "All cells retired after player edits; choose a new Gardener/plot";
      boolean room=false;for(int n=0;n<inv.size();n++)if(inv.getStack(n).isEmpty())room=true;if(!room)return "Free garden output storage";
      if(FactionCustody.busy(staff)||ServiceEngine.assigned(w,staff))return "Assigned to native custody/delivery";
      if(town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||w.getTimeOfDay()%24000>=12000)return "Garden work paused or resting overnight";
      return null;
    }catch(RuntimeException ex){return ex.getMessage();}
  }
  static boolean accessibleForReport(ServerWorld w,JsonObject cell){var at=pos(cell);return approach(w,at)!=null&&soil(cell.get("plant").getAsString(),w.getBlockState(at.down()));}
  private GardenerOrders(){}
}
