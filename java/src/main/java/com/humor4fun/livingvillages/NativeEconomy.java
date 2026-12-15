package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;

/** Price the actual source-biome blocks after a plot survey, before accepting payment. */
public final class NativeEconomy {
  public static JsonObject needs(JsonObject template, JsonObject source, boolean special) {
    JsonArray palette = template.getAsJsonArray("palette");
    int[] counts = new int[palette.size()];
    for (JsonElement e : template.getAsJsonArray("blocks"))
      counts[e.getAsJsonArray().get(3).getAsInt()]++;
    Map<String, Double> bill = new LinkedHashMap<>();
    JsonObject recipes = NativeCatalog.index().getAsJsonObject("recipes");
    Set<String> masonry = new HashSet<>();
    NativeCatalog.index().getAsJsonArray("masonry").forEach(e -> masonry.add(e.getAsString()));
    for (int i = 0; i < counts.length; i++) {
      String original = palette.get(i).getAsString().split("\\[")[0];
      if (original.equals("minecraft:grass_block")
          || original.equals("minecraft:dirt")
          || original.endsWith("_leaves")
          || original.equals("minecraft:air")) continue;
      BlockState state = NativePalette.apply(palette.get(i).getAsString(), source);
      String id = Registries.BLOCK.getId(state.getBlock()).toString();
      Map<String, Double> recipe = new LinkedHashMap<>();
      if (recipes.has(id)) {
        for (var e : recipes.getAsJsonObject(id).entrySet())
          recipe.put(e.getKey(), e.getValue().getAsDouble());
      } else if (id.matches(
          "minecraft:(stripped_)?(oak|spruce|birch|jungle|acacia|dark_oak|mangrove|cherry)_(log|wood|planks|fence|stairs|slab|door|fence_gate)")) {
        double logs =
            id.endsWith("_planks")
                ? .25
                : id.endsWith("_fence_gate")
                    ? 1
                    : id.endsWith("_fence")
                        ? 5.0 / 12
                        : id.endsWith("_stairs")
                            ? .375
                            : id.endsWith("_slab") ? .125 : id.endsWith("_door") ? .25 : 1;
        recipe.put("logs", logs);
      } else if (masonry.contains(id)) recipe.put("minecraft:cobblestone", 1.0);
      else if (id.endsWith("_stairs") || id.endsWith("_slab") || id.endsWith("_wall"))
        recipe.put(
            "minecraft:cobblestone", id.endsWith("_stairs") ? 1.5 : id.endsWith("_slab") ? .5 : 1);
      else if (!id.startsWith("minecraft:")) recipe.put(id, 1.0);
      for (var e : recipe.entrySet()) bill.merge(e.getKey(), e.getValue() * counts[i], Double::sum);
    }
    Set<String> allowed =
        new HashSet<>(List.of("logs", "wool", "minecraft:cobblestone", "minecraft:sand"));
    if (special)
      allowed.addAll(
          List.of(
              "minecraft:book",
              "minecraft:amethyst_block",
              "minecraft:obsidian",
              "minecraft:iron_block"));
    JsonObject result = new JsonObject();
    for (var e : bill.entrySet())
      if (allowed.contains(e.getKey())
          || !e.getKey().startsWith("minecraft:")
              && !e.getKey().equals("logs")
              && !e.getKey().equals("wool")) {
        int count = (int) Math.floor(e.getValue() * .25 + 1e-8);
        if (count > 0)
          result.addProperty(
              e.getKey().equals("logs")
                  ? "minecraft:oak_log"
                  : e.getKey().equals("wool") ? "minecraft:white_wool" : e.getKey(),
              count);
      }
    return result;
  }

  private NativeEconomy() {}
}
