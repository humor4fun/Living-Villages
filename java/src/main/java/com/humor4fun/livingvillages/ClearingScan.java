package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Resumable final checks watch exact previously inspected cells, never unrelated world activity. */
public final class ClearingScan {
  static final int BUDGET=32;
  record Window(int start,int end,boolean done) {}
  static Window window(int cursor,int length) {
    if(cursor<0||cursor>length)throw new IllegalArgumentException("Invalid bounded clearing scan cursor");
    int end=cursor+Math.min(BUDGET,length-cursor);return new Window(cursor,end,end==length);
  }
  private static final Map<ServerWorld,Map<UUID,Watch>> WATCHES=new WeakHashMap<>();
  static final class Watch {
    private final Map<Long,BitSet> checked=new HashMap<>();
    boolean invalid;
    void add(BlockPos at){checked.computeIfAbsent(section(at),key->new BitSet(4096)).set(index(at));}
    boolean contains(BlockPos at){var bits=checked.get(section(at));return bits!=null&&bits.get(index(at));}
  }
  private static long section(BlockPos p){return new BlockPos(p.getX()>>4,p.getY()>>4,p.getZ()>>4).asLong();}
  private static int index(BlockPos p){return ((p.getY()&15)<<8)|((p.getZ()&15)<<4)|(p.getX()&15);}
  static Watch open(ServerWorld w,UUID id,JsonObject projection) {
    var all=WATCHES.computeIfAbsent(w,key->new HashMap<>());var watch=all.get(id);
    if(watch==null||watch.invalid){watch=new Watch();all.put(id,watch);projection.addProperty("clearCursor",0);}
    return watch; // A restarted JVM has no watch: persisted cursor is deliberately rechecked.
  }
  static void close(ServerWorld w,UUID id){var all=WATCHES.get(w);if(all!=null)all.remove(id);}
  public static void changed(ServerWorld w,BlockPos at){var all=WATCHES.get(w);if(all!=null)for(var watch:all.values())if(watch.contains(at))watch.invalid=true;}
  private ClearingScan() {}
}
