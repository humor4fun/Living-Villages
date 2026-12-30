package com.humor4fun.livingvillages;

import java.util.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkStatus;

/** Test setup only: settle native entity-ticking dependencies, not publication. */
final class NativeTestChunkBootstrap {
  static void acquireRoots(ServerWorld world, Map<ChunkPos, Boolean> prior, Set<ChunkPos> acquired) {
    prior.forEach((pos, wasForced) -> {
      if (!wasForced) {
        try { world.setChunkForced(pos.x, pos.z, true); }
        finally {
          // setChunkForced records membership before its synchronous FULL load;
          // retain ownership even if that load throws before the call returns.
          if (world.getForcedChunks().contains(pos.toLong())) acquired.add(pos);
        }
      }
    });
  }

  static void settleSupport(TestContext context, Set<ChunkPos> roots) {
    var world = context.getWorld();
    context.assertTrue(world.getServer().isOnThread(), "Native support bootstrap runs on the server thread");
    var support = new LinkedHashSet<ChunkPos>();
    // Qualified native makeChunkEntitiesTickable -> getRegion(radius2): every
    // offset requests FULL, including the outer ring. Deduplicate actual roots.
    for (var root : roots)
      for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
        support.add(new ChunkPos(root.x + dx, root.z + dz));
    support.removeAll(roots);
    int requested = 0, present = 0;
    long started = System.nanoTime();
    try {
      for (var pos : support) {
        requested++;
        var future = world.getChunkManager().getChunkFutureSyncOnMainThread(pos.x, pos.z, ChunkStatus.FULL, true);
        context.assertTrue(future.isDone() && !future.isCompletedExceptionally() && !future.isCancelled(),
            "Native managed support request completes successfully: " + pos);
        var result = future.getNow(null); // Never wait on a pending server-thread future.
        context.assertTrue(result != null && result.isPresent(), "Native FULL support chunk is present: " + pos);
        present++;
      }
      LivingVillages.LOGGER.info("Native test support bootstrap: roots={} support={} requested={} present={} elapsedNanos={}",
          roots.size(), support.size(), requested, present, System.nanoTime() - started);
    } catch (RuntimeException | Error failure) {
      LivingVillages.LOGGER.error("Native test support bootstrap failed: roots={} support={} requested={} present={} elapsedNanos={}",
          roots.size(), support.size(), requested, present, System.nanoTime() - started, failure);
      throw failure;
    }
    // The unchanged actual-readiness observer still owns promotion/publication.
    // Support requests use native UNKNOWN expiry; never remove shared tickets.
  }

  private NativeTestChunkBootstrap() {}
}
