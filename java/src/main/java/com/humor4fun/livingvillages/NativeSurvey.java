package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Same source-filtered 5×5×5 ecology samples as the shared biome adapter. */
final class NativeSurvey {
  static JsonObject observations(ServerWorld world, BlockPos origin, JsonObject template) {
    BlockPos source =
        origin.add(
            template.get("width").getAsInt() / 2,
            template.getAsJsonObject("entry").get("y").getAsInt(),
            template.get("depth").getAsInt() / 2);
    if (!world.isChunkLoaded(source)) throw new IllegalStateException("Source biome is unloaded");
    String biome = world.getBiome(source).getKey().orElseThrow().getValue().toString();
    JsonObject result = new JsonObject(), at = new JsonObject();
    at.addProperty("x", source.getX());
    at.addProperty("y", source.getY());
    at.addProperty("z", source.getZ());
    result.addProperty("biomeId", biome);
    result.add("at", at);
    JsonArray samples = new JsonArray();
    for (int dx : new int[] {-12, -6, 0, 6, 12})
      for (int dz : new int[] {-12, -6, 0, 6, 12})
        for (int dy : new int[] {-2, -1, 0, 3, 7}) {
          BlockPos p = source.add(dx, dy, dz);
          if (!world.isChunkLoaded(p)
              || !world
                  .getBiome(p)
                  .getKey()
                  .map(k -> k.getValue().toString())
                  .orElse("")
                  .equals(biome)) continue;
          var block = world.getBlockState(p);
          JsonObject sample = new JsonObject();
          sample.addProperty("typeId", Registries.BLOCK.getId(block.getBlock()).toString());
          sample.addProperty("surface", dy == -1);
          sample.addProperty("isSolid", block.isSolidBlock(world, p));
          sample.addProperty(
              "hasInventory", world.getBlockEntity(p) instanceof net.minecraft.inventory.Inventory);
          samples.add(sample);
        }
    result.add("samples", samples);
    return result;
  }

  private NativeSurvey() {}
}
