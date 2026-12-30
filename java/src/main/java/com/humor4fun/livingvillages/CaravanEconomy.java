package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** Versioned existing company production, distinct from store-funded legacy manifests. */
final class CaravanEconomy {
  static long seed(String text) {
    int h = (int) 2166136261L;
    for (int i = 0; i < text.length(); i++) h = (h ^ text.charAt(i)) * 16777619;
    return Integer.toUnsignedLong(h);
  }

  static int bags(long seed) { return 1 + (int) (seed % 5); }

  static JsonObject slot(long seed, JsonArray pool, int bag, int slot) {
    long n = seed(seed + ":" + bag + ":" + slot);
    var out = new JsonObject();
    out.addProperty("type", pool.get((int) (n % pool.size())).getAsString());
    out.addProperty("amount", 1 + (n >>> 8) % 8);
    return out;
  }

  static JsonArray pool(JsonObject palette) {
    var ids = new LinkedHashSet<String>();
    ids.add(palette.has("local") ? palette.getAsJsonObject("local").get("timber").getAsString()
        : "minecraft:" + palette.get("wood").getAsString() + "_log");
    ids.add(palette.get("base").getAsString());
    ids.addAll(List.of("minecraft:cobblestone", "minecraft:coal", "minecraft:wheat",
        "minecraft:bread", "minecraft:carrot", "minecraft:potato", "minecraft:white_wool",
        "minecraft:iron_ingot", "minecraft:leather", "minecraft:paper"));
    var result = new JsonArray(); ids.forEach(result::add); return result;
  }

  static void validateIssuance(NbtCompound m, UUID id) throws IOException {
    if (!m.contains("issuance")) return; // Original store-funded format remains untouched.
    if (!m.contains("issuance", 10)) throw new IOException("Unsupported production declaration");
    var issue = m.getCompound("issuance");
    if (issue.getInt("version") != 1 || !issue.containsUuid("id") || !issue.getUuid("id").equals(id)
        || issue.getLong("seed") != seed(id.toString())
        || m.getInt("chests") != bags(issue.getLong("seed"))
        || !Set.of("merchant", "support").contains(issue.getString("funding")))
      throw new IOException("Invalid immutable production identity/recipe version");
    var palette = JsonParser.parseString(issue.getString("palette")).getAsJsonObject();
    if (!pool(palette).equals(JsonParser.parseString(issue.getString("pool"))))
      throw new IOException("Saved production pool differs from its palette");
    if (issue.getString("funding").equals("support")) {
      var reservation = issue.getCompound("reservationProof");
      if (!reservation.containsUuid("id") || !reservation.getUuid("id").equals(id)
          || reservation.getInt("issuanceVersion") != 1
          || reservation.getInt("amount") != issue.getInt("allowance")
          || issue.getInt("allowance") < CaravanProduction.MIN_SHIPMENT
          || issue.getInt("allowance") > CaravanProduction.MAX_SHIPMENT
          || !reservation.getString("sha256").matches("[0-9a-f]{64}"))
        throw new IOException("Original production-bank reservation proof missing");
    } else if (issue.getInt("allowance") != 0)
      throw new IOException("Ordinary merchant cargo cannot claim support production");
  }

