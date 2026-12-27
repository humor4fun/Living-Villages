package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.math.BigDecimal;
import java.util.Set;
import java.util.function.Consumer;

/** Versioned intents contain addresses, never reconstructed personal item payloads. */
public final class ServiceOrders {
  public static final String RECOVERY =
      "Legacy native handoff has no durable receipts; preserve journal and inspect both stores."
          + " This order will not replay.";
  public static final Set<String> TERMINAL = Set.of("completed", "cancelled", "paused");

  static boolean blocksDuty(JsonObject order, boolean configuredFarmer) {
    String state = order.get("state").getAsString();
    // Paused delivery is an unresolved handoff for a configured field owner.
    // Do not let crop production alter its source while inspection is pending.
    return !TERMINAL.contains(state) || configuredFarmer && state.equals("paused");
  }

  public record Plan(int slot, Runnable commit, boolean durable, Runnable attend) {
    public Plan(int slot, Runnable commit, boolean durable) { this(slot, commit, durable, () -> {}); }
    public Plan(int slot, Runnable commit) {
      this(slot, commit, false);
    }
  }

  public interface Adapter {
    Plan prepare(JsonObject order);
  }

  private static long integer(JsonObject o, String key, long minimum, long maximum) {
    JsonElement value = o.get(key);
    if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
      throw new IllegalArgumentException("Invalid service integer: " + key);
    try {
      BigDecimal number = value.getAsBigDecimal();
      if (number.compareTo(BigDecimal.valueOf(minimum)) < 0
          || number.compareTo(BigDecimal.valueOf(maximum)) > 0)
        throw new ArithmeticException("Out of range");
      return number.longValueExact();
    } catch (ArithmeticException | NumberFormatException ex) {
      throw new IllegalArgumentException("Invalid service integer: " + key, ex);
    }
  }

  private static String text(JsonObject o, String key) {
    JsonElement value = o.get(key);
    if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
      throw new IllegalArgumentException("Invalid service text: " + key);
    return value.getAsString();
  }

  public static JsonObject validate(JsonObject o) {
    if (o == null) throw new IllegalArgumentException("Missing service order");
    integer(o, "version", 1, 2);
    if(o.has("service")&&o.get("service").getAsString().equals(TailorRecipe.ID)){TailorRecipe.design(o);if(o.has("delivery"))TailorDelivery.require(o.getAsJsonObject("delivery"));}
    if(o.has("gardenDemand")&&(!o.get("gardenDemand").isJsonPrimitive()||!o.getAsJsonPrimitive("gardenDemand").isBoolean()))throw new IllegalArgumentException("Invalid garden demand marker");
    integer(o, "slot", 0, 53);
    integer(o, "progress", 0, 2);
    // Match Bedrock's safe-integer definition range without narrowing future
    // versions to int (4294967297 must never wrap into definition version 1).
    integer(o, "definition", 1, 9_007_199_254_740_991L);
    integer(o, "source", Long.MIN_VALUE, Long.MAX_VALUE);
    integer(o, "destination", Long.MIN_VALUE, Long.MAX_VALUE);
    if (o.has("outputSlot")) integer(o, "outputSlot", 0, 53);
    if (!text(o, "id").matches("[-\\w:]{1,100}")
        || !Set.of("queued", "waiting", "working", "prepared", "completed", "cancelled", "paused")
            .contains(text(o, "state")))
      throw new IllegalArgumentException("Unsupported service order; saved record preserved");
    if(o.has("customer") && text(o,"customer").length()>64)throw new IllegalArgumentException("Invalid service customer");
    for (String key : Set.of("village", "staff", "role", "service", "reason")) text(o, key);
    if(o.get("service").getAsString().equals(BakerRecipe.MILL))for(String key:Set.of("seedReserve","grainReserve","flourTarget"))MillerPlan.count(o,key,key.equals("flourTarget")?64:16);
    if(text(o,"service").equals(ClerkRecipe.ID))ClerkRecipe.lines(text(o,"id"),text(o,"clerkText"));

    return o;
  }

  private static JsonObject write(
      JsonObject o, Consumer<JsonObject> save, String state, String reason) {
    var next = o.deepCopy();
    next.addProperty("state", state);
    next.addProperty("reason", reason);
    save.accept(validate(next));
    return next;
  }

  public static JsonObject step(
      JsonObject o, Runnable ready, Adapter adapter, Consumer<JsonObject> save) {
    validate(o);
    String state = o.get("state").getAsString();
    if (TERMINAL.contains(state)) return o;
    if (state.equals("prepared")) return write(o, save, "paused", RECOVERY);
    var definition =
        NativeCatalog.index()
            .getAsJsonObject("services")
            .getAsJsonObject(o.get("service").getAsString());
    if(o.get("service").getAsString().equals(ClerkRecipe.ID)){definition=new JsonObject();definition.addProperty("version",1);definition.addProperty("steps",2);}
    if (definition == null
        || definition.get("version").getAsLong() != o.get("definition").getAsLong())
      return write(o, save, "paused", "Service definition unavailable; supplies untouched");
    Plan plan;
    try {
      ready.run();
      plan = adapter.prepare(o);
    } catch (IllegalArgumentException ex) {
      String reason = ex.getMessage();
      if (state.equals("waiting") && o.get("reason").getAsString().equals(reason)) return o;
      return write(o, save, "waiting", reason);
    }
    if (o.get("service").getAsString().equals(TailorRecipe.ID) || BakerRecipe.service(o.get("service").getAsString()) || HerbalRecipe.supports(o.get("service").getAsString())) {
      var reserved = o.deepCopy();reserved.addProperty("outputSlot", plan.slot());save.accept(reserved);o=reserved;
      try { plan.attend().run(); } catch (IllegalArgumentException ex) { return write(o, save, "waiting", ex.getMessage()); }
    }
    int progress = o.get("progress").getAsInt();
    if (progress < definition.get("steps").getAsInt()) {
      var next = o.deepCopy();
      next.addProperty("progress", progress + 1);
      return write(next, save, "working", "Preparing " + (progress + 1) + "/2");
    }
    var next = o.deepCopy();
    next.addProperty("outputSlot", plan.slot());
    next = write(next, save, "prepared", "Native handoff prepared");
    try {
      plan.commit().run();
    } catch (RuntimeException ex) {
      if (plan.durable())
        return write(
            next,
            save,
            "prepared",
            "Native custody pending: "
                + ex.getMessage()
                + "; preserve journal and original stores");
      return write(next, save, "paused", RECOVERY);
    }
    if (plan.durable()) return next; // Checked custody reconciles completion independently.
    return write(next, save, "completed", "Delivered one whole native stack");
  }

  public static JsonObject cancel(JsonObject o, Consumer<JsonObject> save) {
    validate(o);
    if (TERMINAL.contains(o.get("state").getAsString())) return o;
    var next = o.deepCopy();
    next.addProperty("cancelRequested", true);
    return write(
        next,
        save,
        o.get("state").getAsString().equals("prepared") ? "paused" : "cancelled",
        o.get("state").getAsString().equals("prepared")
            ? RECOVERY
            : "Cancelled before handoff; supplies untouched");
  }

  private ServiceOrders() {}
}
