package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/**
 * Read-only particle view. Job/template identity is supplied by the durable construction survey.
 */
public final class SurveyPreview {
  record Point(double x, double y, double z) {}

  record Frame(
      int width,
      int depth,
      int height,
      BlockPos origin,
      int entryY,
      List<Point> points,
      int approaches) {}

  record View(JsonObject town, JsonObject job, JsonObject template, Frame frame, long until) {}

  private static final Map<ServerWorld, LinkedHashMap<String, View>> VIEWS = new WeakHashMap<>();

  static Frame frame(JsonObject template, BlockPos origin) {
    int width = template.get("width").getAsInt(),
        depth = template.get("depth").getAsInt(),
        height = template.get("height").getAsInt();
    if (width < 1 || depth < 1 || height < 1 || width > 512 || depth > 512 || height > 512)
      throw new IllegalArgumentException("Invalid saved survey dimensions");
    var points = new ArrayList<Point>();
    double x = origin.getX(),
        y = origin.getY(),
        z = origin.getZ(),
        X = x + width,
        Y = y + height,
        Z = z + depth;
    for (double h : new double[] {y, Y}) {
      line(points, new Point(x, h, z), new Point(X, h, z));
      line(points, new Point(X, h, z), new Point(X, h, Z));
      line(points, new Point(X, h, Z), new Point(x, h, Z));
      line(points, new Point(x, h, Z), new Point(x, h, z));
    }
    for (double a : new double[] {x, X})
      for (double b : new double[] {z, Z}) line(points, new Point(a, y, b), new Point(a, Y, b));
    JsonObject entry = template.getAsJsonObject("entry");
    JsonArray exits = template.has("exits") ? template.getAsJsonArray("exits") : new JsonArray();
    if (exits.isEmpty()) {
      exits = new JsonArray();
      var e = entry.deepCopy();
      e.addProperty("side", "front");
      exits.add(e);
    }
    for (JsonElement element : exits) {
      var e = element.getAsJsonObject();
      String side = e.get("side").getAsString();
      int dx = side.equals("west") ? -1 : side.equals("east") ? 1 : 0,
          dz = side.equals("front") ? -1 : side.equals("rear") ? 1 : 0;
      for (int n = 1; n <= 2; n++) {
        var a =
            new Point(
                x + e.get("x").getAsInt() + dx * n,
                y + e.get("y").getAsInt(),
                z + e.get("z").getAsInt() + dz * n);
        line(points, a, new Point(a.x, a.y + 2, a.z));
      }
    }
    return new Frame(
        width,
        depth,
        height,
        origin,
        origin.getY() + entry.get("y").getAsInt(),
        List.copyOf(points),
        exits.size());
  }

  private static void line(List<Point> points, Point a, Point b) {
    int steps =
        Math.min(
            8,
            Math.max(
                1,
                (int)
                    Math.ceil(
                        Math.sqrt(
                                Math.pow(b.x - a.x, 2)
                                    + Math.pow(b.y - a.y, 2)
                                    + Math.pow(b.z - a.z, 2))
                            / 4)));
    for (int i = 0; i <= steps; i++) {
      double t = (double) i / steps;
      points.add(new Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t));
    }
  }

  static JsonObject surveyedJob(JsonObject town) {
    if (town == null || !town.has("job")) return null;
    var job = town.getAsJsonObject("job");
    // Never treat generation, pricing, an incomplete survey or placement as an approved plot.
    if (!job.has("phase")
        || !job.get("phase").getAsString().equals("funding")
        || !job.has("template")
        || !job.has("x")
        || !job.has("y")
        || !job.has("z")) return null;
    return job;
  }

  static Frame fromJob(JsonObject job) {
    return frame(
        job.getAsJsonObject("template"),
        new BlockPos(job.get("x").getAsInt(), job.get("y").getAsInt(), job.get("z").getAsInt()));
  }

  public static String describe(JsonObject town) {
    var job = surveyedJob(town);
    if (job == null)
      return "Survey plot: wait for the loaded local survey to finish; no frame is shown while"
          + " generating, pricing or building.";
    var f = fromJob(job);
    return "Survey: "
        + f.width
        + " wide × "
        + f.depth
        + " deep × "
        + f.height
        + " high; origin "
        + f.origin.toShortString()
        + ". Entrance Y "
        + f.entryY
        + "; "
        + Math.max(0, f.entryY - f.origin.getY() - 1)
        + " blocks below entrance ground. "
        + f.approaches
        + " two-block walk-out approach(s), two blocks of headroom. Buried levels, moats and"
        + " bridges are included in the envelope.";
  }

  static View lease(JsonObject town, long now) {
    var job = surveyedJob(town);
    if (job == null) throw new IllegalArgumentException(describe(town));
    return new View(town, job, job.getAsJsonObject("template"), fromJob(job), now + 2400);
  }

  static boolean retained(
      View view, JsonObject actualTown, long now, boolean loaded, boolean nearby) {
    var job = surveyedJob(actualTown);
    return actualTown == view.town
        && now < view.until
        && loaded
        && nearby
        && job == view.job
        && job != null
        && job.getAsJsonObject("template") == view.template
        && fromJob(job).equals(view.frame);
  }

  public static void toggle(ServerPlayerEntity player, JsonObject town) {
    var world = player.getServerWorld();
    var views = VIEWS.computeIfAbsent(world, w -> new LinkedHashMap<>());
    String id = town.get("id").getAsString();
    if (views.remove(id) != null) {
      player.sendMessage(
          Text.literal("Survey frame hidden; construction and supplies are unchanged."), false);
      return;
    }
    var job = surveyedJob(town);
    if (job == null) throw new IllegalArgumentException(describe(town));
    views.put(id, lease(town, world.getTime()));
    player.sendMessage(
        Text.literal(
            describe(town)
                + " Clear obstructing blocks and approaches manually, preserving containers,"
                + " equipment and player buildings. Worker clearing orders are not available. The"
                + " particle frame is shared for two minutes, not a reservation; construction"
                + " checks terrain again. Use Survey plot again to hide it."),
        false);
  }

  public static void initialize() {
    ServerTickEvents.END_WORLD_TICK.register(SurveyPreview::tick);
  }

  static int active(ServerWorld world) {
    return VIEWS.getOrDefault(world, new LinkedHashMap<>()).size();
  }

  static void tick(ServerWorld world) {
    if (world.getTime() % 20 != 0) return;
    var views = VIEWS.get(world);
    if (views == null) return;
    int budget = 256;
    var entries = new ArrayList<>(views.entrySet());
    if (!entries.isEmpty())
      Collections.rotate(entries, -(int) (world.getTime() / 20 % entries.size()));
    for (var row : entries) {
      var view = row.getValue();
      var actualTown =
          SettlementState.get(world).towns.asList().stream()
              .filter(t -> t == view.town)
              .findFirst()
              .map(JsonElement::getAsJsonObject)
              .orElse(null);
      boolean nearby =
          world.getPlayers().stream()
              .anyMatch(p -> p.getBlockPos().isWithinDistance(view.frame.origin, 160));
      boolean loaded =
          view.frame.points.stream()
              .allMatch(p -> world.isChunkLoaded(BlockPos.ofFloored(p.x, p.y, p.z)));
      if (!retained(view, actualTown, world.getTime(), loaded, nearby)) {
        views.remove(row.getKey());
        continue;
      }
      for (var p : view.frame.points) {
        if (budget-- <= 0) break;
        world.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
      }
    }
  }
}
