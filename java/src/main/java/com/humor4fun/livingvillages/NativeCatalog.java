package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;

public final class NativeCatalog {
  public static final Gson JSON = new Gson();
  private static JsonObject index;
  private static final LinkedHashMap<String, JsonObject> CACHE = new LinkedHashMap<>();

  public static JsonObject index() {
    if (index == null) index = read("index.json", false);
    return index;
  }

  public static JsonObject roleCatalog() {
    return index().getAsJsonObject("roleCatalog");
  }

  public static boolean mayorAssignable(String id) {
    return roleCatalog().getAsJsonArray("roles").asList().stream()
        .map(JsonElement::getAsJsonObject)
        .anyMatch(
            role ->
                role.get("id").getAsString().equals(id)
                    && role.get("mayorAssignable").getAsBoolean());
  }

  public static List<JsonObject> layouts() {
    List<JsonObject> result = new ArrayList<>();
    index().getAsJsonArray("layouts").forEach(e -> result.add(e.getAsJsonObject()));
    return result;
  }

  // Recovery keeps published file keys independently of the current build menu.
  public static List<JsonObject> recoveryLayouts() {
    var result = new ArrayList<>(layouts());
    if (index().has("historicalLayouts"))
      index().getAsJsonArray("historicalLayouts").forEach(e -> result.add(e.getAsJsonObject()));
    return result;
  }

  public static JsonObject byFile(String file) {
    return recoveryLayouts().stream()
        .filter(e -> e.get("file").getAsString().equals(file))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown saved layout file: " + file));
  }

  public static JsonObject find(String id, String variant) {
    String type = canonicalType(id), layout = variant == null ? null : canonicalLayout(variant);
    return (layout == null ? layouts() : recoveryLayouts()).stream()
        .filter(
            e ->
                e.get("id").getAsString().equals(type)
                    && (layout == null || e.get("variant").getAsString().equals(layout)))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown building/layout: " + id));
  }

  public static String publicType(String id) {
    return id.equals("tavern") ? "juice_house" : id;
  }

  public static String canonicalType(String id) {
    return id.equals("juice_house") ? "tavern" : id;
  }

  public static String publicLayout(String id) {
    return id.equals("beer_garden")
        ? "juice_garden"
        : id.equals("taproom") ? "refreshment_hall" : id;
  }

  public static String canonicalLayout(String id) {
    return id.equals("juice_garden")
        ? "beer_garden"
        : id.equals("refreshment_hall") ? "taproom" : id;
  }

  public static JsonObject template(JsonObject layout) {
    String file = layout.get("file").getAsString();
    if (!CACHE.containsKey(file)) {
      if (CACHE.size() >= 3) CACHE.remove(CACHE.keySet().iterator().next());
      CACHE.put(file, read(file, true));
    }
    return CACHE.get(file);
  }

  private static JsonObject read(String file, boolean compressed) {
    try (InputStream source =
        NativeCatalog.class.getResourceAsStream("/data/living_villages/catalog/" + file)) {
      if (source == null) throw new IOException("Missing catalog " + file);
      try (Reader r =
          new InputStreamReader(
              compressed ? new GZIPInputStream(source) : source, StandardCharsets.UTF_8)) {
        return JsonParser.parseReader(r).getAsJsonObject();
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  public static BlockState state(String text) {
    int split = text.indexOf('[');
    Identifier id = Identifier.of(split < 0 ? text : text.substring(0, split));
    if (!Registries.BLOCK.containsId(id))
      throw new IllegalArgumentException("Unmapped Java block: " + text);
    BlockState state = Registries.BLOCK.get(id).getDefaultState();
    if (split >= 0)
      for (String setting : text.substring(split + 1, text.length() - 1).split(",")) {
        String[] pair = setting.split("=", 2);
        Property<?> property = state.getBlock().getStateManager().getProperty(pair[0]);
        if (property == null) throw new IllegalArgumentException("Unmapped Java property: " + text);
        state = with(state, property, pair[1]);
      }
    return state;
  }

  private static <T extends Comparable<T>> BlockState with(
      BlockState state, Property<T> property, String value) {
    return state.with(
        property,
        property
            .parse(value)
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        "Invalid value " + property.getName() + "=" + value)));
  }

  public static String encode(BlockState state) {
    StringBuilder s = new StringBuilder(Registries.BLOCK.getId(state.getBlock()).toString());
    if (!state.getEntries().isEmpty()) {
      s.append('[');
      boolean first = true;
      for (var e : state.getEntries().entrySet()) {
        if (!first) s.append(',');
        first = false;
        s.append(e.getKey().getName()).append('=').append(value(e.getKey(), e.getValue()));
      }
      s.append(']');
    }
    return s.toString();
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static String value(Property p, Comparable v) {
    return p.name(v);
  }

  private NativeCatalog() {}
}
