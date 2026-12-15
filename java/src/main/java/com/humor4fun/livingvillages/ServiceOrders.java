package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.Set;
import java.util.function.Consumer;

/** Versioned intents contain addresses, never reconstructed personal item payloads. */
public final class ServiceOrders {
  public static final String RECOVERY =
      "Native handoff uncertain; inspect both stores. Original items are preserved; this order will"
          + " not replay.";
  public static final Set<String> TERMINAL = Set.of("completed", "cancelled", "paused");

  public record Plan(int slot, Runnable commit) {}

  public interface Adapter {
    Plan prepare(JsonObject order);
  }

  public static JsonObject validate(JsonObject o) {
    if (o.get("version").getAsInt() != 1
        || !o.get("id").getAsString().matches("[-\\w:]{1,100}")
        || o.get("slot").getAsInt() < 0
        || o.get("slot").getAsInt() >= 54
        || o.get("progress").getAsInt() < 0
        || o.get("progress").getAsInt() > 2
        || !Set.of("queued", "waiting", "working", "prepared", "completed", "cancelled", "paused")
            .contains(o.get("state").getAsString()))
      throw new IllegalArgumentException("Unsupported service order; saved record preserved");
    for (String key : Set.of("village", "staff", "role", "service", "reason"))
      if (!o.getAsJsonPrimitive(key).isString())
        throw new IllegalArgumentException("Invalid service text");
    if (o.get("definition").getAsInt() < 1)
      throw new IllegalArgumentException("Invalid service definition");
    for (String key : Set.of("source", "destination")) o.get(key).getAsLong();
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
    if (definition == null
        || definition.get("version").getAsInt() != o.get("definition").getAsInt())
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
      return write(next, save, "paused", RECOVERY);
    }
    return write(next, save, "completed", "Delivered one whole native stack");
  }

  public static JsonObject cancel(JsonObject o, Consumer<JsonObject> save) {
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
