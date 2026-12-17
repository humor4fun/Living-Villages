package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;

/** Shared player policy; harvest cycles, never fictional vanilla seasons or trade credits. */
public final class FarmerPlan {
  public static final List<String> CROPS = List.of("wheat", "carrot", "potato", "beetroot");
  public static JsonObject create(String rotation, int quota, int reserve, boolean repeat) {
    var p = new JsonObject();
    p.addProperty("version", 1);
    var crops = new JsonArray();
    for (String crop : rotation.split(",", -1)) crops.add(crop);
    p.add("crops", crops);
    p.addProperty("quota", quota); p.addProperty("reserve", reserve);
    p.addProperty("repeat", repeat); p.addProperty("index", 0);
    p.addProperty("progress", 0); p.addProperty("completed", 0);
    p.addProperty("draining", false); p.addProperty("done", false);
    return validate(p);
  }
  static int integer(JsonObject p, String k, int min, int max) {
    var e = p.get(k);
    if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()
        || e.getAsDouble() != e.getAsInt() || e.getAsInt() < min || e.getAsInt() > max)
      throw new IllegalArgumentException("Invalid crop plan " + k + "; preserve saved field");
    return e.getAsInt();
  }
  public static JsonObject validate(JsonObject p) {
    integer(p,"version",1,1);
    var crops = p.getAsJsonArray("crops");
    if (crops == null || crops.isEmpty() || crops.size() > 4)
      throw new IllegalArgumentException("Choose one to four native crops");
    var seen = new HashSet<String>();
    for (var c : crops)
      if (!CROPS.contains(c.getAsString()) || !seen.add(c.getAsString()))
        throw new IllegalArgumentException("Choose unique wheat, carrot, potato or beetroot crops");
    integer(p,"quota",1,4096); integer(p,"reserve",0,64);
    integer(p,"index",0,crops.size()-1); integer(p,"progress",0,Integer.MAX_VALUE);
    integer(p,"completed",0,Integer.MAX_VALUE);
    for (String k : List.of("repeat","draining","done"))
      if (!p.has(k) || !p.get(k).isJsonPrimitive() || !p.getAsJsonPrimitive(k).isBoolean())
        throw new IllegalArgumentException("Invalid crop plan " + k);
    return p;
  }
  static String crop(JsonObject p) { return p.getAsJsonArray("crops").get(p.get("index").getAsInt()).getAsString(); }
  public static String summary(JsonObject p) {
    validate(p);
    return (p.get("done").getAsBoolean() ? "Completed" : p.get("draining").getAsBoolean() ? "Draining" : "Growing")
        + " " + crop(p) + ": " + p.get("progress").getAsInt() + "/" + p.get("quota").getAsInt()
        + " native produce; " + p.get("completed").getAsInt() + " crop orders completed; keep "
        + p.get("reserve").getAsInt() + " planting items per crop. Rotation " + p.get("crops")
        + (p.get("repeat").getAsBoolean() ? " (repeat)" : " (once)");
  }
  private FarmerPlan() {}
}
