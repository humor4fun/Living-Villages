package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Native observations for the shared siteBlockAllowed / exit survey rules. */
final class NativePlots {
  private static final Set<String> GROUND =
      Set.of(
          "living_villages:light_paver",
          "minecraft:grass_block",
          "minecraft:dirt",
          "minecraft:coarse_dirt",
          "minecraft:podzol",
          "minecraft:sand",
          "minecraft:red_sand",
          "minecraft:stone",
          "minecraft:mud",
          "minecraft:snow_block",
          "minecraft:moss_block",
          "minecraft:mycelium",
          "minecraft:terracotta");
  private static final Set<String> EXTRA =
      Set.of(
          "minecraft:granite",
          "minecraft:diorite",
          "minecraft:andesite",
          "minecraft:deepslate",
          "minecraft:tuff",
          "minecraft:calcite",
          "minecraft:sandstone",
          "minecraft:red_sandstone",
          "minecraft:rooted_dirt");
  private static final Set<String> FREE =
      Set.of(
          "minecraft:air",
          "minecraft:short_grass",
          "minecraft:tall_grass",
          "minecraft:fern",
          "minecraft:large_fern",
          "minecraft:dandelion",
          "minecraft:poppy",
          "minecraft:snow");

  static boolean allowed(BlockState state, JsonObject template, int y, int z) {
    String id = Registries.BLOCK.getId(state.getBlock()).toString();
    boolean natural = GROUND.contains(id) || EXTRA.contains(id);
    if (y == 0) return natural;
    String terrain = template.get("terrain").getAsString();
    return FREE.contains(id)
        || natural
            && (terrain.equals("basement") || terrain.equals("hillside"))
            && (y < template.getAsJsonObject("entry").get("y").getAsInt()
                || terrain.equals("hillside") && z >= 2);
  }

  static boolean heightAllowed(BlockPos origin, JsonObject template, int bottom, int top) {
    return origin.getY() >= bottom
        && (long) origin.getY() + template.get("height").getAsInt() <= top;
  }

  static boolean collidesWithCompleted(JsonArray towns, BlockPos origin, JsonObject template) {
    if (PublicSpaces.fixtureOverlap(towns,origin,template)) return true;
    for (JsonElement t : towns)
      for (JsonElement b : t.getAsJsonObject().getAsJsonArray("completed"))
        if (overlaps(origin, template, b.getAsJsonObject())) return true;
    return false;
  }

  static boolean overlaps(BlockPos origin, JsonObject template, JsonObject building) {
    return origin.getX() < building.get("x").getAsInt() + building.get("w").getAsInt() + 3
        && origin.getX() + template.get("width").getAsInt() + 3 > building.get("x").getAsInt()
        && origin.getZ() < building.get("z").getAsInt() + building.get("d").getAsInt() + 3
        && origin.getZ() + template.get("depth").getAsInt() + 3 > building.get("z").getAsInt();
  }

  static boolean exits(ServerWorld world, BlockPos origin, JsonObject template) {
    if (!template.has("exits")) return true;
    for (JsonElement e : template.getAsJsonArray("exits")) {
      JsonObject exit = e.getAsJsonObject();
      String side = exit.get("side").getAsString();
      int dx = side.equals("west") ? -1 : side.equals("east") ? 1 : 0,
          dz = side.equals("front") ? -1 : side.equals("rear") ? 1 : 0;
      for (int n = 1; n <= 2; n++) {
        BlockPos at =
            origin.add(
                exit.get("x").getAsInt() + dx * n,
                exit.get("y").getAsInt(),
                exit.get("z").getAsInt() + dz * n);
        if (!world.isChunkLoaded(at)
            || !free(world.getBlockState(at))
            || !free(world.getBlockState(at.up()))) return false;
        if (!support(world, at.down())
            && (!free(world.getBlockState(at.down())) || !support(world, at.down(2)))) return false;
      }
    }
    return true;
  }

  private static boolean free(BlockState state) {
    return FREE.contains(Registries.BLOCK.getId(state.getBlock()).toString());
  }

  private static boolean support(ServerWorld world, BlockPos at) {
    return world.isChunkLoaded(at)
        && world.getBlockEntity(at) == null
        && world.getBlockState(at).getFluidState().isEmpty()
        && (GROUND.contains(Registries.BLOCK.getId(world.getBlockState(at).getBlock()).toString())
            || world.getBlockState(at).isSolidBlock(world, at));
  }

  private NativePlots() {}
}
