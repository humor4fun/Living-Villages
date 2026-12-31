package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.server.world.ServerWorld;

/** Test-source-only identity scope: never packaged or callable in the production mod. */
public final class ClearingLivePermit implements AutoCloseable {
  private static final Map<ServerWorld,Set<JsonObject>> ACTIVE=new WeakHashMap<>();
  private final ServerWorld world;private final JsonObject town;
  private ClearingLivePermit(ServerWorld w,JsonObject t){world=w;town=t;}
  static ClearingLivePermit open(ServerWorld w,JsonObject town){
    if(!w.getServer().isOnThread())throw new IllegalStateException("Private native test thread required");
    var set=ACTIVE.computeIfAbsent(w,key->Collections.newSetFromMap(new IdentityHashMap<>()));
    if(!set.add(town))throw new IllegalStateException("Duplicate fixture permit");return new ClearingLivePermit(w,town);
  }
  public static boolean matches(ServerWorld w,JsonObject town){return ACTIVE.getOrDefault(w,Set.of()).contains(town);}
  @Override public void close(){var set=ACTIVE.get(world);if(set!=null){set.remove(town);if(set.isEmpty())ACTIVE.remove(world);}}
}
