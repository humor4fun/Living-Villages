package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

class CaravanProductionTest {
  static JsonObject town(String id, int x, boolean full) {
    var t = new JsonObject();
    t.addProperty("id", id);
    t.addProperty("x", x);
    t.addProperty("y", 64);
    t.addProperty("z", 0);
    var done = new JsonArray();
    for (int i = 0; i < (full ? 64 : 4); i++) done.add(new JsonObject());
    t.add("completed", done);
    return t;
  }

  static JsonObject road(String id, String from, String to) {
    return CaravanRulesTest.road(id, from, to, 0);
  }

  @Test
  void freshFullDonorsDiscoverFullRelayWithoutAnyPreseededNextLinks() {
    var a = town("a", 0, true);
    var b = town("b", 12, true);
    var c = town("c", 24, false);
    var towns = new JsonArray();
    for (var t : List.of(a, b, c)) towns.add(t);
    var roads = new JsonArray();
    roads.add(road("ab", "a", "b"));
    roads.add(road("bc", "b", "c"));
    var sources = new NbtCompound();
    var route = CaravanProduction.route(towns, roads, sources, a);
    assertEquals(List.of("ab", "bc"), route.legs());
    assertEquals(List.of("a", "b", "c"), route.towns());
    assertTrue(sources.isEmpty(), "Discovery must not depend on or fabricate saved next links");
  }

  @Test
  void cyclicSavedPreferencesFallBackToAnIndependentCycleFreeSourceItinerary() {
    var towns = new JsonArray();
    var a = town("a", 0, true);
    for (var t : List.of(a, town("b", 12, true), town("c", 24, false))) towns.add(t);
    var roads = new JsonArray();
    roads.add(road("ab", "a", "b"));
    roads.add(road("bc", "b", "c"));
    var sources = new NbtCompound();
    var sa = new NbtCompound();
    sa.putString("next", "b");
    sources.put("a", sa);
    var sb = new NbtCompound();
    sb.putString("next", "a");
    sources.put("b", sb);
    assertEquals(List.of("ab", "bc"), CaravanProduction.route(towns, roads, sources, a).legs());
    roads.remove(roads.get(1));
    assertNull(
        CaravanProduction.route(towns, roads, sources, a),
        "Full-only cycle cannot receive a shipment");
  }

  @Test
  void discoveryRejectsBrokenPausedDefeatedOrIncompatibleRelays() {
    var towns = new JsonArray();
    var a = town("a", 0, true);
    var b = town("b", 12, true);
    var c = town("c", 24, false);
    for (var t : List.of(a, b, c)) towns.add(t);
    var roads = new JsonArray();
    roads.add(road("ab", "a", "b"));
    roads.add(road("bc", "b", "c"));
    b.addProperty("paused", true);
    assertNull(CaravanProduction.discover(towns, roads, a));
    b.addProperty("paused", false);
    b.addProperty("faction", "pillager");
    assertNull(CaravanProduction.discover(towns, roads, a));
    b.addProperty("defeated", true);
    assertNull(CaravanProduction.discover(towns, roads, a));
    b.remove("defeated");
    b.remove("faction");
    roads.get(1).getAsJsonObject().addProperty("dirty", true);
    assertNull(CaravanProduction.discover(towns, roads, a));
    roads.get(1).getAsJsonObject().remove("dirty");
    assertNotNull(CaravanProduction.discover(towns, roads, a));
  }

  @Test
  void theTwentyFourthLegCanArriveButDiscoveryCannotTraverseATwentyFifth() {
    var towns = new JsonArray();
    var roads = new JsonArray();
    for (int i = 0; i <= 25; i++) {
      towns.add(town("t" + i, i, i != 25));
      if (i > 0) roads.add(road("r" + i, "t" + (i - 1), "t" + i));
    }
    var a = towns.get(0).getAsJsonObject();
    assertNull(CaravanProduction.discover(towns, roads, a));
    towns.set(24, town("t24", 24, false));
    assertEquals(24, CaravanProduction.discover(towns, roads, a).legs().size());
  }

  @Test
  void existingValidOnwardChainKeepsItsRecipientInsteadOfRerollingToANearerOne() {
    var towns = new JsonArray();
    var a = town("a", 0, true);
    for (var t : List.of(a, town("b", 12, true), town("c", 24, false), town("d", 1, false)))
      towns.add(t);
    var roads = new JsonArray();
    roads.add(road("ab", "a", "b"));
    roads.add(road("bc", "b", "c"));
    roads.add(road("ad", "a", "d"));
    assertEquals(List.of("ad"), CaravanProduction.discover(towns, roads, a).legs());
    var sources = new NbtCompound();
    var sa = new NbtCompound();
    sa.putString("next", "b");
    sources.put("a", sa);
    var sb = new NbtCompound();
    sb.putString("next", "c");
    sources.put("b", sb);
    assertEquals(List.of("ab", "bc"), CaravanProduction.route(towns, roads, sources, a).legs());
  }
}
