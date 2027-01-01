package com.humor4fun.livingvillages;

import static net.minecraft.server.command.CommandManager.*;

import com.google.gson.*;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.*;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;

/** Native settlement menus. Clickable resident actions carry saved UUIDs, never row numbers. */
public final class SettlementControls {
  static void link(ServerPlayerEntity p, String label, String command) {
    p.sendMessage(
        Text.literal("[" + label + "] ")
            .formatted(Formatting.AQUA)
            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))),
        false);
  }

  public static ActionResult interact(ServerPlayerEntity player, Entity entity, Hand hand) {
    if (hand != Hand.MAIN_HAND || !(entity instanceof VillagerEntity)) return ActionResult.PASS;
    boolean builder = entity.getCommandTags().contains("living_villages.builder");
    boolean mayor = entity instanceof WorkerEntity worker && worker.role().equals("mayor");
    JsonObject town = null;
    if (builder) {
      for (JsonElement e : SettlementState.get(player.getServerWorld()).towns) {
        var t = e.getAsJsonObject();
        if (t.get("builder").getAsString().equals(entity.getUuidAsString())) {
          town = t;
          break;
        }
      }
    } else if (mayor || player.isSneaking() && !(entity instanceof WorkerEntity))
      town = SettlementRuntime.nearest(player.getServerWorld(), entity.getBlockPos(), 96);
    if (town == null) return ActionResult.PASS;
    if (NativeFactions.hostile(town)) {
      SettlementRuntime.show(player, town);
      return ActionResult.SUCCESS;
    }
    // Surveying/funding is idle for the Builder, as in the shared pending-build path.
    boolean building =
        town.has("job")
            && Set.of("walking", "building", "finishing", "stocking")
                .contains(town.getAsJsonObject("job").get("phase").getAsString());
    if (builder && player.isSneaking() && !building) return ActionResult.PASS;
    if (builder) SettlementRuntime.show(player, town);
    else if (mayor && !player.isSneaking()) VillageWorkersUI.show(player, town);
    else show(player, town);
    return ActionResult.SUCCESS;
  }

  public static void show(ServerPlayerEntity p, JsonObject town) {
    if (NativeFactions.hostile(town)) {
      SettlementRuntime.show(p, town);
      return;
    }
    p.sendMessage(
        Text.literal(town.get("name").getAsString() + " · Settlement controls")
            .formatted(Formatting.GOLD),
        false);
    link(p, "Routes and founding teams", "/livingvillages routes");
    link(p, "Project and shared supplies", "/livingvillages");
    link(p, "Choose building / layout", "/livingvillages catalog");
    link(p, "Moat controls", "/livingvillages moat");
    link(p, "Homes and workplaces", "/livingvillages roster");
    link(p, "Population target", "/livingvillages population");
    link(p, "Assign professions / worker supplies", "/livingvillages workers");
    link(p, "Pause / resume settlement growth", "/livingvillages pause");
    link(p, "Pause / resume physical worker orders", "/livingvillages workpause");
    link(p, "Retry saved construction", "/livingvillages retry");
    link(p, "Resurvey before construction payment", "/livingvillages resurvey");
  }

  public static void retry(ServerWorld world, JsonObject town) {
    NativeFactions.requireFriendly(town);
    town.addProperty("blocked", false);
    if (town.has("job")) {
      var job = town.getAsJsonObject("job");
      job.remove("generationError");
      job.addProperty("since", world.getTime());
      job.addProperty(
          "status", "Retrying the saved project; delivered supplies and placed cells are kept");
    }
    SettlementState.get(world).checkpoint(world);
  }

  public static void resurvey(ServerWorld world, JsonObject town) {
    NativeFactions.requireFriendly(town);
    if (!town.has("job"))
      throw new IllegalArgumentException("Wait for the saved project survey first.");
    var job = town.getAsJsonObject("job");
    if (!Set.of("survey", "pricing", "funding", "walking").contains(job.get("phase").getAsString()))
      throw new IllegalArgumentException(
          "A paid or generating project must finish or retry its saved journal.");
    if(ClearingOrders.blocks(town)||ClearingOrders.hasNativeObligations(world,town))
      throw new IllegalArgumentException("Cancel clearing and settle its accepted native harvest/tool before explicitly resurveying the unpaid project.");
    if (job.has("request")) NativeBlueprints.cancel(job.get("request").getAsString());
    for (String key :
        List.of(
            "x",
            "y",
            "z",
            "palette",
            "needs",
            "generationInput",
            "request",
            "generationError",
            "verificationCursor")) job.remove(key);
    job.remove("clearingRequired"); // Explicit unpaid resurvey replaces the old obstruction preimage.
    job.addProperty("phase", "survey");
    job.addProperty("candidate", 0);
    job.addProperty("cursor", 0);
    job.add("before", new JsonArray());
    job.add("beforePalette", new JsonArray());
    job.addProperty(
        "status", "Resurveying the same saved layout seed; shared supplies remain available");
    SettlementState.get(world).checkpoint(world);
  }

  public static void roster(ServerPlayerEntity p, JsonObject town) {
    p.sendMessage(
        Text.literal(town.get("name").getAsString() + " · Homes and workplaces")
            .formatted(Formatting.GOLD),
        false);
    for (JsonElement e : town.getAsJsonArray("residents")) {
      var r = e.getAsJsonObject();
      String uuid = r.get("uuid").getAsString();
      Entity entity = p.getServerWorld().getEntity(UUID.fromString(uuid));
      String home =
          r.has("bed") ? BlockPos.fromLong(r.get("bed").getAsLong()).toShortString() : "unrecorded";
      String role = r.has("role") ? r.get("role").getAsString() : "citizen";
      p.sendMessage(
          Text.literal(
              (entity == null ? "Unloaded resident" : entity.getName().getString())
                  + " · "
                  + role
                  + " · home "
                  + home
                  + " · "
                  + (r.has("slot") ? "workplace " + r.get("slot").getAsString() : "no workplace")
                  + (r.has("manual") && r.get("manual").getAsBoolean()
                      ? " · manual role"
                      : " · automatic role")),
          false);
      link(p, "Assign role", residentCommand(uuid, "roles 1"));
      link(p, "Use automatic workplace", residentCommand(uuid, "automatic"));
    }
    p.sendMessage(
        Text.literal(
            "Homes and job reservations remain saved while residents are unloaded. Repair the"
                + " complete bed and assigned station to admit or employ residents."),
        false);
  }

  static String residentCommand(String uuid, String action) {
    return "/livingvillages resident " + uuid + " " + action;
  }

  static int residentIndex(JsonObject town, String uuid) {
    UUID.fromString(uuid);
    var residents = town.getAsJsonArray("residents");
    for (int i = 0; i < residents.size(); i++)
      if (residents.get(i).getAsJsonObject().get("uuid").getAsString().equals(uuid)) return i + 1;
    throw new IllegalArgumentException(
        "That saved resident is no longer part of this settlement. Open the roster again.");
  }

  private static int run(
      ServerCommandSource source,
      java.util.function.BiConsumer<ServerPlayerEntity, JsonObject> action)
      throws com.mojang.brigadier.exceptions.CommandSyntaxException {
    var p = source.getPlayerOrThrow();
    try {
      var town = SettlementRuntime.nearest(p.getServerWorld(), p.getBlockPos(), 128);
      if (town == null) throw new IllegalArgumentException("Return to your settlement first.");
      NativeFactions.requireFriendly(town);
      action.accept(p, town);
      return 1;
    } catch (IllegalArgumentException ex) {
      source.sendError(Text.literal(ex.getMessage()));
      return 0;
    }
  }

  public static RequiredArgumentBuilder<ServerCommandSource, String> residentCommands() {
    var resident = argument("resident", StringArgumentType.word());
    resident.then(
        literal("roles")
            .then(
                argument("page", IntegerArgumentType.integer(1, 20))
                    .executes(
                        c ->
                            run(
                                c.getSource(),
                                (p, t) ->
                                    VillageWorkersUI.roles(
                                        p,
                                        t,
                                        residentIndex(
                                            t, StringArgumentType.getString(c, "resident")),
                                        IntegerArgumentType.getInteger(c, "page"))))));
    resident.then(
        literal("assign")
            .then(
                argument("role", StringArgumentType.word())
                    .executes(
                        c ->
                            run(
                                c.getSource(),
                                (p, t) ->
                                    VillageWorkersUI.assign(
                                        p,
                                        t,
                                        residentIndex(
                                            t, StringArgumentType.getString(c, "resident")),
                                        StringArgumentType.getString(c, "role"))))));
    resident.then(
        literal("pack")
            .executes(
                c ->
                    run(
                        c.getSource(),
                        (p, t) ->
                            VillageWorkersUI.pack(
                                p,
                                VillageWorkersUI.worker(
                                    p,
                                    t,
                                    residentIndex(
                                        t, StringArgumentType.getString(c, "resident")))))));
    resident.then(
        literal("automatic")
            .executes(
                c ->
                    run(
                        c.getSource(),
                        (p, t) -> {
                          int i = residentIndex(t, StringArgumentType.getString(c, "resident"));
                          // Validate loaded identity before releasing a reservation.
                          // Role/pack/trades stay intact.
                          VillageWorkersUI.worker(p, t, i);
                          var record = t.getAsJsonArray("residents").get(i - 1).getAsJsonObject();
                          record.remove("manual");
                          record.remove("slot");
                          SettlementRuntime.employ(p.getServerWorld(), t);
                          SettlementState.get(p.getServerWorld()).checkpoint(p.getServerWorld());
                          roster(p, t);
                        })));
    return resident;
  }

  private SettlementControls() {}
}