  static JsonObject palette(ServerWorld w, JsonObject town) throws IOException {
    // Preserve an actual saved Bedrock-compatible material snapshot when present.
    if (town.has("palette") && town.getAsJsonObject("palette").has("base"))
      return town.getAsJsonObject("palette").deepCopy();
    var at = SettlementRuntime.pos(town);
    if (!w.isChunkLoaded(at)) throw new IOException("Load source biome before declaring production");
    String biome = w.getBiome(at).getKey().map(k -> k.getValue().toString()).orElse("");
    if (biome.isEmpty()) throw new IOException("Source biome unavailable; production waits");
    var palettes = NativeCatalog.index().getAsJsonObject("caravans").getAsJsonObject("palettes");
    var tokens = new HashSet<>(Arrays.asList(biome.split("[^a-z0-9]+")));
    String[][] rules = {{"mangrove"}, {"cherry"}, {"pale"}, {"badlands", "mesa"},
      {"desert"}, {"snow", "snowy", "frozen", "ice", "cold"},
      {"taiga", "conifer", "coniferous"}, {"savanna"}, {"jungle", "rainforest", "tropical"},
      {"birch"}, {"dark", "roofed"}, {"swamp", "wetland", "marsh"}, {"volcanic", "basalt", "ash"}};
    String[] names = {"mangrove", "cherry", "pale", "badlands", "desert", "snowy", "taiga",
      "savanna", "jungle", "birch", "dark_forest", "swamp", "volcanic"};
    String name = "plains";
    for (int i = 0; i < rules.length; i++)
      if (Arrays.stream(rules[i]).anyMatch(tokens::contains)) { name = names[i]; break; }
    var result = palettes.getAsJsonObject(name).deepCopy();
    JsonObject source = null;
    if (town.has("completed")) for (var row : town.getAsJsonArray("completed")) {
      var building = row.getAsJsonObject();
      if (building.has("palette")) {
        var saved = building.getAsJsonObject("palette");
        if (saved.has("base")) return saved.deepCopy();
        if (saved.has("biome") && saved.get("biome").getAsString().equals(biome)) source = saved;
      }
    }
    if (source == null) {
      var footprint = JsonParser.parseString("{\"width\":1,\"depth\":1,\"entry\":{\"y\":0}}").getAsJsonObject();
      // Reuse native source-biome observation, including supported custom wood/stone. Unknown
      // material availability gives the existing actionable source-survey error, never fake goods.
      source = NativePalette.sample(w, at, footprint);
    }
    String wood = source.get("wood").getAsString(), stone = source.get("stone").getAsString();
    if (!wood.isEmpty()) result.addProperty("wood", wood);
    result.addProperty("base", stone);
    var local = new JsonObject(); local.addProperty("version", 1);
    local.addProperty("timber", wood.isEmpty() ? stone : "minecraft:" + wood + "_log");
    local.addProperty("ground", source.get("ground").getAsString());
    result.add("local", local);
    result.add("nativeSource", source.deepCopy());
    return result;
  }

  static String resource(JsonObject palette, String type) {
    var rules = NativeCatalog.index().getAsJsonObject("caravans");
    if (rules.getAsJsonArray("logs").contains(new JsonPrimitive(type))
        || palette.has("local") && type.equals(palette.getAsJsonObject("local").get("timber").getAsString()))
      return "minecraft:oak_log"; // Native builder's existing logs credit key.
    if (rules.getAsJsonArray("masonry").contains(new JsonPrimitive(type))
        || palette.has("costs") && palette.getAsJsonObject("costs").has(type)
        && palette.getAsJsonObject("costs").getAsJsonObject(type).has("minecraft:cobblestone")
        && palette.getAsJsonObject("costs").getAsJsonObject(type).get("minecraft:cobblestone").getAsDouble() > 0)
      return "minecraft:cobblestone";
    if (rules.getAsJsonArray("wool").contains(new JsonPrimitive(type))) return "minecraft:white_wool";
    return type;
  }

  static Path stateFile(ServerWorld w) {
    return net.minecraft.world.dimension.DimensionType.getSaveDirectory(
        w.getRegistryKey(), w.getServer().getSavePath(WorldSavePath.ROOT))
        .resolve("data/living_villages.dat");
  }

  static NbtCompound creditImage(ServerWorld w, String townId, JsonObject credit,
      JsonObject receipts) throws IOException {
    var state = SettlementState.get(w);
    var data = state.writeNbt(new NbtCompound(), w.getRegistryManager());
    return SettlementState.writeImageChecked(stateFile(w), creditData(data, townId, credit, receipts));
  }

  /** Preserve save-only null semantics and unrelated state in the detached credit candidate. */
  static NbtCompound creditData(NbtCompound original, String townId, JsonObject credit,
      JsonObject receipts) throws IOException {
    var data = original.copy();
    var root = JsonParser.parseString(new String(data.getByteArray("townsData"),
        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    var town = WorkerRoutes.find(root.getAsJsonArray("towns"), townId);
    if (town == null) throw new IOException("Detached builder recipient missing");
    town.add("credit", credit.deepCopy()); town.add("caravanConsumed", receipts.deepCopy());
    data.putByteArray("townsData", SettlementJson.encode(root));
    return data;
  }

  static NbtCompound persistCredit(ServerWorld w) throws IOException {
    var state = SettlementState.get(w);
    state.markDirty();
    state.saveChecked(stateFile(w).toFile(), w.getRegistryManager());
    return NbtIo.readCompressed(stateFile(w), NbtSizeTracker.ofUnlimitedBytes());
  }

  private CaravanEconomy() {}
}
