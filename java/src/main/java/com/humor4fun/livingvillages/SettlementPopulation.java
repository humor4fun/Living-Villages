package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.block.BedBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.*;

/** Admission depends only on this town; scheduler limits never cull residents. */
public final class SettlementPopulation {
  public static final int MAX = 128;
  public static final List<Integer> TARGETS = List.of(16, 32, 48, 64, 128);

  public static int target(JsonObject town) {
    if (!town.has("populationLimit")) return MAX;
    var value = town.get("populationLimit");
    if (!value.isJsonPrimitive()
        || !value.getAsJsonPrimitive().isNumber()
        || !TARGETS.contains(value.getAsInt())
        || value.getAsDouble() != value.getAsInt())
      throw new IllegalArgumentException("Population target must be 16, 32, 48, 64 or 128");
    return value.getAsInt();
  }

  public static void validate(JsonObject town) {
    NativeFactions.validate(town);
    target(town);
    if (!town.has("residents") || !town.get("residents").isJsonArray())
      throw new IllegalArgumentException(
          "Missing or invalid settlement roster; saved data preserved");
    var residents = town.getAsJsonArray("residents");
    if (residents.size() > MAX)
      throw new IllegalArgumentException(
          "Settlement roster exceeds 128 residents; saved data preserved");
    Set<String> ids = new HashSet<>();
    Set<Long> homes = new HashSet<>();
    for (var entry : residents) {
      var record = entry.getAsJsonObject();
      String id = record.get("uuid").getAsString();
      UUID.fromString(id);
      if (!ids.add(id))
        throw new IllegalArgumentException("Duplicate resident; saved data preserved");
      if (record.has("migration")) {
        var migration = record.getAsJsonObject("migration");
        UUID.fromString(migration.get("from").getAsString());
        UUID.fromString(migration.get("team").getAsString());
        if (!town.has("foundingToken")
            || !migration.get("team").equals(town.get("foundingToken"))
            || migration.get("from").equals(town.get("id")))
          throw new IllegalArgumentException("Invalid migrated membership provenance");
        if (migration.has("previousBed")) migration.get("previousBed").getAsLong();
      }
      if (!record.has("bed") && !record.has("migration"))
        throw new IllegalArgumentException(
            "Unhoused resident requires founding migration provenance");
      if (record.has("bed") && !homes.add(record.get("bed").getAsLong()))
        throw new IllegalArgumentException(
            "Duplicate resident or reserved home; saved data preserved");
    }
    if (town.has("lastResidentArrival") && town.get("lastResidentArrival").getAsLong() < 0)
      throw new IllegalArgumentException("Invalid resident arrival time");
  }

  public static void setTarget(ServerWorld world, JsonObject town, int target) {
    NativeFactions.requireFriendly(town);
    if (!TARGETS.contains(target))
      throw new IllegalArgumentException("Population target must be 16, 32, 48, 64 or 128");
    town.addProperty("populationLimit", target);
    SettlementState.get(world).checkpoint(world);
  }

  public static String describe(JsonObject town) {
    return town.getAsJsonArray("residents").size()
        + "/"
        + target(town)
        + " managed residents · capacity 128 per settlement. Intact spare beds recruit gradually"
        + " (about 20 seconds while nearby, longer in busy worlds). Lower targets never remove"
        + " people. Unloaded residents keep their homes; only confirmed deaths free reservations."
        + " Worker updates rotate in bounded batches. Targets: 16, 32, 48, 64, 128.";
  }

  private static boolean intactBed(ServerWorld w, BlockPos at) {
    var foot = w.getBlockState(at);
    if (!(foot.getBlock() instanceof BedBlock) || foot.get(BedBlock.PART) != BedPart.FOOT)
      return false;
    var headAt = at.offset(foot.get(BedBlock.FACING));
    if (!w.isChunkLoaded(headAt)) return false;
    var head = w.getBlockState(headAt);
    return head.getBlock() == foot.getBlock()
        && head.get(BedBlock.PART) == BedPart.HEAD
        && head.get(BedBlock.FACING) == foot.get(BedBlock.FACING);
  }

