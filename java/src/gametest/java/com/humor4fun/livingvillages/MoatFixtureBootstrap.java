package com.humor4fun.livingvillages;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

/** Own test roots only; wait for actual native entity publication readiness before actor fixtures. */
final class MoatFixtureBootstrap {
  @FunctionalInterface interface Body { void run() throws Exception; }
  @FunctionalInterface interface Step { boolean run() throws Exception; }

  static void ticking(TestContext c, Collection<BlockPos> participants, Body body) {
    tickingSteps(c,participants,()->{body.run();return true;});
  }

  static void tickingSteps(TestContext c, Collection<BlockPos> participants, Step body) {
    tickingSteps(c,participants,body,()->{});
  }

  static void tickingSteps(TestContext c, Collection<BlockPos> participants, Step body,Runnable dispose) {
    var w=c.getWorld();var prior=new LinkedHashMap<ChunkPos,Boolean>();
    for(var at:participants){
      var center=new ChunkPos(at);
      for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
        var pos=new ChunkPos(center.x+x,center.z+z);prior.putIfAbsent(pos,w.getForcedChunks().contains(pos.toLong()));
      }
    }
    var acquired=new LinkedHashSet<ChunkPos>();var done=new AtomicBoolean();
    Runnable cleanup=()->{
      Throwable failure=null;
      try{dispose.run();}catch(RuntimeException|Error ex){failure=ex;}
      for(var pos:acquired)try{w.setChunkForced(pos.x,pos.z,false);}catch(RuntimeException|Error ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
      acquired.clear();
      if(failure instanceof Error ex)throw ex;if(failure instanceof RuntimeException ex)throw ex;
    };
    try{
      NativeTestChunkBootstrap.acquireRoots(w,prior,acquired);
      NativeTestChunkBootstrap.settleSupport(c,prior.keySet());
      c.runAtEveryTick(()->{
        if(done.get())return;
        try{
          c.assertTrue(c.getTick()<240,"Bounded moat native fixture readiness, not a guessed entity registration delay");
          if(prior.keySet().stream().anyMatch(p->!w.shouldTickEntity(p.getStartPos())||!w.getChunkManager().isTickingFutureReady(p.toLong())))return;
          if(body.run()){done.set(true);cleanup.run();c.complete();}
        }catch(Throwable ex){
          done.set(true);try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=ex)ex.addSuppressed(fault);}
          var failure=new GameTestException("Moat native recovery fixture failed: "+ex);failure.initCause(ex);throw failure;
        }
      });
    }catch(RuntimeException|Error ex){done.set(true);try{cleanup.run();}catch(RuntimeException|Error fault){if(fault!=ex)ex.addSuppressed(fault);}throw ex;}
  }
  static void cleanup(Runnable... actions){
    Throwable failure=null;
    for(var action:actions)try{action.run();}catch(RuntimeException|Error ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
    if(failure instanceof Error ex)throw ex;if(failure instanceof RuntimeException ex)throw ex;
  }
  private MoatFixtureBootstrap() {}
}
