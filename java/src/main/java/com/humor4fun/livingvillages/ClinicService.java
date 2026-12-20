package com.humor4fun.livingvillages;

import com.google.gson.*;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Requested first aid at an attended, intact clinic; no inventory changes. */
public final class ClinicService {
  public static final float HEALING = 8;
  public static final long COOLDOWN = 600;

  public static void treat(ServerPlayerEntity player, WorkerEntity healer) {
    if (!player.isAlive()
        || !healer.isAlive()
        || !healer.role().equals("healer")
        || healer.getWorld() != player.getWorld())
      throw new IllegalArgumentException(
          "A living patient and friendly resident Healer are needed.");
    ServerWorld world = player.getServerWorld();
    var state = SettlementState.get(world);
    JsonObject town = null;
    for (JsonElement e : state.towns)
      if (e.getAsJsonObject().getAsJsonArray("residents").asList().stream()
          .anyMatch(
              r ->
                  r.getAsJsonObject().get("uuid").getAsString().equals(healer.getUuidAsString()))) {
        town = e.getAsJsonObject();
        break;
      }
    if (town == null) throw new IllegalArgumentException("A resident Healer is needed.");
    boolean attended = false;
    for (JsonElement e : town.getAsJsonArray("completed")) {
      var building = e.getAsJsonObject();
      if (!building.get("file").getAsString().startsWith("doctor--")) continue;
      JsonArray slots =
          building.has("workplaces")
              ? building.getAsJsonArray("workplaces")
              : NativeCatalog.template(
                      NativeCatalog.layouts().stream()
                          .filter(
                              l ->
                                  l.get("file")
                                      .getAsString()
                                      .equals(building.get("file").getAsString()))
                          .findFirst()
                          .orElseThrow())
                  .getAsJsonArray("workplaces");
      for (JsonElement s : slots) {
        var slot = s.getAsJsonObject();
        if (!slot.get("role").getAsString().equals("healer")) continue;
        var local = slot.getAsJsonObject("station");
        var at =
            new BlockPos(
                building.get("x").getAsInt() + local.get("x").getAsInt(),
                building.get("y").getAsInt() + local.get("y").getAsInt(),
                building.get("z").getAsInt() + local.get("z").getAsInt());
        if (world.isChunkLoaded(at)
            && player.getBlockPos().isWithinDistance(at, 8)
            && healer.getBlockPos().isWithinDistance(at, 8)
            && Registries.BLOCK
                .getId(world.getBlockState(at).getBlock())
                .equals(Identifier.of(slot.get("stationType").getAsString()))) attended = true;
      }
    }
    if (!attended || player.squaredDistanceTo(healer) > 64)
      throw new IllegalArgumentException("Visit the Healer at an intact clinic treatment station.");
    if (player.getHealth() >= player.getMaxHealth())
      throw new IllegalArgumentException("You are already at full health.");
    String id = player.getUuidAsString();
    long now = world.getTime(),
        until = state.clinicCooldowns.has(id) ? state.clinicCooldowns.get(id).getAsLong() : 0;
    if (until > now)
      throw new IllegalArgumentException(
          "Rest for " + ((until - now + 19) / 20) + " more seconds before treatment.");
    float before = player.getHealth();
    player.setHealth(Math.min(player.getMaxHealth(), before + HEALING));
    state.clinicCooldowns.entrySet().removeIf(e -> e.getValue().getAsLong() <= now);
    state.clinicCooldowns.addProperty(id, now + COOLDOWN);
    state.checkpoint(world);
    player.sendMessage(
        Text.literal(
            "Clinic treatment restored "
                + ((player.getHealth() - before) / 2)
                + " hearts. Rest 30 seconds before another visit."),
        false);
  }

  static void attend(ServerWorld world, JsonObject town, WorkerEntity healer) {
    attend(world,town,healer,"doctor","healer");
  }

  static void attendBathhouse(ServerWorld world, JsonObject town, WorkerEntity attendant) {
    attend(world,town,attendant,"bathhouse","bath_attendant");
  }

  private static void attend(ServerWorld world, JsonObject town, WorkerEntity healer, String buildingType, String role) {
    for (JsonElement e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      if (!b.get("file").getAsString().startsWith(buildingType+"--")) continue;
      JsonArray slots =
          b.has("workplaces")
              ? b.getAsJsonArray("workplaces")
              : NativeCatalog.template(
                      NativeCatalog.layouts().stream()
                          .filter(
                              l -> l.get("file").getAsString().equals(b.get("file").getAsString()))
                          .findFirst()
                          .orElseThrow())
                  .getAsJsonArray("workplaces");
      for (JsonElement value : slots) {
        var slot = value.getAsJsonObject();
        if (!slot.get("role").getAsString().equals(role)) continue;
        var local = slot.getAsJsonObject("station");
        var at =
            new BlockPos(
                b.get("x").getAsInt() + local.get("x").getAsInt(),
                b.get("y").getAsInt() + local.get("y").getAsInt(),
                b.get("z").getAsInt() + local.get("z").getAsInt());
        if (!world.isChunkLoaded(at)
            || !Registries.BLOCK
                .getId(world.getBlockState(at).getBlock())
                .equals(Identifier.of(slot.get("stationType").getAsString()))) continue;
        healer.work.putLong("station", at.asLong());
        healer.work.putString("stationType", slot.get("stationType").getAsString());
        if (WorkerEngine.go(healer, at))
          WorkerEngine.status(
              healer, role.equals("healer") ? "Attending the clinic; sneak with an empty hand for treatment" : "Attending baths; sneak with water bucket and carry white wool towel");
        return;
      }
    }
    WorkerEngine.status(healer, role.equals("healer") ? "Waiting for an intact clinic treatment station" : "Waiting for an intact bathhouse changing fixture");
  }

  private ClinicService() {}
}
