package com.humor4fun.livingvillages;

import static net.minecraft.server.command.CommandManager.*;

import com.google.gson.*;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.*;
import net.minecraft.util.Formatting;

public final class VillageCommands {
  private static int run(
      ServerCommandSource source, java.util.function.Consumer<ServerPlayerEntity> work)
      throws com.mojang.brigadier.exceptions.CommandSyntaxException {
    ServerPlayerEntity p = source.getPlayerOrThrow();
    try {
      work.accept(p);
      return 1;
    } catch (IllegalArgumentException e) {
      source.sendError(Text.literal(e.getMessage()));
      return 0;
    }
  }

  private static JsonObject town(ServerPlayerEntity p) {
    JsonObject t = SettlementRuntime.nearest(p.getServerWorld(), p.getBlockPos(), 128);
    if (t == null)
      throw new IllegalArgumentException("Find a village, then use /livingvillages discover.");
    NativeFactions.requireFriendly(t);
    return t;
  }

  private static int number(CommandContext<ServerCommandSource> c) {
    return IntegerArgumentType.getInteger(c, "worker");
  }

  public static void initialize() {
    CommandRegistrationCallback.EVENT.register(
        (dispatcher, access, environment) -> {
          var root =
              literal("livingvillages")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p ->
                                  SettlementRuntime.show(
                                      p,
                                      SettlementRuntime.nearest(
                                          p.getServerWorld(), p.getBlockPos(), 128))));
          PublicSpaceCommands.attach(root);
          root.then(literal("claimvictory").then(argument("settlement", StringArgumentType.word())
              .executes(c -> run(c.getSource(), p -> NativeHostileSites.claim(p, StringArgumentType.getString(c, "settlement"))))));
          root.then(
              literal("caravans")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p ->
                                  Caravans.descriptions(p.getServerWorld())
                                      .forEach(line -> p.sendMessage(Text.literal(line), false)))));
          root.then(
              literal("charter")
                  .then(
                      argument("roads", StringArgumentType.greedyString())
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        try {
                                          String id =
                                              Caravans.dispatch(
                                                  p.getServerWorld(),
                                                  town(p).get("id").getAsString(),
                                                  Arrays.asList(
                                                      StringArgumentType.getString(c, "roads")
                                                          .trim()
                                                          .split(" +")));
                                          p.sendMessage(
                                              Text.literal(
                                                  Caravans.describe(p.getServerWorld(), id)),
                                              false);
                                        } catch (java.io.IOException ex) {
                                          throw new IllegalArgumentException(ex.getMessage(), ex);
                                        }
                                      }))));
          root.then(
              literal("caravancollector")
                  .then(
                      argument("convoy", StringArgumentType.word())
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        var hit = p.raycast(6, 0, false);
                                        if (!(hit
                                            instanceof net.minecraft.util.hit.BlockHitResult block))
                                          throw new IllegalArgumentException(
                                              "Look at a roadside chest/barrel within six blocks");
                                        try {
                                          Caravans.collector(
                                              p.getServerWorld(),
                                              StringArgumentType.getString(c, "convoy"),
                                              block.getBlockPos());
                                        } catch (java.io.IOException ex) {
                                          throw new IllegalArgumentException(ex.getMessage(), ex);
                                        }
                                      }))));
          root.then(
              literal("caravanarchive")
                  .then(
                      argument("convoy", StringArgumentType.word())
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        try {
                                          Caravans.archive(
                                              p.getServerWorld(),
                                              StringArgumentType.getString(c, "convoy"));
                                        } catch (java.io.IOException ex) {
                                          throw new IllegalArgumentException(ex.getMessage(), ex);
                                        }
                                      }))));
          root.then(
              literal("caravancancel")
                  .then(
                      argument("convoy", StringArgumentType.word())
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        try {
                                          Caravans.cancel(
                                              p.getServerWorld(),
                                              StringArgumentType.getString(c, "convoy"));
                                        } catch (java.io.IOException ex) {
                                          throw new IllegalArgumentException(ex.getMessage(), ex);
                                        }
                                      }))));
          root.then(
              literal("routes")
                  .executes(c -> run(c.getSource(), p -> WorkerRoutes.show(p, town(p)))));
          for (String command : List.of("road", "found"))
            root.then(
                literal(command)
                    .then(
                        argument("worker", IntegerArgumentType.integer(1, 128))
                            .then(
                                argument("destination", StringArgumentType.word())
                                    .executes(
                                        c ->
                                            run(
                                                c.getSource(),
                                                p -> {
                                                  var t = town(p);
                                                  var worker =
                                                      VillageWorkersUI.worker(p, t, number(c));
                                                  var destination =
                                                      StringArgumentType.getString(
                                                          c, "destination");
                                                  if (command.equals("road"))
                                                    WorkerRoutes.orderRoad(
                                                        p.getServerWorld(), t, worker, destination);
                                                  else
                                                    WorkerRoutes.send(
                                                        p.getServerWorld(), t, worker, destination);
                                                  WorkerRoutes.show(p, t);
                                                })))));
          root.then(
              literal("routeupgrade")
                  .then(
                      argument("route", StringArgumentType.word())
                          .then(
                              argument("level", IntegerArgumentType.integer(1, 2))
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p ->
                                                  WorkerRoutes.upgrade(
                                                      p.getServerWorld(),
                                                      town(p),
                                                      StringArgumentType.getString(c, "route"),
                                                      IntegerArgumentType.getInteger(
                                                          c, "level")))))));
          root.then(
              literal("population")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p ->
                                  p.sendMessage(
                                      Text.literal(SettlementPopulation.describe(town(p))), false)))
                  .then(
                      argument("target", IntegerArgumentType.integer(16, SettlementPopulation.MAX))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        var t = town(p);
                                        SettlementPopulation.setTarget(
                                            p.getServerWorld(),
                                            t,
                                            IntegerArgumentType.getInteger(c, "target"));
                                        p.sendMessage(
                                            Text.literal(SettlementPopulation.describe(t)), false);
                                      }))));
          root.then(
              literal("survey")
                  .executes(c -> run(c.getSource(), p -> SurveyPreview.toggle(p, town(p)))));
          root.then(
              literal("discover")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p ->
                                  SettlementRuntime.show(
                                      p,
                                      SettlementRuntime.discover(
                                          p.getServerWorld(), p.getBlockPos())))));
          root.then(
              literal("deliver")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> {
                                int n = SettlementRuntime.deliver(p, town(p));
                                p.sendMessage(
                                    Text.literal(
                                        "Delivered "
                                            + n
                                            + " ordinary items. Named and enchanted keepsakes stay"
                                            + " with you."),
                                    false);
                                SettlementRuntime.show(
                                    p,
                                    SettlementRuntime.nearest(
                                        p.getServerWorld(), p.getBlockPos(), 128));
                              })));
          root.then(
              literal("pause")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> {
                                var t = town(p);
                                t.addProperty("paused", !t.get("paused").getAsBoolean());
                                SettlementState.get(p.getServerWorld())
                                    .checkpoint(p.getServerWorld());
                                SettlementRuntime.show(p, t);
                              })));
          root.then(
              literal("retry")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> {
                                var t = town(p);
                                SettlementControls.retry(p.getServerWorld(), t);
                                SettlementRuntime.show(p, t);
                              })));
          root.then(
              literal("workers")
                  .executes(c -> run(c.getSource(), p -> VillageWorkersUI.show(p, town(p)))));
          root.then(
              literal("workpause")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> {
                                var t = town(p);
                                t.addProperty(
                                    "workersPaused",
                                    !t.has("workersPaused")
                                        || !t.get("workersPaused").getAsBoolean());
                                SettlementState.get(p.getServerWorld())
                                    .checkpoint(p.getServerWorld());
                                VillageWorkersUI.show(p, t);
                              })));
          root.then(
              literal("rolecatalog")
                  .executes(c -> run(c.getSource(), p -> VillageWorkersUI.catalog(p, 1)))
                  .then(
                      argument("page", IntegerArgumentType.integer(1, 5))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p ->
                                          VillageWorkersUI.catalog(
                                              p, IntegerArgumentType.getInteger(c, "page"))))));
          root.then(
              literal("roles")
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .then(
                              argument("page", IntegerArgumentType.integer(1, 5))
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p ->
                                                  VillageWorkersUI.roles(
                                                      p,
                                                      town(p),
                                                      number(c),
                                                      IntegerArgumentType.getInteger(
                                                          c, "page")))))));
          root.then(
              literal("assign")
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .then(
                              argument("role", StringArgumentType.word())
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p ->
                                                  VillageWorkersUI.assign(
                                                      p,
                                                      town(p),
                                                      number(c),
                                                      StringArgumentType.getString(c, "role")))))));
          root.then(
              literal("pack")
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p ->
                                          VillageWorkersUI.pack(
                                              p,
                                              VillageWorkersUI.worker(p, town(p), number(c)))))));
          root.then(
              literal("storage")
                  .executes(
                      c -> run(c.getSource(), p -> VillageWorkersUI.storage(p, town(p), null)))
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> VillageWorkersUI.storage(p, town(p), number(c))))));
          root.then(
              literal("storekeeperstation")
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p ->
                                          VillageWorkersUI.storekeeperStation(
                                              p, town(p), number(c))))));
          root.then(
              literal("stock")
                  .executes(c -> run(c.getSource(), p -> VillageWorkersUI.stock(p, town(p)))));
          root.then(
              literal("storecategory")
                  .then(
                      argument("store", IntegerArgumentType.integer(1, 8))
                          .then(
                              argument("category", StringArgumentType.word())
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p -> {
                                                var t = town(p);
                                                StorekeeperService.configure(
                                                    p.getServerWorld(),
                                                    t,
                                                    IntegerArgumentType.getInteger(c, "store"),
                                                    StringArgumentType.getString(c, "category"),
                                                    null,
                                                    0,
                                                    0);
                                                VillageWorkersUI.stock(p, t);
                                              })))));
          root.then(
              literal("storetarget")
                  .then(
                      argument("store", IntegerArgumentType.integer(1, 8))
                          .then(
                              argument("item", StringArgumentType.string())
                                  .then(
                                      argument("minimum", IntegerArgumentType.integer(0, 3456))
                                          .then(
                                              argument(
                                                      "maximum",
                                                      IntegerArgumentType.integer(0, 3456))
                                                  .executes(
                                                      c ->
                                                          run(
                                                              c.getSource(),
                                                              p -> {
                                                                var t = town(p);
                                                                int index =
                                                                    IntegerArgumentType.getInteger(
                                                                        c, "store");
                                                                var links =
                                                                    StorekeeperService.publicStores(
                                                                        t);
                                                                if (index > links.size())
                                                                  throw new IllegalArgumentException(
                                                                      "Choose a linked public store"
                                                                          + " number from"
                                                                          + " /livingvillages"
                                                                          + " stock");
                                                                var at = links.get(index - 1);
                                                                StorekeeperService.configure(
                                                                    p.getServerWorld(),
                                                                    t,
                                                                    index,
                                                                    StorekeeperService.rule(t, at)
                                                                        .get("category")
                                                                        .getAsString(),
                                                                    StringArgumentType.getString(
                                                                        c, "item"),
                                                                    IntegerArgumentType.getInteger(
                                                                        c, "minimum"),
                                                                    IntegerArgumentType.getInteger(
                                                                        c, "maximum"));
                                                                VillageWorkersUI.stock(p, t);
                                                              })))))));
          root.then(order("crop", Set.of("wheat", "carrot", "potato", "beetroot")));
          root.then(literal("gardenerstation").then(argument("worker",IntegerArgumentType.integer(1,SettlementPopulation.MAX))
              .executes(c -> run(c.getSource(),p -> VillageWorkersUI.gardenerStation(p,town(p),number(c))))));
          root.then(literal("gardenplot").then(argument("worker",IntegerArgumentType.integer(1,SettlementPopulation.MAX))
              .then(argument("plant",StringArgumentType.word()).then(argument("reserve",IntegerArgumentType.integer(1,64))
              .executes(c -> run(c.getSource(),p -> {
                var t=town(p);var staff=VillageWorkersUI.worker(p,t,number(c));
                GardenerOrders.register(p.getServerWorld(),t,staff,p.getBlockPos(),StringArgumentType.getString(c,"plant"),IntegerArgumentType.getInteger(c,"reserve"));
                p.sendMessage(Text.literal("Registered four empty public garden corners from your feet toward +X/+Z. Supply ordinary hoe and real planting stock. Player edits retire a cell. Service orders deliver surplus ingredients/decorations."),false);
              }))))));
          root.then(literal("farmfield").then(argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
              .executes(c -> run(c.getSource(), p -> {
                var w = VillageWorkersUI.worker(p,town(p),number(c));
                FarmerOrders.field(p.getServerWorld(),w,p.getBlockPos());
                p.sendMessage(Text.literal("Assigned 5 by 5 field centered at your feet. Link a single chest/barrel nearby in the same chunk, then use farmorder."),false);
              }))));
          root.then(literal("farmorder").then(argument("worker",IntegerArgumentType.integer(1,SettlementPopulation.MAX))
              .then(argument("crops",StringArgumentType.word())
              .then(argument("quota",IntegerArgumentType.integer(1,4096))
              .then(argument("reserve",IntegerArgumentType.integer(0,64))
              .then(argument("repeat",BoolArgumentType.bool()).executes(c -> run(c.getSource(),p -> {
                var t=town(p);var w=VillageWorkersUI.worker(p,t,number(c));
                var plan=FarmerPlan.create(StringArgumentType.getString(c,"crops"),IntegerArgumentType.getInteger(c,"quota"),IntegerArgumentType.getInteger(c,"reserve"),BoolArgumentType.getBool(c,"repeat"));
                FarmerOrders.configure(p.getServerWorld(),t,w,plan);
                p.sendMessage(Text.literal(FarmerPlan.summary(plan)),false);
              }))))))));

          root.then(
              literal("services")
                  .executes(c -> run(c.getSource(), p -> VillageWorkersUI.services(p, town(p)))));
          for (String serviceCommand : List.of("serviceorder", "bakeorder")) root.then(
              literal(serviceCommand)
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .then(
                              argument("slot", IntegerArgumentType.integer(1, 54))
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p -> {
                                                var t = town(p);
                                                ServiceEngine.enqueue(
                                                    p.getServerWorld(),
                                                    t,
                                                    VillageWorkersUI.worker(p, t, number(c)),
                                                    IntegerArgumentType.getInteger(c, "slot") - 1,
                                                    serviceCommand.equals("bakeorder") ? BakerRecipe.ID : "native_delivery");
                                                VillageWorkersUI.services(p, t);
                                              })))));
          for (String action : List.of("servicecancel", "servicearchive"))
            root.then(
                literal(action)
                    .then(
                        argument("order", StringArgumentType.word())
                            .executes(
                                c ->
                                    run(
                                        c.getSource(),
                                        p ->
                                            VillageWorkersUI.serviceAction(
                                                p,
                                                town(p),
                                                StringArgumentType.getString(c, "order"),
                                                action.equals("servicearchive"))))));
          root.then(order("pattern", Set.of("branch", "gallery", "straight")));
          root.then(
              literal("clear")
                  .then(
                      argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        var worker = VillageWorkersUI.worker(p, town(p), number(c));
                                        if(worker.role().equals("gardener")&&GardenerOrders.assigned(p.getServerWorld(),worker))throw new IllegalArgumentException("Registered gardens retain their native journal");
                                        if(worker.role().equals("farmer")&&FarmerOrders.assigned(p.getServerWorld(),worker))throw new IllegalArgumentException("Configured fields retain their journal; change farmorder instead");
                                        var previous = worker.work;
                                        worker.work = new net.minecraft.nbt.NbtCompound();
                                        for (String key : List.of("store", "station"))
                                          if (previous.contains(key))
                                            worker.work.putLong(key, previous.getLong(key));
                                        if (previous.contains("stationType"))
                                          worker.work.putString(
                                              "stationType", previous.getString("stationType"));
                                        p.sendMessage(
                                            Text.literal(
                                                "Work order cleared. Existing crops, tunnels,"
                                                    + " forests and carried items remain."),
                                            false);
                                      }))));
          root.then(
              literal("supply")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> VillageSupplyUI.show(p, town(p), "all", "building", 1)))
                  .then(VillageSupplyUI.arguments()));
          root.then(
              literal("catalog")
                  .executes(c -> run(c.getSource(), p -> catalog(p, 1)))
                  .then(
                      argument("page", IntegerArgumentType.integer(1, 28))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p ->
                                          catalog(p, IntegerArgumentType.getInteger(c, "page"))))));
          root.then(
              literal("choose")
                  .then(
                      argument("type", StringArgumentType.word())
                          .suggests(
                              (c, b) ->
                                  net.minecraft.command.CommandSource.suggestMatching(
                                      NativeCatalog.layouts().stream()
                                          .map(
                                              e ->
                                                  NativeCatalog.publicType(
                                                      e.get("id").getAsString()))
                                          .distinct(),
                                      b))
                          .executes(
                              c ->
                                  run(
                                      c.getSource(),
                                      p -> {
                                        SettlementRuntime.choose(
                                            p.getServerWorld(),
                                            town(p),
                                            StringArgumentType.getString(c, "type"),
                                            null);
                                        SettlementRuntime.show(
                                            p,
                                            SettlementRuntime.nearest(
                                                p.getServerWorld(), p.getBlockPos(), 128));
                                      }))
                          .then(
                              argument("layout", StringArgumentType.word())
                                  .suggests(
                                      (c, b) ->
                                          net.minecraft.command.CommandSource.suggestMatching(
                                              NativeCatalog.layouts().stream()
                                                  .filter(
                                                      e ->
                                                          e.get("id")
                                                              .getAsString()
                                                              .equals(
                                                                  NativeCatalog.canonicalType(
                                                                      StringArgumentType.getString(
                                                                          c, "type"))))
                                                  .map(
                                                      e ->
                                                          NativeCatalog.publicLayout(
                                                              e.get("variant").getAsString())),
                                              b))
                                  .executes(
                                      c ->
                                          run(
                                              c.getSource(),
                                              p -> {
                                                SettlementRuntime.choose(
                                                    p.getServerWorld(),
                                                    town(p),
                                                    StringArgumentType.getString(c, "type"),
                                                    StringArgumentType.getString(c, "layout"));
                                                SettlementRuntime.show(
                                                    p,
                                                    SettlementRuntime.nearest(
                                                        p.getServerWorld(), p.getBlockPos(), 128));
                                              })))));
          root.then(
              literal("controls")
                  .executes(c -> run(c.getSource(), p -> SettlementControls.show(p, town(p)))));
          root.then(
              literal("roster")
                  .executes(c -> run(c.getSource(), p -> SettlementControls.roster(p, town(p)))));
          root.then(
              literal("resurvey")
                  .executes(
                      c ->
                          run(
                              c.getSource(),
                              p -> SettlementControls.resurvey(p.getServerWorld(), town(p)))));
          root.then(literal("resident").then(SettlementControls.residentCommands()));
          dispatcher.register(root);
          dispatcher.register(
              literal("lv").redirect(dispatcher.getRoot().getChild("livingvillages")));
        });
  }

  private static LiteralArgumentBuilder<ServerCommandSource> order(
      String field, Set<String> allowed) {
    return literal(field)
        .then(
            argument("worker", IntegerArgumentType.integer(1, SettlementPopulation.MAX))
                .then(
                    argument("value", StringArgumentType.word())
                        .suggests(
                            (c, b) ->
                                net.minecraft.command.CommandSource.suggestMatching(allowed, b))
                        .executes(
                            c ->
                                run(
                                    c.getSource(),
                                    p -> {
                                      var worker = VillageWorkersUI.worker(p, town(p), number(c));
                                      String value = StringArgumentType.getString(c, "value");
                                      if (!allowed.contains(value))
                                        throw new IllegalArgumentException(
                                            "Choose one of " + allowed);
                                      if (worker.work.contains("site"))
                                        throw new IllegalArgumentException(
                                            "Clear the work order before changing it");
                                      worker.work.putString(field, value);
                                    }))));
  }

  private static void catalog(ServerPlayerEntity player, int page) {
    var rows = NativeCatalog.layouts();
    int start = (page - 1) * 10;
    player.sendMessage(
        Text.literal(
                "Living Villages · Building catalog " + page + " / " + ((rows.size() + 9) / 10))
            .formatted(Formatting.GOLD),
        false);
    for (int i = start; i < Math.min(start + 10, rows.size()); i++) {
      var e = rows.get(i);
      String cmd =
          "/livingvillages choose "
              + NativeCatalog.publicType(e.get("id").getAsString())
              + " "
              + NativeCatalog.publicLayout(e.get("variant").getAsString());
      player.sendMessage(
          Text.literal(e.get("name").getAsString() + " · " + e.get("design").getAsString())
              .formatted(Formatting.AQUA)
              .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))),
          false);
    }
    if (start + 10 < rows.size())
      player.sendMessage(
          Text.literal("[Next page]")
              .formatted(Formatting.YELLOW)
              .styled(
                  s ->
                      s.withClickEvent(
                          new ClickEvent(
                              ClickEvent.Action.RUN_COMMAND,
                              "/livingvillages catalog " + (page + 1)))),
          false);
  }

  private VillageCommands() {}
}
