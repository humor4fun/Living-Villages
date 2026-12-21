package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Native paid credit stays exclusively in checked WAL while its assigned Tailor walks. */
final class TailorDelivery {
  static List<JsonObject> destinations(JsonObject town) {
    var result=new ArrayList<JsonObject>();
    for(var value:town.getAsJsonArray("completed")) {
      var b=value.getAsJsonObject();var template=NativeCatalog.template(NativeCatalog.byFile(b.get("file").getAsString()));
      var kinds=new ArrayList<>(List.of("commission"));
      if(!template.getAsJsonArray("beds").isEmpty())kinds.add("housing");
      if(template.get("id").getAsString().equals("doctor"))kinds.add("clinic");
      var points=new ArrayList<BlockPos>();
      for(var valueAt:template.getAsJsonArray("containers")){var c=valueAt.getAsJsonObject();points.add(new BlockPos(b.get("x").getAsInt()+c.get("x").getAsInt(),b.get("y").getAsInt()+c.get("y").getAsInt(),b.get("z").getAsInt()+c.get("z").getAsInt()));}
      var origin=new BlockPos(b.get("x").getAsInt(),b.get("y").getAsInt(),b.get("z").getAsInt());
      if(town.has("stores"))for(long raw:town.getAsJsonArray("stores").asList().stream().mapToLong(JsonElement::getAsLong).sorted().toArray()){
        var at=BlockPos.fromLong(raw);if(at.getX()>=origin.getX()&&at.getX()<origin.getX()+template.get("width").getAsInt()&&at.getZ()>=origin.getZ()&&at.getZ()<origin.getZ()+template.get("depth").getAsInt()&&at.getY()>=origin.getY()&&at.getY()<origin.getY()+template.get("height").getAsInt()&&!points.contains(at))points.add(at);
      }
      for(int n=0;n<points.size();n++)for(String kind:kinds){
        var d=new JsonObject();d.addProperty("kind",kind);d.addProperty("building",b.get("file").getAsString());d.addProperty("origin",origin.asLong());d.addProperty("index",n);d.addProperty("at",points.get(n).asLong());result.add(d);
      }
    }return result;
  }
  static JsonObject town(ServerWorld w,String id){return SettlementState.get(w).towns.asList().stream().map(JsonElement::getAsJsonObject).filter(t->t.get("id").getAsString().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Original delivery settlement missing"));}
  static void require(JsonObject d){
    try {
      if(d==null||!d.keySet().equals(Set.of("kind","building","origin","index","at"))||!d.getAsJsonPrimitive("kind").isString()||!Set.of("housing","clinic","commission").contains(d.get("kind").getAsString())||!d.getAsJsonPrimitive("building").isString()||d.get("building").getAsString().isBlank())throw new IllegalArgumentException();
      for(String key:List.of("origin","at","index")){if(!d.getAsJsonPrimitive(key).isNumber())throw new IllegalArgumentException();long value=d.get(key).getAsBigDecimal().longValueExact();if(key.equals("index")&&(value<0||value>4095))throw new IllegalArgumentException();}
    }catch(RuntimeException ex){throw new IllegalArgumentException("Invalid Tailor destination; original native supplies preserved",ex);}
  }
  static void resolve(ServerWorld w,JsonObject order){
    var d=order.getAsJsonObject("delivery");require(d);
    if(order.get("destination").getAsLong()!=d.get("at").getAsLong()||destinations(town(w,order.get("village").getAsString())).stream().noneMatch(d::equals))throw new IllegalArgumentException("Original housing/clinic/commission destination changed; restore it before delivery");
  }
  static void bind(ServerWorld w,NbtCompound r,JsonObject order){
    if(!order.has("delivery"))return;resolve(w,order);
    var d=order.getAsJsonObject("delivery");var n=new NbtCompound();n.putInt("version",1);
    n.putString("kind",d.get("kind").getAsString());n.putString("building",d.get("building").getAsString());n.putLong("origin",d.get("origin").getAsLong());n.putLong("at",d.get("at").getAsLong());n.putInt("index",d.get("index").getAsInt());n.putUuid("staff",UUID.fromString(order.get("staff").getAsString()));n.putString("village",order.get("village").getAsString());r.put("tailorDelivery",n);
  }
  static void require(NbtCompound r){
    if(!r.contains("tailorDelivery"))return;var d=r.getCompound("tailorDelivery");
    if(!d.getKeys().equals(Set.of("version","kind","building","origin","at","index","staff","village"))||!d.contains("version",3)||d.getInt("version")!=1||!d.containsUuid("staff")||!d.contains("origin",4)||!d.contains("at",4)||!d.contains("index",3)||d.getInt("index")<0||!Set.of("housing","clinic","commission").contains(d.getString("kind"))||d.getString("building").isBlank()||d.getString("village").isBlank())throw new IllegalStateException("Invalid immutable Tailor delivery authority");
  }
  static void arrival(ServerWorld w,NbtCompound r,boolean returning){
    require(r);if(!r.contains("tailorDelivery"))return;var d=r.getCompound("tailorDelivery");
    var actor=w.getEntity(d.getUuid("staff"));
    if(!(actor instanceof WorkerEntity staff)||!staff.isAlive()||!staff.role().equals("tailor"))throw new IllegalArgumentException("Original delivery Tailor dead, absent or unloaded; native credit retained");
    var t=town(w,d.getString("village"));if(t.getAsJsonArray("residents").asList().stream().noneMatch(e->e.getAsJsonObject().get("uuid").getAsString().equals(staff.getUuidAsString()))||FactionCustody.busy(staff))throw new IllegalArgumentException("Original delivery staff assignment unavailable; native credit retained");if(t.has("workersPaused")&&t.get("workersPaused").getAsBoolean()||t.has("pending")&&!t.get("pending").isJsonNull()||NativeFactions.defeated(t))throw new IllegalArgumentException("Settlement work is paused; native credit retained");
    var target=new JsonObject();target.addProperty("kind",d.getString("kind"));target.addProperty("building",d.getString("building"));target.addProperty("origin",d.getLong("origin"));target.addProperty("at",d.getLong("at"));target.addProperty("index",d.getInt("index"));
    if(!returning&&destinations(t).stream().noneMatch(target::equals))throw new IllegalArgumentException("Original delivery destination changed; native credit retained");
    var at=BlockPos.fromLong(r.getCompound(returning?"source":"destination").getLong("pos"));
    if(!returning&&NativeStoreCustody.slots(w,BlockPos.fromLong(d.getLong("at"))).stream().noneMatch(s->s.entity().getPos().equals(at)))throw new IllegalStateException("Native delivery address changed");
    ServiceEngine.store(w,at,staff,false);
    for(var side:net.minecraft.util.math.Direction.Type.HORIZONTAL){var stand=at.offset(side);
      if(w.isChunkLoaded(stand)&&w.getBlockState(stand).isAir()&&w.getBlockState(stand.up()).isAir()&&w.getBlockState(stand.down()).isSolidBlock(w,stand.down())){
        if(!WorkerEngine.go(staff,stand))throw new IllegalArgumentException("Tailor carrying checked native batch to "+at.toShortString());return;
      }
    }throw new IllegalArgumentException("Delivery needs a loaded clear standing space");
  }
  private TailorDelivery(){}
}
