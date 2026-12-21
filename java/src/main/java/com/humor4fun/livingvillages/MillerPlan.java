package com.humor4fun.livingvillages;

import com.google.gson.JsonObject;

/** Pure count policy; observed quantities never create items. */
final class MillerPlan {
  static int count(JsonObject o, String key, int fallback) {
    if(!o.has(key)) return fallback;
    var n=o.get(key);
    if(!n.isJsonPrimitive()||!n.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Invalid Miller "+key);
    try { int value=n.getAsBigDecimal().intValueExact();if(value<0||value>3456)throw new ArithmeticException();return value; }
    catch(ArithmeticException ex){throw new IllegalArgumentException("Miller reserves and target must be whole counts 0–3456");}
  }
  static void ready(JsonObject o, int seeds, int grain, int flour) {
    if(seeds<count(o,"seedReserve",16))throw new IllegalArgumentException("Seed shortage: retain configured wheat seeds in grain store");
    if(grain-3<count(o,"grainReserve",16))throw new IllegalArgumentException("Emergency grain shortage: retain configured wheat after a whole three-wheat batch");
    if(flour+3>count(o,"flourTarget",64))throw new IllegalArgumentException("Flour target reached or less than one whole batch needed");
  }
  private MillerPlan() {}
}
