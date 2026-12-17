package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Bounded explicit cells; no ambient ownership or synthetic growth. */
public final class GardenPlan {
  public static final Set<String> PLANTS=Set.of("berries","wheat","poppy","dandelion","oak");
  public static JsonObject validate(JsonObject p) {
    FarmerPlan.integer(p,"version",1,1);FarmerPlan.integer(p,"reserve",1,64);FarmerPlan.integer(p,"cursor",0,8);
    if(!p.has("kind")||!p.get("kind").getAsString().equals("garden"))throw new IllegalArgumentException("Invalid garden journal");
    var cells=p.getAsJsonArray("cells");if(cells==null||cells.isEmpty()||cells.size()>9)throw new IllegalArgumentException("Choose one to nine garden cells");
    var seen=new HashSet<String>();int x=0,y=0,z=0;
    for(var raw:cells){var c=raw.getAsJsonObject();var a=c.getAsJsonObject("at");
      int cx=FarmerPlan.integer(a,"x",-30000000,30000000),cy=FarmerPlan.integer(a,"y",-63,319),cz=FarmerPlan.integer(a,"z",-30000000,30000000);
      if(seen.isEmpty()){x=cx;y=cy;z=cz;}
      if(!seen.add(cx+","+cy+","+cz)||Math.abs(cx-x)>2||cy!=y||Math.abs(cz-z)>2||!PLANTS.contains(c.get("plant").getAsString())||!Set.of("empty","owned","replant","retired").contains(c.get("phase").getAsString())||!c.has("soil"))throw new IllegalArgumentException("Invalid saved garden cell; preserve journal");
    }return p;
  }
  static JsonObject cell(int x,int y,int z,String plant,String soil){var c=new JsonObject();var a=new JsonObject();a.addProperty("x",x);a.addProperty("y",y);a.addProperty("z",z);c.add("at",a);c.addProperty("plant",plant);c.addProperty("soil",soil);c.addProperty("phase","empty");return c;}
  private GardenPlan(){}
}