  // Completed snapshots take precedence; old file keys resolve through recovery history.
  static JsonArray beds(JsonObject building) {
    return building.has("beds")
        ? building.getAsJsonArray("beds")
        : NativeCatalog.template(NativeCatalog.byFile(building.get("file").getAsString()))
            .getAsJsonArray("beds");
  }

  public static void recruit(ServerWorld w, JsonObject t) {
    recruit(w, t, w.getTime());
  }

  static void recruit(ServerWorld w, JsonObject t, long now) {
    if (NativeFactions.defeated(t)) return;
    boolean unhoused =
        t.getAsJsonArray("residents").asList().stream()
            .anyMatch(e -> !e.getAsJsonObject().has("bed"));
    if (!unhoused
        && (t.getAsJsonArray("residents").size() >= target(t)
            || t.has("lastResidentArrival")
                && now - t.get("lastResidentArrival").getAsLong() < 400)) return;
    Set<Long> occupied = new HashSet<>();
    for (JsonElement e : t.getAsJsonArray("residents"))
      if (e.getAsJsonObject().has("bed")) occupied.add(e.getAsJsonObject().get("bed").getAsLong());
    for (JsonElement e : t.getAsJsonArray("completed")) {
      JsonObject b = e.getAsJsonObject();
      JsonArray beds = beds(b);
      for (JsonElement be : beds) {
        JsonObject bed = be.getAsJsonObject();
        BlockPos at =
            new BlockPos(
                b.get("x").getAsInt() + bed.get("x").getAsInt(),
                b.get("y").getAsInt() + bed.get("y").getAsInt(),
                b.get("z").getAsInt() + bed.get("z").getAsInt());
        if (occupied.contains(at.asLong()) || !w.isChunkLoaded(at) || !intactBed(w, at)) continue;
        if (unhoused) {
          for (var residentEntry : t.getAsJsonArray("residents")) {
            var record = residentEntry.getAsJsonObject();
            if (record.has("bed")) continue;
            var entity = w.getEntity(UUID.fromString(record.get("uuid").getAsString()));
            if (!(entity instanceof WorkerEntity resident) || !resident.isAlive()) continue;
            resident.membership(t);
            record.addProperty("bed", at.asLong());
            resident
                .getBrain()
                .remember(MemoryModuleType.HOME, GlobalPos.create(w.getRegistryKey(), at));
            SettlementState.get(w).checkpoint(w);
            return;
          }
          return; // Unloaded migrants keep priority; never invent replacements for them.
        }
        if (NativeFactions.hostile(t)) {
          var record = new JsonObject(); record.addProperty("bed", at.asLong());
          try { NativeHostileSites.spawn(w, t, record, now); }
          catch (java.io.IOException ex) { NativeHostileSites.status(t, ex); }
          return;
        }
        WorkerEntity v =
            (NativeFactions.hostile(t) ? VillageEntities.PILLAGER_RESIDENT : VillageEntities.WORKER)
                .create(w);
        if (v == null) return;
        BlockPos entry =
            new BlockPos(t.get("x").getAsInt(), t.get("y").getAsInt(), t.get("z").getAsInt());
        v.refreshPositionAndAngles(entry.getX() + .5, entry.getY(), entry.getZ() + .5, 0, 0);
        v.setPersistent();
        v.membership(t);
        v.addCommandTag("living_villages.resident");
        v.setCustomName(Text.literal("Resident " + (occupied.size() + 1)));
        if (!w.spawnEntity(v)) return;
        v.getBrain().remember(MemoryModuleType.HOME, GlobalPos.create(w.getRegistryKey(), at));
        JsonObject record = new JsonObject();
        record.addProperty("uuid", v.getUuidAsString());
        record.addProperty("bed", at.asLong());
        t.getAsJsonArray("residents").add(record);
        t.addProperty("lastResidentArrival", now);
        SettlementState.get(w).checkpoint(w);
        return;
      }
    }
  }
}
