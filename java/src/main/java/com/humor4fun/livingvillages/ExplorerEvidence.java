package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Exposed-block observations with complete, deduplicated walked sample identities. */
public final class ExplorerEvidence {
  public static final int STEPS=1000, RADIUS=2, OBSERVATIONS=64;
  public static final Set<String> OBJECTIVES=Set.of("all","deposits","landmarks","hazards");
  private static final Set<String> DEPOSITS=Set.of("coal_ore","iron_ore","copper_ore","gold_ore","redstone_ore","lapis_ore","diamond_ore","emerald_ore","nether_gold_ore","nether_quartz_ore","ancient_debris");
  private static final Set<String> LANDMARKS=Set.of("obsidian","amethyst_block","budding_amethyst","mossy_cobblestone","spawner");
  private static final Set<String> HAZARDS=Set.of("water","flowing_water","lava","flowing_lava","fire","soul_fire","magma","magma_block","cactus","powder_snow","sweet_berry_bush","campfire","soul_campfire");
  public static String kind(String type){
    if(!type.startsWith("minecraft:"))return null;String name=type.substring(10);
    if(DEPOSITS.contains(name.replaceFirst("^deepslate_","")))return "deposits";
    return HAZARDS.contains(name)?"hazards":LANDMARKS.contains(name)?"landmarks":null;
  }
  public static JsonArray retain(JsonArray existing,JsonArray observations,int index){
    var next=existing.deepCopy();
    for(var raw:observations){var fact=raw.getAsJsonObject();JsonObject row=null;
      for(var e:next)if(e.getAsJsonObject().get("key").equals(fact.get("key"))){row=e.getAsJsonObject();break;}
      if(row==null){if(next.size()>=OBSERVATIONS)throw new IllegalArgumentException("Explorer observation budget reached; return retained findings");row=fact.deepCopy();row.add("samples",new JsonArray());next.add(row);}
      var samples=row.getAsJsonArray("samples");if(!samples.contains(new JsonPrimitive(index))){if(samples.size()>=128)throw new IllegalArgumentException("Explorer evidence budget reached");samples.add(index);}
    }return next;
  }
  public static JsonArray reports(JsonArray trails,boolean delivered){
    var rows=new LinkedHashMap<String,JsonObject>();
    for(var raw:trails){var t=raw.getAsJsonObject();if(!t.has("survey"))continue;var s=t.getAsJsonObject("survey");if(delivered&&!s.get("stage").getAsString().equals("delivered"))continue;
      for(var value:s.getAsJsonArray("observations")){var row=value.getAsJsonObject();String key=row.get("key").getAsString();var result=rows.get(key);
        if(result==null){result=row.deepCopy();result.remove("samples");result.add("evidence",new JsonArray());rows.put(key,result);}
        var evidence=new JsonObject();evidence.add("trail",t.get("id").deepCopy());evidence.add("staff",s.get("staff").deepCopy());evidence.add("samples",row.getAsJsonArray("samples").deepCopy());evidence.add("walkedPoints",t.getAsJsonArray("points").deepCopy());result.getAsJsonArray("evidence").add(evidence);
      }
    }var result=new JsonArray();rows.values().forEach(result::add);return result;
  }
  public static void validate(JsonObject s,int size){
    try{
      if(s.get("version").getAsInt()!=1||!OBJECTIVES.contains(s.get("objective").getAsString())||!Set.of("preparing","outbound","returning","delivery","delivered").contains(s.get("stage").getAsString())||size<1||size>s.get("budget").getAsInt()+1||s.get("cursor").getAsInt()<0||s.get("cursor").getAsInt()>=size||s.get("sampled").getAsInt()< -1||s.get("sampled").getAsInt()>=size||s.getAsJsonArray("observations").size()>OBSERVATIONS||s.getAsJsonArray("segments").size()>STEPS)throw new IllegalArgumentException();
      UUID.fromString(s.get("staff").getAsString());s.get("archive").getAsLong();var keys=new HashSet<String>();
      for(var raw:s.getAsJsonArray("observations")){var row=raw.getAsJsonObject();String type=row.get("type").getAsString();if(!Objects.equals(kind(type),row.get("kind").getAsString())||kind(type)==null||!keys.add(row.get("key").getAsString())||row.getAsJsonArray("samples").isEmpty()||row.getAsJsonArray("samples").size()>128)throw new IllegalArgumentException();var samples=new HashSet<Integer>();for(var i:row.getAsJsonArray("samples"))if(i.getAsInt()<0||i.getAsInt()>=size||!samples.add(i.getAsInt()))throw new IllegalArgumentException();}
    }catch(RuntimeException e){throw new IllegalArgumentException("Invalid Explorer evidence; preserve original save and native custody",e);}
  }
  private ExplorerEvidence(){}
}
