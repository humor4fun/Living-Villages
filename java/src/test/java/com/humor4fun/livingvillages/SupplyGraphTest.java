package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class SupplyGraphTest {
  @Test void exportedGraphCoversEveryNativeFamilyAndAllStableRoles() {
    var graph=SettlementSupplyGraph.graph();Set<String> families=new HashSet<>(),roles=new HashSet<>();int professions=0,specials=0;
    for(JsonElement e:graph.getAsJsonArray("nodes")){
      var n=e.getAsJsonObject();String kind=n.get("kind").getAsString();
      if(kind.equals("building"))families.add(n.get("key").getAsString());
      if(kind.equals("profession")){professions++;roles.add(n.get("key").getAsString());}
      if(kind.equals("special")){specials++;roles.add(n.get("key").getAsString());}
      if(n.get("id").getAsString().startsWith("service:planned:"))assertTrue(n.get("planned").getAsBoolean());
    }
    assertEquals(89,families.size());assertEquals(41,professions);assertEquals(4,specials);assertEquals(45,roles.size());
    var actual=new HashSet<String>();for(var layout:NativeCatalog.layouts())actual.add(layout.get("id").getAsString());assertEquals(actual,families);
    Set<String> ids=new HashSet<>();for(JsonElement e:graph.getAsJsonArray("nodes"))assertTrue(ids.add(e.getAsJsonObject().get("id").getAsString()));
    for(JsonElement e:graph.getAsJsonArray("edges")){assertTrue(ids.contains(e.getAsJsonObject().get("from").getAsString()));assertTrue(ids.contains(e.getAsJsonObject().get("to").getAsString()));}
  }
  @Test void bothEditionsUseTheSameTwoTownCountAndReadinessVectors() throws Exception {
    try(var reader=new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/supply-observations.json")),StandardCharsets.UTF_8)){
      for(JsonElement e:JsonParser.parseReader(reader).getAsJsonArray()){
        var snapshot=e.getAsJsonObject();String before=snapshot.toString();var states=SettlementSupplyGraph.evaluate(snapshot,SettlementSupplyGraph.graph());
        for(var expected:snapshot.getAsJsonObject("expect").entrySet()){
          var actual=states.getAsJsonObject(expected.getKey());var pair=expected.getValue().getAsJsonArray();
          assertEquals(pair.get(0).getAsInt(),actual.get("count").getAsInt(),expected.getKey());assertEquals(pair.get(1).getAsInt(),actual.get("operational").getAsInt(),expected.getKey());
        }
        assertEquals(before,snapshot.toString());
      }
    }
  }
}
