package com.humor4fun.livingvillages;

import java.io.IOException;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.BlockView;

/** Pre-debit access qualification, not harvest authority or a virtual physical receipt. */
final class ClearingAccess {
  enum Status { CHECKING, READY, DEFERRED }
  record Proposal(BlockPos source,Status status,String reason) {}
  record Face(long source,long stand) {}
  private static final int BUDGET=32;
  private static final Map<ServerWorld,Map<UUID,Task>> TASKS=new WeakHashMap<>();
  private static final Map<ServerWorld,Map<UUID,Deferred>> DEFERRED=new WeakHashMap<>();
  private static final Map<ServerWorld,Map<UUID,Proposal>> PROPOSALS=new WeakHashMap<>();
  private static final List<BlockPos> REACH=new ArrayList<>();
  static {for(int x=-3;x<=3;x++)for(int y=-3;y<=3;y++)for(int z=-3;z<=3;z++)if(x*x+y*y+z*z<=16)REACH.add(new BlockPos(x,y,z));}
  private static final class Deferred {
    String stamp="";final Set<Face> positions=new HashSet<>();final Set<Long> reads=new HashSet<>(),chunks=new HashSet<>();
  }
  private static String stamp(ClearingJournal j,UUID order) {
    var p=j.plan(order);return p.getInt("batch")+":"+p.getInt("progress")+":"+p.getCompound("completed").getSize()+":"+p.getString("workRoot")+":"+p.getInt("surveyFrozen");
  }
  static Set<Face> excluded(ServerWorld w,UUID order,ClearingJournal j) {
    var d=DEFERRED.computeIfAbsent(w,key->new HashMap<>()).computeIfAbsent(order,key->new Deferred());String now=stamp(j,order);
    if(!now.equals(d.stamp)){d.stamp=now;d.positions.clear();d.reads.clear();d.chunks.clear();}return Set.copyOf(d.positions);
  }
  static Proposal proposal(ServerWorld w,UUID worker){return PROPOSALS.getOrDefault(w,Map.of()).get(worker);}
  static Status prepare(ServerWorld w,WorkerEntity worker,UUID order,ClearingJournal j,BlockPos source,BlockPos output)throws IOException {
    var docks=j.plan(order).getCompound("returnStands");String dockKey=Long.toString(output.asLong());
    if(!docks.contains(dockKey,4)) {
      if(!ClearingApproach.visibleNow(w,worker,output))throw new ClearingHarvest.Wait("Previsit the real output store before qualifying its retained walking return");
      j.bindReturnStand(order,output.asLong(),worker.getBlockPos().asLong());docks=j.plan(order).getCompound("returnStands");
    }
    var dock=BlockPos.fromLong(docks.getLong(dockKey));
    var tasks=TASKS.computeIfAbsent(w,key->new HashMap<>());var task=tasks.get(worker.getUuid());String version=stamp(j,order);
    if(task==null||task.invalid||!task.matches(order,version,source,output,worker.getBlockPos())){task=new Task(w,order,version,source,output,worker.getBlockPos(),dock);tasks.put(worker.getUuid(),task);}
    task.step(worker,j);
    PROPOSALS.computeIfAbsent(w,key->new HashMap<>()).put(worker.getUuid(),new Proposal(source.toImmutable(),task.status,task.reason));
    if(task.status==Status.DEFERRED){excluded(w,order,j);var d=DEFERRED.get(w).get(order);d.positions.add(new Face(source.asLong(),worker.getBlockPos().asLong()));d.reads.addAll(task.reads);d.chunks.addAll(task.chunks);}
    return task.status;
  }
  static void requireReady(ServerWorld w,WorkerEntity worker,UUID order,ClearingJournal j,BlockPos source,BlockPos output)throws ClearingHarvest.Wait {
    var task=TASKS.getOrDefault(w,Map.of()).get(worker.getUuid());
    if(task==null||task.invalid||task.status!=Status.READY||!task.matches(order,stamp(j,order),source,output,worker.getBlockPos()))throw new ClearingHarvest.Wait("Access changed; recheck safe return and remaining frozen work before native debit, or cancel to settle the retained tool");
  }
  static void changed(ServerWorld w,BlockPos at) {
    for(var task:TASKS.getOrDefault(w,Map.of()).values())if(task.reads.contains(at.asLong()))task.invalid=true;
    for(var d:DEFERRED.getOrDefault(w,Map.of()).values())if(d.reads.contains(at.asLong())){d.positions.clear();d.reads.clear();d.chunks.clear();}
  }
  private static void chunkChanged(ServerWorld w,ChunkPos at) {
    for(var task:TASKS.getOrDefault(w,Map.of()).values())if(task.chunks.contains(at.toLong()))task.invalid=true;
    for(var d:DEFERRED.getOrDefault(w,Map.of()).values())if(d.chunks.contains(at.toLong())){d.positions.clear();d.reads.clear();d.chunks.clear();}
  }
  static void retire(ServerWorld w,UUID order){var tasks=TASKS.get(w);if(tasks!=null)tasks.entrySet().removeIf(e->{if(!e.getValue().order.equals(order))return false;var proposals=PROPOSALS.get(w);if(proposals!=null)proposals.remove(e.getKey());return true;});var d=DEFERRED.get(w);if(d!=null)d.remove(order);}
  static void initialize() {
    ServerChunkEvents.CHUNK_LOAD.register((w,c)->chunkChanged(w,c.getPos()));ServerChunkEvents.CHUNK_UNLOAD.register((w,c)->chunkChanged(w,c.getPos()));
    ServerWorldEvents.UNLOAD.register((server,w)->{TASKS.remove(w);DEFERRED.remove(w);PROPOSALS.remove(w);});
  }
  private static final class Task {
    final ServerWorld world;final UUID order;final String version;final BlockPos source,output,stand,dock;
    final Set<Long> reads=new HashSet<>(),chunks=new HashSet<>(),pending=new HashSet<>(),witnesses=new HashSet<>();
    final Scene actual,future;final ArrayDeque<BlockPos> queue=new ArrayDeque<>();final Set<Long> visited=new HashSet<>();
    Status status=Status.CHECKING;String reason="Checking safe return and remaining frozen work in bounded turns";boolean invalid;
    int stage,batch,cell,offset;NbtList segment;NbtCompound work;BlockPos node,returnStand;
    Task(ServerWorld w,UUID order,String version,BlockPos source,BlockPos output,BlockPos stand,BlockPos dock){this.dock=dock.toImmutable();this.world=w;this.order=order;this.version=version;this.source=source.toImmutable();this.output=output.toImmutable();this.stand=stand.toImmutable();actual=new Scene(this,false,null);future=new Scene(this,true,null);queue.add(this.stand);visited.add(this.stand.asLong());}
    boolean matches(UUID order,String version,BlockPos source,BlockPos output,BlockPos stand){return this.order.equals(order)&&this.version.equals(version)&&this.source.equals(source)&&this.output.equals(output)&&this.stand.equals(stand);}
    void observe(BlockPos p){reads.add(p.asLong());chunks.add(ChunkPos.toLong(p.getX()>>4,p.getZ()>>4));}
    void seed(BlockPos root){queue.clear();visited.clear();node=null;offset=0;queue.add(root);visited.add(root.asLong());}
    void neighbors(Scene view,BlockPos p){for(var d:Direction.Type.HORIZONTAL)for(int dy:new int[]{0,1,-1}){var next=p.offset(d).up(dy);observe(next);if(!visited.contains(next.asLong())&&ClearingApproach.edge(view,world,p,next,view::support)){visited.add(next.asLong());queue.add(next);}}}
    void defer(String why){status=Status.DEFERRED;reason=why;}
    void step(WorkerEntity worker,ClearingJournal j)throws IOException {
      if(status!=Status.CHECKING)return;
      int budget=BUDGET;
      if(stage==0) {
        // This is an exact one-block afterimage. Only real supported nodes count
        // toward the carrier's return; no future clearing is used as an escape.
        while(budget-->0){var p=queue.poll();if(p==null){defer("Keep this support: no loaded safe return to the registered store after its removal");return;}
          if(!ClearingApproach.stand(actual,world,p,actual::support))continue;
          if(p.equals(dock)&&actual.visible(worker,p,output)){returnStand=p;
            observe(source);observe(source.up());observe(source.up(2));
            if(!ClearingApproach.stand(world,source.up())){status=Status.READY;reason="Current walking space retained and real return route checked";return;}
            stage=1;break;
          }neighbors(actual,p);
        }
        if(stage==0)return;
      }
      if(stage==1) {
        var plan=j.plan(order);boolean paged=plan.contains("surveyRoot")||plan.contains("survey",9);int count=paged?(plan.contains("survey",9)?plan.getList("survey",9).size():plan.getInt("surveyCount")):1;
        while(budget>0&&batch<count) {
          if(segment==null) {
            work=paged?j.batchWork(order,batch):plan;segment=paged?j.surveyBatch(order,batch):plain(plan);cell=0;
          }
          while(budget-->0&&cell<segment.size()) {
            int index=cell++;var c=segment.getCompound(index);long at=c.getLong("pos");
            if(index<work.getInt("progress")||work.getCompound("completed").getBoolean(Long.toString(at))||at==source.asLong())continue;
            var p=BlockPos.fromLong(at);observe(p);
            if(!world.isChunkLoaded(p))throw new ClearingHarvest.Wait("Load all frozen segments before cutting a walking support: "+p.toShortString());
            if(!NativeCatalog.encode(world.getBlockState(p)).equals(c.getString("before"))||!ClearingProtection.natural(world,p))throw new ClearingHarvest.Wait("Remaining frozen work changed or is protected at "+p.toShortString()+"; preserve this support, inspect or cancel");
            ClearingHarvest.safeOwnership(world,worker,p);if(world.getBlockEntity(p)!=null)throw new ClearingHarvest.Wait("Preserve the inventory in remaining frozen work at "+p.toShortString());
            pending.add(at);
          }
          if(cell==segment.size()){segment=null;batch++;}
        }
        if(batch<count)return;
        if(pending.isEmpty()){status=Status.READY;reason="Final commissioned support may be cleared from a safe return stance";return;}
        stage=2;seed(returnStand);
      }
      // An envelope is only a NECESSARY future-access test. Pending approved cells
      // may be air for body/ray checks or retain their native support. This deliberately
      // overapproximates future removal-only states; it never authorizes walking or
      // supplies a physical harvest receipt. A failed test proves the cut loses access.
      while(budget>0&&stage==2) {
        if(node==null){node=queue.poll();offset=0;if(node==null){defer("Keep this support until far-side commissioned work is clear or an alternate loaded supported route is available");return;}}
        if(!ClearingApproach.stand(future,world,node,future::support)){node=null;budget--;continue;}
        for(;offset<REACH.size();offset++) {
          long at=node.add(REACH.get(offset)).asLong();if(!pending.contains(at)||witnesses.contains(at))continue;
          if(budget--<=0)return;var target=BlockPos.fromLong(at);
          if(future.visible(worker,node,target))witnesses.add(at);
          if(witnesses.size()==pending.size()){status=Status.READY;reason="Real return checked; remaining frozen cells retain a possible supported approach";return;}
        }
        neighbors(future,node);node=null;budget--;
      }
    }
    private static NbtList plain(NbtCompound plan){var cells=new NbtList();var order=new ArrayList<String>();if(plan.contains("sequence",12))for(long at:plan.getLongArray("sequence"))order.add(Long.toString(at));else order.addAll(plan.getCompound("cells").getKeys());for(String key:order){var c=new NbtCompound();c.putLong("pos",Long.parseLong(key));c.putString("before",plan.getCompound("cells").getString(key));cells.add(c);}return cells;}
  }
  /** The only overlay is AIR; no live block/entity/palette, inventory or attachment is edited. */
  private static final class Scene implements BlockView {
    final Task task;final boolean future;final BlockPos target;
    Scene(Task task,boolean future,BlockPos target){this.task=task;this.future=future;this.target=target;}
    BlockState original(BlockPos p){task.observe(p);return task.world.isChunkLoaded(p)?task.world.getBlockState(p):Blocks.BARRIER.getDefaultState();}
    @Override public BlockState getBlockState(BlockPos p){var state=original(p);if(p.equals(task.source))return Blocks.AIR.getDefaultState();if(future&&task.pending.contains(p.asLong())&&!p.equals(target))return Blocks.AIR.getDefaultState();return state;}
    BlockState support(BlockPos p){return p.equals(task.source)?Blocks.AIR.getDefaultState():original(p);}
    @Override public BlockEntity getBlockEntity(BlockPos p){task.observe(p);return p.equals(task.source)||future&&task.pending.contains(p.asLong())&&!p.equals(target)||!task.world.isChunkLoaded(p)?null:task.world.getBlockEntity(p);}
    @Override public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
    @Override public int getHeight(){return task.world.getHeight();}
    @Override public int getBottomY(){return task.world.getBottomY();}
    boolean visible(WorkerEntity worker,BlockPos feet,BlockPos at){
      for(int x=Math.min(feet.getX(),at.getX())>>4;x<=(Math.max(feet.getX(),at.getX())>>4);x++)for(int z=Math.min(feet.getZ(),at.getZ())>>4;z<=(Math.max(feet.getZ(),at.getZ())>>4);z++)task.chunks.add(ChunkPos.toLong(x,z));
      var view=future?new Scene(task,true,at):this;return ClearingApproach.visible(view,task.world,worker,feet,at,view::support);
    }
  }
  private ClearingAccess() {}
}
