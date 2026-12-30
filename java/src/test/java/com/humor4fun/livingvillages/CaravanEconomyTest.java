package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class CaravanEconomyTest {
  @Test void unsignedSeedMatchesBedrockGoldenVectors() {
    assertEquals(2166136261L, CaravanEconomy.seed(""));
    assertEquals(3826002220L, CaravanEconomy.seed("a"));
    assertEquals(1335831723L, CaravanEconomy.seed("hello"));
  }

  @Test void bagCountSpansOneThroughFiveWithoutAnyDepotInput() {
    var result = new HashSet<Integer>();
    for (long n = 0; n < 5; n++) result.add(CaravanEconomy.bags(n));
    assertEquals(Set.of(1,2,3,4,5), result);
    assertEquals(2, CaravanEconomy.bags(4294967295L + 1));
  }

  @Test void localRecipeDeduplicatesPoolInOriginalOrder() {
    var p = JsonParser.parseString("{\"wood\":\"oak\",\"base\":\"minecraft:cobblestone\",\"local\":{\"timber\":\"foreign:log\"}}").getAsJsonObject();
    var pool = CaravanEconomy.pool(p);
    assertEquals("foreign:log", pool.get(0).getAsString());
    assertEquals("minecraft:cobblestone", pool.get(1).getAsString());
    assertEquals(JsonParser.parseString("[\"foreign:log\",\"minecraft:cobblestone\","
        + "\"minecraft:coal\",\"minecraft:wheat\",\"minecraft:bread\",\"minecraft:carrot\","
        + "\"minecraft:potato\",\"minecraft:white_wool\",\"minecraft:iron_ingot\","
        + "\"minecraft:leather\",\"minecraft:paper\"]"), pool,
        "The base cobblestone already occupies its first slot; fixed cobblestone adds no duplicate");
    var distinct = p.deepCopy(); distinct.addProperty("base", "foreign:stone");
    var distinctPool = CaravanEconomy.pool(distinct);
    assertEquals(12, distinctPool.size());
    assertEquals("foreign:log", distinctPool.get(0).getAsString());
    assertEquals("foreign:stone", distinctPool.get(1).getAsString());
    assertEquals("minecraft:cobblestone", distinctPool.get(2).getAsString());
    var collision = p.deepCopy();
    collision.getAsJsonObject("local").addProperty("timber", "minecraft:cobblestone");
    var collisionPool = CaravanEconomy.pool(collision);
    var expectedCollision = pool.deepCopy(); expectedCollision.remove(0);
    assertEquals(expectedCollision, collisionPool,
        "Timber, base and the fixed entry collapse once at the original first position");
    for (int bag = 0; bag < 5; bag++) for (int slot = 0; slot < 27; slot++) {
      var a = CaravanEconomy.slot(4294967295L, pool, bag, slot);
      assertTrue(pool.contains(a.get("type")));
      assertTrue(a.get("amount").getAsInt() >= 1 && a.get("amount").getAsInt() <= 8);
      assertEquals(a, CaravanEconomy.slot(4294967295L, pool, bag, slot));
    }
  }

  @Test void exportedRecipeVectorsAreActualBedrockResults() {
    var catalog = NativeCatalog.index().getAsJsonObject("caravans");
    for (var e : catalog.getAsJsonArray("recipeVectors")) {
      var v = e.getAsJsonObject();
      var palette = v.getAsJsonObject("palette");
      long seed = v.get("seed").getAsLong();
      assertEquals(seed, CaravanEconomy.seed(v.get("id").getAsString()));
      assertEquals(v.get("bags").getAsInt(), CaravanEconomy.bags(seed));
      assertEquals(v.get("pool"), CaravanEconomy.pool(palette));
      for (var item : v.getAsJsonArray("slots")) {
        var slot = item.getAsJsonObject();
        assertEquals(slot.get("cargo"), CaravanEconomy.slot(seed, CaravanEconomy.pool(palette),
            slot.get("bag").getAsInt(), slot.get("slot").getAsInt()));
      }
    }
  }
  @Test void productionAndConsumptionTokensIgnoreCompoundInsertionOrderButRetainTypesAndValues() throws Exception {
    var a = new net.minecraft.nbt.NbtCompound();
    a.putString("foreign:second","opaque"); a.putInt("count",7);
    var b = new net.minecraft.nbt.NbtCompound(); b.putInt("count",7); b.putString("foreign:second","opaque");
    assertEquals(CaravanCustody.hash(a),CaravanCustody.hash(b));
    b.putInt("count",8); assertNotEquals(CaravanCustody.hash(a),CaravanCustody.hash(b));
    b.putString("count","7"); assertNotEquals(CaravanCustody.hash(a),CaravanCustody.hash(b));
  }

}
