package com.humor4fun.livingvillages;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PublicSpaceRulesTest {
  static JsonObject plan() {
    return JsonParser.parseString("{\"points\":100,\"needs\":{\"logs\":4,\"minecraft:cobblestone\":7}}").getAsJsonObject();
  }
  @Test void partialPaymentsReloadWithoutBuyingAnotherLayer() {
    var b = new JsonObject();
    PublicSpaceRules.donate(b,plan(),Map.of("logs",3));
    b = JsonParser.parseString(b.toString()).getAsJsonObject();
    assertEquals(1,PublicSpaceRules.remaining(b,plan()).get("logs").getAsInt());
    PublicSpaceRules.donate(b,plan(),Map.of("logs",1,"minecraft:cobblestone",7));
    assertEquals(1,PublicSpaceRules.armor(b).get("level").getAsInt());
    assertEquals(100,PublicSpaceRules.armor(b).get("durability").getAsInt());
    assertEquals(4,PublicSpaceRules.remaining(b,plan()).get("logs").getAsInt());
    assertFalse(b.has("stocked"));
  }
  @Test void extraLayersAddBudgetWithoutChangingCellsOrInventory() {
    var b = JsonParser.parseString("{\"stocked\":[\"original\"],\"layoutSeed\":42}").getAsJsonObject();
    for (int n=0;n<3;n++) PublicSpaceRules.donate(b,plan(),Map.of("logs",4,"minecraft:cobblestone",7));
    assertEquals(300,PublicSpaceRules.armor(b).get("durability").getAsInt());
    assertEquals("original",b.getAsJsonArray("stocked").get(0).getAsString());
    assertEquals(42,b.get("layoutSeed").getAsInt());
    assertFalse(b.has("blocks"));
  }
  @Test void rejectsOverpaymentFractionalCorruptionAndOverflow() {
    var b = new JsonObject();
    assertThrows(IllegalArgumentException.class,() -> PublicSpaceRules.donate(b,plan(),Map.of("logs",5)));
    assertFalse(b.has("reinforcement"));
    b.add("reinforcement",JsonParser.parseString("{\"level\":1.5,\"durability\":1}").getAsJsonObject());
    assertThrows(IllegalArgumentException.class,() -> PublicSpaceRules.validate(b,plan()));
    b.add("reinforcement",JsonParser.parseString("{\"level\":9007199254740991,\"durability\":1}").getAsJsonObject());
    assertThrows(IllegalArgumentException.class,() -> PublicSpaceRules.validate(b,plan()));
  }
  @Test void nativePlaqueLinesKeepSavedNamesLegible() {
    for (String name:List.of("Copper Maple Workshop 01","Morning Lantern Workshop 64","Amber Willow Hall 9999")) {
      var lines=PublicSpaceRules.nameLines(name);
      assertTrue(lines.size()<=4); assertTrue(lines.stream().allMatch(s -> s.length()<=15));
      assertEquals(name,String.join(" ",lines));
    }
  }
}
