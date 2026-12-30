package com.humor4fun.livingvillages;

import com.google.gson.*;
import java.util.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Native player moat controls; operation authority remains in the checked WAL. */
final class MoatControls {
  static void dryCommission(JsonObject template){
    if(!template.has("moatBasin"))return;
    var basin=template.getAsJsonObject("moatBasin").deepCopy();
    if(basin.get("version").getAsInt()!=1)throw new IllegalArgumentException("Unsupported authored moat basin");
    var cells=basin.getAsJsonArray("cells");var keys=new HashSet<String>();
    for(var e:cells){var p=e.getAsJsonArray();if(p.size()!=3||!keys.add(p.toString()))throw new IllegalArgumentException("Invalid authored moat cells");}
    if(keys.isEmpty()||basin.get("fillableCount").getAsInt()!=keys.size())throw new IllegalArgumentException("Invalid authored moat count");
    var palette=template.getAsJsonArray("palette");var targets=new ArrayList<JsonArray>();var found=new HashSet<String>();
    for(var e:template.getAsJsonArray("blocks")){
      var p=e.getAsJsonArray();var at=new JsonArray();at.add(p.get(0));at.add(p.get(1));at.add(p.get(2));
      if(!keys.contains(at.toString()))continue;
      if(!found.add(at.toString()))throw new IllegalArgumentException("Duplicate authored moat block");
      var state=palette.get(p.get(3).getAsInt()).getAsString();
      if(!state.matches("minecraft:(air|water|lava)(\\[.*\\])?"))throw new IllegalArgumentException("Fixture overlaps authored moat");
      targets.add(p);
    }
    if(!found.equals(keys))throw new IllegalArgumentException("Missing authored moat block");
    int air=-1;for(int i=0;i<palette.size();i++)if(palette.get(i).getAsString().equals("minecraft:air"))air=i;
    if(air<0){air=palette.size();palette.add("minecraft:air");}
    for(var p:targets)p.set(3,new JsonPrimitive(air));
    basin.addProperty("migration","commissioned-dry");template.add("moatBasin",basin);
  }

  static MoatClaims.Claim resolve(net.minecraft.server.world.ServerWorld w,JsonObject town,JsonObject b){
    if(b.has("moatBasin"))return fromBuilding(b);
    var layout=NativeCatalog.byFile(b.get("file").getAsString());
    if(!layout.get("id").getAsString().equals("moated_fortress"))return null;
    if(b.has("layoutSeed")&&b.has("decorVersion")){
      var input=new JsonObject();input.add("id",layout.get("id"));input.add("variant",layout.get("variant"));
      input.add("layoutSeed",b.get("layoutSeed"));input.add("decorVersion",b.get("decorVersion"));
      input.addProperty("faction",b.has("faction")?b.get("faction").getAsString():"friendly");
      String raw=input.toString(),token="moat-migration:"+town.get("id").getAsString()+":"+b.get("x")+":"+b.get("z");
      if(!NativeBlueprints.request(token,raw,()->{}))throw new IllegalArgumentException("Basin migration queue busy; open moat controls again");
      var result=NativeBlueprints.take(token,raw);
      if(result==null)throw new IllegalArgumentException("Recovering exact saved seed/decor basin; open moat controls again shortly");
      if(result.get("width").getAsInt()!=b.get("w").getAsInt()||result.get("depth").getAsInt()!=b.get("d").getAsInt()
          ||result.get("height").getAsInt()!=b.get("h").getAsInt()||!result.has("moatBasin"))
        throw new IllegalArgumentException("Saved geometry does not match migration; original layout preserved");
      b.add("moatBasin",result.get("moatBasin").deepCopy());
    }else{
      // Pre-seeded native saves used the exact historical exported file. Read
      // its FINAL palette/cells; never substitute a current randomly seeded plan.
      var template=NativeCatalog.template(layout);var cells=new JsonArray();
      for(var e:template.getAsJsonArray("blocks")){
        var p=e.getAsJsonArray();String state=template.getAsJsonArray("palette").get(p.get(3).getAsInt()).getAsString();
        if(!state.matches("minecraft:(water|lava)(\\[.*\\])?"))continue;
        var at=new JsonArray();at.add(p.get(0));at.add(p.get(1));at.add(p.get(2));cells.add(at);
      }
      if(cells.isEmpty())return null;
      var basin=new JsonObject();basin.addProperty("version",1);basin.addProperty("fillableCount",cells.size());
      basin.addProperty("migration","legacy-uncredited");basin.add("cells",cells);b.add("moatBasin",basin);
    }
    SettlementState.get(w).checkpoint(w);
    return fromBuilding(b);
  }
  static MoatClaims.Claim fromBuilding(JsonObject b) {
    if (!b.has("moatBasin")) return null; // Never regenerate/guess a historic seeded layout.
    var basin = b.getAsJsonObject("moatBasin");
    if (exactInt(basin.get("version")) != MoatClaims.VERSION
        || !Set.of("legacy-uncredited","commissioned-dry").contains(basin.get("migration").getAsString()))
      throw new IllegalArgumentException("Unsupported saved moat claim; preserve metadata");
    var cells = new ArrayList<BlockPos>();
    var origin = new BlockPos(b.get("x").getAsInt(), b.get("y").getAsInt(), b.get("z").getAsInt());
    for (var e : basin.getAsJsonArray("cells")) {
      var p = e.getAsJsonArray();
      if (p.size() != 3) throw new IllegalArgumentException("Unsupported saved moat cell");
      cells.add(origin.add(exactInt(p.get(0)), exactInt(p.get(1)), exactInt(p.get(2))));
    }
    if (exactInt(basin.get("fillableCount")) != cells.size())
      throw new IllegalArgumentException("Saved moat fillable-cell count mismatch");
    if (cells.isEmpty()) return null;
    return new MoatClaims.Claim("moat:" + origin.getX() + ":" + origin.getY() + ":" + origin.getZ(),
        origin, cells, basin.get("migration").getAsString(), 0);
  }

