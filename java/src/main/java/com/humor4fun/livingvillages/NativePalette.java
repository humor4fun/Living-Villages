package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** One source biome per footprint; unknown biomes use observed resources. */
public final class NativePalette {
  private static final Set<String> WOODS =
      Set.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry");

  public static JsonObject sample(ServerWorld w, BlockPos origin, JsonObject template) {
    int width = template.get("width").getAsInt(),
        depth = template.get("depth").getAsInt(),
        entry = template.getAsJsonObject("entry").get("y").getAsInt();
    BlockPos source = origin.add(width / 2, entry, depth / 2);
    if (!w.isChunkLoaded(source)) throw new IllegalStateException("Source biome is unloaded");
    String biome =
        w.getBiome(source)
            .getKey()
            .map(k -> k.getValue().toString())
            .orElse("unknown:unregistered");
    String wood = null, stone = null, ground = null, leaf = null;
    for (int dx = 0; dx < 4; dx++)
      for (int dz = 0; dz < 4; dz++)
        for (int dy = -8; dy <= 12; dy += 2) {
          BlockPos at = origin.add(dx * (width - 1) / 3, entry + dy, dz * (depth - 1) / 3);
          if (!w.isChunkLoaded(at)) continue;
          if (!w.getBiome(at).getKey().map(k -> k.getValue().toString()).orElse("").equals(biome))
            continue;
          BlockState b = w.getBlockState(at);
          String id = Registries.BLOCK.getId(b.getBlock()).toString();
          if (b.isIn(BlockTags.LOGS)) {
            String kind =
                id.replace("minecraft:", "")
                    .replace("stripped_", "")
                    .replace("_log", "")
                    .replace("_wood", "");
            if (WOODS.contains(kind)) {
              wood = kind;
              leaf = "minecraft:" + kind + "_leaves";
            }
          }
          if (stone == null
              && (b.isIn(BlockTags.BASE_STONE_OVERWORLD)
                  || b.isOf(Blocks.SANDSTONE)
                  || b.isOf(Blocks.RED_SANDSTONE)))
            stone = id.equals("minecraft:stone") ? "minecraft:cobblestone" : id;
          if (ground == null && (b.isIn(BlockTags.DIRT) || b.isIn(BlockTags.SAND))) ground = id;
        }
    if (biome.startsWith("minecraft:")) {
      String b = biome.substring(10);
      if (b.contains("desert") || b.contains("badlands")) {
        wood = "";
        leaf = "";
        stone = b.contains("badlands") ? "minecraft:red_sandstone" : "minecraft:sandstone";
        ground = b.contains("badlands") ? "minecraft:red_sand" : "minecraft:sand";
      } else if (wood == null) {
        wood =
            b.contains("taiga") || b.equals("snowy_plains") || b.equals("grove")
                ? "spruce"
                : b.contains("savanna")
                    ? "acacia"
                    : b.contains("birch")
                        ? "birch"
                        : b.contains("jungle")
                            ? "jungle"
                            : b.contains("dark_forest")
                                ? "dark_oak"
                                : b.contains("mangrove")
                                    ? "mangrove"
                                    : b.contains("cherry")
                                        ? "cherry"
                                        : Set.of(
                                                    "plains",
                                                    "sunflower_plains",
                                                    "forest",
                                                    "flower_forest",
                                                    "meadow",
                                                    "swamp",
                                                    "windswept_hills",
                                                    "windswept_forest")
                                                .contains(b)
                                            ? "oak"
                                            : "";
        leaf = wood.isEmpty() ? "" : "minecraft:" + wood + "_leaves";
      }
    }
    if (stone == null && (wood == null || wood.isEmpty()))
      throw new IllegalArgumentException(
          "Unknown biome needs visible local stone or native timber.");
    JsonObject p = new JsonObject();
    p.addProperty("biome", biome);
    p.addProperty("wood", wood == null ? "" : wood);
    p.addProperty("stone", stone == null ? "minecraft:" + wood + "_planks" : stone);
    p.addProperty(
        "ground",
        ground == null ? (stone == null ? "minecraft:" + wood + "_planks" : stone) : ground);
    p.addProperty("leaves", leaf == null ? "" : leaf);
    p.addProperty("x", source.getX());
    p.addProperty("y", source.getY());
    p.addProperty("z", source.getZ());
    return p;
  }

