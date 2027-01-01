package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;

/** Admission for owned synthetic live jobs only; never a production save migration. */
final class ClearingFixtureJobs {
  private static int integer(JsonObject object,String key) {
    return integer(object.get(key),key);
  }
  private static int integer(JsonElement value,String key) {
    if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Fixture needs numeric "+key);
    return value.getAsBigDecimal().intValueExact();
  }

  static final class Scope implements AutoCloseable {
    private final ServerWorld world;private final JsonObject town;private final WorkerEntity[] workers;
    Scope(ServerWorld world,JsonObject town,WorkerEntity[] workers){this.world=world;this.town=town;this.workers=workers;}
    @Override public void close(){cleanup(world,town,workers);}
  }

  static Scope publish(TestContext c,JsonObject town,WorkerEntity... workers) {
    var w=c.getWorld();
    try {
      var job=town.getAsJsonObject("job");var template=job.getAsJsonObject("template");
      int width=integer(template,"width"),height=integer(template,"height"),depth=integer(template,"depth");
      if(width<=0||height<=0||depth<=0)throw new IllegalArgumentException("Fixture dimensions must be positive");
      var origin=SettlementRuntime.pos(job);var blocks=template.getAsJsonArray("blocks");
      if(blocks==null||blocks.isEmpty())throw new IllegalArgumentException("Fixture needs actual commissioned cells");
      for(var raw:blocks) {
        var cell=raw.getAsJsonArray();
        if(cell.size()!=4)throw new IllegalArgumentException("Unsupported fixture cell");
        int x=integer(cell.get(0),"cell x"),y=integer(cell.get(1),"cell y"),z=integer(cell.get(2),"cell z");
        if(x<0||x>=width||y<0||y>=height||z<0||z>=depth)throw new IllegalArgumentException("Fixture cell escapes declared dimensions");
      }
      // The real settlement callback still visits paused synthetic towns on its
      // 100-tick clock. Supply the same required scalar/container defaults.
      for(String key:List.of("x","y","z"))if(!town.has(key))town.add(key,job.get(key).deepCopy());
      if(!town.has("last"))town.addProperty("last",w.getTime());
      if(!town.has("bank"))town.addProperty("bank",0L);
      if(!town.has("age"))town.addProperty("age",0L);
      if(!town.has("layoutSeed"))town.addProperty("layoutSeed",job.has("layoutSeed")?job.get("layoutSeed").getAsLong():0L);
      if(!town.has("builder"))town.addProperty("builder","");
      if(!town.has("paused"))town.addProperty("paused",true);
      if(!town.has("project"))town.addProperty("project",NativeCatalog.find("cottage","parlor").get("file").getAsString());
      for(String key:List.of("completed","residents","stores"))if(!town.has(key))town.add(key,new JsonArray());
      if(!town.has("credit"))town.add("credit",new JsonObject());
      // Both public-space and construction reservations see this same custom
      // commissioned extent, rather than an unrelated catalog-sized rectangle.
      var project=NativeCatalog.byFile(town.get("project").getAsString()).deepCopy();
      for(String dimension:List.of("width","height","depth"))project.add(dimension,template.get(dimension).deepCopy());
      job.add("project",project);
      SettlementState.get(w).towns.add(town);
      var bounds=job.deepCopy();bounds.add("w",template.get("width"));bounds.add("h",template.get("height"));bounds.add("d",template.get("depth"));
      for(var raw:blocks) {
        var cell=raw.getAsJsonArray();var at=origin.add(cell.get(0).getAsInt(),cell.get(1).getAsInt(),cell.get(2).getAsInt());
        c.assertTrue(PublicSpaces.within(bounds,at,0),"Every actual commissioned fixture cell belongs to its positive native reservation bounds");
      }
      c.assertTrue(PublicSpaces.reserved(w,origin,null),"Published fixture participates in the unchanged global production reservation scan");
      return new Scope(w,town,workers.clone());
    }catch(RuntimeException|Error failure){throw failed(w,town,failure,workers);}
  }

  static void cleanup(ServerWorld w,JsonObject town,WorkerEntity... workers) {
    for(var worker:workers){ClearingFrontier.reset(worker);worker.discard();}
    // Object identity, never a registry-wide clear, UUID filter or foreign town.
    var towns=SettlementState.get(w).towns;
    var foreign=towns.asList().stream().filter(value->value!=town).toList();
    for(int n=towns.size()-1;n>=0;n--)if(towns.get(n)==town)towns.remove(n);
    if(towns.size()!=foreign.size())throw new IllegalStateException("Fixture cleanup changed foreign registration count");
    for(int n=0;n<foreign.size();n++)if(towns.get(n)!=foreign.get(n))throw new IllegalStateException("Fixture cleanup changed foreign registration identity/order");
    SettlementState.get(w).checkpoint(w); // Checked files/receipts are retained.
  }

  static RuntimeException failed(ServerWorld w,JsonObject town,Throwable failure,WorkerEntity... workers) {
    LivingVillages.LOGGER.error("LV_CLEARING_FIXTURE_FAILURE town={} job={}",town.get("id"),town.get("job"),failure);
    try{cleanup(w,town,workers);}catch(RuntimeException|Error cleanup){failure.addSuppressed(cleanup);}
    return new RuntimeException(failure);
  }
  /** Test-only ticket lifetime; preserve all pre-existing native forced chunks. */
  static final class Chunks implements AutoCloseable {
    private final ServerWorld world;
    private final java.util.Set<net.minecraft.util.math.ChunkPos> acquired=new java.util.LinkedHashSet<>();
    Chunks(ServerWorld world,net.minecraft.util.math.BlockPos... participants) {
      this.world=world;
      try {
        var required=new java.util.LinkedHashSet<net.minecraft.util.math.ChunkPos>();
        for(var at:participants){var center=new net.minecraft.util.math.ChunkPos(at);for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)required.add(new net.minecraft.util.math.ChunkPos(center.x+dx,center.z+dz));}
        for(var at:required){if(!world.getForcedChunks().contains(at.toLong())){acquired.add(at);world.setChunkForced(at.x,at.z,true);}world.getChunk(at.getStartPos());}
      }catch(RuntimeException|Error failure){try{close();}catch(RuntimeException|Error cleanup){failure.addSuppressed(cleanup);}throw failure;}
    }
    @Override public void close(){
      RuntimeException failure=null;
      for(var at:java.util.List.copyOf(acquired))try{world.setChunkForced(at.x,at.z,false);acquired.remove(at);}catch(RuntimeException ex){if(failure==null)failure=ex;else failure.addSuppressed(ex);}
      if(failure!=null)throw failure;
    }
  }
  private ClearingFixtureJobs() {}
}