  private static int exactInt(JsonElement e) {
    try {
      if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber())
        throw new ArithmeticException();
      return e.getAsBigDecimal().intValueExact();
    } catch (ArithmeticException | NumberFormatException ex) {
      throw new IllegalArgumentException("Invalid saved moat coordinate/version/count", ex);
    }
  }

  static void show(ServerPlayerEntity player, JsonObject town) {
    NativeFactions.requireFriendly(town);
    int shown = 0,index=0;
    for (var e : town.getAsJsonArray("completed")) {
      var b = e.getAsJsonObject();
      index++;
      var claim = resolve(player.getServerWorld(),town,b);
      if (claim == null) continue;
      shown++;
      var problems = NativeMoats.problems(player.getServerWorld(),claim);
      player.sendMessage(Text.literal(index+": "+b.get("name").getAsString() + " · " + claim.cells().size()
          + " fillable cells · dry free · water 2 filled buckets · lava "
          + MoatClaims.cost(MoatClaims.Mode.LAVA, claim.cells().size()) + " filled buckets"
          + " · " + problems.size() + " blocked/uncredited/unloaded cells"), false);
      player.sendMessage(Text.literal(NativeMoats.status(player.getServerWorld(),claim)),false);
      SettlementControls.link(player,"Dry / refund","/livingvillages moat "+index+" dry");
      player.sendMessage(Text.literal("Fill: /livingvillages moat "+index+" water <source x y z> <refund x y z> (or lava). Filled vessels stay in custody; no empty buckets issued. Keep the living builder nearby and both stores intact and accessible."),false);
      player.sendMessage(Text.literal("Missing/full refund equipment: choose dry, then /livingvillages moat "+index+" refundstore <x y z>. Original admission receipt chunks must still load before redirecting an uncertain credit."),false);
      problems.stream().limit(6).forEach(p -> player.sendMessage(Text.literal(
          p.at().toShortString() + ": " + switch (p.problem()) {
            case UNLOADED -> "Load this basin chunk";
            case FOREIGN_FLUID -> "Remove uncredited/player fluid yourself before management";
            case BLOCKED -> "Clear this obstruction yourself; player blocks are preserved";
          }), false));
    }
    if (shown == 0) player.sendMessage(Text.literal(
        "No saved moat basin is available here. Original layouts are preserved."), false);
    player.sendMessage(Text.literal("Legacy automatic fills have no paid refund credit and are never silently adopted. Clear uncredited fluid yourself before a paid fill. Change fluid by choosing dry and collecting the prior refund first."), false);
  }

  static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.server.command.ServerCommandSource> commands(){
    var root=net.minecraft.server.command.CommandManager.literal("moat").executes(c->{
      var p=c.getSource().getPlayerOrThrow();try{show(p,town(p));return 1;}catch(IllegalArgumentException ex){c.getSource().sendError(Text.literal(ex.getMessage()));return 0;}
    });
    var building=net.minecraft.server.command.CommandManager.argument("building",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1));
    building.then(net.minecraft.server.command.CommandManager.literal("dry").executes(c->{
      var p=c.getSource().getPlayerOrThrow();try{NativeMoats.request(p,town(p),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"building"),MoatClaims.Mode.DRY,BlockPos.ORIGIN,BlockPos.ORIGIN);return 1;}catch(IllegalArgumentException ex){c.getSource().sendError(Text.literal(ex.getMessage()));return 0;}
    }));
    building.then(net.minecraft.server.command.CommandManager.literal("refundstore").then(
      net.minecraft.server.command.CommandManager.argument("recovery",net.minecraft.command.argument.BlockPosArgumentType.blockPos()).executes(c->{
        var p=c.getSource().getPlayerOrThrow();try{
          NativeMoats.recoveryStore(p,town(p),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"building"),net.minecraft.command.argument.BlockPosArgumentType.getLoadedBlockPos(c,"recovery"));return 1;
        }catch(IllegalArgumentException ex){c.getSource().sendError(Text.literal(ex.getMessage()));return 0;}
      })));
    for(var mode:List.of(MoatClaims.Mode.WATER,MoatClaims.Mode.LAVA))building.then(
      net.minecraft.server.command.CommandManager.literal(mode.name().toLowerCase(Locale.ROOT)).then(
        net.minecraft.server.command.CommandManager.argument("source",net.minecraft.command.argument.BlockPosArgumentType.blockPos()).then(
          net.minecraft.server.command.CommandManager.argument("collector",net.minecraft.command.argument.BlockPosArgumentType.blockPos()).executes(c->{
            var p=c.getSource().getPlayerOrThrow();try{
              NativeMoats.request(p,town(p),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"building"),mode,
                net.minecraft.command.argument.BlockPosArgumentType.getLoadedBlockPos(c,"source"),net.minecraft.command.argument.BlockPosArgumentType.getLoadedBlockPos(c,"collector"));return 1;
            }catch(IllegalArgumentException ex){c.getSource().sendError(Text.literal(ex.getMessage()));return 0;}
          }))));
    return root.then(building);
  }
  private static JsonObject town(ServerPlayerEntity p){
    var t=SettlementRuntime.nearest(p.getServerWorld(),p.getBlockPos(),128);
    if(t==null)throw new IllegalArgumentException("Return to the original settlement first");NativeFactions.requireFriendly(t);return t;
  }
  private MoatControls() {}
}