  public static BlockState apply(String encoded, JsonObject palette) {
    BlockState original = NativeCatalog.state(encoded);
    if (palette == null) return original;
    String id = Registries.BLOCK.getId(original.getBlock()).toString(),
        target = id,
        wood = palette.get("wood").getAsString(),
        stone = palette.get("stone").getAsString();
    if (id.equals("minecraft:grass_block")) target = palette.get("ground").getAsString();
    else if (id.endsWith("_leaves"))
      target =
          palette.get("leaves").getAsString().isEmpty()
              ? "minecraft:air"
              : palette.get("leaves").getAsString();
    else if (id.startsWith("minecraft:oak_")
        || id.startsWith("minecraft:spruce_")
        || id.startsWith("minecraft:stripped_oak_")
        || id.startsWith("minecraft:stripped_spruce_")) {
      String suffix =
          id.replace("minecraft:", "")
              .replace("stripped_", "")
              .replace("oak_", "")
              .replace("spruce_", "");
      if (!Set.of("door", "sign", "wall_sign", "fence_gate").contains(suffix))
        target =
            wood.isEmpty()
                ? masonry(stone, suffix)
                : "minecraft:"
                    + (id.contains("stripped_") ? "stripped_" : "")
                    + wood
                    + "_"
                    + suffix;
    } else if (Set.of("minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:smooth_stone")
        .contains(id)) target = finish(stone, id);
    else if (id.startsWith("minecraft:stone_brick_"))
      target = masonry(stone, id.substring("minecraft:stone_brick_".length()));
    if (!Registries.BLOCK.containsId(Identifier.of(target))) target = stone;
    BlockState result = Registries.BLOCK.get(Identifier.of(target)).getDefaultState();
    for (var e : original.getEntries().entrySet()) {
      Property<?> property = result.getBlock().getStateManager().getProperty(e.getKey().getName());
      if (property != null) result = copy(result, property, e.getValue().toString());
    }
    return result;
  }

  private static String finish(String source, String original) {
    String candidate = source;
    if (source.equals("minecraft:cobblestone")) candidate = original;
    else if (source.endsWith("sandstone") && !original.equals("minecraft:cobblestone")) {
      String base = source.substring(10);
      candidate =
          "minecraft:" + (original.equals("minecraft:smooth_stone") ? "smooth_" : "cut_") + base;
    } else if (Set.of(
                "minecraft:granite",
                "minecraft:diorite",
                "minecraft:andesite",
                "minecraft:tuff",
                "minecraft:deepslate",
                "minecraft:blackstone")
            .contains(source)
        && !original.equals("minecraft:cobblestone"))
      candidate = "minecraft:polished_" + source.substring(10);
    return Registries.BLOCK.containsId(Identifier.of(candidate)) ? candidate : source;
  }

  private static String masonry(String source, String shape) {
    if (Set.of("log", "wood", "planks").contains(shape)) return source;
    String base = source.substring(source.indexOf(':') + 1),
        suffix = shape.equals("fence") ? "wall" : shape;
    String candidate = "minecraft:" + base + "_" + suffix;
    if (Registries.BLOCK.containsId(Identifier.of(candidate))) return candidate;
    if (base.equals("cobblestone") && Set.of("wall", "stairs", "slab").contains(suffix))
      return "minecraft:cobblestone_" + suffix;
    return source;
  }

  private static <T extends Comparable<T>> BlockState copy(
      BlockState state, Property<T> p, String value) {
    return p.parse(value).map(v -> state.with(p, v)).orElse(state);
  }

  private NativePalette() {}
}
