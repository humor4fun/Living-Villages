package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.*;

/** Saved public works are additive to the original building and construction journal. */
final class PublicSpaceRules {
  static final long MAX = 9_007_199_254_740_991L;
  static long integer(JsonObject o, String key, long fallback) {
    if (!o.has(key)) return fallback;
    if (!o.get(key).isJsonPrimitive() || !o.getAsJsonPrimitive(key).isNumber())
      throw new IllegalArgumentException("Invalid public-space number: " + key);
    try {
      long n = new BigDecimal(o.get(key).getAsString()).longValueExact();
      if (n < 0 || n > MAX) throw new ArithmeticException();
      return n;
    } catch (RuntimeException e) {
      throw new IllegalArgumentException("Invalid public-space integer: " + key, e);
    }
  }

  static JsonObject armor(JsonObject building) {
    return building.has("reinforcement")
        ? building.getAsJsonObject("reinforcement") : new JsonObject();
  }

  static void validate(JsonObject building, JsonObject plan) {
    var r = armor(building);
    long points = integer(plan, "points", 0), level = integer(r, "level", 0);
    long durability = integer(r, "durability", 0);
    if (points < 1 || level > MAX / points || durability > level * points)
      throw new IllegalArgumentException("Invalid saved blast budget; preserve building record");
    var needs = plan.getAsJsonObject("needs");
    if (needs.size() == 0) throw new IllegalArgumentException("Building has no reinforcement bill");
    var donations = r.has("donations") ? r.getAsJsonObject("donations") : new JsonObject();
    for (var e : donations.entrySet())
      if (!needs.has(e.getKey())
          || integer(donations, e.getKey(), 0) > integer(needs, e.getKey(), 0))
        throw new IllegalArgumentException("Invalid reinforcement donation");
    if (needs.entrySet().stream().allMatch(e ->
        integer(donations, e.getKey(), 0) == integer(needs, e.getKey(), 0)))
      throw new IllegalArgumentException("Unapplied reinforcement layer");
  }

  static JsonObject remaining(JsonObject building, JsonObject plan) {
    validate(building, plan);
    var r = armor(building);
    var paid = r.has("donations") ? r.getAsJsonObject("donations") : new JsonObject();
    var out = new JsonObject();
    for (var e : plan.getAsJsonObject("needs").entrySet())
      out.addProperty(e.getKey(), integer(plan.getAsJsonObject("needs"), e.getKey(), 0)
          - integer(paid, e.getKey(), 0));
    return out;
  }

  static void donate(JsonObject building, JsonObject plan, Map<String, Integer> delivery) {
    var remaining = remaining(building, plan);
    var next = armor(building).deepCopy();
    var paid = next.has("donations") ? next.getAsJsonObject("donations") : new JsonObject();
    for (var e : delivery.entrySet()) {
      if (!remaining.has(e.getKey()) || e.getValue() < 1
          || e.getValue() > integer(remaining, e.getKey(), 0))
        throw new IllegalArgumentException("Reinforcement delivery exceeds the next layer");
      paid.addProperty(e.getKey(), integer(paid, e.getKey(), 0) + e.getValue());
    }
    long level = integer(next, "level", 0), points = integer(plan, "points", 0);
    if (level >= MAX / points) throw new IllegalArgumentException("Reinforcement limit reached");
    if (plan.getAsJsonObject("needs").entrySet().stream().allMatch(e ->
        integer(paid, e.getKey(), 0) == integer(plan.getAsJsonObject("needs"), e.getKey(), 0))) {
      next.addProperty("level", level + 1);
      next.addProperty("durability", integer(next, "durability", 0) + points);
      next.add("donations", new JsonObject());
    } else next.add("donations", paid);
    building.add("reinforcement", next);
    validate(building, plan);
  }

  static List<String> nameLines(String name) {
    var lines = new ArrayList<String>();
    String line = "";
    for (String word : name.split(" ")) {
      if (word.length() > 15) word = word.substring(0,12) + "...";
      if (!line.isEmpty() && line.length() + word.length() + 1 > 15) {
        lines.add(line); line = "";
      }
      line += (line.isEmpty() ? "" : " ") + word;
    }
    if (!line.isEmpty()) lines.add(line);
    if (lines.size() > 4) {
      lines = new ArrayList<>(lines.subList(0,4));
      String last = lines.get(3);
      lines.set(3,last.substring(0,Math.min(12,last.length())) + "...");
    }
    return lines;
  }

  static String shortCount(long n) {
    long[] sizes = {1_000_000_000_000L,1_000_000_000L,1_000_000L,1_000L};
    String[] suffixes = {"t","b","m","k"};
    for (int i=0;i<sizes.length;i++) if(n>=sizes[i]) return (n/sizes[i])+suffixes[i];
    return Long.toString(n);
  }

  static List<String> plaqueValues(JsonObject building, JsonObject plan) {
    var needs=remaining(building,plan); var armor=armor(building);
    long level=integer(armor,"level",0), max=level*integer(plan,"points",0);
    String r="R: "+shortCount(level), b="B: "+(max==0 ? 0 : (long)Math.floor((double)integer(armor,"durability",0)/max*100))+"%";
    String l="L: "+shortCount(integer(needs,"logs",0)), m="M: "+shortCount(integer(needs,"minecraft:cobblestone",0));
    return (r+" "+b).length()<=15 ? List.of(r+" "+b,l,m,"Use builder") : List.of(r,b,l,m);
  }

  // Recognize our prior value layout without treating arbitrary player text as managed.
  static boolean managedValues(List<String> lines) {
    String count="[0-9]+[kbmt]?";
    return (lines.get(0).matches("R: "+count+" B: [0-9]+%")
        && lines.get(1).matches("L: "+count) && lines.get(2).matches("M: "+count) && lines.get(3).equals("Use builder"))
        || (lines.get(0).matches("R: "+count) && lines.get(1).matches("B: [0-9]+%")
        && lines.get(2).matches("L: "+count) && lines.get(3).matches("M: "+count));
  }

  private PublicSpaceRules() {}
}
