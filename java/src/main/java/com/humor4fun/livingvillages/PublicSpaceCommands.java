package com.humor4fun.livingvillages;

import static net.minecraft.server.command.CommandManager.*;
import com.google.gson.JsonObject;
import java.util.List;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/** Player-facing public works use resident/building numbers from the existing settlement UI. */
final class PublicSpaceCommands {
  interface Work { void run(ServerPlayerEntity p, JsonObject town); }
  static int run(CommandContext<ServerCommandSource> c, Work work)
      throws com.mojang.brigadier.exceptions.CommandSyntaxException {
    var p = c.getSource().getPlayerOrThrow();
    try {
      var t = SettlementRuntime.nearest(p.getServerWorld(), p.getBlockPos(), 128);
      if (t == null) throw new IllegalArgumentException("Find a settlement first");
      NativeFactions.requireFriendly(t); work.run(p,t); return 1;
    } catch (IllegalArgumentException ex) { c.getSource().sendError(Text.literal(ex.getMessage())); return 0; }
  }
  static void attach(LiteralArgumentBuilder<ServerCommandSource> root) {
    root.then(literal("publicspaces").executes(c -> run(c, PublicSpaces::show)));
    for (String command : List.of("reinforce", "lightaudit", "pavers"))
      root.then(literal(command).then(argument("worker", IntegerArgumentType.integer(1,128))
          .then(argument("building", IntegerArgumentType.integer(0,64)).executes(c -> run(c,(p,t) -> {
            var w = VillageWorkersUI.worker(p,t,IntegerArgumentType.getInteger(c,"worker"));
            int b = IntegerArgumentType.getInteger(c,"building");
            if (command.equals("reinforce")) PublicSpaces.reinforce(p.getServerWorld(),t,w,b);
            else PublicSpaces.audit(p.getServerWorld(),t,w,b,command.equals("pavers"));
            PublicSpaces.show(p,t);
          })))));
    root.then(literal("furnish").then(argument("worker", IntegerArgumentType.integer(1,128))
        .then(argument("design", StringArgumentType.word())
            .then(argument("origin", BlockPosArgumentType.blockPos())
                .then(argument("level", IntegerArgumentType.integer(1,2))
                    .then(argument("rotation", IntegerArgumentType.integer(0,3)).executes(c -> {
                      var at = BlockPosArgumentType.getLoadedBlockPos(c,"origin");
                      return run(c,(p,t) -> {
                        var worker = VillageWorkersUI.worker(p,t,IntegerArgumentType.getInteger(c,"worker"));
                        PublicSpaces.furnish(p.getServerWorld(),t,worker,StringArgumentType.getString(c,"design"),
                            at,IntegerArgumentType.getInteger(c,"level"),IntegerArgumentType.getInteger(c,"rotation"));
                        PublicSpaces.show(p,t);
                      });
                    })))))));
    root.then(literal("fixtureupgrade").then(argument("order", StringArgumentType.word()).executes(c -> run(c,(p,t) -> {
      PublicSpaces.upgradeFixture(p.getServerWorld(),t,StringArgumentType.getString(c,"order"));
      PublicSpaces.show(p,t);
    }))));
    root.then(literal("publicarchive").then(argument("order", StringArgumentType.word()).executes(c -> run(c,(p,t) -> {
      String id = StringArgumentType.getString(c,"order");
      var rows = PublicSpaces.orders(t);
      var order = rows.asList().stream().map(e -> e.getAsJsonObject())
          .filter(o -> o.get("id").getAsString().equals(id)).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unknown public work order"));
      RoutePersistence.before(p.getServerWorld(),id);
      if (!PublicSpaces.terminal(order)) throw new IllegalArgumentException("Finish or cancel this order before archiving");
      rows.remove(order);
      SettlementState.get(p.getServerWorld()).checkpoint(p.getServerWorld());
      PublicSpaces.show(p,t);
    }))));
    root.then(literal("publiccancel").then(argument("order", StringArgumentType.word()).executes(c -> run(c,(p,t) -> {
      String id = StringArgumentType.getString(c,"order");
      var order = PublicSpaces.orders(t).asList().stream().map(e -> e.getAsJsonObject())
          .filter(o -> o.get("id").getAsString().equals(id)).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unknown public work order"));
      RoutePersistence.before(p.getServerWorld(),id);
      if (!order.get("state").getAsString().equals("completed")) {
        order.addProperty("state","cancelled");
        t.addProperty("publicAutoAfter",p.getServerWorld().getTime()+1200);
        order.addProperty("reason","Unpaid work cancelled; prior paid donations and fixtures retained");
        SettlementState.get(p.getServerWorld()).checkpoint(p.getServerWorld());
      }
      PublicSpaces.show(p,t);
    }))));
  }
  private PublicSpaceCommands() {}
}
