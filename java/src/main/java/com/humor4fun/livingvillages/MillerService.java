package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Registered mill structure, native stores and attended work. Uses the Baker WAL. */
final class MillerService {
  private static final Map<String,JsonObject> TEMPLATES=new LinkedHashMap<>();
  static JsonObject template(JsonObject b) {
    if(!b.has("layoutSeed"))return NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString()));
    if(!b.has("sourcePalette"))throw new IllegalArgumentException("Saved source-biome palette missing; preserve mill record");
    var input=new JsonObject();input.addProperty("id","windmill");
    input.addProperty("variant",NativeCatalog.byFile(b.get("file").getAsString()).get("variant").getAsString());
    input.add("layoutSeed",b.get("layoutSeed"));input.add("decorVersion",b.get("decorVersion"));
    input.add("palette",b.get("sourcePalette"));input.addProperty("faction",b.has("faction")?b.get("faction").getAsString():"friendly");
    String json=input.toString(),token="miller:"+UUID.nameUUIDFromBytes(json.getBytes(StandardCharsets.UTF_8));
    if(TEMPLATES.containsKey(json))return TEMPLATES.get(json);
    if(!NativeBlueprints.request(token,json,()->{}))throw new IllegalArgumentException("Waiting for saved mill signature generator");
    var result=NativeBlueprints.take(token,json);
    if(result==null)throw new IllegalArgumentException("Preparing saved mill signature");
    if(TEMPLATES.size()>=16)TEMPLATES.remove(TEMPLATES.keySet().iterator().next());TEMPLATES.put(json,result);return result;
  }
  static List<JsonArray> signature(JsonObject template) {
    var result=new LinkedHashMap<String,JsonArray>();var levels=new TreeMap<Integer,List<JsonArray>>();
    for(var e:template.getAsJsonArray("blocks")){
      var c=e.getAsJsonArray();String type=template.getAsJsonArray("palette").get(c.get(3).getAsInt()).getAsString().split("\\[")[0];
      if(type.equals("minecraft:grindstone"))result.put(c.toString(),c);
      if(!type.matches(".*(_planks|_log|_wood|_stairs|_slab|_wool|stone|bricks|terracotta)$"))continue;
      levels.computeIfAbsent(c.get(1).getAsInt(),k->new ArrayList<>()).add(c);
    }
    for(var cells:levels.values())for(var dir:new int[][]{{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}}){
      var best=cells.getFirst();for(var c:cells)if(c.get(0).getAsInt()*dir[0]+c.get(2).getAsInt()*dir[1]>best.get(0).getAsInt()*dir[0]+best.get(2).getAsInt()*dir[1])best=c;
      result.put(best.toString(),best);
    }
    return List.copyOf(result.values());
  }
  static void structure(ServerWorld w,JsonObject b) {
    var t=template(b);boolean fixture=false;
    for(var c:signature(t)){
      var at=new BlockPos(b.get("x").getAsInt()+c.get(0).getAsInt(),b.get("y").getAsInt()+c.get(1).getAsInt(),b.get("z").getAsInt()+c.get(2).getAsInt());
      var type=t.getAsJsonArray("palette").get(c.get(3).getAsInt()).getAsString();
      var expected=SeededConstruction.state(t,type,b.getAsJsonObject("palette"));
      if(type.startsWith("minecraft:grindstone"))fixture=true;
      if(!w.isChunkLoaded(at)||!w.getBlockState(at).isOf(expected.getBlock()))throw new IllegalArgumentException("Restore/load registered windmill structure, sails and grindstone");
    }
    if(!fixture)throw new IllegalArgumentException("Registered windmill lacks a real milling fixture");
  }
  static void ready(ServerWorld w,JsonObject o,boolean commit,boolean stock) {
    var town=SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").equals(o.get("village"))).findFirst().orElseThrow();
    var e=w.getEntity(UUID.fromString(o.get("staff").getAsString()));
    if(!(e instanceof WorkerEntity staff)||!staff.isAlive()||!staff.role().equals("miller")||WorkerRoutes.reserved(w,staff.getUuidAsString()))throw new IllegalArgumentException("Choose living Miller without route reservations");
    var resident=town.getAsJsonArray("residents").asList().stream().map(JsonElement::getAsJsonObject).filter(r->r.get("uuid").equals(o.get("staff"))).findFirst().orElseThrow();
    if(!resident.has("bed")||!resident.has("slot")||!staff.work.contains("station"))throw new IllegalArgumentException("Assign housed Miller to a completed windmill station");
    var bed=BlockPos.fromLong(resident.get("bed").getAsLong());
    if(!w.isChunkLoaded(bed)||!(w.getBlockState(bed).getBlock() instanceof net.minecraft.block.BedBlock))throw new IllegalArgumentException("Restore/load Miller home bed");
    var at=BlockPos.fromLong(staff.work.getLong("station"));boolean assigned=false;
    for(var value:town.getAsJsonArray("completed")){
      var b=value.getAsJsonObject();if(!b.get("file").getAsString().startsWith("windmill--"))continue;
      var slots=b.has("workplaces")?b.getAsJsonArray("workplaces"):template(b).getAsJsonArray("workplaces");
      for(var row:slots){var s=row.getAsJsonObject();var p=s.getAsJsonObject("station");
        var origin=new BlockPos(b.get("x").getAsInt(),b.get("y").getAsInt(),b.get("z").getAsInt());
        if(!s.get("role").getAsString().equals("miller")||!at.equals(origin.add(p.get("x").getAsInt(),p.get("y").getAsInt(),p.get("z").getAsInt()))||!resident.get("slot").getAsString().equals(b.get("file").getAsString()+":"+s.get("slot")))continue;
        structure(w,b);
        if(!w.isChunkLoaded(at)||!net.minecraft.registry.Registries.BLOCK.getId(w.getBlockState(at).getBlock()).toString().equals(s.get("stationType").getAsString()))throw new IllegalArgumentException("Restore/load assigned Miller station");
        var stand=origin.add(s.get("x").getAsInt(),s.get("y").getAsInt(),s.get("z").getAsInt());
        if(!w.getBlockState(stand).isAir()||!w.getBlockState(stand.up()).isAir()||!w.getBlockState(stand.down()).isSolidBlock(w,stand.down()))throw new IllegalArgumentException("Clear Miller standing space");
        // Navigate inside the attendance radius; the general field-work arrival
        // radius is wider and can otherwise stop a Miller before admission.
        if(!stand.isWithinDistance(staff.getPos(),3)){if(!commit)WorkerEngine.go(staff,stand,2);throw new IllegalArgumentException("Miller walking to assigned station; grain untouched");}assigned=true;
      }
    }
    if(!assigned)throw new IllegalArgumentException("Assign Miller to registered completed windmill; lone grindstone is insufficient");
    if(!staff.work.contains("store")||staff.work.getLong("store")!=o.get("source").getAsLong()||!town.has("stores")||!town.getAsJsonArray("stores").contains(o.get("destination")))throw new IllegalArgumentException("Relink personal grain and communal flour stores");
    var from=ServiceEngine.store(w,BlockPos.fromLong(o.get("source").getAsLong()),staff);
    var to=ServiceEngine.store(w,BlockPos.fromLong(o.get("destination").getAsLong()),staff);
    if(stock){ServiceCustody.millingOutputAvailable(w,o);var n=stock(w,o);MillerPlan.ready(o,n[0],n[1],n[2]);}
  }
  static int[] stock(ServerWorld w,JsonObject o){
    var source=BlockPos.fromLong(o.get("source").getAsLong());var destination=BlockPos.fromLong(o.get("destination").getAsLong());
    if(!w.isChunkLoaded(source)||!w.isChunkLoaded(destination))throw new IllegalArgumentException("Load both grain/output stores");
    var from=NativeInventories.at(w,source);var to=NativeInventories.at(w,destination);
    if(from==null||to==null||source.equals(destination)||from==to||from.size()>27&&source.getManhattanDistance(destination)==1)throw new IllegalArgumentException("Keep separate linked grain/output stores");
    int[] n={0,0,0};for(var inv:List.of(from,to))for(int i=0;i<inv.size();i++){var item=inv.getStack(i);if(FactionCustody.reserved(inv,i)||item.isEmpty()||!ItemStack.areItemsAndComponentsEqual(item,new ItemStack(item.getItem())))continue;
      if(item.isOf(Items.WHEAT_SEEDS))n[0]+=item.getCount();if(item.isOf(Items.WHEAT))n[1]+=item.getCount();if(item.isOf(VillageBlocks.FLOUR))n[2]+=item.getCount();}
    return n;
  }
  static String report(ServerWorld w,JsonObject o){
    try{var n=stock(w,o);return "Physical stock: "+n[1]+" wheat, "+n[0]+" seeds, "+n[2]+" flour. Keep "+MillerPlan.count(o,"seedReserve",16)+" seeds / "+MillerPlan.count(o,"grainReserve",16)+" emergency wheat; flour target "+MillerPlan.count(o,"flourTarget",64)+".";}
    catch(RuntimeException ex){return "Stock unavailable: "+ex.getMessage();}
  }
  private MillerService() {}
}
