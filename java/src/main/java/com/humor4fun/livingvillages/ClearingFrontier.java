package com.humor4fun.livingvillages;

import java.util.*;
import com.google.gson.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;

/** Incremental flood search of existing loaded walking space, not a fixed radius/plot-size cut. */
final class ClearingFrontier {
  static final int BUDGET=32;
  record Choice(JsonObject cell,BlockPos stand) {}
  private static final Map<WorkerEntity,Search> SEARCHES=new WeakHashMap<>();
  private static final List<BlockPos> REACH=new ArrayList<>();
  static {for(int x=-3;x<=3;x++)for(int y=-3;y<=3;y++)for(int z=-3;z<=3;z++)if(x*x+y*y+z*z<=16)REACH.add(new BlockPos(x,y,z));}
  private static final class Search {
    final String token;final BlockPos start;final Set<ClearingAccess.Face> excluded;final Map<Long,JsonObject> cells=new HashMap<>();
    final Map<Long,Long> parents=new HashMap<>();final ArrayDeque<BlockPos> queue=new ArrayDeque<>(),route=new ArrayDeque<>();
    int indexed,offset;BlockPos node,trace;Choice choice;boolean invalid,exhausted;
    Search(String token,BlockPos start,Set<ClearingAccess.Face> excluded){this.excluded=Set.copyOf(excluded);this.token=token;this.start=start.toImmutable();queue.add(this.start);parents.put(start.asLong(),start.asLong());}
  }
  static void reset(WorkerEntity worker){SEARCHES.remove(worker);ClearingApproach.stop(worker);}
  static void blocked(WorkerEntity worker){var s=SEARCHES.get(worker);if(s!=null)s.invalid=true;}
  static void changed(ServerWorld w,BlockPos at) {
    for(var e:SEARCHES.entrySet())if(e.getKey().getWorld()==w) {
      var s=e.getValue();for(int dy=-2;dy<=1;dy++)if(s.parents.containsKey(at.up(dy).asLong())){s.invalid=true;break;}
    }
  }
  static Choice step(ServerWorld w,WorkerEntity worker,String token,JsonArray cells,net.minecraft.nbt.NbtCompound plan) {
    return step(w,worker,token,cells,plan,Set.of());
  }
  static Choice step(ServerWorld w,WorkerEntity worker,String token,JsonArray cells,net.minecraft.nbt.NbtCompound plan,Set<ClearingAccess.Face> excluded) {
    token=token+":"+worker.role();var s=SEARCHES.get(worker);
    if(s==null||!s.token.equals(token)||!s.excluded.equals(excluded)||s.invalid){reset(worker);s=new Search(token,worker.getBlockPos(),excluded);SEARCHES.put(worker,s);}
    int budget=BUDGET;
    while(s.indexed<cells.size()&&budget-->0) {
      int index=s.indexed++;var c=cells.get(index).getAsJsonObject();var at=ClearingOrders.pos(c.getAsJsonObject("at"));String kind=c.get("kind").getAsString();
      if(index>=plan.getInt("progress")&&!plan.getCompound("completed").getBoolean(Long.toString(at.asLong()))
          &&(kind.equals("delivery")||worker.role().equals(kind.equals("tree")?"lumberjack":"miner")))s.cells.put(at.asLong(),c);
    }
    if(s.indexed<cells.size())return null;
    if(s.cells.isEmpty()){s.exhausted=true;return null;}
    if(s.choice!=null) {
      // Reconstruct only 32 predecessor links per work turn, even for distant stores/plots.
      for(int n=0;n<BUDGET&&s.trace!=null;n++) {
        if(s.trace.equals(s.start)){s.trace=null;break;}
        s.route.addFirst(s.trace);s.trace=BlockPos.fromLong(s.parents.get(s.trace.asLong()));
      }
      if(s.trace!=null)return null;
      while(!s.route.isEmpty()&&ClearingApproach.arrived(worker,s.route.peek()))s.route.remove();
      if(!s.route.isEmpty()){ClearingApproach.walk(w,worker,s.route.peek());if(!ClearingApproach.moving(worker))s.invalid=true;return null;}
      if(!ClearingApproach.arrived(worker,s.choice.stand())){ClearingApproach.walk(w,worker,s.choice.stand());if(!ClearingApproach.moving(worker))s.invalid=true;return null;}
      return s.choice;
    }
    for(int nodes=0;nodes<BUDGET;nodes++) {
      if(s.node==null){s.node=s.queue.poll();s.offset=0;if(s.node==null){s.exhausted=true;return null;}}
      if(!ClearingApproach.stand(w,s.node)){s.node=null;continue;}
      for(;s.offset<REACH.size();s.offset++) {
        var at=s.node.add(REACH.get(s.offset));var c=s.cells.get(at.asLong());if(c==null||s.excluded.contains(new ClearingAccess.Face(at.asLong(),s.node.asLong())))continue;
        if(--budget<0)return null;
        // Tree supports retain the frozen attachment/canopy-first sequence.
        if(c.get("kind").getAsString().equals("tree")&&(!ClearingJournal.treeReady(plan,at.asLong())||!c.has("tree")&&!at.equals(BlockPos.fromLong(plan.getLongArray("sequence")[plan.getInt("progress")]))))continue;
        if(!w.isChunkLoaded(at)||!NativeCatalog.encode(w.getBlockState(at)).equals(c.get("before").getAsString())
            ||!c.get("kind").getAsString().equals("delivery")&&ClearingProtection.placedAt(w,at)||ClearingApproach.supportOccupied(w,at,worker))continue;
        if(!c.get("kind").getAsString().equals("delivery"))try{ClearingHarvest.safeSource(w,worker,at,true);}catch(java.io.IOException unsafe){continue;}
        if(ClearingApproach.visible(w,worker,s.node,at)){s.choice=new Choice(c,s.node);s.trace=s.node;return null;}
      }
      for(var direction:Direction.Type.HORIZONTAL)for(int dy:new int[]{0,1,-1}) {
        var next=s.node.offset(direction).up(dy);long key=next.asLong();
        if(!s.parents.containsKey(key)&&ClearingApproach.edge(w,s.node,next)){s.parents.put(key,s.node.asLong());s.queue.add(next);}
      }
      s.node=null;
    }
    return null;
  }
  static boolean exhausted(WorkerEntity worker){var s=SEARCHES.get(worker);return s!=null&&s.exhausted;}
  static boolean invalid(WorkerEntity worker){var s=SEARCHES.get(worker);return s!=null&&s.invalid;}
  static boolean delivery(ServerWorld w,WorkerEntity worker,String id,BlockPos store) {
    if(!w.isChunkLoaded(store))return false;
    if(ClearingApproach.visibleNow(w,worker,store)){reset(worker);return true;}
    var c=new JsonObject();var at=new JsonObject();at.addProperty("x",store.getX());at.addProperty("y",store.getY());at.addProperty("z",store.getZ());c.add("at",at);c.addProperty("before",NativeCatalog.encode(w.getBlockState(store)));c.addProperty("kind","delivery");var cells=new JsonArray();cells.add(c);
    var choice=step(w,worker,"delivery:"+id,cells,new net.minecraft.nbt.NbtCompound());
    return choice!=null&&ClearingApproach.visibleNow(w,worker,store);
  }
  private ClearingFrontier() {}
}
