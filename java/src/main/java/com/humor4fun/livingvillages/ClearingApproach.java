package com.humor4fun.livingvillages;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.BlockView;
import java.util.function.Function;

/** Read-only, loaded-space approaches. Never digs a passage or removes a walking support. */
final class ClearingApproach {
  private record Move(BlockPos from,BlockPos to,Vec3d last,long progress) {}
  private static final Map<WorkerEntity,Move> MOVES=new WeakHashMap<>();
  static boolean clear(ServerWorld w,BlockPos p) {
    return clear(w,w,p);
  }
  static boolean clear(BlockView view,ServerWorld w,BlockPos p) {
    return w.isChunkLoaded(p)&&view.getBlockEntity(p)==null&&view.getBlockState(p).getFluidState().isEmpty()
        &&view.getBlockState(p).getCollisionShape(view,p).isEmpty()&&!hazard(view.getBlockState(p).getBlock());
  }
  private static boolean hazard(Block b) {
    return b instanceof FallingBlock||b instanceof AbstractFireBlock||b instanceof CampfireBlock
        ||b==Blocks.MAGMA_BLOCK||b==Blocks.CACTUS||b==Blocks.SWEET_BERRY_BUSH||b==Blocks.POWDER_SNOW||b==Blocks.WITHER_ROSE;
  }
  static boolean stand(ServerWorld w,BlockPos p) {
    return stand(w,w,p,w::getBlockState);
  }
  static boolean stand(BlockView view,ServerWorld w,BlockPos p,Function<BlockPos,BlockState> support) {
    var floor=p.down();if(p.getY()<=w.getBottomY()||!w.isChunkLoaded(floor)||!clear(view,w,p)||!clear(view,w,p.up()))return false;
    var state=support.apply(floor);return state.getFluidState().isEmpty()&&!hazard(state.getBlock())&&state.isSideSolidFullSquare(view,floor,Direction.UP);
  }
  static boolean edge(ServerWorld w,BlockPos from,BlockPos to) {
    return edge(w,w,from,to,w::getBlockState);
  }
  static boolean edge(BlockView view,ServerWorld w,BlockPos from,BlockPos to,Function<BlockPos,BlockState> support) {
    int dx=Math.abs(from.getX()-to.getX()),dz=Math.abs(from.getZ()-to.getZ()),dy=to.getY()-from.getY();
    return dx+dz==1&&Math.abs(dy)<=1&&stand(view,w,from,support)&&stand(view,w,to,support)
        &&(dy<=0||clear(view,w,from.up(2)))&&(dy>=0||clear(view,w,to.up(2)));
  }
  static boolean supportOccupied(ServerWorld w,BlockPos target) {
    return supportOccupied(w,target,null);
  }
  static boolean supportOccupied(ServerWorld w,BlockPos target,LivingEntity except) {
    var block=new Box(target);
    for(var actor:w.getEntitiesByClass(LivingEntity.class,block.expand(1,2,1),LivingEntity::isAlive))
      if(actor!=except&&(actor.getBlockPos().down().equals(target)||actor.getBoundingBox().offset(0,-.06,0).intersects(block)))return true;
    return false;
  }
  static boolean visible(ServerWorld w,WorkerEntity worker,BlockPos feet,BlockPos target) {
    return visible(w,w,worker,feet,target,w::getBlockState);
  }
  static boolean visible(BlockView view,ServerWorld w,WorkerEntity worker,BlockPos feet,BlockPos target,Function<BlockPos,BlockState> support) {
    if(!stand(view,w,feet,support)||target.equals(feet.down())||target.equals(feet)||target.equals(feet.up())
        ||Vec3d.ofBottomCenter(feet).squaredDistanceTo(Vec3d.ofCenter(target))>12.25||!w.isChunkLoaded(target))return false;
    var eye=new Vec3d(feet.getX()+.5,feet.getY()+worker.getEyeY()-worker.getY(),feet.getZ()+.5);
    return visibleFrom(view,w,worker,eye,target);
  }
  static boolean visibleNow(ServerWorld w,WorkerEntity worker,BlockPos target) {
    var feet=worker.getBlockPos();
    return !target.equals(feet.down())&&!target.equals(feet)&&!target.equals(feet.up())
        &&Math.abs(worker.getY()-feet.getY())<.08&&Math.abs(worker.getVelocity().y)<.08
        &&stand(w,feet)&&!supportOccupied(w,target)
        &&worker.squaredDistanceTo(Vec3d.ofCenter(target))<=12.25&&visibleFrom(w,worker,worker.getEyePos(),target);
  }
  private static boolean visibleFrom(ServerWorld w,WorkerEntity worker,Vec3d eye,BlockPos target) {
    return visibleFrom(w,w,worker,eye,target);
  }
  private static boolean visibleFrom(BlockView view,ServerWorld w,WorkerEntity worker,Vec3d eye,BlockPos target) {
    // A diagonal ray can cross two additional chunks even when both endpoints
    // are loaded. Never let raycast's block reads provision those chunks for us.
    int ex=MathHelper.floor(eye.x),ez=MathHelper.floor(eye.z);
    for(int x=Math.min(ex,target.getX())>>4;x<=(Math.max(ex,target.getX())>>4);x++)
      for(int z=Math.min(ez,target.getZ())>>4;z<=(Math.max(ez,target.getZ())>>4);z++)
        if(!w.isChunkLoaded(new BlockPos(x<<4,target.getY(),z<<4)))return false;
    for(var side:Direction.values()) {
      var outside=target.offset(side);if(!clear(view,w,outside))continue;
      var aim=Vec3d.ofCenter(target).add(side.getOffsetX()*.499,side.getOffsetY()*.499,side.getOffsetZ()*.499);
      var hit=view.raycast(new RaycastContext(eye,aim,RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.ANY,worker));
      if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target))return true;
    }
    return false;
  }
  static boolean arrived(WorkerEntity worker,BlockPos at) {
    return worker.getBlockPos().equals(at)&&Math.abs(worker.getY()-at.getY())<.08&&worker.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(at))<.04;
  }
  static void stop(WorkerEntity worker){
    MOVES.remove(worker);worker.getNavigation().stop();
    // Stopping Path navigation alone leaves its last MoveControl target alive.
    // A deferred/invalid edge must not continue walking off a retained support.
    worker.getMoveControl().moveTo(worker.getX(),worker.getY(),worker.getZ(),0);
    var velocity=worker.getVelocity();worker.setVelocity(0,velocity.y,0);
  }
  static boolean moving(WorkerEntity worker){return MOVES.containsKey(worker);}
  static boolean walk(ServerWorld w,WorkerEntity worker,BlockPos to) {
    if(arrived(worker,to)){stop(worker);return true;}
    var previous=MOVES.get(worker);
    if(previous!=null&&previous.to().equals(to)) {
      // Native navigation finishes at coarse tolerance. Do not reinstall that
      // already-finished path on every poll: it replaces precise centering and
      // resets the no-progress clock forever. START_WORLD_TICK keeps validating
      // the original supported edge and owns actual-motion progress updates.
      if(worker.getNavigation().isIdle())worker.getMoveControl().moveTo(to.getX()+.5,to.getY(),to.getZ()+.5,.65);
      return false;
    }
    var from=worker.getBlockPos();
    if(from.equals(to)) { // Center within an already checked safe cell.
      if(!stand(w,to))return false;
    }else if(!edge(w,from,to)){stop(worker);return false;}
    MOVES.put(worker,new Move(from.toImmutable(),to.toImmutable(),worker.getPos(),w.getTime()));
    var node=new PathNode(to.getX(),to.getY(),to.getZ());node.type=PathNodeType.WALKABLE;
    worker.getNavigation().startMovingAlong(new Path(List.of(node),to,true),.65);
    return false;
  }
  static void initialize() {
    ServerTickEvents.START_WORLD_TICK.register(w->{
      for(var e:List.copyOf(MOVES.entrySet())) {
        var worker=e.getKey();var move=e.getValue();if(worker.getWorld()!=w)continue;
        if(!worker.isAlive()||worker.isRemoved()||!w.isChunkLoaded(worker.getBlockPos())
            ||!stand(w,move.to())||!stand(w,move.from())
            ||!new Box(move.from()).union(new Box(move.to())).expand(.45,1.25,.45).contains(worker.getPos())
            ||!move.from().equals(move.to())&&!edge(w,move.from(),move.to())){stop(worker);ClearingFrontier.blocked(worker);continue;}
        if(worker.getPos().squaredDistanceTo(move.last())>.01)MOVES.put(worker,new Move(move.from(),move.to(),worker.getPos(),w.getTime()));
        else if(w.getTime()-move.progress()>100){stop(worker);ClearingFrontier.blocked(worker);}
        if(MOVES.containsKey(worker)&&worker.getBlockPos().equals(move.to())&&!arrived(worker,move.to())) {
          // Native navigation finishes within its coarse node tolerance. Use its
          // real move controller to center the same safe cell, never teleport it.
          worker.getNavigation().stop();worker.getMoveControl().moveTo(move.to().getX()+.5,move.to().getY(),move.to().getZ()+.5,.65);
        }
      }
    });
  }
  private ClearingApproach() {}
}
