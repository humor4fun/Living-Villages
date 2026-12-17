package com.humor4fun.livingvillages;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MoatCommissionTest {
  static JsonObject fixture() {
    return JsonParser.parseString("""
      {"palette":["minecraft:water","minecraft:oak_planks","minecraft:air"],
       "blocks":[[0,0,0,0],[1,0,0,1],[8,0,8,0]],"layoutSeed":79,"appearance":"retained",
       "moatBasin":{"version":1,"fillableCount":1,"migration":"legacy-uncredited","cells":[[0,0,0]]}}
      """).getAsJsonObject();
  }
  @Test void dryCommissionTouchesOnlyDeclaredMoatNotDecorativeWaterOrBridge() {
    var template=fixture();var original=template.deepCopy();MoatControls.dryCommission(template);
    assertEquals(2,template.getAsJsonArray("blocks").get(0).getAsJsonArray().get(3).getAsInt());
    assertEquals(original.getAsJsonArray("blocks").get(1),template.getAsJsonArray("blocks").get(1));
    assertEquals(original.getAsJsonArray("blocks").get(2),template.getAsJsonArray("blocks").get(2));
    assertEquals(original.get("layoutSeed"),template.get("layoutSeed"));assertEquals(original.get("appearance"),template.get("appearance"));
    assertEquals("commissioned-dry",template.getAsJsonObject("moatBasin").get("migration").getAsString());
  }
  @Test void invalidClaimsNeverPartiallyRewriteLayoutAndUnclaimedFluidsStayAutomatic() {
    var template=fixture();template.getAsJsonObject("moatBasin").getAsJsonArray("cells").get(0).getAsJsonArray().set(0,new JsonPrimitive(1));
    var before=template.deepCopy();assertThrows(IllegalArgumentException.class,()->MoatControls.dryCommission(template));assertEquals(before,template);
    var unclaimed=fixture();unclaimed.remove("moatBasin");before=unclaimed.deepCopy();MoatControls.dryCommission(unclaimed);assertEquals(before,unclaimed);
  }
}
