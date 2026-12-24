package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Survey-only physical arrival and final approach, using vanilla collision/jump/move control. */
final class ExplorerMovement {
  static final double ARRIVAL=.3;
  private record Request(String trail,BlockPos target,long until) {}
  private static final Map<WorkerEntity,Request> requests=new WeakHashMap<>();

  static double standingY(ServerWorld w,BlockPos p){return p.getY()-(w.getBlockState(p.down()).isOf(Blocks.DIRT_PATH)?1.0/16:0);}
  static BlockPos feet(WorkerEntity a){
    var p=a.getBlockPos();var w=(ServerWorld)a.getWorld();
    if(w.isChunkLoaded(p)&&w.getBlockState(p).isOf(Blocks.DIRT_PATH)&&Math.abs(a.getY()-(p.getY()+15.0/16))<=.001)return p.up();return p;
  }
  static boolean occupies(WorkerEntity a,BlockPos p){
    if(!(a.getWorld() instanceof ServerWorld w)||!a.isAlive()||!a.isOnGround()||!ExplorerExpeditions.safe(w,p,a).equals("walkable"))return false;
    return feet(a).equals(p)&&Math.abs(a.getY()-standingY(w,p))<=.001;
  }
  static boolean arrived(WorkerEntity a,BlockPos p){return occupies(a,p)&&Math.hypot(a.getX()-p.getX()-.5,a.getZ()-p.getZ()-.5)<=ARRIVAL;}
  static void walk(WorkerEntity a,BlockPos p){
    var w=(ServerWorld)a.getWorld();var trail=ExplorerExpeditions.active(w,a);
    if(trail==null||!ExplorerExpeditions.safe(w,p,a).equals("walkable")){stop(a);return;}
    requests.put(a,new Request(WorkerRoutes.text(trail,"id"),p.toImmutable(),w.getTime()+40));
    a.getNavigation().startMovingTo(p.getX()+.5,standingY(w,p),p.getZ()+.5,.65);
  }
  static void stop(WorkerEntity a){
    if(requests.remove(a)!=null){a.getNavigation().stop();a.getMoveControl().moveTo(a.getX(),a.getY(),a.getZ(),0);}
  }
  private static BlockPos expected(JsonObject trail){
    var s=trail.getAsJsonObject("survey");var points=trail.getAsJsonArray("points");
    return switch(WorkerRoutes.text(s,"stage")){
      case "preparing", "delivery" -> BlockPos.fromLong(points.get(0).getAsLong());
      case "outbound" -> s.has("pending")?WorkerRoutes.point(s,"pending"):BlockPos.fromLong(points.get(points.size()-1).getAsLong());
      case "returning" -> BlockPos.fromLong(points.get(WorkerRoutes.number(s,"cursor")).getAsLong());
      default -> null;
    };
  }
  /** Called only from this resident's normal native mobTick, after navigation and before move control. */
  static void tick(WorkerEntity a){
    var request=requests.get(a);if(request==null)return;
    if(!(a.getWorld() instanceof ServerWorld w)||!a.role().equals("explorer")||!a.isAlive()||a.getCustomer()!=null||FactionCustody.busy(a)||!RouteNativeCustody.packAvailable(a)||w.getTime()>request.until()){stop(a);return;}
    try{
      var trail=ExplorerExpeditions.active(w,a);
      if(trail==null||trail.has("prepared")||!WorkerRoutes.text(trail,"id").equals(request.trail())||!request.target().equals(expected(trail))||!ExplorerExpeditions.safe(w,request.target(),a).equals("walkable")){stop(a);return;}
      var town=SettlementState.get(w).towns.asList().stream().map(e->e.getAsJsonObject()).filter(t->WorkerRoutes.text(t,"id").equals(WorkerRoutes.text(trail,"from"))).findFirst().orElse(null);
      if(town==null||town.has("workersPaused")&&town.get("workersPaused").getAsBoolean()||!FarmerOrders.housed(w,town,a)){stop(a);return;}
      if(arrived(a,request.target())){stop(a);return;}
      var from=feet(a);var to=request.target();
      // Vanilla paths may finish inside their node proximity before our stricter feet/center contract.
      // Only finish a same/adjacent cardinal cell on a fresh safe support; never cut a corner.
      if(a.getNavigation().isIdle()&&a.isOnGround()&&Math.abs(from.getX()-to.getX())+Math.abs(from.getZ()-to.getZ())<=1&&Math.abs(from.getY()-to.getY())<=1&&ExplorerExpeditions.safe(w,from,a).equals("walkable"))a.getMoveControl().moveTo(to.getX()+.5,standingY(w,to),to.getZ()+.5,.65);
    }catch(RuntimeException invalid){stop(a);}
  }
  private ExplorerMovement(){}
}
