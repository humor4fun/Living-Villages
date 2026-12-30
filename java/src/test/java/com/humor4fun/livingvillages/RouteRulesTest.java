package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RouteRulesTest {
  @Test
  void inspectionCountersAreOptionalBoundedAndCannotExtendRoadOwnership() {
    var root = RouteRules.empty();
    var row = new JsonObject();
    row.addProperty("id","old-order");
    root.getAsJsonArray("roads").add(row);
    RouteRules.validate(root);
    row.addProperty("traffic",255);
    row.addProperty("damageReports",65535);
    row.addProperty("inspections",8);
    RouteRules.validate(JsonParser.parseString(root.toString()).getAsJsonObject());
    row.addProperty("traffic",256);
    assertThrows(IllegalArgumentException.class,()->RouteRules.validate(root));
    row.addProperty("traffic",1);
    row.add("tiles",new JsonArray());
    row.addProperty("damageAt",42L);
    assertThrows(IllegalArgumentException.class,()->RouteRules.validate(root));
  }

  JsonObject fixture() {
    return JsonParser.parseReader(
            new InputStreamReader(
                getClass().getResourceAsStream("/data/living_villages/catalog/route-fixtures.json"),
                StandardCharsets.UTF_8))
        .getAsJsonObject();
  }

  @Test
  void executableBedrockLimitsKitAndBridgeApproachesMatch() {
    var f = fixture();
    for (var e :
        Map.of(
                "trailLength",
                RouteRules.TRAIL_LENGTH,
                "trails",
                RouteRules.TRAILS,
                "sites",
                RouteRules.SITES,
                "roads",
                RouteRules.ROADS,
                "roadLength",
                RouteRules.ROAD_LENGTH,
                "bridgeLength",
                RouteRules.BRIDGE_LENGTH,
                "teams",
                RouteRules.TEAMS)
            .entrySet())
      assertEquals(e.getValue().intValue(), f.get(e.getKey()).getAsInt(), e.getKey());
    assertEquals(RouteRules.KIT.size(), f.getAsJsonObject("kit").size());
    RouteRules.KIT.forEach(
        (id, n) -> assertEquals(n.intValue(), f.getAsJsonObject("kit").get(id).getAsInt(), id));
    assertEquals(RouteRules.SITES_PER_TOWN, f.get("sitesPerTown").getAsInt());
    assertEquals(RouteRules.BRIDGES, f.get("bridgeRecords").getAsInt());
    assertEquals(3, f.getAsJsonArray("strip").size());
    for (var e : f.getAsJsonArray("bridges")) {
      var b = e.getAsJsonObject();
      var ys = b.getAsJsonArray("heights");
      for (int n = 0; n < ys.size(); n++)
        assertEquals(
            ys.get(n).getAsInt(),
            RouteRules.bridgeY(
                b.get("from").getAsInt(), b.get("to").getAsInt(), b.get("length").getAsInt(), n));
    }
    assertEquals("E", RouteRules.direction(7, 2));
    assertEquals("N", RouteRules.direction(1, -5));
  }

  @Test
  void legacySavesGainEmptyRoutesAndUnknownVersionsFailClosed() {
    var state = new SettlementState();
    var nbt = state.writeNbt(new net.minecraft.nbt.NbtCompound(), null);
    assertEquals(state.routes, SettlementState.read(nbt, null).routes);
    var unknown = RouteRules.empty();
    unknown.addProperty("version", 2);
    assertThrows(IllegalArgumentException.class, () -> RouteRules.validate(unknown));
    var root = RouteRules.empty();
    var record = new JsonObject();
    record.addProperty("id", "same");
    root.getAsJsonArray("sites").add(record);
    root.getAsJsonArray("sites").add(record.deepCopy());
    final var invalid = root;
    assertThrows(IllegalArgumentException.class, () -> RouteRules.validate(invalid));
  }
}
